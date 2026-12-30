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
  // The window needs N samples; the loop above keeps 60 blocks of 256 = 15360, which used
  // to read 1024 samples before the vector and only survived by heap luck.
  if (static_cast<int>(buf.size()) < N) buf.insert(buf.begin(), N - buf.size(), 0.0);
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
 * A pinned mains frequency.
 *
 * The owner reported "grounding": a buzz the notch did not remove. Two faults: the notch
 * bank waited for the detector to be sure, and the detector needs a quiet passage a player
 * holding a chord never gives it; and a pinned 50 Hz was overridden by the detector's own
 * estimate. A pure 100 Hz buzz isolates the bank - the fixed 75 Hz high-pass passes it and
 * the 50/60 Hz detector has nothing to confirm - so auto leaves it and a pin removes it.
 */
static void humPinnedPass() {
  const int n = 256;
  const int blocks = 160;
  auto run = [&](bool enabled, bool pinned) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, n);
    p.value[am::MixBlend].store(100.0f);
    p.value[am::MasterVol].store(72.0f);
    p.humNotch.store(enabled);
    p.humFreq.store(50.0f);
    p.humDepth.store(1.0f);
    p.humPinned.store(pinned);
    std::vector<float> in(n), l(n), r(n), tail;
    // Bin-exact frequencies (8192 samples at 48 kHz is 5.859 Hz a bin): the note at bin 40
    // keeps the denoise open, the buzz at bin 17 is far enough away that the note's
    // leakage lands 60 dB down, and the notch at 100 Hz covers bin 17.
    const double noteHz = 40.0 * 48000.0 / 8192.0;
    const double buzzHz = 17.0 * 48000.0 / 8192.0;
    double phN = 0.0, phB = 0.0;
    for (int b = 0; b < blocks; ++b) {
      for (int i = 0; i < n; ++i) {
        in[i] = 0.00316f * static_cast<float>(std::sin(phB)) +   // -50 dBFS of buzz
                0.2f * static_cast<float>(std::sin(phN));        // -14 dBFS of note
        phB += 2.0 * M_PI * buzzHz / 48000.0;
        phN += 2.0 * M_PI * noteHz / 48000.0;
      }
      chain.process(in.data(), n, l.data(), r.data());
      if (b >= 120) for (int i = 0; i < n; ++i) tail.push_back(l[i]);
    }
    return goertzelDb(tail, buzzHz, 8192);
  };
  const double offDb = run(false, false);
  const double autoDb = run(true, false);
  const double pinnedDb = run(true, true);
  std::printf("hum 100 Hz: notch off %6.1f, auto %6.1f, pinned %6.1f dBFS\n", offDb, autoDb,
              pinnedDb);
  check(pinnedDb < offDb - 12.0, "a pinned mains frequency is not notched");
  check(autoDb > offDb - 6.0, "auto notches a frequency the detector never confirmed");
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
  // A click is a step that is large *for the level it happens at*: a hot distorted
  // patch has a steep waveform of its own, so the step is normalised by the loudest
  // sample of the same block. Comparing raw steps across a patch change measured the
  // new patch's amplitude, not a discontinuity.
  // A click is a kink, not a slope: the second difference of a waveform is tiny even
  // when the waveform itself is steep (a clipped 220 Hz at 48 kHz moves 8e-4 of its own
  // peak per sample squared), while an instant gain jump spikes it. Comparing raw
  // first differences across a patch change measured the new patch's amplitude instead.
  double winStep = 0.0, winPeak = 1e-9, postStep = 0.0, postPeak = 1e-9;
  double prev = 0.0, prev2 = 0.0;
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
    double blockPeak = 0.0;
    for (int i = 0; i < n; ++i) blockPeak = std::max(blockPeak, (double)std::fabs(l[i]));
    for (int i = 0; i < n; ++i) {
      const double step = have ? std::fabs(l[i] - 2.0 * prev + prev2) : 0.0;
      prev2 = prev;
      prev = l[i];
      have = true;
      if (b < switchBlock - 20) {
        st.pre = std::max(st.pre, step);
      } else if (b >= switchBlock && b < switchBlock + 20) {
        winStep = std::max(winStep, step);
        winPeak = std::max(winPeak, blockPeak);
      } else if (b >= 320) {
        postStep = std::max(postStep, step);
        postPeak = std::max(postPeak, blockPeak);
      }
    }
  }
  st.at = winStep / winPeak;
  st.post = postStep / postPeak;
  return st;
}

static void clickPass() {
  const StepStats toggle = measureSwitch(false);
  const StepStats preset = measureSwitch(true);
  const double refToggle = std::max(toggle.pre, toggle.post);
  const double refPreset = std::max(preset.pre, preset.post);
  std::printf("largest step: module switch %.2e (settled %.2e), preset change %.3f (settled %.3f) of the block peak\n",
              toggle.at, refToggle, preset.at, refPreset);
  check(toggle.at < refToggle * 1.8 + 5e-3, "switching a module clicks");
  // A clipped waveform's curvature stays under 1 % of its peak; a gain jump is far above.
  check(preset.at < 0.02, "changing preset clicks");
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
    cab.update(80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 2.0f, 0.0f, 30.0f, 20.0f);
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
    comp.process(b.data(), 4800, -24.0f, 4.0f, 8.0f, 180.0f, 0.5f, kneeDb, 0.0f);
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

/**
 * "Suara grounding yang berisik di fuzz dan dist": a high-gain pedal amplifies whatever
 * the input stage left, so the tail after a note has to be muted after the pedal, not
 * only before it - and a note, including its decay, must come through untouched.
 */
static void driveNoisePass() {
  struct Out { double note, tail; };
  auto run = [](int module, int noiseMode, double decayRate) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    p.value[am::MixBlend].store(100.0f);
    p.value[am::MasterVol].store(72.0f);
    p.noiseMode.store(noiseMode);
    for (int m = 0; m < am::kModuleCount; ++m) p.enabled[m].store(m == module);
    p.enabled[am::kGlobal].store(true);
    const int n = 256;
    std::vector<float> in(n), l(n), r(n);
    am::Noise noise;
    double noteSum = 0.0, tailSum = 0.0;
    long noteN = 0, tailN = 0;
    double ph = 0.0;
    for (int b = 0; b < (int)(48000.0 * 2.0 / n); ++b) {
      for (int i = 0; i < n; ++i) {
        const double t = (double)(b * n + i) / 48000.0;
        // mains hum with six harmonics, plus the room's hiss
        double v = 0.0;
        for (int h = 1; h <= 6; ++h) v += 0.01 / h * std::sin(2.0 * M_PI * 50.0 * h * t);
        v += 0.0018 * noise.next();
        if (t < 1.0) v += 0.1 * std::exp(-t * decayRate) * std::sin(ph);
        in[i] = (float)v;
        ph += 2.0 * M_PI * 196.0 / 48000.0;
      }
      chain.process(in.data(), n, l.data(), r.data());
      const double t = (double)(b * n) / 48000.0;
      for (int i = 0; i < n; ++i) {
        if (t > 0.30 && t < 0.95) { noteSum += double(l[i]) * l[i]; ++noteN; }
        if (t > 1.25 && t < 1.75) { tailSum += double(l[i]) * l[i]; ++tailN; }
      }
    }
    return Out{10.0 * std::log10(noteSum / std::max(1L, noteN) + 1e-24),
               10.0 * std::log10(tailSum / std::max(1L, tailN) + 1e-24)};
  };

  const Out fuzzOff = run(am::kFuzz, 0, 0.0);
  const Out fuzzOn = run(am::kFuzz, 1, 0.0);
  const Out distOn = run(am::kDist, 1, 0.0);
  const Out fuzzDecayOff = run(am::kFuzz, 0, 1.1);
  const Out fuzzDecayOn = run(am::kFuzz, 1, 1.1);
  std::printf("drive noise: fuzz tail %6.1f -> %6.1f dBFS | dist tail %6.1f dBFS | "
              "note %+5.1f dB | decay %+5.1f dB\n",
              fuzzOff.tail, fuzzOn.tail, distOn.tail, fuzzOn.note - fuzzOff.note,
              fuzzDecayOn.note - fuzzDecayOff.note);
  check(fuzzOn.tail < -100.0, "the noise behind a fuzz is not muted between notes");
  check(distOn.tail < -100.0, "the noise behind the distortion is not muted between notes");
  check(std::fabs(fuzzOn.note - fuzzOff.note) < 1.0, "the post-drive stage moves a note");
  check(std::fabs(fuzzDecayOn.note - fuzzDecayOff.note) < 1.5, "the post-drive stage chops a decay");
}

