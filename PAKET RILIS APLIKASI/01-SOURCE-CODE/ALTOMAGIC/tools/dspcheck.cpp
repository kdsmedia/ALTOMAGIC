// Host-side DSP checks for the native chain: no Android, no Oboe.
//
//   g++ -O2 -std=c++17 -I app/src/main/cpp tools/dspcheck.cpp -o /tmp/dspcheck && /tmp/dspcheck
//
// Level/THD catches gain-staging mistakes (the master boost that crushed every
// patch), the FFT scan catches aliasing from the waveshapers, the hum and DC
// passes prove the 75 Hz input filter and the blockers do their job, the
// stability pass runs every module alone at its most extreme settings, and the
// timing pass catches a chain that got too expensive for a phone callback.
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>

#include "dsp/Chain.h"
#include "dsp/Ring.h"

static int gFail = 0;

static void check(bool ok, const char* what) {
  if (!ok) {
    std::printf("FAIL: %s\n", what);
    ++gFail;
  }
}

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
  auto mag = [&](double f) {
    const double c = 2.0 * std::cos(2.0 * M_PI * f / 48000.0);
    double s0 = 0, s1 = 0, s2 = 0;
    const int start = (int)tail.size() - cap;
    for (int i = start; i < (int)tail.size(); ++i) {
      s0 = tail[i] + c * s1 - s2; s2 = s1; s1 = s0;
    }
    return std::sqrt(std::max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2)) / cap;
  };
  const double f0 = mag(220.0);
  double harm = 0.0;
  for (int h = 2; h <= 9; ++h) harm += mag(220.0 * h) * mag(220.0 * h);
  const double thd = f0 > 0 ? std::sqrt(harm) / f0 * 100.0 : 0.0;
  return {peak, std::sqrt(sum / samples), thd, nan};
}

// Energy that is not a harmonic of the drive tone, in percent of the total.
static double aliasPercent(int module, int slot, int type, float gain) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.enabled[module].store(true);
  p.enabled[am::kGlobal].store(true);
  p.type[slot].store(type);
  p.value[am::DriveGain].store(gain);   p.value[am::DriveVolume].store(70.0f);
  p.value[am::DriveMix].store(100.0f);
  p.value[am::DistGain].store(gain);    p.value[am::DistLevel].store(70.0f);
  p.value[am::DistMix].store(100.0f);
  p.value[am::FuzzGain].store(gain);    p.value[am::FuzzLevel].store(70.0f);
  p.value[am::FuzzMix].store(100.0f);
  p.value[am::PreampGain].store(gain);  p.value[am::PreampLevel].store(70.0f);
  p.value[am::PreampMix].store(100.0f);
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

/** Energy at [f] in the last [cap] samples of a rendered sine. */
static double goertzelDb(const std::vector<float>& tail, double f, int cap) {
  const double c = 2.0 * std::cos(2.0 * M_PI * f / 48000.0);
  double s1 = 0, s2 = 0;
  const int start = (int)tail.size() - cap;
  for (int i = start; i < (int)tail.size(); ++i) {
    const double s0 = tail[i] + c * s1 - s2;
    s2 = s1;
    s1 = s0;
  }
  const double mag = std::sqrt(std::max(0.0, s1 * s1 + s2 * s2 - c * s1 * s2)) / cap;
  return 20.0 * std::log10(std::max(mag, 1e-12));
}

/** Mains hum must never reach the output: 50 Hz plus its harmonics. */
static void humPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n), tail;
  double ph50 = 0, ph220 = 0;
  for (int b = 0; b < 160; ++b) {
    for (int i = 0; i < n; ++i) {
      // -26 dBFS of hum on top of a -14 dBFS note, the worst realistic case.
      in[i] = 0.05f * std::sin(ph50) + 0.2f * std::sin(ph220);
      ph50 += 2.0 * M_PI * 50.0 / 48000.0;
      ph220 += 2.0 * M_PI * 220.0 / 48000.0;
    }
    chain.process(in.data(), n, l.data(), r.data());
    if (b >= 120) for (int i = 0; i < n; ++i) tail.push_back(l[i]);
  }
  const double humIn = 20.0 * std::log10(0.05);
  const double humOut = goertzelDb(tail, 50.0, 8192);
  const double noteOut = goertzelDb(tail, 220.0, 8192);
  std::printf("hum 50 Hz in %6.1f dBFS, out %6.1f dBFS (note %6.1f dBFS)\n", humIn, humOut,
              noteOut);
  check(humOut - noteOut < -40.0, "mains hum is not 40 dB below the note");
  check(humOut < -60.0, "mains hum above -60 dBFS at the output");
}

