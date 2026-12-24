// Host-side DSP checks for the native chain: no Android, no Oboe.
//
//   g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck
//
// Level/THD catches gain-staging mistakes (the master boost that crushed every
// patch), the FFT scan catches aliasing from the waveshapers, and the timing pass
// catches a chain that got too expensive for a phone callback.
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>

#include "dsp/Chain.h"

static void fft(std::vector<double>& re, std::vector<double>& im) {
  const int n = (int)re.size();
  for (int i = 1, j = 0; i < n; ++i) {
    int bit = n >> 1;
    for (; j & bit; bit >>= 1) j ^= bit;
    j ^= bit;
    if (i < j) { std::swap(re[i], re[j]); std::swap(im[i], im[j]); }
  }
  for (int len = 2; len <= n; len <<= 1) {
    const double ang = -2.0 * M_PI / len;
    const double wr = std::cos(ang), wi = std::sin(ang);
    for (int i = 0; i < n; i += len) {
      double cr = 1.0, ci = 0.0;
      for (int k = 0; k < len / 2; ++k) {
        const double ur = re[i + k], ui = im[i + k];
        const double vr = re[i + k + len / 2] * cr - im[i + k + len / 2] * ci;
        const double vi = re[i + k + len / 2] * ci + im[i + k + len / 2] * cr;
        re[i + k] = ur + vr; im[i + k] = ui + vi;
        re[i + k + len / 2] = ur - vr; im[i + k + len / 2] = ui - vi;
        const double nr = cr * wr - ci * wi;
        ci = cr * wi + ci * wr;
        cr = nr;
      }
    }
  }
}

// Energy that is not a harmonic of the drive tone, in percent of the total.
static double aliasPercent(int module, int type, float gain) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.enabled[module].store(true);
  p.type[am::kTypeDrive].store(type);
  p.type[am::kTypeDist].store(type);
  p.type[am::kTypeFuzz].store(type);
  p.type[am::kTypeAmp].store(type);
  p.value[am::DriveGain].store(gain);   p.value[am::DriveVolume].store(70.0f);
  p.value[am::DriveMix].store(100.0f);
  p.value[am::DistGain].store(gain);    p.value[am::DistLevel].store(70.0f);
  p.value[am::DistMix].store(100.0f);
  p.value[am::FuzzGain].store(gain);    p.value[am::FuzzLevel].store(70.0f);
  p.value[am::FuzzMix].store(100.0f);
  p.value[am::AmpDrive].store(gain);    p.value[am::AmpMaster].store(70.0f);
  p.value[am::MixBlend].store(100.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  const double f0 = 997.0, w = 2.0 * M_PI * f0 / 48000.0;
  double phase = 0.0;
  std::vector<double> buf;
  for (int b = 0; b < 120; ++b) {
    for (int i = 0; i < n; ++i) { in[i] = 0.3f * std::sin(phase); phase += w; }
    chain.process(in.data(), n, l.data(), r.data());
    if (b >= 60) for (int i = 0; i < n; ++i) buf.push_back(l[i]);
  }
  const int N = 16384;
  std::vector<double> re(N), im(N, 0.0);
  for (int i = 0; i < N; ++i) {
    const double win = 0.5 - 0.5 * std::cos(2.0 * M_PI * i / (N - 1));
    re[i] = buf[buf.size() - N + i] * win;
  }
  fft(re, im);
  double total = 0.0, harm = 0.0;
  const double binHz = 48000.0 / N;
  std::vector<bool> isHarm(N / 2, false);
  for (int h = 1; h * f0 < 24000.0; ++h) {
    const int center = (int)std::lround(h * f0 / binHz);
    for (int d = -5; d <= 5; ++d) {
      const int b = center + d;
      if (b >= 0 && b < N / 2) isHarm[b] = true;
    }
  }
  for (int b = 1; b < N / 2; ++b) {
    const double m = re[b] * re[b] + im[b] * im[b];
    total += m;
    if (isHarm[b]) harm += m;
  }
  if (total < 1e-18) return 0.0;
  return 100.0 * std::sqrt(std::max(0.0, total - harm) / total);
}

struct Result { double peak, rms, thd; long nan; };

