// Host-side checks for the three blocks rebuilt in 1.5.47: wah, drive, phaser.
// They are plain C++17 headers, so the same classes the app runs can be measured
// without a device:
//   g++ -O2 -std=c++17 -I app/src/main/cpp tools/modcheck.cpp -o /tmp/modcheck && /tmp/modcheck
#include <cmath>
#include <cstdio>
#include <vector>

#include "dsp/ModFx.h"
#include "dsp/Modules.h"

namespace {

constexpr float kSr = 48000.0f;

int failures = 0;

void check(bool ok, const char* what) {
  std::printf("%-58s %s\n", what, ok ? "ok" : "FAIL");
  if (!ok) ++failures;
}

// Magnitude of one bin of a Hann-windowed DFT at an arbitrary frequency.
double binMagnitude(const std::vector<float>& x, double hz) {
  const size_t n = x.size();
  double re = 0.0, im = 0.0;
  for (size_t i = 0; i < n; ++i) {
    const double w = 0.5 - 0.5 * std::cos(2.0 * M_PI * i / (n - 1));
    const double ph = 2.0 * M_PI * hz * i / kSr;
    re += x[i] * w * std::cos(ph);
    im -= x[i] * w * std::sin(ph);
  }
  return std::hypot(re, im) / (n * 0.25);
}

double rms(const std::vector<float>& x) {
  double s = 0.0;
  for (float v : x) s += double(v) * v;
  return std::sqrt(s / std::max<size_t>(1, x.size()));
}

double dc(const std::vector<float>& x) {
  double s = 0.0;
  for (float v : x) s += v;
  return s / std::max<size_t>(1, x.size());
}

/** Frequency of the loudest bin between 100 Hz and 4 kHz, 5 Hz resolution. */
double spectralPeak(const std::vector<float>& x) {
  double best = 0.0, bestHz = 0.0;
  for (double hz = 100.0; hz <= 4000.0; hz += 5.0) {
    const double m = binMagnitude(x, hz);
    if (m > best) { best = m; bestHz = hz; }
  }
  return bestHz;
}

std::vector<float> sine(double hz, double amp, int samples) {
  std::vector<float> v(samples);
  for (int i = 0; i < samples; ++i)
    v[i] = float(amp * std::sin(2.0 * M_PI * hz * i / kSr));
  return v;
}

/**
 * A plucked string is a harmonic series, and that is the only way to see a wah: the
 * pedal puts a resonance on one harmonic. A pure sine has nothing at the formant, so
 * measuring it says nothing about the sweep.
 */
std::vector<float> pluck(double hz, double amp, int samples) {
  std::vector<float> v(samples);
  const int harmonics = int(std::min(40.0, 6000.0 / hz));
  for (int i = 0; i < samples; ++i) {
    double s = 0.0;
    for (int h = 1; h <= harmonics; ++h)
      s += std::sin(2.0 * M_PI * hz * h * i / kSr) / h;
    v[i] = float(amp * s * 0.55);
  }
  return v;
}

// ---------------------------------------------------------------- wah
void wahSweep() {
  am::Wah wah;
  auto run = [&](double amp) {
    wah.prepare(kSr);
    std::vector<float> b = pluck(110.0, amp, 24000);
    wah.process(b.data(), int(b.size()), 0.55f, 12.0f, 220.0f, 600.0f, 0.6f, 4.5f, 1.0f);
    // measure the settled second half, where the envelope has taken over
    std::vector<float> tail(b.begin() + 12000, b.end());
    return spectralPeak(tail);
  };
  const double soft = run(0.03);
  const double hard = run(0.5);
  std::printf("wah formant: soft %.0f Hz, hard %.0f Hz\n", soft, hard);
  check(hard > soft * 1.6, "wah sweeps up with input level");
  check(soft > 250.0 && soft < 900.0, "wah heel stays in the vocal range");
  check(hard > 900.0 && hard < 2600.0, "wah toe stays below the fizz");
}

void wahLevelAndStability() {
  am::Wah wah;
  wah.prepare(kSr);
  std::vector<float> b = sine(196.0, 0.4, 48000);
  wah.process(b.data(), int(b.size()), 0.55f, 12.0f, 220.0f, 600.0f, 0.6f, 4.5f, 1.0f);
  bool finite = true;
  float peak = 0.0f;
  for (float v : b) {
    finite = finite && std::isfinite(v);
    peak = std::max(peak, std::fabs(v));
  }
  std::printf("wah peak sample %.3f, rms %.3f\n", peak, rms(b));
  check(finite, "wah stays finite");
  check(peak < 3.0f, "wah does not run away at full resonance");
  check(rms(b) > 0.05 && rms(b) < 0.9, "wah output level stays in a usable window");

  // A silent input must decay to exact silence, not to a ringing coil.
  am::Wah quiet;
  quiet.prepare(kSr);
  std::vector<float> z(48000, 0.0f);
  z[0] = 0.8f;
  quiet.process(z.data(), int(z.size()), 0.55f, 12.0f, 220.0f, 600.0f, 0.6f, 8.0f, 1.0f);
  double tail = 0.0;
  for (size_t i = z.size() - 4800; i < z.size(); ++i) tail = std::max(tail, double(std::fabs(z[i])));
  check(tail < 1e-6, "wah tail decays to silence");
}

// -------------------------------------------------------------- drive
void driveCharacters() {
  am::Drive drive;
  const float gains[4] = {0.0f, 0.35f, 0.65f, 1.0f};
  for (int type = 0; type < 4; ++type) {
    double prevThd = 0.0;
    for (float g : gains) {
      drive.prepare(kSr);
      std::vector<float> b = sine(220.0, 0.12, 24000);
      drive.process(b.data(), int(b.size()), type, g, 0.5f);
      std::vector<float> tail(b.begin() + 12000, b.end());
      const double fund = binMagnitude(tail, 220.0);
      double harm = 0.0;
      for (int h = 2; h <= 9; ++h) harm += binMagnitude(tail, 220.0 * h);
      const double thd = harm / std::max(1e-9, fund);
      if (prevThd > 0.0)
        check(thd > prevThd * 0.9, "drive adds harmonics as the gain knob opens");
      prevThd = thd;
      if (g == 0.0f) {
        std::printf("drive type %d: THD at min gain %.1f %%\n", type, thd * 100.0);
        // A fuzz is supposed to be dirty at any setting; the overdrive and the
        // distortion must not be.
        if (type < 2) check(thd < 0.30, "overdrive/distortion stay clean at minimum gain");
        else check(thd > 0.15, "fuzz and high-gain are dirty by design");
      }
    }
  }
}

void driveDcAndSilence() {
  am::Drive drive;
  drive.prepare(kSr);
  // note, then silence: the blocking-distortion recovery must not leave an offset
  std::vector<float> b = sine(110.0, 0.5, 24000);
  b.resize(24000 + 24000, 0.0f);
  drive.process(b.data(), int(b.size()), am::Drive::kTubeOd, 0.8f, 0.6f);
  std::vector<float> tail(b.end() - 4800, b.end());
  std::printf("drive DC after a loud note: %.2e, tail rms %.2e\n", dc(tail), rms(tail));
  check(std::fabs(dc(tail)) < 1e-4, "drive leaves no DC offset after a loud note");
  check(rms(tail) < 1e-4, "drive goes silent when the note stops");

  bool finite = true;
  for (float v : b) finite = finite && std::isfinite(v);
  check(finite, "drive stays finite through the whole burst");
}

// ------------------------------------------------------------- phaser
void phaserMoves() {
  am::Phaser ph;
  ph.prepare(kSr);
  // a 1 kHz probe rides the moving notch: the envelope of the output is the sweep
  std::vector<float> b = sine(1000.0, 0.3, int(kSr * 2));
  ph.process(b.data(), int(b.size()), 0.5f, 1.0f, 0.45f, 0.5f, 1.0f, 100.0f, 0.5f, 1.0f, 0.0f, 0);
  double lo = 1e9, hi = 0.0;
  for (size_t i = 2400; i + 4800 < b.size(); i += 4800) {
    double m = 0.0;
    for (size_t j = i; j < i + 4800; ++j) m += double(b[j]) * b[j];
    m = std::sqrt(m / 4800.0);
    lo = std::min(lo, m);
    hi = std::max(hi, m);
  }
  const double depthDb = 20.0 * std::log10(hi / std::max(1e-9, lo));
  std::printf("phaser notch depth on a 1 kHz probe: %.1f dB\n", depthDb);
  check(depthDb > 4.0, "phaser notch actually moves through the probe");

  bool finite = true;
  float peak = 0.0f;
  for (float v : b) {
    finite = finite && std::isfinite(v);
    peak = std::max(peak, std::fabs(v));
  }
  check(finite && peak < 1.2f, "phaser stays bounded at full feedback");
}

void phaserMaxFeedback() {
  am::Phaser ph;
  ph.prepare(kSr);
  std::vector<float> b(48000, 0.0f);
  b[0] = 0.9f;  // impulse: worst case for a resonant feedback loop
  ph.process(b.data(), int(b.size()), 0.4f, 1.0f, 1.0f, 0.5f, 1.0f, 100.0f, 0.5f, 1.0f, 0.0f, 0);
  double tail = 0.0;
  for (size_t i = b.size() - 4800; i < b.size(); ++i) tail = std::max(tail, double(std::fabs(b[i])));
  std::printf("phaser tail after an impulse at max feedback: %.2e\n", tail);
  check(tail < 1e-4, "phaser feedback decays instead of self-oscillating");
}

}  // namespace

int main() {
  std::printf("ALTOMAGIC module checks (48 kHz)\n\n");
  wahSweep();
  wahLevelAndStability();
  driveCharacters();
  driveDcAndSilence();
  phaserMoves();
  phaserMaxFeedback();
  std::printf("\n%s (%d failure%s)\n", failures == 0 ? "PASS" : "FAIL", failures,
              failures == 1 ? "" : "s");
  return failures == 0 ? 0 : 1;
}
