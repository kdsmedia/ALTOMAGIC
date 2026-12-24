// Mono gain-stage blocks: distortion, fuzz, speaker cab and graphic EQ.
#pragma once

#include "Common.h"
#include "Oversample.h"

namespace am {

// 4x oversampled waveshaper with tone stack and bite (pre-emphasis).
class Distortion {
 public:
  enum Type { kClassic = 0, kModern = 1, kMetal = 2 };

  void prepare(float sr) {
    sr_ = sr;
    os_.prepare(sr);
    reset();
    updateTone(55.0f, 45.0f);
  }

  void reset() {
    os_.reset();
    tone_.reset();
    bite_.reset();
    dcX_ = dcY_ = 0.0f;
  }

  void updateTone(float toneNorm, float biteNorm) {
    tone_.setLowpass(sr_, 900.0f + toneNorm * 105.0f, 0.7f);
    bite_.setHighShelf(sr_, 1800.0f, (biteNorm - 50.0f) * 0.22f);
  }

  void process(float* b, int n, int type, float gainNorm, float levelNorm, float mixNorm) {
    const float gainBase[3] = {6.0f, 22.0f, 60.0f};
    const float gain = gainBase[type] * (0.3f + gainNorm * 2.4f);
    const float level = 0.45f + levelNorm * 1.05f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float x = bite_.process(dry);
      const float y = os_.process(x, [&](float u) { return shape(u * gain, type); });
      dcY_ = y - dcX_ + 0.9994f * dcY_;
      dcX_ = y;
      float out = tone_.process(dcY_) * level;
      out = out / (1.0f + 0.25f * std::fabs(out));
      b[i] = dry * (1.0f - mix) + out * mix;
    }
  }

 private:
  static inline float shape(float u, int type) {
    switch (type) {
      case kModern:
        return std::tanh(u * 0.9f) * 0.95f;
      case kMetal: {
        const float s = std::tanh(u * 1.6f);
        return s * (0.55f + 0.45f * std::fabs(s));
      }
      default:
        return u > 0.0f ? 1.0f - std::exp(-u) : -(1.0f - std::exp(u * 1.25f));
    }
  }

  float sr_ = 48000.0f;
  float dcX_ = 0.0f, dcY_ = 0.0f;
  Oversample4 os_;
  Biquad tone_, bite_;
};

// Germanium-style fuzz: asymmetric clip, starved bias and a low-passed top end.
class Fuzz {
 public:
  enum Type { kGermanium = 0, kSilicon = 1, kMuff = 2 };

  void prepare(float sr) {
    sr_ = sr;
    os_.prepare(sr);
    reset();
    updateTone(55.0f);
  }

  void reset() {
    os_.reset();
    tone_.reset();
    hp_.reset();
    hp_.setCutoff(sr_, 70.0f);
    z_ = 0.0f;
  }

  void updateTone(float toneNorm) { tone_.setLowpass(sr_, 700.0f + toneNorm * 120.0f, 0.72f); }

  void process(float* b, int n, int type, float gainNorm, float biasNorm, float levelNorm,
               float mixNorm) {
    const float gainBase[3] = {18.0f, 34.0f, 52.0f};
    const float gain = gainBase[type] * (0.35f + gainNorm * 2.2f);
    const float bias = (biasNorm - 0.5f) * 0.9f;
    // The fuzz curve is asymmetric (0.85 on the down stroke), so its resting value
    // is not tanh(bias). Measuring it here keeps silence silent.
    const float biasOffset = fuzzCurve(bias, type);
    const float level = 0.4f + levelNorm * 1.0f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float shaped = os_.process(dry * gain, [&](float u) {
        const float s = fuzzCurve(u + bias, type) - biasOffset;
        return s * 0.9f + 0.1f * s * s * s;
      });
      float y = tone_.process(shaped) * level;
      y = hp_.hp(y);
      b[i] = dry * (1.0f - mix) + y * mix;
    }
  }

 private:
  /** Starve the transistor: the positive rail clips earlier than the negative. */
  static inline float fuzzCurve(float u, int type) {
    const float up = std::tanh(u);
    const float dn = std::tanh(u * (type == kMuff ? 0.7f : 0.55f)) * 0.85f;
    return u > 0.0f ? up : dn;
  }

  float sr_ = 48000.0f;
  float z_ = 0.0f;
  Oversample4 os_;
  Biquad tone_;
  OnePole hp_;
};

