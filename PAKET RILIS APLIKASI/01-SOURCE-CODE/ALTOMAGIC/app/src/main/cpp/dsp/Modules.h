// Per-sample effects that operate on a mono block: gate, compressor, auto-wah,
// drive (4x oversampled) and amp/preamp.
#pragma once

#include "Common.h"
#include "Oversample.h"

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
    // 40 Hz, not 110: a highpass that high pulled the detector down on low notes,
    // so the gate closed early and chopped the tail of every low E.
    hp1_.setHighpass(sr, 40.0f, 0.707f);
    hp2_.setHighpass(sr, 40.0f, 0.707f);
    hp1_.reset();
    hp2_.reset();
    env_ = 0.0f;
    gain_ = 0.0f;
    hold_ = 0;
    open_ = false;
  }

  void process(float* b, int n, float thresholdDb, float releaseSeconds, float sensNorm,
               float attackMs, float holdMs, float depthNorm) {
    const float openThr = dbToLin(thresholdDb);
    // Wide hysteresis: the gate must not re-open on the noise it just closed over.
    const float closeThr = openThr * 0.55f;
    const float release = std::max(0.03f, releaseSeconds);
    const float relCoef = std::exp(-1.0f / (release * sr_));
    const float attack = std::max(0.0002f, attackMs * 0.001f);
    const float atkCoef = std::exp(-1.0f / (attack * sr_));
    const float openCoef = atkCoef;
    const float closeCoef = std::exp(-1.0f / (release * 0.6f * sr_));
    // A detector boost of 4x turned mains buzz into a trigger, so the gate
    // machine-gunned on every 50 Hz peak: that is the "snare" burst and the
    // "kretek" chop. 2x is enough to catch a quiet pick and deaf to the floor.
    const float sens = 0.7f + sensNorm * 1.3f;
    const int holdSamples = std::max(1, static_cast<int>(holdMs * 0.001f * sr_));
    // Depth is how far the gate ducks when closed: 100 % mutes, 0 % never touches
    // the signal.
    const float floorGain = clampf(1.0f - depthNorm, 0.0f, 1.0f);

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
        // Hysteresis: closing needs the envelope to fall to 55 % of the open
        // threshold, so a decaying note cannot chatter the gate at the boundary.
        if (env_ > closeThr) hold_ = holdSamples;
        else if (--hold_ <= 0) open_ = false;
      }
      const float target = open_ ? 1.0f : floorGain;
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

/**
 * Always-on downward expander that lives right after the hum filters.
 *
 * Mains buzz, hiss and a dirty jack sit far below any note, so a gentle 2:1
 * expansion below -68 dBFS takes 20 dB off the noise floor without ever touching
 * a pick, a decay or a muted string. This is the block that makes the panel quiet
 * between notes; the noise gate module stays available for a hard mute.
 */
class NoiseFloor {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  void process(float* b, int n, float thresholdDb, float ratio, float maxDuckDb) {
    const float thr = dbToLin(thresholdDb);
    const float atk = std::exp(-1.0f / (0.003f * sr_));
    const float rel = std::exp(-1.0f / (0.300f * sr_));
    const float smooth = std::exp(-1.0f / (0.015f * sr_));
    const float floorGain = dbToLin(-maxDuckDb);
    const float slope = 1.0f - 1.0f / std::max(1.0f, ratio);

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float rect = std::fabs(x);
      env_ = rect > env_ ? atk * env_ + (1.0f - atk) * rect : rel * env_ + (1.0f - rel) * rect;
      float target = 1.0f;
      if (env_ < thr && env_ > 1.0e-7f) {
        target = clampf(dbToLin(linToDb(env_ / thr) * slope), floorGain, 1.0f);
      }
      gain_ = flushDenorm(target + smooth * (gain_ - target));
      b[i] = x * gain_;
    }
  }

  float gain() const { return gain_; }

 private:
  float sr_ = 48000.0f;
  float env_ = 0.0f, gain_ = 1.0f;
};

class Compressor {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    grDb_ = 0.0f;
  }

  /**
   * [kneeDb] is the width of the soft knee: 0 dB is the original hard knee, wider values
   * ease the ratio in over that many dB so the compression starts inaudibly.
   */
  void process(float* b, int n, float thresholdDb, float ratio, float attackMs, float releaseMs,
               float levelNorm, float kneeDb) {
    const float thr = dbToLin(thresholdDb);
    const float knee = clampf(kneeDb, 0.0f, 36.0f);
    const float halfKnee = knee * 0.5f;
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
      if (env_ > 1e-9f) {
        const float overDb = linToDb(env_ / thr);
        if (knee <= 0.0f) {
          if (overDb > 0.0f) reductionDb = overDb * slope;
        } else if (overDb >= halfKnee) {
          reductionDb = overDb * slope;
        } else if (overDb > -halfKnee) {
          // inside the knee the ratio fades in quadratically and the curve meets the
          // hard-knee line at overDb == halfKnee
          const float t = overDb + halfKnee;
          reductionDb = slope * t * t / (2.0f * knee);
        }
      }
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
    const float makeup = 1.7f + qClamped * 0.5f;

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
    os_.prepare(sr);
    reset();
    updateTone(50.0f, 50.0f, 50.0f, 50.0f);
  }

  void reset() {
    os_.reset();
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
    // Cancel the offset the *shaper* makes at rest, not tanh(bias): the fuzz curve
    // has 2.4x gain and a 0.85 scale, so subtracting tanh left -0.25 of DC on the
    // output. That offset thumped on every preset change and rode the cab/EQ as a
    // constant push, which is what made the distorted patches hum and rasp.
    const float biasOffset = shape(bias, type);
    const float makeup = type == kFuzz ? 0.55f : 1.0f;

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float acc = os_.process(x * drive, [&](float u) {
        return shape(u + bias, type) - biasOffset;
      });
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
  Oversample4 os_;
  Biquad bass_, mid_, treble_, presence_;
};

class Amp {
 public:
  enum Type { kClean = 0, kCrunch = 1, kLead = 2, kModern = 3 };

  void prepare(float sr) {
    sr_ = sr;
    os_.prepare(sr);
    reset();
    updateTone(50.0f, 50.0f, 50.0f);
  }

  void reset() {
    os_.reset();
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
    // Same rule as Drive: the resting point of the shaper is the offset to remove.
    const float biasOffset = std::tanh(bias);
    const float envCoef = std::exp(-1.0f / (0.012f * sr_ * 4.0f));

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      float out = os_.process(x * gain, [&](float u) {
        env_ = std::fabs(u) + envCoef * (env_ - std::fabs(u));
        const float supply = 1.0f - sag * clampf(env_ * 2.4f, 0.0f, 1.0f);
        const float shaped = std::tanh(u * supply + bias) - biasOffset;
        return shaped / (1.0f + 0.35f * std::fabs(shaped));
      });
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
  Oversample4 os_;
  Biquad bass_, mid_, treble_;
};

}  // namespace am