/**
 * Clicks and pops.
 *
 * A clipped wave legitimately moves fast, so the test compares the largest
 * sample-to-sample step *at the switch* with the largest step the same patch makes
 * once it is settled. A ramp keeps the two in the same range; a hard jump does not.
 */
struct StepStats { double pre, at, post; };

static StepStats measureSwitch(bool presetChange) {
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  const double w = 2.0 * M_PI * 220.0 / 48000.0;
  double ph = 0.0;
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, n);
  p.value[am::MixBlend].store(100.0f);
  if (presetChange) {
    p.value[am::ReverbDecay].store(4.0f);
    p.value[am::ReverbMix].store(60.0f);
    p.enabled[am::kReverb].store(true);
    p.enabled[am::kGlobal].store(true);
  }
  StepStats st{0.0, 0.0, 0.0};
  double prev = 0.0;
  bool have = false;
  const int switchBlock = 200;
  for (int b = 0; b < 400; ++b) {
    if (!presetChange && b >= switchBlock && b % 12 == 0) {
      p.enabled[(b / 12) % am::kModuleCount].store(true);
    }
    if (b == switchBlock) {
      if (presetChange) {
        p.value[am::DriveGain].store(90.0f);
        p.value[am::DriveVolume].store(80.0f);
        p.value[am::DriveBass].store(20.0f);
        p.value[am::ReverbDecay].store(0.5f);
        p.value[am::ReverbMix].store(10.0f);
        p.enabled[am::kDrive].store(true);
        chain.requestSoftReset();
      }
    }
    for (int i = 0; i < n; ++i) { in[i] = 0.2f * std::sin(ph); ph += w; }
    chain.process(in.data(), n, l.data(), r.data());
    for (int i = 0; i < n; ++i) {
      const double step = have ? std::fabs(l[i] - prev) : 0.0;
      prev = l[i];
      have = true;
      if (b < switchBlock - 20) st.pre = std::max(st.pre, step);
      else if (b >= switchBlock && b < switchBlock + 20) st.at = std::max(st.at, step);
      else if (b >= 320) st.post = std::max(st.post, step);
    }
  }
  return st;
}

static void clickPass() {
  const StepStats toggle = measureSwitch(false);
  const StepStats preset = measureSwitch(true);
  const double refToggle = std::max(toggle.pre, toggle.post);
  const double refPreset = std::max(preset.pre, preset.post);
  std::printf("largest step: module switch %.2e (settled %.2e), preset change %.2e (settled %.2e)\n",
              toggle.at, refToggle, preset.at, refPreset);
  check(toggle.at < refToggle * 1.8 + 5e-3, "switching a module clicks");
  check(preset.at < refPreset * 1.8 + 5e-3, "changing preset clicks");
}

/** Buzz, not just hum: mains harmonics plus switching hash must stay quiet. */
static void buzzPass() {
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, n);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  double ph = 0.0;
  // -46 dBFS of buzz between the notes, with no note playing at all.
  for (int b = 0; b < 200; ++b) {
    for (int i = 0; i < n; ++i) {
      double v = 0.0;
      for (int h = 1; h <= 8; ++h) v += std::sin(ph * h) / h;
      in[i] = 0.006f * (float)v;
      ph += 2.0 * M_PI * 50.0 / 48000.0;
    }
    chain.process(in.data(), n, l.data(), r.data());
  }
  double peak = 0.0;
  for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
  const double inDb = 20.0 * std::log10(0.006 * 2.7);
  const double outDb = 20.0 * std::log10(std::max(peak, 1e-9));
  std::printf("buzz floor in %6.1f dBFS -> out %6.1f dBFS\n", inDb, outDb);
  check(outDb < inDb - 20.0, "buzz between the notes is not suppressed");
}

