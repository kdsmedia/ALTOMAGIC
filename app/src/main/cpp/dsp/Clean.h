// Input conditioning that keeps a phone jack quiet: mains detection, impulse repair,
// clip protection and an expander that follows the room's own noise floor.
#pragma once

#include "Common.h"

namespace am {

/**
 * Finds the mains frequency the room is actually running on.
 *
 * The region guess is wrong often enough (a device set to Indonesia plugged into a
 * 60 Hz supply, or the reverse) that notching at the guessed frequency left the hum
 * untouched. Two band-passes sit on 50 and 60 Hz, their envelopes are compared, and the
 * winner is reported only when it is clearly louder and nothing loud is playing.
 */
class HumDetector {
 public:
  void prepare(float sr) {
    sr_ = sr;
    bp50_.setBandpass(sr, 50.0f, 8.0f);
    bp60_.setBandpass(sr, 60.0f, 8.0f);
    bp50_.reset();
    bp60_.reset();
    env50_ = env60_ = 0.0f;
    loud_ = 0.0f;
    hz_ = 0.0f;
    up_.setCutoff(sr, 30.0f);   // broadband level, decides when the detector may listen
    up_.reset();
  }

  void reset() {
    bp50_.reset();
    bp60_.reset();
    env50_ = env60_ = 0.0f;
    loud_ = 0.0f;
  }

  void push(const float* b, int n) {
    // 120 ms envelopes: a single low note must not vote, mains hum is steady.
    const float coef = std::exp(-1.0f / (0.12f * sr_));
    const float lvl = std::exp(-1.0f / (0.05f * sr_));
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float a = std::fabs(bp50_.process(x));
      const float c = std::fabs(bp60_.process(x));
      env50_ = coef * env50_ + (1.0f - coef) * a;
      env60_ = coef * env60_ + (1.0f - coef) * c;
      const float m = std::fabs(up_.lp(x));
      loud_ = m > loud_ ? lvl * loud_ + (1.0f - lvl) * m : 0.999f * loud_;
    }
    // A note masks the hum, and a loud low note would win one of the two bins by
    // accident: only vote in the gaps, which is where the hum is heard anyway.
    if (loud_ > 0.05f) return;
    const float lo = std::min(env50_, env60_);
    const float hi = std::max(env50_, env60_);
    if (hi < 1.0e-6f || hi < lo * 2.0f) return;   // 6 dB apart or it is not a decision
    hz_ = env50_ > env60_ ? 50.0f : 60.0f;
  }

  /** 50, 60, or 0 while the detector has no opinion. */
  float detectedHz() const { return hz_; }
  /** How much louder the winning bin is, in dB: the confidence of the answer. */
  float marginDb() const {
    const float lo = std::min(env50_, env60_);
    const float hi = std::max(env50_, env60_);
    return lo > 1.0e-9f ? 20.0f * std::log10(hi / lo) : 0.0f;
  }
  float humLevel() const { return std::max(env50_, env60_); }

 private:
  float sr_ = 48000.0f;
  Biquad bp50_, bp60_;
  OnePole up_;
  float env50_ = 0.0f, env60_ = 0.0f, loud_ = 0.0f, hz_ = 0.0f;
};

/**
 * Repairs the crackle a 3.5 mm jack produces: single-sample spikes from a dirty
 * contact, static discharge through the cable, and the steps a plug makes while it is
 * being turned. A spike breaks the linear prediction of the waveform; a real note never
 * does, however hard it is clipped.
 */
class ClickGuard {
 public:
  void prepare(float sr) {
    sr_ = sr;
    prev_ = 0.0f;
    slope_ = 0.0f;
    pending_ = 0.0f;
    repairs_ = 0;
  }

  void reset() {
    prev_ = 0.0f;
    slope_ = 0.0f;
    pending_ = 0.0f;
  }

  /**
   * A spike deviates from the line through its two neighbours while those neighbours
   * agree with each other. A hard-clipped edge does the opposite: its neighbours sit on
   * opposite rails, so it is left alone. The cost is one sample of delay.
   */
  void process(float* b, int n) {
    const float slopeCoef = std::exp(-1.0f / (0.015f * sr_));
    for (int i = 0; i < n; ++i) {
      const float cur = pending_;
      const float next = b[i];
      const float mid = 0.5f * (prev_ + next);
      const float dev = std::fabs(cur - mid);
      const float agree = std::fabs(next - prev_);
      const float limit = std::max(0.05f, 10.0f * slope_);
      float out = cur;
      if (dev > limit && agree < dev * 0.5f) {
        out = mid;
        ++repairs_;
      }
      slope_ = slopeCoef * slope_ + (1.0f - slopeCoef) * agree;
      prev_ = out;
      pending_ = next;
      b[i] = out;
    }
  }

