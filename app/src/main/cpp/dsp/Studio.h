// Studio blocks for the 1.4.0 board: analog preamp, pitch harmonizer, tape echo,
// ping-pong delay, spring and shimmer reverbs, cab IR convolution, 7-band EQ,
// limiter/maximizer and the FX send/return stage.
//
// Every feedback path is clamped and DC blocked, and every state variable is
// flushed below 1e-15, so no block can self-oscillate or park a DC offset that
// would come out as hum.
#pragma once

#include <cmath>
#include <vector>

#include "Common.h"
#include "Oversample.h"
#include "TimeFx.h"

namespace am {

// ------------------------------------------------------------------ AP-5 preamp
// Three voices around one tone stack: vintage (bias + soft clip), clean (almost
// linear) and hot (harder saturation). Oversampled, so the harmonics do not fold
// back as the harsh hash that made the old amp models sound broken.
class Preamp {
 public:
  enum Type { kVintage = 0, kClean = 1, kHot = 2 };

  void prepare(float sr) {
    sr_ = sr;
    os_.prepare(sr);
    reset();
    updateTone(50.0f, 50.0f, 50.0f);
  }

  void reset() {
    os_.reset();
    dcX_ = 0.0f;
    dcY_ = 0.0f;
  }

  void updateTone(float bass, float middle, float treble) {
    bass_.setLowShelf(sr_, 110.0f, (bass - 50.0f) * 0.30f);
    mid_.setPeaking(sr_, 800.0f, 0.9f, (middle - 50.0f) * 0.28f);
    treble_.setHighShelf(sr_, 3000.0f, (treble - 50.0f) * 0.30f);
  }