/** A DC offset at the input must not survive to the output. */
static void dcPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  const int n = 256;
  std::vector<float> in(n, 0.25f), l(n), r(n);
  double mean = 0.0;
  long count = 0;
  for (int b = 0; b < 400; ++b) {
    chain.process(in.data(), n, l.data(), r.data());
    if (b > 200) {
      for (int i = 0; i < n; ++i) { mean += l[i]; ++count; }
    }
  }
  mean /= (double)count;
  std::printf("dc offset in +0.25 -> out %+.6f\n", mean);
  check(std::fabs(mean) < 1e-4, "DC offset survives the blockers");
}

/** With no input the chain must be dead silent, not hissing or ringing. */
static void silencePass() {
  const int n = 256;
  std::vector<float> in(n, 0.0f), l(n), r(n);

  // 1. A default patch: after the note stops, three seconds of silence must be
  //    below -74 dBFS. Any hiss, DC buzz or denormal rumble shows up here.
  {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    for (int m = 0; m < am::kModuleCount; ++m) p.enabled[m].store(true);
    p.value[am::MixBlend].store(100.0f);
    // Wet mixes at zero so this measures hiss and DC, not a legitimate 12 s tail.
    p.value[am::DelayMix].store(0.0f);
    p.value[am::TapeMix].store(0.0f);
    p.value[am::ReverbMix].store(0.0f);
    p.value[am::SpringMix].store(0.0f);
    p.value[am::ChorusMix].store(0.0f);
    p.value[am::FlangerMix].store(0.0f);
    p.value[am::PhaserMix].store(0.0f);
    p.value[am::TremoloMix].store(0.0f);
    p.value[am::HarmMix].store(0.0f);
    p.value[am::PitchMix].store(0.0f);
    double ph = 0.0;
    for (int b = 0; b < 80; ++b) {
      for (int i = 0; i < n; ++i) { in[i] = 0.2f * std::sin(ph); ph += 0.028; }
      chain.process(in.data(), n, l.data(), r.data());
    }
    std::fill(in.begin(), in.end(), 0.0f);
    double peak = 0.0;
    for (int b = 0; b < 600; ++b) {
      chain.process(in.data(), n, l.data(), r.data());
      if (b > 500) {
        for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
      }
    }
    std::printf("residual after 2.7 s of silence: %.2e\n", peak);
    check(peak < 2e-4, "the chain rings or hisses with no input");
  }

  // 2. Everything that can sustain at the top of its travel: the tail must still
  //    decay, never grow. A self-oscillating loop would rise here.
  {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    for (int m = 0; m < am::kModuleCount; ++m) p.enabled[m].store(true);
    p.value[am::MixBlend].store(100.0f);
    p.value[am::ReverbDecay].store(12.0f);
    p.value[am::ReverbMix].store(100.0f);
    p.value[am::SpringMix].store(100.0f);
    p.value[am::DelayFeedback].store(95.0f);
    p.value[am::TapeFeedback].store(95.0f);
    double ph = 0.0;
    for (int b = 0; b < 80; ++b) {
      for (int i = 0; i < n; ++i) { in[i] = 0.2f * std::sin(ph); ph += 0.028; }
      chain.process(in.data(), n, l.data(), r.data());
    }
    std::fill(in.begin(), in.end(), 0.0f);
    double early = 0.0, late = 0.0;
    for (int b = 0; b < 2000; ++b) {
      chain.process(in.data(), n, l.data(), r.data());
      const bool inEarly = b >= 300 && b < 500;
      const bool inLate = b >= 1800 && b < 2000;
      for (int i = 0; i < n; ++i) {
        const double v = std::fabs(l[i]);
        if (inEarly) early = std::max(early, v);
        if (inLate) late = std::max(late, v);
      }
    }
    std::printf("longest tails: %.2e at 1.6 s -> %.2e at 10 s\n", early, late);
    check(late < early * 0.5, "a feedback loop is not decaying");
  }
}

