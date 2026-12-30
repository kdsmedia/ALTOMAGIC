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
               float attackMs, float holdMs, float depthNorm, float hysteresisDb) {
    const float openThr = dbToLin(thresholdDb);
    // Hysteresis is the gap between the open and the close threshold, in dB, so the gate
    // cannot re-open on the noise it just closed over and chatter at the boundary. It is
    // a knob now: 5 dB reproduces the fixed 0.55 factor this stage shipped with.
    const float closeThr = openThr * dbToLin(-clampf(hysteresisDb, 0.0f, 24.0f));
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
               float levelNorm, float kneeDb, float sustainNorm) {
    const float thr = dbToLin(thresholdDb);
    const float knee = clampf(kneeDb, 0.0f, 36.0f);
    const float halfKnee = knee * 0.5f;
    const float atk = std::exp(-1.0f / (std::max(0.05f, attackMs) * 0.001f * sr_));
    const float rel = std::exp(-1.0f / (std::max(1.0f, releaseMs) * 0.001f * sr_));
    const float slope = 1.0f - 1.0f / std::max(1.0f, ratio);
    // SUSTAIN drives the detector harder, the way the pedal's own pot does. The output is
    // trimmed back by the same amount (to the 0.55 power, so it stays a little louder), and
    // the pedal gets denser instead of just louder.
    const float pre = 1.0f + clampf(sustainNorm, 0.0f, 1.0f) * 2.6f;
    const float makeup = (0.6f + levelNorm * 1.5f) / pre;
    const float grCoef = std::exp(-1.0f / (0.06f * sr_));

    for (int i = 0; i < n; ++i) {
      const float x = b[i] * pre;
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

/**
 * Auto-wah built the way the pedal is wired: a resonant inductor ladder, not a
 * single band-pass. The heel of the sweep is a 2-pole high-pass (the throat) and
 * the toe is a 2-pole resonant low-pass that tracks the envelope; Q rises with the
 * sweep the way the real coil's Q does, so the top of the travel gets vocal instead
 * of louder. The state-variable filters run in TPT form, which keeps the resonance
 * stable while the cutoff moves every few samples.
 */
class Wah {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    fc_ = 600.0f;
    q_ = 4.5f;
    // The pedal's input coupling is fixed: only the coil sweeps. Tying this high-pass to
    // the sweep pulled the fundamental down as the toe came up, which read as a volume
    // drop instead of a formant.
    throat_.reset();
    throat_.set(190.0f, 0.7f, sr);
    peak_.reset();
    air_.reset();
    air_.setCutoff(sr, 5200.0f);
    counter_ = 0;
    makeup_ = 1.0f;
    makeupTarget_ = 1.0f;
  }

  void process(float* b, int n, float sensNorm, float attackMs, float decayMs, float freqHz,
               float resoNorm, float q, float rangeNorm) {
    const float sens = 1.0f + sensNorm * 5.0f;
    // RANGE is the width of the sweep in octaves and RESONANCE is how much the peak stands
    // out of the throat; Q is the width of that peak. Three knobs, three jobs.
    const float span = 0.8f + clampf(rangeNorm, 0.0f, 1.0f) * 3.4f;
    const float emphasis = clampf(resoNorm, 0.0f, 1.0f) * 2.2f;
    const float atk = std::exp(-1.0f / (std::max(0.1f, attackMs) * 0.001f * sr_));
    const float rel = std::exp(-1.0f / (std::max(5.0f, decayMs) * 0.001f * sr_));
    const float base = clampf(freqHz, 180.0f, 2400.0f);
    const float qUser = clampf(q, 0.5f, 12.0f);
    // 5 ms glide on the sweep: the envelope is already smooth, but the coefficient
    // update lands every 16 samples and a stepped cutoff ticks.
    const float glide = 1.0f - std::exp(-16.0f / (0.005f * sr_));


    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float rect = std::fabs(x) * sens;
      env_ = rect > env_ ? atk * env_ + (1.0f - atk) * rect : rel * env_ + (1.0f - rel) * rect;
      const float pos = clampf(env_, 0.0f, 1.0f);
      const float fcTarget = clampf(base * std::pow(2.0f, (pos - 0.5f) * span), 150.0f, 3400.0f);
      const float qTarget = qUser * (0.62f + 0.85f * pos);

      if ((counter_++ & 15) == 0) {
        fc_ += (fcTarget - fc_) * glide;
        q_ += (qTarget - q_) * glide;
        peak_.set(clampf(fc_, 120.0f, 4200.0f), q_, sr_);
        // The resonant low-pass peaks at Q at its corner; pull that back so the sweep
        // changes timbre, not level.
        makeupTarget_ = 1.0f / (0.28f + 0.42f * std::sqrt(q_));
      }
      makeup_ += (makeupTarget_ - makeup_) * 0.25f;

      const float throat = throat_.high(x);
      const float peak = peak_.low(throat);
      // the band-pass output is the coil's own resonance: mixing it back is what makes the
      // wah talk instead of just sweeping a filter
      b[i] = air_.lp(peak + peak_.band_ * emphasis) * makeup_;
    }
  }

 private:
  // Zavalishin topology-preserving state-variable filter: stable under per-sample
  // coefficient changes and free of the Chamberlin limit on cutoff.
  struct Svf {
    float a1 = 1.0f, a2 = 0.0f, a3 = 0.0f, k = 1.0f;
    float ic1 = 0.0f, ic2 = 0.0f;

    void reset() { ic1 = ic2 = 0.0f; }

    void set(float hz, float q, float sr) {
      const float g = std::tan(kPi * clampf(hz, 20.0f, sr * 0.45f) / sr);
      k = 1.0f / std::max(0.3f, q);
      a1 = 1.0f / (1.0f + g * (g + k));
      a2 = g * a1;
      a3 = g * a2;
    }

    inline void tick(float x) {
      const float v3 = x - ic2;
      const float v1 = a1 * ic1 + a2 * v3;
      const float v2 = ic2 + a2 * ic1 + a3 * v3;
      ic1 = flushDenorm(2.0f * v1 - ic1);
      ic2 = flushDenorm(2.0f * v2 - ic2);
      band_ = v1;
      low_ = v2;
      in_ = x;
    }

    inline float low(float x) { tick(x); return low_; }
    inline float high(float x) { tick(x); return in_ - k * band_ - low_; }

    float band_ = 0.0f, low_ = 0.0f, in_ = 0.0f;
  };

  float sr_ = 48000.0f;
  float env_ = 0.0f;
  float fc_ = 600.0f, q_ = 4.5f;
  float makeup_ = 1.0f, makeupTarget_ = 1.0f;
  int counter_ = 0;
  Svf throat_, peak_;
  OnePole air_;
};


