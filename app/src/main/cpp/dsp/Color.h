// Colour blocks: slow-gear swell, clean boost, exciter, vibrato, rotary,
// ring modulator, bit crusher and stereo doubler.
#pragma once

#include "Common.h"
#include "TimeFx.h"  // DelayLine

namespace am {

// Slow Gear: pick-triggered volume swell (fast reset, slow ramp in).
class Swell {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
  }

  void reset() {
    env_ = 0.0f;
    gain_ = 0.0f;
  }

  void process(float* b, int n, float sens, float attackMs, float curve, float level, float mix) {
    const float thr = 0.0015f + (1.0f - clampf(sens, 0.0f, 1.0f)) * 0.05f;
    const float atk = 1.0f - std::exp(-1.0f / (std::max(5.0f, attackMs) * 0.001f * sr_));
    const float rel = 1.0f - std::exp(-1.0f / (0.045f * sr_));
    const float envA = 1.0f - std::exp(-1.0f / (0.004f * sr_));
    const float envR = 1.0f - std::exp(-1.0f / (0.16f * sr_));
    const float shape = 0.3f + clampf(curve, 0.0f, 1.0f) * 1.9f;
    const float lvl = clampf(level, 0.0f, 1.5f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float ax = std::fabs(x);
      env_ += (ax > env_ ? envA : envR) * (ax - env_);
      const float target = env_ > thr ? 1.0f : 0.0f;
      gain_ += (target > gain_ ? atk : rel) * (target - gain_);
      const float ramp = std::pow(clampf(gain_, 0.0f, 1.0f), shape);
      const float wet = x * ramp * lvl;
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f, env_ = 0.0f, gain_ = 0.0f;
};

// Clean boost with a tilt tone control (TC-style sparkle to fat).
class Booster {
 public:
  void prepare(float sr) {
    sr_ = sr;
    tone_.setCutoff(sr, 800.0f);
    reset();
  }

  void reset() { tone_.reset(); }

  void process(float* b, int n, float gainDb, float toneNorm, float level, float mix) {
    const float g = dbToLin(clampf(gainDb, -12.0f, 24.0f));
    const float tilt = (clampf(toneNorm, 0.0f, 1.0f) - 0.5f) * 1.4f;
    const float lvl = clampf(level, 0.0f, 1.5f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float lp = tone_.lp(x);
      const float hp = x - lp;
      const float shaped = lp * (1.0f - tilt) + hp * (1.0f + tilt);
      const float wet = shaped * g * lvl;
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  OnePole tone_;
};

// Aural exciter: band-limited harmonics added on top of the dry signal.
class Exciter {
 public:
  void prepare(float sr) {
    sr_ = sr;
    hp1_.setCutoff(sr, 2500.0f);
    hp2_.setCutoff(sr, 4000.0f);
    reset();
  }

  void reset() {
    hp1_.reset();
    hp2_.reset();
  }

  void process(float* b, int n, float freq, float drive, float level, float mix) {
    hp1_.setCutoff(sr_, clampf(freq, 800.0f, 8000.0f));
    hp2_.setCutoff(sr_, clampf(freq * 1.7f, 1200.0f, 12000.0f));
    const float d = 1.0f + clampf(drive, 0.0f, 1.0f) * 9.0f;
    const float lvl = clampf(level, 0.0f, 1.5f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float h1 = std::tanh(hp1_.hp(x) * d) * 0.32f;
      const float h2 = std::tanh(hp2_.hp(x) * d * 1.6f) * 0.18f;
      const float wet = x + (h1 + h2) * lvl;
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  OnePole hp1_, hp2_;
};

// True vibrato: pitch modulation from a swept delay, no dry path at full mix.
class Vibrato {
 public:
  void prepare(float sr) {
    sr_ = sr;
    line_.prepare(sr, 0.05f);
    lfo_.setPhase(0.0f);
    reset();
  }

  void reset() {
    line_.clear();
    tone_.reset();
  }

  void process(float* b, int n, float rateHz, float depthNorm, float toneNorm, float mix) {
    lfo_.setRate(rateHz, sr_);
    tone_.setLowpass(sr_, 1400.0f + clampf(toneNorm, 0.0f, 1.0f) * 6000.0f, 0.7f);
    const float depth = 0.0002f + clampf(depthNorm, 0.0f, 1.0f) * 0.0045f;
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      line_.write(x);
      const float delay = 0.0055f + depth * (0.5f + 0.5f * lfo_.next());
      const float wet = tone_.process(line_.readInterp(delay * sr_));
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine line_;
  Lfo lfo_;
  Biquad tone_;
};

// Rotary speaker: doppler comb + amplitude modulation with a phase offset.
class Rotary {
 public:
  void prepare(float sr) {
    sr_ = sr;
    line_.prepare(sr, 0.03f);
    lfoDop_.setPhase(0.0f);
    lfoAmp_.setPhase(0.33f);
    reset();
  }

  void reset() { line_.clear(); }

  void process(float* b, int n, float rateHz, float depthNorm, float widthNorm, float mix) {
    lfoDop_.setRate(rateHz, sr_);
    lfoAmp_.setRate(rateHz, sr_);
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float d = 0.0003f + depth * 0.0022f;
    const float width = clampf(widthNorm, 0.0f, 1.0f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      line_.write(x);
      const float dop = 0.0035f + d * (0.5f + 0.5f * lfoDop_.next());
      const float delayed = line_.readInterp(dop * sr_);
      const float amp = 1.0f - depth * 0.55f * (0.5f + 0.5f * lfoAmp_.next());
      const float wet = (delayed * 0.62f + x * 0.38f) * amp * (1.0f + width * 0.25f);
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine line_;
  Lfo lfoDop_, lfoAmp_;
};

// Ring modulator: dry x sine carrier with a tone filter on the product.
class RingMod {
 public:
  void prepare(float sr) {
    sr_ = sr;
    tone_.reset();
    phase_ = 0.0f;
  }

  void reset() {
    tone_.reset();
    phase_ = 0.0f;
  }

  enum Type { kSine = 0, kTriangle = 1, kSquare = 2 };

  void process(float* b, int n, int type, float freqHz, float toneNorm, float mix) {
    inc_ = clampf(freqHz, 20.0f, 4000.0f) / sr_;
    tone_.setLowpass(sr_, 900.0f + clampf(toneNorm, 0.0f, 1.0f) * 7000.0f, 0.8f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      phase_ += inc_;
      if (phase_ >= 1.0f) phase_ -= 1.0f;
      float carrier;
      if (type == kTriangle) {
        carrier = 4.0f * std::fabs(phase_ - 0.5f) - 1.0f;
      } else if (type == kSquare) {
        carrier = phase_ < 0.5f ? 1.0f : -1.0f;
      } else {
        carrier = std::sin(2.0f * kPi * phase_);
      }
      const float wet = tone_.process(x * carrier);
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f, phase_ = 0.0f, inc_ = 0.0f;
  Biquad tone_;
};

// Bit crusher: bit-depth quantisation plus sample-rate decimation.
class BitCrusher {
 public:
  void prepare(float sr) {
    sr_ = sr;
    hold_ = 0.0f;
    phase_ = 0.0f;
    tone_.reset();
  }

  void reset() {
    hold_ = 0.0f;
    phase_ = 0.0f;
    tone_.reset();
  }

  enum Type { kRetro = 0, kCrush = 1, kTelephone = 2 };

  void process(float* b, int n, int type, float bits, float rateKhz, float toneNorm, float mix) {
    // RETRO keeps the low end, CRUSH is the full lo-fi, TELEPHONE is a band-limited
    // 300-3000 Hz line so the crushed copy still reads as speech-band.
    float bitDepth = bits;
    float rate = rateKhz;
    if (type == kCrush) bitDepth = std::min(bits, 6.0f);
    if (type == kTelephone) {
      bitDepth = std::min(bits, 7.0f);
      rate = std::min(rateKhz, 8.0f);
    }
    const float levels = std::pow(2.0f, clampf(bitDepth, 3.0f, 16.0f)) - 1.0f;
    const float step = clampf(rate * 1000.0f, 500.0f, sr_) / sr_;
    if (type == kTelephone) {
      tone_.setBandpass(sr_, 1200.0f, 0.9f);
    } else {
      tone_.setLowpass(sr_, 1200.0f + clampf(toneNorm, 0.0f, 1.0f) * 8000.0f, 0.7f);
    }
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      phase_ += step;
      if (phase_ >= 1.0f) {
        phase_ -= 1.0f;
        hold_ = std::round(x * levels) / levels;
      }
      const float wet = tone_.process(hold_);
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f, hold_ = 0.0f, phase_ = 0.0f;
  Biquad tone_;
};

// Stereo doubler: two detuned short delays summed with the dry signal.
class Doubler {
 public:
  void prepare(float sr) {
    sr_ = sr;
    lineA_.prepare(sr, 0.08f);
    lineB_.prepare(sr, 0.08f);
    lfoA_.setPhase(0.0f);
    lfoB_.setPhase(0.5f);
    reset();
  }

  void reset() {
    lineA_.clear();
    lineB_.clear();
  }

  void process(float* b, int n, float timeMs, float widthNorm, float level, float mix) {
    const float base = clampf(timeMs, 2.0f, 60.0f) * 0.001f;
    const float width = clampf(widthNorm, 0.0f, 1.0f);
    lfoA_.setRate(0.31f, sr_);
    lfoB_.setRate(0.27f, sr_);
    const float lvl = clampf(level, 0.0f, 1.5f);
    const float m = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      lineA_.write(x);
      lineB_.write(x);
      const float dA = base * (1.0f + 0.06f * width * lfoA_.next());
      const float dB = base * (1.12f + 0.09f * width * lfoB_.next());
      const float doubled = (lineA_.readInterp(dA * sr_) + lineB_.readInterp(dB * sr_)) * 0.5f;
      const float wet = x * 0.75f + doubled * lvl * 0.75f;
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineA_, lineB_;
  Lfo lfoA_, lfoB_;
};

}  // namespace am