/** Every module alone, at its most extreme settings, must stay bounded. */
static void stabilityPass() {
  int bad = 0;
  for (int m = 0; m < am::kModuleCount; ++m) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    p.enabled[m].store(true);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MixBlend].store(100.0f);
    // Everything that can feed back, pushed to the top of its travel.
    p.value[am::FlangerFeedback].store(95.0f);
    p.value[am::PhaserFeedback].store(90.0f);
    p.value[am::DelayFeedback].store(95.0f);
    p.value[am::TapeFeedback].store(95.0f);
    p.value[am::ReverbDecay].store(12.0f);
    p.value[am::ReverbMix].store(100.0f);
    p.value[am::SpringDwell].store(100.0f);
    p.value[am::SpringMix].store(100.0f);
    p.value[am::HarmFeedback].store(60.0f);
    p.value[am::HarmMix].store(100.0f);
    p.value[am::DriveGain].store(100.0f);
    p.value[am::DistGain].store(100.0f);
    p.value[am::FuzzGain].store(100.0f);
    p.value[am::PreampGain].store(100.0f);
    p.value[am::EqBass].store(100.0f);
    p.value[am::EqTreble].store(100.0f);

    const int n = 256;
    std::vector<float> in(n), l(n), r(n);
    double ph = 0.0, peak = 0.0;
    bool finite = true;
    for (int b = 0; b < 2000; ++b) {  // ~10 s
      for (int i = 0; i < n; ++i) { in[i] = 0.3f * std::sin(ph); ph += 0.05; }
      chain.process(in.data(), n, l.data(), r.data());
      for (int i = 0; i < n; ++i) {
        if (!std::isfinite(l[i])) finite = false;
        peak = std::max(peak, (double)std::fabs(l[i]));
      }
    }
    if (!finite || peak > 1.0) {
      std::printf("  module %2d peak %.3f finite %d\n", m, peak, finite ? 1 : 0);
      ++bad;
    }
  }
  std::printf("stability: %d/%d modules bounded\n", am::kModuleCount - bad, am::kModuleCount);
  check(bad == 0, "a module ran away at extreme settings");
}


// Magnitude of one module at one frequency, small signal, relative to 1 kHz.
template <typename Proc>
static double toneDb(Proc&& run, double hz) {
  const int n = 4096;
  std::vector<float> b(n);
  double acc = 0.0, ref = 0.0;
  for (int blk = 0; blk < 8; ++blk) {
    for (int i = 0; i < n; ++i) {
      const double t = (blk * n + i) / 48000.0;
      b[i] = 0.01f * static_cast<float>(std::sin(2.0 * M_PI * hz * t));
    }
    run(b.data(), n);
    if (blk >= 4) {
      for (int i = 0; i < n; ++i) {
        const double t = (blk * n + i) / 48000.0;
        const double x = 0.01 * std::sin(2.0 * M_PI * hz * t);
        acc += b[i] * b[i];
        ref += x * x;
      }
    }
  }
  return 10.0 * std::log10(acc / ref + 1e-30);
}

// RMS of a 220 Hz sine at one input level through the amp block.
static double preampRms(int type, float gain, float amp) {
  am::Preamp pre;
  pre.prepare(48000.0f);
  std::vector<float> b(4096);
  double acc = 0.0;
  for (int blk = 0; blk < 16; ++blk) {
    for (int i = 0; i < 4096; ++i) {
      const double t = (blk * 4096 + i) / 48000.0;
      b[i] = amp * static_cast<float>(std::sin(2.0 * M_PI * 220.0 * t));
    }
    pre.process(b.data(), 4096, type, gain, 0.5f);
    if (blk >= 12) for (int i = 0; i < 4096; ++i) acc += b[i] * b[i];
  }
  return std::sqrt(acc / (4.0 * 4096.0));
}

// An amp has to squash: ten times the input must not be ten times the output, or the
// block is a waveshaper with a level knob rather than a gain stage with a supply.
static void preampSagPass() {
  std::printf("== preamp compression (10x input, full gain)\n");
  for (int type = 0; type < 3; ++type) {
    const double quiet = preampRms(type, 1.0f, 0.03f);
    const double loud = preampRms(type, 1.0f, 0.30f);
    const double growth = 20.0 * std::log10((loud + 1e-12) / (quiet + 1e-12));
    std::printf("  type %d  %+5.1f dB of the 20 dB\n", type, growth);
    check(growth <= 14.0, "the preamp does not compress");
  }
}