  int repairs() const { return repairs_; }

 private:
  float sr_ = 48000.0f;
  float prev_ = 0.0f, slope_ = 0.0f, pending_ = 0.0f;
  int repairs_ = 0;
};

/**
 * Keeps a hot pickup out of the ADC's ceiling.
 *
 * A phone's mic input clips at full scale, and a clipped sample cannot be repaired
 * afterwards: the harmonics are already in the file. This block watches for a run of
 * samples sitting at the ceiling and pulls the input gain down until they stop, then
 * walks it back. It moves slowly (0.5 dB per 100 ms) so it can never pump with a note.
 */
class ClipGuard {
 public:
  void prepare(float sr) {
    sr_ = sr;
    gain_ = 1.0f;
    target_ = 1.0f;
    clipped_ = 0;
    clean_ = 0;
    step_ = std::exp(-1.0f / (0.02f * sr_));   // 20 ms gain ramp
    clippedDb_ = 0.0f;
  }

  void reset() {
    gain_ = target_ = 1.0f;
    clipped_ = clean_ = 0;
    clippedDb_ = 0.0f;
  }

  void process(float* b, int n) {
    const int clipRun = std::max(16, static_cast<int>(0.010f * sr_));   // 10 ms at the rail
    const int cleanRun = std::max(64, static_cast<int>(0.500f * sr_));  // 0.5 s clean
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float a = std::fabs(x);
      if (a >= 0.995f) {
        ++clipped_;
        clean_ = 0;
      } else {
        if (clipped_ > 0) --clipped_;
        ++clean_;
      }
      if (clipped_ >= clipRun && target_ > 0.25f) {
        target_ = std::max(0.25f, target_ * 0.945f);   // -0.5 dB per decision
        clipped_ = 0;
        clean_ = 0;
      } else if (clean_ >= cleanRun && target_ < 1.0f) {
        target_ = std::min(1.0f, target_ * 1.029f);    // +0.25 dB back
        clean_ = 0;
      }
      gain_ = flushDenorm(target_ + step_ * (gain_ - target_));
      b[i] = x * gain_;
    }
    clippedDb_ = linToDb(gain_);
  }

  /** Gain the guard is currently applying, in dB (0 while the pickup is not hot). */
  float trimDb() const { return clippedDb_; }
  bool active() const { return gain_ < 0.999f; }

 private:
  float sr_ = 48000.0f;
  float gain_ = 1.0f, target_ = 1.0f, step_ = 0.0f, clippedDb_ = 0.0f;
  int clipped_ = 0, clean_ = 0;
};

/**
 * Downward expander that learns the room instead of trusting a fixed threshold.
 *
 * A fixed -68 dBFS threshold does nothing on a phone whose own preamp sits at -55 dBFS,
 * which is exactly the hiss the owner hears between notes. The floor is tracked with a
 * fast attack and a slow release (2 s), the expander opens 10 dB above it, and it can
 * duck 30 dB, so the noise is gone without ever touching a decaying note.
 */