class Drive {
 public:
  enum Type { kTubeOd = 0, kClassicDist = 1, kFuzz = 2, kHighGain = 3 };

  void prepare(float sr) {
    sr_ = sr;
    os_.prepare(sr);
    reset();
    updateTone(50.0f, 50.0f, 50.0f, 50.0f);
    dcFast_ = std::exp(-2.0f * kPi * 120.0f / sr);
    dcSlow_ = std::exp(-2.0f * kPi * 14.0f / sr);
    inter_.setCutoff(sr, 120.0f);
    post_.setCutoff(sr, 6500.0f);
    sagAtk_ = std::exp(-1.0f / (0.020f * sr));
    sagRel_ = std::exp(-1.0f / (0.150f * sr));
  }

  void reset() {
    os_.reset();
    dcY_ = 0.0f;
    dcX_ = 0.0f;
    prev_ = 0.0f;
    sag_ = 0.0f;
    inter_.reset();
    post_.reset();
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
      // Supply sag: a cranked stage pulls its rail down while it is working, so the
      // gain gives a little under a hard note and recovers when the note decays.
      const float rect = std::fabs(x);
      sag_ = rect > sag_ ? sagAtk_ * sag_ + (1.0f - sagAtk_) * rect
                         : sagRel_ * sag_ + (1.0f - sagRel_) * rect;
      const float sagScale = 1.0f - 0.18f * clampf(sag_ * 4.0f, 0.0f, 1.0f);
      const float acc = os_.process(x * drive * sagScale, [&](float u) {
        return shape(u + bias, type) - biasOffset;
      });
      float y = acc * makeup;
      // Blocking distortion: the coupling cap charges while the stage is driven hard
      // and discharges slowly, so the bias walks back over ~20 ms. That asymmetric
      // recovery is what gives the pedal its "crank" instead of a flat fuzz.
      const float a = std::fabs(y) > 0.25f ? dcFast_ : dcSlow_;
      dcY_ = flushDenorm(y - dcX_ + a * dcY_);
      dcX_ = y;
      y = inter_.hp(dcY_);
      y = bass_.process(y);
      y = mid_.process(y);
      y = treble_.process(y);
      y = presence_.process(y);
      y = post_.lp(y);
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
  float dcFast_ = 0.98f, dcSlow_ = 0.999f;
  float sag_ = 0.0f, sagAtk_ = 0.0f, sagRel_ = 0.0f;
  OnePole inter_, post_;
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