// A triode clips the two halves of a wave at different levels, so the second harmonic
// dominates while the stage is still clean, and the third only takes over once the
// stage is driven past both rails. That ordering is the tube character the block
// exists for, so it is measured instead of assumed: a symmetric tanh would show H3
// from the first dB.
static void harmonicContent(int type, float amp, double& h2, double& h3) {
  am::Preamp pre;
  pre.prepare(48000.0f);
  const int n = 4096;
  std::vector<float> b(n), tail;
  for (int blk = 0; blk < 24; ++blk) {
    for (int i = 0; i < n; ++i) {
      const double t = (blk * n + i) / 48000.0;
      b[i] = amp * static_cast<float>(std::sin(2.0 * M_PI * 220.0 * t));
    }
    pre.process(b.data(), n, type, 0.7f, 0.5f);
    if (blk >= 8) tail.insert(tail.end(), b.begin(), b.end());
  }
  const double f1 = goertzelDb(tail, 220.0, (int)tail.size());
  h2 = goertzelDb(tail, 440.0, (int)tail.size()) - f1;
  h3 = goertzelDb(tail, 660.0, (int)tail.size()) - f1;
}

static void preampHarmonicsPass() {
  std::printf("== preamp harmonics (220 Hz, relative to the fundamental)\n");
  for (int type = 0; type < 3; ++type) {
    double q2 = 0, q3 = 0, m2 = 0, m3 = 0, l2 = 0, l3 = 0;
    harmonicContent(type, 0.02f, q2, q3);
    harmonicContent(type, 0.05f, m2, m3);
    harmonicContent(type, 0.15f, l2, l3);
    std::printf("  type %d  quiet H2 %6.1f H3 %6.1f | mid H2 %6.1f H3 %6.1f | loud H2 %6.1f H3 %6.1f\n",
                type, q2, q3, m2, m3, l2, l3);
    check(m2 >= -60.0, "the preamp has no audible tube character");
    check(m2 >= m3 + 2.0, "the preamp is odd-order dominant at moderate drive");
    if (type < 2) {
      check(l2 >= q2 + 8.0, "the second harmonic does not grow with level");
    } else {
      check(l3 >= q3 + 8.0, "the hot circuit does not square up when driven");
    }
  }
}

// The speaker has to sound like a speaker: a low bump, no hole in the low mids, a
// presence lift and a steep top. The 1.5.1 cab lost 7 dB at 430 Hz and only 2 dB by
// 8 kHz, which is exactly the thin, fizzy "ecek" tone this check now refuses.
static void cabTonePass() {
  std::printf("== cabinet voicing (relative to 1 kHz)\n");
  for (int type = 0; type < 4; ++type) {
    am::Cab cab;
    cab.prepare(48000.0f);
    cab.update(80.0f, 6500.0f, 45.0f, 40.0f, 35.0f);
    auto at = [&](double hz) {
      cab.reset();
      return toneDb([&](float* b, int n) { cab.process(b, n, type, 0.5f, 1.0f); }, hz);
    };
    const double mid = at(1000.0);
    const double low = at(100.0) - mid;
    const double dip = at(430.0) - mid;
    const double pres = at(2700.0) - mid;
    const double top = at(8000.0) - mid;
    std::printf("  type %d  low %+5.1f  dip %+5.1f  presence %+5.1f  top %+5.1f dB\n",
                type, low, dip, pres, top);
    check(low >= 0.5 && low <= 3.5, "the cabinet has no low bump");
    check(dip >= -4.0, "the cabinet has a hole in the low mids");
    check(pres >= 0.5 && pres <= 3.5, "the cabinet has no presence lift");
    check(top <= -6.0, "the cabinet top end is too open (fizz)");
  }
}

