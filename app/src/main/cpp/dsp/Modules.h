// Per-sample effects that operate on a mono block: gate, compressor, auto-wah,
// drive (4x oversampled) and amp/preamp.
#pragma once

#include "Common.h"

namespace am {

/**
 * Noise gate: detection runs on a high-passed copy of the input so mains hum and
 * handling rumble cannot hold the gate open, and the gain ramps smoothly with a
 * hold stage, so a noisy jack is silenced instead of machine-gunning.
 */
class Gate {
 public:
  void prepare(float sr) {
    sr_ = sr;
    hp1_.setHighpass(sr, 110.0f, 0.707f);
    hp2_.setHighpass(sr, 110.0f, 0.707f);
    hp1_.reset();
    hp2_.reset();
    env_ = 0.0f;
    gain_ = 0.0f;
    hold_ = 0;
    open_ = false;
  }

  void process(float* b, int n, float thresholdDb, float releaseSeconds, float sensNorm) {
    const float openThr = dbToLin(thresholdDb);
    const float closeThr = openThr * 0.72f;
    const float release = std::max(0.03f, releaseSeconds);
    const float relCoef = std::exp(-1.0f / (release * sr_));
    const float atkCoef = std::exp(-1.0f / (0.0015f * sr_));
    const float openCoef = std::exp(-1.0f / (0.004f * sr_));
    const float closeCoef = std::exp(-1.0f / (release * 0.6f * sr_));
    const float sens = 0.9f + sensNorm * 3.4f;
    const int holdSamples = static_cast<int>(0.05f * sr_);

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      float detect = hp2_.process(hp1_.process(x));
      const float rect = std::fabs(detect) * sens;
      env_ = rect > env_ ? atkCoef * env_ + (1.0f - atkCoef) * rect
                         : relCoef * env_ + (1.0f - relCoef) * rect;
      if (env_ > openThr) {
        open_ = true;
        hold_ = holdSamples;
      } else if (open_) {
        if (--hold_ <= 0) open_ = false;
      }
      const float target = open_ ? 1.0f : 0.0f;
      const float coef = target > gain_ ? openCoef : closeCoef;
      gain_ = target + coef * (gain_ - target);
      b[i] = x * gain_;
    }
  }

  bool isOpen() const { return open_; }
  float gain() const { return gain_; }
  float envDbg() const { return env_; }

 private:
  float sr_ = 48000.0f;
  Biquad hp1_, hp2_;
  float env_ = 0.0f, gain_ = 0.0f;
  int hold_ = 0;
  bool open_ = false;
};

class Compressor {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    grDb_ = 0.0f;
  }

  void process(float* b, int n, float thresholdDb, float ratio, float attackMs, float releaseMs,
               float levelNorm) {
    const float thr = dbToLin(thresholdDb);
    const float atk = std::exp(-1.0f / (std::max(0.05f, attackMs) * 0.001f * sr_));
    const float rel = std::exp(-1.0f / (std::max(1.0f, releaseMs) * 0.001f * sr_));
    const float slope = 1.0f - 1.0f / std::max(1.0f, ratio);
    const float makeup = 0.6f + levelNorm * 1.5f;
    const float grCoef = std::exp(-1.0f / (0.06f * sr_));

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float rect = std::fabs(x);
      env_ = rect > env_ ? atk * env_ + (1.0f - atk) * rect : rel * env_ + (1.0f - rel) * rect;
      float reductionDb = 0.0f;
      if (env_ > thr) reductionDb = linToDb(env_ / thr) * slope;
      grDb_ = reductionDb + grCoef * (grDb_ - reductionDb);
      b[i] = x * dbToLin(-reductionDb) * makeup;
    }
  }

  float gainReductionDb() const { return grDb_; }

 private:
  float sr_ = 48000.0f;
  float env_ = 0.0f, grDb_ = 0.0f;
};

class Wah {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    filter_.reset();
    counter_ = 0;
  }

  void process(float* b, int n, float sensNorm, float attackMs, float decayMs, float freqHz,
               float q) {
    const float sens = 0.5f + sensNorm * 3.0f;
    const float atk = std::exp(-1.0f / (std::max(0.1f, attackMs) * 0.001f * sr_));
    const float rel = std::exp(-1.0f / (std::max(5.0f, decayMs) * 0.001f * sr_));
    const float base = clampf(freqHz, 150.0f, 2400.0f);
    const float qClamped = clampf(q, 0.5f, 12.0f);
    const float makeup = 1.4f + qClamped * 0.45f;

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float rect = std::fabs(x) * sens;
      env_ = rect > env_ ? atk * env_ + (1.0f - atk) * rect : rel * env_ + (1.0f - rel) * rect;
      if ((counter_++ & 15) == 0) {
        const float cutoff = clampf(base * std::pow(2.0f, env_ * 3.6f), 180.0f, 4200.0f);
        filter_.setBandpass(sr_, cutoff, qClamped);
      }
      b[i] = filter_.process(x) * makeup;
    }
  }

 private:
  float sr_ = 48000.0f;
  float env_ = 0.0f;
  int counter_ = 0;
  Biquad filter_;
};

class Drive {
 public:
  enum Type { kTubeOd = 0, kClassicDist = 1, kFuzz = 2, kHighGain = 3 };

