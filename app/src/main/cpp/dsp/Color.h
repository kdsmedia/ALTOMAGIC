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
    // LEVEL 0..100 % spans 0.45 .. 1.20, so the factory 60 % sits just under unity
    // and a patch that opens the pot cannot slam the next pedal's input.
    const float lvl = 0.45f + clampf(level, 0.0f, 1.0f) * 0.75f;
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

  void reset() {
    tone_.reset();
    bass_.reset();
    treble_.reset();
  }

  void process(float* b, int n, float gainDb, float toneNorm, float level, float mix,
               float bassNorm, float trebleNorm) {
    const float g = dbToLin(clampf(gainDb, -12.0f, 24.0f));
    const float tilt = (clampf(toneNorm, 0.0f, 1.0f) - 0.5f) * 1.4f;
    const float lvl = clampf(level, 0.0f, 1.5f);
    const float m = clampf(mix, 0.0f, 1.0f);
    // BASS and TREBLE are shelves around the tilt, flat at 50 %.
    bass_.setLowShelf(sr_, 120.0f, (clampf(bassNorm, 0.0f, 1.0f) - 0.5f) * 24.0f);
    treble_.setHighShelf(sr_, 3000.0f, (clampf(trebleNorm, 0.0f, 1.0f) - 0.5f) * 24.0f);
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float lp = tone_.lp(x);
      const float hp = x - lp;
      const float shaped = lp * (1.0f - tilt) + hp * (1.0f + tilt);
      const float wet = treble_.process(bass_.process(shaped)) * g * lvl;
      b[i] = x * (1.0f - m) + wet * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  OnePole tone_;
  Biquad bass_, treble_;
};

}  // namespace am