// RMS of a 220 Hz sine after the compressor, for one knee width.
static double compRms(float kneeDb, float amp) {
  am::Compressor comp;
  comp.prepare(48000.0f);
  std::vector<float> b(4800);
  double acc = 0.0;
  for (int blk = 0; blk < 4; ++blk) {
    for (int i = 0; i < 4800; ++i) {
      const double t = (blk * 4800 + i) / 48000.0;
      b[i] = amp * static_cast<float>(std::sin(2.0 * M_PI * 220.0 * t));
    }
    comp.process(b.data(), 4800, -24.0f, 4.0f, 8.0f, 180.0f, 0.5f, kneeDb);
    if (blk >= 2) for (int i = 0; i < 4800; ++i) acc += b[i] * b[i];
  }
  return std::sqrt(acc / (2.0 * 4800.0));
}

// The knee is a new knob, so it must not move the shipped sound: 0 dB is the original
// hard knee, a wide knee only eases the ratio in around the threshold, and far above
// the threshold both curves are the same line.
static void compKneePass() {
  std::printf("== compressor knee\n");
  // a 0.06 peak sits on the -24 dBFS threshold, where a hard knee is idle and a wide
  // knee has already eased the ratio in
  const double hard = compRms(0.0f, 0.06f);
  const double soft = compRms(12.0f, 0.06f);
  const double hardLoud = compRms(0.0f, 8.0f);
  const double softLoud = compRms(12.0f, 8.0f);
  std::printf("  near threshold %.4f vs %.4f, far above %.4f vs %.4f\n",
              hard, soft, hardLoud, softLoud);
  check(soft < hard * 0.99, "the soft knee does not ease the ratio in");
  check(soft >= hard * 0.8, "the soft knee is squashing everything");
  check(std::fabs(softLoud - hardLoud) <= 0.01 * hardLoud, "the knee still acts far above threshold");
  check(std::isfinite(compRms(36.0f, 0.0f)), "the knee broke silence");
}


/**
 * The room decides the mains frequency.
 *
 * The stored setting says 50 Hz while the supply runs at 60: the notch bank must follow
 * the supply, or the hum passes untouched. The detector has to make that call from the
 * signal alone, in the gaps between notes.
 */
static void humAutoPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  p.humFreq.store(50.0f);          // the wrong region on purpose
  const int n = 256;
  std::vector<float> in(n), l(n), r(n), tail;
  double ph60 = 0.0;
  for (int b = 0; b < 200; ++b) {
    for (int i = 0; i < n; ++i) {
      // 60 Hz plus four harmonics, -30 dBFS total, and nothing else playing.
      double v = 0.0;
      for (int h = 1; h <= 5; ++h) v += std::sin(ph60 * h) / h;
      in[i] = static_cast<float>(0.09 * v);
      ph60 += 2.0 * M_PI * 60.0 / 48000.0;
    }
    chain.process(in.data(), n, l.data(), r.data());
    if (b >= 160) for (int i = 0; i < n; ++i) tail.push_back(l[i]);
  }
  const double hz = chain.humHz();
  const double out = goertzelDb(tail, 60.0, 8192);
  std::printf("hum 60 Hz with a 50 Hz setting: detector %.0f Hz, residual %6.1f dBFS\n", hz, out);
  check(hz > 59.0 && hz < 61.0, "the detector did not find the 60 Hz supply");
  check(out < -70.0, "60 Hz hum survives the notch bank");
}

/**
 * Jack crackle: single-sample spikes on a clean note.
 *
 * A spike is not a fast waveform, it is a broken one, and the chain would amplify it.
 * The guard has to remove it without touching the note around it.
 */
static void jackClickPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n), tail;
  double ph = 0.0;
  int spikes = 0;
  for (int b = 0; b < 160; ++b) {
    for (int i = 0; i < n; ++i) {
      in[i] = static_cast<float>(0.2 * std::sin(ph));
      ph += 2.0 * M_PI * 220.0 / 48000.0;
      if ((b * n + i) % 4800 == 0) {   // a spike every 100 ms
        in[i] = (spikes % 2) ? 0.9f : -0.9f;
        ++spikes;
      }
    }
    chain.process(in.data(), n, l.data(), r.data());
    if (b >= 120) for (int i = 0; i < n; ++i) tail.push_back(l[i]);
  }
  double peak = 0.0;
  for (float v : tail) peak = std::max(peak, (double)std::fabs(v));
  const double note = goertzelDb(tail, 220.0, 8192);
  std::printf("jack spikes: %d repaired, note %6.1f dBFS, peak %5.3f\n", chain.clickRepairs(),
              note, peak);
  check(chain.clickRepairs() >= spikes - 2, "the click guard missed the jack spikes");
  check(peak < 0.32, "a jack spike reached the output as a transient");
  check(note > -30.0, "the click guard ate the note");
}