/**
 * A pickup that drives the ADC past full scale must be pulled back, not clipped.
 *
 * The guard works on what the converter hands us, so the waveform is flat-topped: a
 * sine that merely passes through the rail is not an overload, and the trim no longer
 * sits in front of this stage (it is clean gain added after the conditioning).
 */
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
      const double s = 1.6 * std::sin(ph);                // the converter clips this
      in[i] = static_cast<float>(std::max(-1.0, std::min(1.0, s)));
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

  // A normal pickup must never be pulled back: the guard belongs to the overload only.
  am::ParamStore q;
  am::Chain clean;
  clean.params_ = &q;
  clean.prepare(48000.0f, 256);
  q.value[am::MixBlend].store(100.0f);
  q.value[am::MasterVol].store(72.0f);
  double cph = 0.0;
  for (int b = 0; b < 300; ++b) {
    for (int i = 0; i < n; ++i) {
      in[i] = static_cast<float>(0.5 * std::sin(cph));    // -6 dBFS, a loud but clean note
      cph += 2.0 * M_PI * 220.0 / 48000.0;
    }
    clean.process(in.data(), n, l.data(), r.data());
  }
  std::printf("clean -6 dBFS pickup: guard %5.1f dB\n", clean.inputTrimGuardDb());
  check(clean.inputTrimGuardDb() > -0.1, "the clip guard is ducking a clean pickup");
}

/**
 * The owner's report: "input raised, always noisy, and the sound is short".
 *
 * The trim used to sit in front of every cleaner, so it multiplied the phone's own
 * hiss before the adaptive expander could measure it; the floor tracking then hit its
 * -50 dBFS ceiling and stopped ducking, and +18 dB of input bought +42 dB of noise.
 * The contract now: the trim raises the note by exactly its own dB and the noise by no
 * more, so the gap between them never shrinks.
 */