// Speaker cabinet: low/high cut, low-mid dip, presence peak and mic position.
class Cab {
 public:
  enum Type { k4x12 = 0, k2x12 = 1, k1x12 = 2, kCombo = 3 };

  void prepare(float sr) {
    sr_ = sr;
    hp_.setCutoff(sr, 80.0f);
    reset();
    update(80.0f, 6500.0f, 45.0f, 40.0f, 35.0f);
  }

  void reset() {
    hp_.reset();
    lp_.reset();
    dip_.reset();
    peak_.reset();
  }

  void update(float lowCutHz, float highCutHz, float presenceNorm, float resoNorm, float micNorm) {
    hp_.setCutoff(sr_, clampf(lowCutHz, 30.0f, 400.0f));
    lp_.setCutoff(sr_, clampf(highCutHz, 1500.0f, 12000.0f));
    dip_.setPeaking(sr_, 420.0f, 0.9f, -(6.0f + resoNorm * 0.08f));
    const float peakHz = 1600.0f + presenceNorm * 26.0f + (micNorm - 50.0f) * 12.0f;
    peak_.setPeaking(sr_, clampf(peakHz, 900.0f, 5200.0f), 1.1f, (presenceNorm - 45.0f) * 0.18f);
  }

  void process(float* b, int n, int type, float levelNorm, float mixNorm) {
    // Cabinet voicing differences: bigger boxes resonate lower and cut sooner.
    static const float kReso[4] = {70.0f, 85.0f, 100.0f, 115.0f};
    static const float kTop[4] = {6200.0f, 6800.0f, 7400.0f, 8200.0f};
    const float reso = kReso[type];
    const float top = kTop[type];
    hp_.setCutoff(sr_, reso);
    lp_.setCutoff(sr_, top);
    const float level = 0.5f + levelNorm * 1.0f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      float y = hp_.hp(dry);
      y = dip_.process(y);
      y = peak_.process(y);
      y = lp_.lp(y) * level;
      b[i] = dry * (1.0f - mix) + y * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  OnePole hp_, lp_;
  Biquad dip_, peak_;
};

// Five-band tone stack with a sweepable parametric mid and output level.
class Eq {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
    update(50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f);
  }

  void reset() {
    low_.reset();
    lowMid_.reset();
    mid_.reset();
    highMid_.reset();
    high_.reset();
  }

  void update(float low, float lowMid, float mid, float highMid, float high, float freqHz, float q) {
    const float scale = 0.30f;
    low_.setLowShelf(sr_, 110.0f, (low - 50.0f) * scale);
    lowMid_.setPeaking(sr_, 320.0f, 0.9f, (lowMid - 50.0f) * scale);
    mid_.setPeaking(sr_, clampf(freqHz, 200.0f, 4000.0f), clampf(q, 0.3f, 8.0f),
                    (mid - 50.0f) * scale);
    highMid_.setPeaking(sr_, 2600.0f, 0.9f, (highMid - 50.0f) * scale);
    high_.setHighShelf(sr_, 6800.0f, (high - 50.0f) * scale);
  }

  void process(float* b, int n, float levelNorm) {
    const float level = 0.5f + levelNorm;
    for (int i = 0; i < n; ++i) {
      float y = low_.process(b[i]);
      y = lowMid_.process(y);
      y = mid_.process(y);
      y = highMid_.process(y);
      y = high_.process(y);
      b[i] = y * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  Biquad low_, lowMid_, mid_, highMid_, high_;
};

}  // namespace am