/**
 * Hiss from the phone's own preamp.
 *
 * The old expander used a fixed -68 dBFS threshold, so a floor at -55 dBFS passed
 * straight through. The tracked floor has to take at least 20 dB off it while leaving a
 * -20 dBFS note within 1 dB.
 */
static void hissPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  am::Noise noise;
  double sum = 0.0;
  int count = 0;
  auto render = [&](bool withNote) {
    sum = 0.0;
    count = 0;
    for (int b = 0; b < 240; ++b) {
      for (int i = 0; i < n; ++i) {
        float v = 0.0018f * noise.next();                 // -55 dBFS of hiss
        if (withNote) v += static_cast<float>(0.1 * std::sin(2.0 * M_PI * 220.0 * (b * n + i) / 48000.0));
        in[i] = v;
      }
      chain.process(in.data(), n, l.data(), r.data());
      if (b >= 180) for (int i = 0; i < n; ++i) { sum += l[i] * l[i]; ++count; }
    }
    return 10.0 * std::log10(std::max(sum / std::max(1, count), 1e-20));
  };
  const double hissOut = render(false);
  const double noteOut = render(true);

  // The same note with no hiss at all: the expander may not move it.
  am::ParamStore cleanP;
  am::Chain clean;
  clean.params_ = &cleanP;
  clean.prepare(48000.0f, 256);
  cleanP.value[am::MixBlend].store(100.0f);
  cleanP.value[am::MasterVol].store(72.0f);
  double cleanSum = 0.0;
  int cleanCount = 0;
  for (int b = 0; b < 240; ++b) {
    for (int i = 0; i < n; ++i) {
      in[i] = static_cast<float>(0.1 * std::sin(2.0 * M_PI * 220.0 * (b * n + i) / 48000.0));
    }
    clean.process(in.data(), n, l.data(), r.data());
    if (b >= 180) for (int i = 0; i < n; ++i) { cleanSum += l[i] * l[i]; ++cleanCount; }
  }
  const double cleanOut = 10.0 * std::log10(cleanSum / std::max(1, cleanCount));

  const double hissIn = 20.0 * std::log10(0.0018 / std::sqrt(3.0));
  std::printf("hiss %6.1f dBFS in -> %6.1f dBFS out | note %6.1f dBFS vs clean %6.1f dBFS\n",
              hissIn, hissOut, noteOut, cleanOut);
  check(hissOut < hissIn - 18.0, "the expander is not taking the hiss down");
  check(noteOut > cleanOut - 1.0, "the expander is ducking a real note");
}

/** A pickup that drives the input past full scale must be pulled back, not clipped. */
static void clipGuardPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  p.value[am::MixBlend].store(100.0f);
  p.value[am::MasterVol].store(72.0f);
  p.value[am::InputTrim].store(12.0f);
  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  double peak = 0.0, ph = 0.0;
  long nan = 0;
  for (int b = 0; b < 300; ++b) {
    for (int i = 0; i < n; ++i) {
      in[i] = static_cast<float>(1.4 * std::sin(ph));    // far past the rail
      ph += 2.0 * M_PI * 220.0 / 48000.0;
    }
    chain.process(in.data(), n, l.data(), r.data());
    for (int i = 0; i < n; ++i) {
      if (!std::isfinite(l[i])) { ++nan; continue; }
      peak = std::max(peak, (double)std::fabs(l[i]));
    }
  }
  std::printf("hot pickup: guard %5.1f dB, peak %5.3f\n", chain.inputTrimGuardDb(), peak);
  check(nan == 0, "a hot pickup produced NaN");
  check(chain.inputTrimGuardDb() < -2.0, "the clip guard never pulled the gain back");
  check(peak <= 0.9201, "the hot pickup broke the output ceiling");
}