  void prepare(float sr) {
    sr_ = sr;
    const float os = sr_ * 4.0f;
    up1_.setLowpass(os, 0.42f * os, 0.707f);
    up2_.setLowpass(os, 0.42f * os, 0.707f);
    down1_.setLowpass(os, 0.42f * os, 0.707f);
    down2_.setLowpass(os, 0.42f * os, 0.707f);
    reset();
    updateTone(50.0f, 50.0f, 50.0f, 50.0f);
  }

  void reset() {
    up1_.reset();
    up2_.reset();
    down1_.reset();
    down2_.reset();
    dcY_ = 0.0f;
    dcX_ = 0.0f;
    prev_ = 0.0f;
  }

  void updateTone(float bass, float middle, float treble, float presence) {
    bass_.setLowShelf(sr_, 110.0f, (bass - 50.0f) * 0.28f);
    mid_.setPeaking(sr_, 750.0f, 0.9f, (middle - 50.0f) * 0.30f);
    treble_.setHighShelf(sr_, 2600.0f, (treble - 50.0f) * 0.30f);
    presence_.setPeaking(sr_, 4200.0f, 1.1f, (presence - 50.0f) * 0.26f);
  }

  void process(float* b, int n, int type, float gainNorm, float volumeNorm) {
    const float gainBase[4] = {2.5f, 9.0f, 26.0f, 55.0f};
    const float drive = gainBase[type] * (0.35f + gainNorm * 1.9f);
    const float volume = 0.55f + volumeNorm * 1.1f;
    const float bias = type == kTubeOd ? 0.18f : (type == kFuzz ? -0.35f : 0.0f);
    const float biasTanh = std::tanh(bias);
    const float makeup = type == kFuzz ? 0.55f : 1.0f;

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      float acc = 0.0f;
      for (int k = 0; k < 4; ++k) {
        float u = (k == 0 ? x * 4.0f : 0.0f);
        u = up2_.process(up1_.process(u));
        const float shaped = shape(u * drive + bias, type) - biasTanh;
        acc = down2_.process(down1_.process(shaped));
      }
      float y = acc * makeup;
      dcY_ = y - dcX_ + 0.9995f * dcY_;
      dcX_ = y;
      y = dcY_;
      y = bass_.process(y);
      y = mid_.process(y);
      y = treble_.process(y);
      y = presence_.process(y);
      b[i] = y * volume;
      prev_ = y;
    }
  }

 private:
  static inline float shape(float u, int type) {
    switch (type) {
      case kClassicDist:
        return u > 0.0f ? (1.0f - std::exp(-u)) : -(1.0f - std::exp(u * 1.4f)) * 0.7f;
      case kFuzz:
        return std::tanh(u * 2.4f) * 0.85f;
      case kHighGain:
        return std::tanh(u * 1.35f);
      default:
        return std::tanh(u);
    }
  }

  float sr_ = 48000.0f;
  float dcX_ = 0.0f, dcY_ = 0.0f, prev_ = 0.0f;
  Biquad up1_, up2_, down1_, down2_;
  Biquad bass_, mid_, treble_, presence_;
};

class Amp {
 public:
  enum Type { kClean = 0, kCrunch = 1, kLead = 2, kModern = 3 };

  void prepare(float sr) {
    sr_ = sr;
    reset();
    updateTone(50.0f, 50.0f, 50.0f);
  }

  void reset() {
    dc_ = 0.0f;
    hp_ = 0.0f;
    env_ = 0.0f;
  }

  void updateTone(float bass, float mid, float treble) {
    bass_.setLowShelf(sr_, 110.0f, (bass - 50.0f) * 0.30f);
    mid_.setPeaking(sr_, 800.0f, 0.8f, (mid - 50.0f) * 0.28f);
    treble_.setHighShelf(sr_, 3000.0f, (treble - 50.0f) * 0.30f);
  }

  void process(float* b, int n, int type, float driveNorm, float masterNorm, float sagNorm,
               float biasNorm) {
    const float gainBase[4] = {3.0f, 12.0f, 28.0f, 55.0f};
    const float gain = gainBase[type] * (0.4f + driveNorm * 1.6f);
    const float master = 0.5f + masterNorm * 1.3f;
    const float sag = sagNorm * 0.55f;
    const float bias = (biasNorm - 0.5f) * 0.5f;
    const float biasTanh = std::tanh(bias);
    const float envCoef = std::exp(-1.0f / (0.012f * sr_));

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      env_ = std::fabs(x) + envCoef * (env_ - std::fabs(x));
      const float supply = 1.0f - sag * clampf(env_ * 2.4f, 0.0f, 1.0f);
      float out = std::tanh(x * gain * supply + bias) - biasTanh;
      out = out / (1.0f + 0.35f * std::fabs(out));
      dc_ = out - hp_ + 0.9995f * dc_;
      hp_ = out;
      out = bass_.process(dc_);
      out = mid_.process(out);
      out = treble_.process(out);
      b[i] = out * master;
    }
  }

 private:
  float sr_ = 48000.0f;
  float dc_ = 0.0f, hp_ = 0.0f, env_ = 0.0f;
  Biquad bass_, mid_, treble_;
};

}  // namespace am