static void inputGainPass() {
  struct Measure { double noise; double note; };
  auto measure = [](float trimDb) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(72.0f);
    p.humNotch.store(true);
    p.humFreq.store(50.0f);
    p.value[am::InputTrim].store(trimDb);
    const int n = 512;
    std::vector<float> in(n), l(n), r(n);
    unsigned seed = 4242u;
    double sum = 0.0;
    long counted = 0;
    for (int b = 0; b < 300; ++b) {
      for (int i = 0; i < n; ++i) {
        seed = seed * 1664525u + 1013904223u;
        in[i] = (static_cast<float>((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.00178f;  // -55 dBFS
      }
      chain.process(in.data(), n, l.data(), r.data());
      if (b > 200) for (int i = 0; i < n; ++i) { sum += static_cast<double>(l[i]) * l[i]; ++counted; }
    }
    const double noise = 10.0 * std::log10(sum / counted + 1e-24);

    am::ParamStore q;
    am::Chain tone;
    tone.params_ = &q;
    tone.prepare(48000.0f, 512);
    q.enabled[am::kGlobal].store(true);
    q.value[am::MasterVol].store(72.0f);
    q.humNotch.store(true);
    q.humFreq.store(50.0f);
    q.value[am::InputTrim].store(trimDb);
    double ph = 0.0, peak = 0.0;
    for (int b = 0; b < 120; ++b) {
      for (int i = 0; i < n; ++i) {
        in[i] = static_cast<float>(0.0316 * std::sin(ph));   // -30 dBFS
        ph += 2.0 * M_PI * 220.0 / 48000.0;
      }
      tone.process(in.data(), n, l.data(), r.data());
      if (b > 60) for (int i = 0; i < n; ++i) peak = std::max(peak, static_cast<double>(std::fabs(l[i])));
    }
    return Measure{noise, 20.0 * std::log10(peak + 1e-12)};
  };

  const Measure base = measure(0.0f);
  const Measure hot = measure(18.0f);
  const double noiseRise = hot.noise - base.noise;
  const double noteRise = hot.note - base.note;
  const double snr = hot.note - hot.noise;
  std::printf("input +18 dB: note %+.1f dB, noise %+.1f dB, gap %.1f dB (at 0 dB: %.1f dB)\n",
              noteRise, noiseRise, snr, base.note - base.noise);
  check(noteRise > 16.5 && noteRise < 19.5, "the input trim does not deliver its own dB");
  check(noiseRise <= noteRise + 1.5, "raising the input raises the noise more than the note");
  // The bed is only 25 dB under the note at the converter; the expander has to buy the
  // rest. Before the fix this gap collapsed to about 11 dB at +18 dB of input.
  check(snr >= 50.0, "the noise sits less than 50 dB under the note at full input gain");

  // The same order bug ate the attack: the click repair judges a spike against an
  // absolute 0.05 limit, so a pick attack that had been multiplied by the trim looked
  // like a click and was replaced by a straight line - the note started late and read
  // as "short". The repair now sees the converter's own level, so the trim cannot
  // trigger it.
  auto repairs = [](float trimDb) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(72.0f);
    p.value[am::InputTrim].store(trimDb);
    const int n = 512;
    std::vector<float> in(n), l(n), r(n);
    double t = 0.0, ph = 0.0;
    for (int b = 0; b < 40; ++b) {
      for (int i = 0; i < n; ++i, t += 1.0 / 48000.0) {
        const double atk = t < 0.003 ? t / 0.003 : std::exp(-(t - 0.003) / 0.25);
        in[i] = static_cast<float>(0.1 * atk * (std::sin(ph) + 0.5 * std::sin(2.0 * ph)));
        ph += 2.0 * M_PI * 110.0 / 48000.0;
      }
      chain.process(in.data(), n, l.data(), r.data());
    }
    return chain.clickRepairs();
  };
  const int flatRepairs = repairs(0.0f);
  const int hotRepairs = repairs(18.0f);
  std::printf("pick attack repairs: %d at 0 dB, %d at +18 dB\n", flatRepairs, hotRepairs);
  check(hotRepairs == 0 && flatRepairs == 0, "the click repair ate a pick attack");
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

/**
 * The IR cabinet: the partitioned convolution must equal a brute-force FIR, must keep the
 * level at 1 kHz whatever the impulse, and must refuse a hostile one.
 */
static void irPass() {
  am::CabinetIr ir;
  const int taps = 2000;
  std::vector<float> h(taps);
  float lp = 0.0f;
  unsigned seed = 12345u;
  for (int i = 0; i < taps; ++i) {
    seed = seed * 1664525u + 1013904223u;
    const float noise = static_cast<float>((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f;
    lp += 0.25f * (noise - lp);
    h[i] = lp * std::exp(-static_cast<float>(i) / 260.0f);
  }
  check(ir.queue(h.data(), taps, 48000.0f), "a normal impulse was refused");
  check(ir.prepareQueued(48000.0f), "the impulse did not prepare");
  check(ir.taps() >= taps, "the prepared impulse is shorter than the source");

  const int total = 8192;
  std::vector<float> in(total), out(total);
  for (int i = 0; i < total; ++i) {
    in[i] = 0.3f * static_cast<float>(std::sin(2.0 * M_PI * 220.0 * i / 48000.0)) + 0.05f * h[i % taps];
  }
  out = in;
  for (int i = 0; i < total; i += am::CabinetIr::kBlock) {
    ir.process(&out[i], std::min(am::CabinetIr::kBlock, total - i), 1.0f);
  }

  // Reference: direct convolution with the same 1 kHz normalisation, shifted by the
  // documented block latency.
  float re = 0.0f, im = 0.0f;
  for (int i = 0; i < taps; ++i) {
    const float w = 2.0f * am::kPi * 1000.0f * static_cast<float>(i) / 48000.0f;
    re += h[i] * std::cos(w);
    im -= h[i] * std::sin(w);
  }
  const float g = 1.0f / std::sqrt(re * re + im * im);
  const int lat = am::CabinetIr::kBlock;
  double err = 0.0, sig = 0.0;
  for (int i = lat + 256; i < total; ++i) {
    float acc = 0.0f;
    for (int k = 0; k < taps && k <= i - lat; ++k) acc += in[i - lat - k] * h[k] * g;
    err += (out[i] - acc) * (out[i] - acc);
    sig += acc * acc;
  }
  const double rel = std::sqrt(err / sig) * 100.0;
  std::printf("cabinet IR %d taps, latency %d samples (%.2f ms), error %.5f %%\n", ir.taps(), lat,
              1000.0 * lat / 48000.0, rel);
  check(rel < 0.5, "the partitioned convolution does not match a direct FIR");
  check(lat * 1000.0 / 48000.0 < 4.0, "the IR latency is above 4 ms");

  // Level at 1 kHz is the contract between impulses: swapping one for another must not
  // move the patch's volume.
  std::vector<float> tone(24000), wet(24000);
  for (int i = 0; i < 24000; ++i) tone[i] = 0.5f * static_cast<float>(std::sin(2.0 * M_PI * 1000.0 * i / 48000.0));
  wet = tone;
  for (int i = 0; i < 24000; i += am::CabinetIr::kBlock) {
    ir.process(&wet[i], std::min(am::CabinetIr::kBlock, 24000 - i), 1.0f);
  }
  double a = 0.0, b = 0.0;
  for (int i = 12000; i < 24000; ++i) {
    a += static_cast<double>(tone[i]) * tone[i];
    b += static_cast<double>(wet[i]) * wet[i];
  }
  const double db = 10.0 * std::log10(b / a);
  std::printf("1 kHz through the IR: %+.2f dB\n", db);
  check(std::fabs(db) < 0.5, "the IR normalisation does not hold the level at 1 kHz");

  // The tail must die: a cab IR is 40 ms, not a reverb.
  std::vector<float> quiet(8192, 0.0f);
  for (int i = 0; i < 8192; i += am::CabinetIr::kBlock) ir.process(&quiet[i], am::CabinetIr::kBlock, 1.0f);
  // Past the impulse length plus the block latency the output must be silent.
  float tail = 0.0f;
  for (int i = 4096; i < 8192; ++i) tail = std::max(tail, std::fabs(quiet[i]));
  std::printf("tail 42 ms after the input stops: %.2e\n", tail);
  check(tail < 1.0e-4f, "the IR rings after its own length");

  // Hostile impulses are refused instead of being convolved.
  am::CabinetIr bad;
  std::vector<float> nan(64, 0.1f);
  nan[10] = std::nanf("");
  check(!bad.queue(nan.data(), 64, 48000.0f), "an impulse with NaN was accepted");
  std::vector<float> zero(64, 0.0f);
  check(!bad.queue(zero.data(), 64, 48000.0f), "an all-zero impulse was accepted");

  // And the block itself: a loaded cab must still be bounded at extreme settings.
  am::ParamStore store;
  am::Chain chain;
  chain.params_ = &store;
  chain.prepare(48000.0f, 512);
  store.enabled[am::kCab].store(true);
  store.enabled[am::kGlobal].store(true);
  store.value[am::CabLevel].store(55.0f);
  store.value[am::CabMix].store(100.0f);
  chain.setCabIr(h.data(), taps, 48000.0f);
  chain.useCabIr(true);
  check(chain.cabHasIr(), "the chain did not keep the impulse");
  std::vector<float> buf(512), left(512), right(512);
  float peak = 0.0f;
  for (int blk = 0; blk < 200; ++blk) {
    for (int i = 0; i < 512; ++i) buf[i] = 0.9f * static_cast<float>(std::sin(2.0 * M_PI * 82.0 * (blk * 512 + i) / 48000.0));
    chain.process(buf.data(), 512, left.data(), right.data());
    for (int i = 0; i < 512; ++i) {
      check(std::isfinite(left[i]) && std::isfinite(right[i]), "the IR cab produced a non-finite sample");
      peak = std::max(peak, std::fabs(left[i]));
    }
  }
  std::printf("cab with an impulse, 0.9 full-scale in: peak %.3f\n", peak);
  check(peak <= 0.9201f, "the IR cab pushed the output past the ceiling");
}


/** Energy of a buffer in a band, by a 1/12-octave Goertzel sweep. */
static double bandDb(const std::vector<float>& x, double lo, double hi) {
  double sum = 0.0;
  int steps = 0;
  for (double f = lo; f < hi; f *= std::pow(2.0, 1.0 / 12.0)) {
    const double w = 2.0 * M_PI * f / 48000.0, cw = 2.0 * std::cos(w);
    double s1 = 0.0, s2 = 0.0;
    for (float v : x) { const double t = v + cw * s1 - s2; s2 = s1; s1 = t; }
    const double re = s1 - s2 * std::cos(w), im = s2 * std::sin(w);
    sum += (re * re + im * im) / (double(x.size()) * x.size());
    ++steps;
  }
  return 10.0 * std::log10(sum / std::max(1, steps) + 1e-24);
}

/**
 * The tail the owner hears as "berekor": after a note stops, how long does anything
 * above -80 dBFS stay in the output, and how loud is what is left?
 *
 * 1.5.52 held the hiss for 640 ms: the expander's 250 ms envelope kept the level up,
 * the floor tracker had climbed during the note, and twelve Q 24 notches rang for a
 * third of a second. All three are guarded here.
 */
static void tailPass() {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 512);
  p.enabled[am::kGlobal].store(true);
  p.value[am::MasterVol].store(72.0f);
  p.humNotch.store(true);
  p.humFreq.store(50.0f);
  std::vector<float> in(512), l(512), r(512), quiet;
  unsigned seed = 5;
  double lastAbove = 0.0;
  for (int b = 0; b < 200; ++b) {
    const double t0 = b * 512 / 48000.0;
    for (int i = 0; i < 512; ++i) {
      const double t = t0 + i / 48000.0;
      seed = seed * 1664525u + 1013904223u;
      const float room = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.00178f;
      const float note = t < 0.5 ? (float)(0.1 * std::sin(2.0 * M_PI * 220.0 * t)) : 0.0f;
      in[i] = note + room;
    }
    chain.process(in.data(), 512, l.data(), r.data());
    double peak = 0.0;
    for (int i = 0; i < 512; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
    const double t1 = (b + 1) * 512 / 48000.0;
    if (t1 > 0.5 && peak > 1.0e-4) lastAbove = t1;            // -80 dBFS
    if (t1 > 0.7) quiet.insert(quiet.end(), l.begin(), l.end());
  }
  const double tailMs = (lastAbove - 0.5) * 1000.0;
  double rms = 0.0;
  for (float v : quiet) rms += double(v) * v;
  const double quietDb = 10.0 * std::log10(rms / quiet.size() + 1e-24);
  std::printf("tail after the note: %.0f ms, residual %.1f dBFS "
              "(<100 Hz %.1f | 100-1k %.1f | 1k-16k %.1f)\n",
              tailMs, quietDb, bandDb(quiet, 30, 100), bandDb(quiet, 100, 1000),
              bandDb(quiet, 1000, 16000));
  check(tailMs < 150.0, "the hiss hangs on for more than 150 ms after a note");
  check(quietDb < -100.0, "the quiet output is louder than -100 dBFS");
}

/**
 * "Suara angin": rumble, breath and handling noise live under the guitar. The band
 * below 150 Hz is expanded on its own, so it must be buried while a low E passes.
 */
static void windPass() {
  auto run = [](double hz, double amp, std::vector<float>* inCopy) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(100.0f);
    std::vector<float> in(512), l(512), r(512), out;
    double ph = 0.0;
    unsigned seed = 11;
    for (int b = 0; b < 200; ++b) {
      for (int i = 0; i < 512; ++i) {
        seed = seed * 1664525u + 1013904223u;
        const float room = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.01f;
        in[i] = room + (float)(amp * std::sin(2.0 * M_PI * hz * ph / 48000.0));
        ph += 1.0;
      }
      chain.process(in.data(), 512, l.data(), r.data());
      if (b > 100) {
        out.insert(out.end(), l.begin(), l.end());
        if (inCopy) inCopy->insert(inCopy->end(), in.begin(), in.end());
      }
    }
    return out;
  };
  const auto rumble = run(45.0, 0.02, nullptr);
  std::vector<float> lowIn, aIn, cIn;
  const auto lowE = run(82.4, 0.1, &lowIn);
  const auto a2 = run(110.0, 0.1, &aIn);
  const auto a3 = run(220.0, 0.1, &cIn);
  const double rumbleDb = bandDb(rumble, 30, 100);
  const double lowLoss = bandDb(lowE, 30, 100) - bandDb(lowIn, 30, 100);
  const double a2Loss = bandDb(a2, 80, 160) - bandDb(aIn, 80, 160);
  const double a3Loss = bandDb(a3, 180, 260) - bandDb(cIn, 180, 260);
  std::printf("wind: 45 Hz rumble out %.1f dBFS | note loss 82 Hz %.2f, 110 Hz %.2f, 220 Hz %.2f dB\n",
              rumbleDb, lowLoss, a2Loss, a3Loss);
  check(rumbleDb < -75.0, "a 45 Hz rumble is not buried under the guitar");
  // The always-on 75 Hz high-pass accounts for 3.5 dB at 82 Hz and 1.7 dB at 110 Hz on
  // its own (measured before the wind stage existed); these bounds say the wind stage
  // adds nothing to it, so a stage that started eating the guitar would fail.
  check(lowLoss > -4.0, "the low E lost more than the high-pass takes");
  check(a2Loss > -2.5, "the wind stage colours the guitar at 110 Hz");
  check(a3Loss > -1.5, "the wind stage colours the guitar at 220 Hz");
}

/**
 * A note only a few dB above the room must keep its level: the expander may bury a
 * hiss, never a quiet passage.
 */
static void quietNotePass() {
  auto run = [](bool playNote) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(100.0f);
    std::vector<float> in(512), l(512), r(512);
    double ph = 0.0, rms = 0.0;
    long count = 0;
    unsigned seed = 7;
    for (int b = 0; b < 200; ++b) {
      for (int i = 0; i < 512; ++i) {
        seed = seed * 1664525u + 1013904223u;
        const float room = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.00178f;
        const float note = playNote ? (float)(0.0178 * std::sin(2.0 * M_PI * 196.0 * ph / 48000.0)) : 0.0f;
        in[i] = room + note;
        ph += 1.0;
      }
      chain.process(in.data(), 512, l.data(), r.data());
      if (b > 120) for (int i = 0; i < 512; ++i) { rms += double(l[i]) * l[i]; ++count; }
    }
    return 10.0 * std::log10(rms / count + 1e-24);
  };
  const double withNote = run(true);
  const double hissOnly = run(false);
  const double rise = withNote - hissOnly;
  std::printf("quiet note (10 dB above the room): %.1f dBFS against %.1f dBFS of hiss, %.1f dB up\n",
              withNote, hissOnly, rise);
  check(rise > 3.0, "a note 10 dB above the room was swallowed by the expander");
  check(hissOnly < -100.0, "the hiss is not being reduced");
}

/**
 * The hum bank must engage on mains and stay out of the way when there is none: twelve
 * Q 24 notches used to ring for 300 ms after an abruptly stopped note.
 */
static void humGatePass() {
  auto run = [](bool withHum, std::vector<float>& out) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(100.0f);
    p.humNotch.store(true);
    p.humFreq.store(50.0f);
    std::vector<float> in(512), l(512), r(512);
    double ph = 0.0;
    unsigned seed = 3;
    for (int b = 0; b < 200; ++b) {
      for (int i = 0; i < 512; ++i) {
        seed = seed * 1664525u + 1013904223u;
        const float room = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.00178f;
        double hum = 0.0;
        if (withHum) for (int h = 1; h <= 8; ++h) hum += std::sin(2.0 * M_PI * 50.0 * h * ph / 48000.0) / h;
        const double t = (b * 512 + i) / 48000.0;
        const float note = t < 0.5 ? (float)(0.1 * std::sin(2.0 * M_PI * 220.0 * t)) : 0.0f;
        in[i] = room + note + (float)(0.05 * hum);
        ph += 1.0;
      }
      chain.process(in.data(), 512, l.data(), r.data());
      if (b >= 66) out.insert(out.end(), l.begin(), l.end());   // 0.70 s onward
    }
  };
  std::vector<float> humOut, cleanOut;
  run(true, humOut);
  run(false, cleanOut);
  const double humResidual = bandDb(humOut, 40, 700);
  const double cleanResidual = bandDb(cleanOut, 40, 700);
  std::printf("hum bank: with mains %.1f dBFS left, without mains %.1f dBFS (ring)\n",
              humResidual, cleanResidual);
  check(humResidual < -80.0, "mains hum is not removed");
  check(cleanResidual < -90.0, "the notch bank rings when there is no mains");
}


/**
 * Frequency-dependent reduction: the band above 6 kHz is hiss and almost no guitar, so it
 * may be dug out while a note is playing - which a broadband expander cannot do without
 * touching the note. A 220 Hz note with three harmonics must keep its fundamental and its
 * harmonics while the 8-16 kHz hiss under it drops.
 */
/**
 * The seven knobs of NG-9, each one on the class that runs them.
 *
 * Every knob must do what its label says, and the defaults must reproduce the fixed
 * behaviour the gate shipped with before the knobs existed: 5 dB of hysteresis is the
 * 0.55 factor of 1.5.57, so an old preset sounds the same.
 */

// ---------------------------------------------------------------------------
// Active pedal mixer: every knob of a console must move the sound
//
// The owner's rule is that no control may exist without a job in the DSP. This
// pass renders the same tone twice, once with the knob at its minimum and once at
// its maximum, and demands that the two outputs differ. A knob that is only
// decoration leaves the two buffers identical and fails the build.
// ---------------------------------------------------------------------------
namespace {
struct Render {
  std::vector<float> tail;
};

template <typename Fn>
Render renderTone(double hz, double amp, Fn fn) {
  const int block = 4800;
  std::vector<float> b(block);
  Render out;
  for (int blk = 0; blk < 6; ++blk) {
    for (int i = 0; i < block; ++i) {
      const double t = (blk * block + i) / 48000.0;
      b[i] = static_cast<float>(amp * std::sin(2.0 * M_PI * hz * t));
    }
    fn(b.data(), block);
  }
  out.tail = b;
  return out;
}

double rmsOf(const std::vector<float>& b) {
  double acc = 0.0;
  for (float v : b) acc += static_cast<double>(v) * v;
  return std::sqrt(acc / std::max<size_t>(1, b.size()));
}

// Difference of two renders, in dB relative to the louder of the two.
double deltaDb(const Render& a, const Render& b) {
  double acc = 0.0;
  for (size_t i = 0; i < a.tail.size(); ++i) {
    const double d = static_cast<double>(a.tail[i]) - b.tail[i];
    acc += d * d;
  }
  const double diff = std::sqrt(acc / std::max<size_t>(1, a.tail.size()));
  const double ref = std::max(rmsOf(a.tail), rmsOf(b.tail));
  if (ref < 1e-9) return -120.0;
  return 20.0 * std::log10(std::max(diff, 1e-9) / ref);
}

void knobMoves(const char* name, double db) {
  std::printf("  %-22s %+6.1f dB between min and max\n", name, db);
  check(db > -40.0, "the knob does nothing to the sound");
}
}  // namespace

// CHARACTERS: every mode of the four modulation pedals must really change the signal.
static void characterSweep() {
  for (int t = 0; t < 4; ++t) {
    const double ch = rmsOf(renderTone(220.0, 0.3, [t](float* b, int n) {
      am::Chorus c; c.prepare(48000.0f);
      c.process(b, n, 0.9f, 0.6f, 0.7f, 1.0f, 8.0f, 6.0f, 0.1f, t);
    }).tail);
    const double fl = rmsOf(renderTone(220.0, 0.3, [t](float* b, int n) {
      am::Flanger f; f.prepare(48000.0f);
      f.process(b, n, 0.3f, 0.6f, 0.5f, 0.5f, 1.0f, 2.0f, 0.5f, 0.6f, 0.2f, t);
    }).tail);
    const double ph = rmsOf(renderTone(220.0, 0.3, [t](float* b, int n) {
      am::Phaser p; p.prepare(48000.0f);
      p.process(b, n, 0.5f, 0.6f, 0.4f, 4.0f, 1.0f, 300.0f, 0.4f, 0.6f, 0.0f, t);
    }).tail);
    const double tr = rmsOf(renderTone(220.0, 0.3, [t](float* b, int n) {
      am::Tremolo m; m.prepare(48000.0f);
      m.process(b, n, 4.0f, 0.8f, 0.4f, 0.0f, 1.0f, 0.5f, 0.0f, 0.0f, t);
    }).tail);
    check(std::isfinite(ch) && ch > 0.0, "chorus character is silent");
    check(std::isfinite(fl) && fl > 0.0, "flanger character is silent");
    check(std::isfinite(ph) && ph > 0.0, "phaser character is silent");
    check(std::isfinite(tr) && tr > 0.0, "tremolo character is silent");
  }
}


static void mixerKnobsPass() {
  std::printf("== mixer knobs move the sound (1.6.0)\n");
  // COMP: SUSTAIN drives the detector harder
  {
    auto run = [](float s) {
      return [s](float* b, int n) {
        am::Compressor c;
        c.prepare(48000.0f);
        c.process(b, n, -30.0f, 6.0f, 5.0f, 120.0f, 0.5f, 6.0f, s);
      };
    };
    knobMoves("comp sustain", deltaDb(renderTone(220.0, 0.35, run(0.0f)),
                                     renderTone(220.0, 0.35, run(1.0f))));
  }
  // WAH: RANGE widens the sweep, Q narrows the peak, RESONANCE lifts it
  {
    auto run = [](float reso, float q, float range) {
      return [reso, q, range](float* b, int n) {
        am::Wah w;
        w.prepare(48000.0f);
        w.process(b, n, 0.8f, 5.0f, 200.0f, 600.0f, reso, q, range);
      };
    };
    knobMoves("wah range", deltaDb(renderTone(220.0, 0.3, run(0.45f, 4.5f, 0.0f)),
                                  renderTone(220.0, 0.3, run(0.45f, 4.5f, 1.0f))));
    knobMoves("wah q", deltaDb(renderTone(220.0, 0.3, run(0.45f, 0.5f, 0.55f)),
                               renderTone(220.0, 0.3, run(0.45f, 12.0f, 0.55f))));
    knobMoves("wah resonance", deltaDb(renderTone(220.0, 0.3, run(0.0f, 4.5f, 0.55f)),
                                      renderTone(220.0, 0.3, run(1.0f, 4.5f, 0.55f))));
  }
  // CAB: size, mic type, distance and room
  {
    auto run = [](float size, float micType, float dist, float room) {
      return [size, micType, dist, room](float* b, int n) {
        am::Cab cab;
        cab.prepare(48000.0f);
        cab.update(80.0f, 6500.0f, 0.45f, 0.4f, 0.35f, size, micType, dist, room);
        cab.process(b, n, 0, 0.55f, 1.0f);
      };
    };
    knobMoves("cab size", deltaDb(renderTone(220.0, 0.3, run(0.0f, 0.0f, 30.0f, 20.0f)),
                                  renderTone(220.0, 0.3, run(2.0f, 0.0f, 30.0f, 20.0f))));
    knobMoves("cab mic type", deltaDb(renderTone(3000.0, 0.3, run(2.0f, 0.0f, 30.0f, 20.0f)),
                                      renderTone(3000.0, 0.3, run(2.0f, 2.0f, 30.0f, 20.0f))));
    knobMoves("cab mic distance", deltaDb(renderTone(220.0, 0.3, run(2.0f, 0.0f, 0.0f, 20.0f)),
                                          renderTone(220.0, 0.3, run(2.0f, 0.0f, 100.0f, 20.0f))));
    knobMoves("cab room", deltaDb(renderTone(220.0, 0.3, run(2.0f, 0.0f, 30.0f, 0.0f)),
                                  renderTone(220.0, 0.3, run(2.0f, 0.0f, 30.0f, 100.0f))));
  }
  // EQ: sub, presence and air are three more bands
  {
    auto run = [](float sub, float presence, float air) {
      return [sub, presence, air](float* b, int n) {
        am::Eq eq;
        eq.prepare(48000.0f);
        eq.update(50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, sub, presence, air, 0);
        eq.process(b, n, 0.5f);
      };
    };
    knobMoves("eq sub", deltaDb(renderTone(60.0, 0.3, run(0.0f, 50.0f, 50.0f)),
                                renderTone(60.0, 0.3, run(100.0f, 50.0f, 50.0f))));
    knobMoves("eq presence", deltaDb(renderTone(3200.0, 0.3, run(50.0f, 0.0f, 50.0f)),
                                     renderTone(3200.0, 0.3, run(50.0f, 100.0f, 50.0f))));
    knobMoves("eq air", deltaDb(renderTone(12000.0, 0.3, run(50.0f, 50.0f, 0.0f)),
                                renderTone(12000.0, 0.3, run(50.0f, 50.0f, 100.0f))));
    // Every character voices the same boost differently, so a mode change must be audible.
    auto byType = [](int type) {
      return [type](float* b, int n) {
        am::Eq eq;
        eq.prepare(48000.0f);
        eq.update(80.0f, 80.0f, 80.0f, 80.0f, 80.0f, 1000.0f, 0.9f, 80.0f, 80.0f, 80.0f, type);
        eq.process(b, n, 0.5f);
      };
    };
    for (int t = 1; t < 4; ++t) {
      knobMoves("eq character", deltaDb(renderTone(220.0, 0.3, byType(0)),
                                        renderTone(220.0, 0.3, byType(t))));
    }
  }
  // FLANGER: delay, resonance, width and waveform
  {
    auto run = [](float delay, float reso, float width, float wave) {
      return [delay, reso, width, wave](float* b, int n) {
        am::Flanger f;
        f.prepare(48000.0f);
        f.process(b, n, 0.25f, 0.5f, 0.35f, 0.45f, 1.0f, delay, reso, width, wave, 0);
      };
    };
    knobMoves("flanger delay", deltaDb(renderTone(220.0, 0.3, run(0.2f, 0.35f, 0.6f, 0.0f)),
                                       renderTone(220.0, 0.3, run(8.0f, 0.35f, 0.6f, 0.0f))));
    knobMoves("flanger resonance", deltaDb(renderTone(220.0, 0.3, run(1.0f, 0.0f, 0.6f, 0.0f)),
                                           renderTone(220.0, 0.3, run(1.0f, 1.0f, 0.6f, 0.0f))));
    knobMoves("flanger width", deltaDb(renderTone(220.0, 0.3, run(1.0f, 0.35f, 0.0f, 0.0f)),
                                       renderTone(220.0, 0.3, run(1.0f, 0.35f, 1.0f, 0.0f))));
    knobMoves("flanger waveform", deltaDb(renderTone(220.0, 0.3, run(1.0f, 0.35f, 0.6f, 0.0f)),
                                          renderTone(220.0, 0.3, run(1.0f, 0.35f, 0.6f, 1.0f))));
  }
  // PHASER: centre, resonance, width and the second chain
  {
    auto run = [](float center, float reso, float width, float stereo) {
      return [center, reso, width, stereo](float* b, int n) {
        am::Phaser ph;
        ph.prepare(48000.0f);
        ph.process(b, n, 0.4f, 0.6f, 0.3f, 4.0f, 1.0f, center, reso, width, stereo, 0);
      };
    };
    knobMoves("phaser centre", deltaDb(renderTone(220.0, 0.3, run(100.0f, 0.4f, 0.6f, 0.0f)),
                                       renderTone(220.0, 0.3, run(1200.0f, 0.4f, 0.6f, 0.0f))));
    knobMoves("phaser resonance", deltaDb(renderTone(220.0, 0.3, run(170.0f, 0.0f, 0.6f, 0.0f)),
                                          renderTone(220.0, 0.3, run(170.0f, 1.0f, 0.6f, 0.0f))));
    knobMoves("phaser width", deltaDb(renderTone(220.0, 0.3, run(170.0f, 0.4f, 0.0f, 0.0f)),
                                      renderTone(220.0, 0.3, run(170.0f, 0.4f, 1.0f, 0.0f))));
    knobMoves("phaser stereo", deltaDb(renderTone(220.0, 0.3, run(170.0f, 0.4f, 0.6f, 0.0f)),
                                       renderTone(220.0, 0.3, run(170.0f, 0.4f, 0.6f, 1.0f))));
  }
  // TREMOLO: symmetry, phase and offset
  {
    auto run = [](float sym, float phase, float offset) {
      return [sym, phase, offset](float* b, int n) {
        am::Tremolo t;
        t.prepare(48000.0f);
        t.process(b, n, 4.0f, 0.8f, 0.3f, 0.4f, 1.0f, sym, phase, offset, 0);
      };
    };
    knobMoves("tremolo symmetry", deltaDb(renderTone(220.0, 0.3, run(0.0f, 0.0f, 0.0f)),
                                          renderTone(220.0, 0.3, run(100.0f, 0.0f, 0.0f))));
    knobMoves("tremolo phase", deltaDb(renderTone(220.0, 0.3, run(0.5f, 0.0f, 0.0f)),
                                       renderTone(220.0, 0.3, run(0.5f, 180.0f, 0.0f))));
    knobMoves("tremolo offset", deltaDb(renderTone(220.0, 0.3, run(0.5f, 0.0f, 0.0f)),
                                        renderTone(220.0, 0.3, run(0.5f, 0.0f, 100.0f))));
  }
  // RING MOD: rate, depth, intensity and resonance
  {
    auto run = [](float rate, float depth, float intensity, float reso) {
      return [rate, depth, intensity, reso](float* b, int n) {
        am::RingMod r;
        r.prepare(48000.0f);
        r.process(b, n, 0, 440.0f, 1.0f, rate, depth, intensity, reso);
      };
    };
    knobMoves("ringmod rate", deltaDb(renderTone(220.0, 0.3, run(0.1f, 1.0f, 0.7f, 0.3f)),
                                      renderTone(220.0, 0.3, run(12.0f, 1.0f, 0.7f, 0.3f))));
    knobMoves("ringmod depth", deltaDb(renderTone(220.0, 0.3, run(2.0f, 0.0f, 0.7f, 0.3f)),
                                       renderTone(220.0, 0.3, run(2.0f, 1.0f, 0.7f, 0.3f))));
    knobMoves("ringmod intensity", deltaDb(renderTone(220.0, 0.3, run(2.0f, 0.5f, 0.0f, 0.3f)),
                                           renderTone(220.0, 0.3, run(2.0f, 0.5f, 1.0f, 0.3f))));
    knobMoves("ringmod resonance", deltaDb(renderTone(220.0, 0.3, run(2.0f, 0.5f, 0.7f, 0.0f)),
                                           renderTone(220.0, 0.3, run(2.0f, 0.5f, 0.7f, 1.0f))));
  }
  
// CHORUS: delay time, detune and feedback
  {
    auto run = [](float delayMs, float detune, float fb) {
      return [delayMs, detune, fb](float* b, int n) {
        am::Chorus ch;
        ch.prepare(48000.0f);
        ch.process(b, n, 0.8f, 0.55f, 0.6f, 1.0f, delayMs, detune, fb, 0);
      };
    };
    knobMoves("chorus delay", deltaDb(renderTone(220.0, 0.3, run(1.0f, 0.0f, 0.0f)),
                                      renderTone(220.0, 0.3, run(30.0f, 0.0f, 0.0f))));
    knobMoves("chorus detune", deltaDb(renderTone(220.0, 0.3, run(12.0f, 0.0f, 0.0f)),
                                       renderTone(220.0, 0.3, run(12.0f, 50.0f, 0.0f))));
    knobMoves("chorus feedback", deltaDb(renderTone(220.0, 0.3, run(12.0f, 0.0f, 0.0f)),
                                         renderTone(220.0, 0.3, run(12.0f, 0.0f, 0.9f))));
  }
  characterSweep();
}

static void gateKnobsPass() {
  const float sr = 48000.0f;
  const int block = 512;

  // ---- RANGE: how far the closed gate ducks. 100 % mutes, 0 % is transparent.
  auto closedLevel = [&](float depthPct) {
    am::Gate g;
    g.prepare(sr);
    std::vector<float> b(block);
    unsigned seed = 7;
    float peak = 0.0f;
    for (int rep = 0; rep < 24; ++rep) {
      for (int i = 0; i < block; ++i) {
        seed = seed * 1664525u + 1013904223u;
        b[i] = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.01f;
      }
      // Threshold well above the noise, so the gate stays shut and only RANGE acts.
      g.process(b.data(), block, -20.0f, 0.12f, 0.55f, 5.0f, 60.0f, depthPct / 100.0f, 5.0f);
      if (rep >= 20) for (float v : b) peak = std::max(peak, std::fabs(v));
    }
    return peak;
  };
  const float muteRange = closedLevel(100.0f);
  const float openRange = closedLevel(0.0f);
  std::printf("gate RANGE: 100 %% leaves %.5f, 0 %% leaves %.5f of a 0.01 noise floor\n",
              muteRange, openRange);
  check(openRange > 0.006f, "RANGE 0 % must not duck the signal");
  check(muteRange < openRange * 0.02f, "RANGE 100 % must mute a closed gate");

  // ---- THRESHOLD: a note under the threshold is gated, one over it passes.
  auto noteLevel = [&](float thresholdDb, float noteAmp) {
    am::Gate g;
    g.prepare(sr);
    std::vector<float> b(block);
    double ph = 0.0;
    float peak = 0.0f;
    for (int rep = 0; rep < 40; ++rep) {
      for (int i = 0; i < block; ++i) {
        b[i] = (float)(noteAmp * std::sin(2.0 * M_PI * 220.0 * ph / sr));
        ph += 1.0;
      }
      g.process(b.data(), block, thresholdDb, 0.12f, 0.55f, 5.0f, 60.0f, 1.0f, 5.0f);
      if (rep >= 34) for (float v : b) peak = std::max(peak, std::fabs(v));
    }
    return peak;
  };
  const float below = noteLevel(-20.0f, 0.01f);   // -40 dBFS note, threshold -20 dB
  const float above = noteLevel(-60.0f, 0.01f);
  std::printf("gate THRESHOLD: note under it %.5f, over it %.5f\n", below, above);
  check(below < above * 0.1f, "a note under the threshold must be gated");
  check(above > 0.008f, "a note over the threshold must pass");

  // ---- RELEASE and HOLD: how long the gate keeps passing a quiet probe after the
  // note stops. The probe sits far under the threshold, so it cannot hold the gate open
  // by itself - its level in the output is the gate's own gain. The window opens at
  // 400 ms, which is past the close of the 40 ms setting and well inside the 400 ms one.
  auto afterNote = [&](float releaseMs, float holdMs) {
    am::Gate g;
    g.prepare(sr);
    std::vector<float> b(block);
    double ph = 0.0, probePh = 0.0;
    double energy = 0.0;
    int counted = 0;
    for (int rep = 0; rep < 60; ++rep) {
      const double t0 = rep * block / (double)sr;
      for (int i = 0; i < block; ++i) {
        const double t = t0 + i / (double)sr;
        const float note = t < 0.15 ? (float)(0.05 * std::sin(2.0 * M_PI * 220.0 * ph / sr)) : 0.0f;
        const float probe = (float)(0.0008 * std::sin(2.0 * M_PI * 5000.0 * probePh / sr));
        b[i] = note + probe;
        ph += 1.0;
        probePh += 1.0;
      }
      g.process(b.data(), block, -40.0f, releaseMs * 0.001f, 0.55f, 5.0f, holdMs, 1.0f, 5.0f);
      for (int i = 0; i < block; ++i) {
        const double t = t0 + i / (double)sr;
        if (t >= 0.40 && t < 0.55) { energy += b[i] * b[i]; ++counted; }
      }
    }
    return counted ? std::sqrt(energy / counted) : 0.0;
  };
  const double fastRelease = afterNote(40.0f, 0.0f);
  const double slowRelease = afterNote(400.0f, 0.0f);
  const double longHold = afterNote(40.0f, 300.0f);
  std::printf("gate RELEASE: 40 ms leaves %.5f, 400 ms %.5f | HOLD 300 ms leaves %.5f\n",
              fastRelease, slowRelease, longHold);
  check(slowRelease > fastRelease * 2.0, "RELEASE does not stretch the close");
  check(longHold > fastRelease * 2.0, "HOLD does not keep the gate open");

  // ---- ATTACK: how fast the gate opens on a pick.
  auto attackEnergy = [&](float attackMs) {
    am::Gate g;
    g.prepare(sr);
    std::vector<float> b(block);
    double ph = 0.0;
    double energy = 0.0;
    for (int rep = 0; rep < 4; ++rep) {
      for (int i = 0; i < block; ++i) {
        b[i] = (float)(0.05 * std::sin(2.0 * M_PI * 220.0 * ph / sr));
        ph += 1.0;
      }
      g.process(b.data(), block, -40.0f, 0.12f, 0.55f, attackMs, 60.0f, 1.0f, 5.0f);
      for (int i = 0; i < block; ++i) energy += b[i] * b[i];
    }
    return std::sqrt(energy / (4.0 * block));
  };
  const double fastAttack = attackEnergy(0.2f);
  const double slowAttack = attackEnergy(50.0f);
  std::printf("gate ATTACK: 0.2 ms opens to %.5f, 50 ms to %.5f\n", fastAttack, slowAttack);
  check(fastAttack > slowAttack * 1.5, "ATTACK does not slow the open");

  // ---- SENSITIVITY: how much detector gain the threshold is judged against.
  auto sensLevel = [&](float sensPct) {
    am::Gate g;
    g.prepare(sr);
    std::vector<float> b(block);
    double ph = 0.0;
    float peak = 0.0f;
    for (int rep = 0; rep < 40; ++rep) {
      for (int i = 0; i < block; ++i) {
        b[i] = (float)(0.005 * std::sin(2.0 * M_PI * 220.0 * ph / sr));
        ph += 1.0;
      }
      g.process(b.data(), block, -45.0f, 0.12f, sensPct / 100.0f, 5.0f, 60.0f, 1.0f, 5.0f);
      if (rep >= 34) for (float v : b) peak = std::max(peak, std::fabs(v));
    }
    return peak;
  };
  const float lowSens = sensLevel(0.0f);
  const float highSens = sensLevel(100.0f);
  std::printf("gate SENSITIVITY: 0 %% leaves %.5f of a marginal note, 100 %% %.5f\n",
              lowSens, highSens);
  check(highSens > lowSens * 2.0f, "SENSITIVITY does not decide a marginal note");

  // ---- HYSTERESIS: a decaying note must not chatter at the threshold.
  auto chatter = [&](float hystDb) {
    am::Gate g;
    g.prepare(sr);
    double ph = 0.0;
    int toggles = 0;
    bool last = false;
    float b[1];
    unsigned seed = 19;
    for (int i = 0; i < (int)(1.6f * sr); ++i) {
      const double t = i / (double)sr;
      const double env = std::exp(-t / 0.9);
      seed = seed * 1664525u + 1013904223u;
      const float floorNoise = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.0006f;
      // A low E, because that is where the ripple in the detector is largest and the
      // gate used to machine-gun: six toggles with no hysteresis, one with twelve.
      b[0] = (float)(0.05 * env * std::sin(2.0 * M_PI * 82.0 * ph / sr)) + floorNoise;
      ph += 1.0;
      g.process(b, 1, -38.0f, 0.08f, 0.55f, 5.0f, 0.0f, 1.0f, hystDb);
      if (g.isOpen() != last) { ++toggles; last = g.isOpen(); }
    }
    return toggles;
  };
  const int noHyst = chatter(0.0f);
  const int someHyst = chatter(12.0f);
  std::printf("gate HYSTERESIS: 0 dB toggles %d times on a decay, 12 dB %d times\n",
              noHyst, someHyst);
  check(noHyst >= 4, "0 dB of hysteresis should chatter on a decaying low E");
  check(noHyst > someHyst, "HYSTERESIS does not stop the chatter");
  check(someHyst <= 2, "12 dB of hysteresis still chatters");
}

static void denoisePass() {
  struct Res { double note, h2, hf, hfIn; };
  auto run = [](int mode) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 512);
    p.enabled[am::kGlobal].store(true);
    p.value[am::MasterVol].store(100.0f);
    p.noiseMode.store(mode);
    std::vector<float> in(512), l(512), r(512), tail, src;
    double ph = 0.0;
    unsigned seed = 11;
    for (int b = 0; b < 240; ++b) {
      for (int i = 0; i < 512; ++i) {
        seed = seed * 1664525u + 1013904223u;
        const float hiss = (float((seed >> 8) & 0xFFFF) / 32768.0f - 1.0f) * 0.01f;  // ~-45 dBFS
        const double t = (b * 512 + i) / 48000.0;
        float note = 0.0f;
        if (t > 0.1) {
          const double a = 0.1;
          note = (float)(a * (std::sin(2.0 * M_PI * 220.0 * ph / 48000.0) +
                              0.5 * std::sin(2.0 * M_PI * 440.0 * ph / 48000.0) +
                              0.25 * std::sin(2.0 * M_PI * 660.0 * ph / 48000.0)));
        }
        in[i] = hiss + note;
        ph += 1.0;
      }
      chain.process(in.data(), 512, l.data(), r.data());
      if (b >= 200) { tail.insert(tail.end(), l.begin(), l.end()); src.insert(src.end(), in.begin(), in.end()); }
    }
    return Res{bandDb(tail, 200, 245), bandDb(tail, 420, 470), bandDb(tail, 8000, 16000),
               bandDb(src, 8000, 16000)};
  };
  const Res off = run(0);
  const Res light = run(1);
  const Res normal = run(2);
  const Res strong = run(3);
  std::printf("denoise 220 Hz: off %.1f, LIGHT %.1f, NORMAL %.1f, STRONG %.1f dBFS\n",
              off.note, light.note, normal.note, strong.note);
  std::printf("denoise 8-16 kHz hiss: in %.1f, off %.1f, LIGHT %.1f, NORMAL %.1f, STRONG %.1f dBFS\n",
              off.hfIn, off.hf, light.hf, normal.hf, strong.hf);
  std::printf("denoise 2nd harmonic: off %.1f, NORMAL %.1f dBFS\n", off.h2, normal.h2);
  const double lightDrop = light.hf - off.hf;
  const double normalDrop = normal.hf - off.hf;
  const double strongDrop = strong.hf - off.hf;
  const double noteLoss = normal.note - off.note;
  const double h2Loss = normal.h2 - off.h2;
  check(normalDrop < -15.0, "the top band is not being reduced under a note");
  check(strongDrop < normalDrop - 1.0, "STRONG is no deeper than NORMAL");
  check(lightDrop > strongDrop + 3.0, "LIGHT is as deep as STRONG");
  check(std::fabs(noteLoss) < 1.0, "the fundamental is being moved by the top band");
  check(std::fabs(h2Loss) < 1.5, "a harmonic is being moved by the top band");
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
  humPinnedPass();
  humAutoPass();
  jackClickPass();
  hissPass();
  driveNoisePass();
  clipGuardPass();
  buzzPass();
  clickPass();
  dcPass();
  silencePass();
  tailPass();
  windPass();
  quietNotePass();
  humGatePass();
  gateKnobsPass();
  mixerKnobsPass();
  denoisePass();

  std::printf("== input ring resampler\n");
  ringPass();
  irPass();
  inputGainPass();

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