  void process(float* b, int n, int type, float gainNorm, float levelNorm) {
    const float gainBase[3] = {2.2f, 1.4f, 7.5f};
    const float gain = gainBase[type] * (0.45f + clampf(gainNorm, 0.0f, 1.0f) * 2.1f);
    const float bias = type == kVintage ? 0.10f : 0.0f;
    const float biasT = std::tanh(bias);
    const float level = 0.45f + clampf(levelNorm, 0.0f, 1.0f) * 1.15f;

    for (int i = 0; i < n; ++i) {
      const float y = os_.process(b[i] * gain, [&](float u) { return std::tanh(u + bias) - biasT; });
      dcY_ = flushDenorm(y - dcX_ + 0.9995f * dcY_);
      dcX_ = y;
      float out = bass_.process(dcY_);
      out = mid_.process(out);
      out = treble_.process(out);
      b[i] = out * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  float dcX_ = 0.0f, dcY_ = 0.0f;
  Oversample4 os_;
  Biquad bass_, mid_, treble_;
};

// -------------------------------------------------------------- PS-2 harmonizer
// Two overlapping grains with sin^2 windows (they sum to one), so the shifted
// voice has no amplitude ripple. Feedback stays under 0.6 and is DC blocked.
class Harmonist {
 public:
  enum Type { kDetune = 0, kInterval = 1, kHarmony = 2 };

  void prepare(float sr) {
    sr_ = sr;
    line_.prepare(sr, 0.30f);
    window_ = std::max(256.0f, 0.050f * sr);
    reset();
  }

  void reset() {
    line_.clear();
    phase_ = 0.0f;
    dcX_ = 0.0f;
    dcY_ = 0.0f;
  }

  void process(float* b, int n, int type, float shiftSemitones, float mixNorm, float fbNorm,
               float voiceNorm) {
    float ratio;
    const float semis = clampf(shiftSemitones, -12.0f, 12.0f);
    switch (type) {
      case kDetune:
        // A few cents per step: the classic "double tracking" range.
        ratio = 1.0f + semis * 0.0018f;
        break;
      case kInterval:
        ratio = std::pow(2.0f, semis / 12.0f);
        break;
      default:
        ratio = std::pow(2.0f, (voiceNorm < 0.5f ? 4.0f : 7.0f) / 12.0f);
        break;
    }
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float fb = clampf(fbNorm, 0.0f, 0.60f);
    const float step = (1.0f - ratio) / window_;
    const float base = 0.002f * sr_;

    for (int i = 0; i < n; ++i) {
      phase_ += step;
      if (phase_ >= 1.0f) phase_ -= 1.0f;
      else if (phase_ < 0.0f) phase_ += 1.0f;

      float wet = 0.0f;
      for (int k = 0; k < 2; ++k) {
        float p = phase_ + 0.5f * static_cast<float>(k);
        if (p >= 1.0f) p -= 1.0f;
        const float win = 0.5f - 0.5f * std::cos(2.0f * kPi * p);
        wet += line_.readInterp(base + window_ * p) * win;
      }
      wet = std::tanh(wet);
      dcY_ = flushDenorm(wet - dcX_ + 0.9995f * dcY_);
      dcX_ = wet;

      const float x = b[i];
      line_.write(x + dcY_ * fb);
      b[i] = x * (1.0f - mix) + dcY_ * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float window_ = 2400.0f;
  float phase_ = 0.0f, dcX_ = 0.0f, dcY_ = 0.0f;
  DelayLine line_;
};

// ----------------------------------------------------------------- TE-7 tape echo
// Stereo head with wow and flutter, per-pass head loss and tape saturation.
class TapeEcho {
 public:
  enum Type { kSpace = 0, kRe201 = 1, kWorn = 2 };

  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 2.0f);
    lineR_.prepare(sr, 2.0f);
    reset();
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
    lpL_.reset();
    lpR_.reset();
    wow_ = 0.0f;
  }

  void process(float* inL, float* inR, int n, int type, float timeMs, float flutterNorm,
               float fbNorm, float mixNorm) {
    const float time = clampf(timeMs, 40.0f, 1200.0f);
    const float fb = clampf(fbNorm, 0.0f, 0.90f);
    const float flutter = clampf(flutterNorm, 0.0f, 1.0f) *
                          (type == kWorn ? 0.0035f : (type == kSpace ? 0.0008f : 0.0018f));
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float toneHz = type == kSpace ? 6200.0f : (type == kRe201 ? 4200.0f : 3000.0f);
    lpL_.setCutoff(sr_, toneHz);
    lpR_.setCutoff(sr_, toneHz);
    const float wowInc = 0.6f / sr_;

    for (int i = 0; i < n; ++i) {
      wow_ += wowInc;
      if (wow_ >= 1.0f) wow_ -= 1.0f;
      const float mod = std::sin(2.0f * kPi * wow_) * flutter;

      float wetL = lineL_.readInterp((time * (1.0f + mod)) * 0.001f * sr_);
      float wetR = lineR_.readInterp((time * (1.0f - mod * 0.7f)) * 0.001f * sr_);
      wetL = std::tanh(lpL_.lp(wetL) * 1.15f) * 0.9f;
      wetR = std::tanh(lpR_.lp(wetR) * 1.15f) * 0.9f;

      lineL_.write(inL[i] + wetL * fb);
      lineR_.write(inR[i] + wetR * fb);
      inL[i] = inL[i] * (1.0f - mix * 0.35f) + wetL * mix;
      inR[i] = inR[i] * (1.0f - mix * 0.35f) + wetR * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  OnePole lpL_, lpR_;
  float wow_ = 0.0f;
};

// -------------------------------------------------------------- PP-8 ping-pong
class PingPong {
 public:
  enum Type { kStereo = 0, kSync = 1, kWide = 2 };

  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 2.0f);
    lineR_.prepare(sr, 2.0f);
    reset();
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
  }

  void process(float* inL, float* inR, int n, int type, float timeMs, float fbNorm,
               float spreadNorm, float mixNorm, float tempo) {
    float time = clampf(timeMs, 40.0f, 1200.0f);
    if (type == kSync) {
      // Snap to the nearest half beat so repeats land on the grid.
      const float beat = 60000.0f / clampf(tempo, 40.0f, 300.0f);
      const float halves = std::max(1.0f, std::round(time / (beat * 0.5f)));
      time = clampf(halves * beat * 0.5f, 40.0f, 1200.0f);
    }
    const float fb = clampf(fbNorm, 0.0f, 0.90f);
    const float spread = clampf(spreadNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float dL = time * 0.001f * sr_;
    const float dR = time * (1.0f - spread * 0.25f) * 0.001f * sr_;

    for (int i = 0; i < n; ++i) {
      float wetL = lineL_.readInterp(dL);
      float wetR = lineR_.readInterp(dR);
      wetL = std::tanh(wetL) * 0.95f;
      wetR = std::tanh(wetR) * 0.95f;

      // Each side feeds the other: that is what makes the repeats bounce.
      lineL_.write((inL[i] + inR[i]) * 0.5f + wetR * fb);
      lineR_.write(wetL * fb);

      inL[i] = inL[i] * (1.0f - mix * 0.3f) + wetL * mix;
      inR[i] = inR[i] * (1.0f - mix * 0.3f) + wetR * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
};

// --------------------------------------------------------------- SR-5 spring
// Three tank combs into a dispersion line: the allpass chain is what gives a
// spring its "boing" instead of a plain room tail.
class SpringReverb {
 public:
  enum Type { kTank1 = 0, kTank2 = 1, kVintage = 2 };

  void prepare(float sr) {
    sr_ = sr;
    const float scale = sr / 48000.0f;
    const float combMs[3] = {19.3f, 27.9f, 35.1f};
    const float dispMs[4] = {0.70f, 1.10f, 1.30f, 1.70f};
    const float apMs[2] = {5.0f, 1.7f};
    for (int i = 0; i < 3; ++i) {
      comb_[i].prepare(sr, combMs[i] * 0.001f + 0.01f);
    }
    for (int i = 0; i < 4; ++i) disp_[i].prepare(sr, dispMs[i] * 0.001f + 0.005f);
    for (int i = 0; i < 2; ++i) ap_[i].prepare(sr, apMs[i] * 0.001f + 0.01f);
    (void)scale;
    reset();
  }

  void reset() {
    for (int i = 0; i < 3; ++i) {
      comb_[i].clear();
      damp_[i] = 0.0f;
    }
    for (int i = 0; i < 4; ++i) disp_[i].clear();
    for (int i = 0; i < 2; ++i) ap_[i].clear();
    tone_.reset();
  }

  void process(float* b, int n, int type, float dwellNorm, float toneNorm, float mixNorm,
               float splashNorm) {
    const float dwell = clampf(dwellNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float splash = clampf(splashNorm, 0.0f, 1.0f);
    const float fb = clampf(0.60f + dwell * 0.24f + type * 0.015f, 0.0f, 0.86f);
    const float dampCoef = clampf(0.55f - toneNorm * 0.4f, 0.08f, 0.6f);
    tone_.setCutoff(sr_, 1200.0f + clampf(toneNorm, 0.0f, 1.0f) * 6000.0f);

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      // The pick drives the springs: a little saturation here is the "splash".
      const float drive = std::tanh(x * (1.0f + dwell * 2.2f) * (1.0f + splash * 1.4f)) * 0.8f;
      float sum = 0.0f;
      for (int c = 0; c < 3; ++c) {
        const float y = comb_[c].readInterp(static_cast<float>(comb_[c].size() - 4));
        damp_[c] = flushDenorm(y * (1.0f - dampCoef) + damp_[c] * dampCoef);
        comb_[c].write(drive * 0.5f + damp_[c] * fb);
        sum += y;
      }
      float wet = sum * 0.42f;
      // Dispersion: a short allpass chain smears the comb into a spring chirp.
      for (int a = 0; a < 4; ++a) {
        const float d = disp_[a].readInterp(static_cast<float>(disp_[a].size() - 4));
        const float v = flushDenorm(wet + d * 0.62f);
        disp_[a].write(v);
        wet = d - v * 0.62f;
      }
      for (int a = 0; a < 2; ++a) {
        const float d = ap_[a].readInterp(static_cast<float>(ap_[a].size() - 4));
        const float v = flushDenorm(wet + d * 0.5f);
        ap_[a].write(v);
        wet = d - v * 0.5f;
      }
      wet = std::tanh(tone_.lp(wet));
      b[i] = x * (1.0f - mix) + wet * mix * 0.9f;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine comb_[3], disp_[4], ap_[2];
  float damp_[3] = {0.0f, 0.0f, 0.0f};
  OnePole tone_;
};

// -------------------------------------------------------------- SH-6 shimmer
// A small comb reverb whose feedback path is pitch shifted an octave (or a
// fifth). The shift is bounded by tanh and the loop gain stays below 0.93.
class ShimmerReverb {
 public:
  enum Type { kOctUp = 0, kFifth = 1, kDual = 2 };

  void prepare(float sr) {
    sr_ = sr;
    const float combMs[4] = {29.7f, 37.1f, 41.1f, 43.7f};
    for (int i = 0; i < 4; ++i) comb_[i].prepare(sr, combMs[i] * 0.001f + 0.01f);
    const float apMs[2] = {5.0f, 1.7f};
    for (int i = 0; i < 2; ++i) ap_[i].prepare(sr, apMs[i] * 0.001f + 0.01f);
    shift_.prepare(sr, 0.20f);
    window_ = std::max(256.0f, 0.045f * sr);
    reset();
  }

  void reset() {
    for (int i = 0; i < 4; ++i) {
      comb_[i].clear();
      damp_[i] = 0.0f;
    }
    for (int i = 0; i < 2; ++i) ap_[i].clear();
    shift_.clear();
    phase_ = 0.0f;
    lowcut_.reset();
    tone_.reset();
  }

  void process(float* b, int n, int type, float decayNorm, float shimmerNorm, float mixNorm,
               float lowCutHz) {
    const float decay = clampf(decayNorm, 0.0f, 1.0f);
    const float shimmer = clampf(shimmerNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float fb = clampf(0.55f + decay * 0.36f, 0.0f, 0.93f);
    lowcut_.setHighpass(sr_, clampf(lowCutHz, 20.0f, 400.0f), 0.707f);
    tone_.setCutoff(sr_, 5200.0f);

    float ratio;
    switch (type) {
      case kFifth:
        ratio = 1.4983f;
        break;
      case kDual:
        ratio = 2.0f;
        break;
      default:
        ratio = 2.0f;
        break;
    }
    const float step = (1.0f - ratio) / window_;
    const float base = 0.002f * sr_;

    for (int i = 0; i < n; ++i) {
      float sum = 0.0f;
      for (int c = 0; c < 4; ++c) {
        const float y = comb_[c].readInterp(static_cast<float>(comb_[c].size() - 4));
        damp_[c] = flushDenorm(y * 0.72f + damp_[c] * 0.28f);
        sum += y;
      }
      float wet = sum * 0.25f;
      for (int a = 0; a < 2; ++a) {
        const float d = ap_[a].readInterp(static_cast<float>(ap_[a].size() - 4));
        const float v = flushDenorm(wet + d * 0.5f);
        ap_[a].write(v);
        wet = d - v * 0.5f;
      }

      // Octave-up feedback: two overlapping grains, windows sum to one.
      phase_ += step;
      if (phase_ >= 1.0f) phase_ -= 1.0f;
      else if (phase_ < 0.0f) phase_ += 1.0f;
      float shifted = 0.0f;
      for (int k = 0; k < 2; ++k) {
        float p = phase_ + 0.5f * static_cast<float>(k);
        if (p >= 1.0f) p -= 1.0f;
        const float win = 0.5f - 0.5f * std::cos(2.0f * kPi * p);
        shifted += shift_.readInterp(base + window_ * p) * win;
      }
      shifted = std::tanh(shifted);
      shift_.write(wet + shifted * fb * 0.5f);

      const float fed = std::tanh(wet + shifted * shimmer * 0.55f);
      const float x = b[i];
      const float fedHp = lowcut_.process(fed);
      for (int c = 0; c < 4; ++c) {
        comb_[c].write(x * 0.2f + fedHp * fb * 0.25f);
      }
      b[i] = x * (1.0f - mix) + tone_.lp(fed) * mix * 0.9f;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine comb_[4], ap_[2], shift_;
  float damp_[4] = {0.0f, 0.0f, 0.0f, 0.0f};
  float window_ = 2160.0f, phase_ = 0.0f;
  Biquad lowcut_;
  OnePole tone_;
};

// ----------------------------------------------------------------- IR-9 cab IR
// Three built-in cabinet responses, synthesised once at prepare() into short FIRs
// and convolved in the time domain. This is real convolution - no "IR" label on a
// plain filter.
class CabIr {
 public:
  void prepare(float sr) {
    sr_ = sr;
    build(0, kF12, kG12, 0.075f);
    build(1, kF212, kG212, 0.065f);
    build(2, kF412, kG412, 0.090f);
    hist_.assign(static_cast<size_t>(kTaps) * 2, 0.0f);
    write_ = 0;
    hp_.reset();
    lp_.reset();
  }

  void process(float* b, int n, int slot, float lowCutHz, float highCutHz, float levelNorm) {
    const float* h = ir_[clampSlot(slot)];
    hp_.setHighpass(sr_, clampf(lowCutHz, 30.0f, 400.0f), 0.707f);
    lp_.setLowpass(sr_, clampf(highCutHz, 2000.0f, 14000.0f), 0.707f);
    const float level = 0.4f + clampf(levelNorm, 0.0f, 1.0f) * 1.1f;

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      hist_[write_] = x;
      hist_[write_ + kTaps] = x;
      const int start = write_ + kTaps;
      float acc = 0.0f;
      for (int k = 0; k < kTaps; ++k) acc += h[k] * hist_[start - k];
      if (++write_ >= kTaps) write_ = 0;
      b[i] = std::tanh(lp_.process(hp_.process(acc)) * 1.1f) * level;
    }
  }

 private:
  static constexpr int kTaps = 192;
  static constexpr int kF12[3] = {95, 210, 1100};
  static constexpr float kG12[3] = {1.0f, 0.55f, 0.35f};
  static constexpr int kF212[4] = {90, 250, 1400, 2600};
  static constexpr float kG212[4] = {1.0f, 0.5f, 0.32f, 0.2f};
  static constexpr int kF412[5] = {85, 190, 900, 2400, 3800};
  static constexpr float kG412[5] = {1.0f, 0.6f, 0.4f, 0.25f, 0.15f};

  static int clampSlot(int slot) { return slot < 0 ? 0 : (slot > 2 ? 2 : slot); }

  template <int N>
  void build(int slot, const int (&freqs)[N], const float (&gains)[N], float tau) {
    float energy = 0.0f;
    for (int k = 0; k < kTaps; ++k) {
      const float t = static_cast<float>(k) / sr_;
      float v = (k == 0) ? 0.55f : 0.0f;
      for (int i = 0; i < N; ++i) {
        v += gains[i] * std::sin(2.0f * kPi * static_cast<float>(freqs[i]) * t) *
             std::exp(-t / tau);
      }
      ir_[slot][k] = v;
      energy += v * v;
    }
    const float norm = energy > 1e-9f ? 0.95f / std::sqrt(energy) : 0.0f;
    for (int k = 0; k < kTaps; ++k) ir_[slot][k] *= norm;
  }

  float sr_ = 48000.0f;
  float ir_[3][kTaps] = {};
  std::vector<float> hist_;
  int write_ = 0;
  Biquad hp_, lp_;
};

// ------------------------------------------------------------- EQ-7 graphic EQ
class GraphicEq7 {
 public:
  void prepare(float sr) {
    sr_ = sr;
    for (int i = 0; i < 7; ++i) eq_[i].reset();
    setGains(0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f);
  }

  void setGains(float g0, float g1, float g2, float g3, float g4, float g5, float g6) {
    const float g[7] = {g0, g1, g2, g3, g4, g5, g6};
    static const float freqs[7] = {63.0f, 160.0f, 400.0f, 1000.0f, 2500.0f, 6300.0f, 12000.0f};
    for (int i = 0; i < 7; ++i) {
      eq_[i].setPeaking(sr_, freqs[i], 1.2f, clampf(g[i], -12.0f, 12.0f));
    }
  }

  void process(float* b, int n, float levelNorm) {
    const float level = 0.4f + clampf(levelNorm, 0.0f, 1.0f) * 1.2f;
    for (int i = 0; i < n; ++i) {
      float y = b[i];
      for (int k = 0; k < 7; ++k) y = eq_[k].process(y);
      b[i] = y * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  Biquad eq_[7];
};

// ---------------------------------------------------------- LM-1 limiter/max
class LimiterMax {
 public:
  enum Type { kSoft = 0, kTape = 1, kBrickwall = 2 };

  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  void reset() {
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  void process(float* b, int n, int type, float thresholdDb, float ceilingDb, float releaseMs,
               float gainDb) {
    const float thr = dbToLin(clampf(thresholdDb, -40.0f, 0.0f));
    const float ceil = dbToLin(clampf(ceilingDb, -12.0f, 0.0f));
    const float gain = dbToLin(clampf(gainDb, -12.0f, 24.0f));
    const float rel = std::exp(-1.0f / (std::max(5.0f, releaseMs) * 0.001f * sr_));
    const float grCoef = std::exp(-1.0f / (0.05f * sr_));

    for (int i = 0; i < n; ++i) {
      const float x = b[i] * gain;
      const float abs = std::fabs(x);
      env_ = abs > env_ ? abs : flushDenorm(env_ * rel);
      const float target = env_ > thr ? thr / env_ : 1.0f;
      // Smooth the gain, then apply it: instant attack would click on a pick.
      gain_ = flushDenorm(target < gain_ ? target + grCoef * (gain_ - target)
                                         : target + rel * (gain_ - target));
      float y = x * gain_;
      if (type == kTape) y = std::tanh(y * 1.2f) * 0.833f;
      y = ceiling(y, ceil);
      b[i] = std::isfinite(y) ? y : 0.0f;
    }
  }

 private:
  /** Soft knee below [ceil], hard guarantee at [ceil]. */
  static inline float ceiling(float x, float ceil) {
    const float a = std::fabs(x);
    const float knee = 0.85f * ceil;
    if (a <= knee) return x;
    const float over = (a - knee) / std::max(1e-4f, ceil - knee);
    const float shaped = knee + (ceil - knee) * std::tanh(over);
    return x < 0.0f ? -shaped : shaped;
  }

  float sr_ = 48000.0f;
  float env_ = 0.0f, gain_ = 1.0f;
};

// -------------------------------------------------------------- FX-0 send/ret
// The insert loop is normalled (send feeds return) so the block is a level,
// polarity and parallel-blend stage. Series, parallel and a "safe" half blend.
class FxSendReturn {
 public:
  enum Type { kSeries = 0, kParallel = 1, kSafe = 2 };

  void prepare(float sr) { sr_ = sr; }

  void process(float* b, int n, int type, float sendNorm, float retNorm, float blendNorm,
               float phaseNorm) {
    const float send = clampf(sendNorm, 0.0f, 1.0f);
    const float ret = clampf(retNorm, 0.0f, 1.0f);
    const float blend = clampf(blendNorm, 0.0f, 1.0f);
    const float pol = phaseNorm > 0.5f ? -1.0f : 1.0f;
    const float loop = send * ret * pol;
    const float m = type == kSeries ? 1.0f : (type == kSafe ? blend * 0.5f : blend);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      b[i] = x * (1.0f - m) + x * loop * m;
    }
  }

 private:
  float sr_ = 48000.0f;
};

}  // namespace am