static Result run(float trimDb, float master, bool allOn, int moduleOnly = -1, float inAmp = 0.2f) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 512);
  p.value[am::InputTrim].store(trimDb);
  p.value[am::MasterVol].store(master);
  p.value[am::MixBlend].store(100.0f);
  for (int m = 0; m < am::kModuleCount; ++m) p.enabled[m].store(allOn || m == moduleOnly);
  if (moduleOnly >= 0) p.enabled[moduleOnly].store(true);
  p.enabled[am::kGlobal].store(true);

  const int n = 512;
  std::vector<float> in(n), l(n), r(n);
  const double w = 2.0 * M_PI * 220.0 / 48000.0;
  double phase = 0.0, peak = 0.0, sum = 0.0;
  long nan = 0, samples = 0;
  // capture the last 8192 samples for a harmonic analysis
  const int cap = 8192;
  std::vector<float> tail;
  tail.reserve(cap);
  for (int block = 0; block < 120; ++block) {
    for (int i = 0; i < n; ++i) { in[i] = inAmp * std::sin(phase); phase += w; }
    chain.process(in.data(), n, l.data(), r.data());
    for (int i = 0; i < n; ++i) {
      const float v = l[i];
      if (!std::isfinite(v)) { ++nan; continue; }
      peak = std::max(peak, (double)std::fabs(v));
      sum += v * v; ++samples;
      tail.push_back(v);
    }
  }
  // Goertzel magnitude at f
  auto mag = [&](double f) {
    const double c = 2.0 * std::cos(2.0 * M_PI * f / 48000.0);
    double s0 = 0, s1 = 0, s2 = 0;
    const int start = (int)tail.size() - cap;
    for (int i = start; i < (int)tail.size(); ++i) {
      s0 = tail[i] + c * s1 - s2; s2 = s1; s1 = s0;
    }
    return std::sqrt(s1 * s1 + s2 * s2 - c * s1 * s2) / cap;
  };
  const double f0 = mag(220.0);
  double harm = 0.0;
  for (int h = 2; h <= 9; ++h) harm += mag(220.0 * h) * mag(220.0 * h);
  const double thd = f0 > 0 ? std::sqrt(harm) / f0 * 100.0 : 0.0;
  return {peak, std::sqrt(sum / samples), thd, nan};
}

static double bench(bool allOn, int only, double seconds = 4.0) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  for (int m = 0; m < am::kModuleCount; ++m) p.enabled[m].store(allOn || m == only);
  p.enabled[am::kGlobal].store(true);
  p.value[am::MixBlend].store(100.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  double phase = 0;
  for (int i = 0; i < n; ++i) { in[i] = 0.2f * std::sin(phase); phase += 0.03; }
  const long blocks = (long)(seconds * 48000 / n);
  const auto t0 = std::chrono::steady_clock::now();
  for (long b = 0; b < blocks; ++b) chain.process(in.data(), n, l.data(), r.data());
  const auto t1 = std::chrono::steady_clock::now();
  const double ms = std::chrono::duration<double, std::milli>(t1 - t0).count();
  const double audioMs = blocks * n / 48.0;  // 48 frames per ms
  return 100.0 * ms / audioMs;
}

int main() {
  std::printf("== level and distortion (220 Hz sine, -14 dBFS in)\n");
  {
    const Result r = run(0.0f, 72.0f, false);
    std::printf("clean chain   peak=%5.3f rms=%5.3f thd=%5.1f%%\n", r.peak, r.rms, r.thd);
    const Result hot = run(6.0f, 100.0f, false);
    std::printf("trim+6/100%%   peak=%5.3f rms=%5.3f thd=%5.1f%%\n", hot.peak, hot.rms, hot.thd);
    if (hot.thd > 3.0) std::printf("FAIL: the limiter is colouring a clean chain\n");
  }

  std::printf("== aliasing (997 Hz sine, must stay under 5%%)\n");
  {
    const char* types[] = {"tube", "classic", "fuzz", "highgain"};
    for (int t = 0; t < 4; ++t) {
      const double d = aliasPercent(am::kDrive, t, 70.0f);
      const double a = aliasPercent(am::kAmp, t, 70.0f);
      std::printf("type %-9s drive %5.1f %%   amp %5.1f %%\n", types[t], d, a);
      if (d > 5.0 || a > 5.0) std::printf("FAIL: aliasing above 5%%\n");
    }
    const double f = aliasPercent(am::kFuzz, 1, 80.0f);
    std::printf("fuzz silicon  %5.1f %%\n", f);
    if (f > 5.0) std::printf("FAIL: fuzz aliasing above 5%%\n");
  }

  std::printf("== cost (keep under 15 %% of one core on a desktop)\n");
  {
    const double all = bench(true, -1);
    std::printf("all modules on: %5.1f %%\n", all);
    if (all > 15.0) std::printf("FAIL: chain too expensive\n");
  }
  return 0;
}