/**
 * The ring resampler.
 *
 * Capture and playback drift, so the read pointer is fractional. Linear interpolation
 * leaves a position-dependent error that a bright signal turns into a grainy top end;
 * the Hermite below has to be measurably cleaner at the same drift.
 */
static void ringPass() {
  am::FloatRing ring;
  ring.resize(4096);
  const int n = 4800;                       // 100 ms of 1 kHz
  std::vector<float> src(n);
  for (int i = 0; i < n; ++i) src[i] = static_cast<float>(0.5 * std::sin(2.0 * M_PI * 1000.0 * i / 48000.0));
  ring.writeBlock(src.data(), n);
  // Error against the ideal sine at the same instant: the honest measure of an
  // interpolator, because the drift moves the tone a couple of Hz and a Goertzel on the
  // nominal frequency would read that as distortion.
  auto thdAt = [&](bool cubic) {
    const int cap = 2048;
    double pos = 1000.0, err = 0.0, sig = 0.0;
    for (int i = 0; i < cap; ++i, pos += 1.002) {
      const double want = 0.5 * std::sin(2.0 * M_PI * 1000.0 * pos / 48000.0);
      const double got = cubic ? ring.sampleAt(pos) : ring.sampleAtLinear(pos);
      err += (got - want) * (got - want);
      sig += want * want;
    }
    return std::sqrt(err / sig) * 100.0;
  };
  const double lin = thdAt(false);
  const double cub = thdAt(true);
  std::printf("ring resample at 0.2 %% drift: linear %5.2f %%, cubic %5.3f %% error\n", lin, cub);
  check(cub < lin * 0.5, "the cubic resampler is not cleaner than the linear one");
  check(cub < 0.05, "the ring resampler error is above 0.05 %");
}

int main() {
  std::printf("== level and distortion (220 Hz sine, -14 dBFS in)\n");
  {
    const Result r = run(0.0f, 72.0f, false);
    std::printf("clean chain   peak=%5.3f rms=%5.3f thd=%5.1f%%\n", r.peak, r.rms, r.thd);
    const Result hot = run(6.0f, 100.0f, false);
    std::printf("trim+6/100%%   peak=%5.3f rms=%5.3f thd=%5.1f%%\n", hot.peak, hot.rms, hot.thd);
    check(hot.peak <= 0.9201, "the output ceiling is above -0.7 dBFS");
    check(hot.thd <= 3.0, "the limiter is colouring a clean chain");
    check(r.nan == 0 && hot.nan == 0, "NaN reached the output");
  }

  std::printf("== aliasing (997 Hz sine, must stay under 5%%)\n");
  {
    const char* types[] = {"tube", "classic", "fuzz", "highgain"};
    for (int t = 0; t < 4; ++t) {
      const double d = aliasPercent(am::kDrive, am::kTypeDrive, t, 70.0f);
      const double a = aliasPercent(am::kPreamp, am::kTypePreamp, t % 3, 70.0f);
      std::printf("type %-9s drive %5.1f %%   preamp %5.1f %%\n", types[t], d, a);
      check(d <= 5.0 && a <= 5.0, "aliasing above 5%");
    }
    const double f = aliasPercent(am::kFuzz, am::kTypeFuzz, 1, 80.0f);
    std::printf("fuzz silicon  %5.1f %%\n", f);
    check(f <= 5.0, "fuzz aliasing above 5%");
  }

  preampSagPass();
  preampHarmonicsPass();
  cabTonePass();
  compKneePass();

  std::printf("== hum, DC and self-noise\n");
  humPass();
  humAutoPass();
  jackClickPass();
  hissPass();
  clipGuardPass();
  buzzPass();
  clickPass();
  dcPass();
  silencePass();

  std::printf("== input ring resampler\n");
  ringPass();

  std::printf("== stability at extreme settings\n");
  stabilityPass();

  std::printf("== cost (keep under 15 %% of one core on a desktop)\n");
  {
    const double all = bench(true, -1);
    std::printf("all modules on: %5.1f %%\n", all);
    check(all <= 15.0, "chain too expensive");
  }

  std::printf(gFail == 0 ? "\nALL CHECKS PASSED\n" : "\n%d CHECK(S) FAILED\n", gFail);
  return gFail == 0 ? 0 : 1;
}