class AdaptiveFloor {
 public:
  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    rms_ = 0.0f;
    floor_ = 1.0e-4f;
    gain_ = 1.0f;
    hold_ = 0;
    primed_ = false;
    primeMax_ = 0.0f;
    primeCount_ = 0;
  }

  /**
   * Clears the envelopes but keeps the tracked floor and the current gain: a preset
   * change calls this while audio is running, and jumping the gain back to unity there
   * is heard as a click. The gain slides back with its own 8 ms smoothing instead.
   */
  void reset() {
    env_ = 0.0f;
    rms_ = 0.0f;
    hold_ = 0;
  }

  /**
   * [ceilingDb] is the loudest floor the expander will track (a phone preamp sitting at
   * -55 dBFS needs about -50), [openDb] how far above the floor a note must sit and
   * [maxDuckDb] the deepest duck.
   */
  void process(float* b, int n, float ceilingDb, float openDb, float maxDuckDb,
               float strength = 1.0f, float openMs = 0.008f, bool updateGains = true) {
    const float atk = std::exp(-1.0f / (0.002f * sr_));
    const float rel = std::exp(-1.0f / (0.250f * sr_));
    const float floorDown = std::exp(-1.0f / (0.030f * sr_));
    const float floorLeak = std::exp(1.0f / (8.0f * sr_));   // ~1.1 dB per second up
    const float smooth = std::exp(-1.0f / (0.008f * sr_));
    // Opening can be told to take longer than closing: a click repair or a preset change
    // puts a broadband step into the band, and a stage that treats it as signal opens for
    // a few milliseconds and modulates what follows. Closing stays at 8 ms, because that
    // is what makes a hiss disappear the moment a note stops.
    const float smoothOpen = std::exp(-1.0f / (openMs * sr_));
    const float powerCoef = 1.0f - std::exp(-1.0f / (0.015f * sr_));
    const float floorCap = dbToLin(ceilingDb);
    const float openLin = dbToLin(openDb);
    const int holdSamples = std::max(1, static_cast<int>(0.040f * sr_));

    (void)maxDuckDb;   // the ratio below owns the depth now
    const float minGain = dbToLin(-70.0f);
    const float thrSqScale = openLin * openLin;
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      if (!updateGains) {
        // Held: a soft reset is fading the block out, and a step in the conditioner must
        // not be read as signal - the gain simply stays where it was.
        b[i] = x * gain_;
        continue;
      }
      const float rect = std::fabs(x);
      env_ = rect > env_ ? atk * env_ + (1.0f - atk) * rect : rel * env_ + (1.0f - rel) * rect;
      // Power, not peak: a hiss is random, so its peak wanders several dB above its
      // RMS and a peak detector keeps mistaking that wander for signal. Squared
      // tracking also lets the gain be computed without a square root.
      const float sq = x * x;
      // Symmetric 15 ms average, deliberately not a peak follower: on a sine the square
      // is zero for half of every cycle, so a rise/fall pair of coefficients makes the
      // estimate decay at half speed and delays the duck by a tenth of a second.
      rms_ += (sq - rms_) * powerCoef;
      // Min-tracking with a slow leak: the floor follows the level down at once and
      // drifts up by about 1 dB per second, so a note can never raise the threshold
      // under itself (the old first-order tracker climbed 8 dB during half a second of
      // playing, which lifted the threshold exactly when the note ended and let the
      // hiss back in). It is primed from the first sample instead of starting at -80 dB,
      // so a quiet room is measured immediately.
      const float f = std::max(env_, 1.0e-7f);
      if (!primed_) {
        // The peak of the first 50 ms, not the first sample: a single sample of a hiss
        // can land anywhere, including on zero.
        primeMax_ = std::max(primeMax_, f);
        if (++primeCount_ > static_cast<int>(0.05f * sr_)) {
          floor_ = primeMax_;
          primed_ = true;
        }
      } else if (f < floor_) {
        floor_ = floorDown * floor_ + (1.0f - floorDown) * f;
      } else {
        floor_ *= floorLeak;
      }
      floor_ = clampf(floor_, 1.0e-7f, floorCap);
      const float thrSq = floor_ * floor_ * thrSqScale;
      // The duck follows the fast power envelope, not the 250 ms one: the slow
      // envelope is right for tracking the room, but it also holds the hiss up for a
      // quarter of a second after a note stops, which is the tail the owner hears as
      // "berekor".
      float target = 1.0f;
      if (rms_ < thrSq) {
        if (hold_ > 0) {
          --hold_;
        } else {
          // Downward expander at ratio 5: four dB out for every dB in. At the tracked
          // floor that is -55 dB, and 6 dB under it the clamp holds -70 dB, so a hiss
          // sitting on the floor is buried while a note a few dB above it keeps almost
          // all of its level.
          // strength 1 is ratio 5 (r squared); the modes scale the same curve, so LIGHT
          // is gentler on quiet playing and STRONG digs deeper into the room.
          const float r = rms_ / thrSq;
          target = clampf(strength == 1.0f ? r * r : std::pow(r, 2.0f * strength), minGain, 1.0f);
        }
      } else {
        hold_ = holdSamples;
      }
      gain_ = flushDenorm(target + (target > gain_ ? smoothOpen : smooth) * (gain_ - target));
      b[i] = x * gain_;
    }
  }

  float gain() const { return gain_; }
  float floorDb() const { return linToDb(floor_); }

 private:

  float sr_ = 48000.0f;
  float env_ = 0.0f, rms_ = 0.0f, floor_ = 1.0e-4f, gain_ = 1.0f;
  int hold_ = 0;
  bool primed_ = false;
  float primeMax_ = 0.0f;
  int primeCount_ = 0;
};

}  // namespace am
