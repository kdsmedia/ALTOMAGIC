// Mono gain-stage blocks: distortion, fuzz, speaker cab and graphic EQ.
#pragma once

#include "Common.h"
#include "Ir.h"
#include "Oversample.h"
#include "TimeFx.h"

namespace am {

// 4x oversampled waveshaper with tone stack and bite (pre-emphasis).
class Distortion {
 public:
  // TUBE OD is appended so the three characters the 1.5.x library was built with keep
  // their index (presets store the type number).
  enum Type { kClassic = 0, kModern = 1, kMetal = 2, kTube = 3 };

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
    stack_.reset();
    gate_.prepare(sr_);
    dcX_ = dcY_ = 0.0f;
  }

  void updateTone(float toneNorm, float biteNorm) {
    tone_.setLowpass(sr_, 900.0f + toneNorm * 105.0f, 0.7f);
    bite_.setHighShelf(sr_, 1800.0f, (biteNorm - 50.0f) * 0.22f);
  }

  void process(float* b, int n, int type, float gainNorm, float levelNorm, float mixNorm,
               float driveNorm, float bassNorm, float midNorm, float trebleNorm,
               float presenceNorm, float sustainNorm, float gateNorm) {
    const float gainBase[4] = {6.0f, 22.0f, 60.0f, 9.0f};
    const int t = type < 0 ? 0 : (type > 3 ? 3 : type);
    // GAIN is the input stage, SUSTAIN the second one: both feed the clipper, and the
    // output is trimmed by the sustain so the pedal gets denser instead of louder.
    const float drive = 0.6f + clampf(driveNorm, 0.0f, 1.0f) * 1.4f;
    const float sustain = 1.0f + clampf(sustainNorm, 0.0f, 1.0f) * 1.8f;
    const float gain = gainBase[t] * (0.3f + gainNorm * 2.4f) * drive * sustain;
    const float level = (0.45f + levelNorm * 1.05f) / sustain;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    stack_.setDb(bassNorm, midNorm, trebleNorm, presenceNorm);
    const float gateAmt = clampf(gateNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float x = bite_.process(dry);
      const float y = os_.process(x, [&](float u) { return shape(u * gain, t); });
      dcY_ = y - dcX_ + 0.9994f * dcY_;
      dcX_ = y;
      float out = tone_.process(dcY_);
      out = stack_.process(out) * level;
      out = out / (1.0f + 0.25f * std::fabs(out));
      out = gate_.process(out, gateAmt);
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
      case kTube:
        // a 12AX7-ish asymmetry: the negative half saturates sooner, which is the even
        // harmonics a tube overdrive is chosen for
        return u > 0.0f ? std::tanh(u * 0.75f) : std::tanh(u * 1.45f);
      default:
        return u > 0.0f ? 1.0f - std::exp(-u) : -(1.0f - std::exp(u * 1.25f));
    }
  }

  float sr_ = 48000.0f;
  float dcX_ = 0.0f, dcY_ = 0.0f;
  Oversample4 os_;
  Biquad tone_, bite_;
  ToneStack stack_;
  GateStage gate_;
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
    stack_.reset();
    gate_.prepare(sr_);
    hp_.reset();
    hp_.setCutoff(sr_, 70.0f);
    z_ = 0.0f;
  }

  void updateTone(float toneNorm) { tone_.setLowpass(sr_, 700.0f + toneNorm * 120.0f, 0.72f); }

  void process(float* b, int n, int type, float gainNorm, float biasNorm, float levelNorm,
               float mixNorm, float driveNorm, float bassNorm, float midNorm, float trebleNorm,
               float gateNorm) {
    const float gainBase[3] = {18.0f, 34.0f, 52.0f};
    const float drive = 0.6f + clampf(driveNorm, 0.0f, 1.0f) * 1.4f;
    const float gain = gainBase[type] * (0.35f + gainNorm * 2.2f) * drive;
    stack_.set(bassNorm, midNorm, trebleNorm, 0.5f);
    const float gateAmt = clampf(gateNorm, 0.0f, 1.0f);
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
      float y = tone_.process(shaped);
      y = stack_.process(y) * level;
      y = hp_.hp(y);
      y = gate_.process(y, gateAmt);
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
  ToneStack stack_;
  GateStage gate_;
  OnePole hp_;
};

// Speaker cabinet: a real speaker curve instead of one filter pair.
//
// A 4x12 on an SM57 is not a low-pass: the cone resonates near 95 Hz, the box adds
// a second bump around 190 Hz, the cone breaks up near 3 kHz, and the top falls off
// at 12 dB/octave above ~5 kHz. The old model had a 9 dB hole at 430 Hz and a
// 1 dB/octave top, which is why every distorted patch sounded thin and fizzy.
// The mic distance adds the direct wave plus one baffle reflection, so the cab
// sounds like a speaker in a room rather than a filter.
class Cab {
 public:
  enum Type { k4x12 = 0, k2x12 = 1, k1x12 = 2, kCombo = 3 };

  void prepare(float sr) {
    sr_ = sr;
    line_.prepare(sr, 0.008f);
    dry_.assign(8192, 0.0f);
    ir_.prepareQueued(sr);
    reset();
    update(80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 2.0f, 0.0f, 30.0f, 20.0f);
  }

  /** Hands a user impulse to the block; the spectra are built at the next block boundary. */
  bool setImpulse(const float* taps, int count, float sourceRate) {
    return ir_.queue(taps, count, sourceRate);
  }

  void clearImpulse() { ir_.clear(); }
  bool hasImpulse() const { return ir_.ready() || ir_.pending(); }
  void useImpulse(bool on) { irOn_ = on; }
  bool usesImpulse() const { return irOn_ && ir_.ready(); }

  void reset() {
    hp_.reset();
    thump_.reset();
    reso_.reset();
    box_.reset();
    dip_.reset();
    cone_.reset();
    air_.reset();
    lp_.reset();
    line_.clear();
    reflection_ = 0.0f;
  }

  void update(float lowCutHz, float highCutHz, float presenceNorm, float resoNorm, float micNorm,
              float sizeNorm, float micTypeNorm, float micDistNorm, float roomNorm) {
    lowCut_ = lowCutHz;
    highCut_ = highCutHz;
    presenceNorm_ = presenceNorm;
    resoNorm_ = resoNorm;
    micNorm_ = micNorm;
    sizeNorm_ = sizeNorm;
    micTypeNorm_ = micTypeNorm;
    micDistNorm_ = micDistNorm;
    roomNorm_ = roomNorm;
  }

  void process(float* b, int n, int type, float levelNorm, float mixNorm) {
    const int t = type < 0 ? 0 : (type > 3 ? 3 : type);
    static const float kResoHz[4] = {95.0f, 105.0f, 115.0f, 125.0f};
    static const float kTopHz[4] = {4800.0f, 5200.0f, 5600.0f, 6000.0f};
    static const float kConeHz[4] = {2900.0f, 3100.0f, 3300.0f, 3500.0f};
    static const float kDipDb[4] = {-2.6f, -2.4f, -2.2f, -2.0f};
    static const float kProxDb[4] = {2.6f, 2.4f, 2.2f, 2.0f};

    const float mic = clampf(micNorm_, 0.0f, 100.0f);
    const float reso = clampf(resoNorm_, 0.0f, 100.0f);
    const float presence = clampf(presenceNorm_, 0.0f, 100.0f);
    // SPEAKER SIZE is the box, not the speaker: a bigger box lowers every resonance and
    // takes a little top off. MIC TYPE moves the presence band and the air shelf, and MIC
    // DISTANCE moves the baffle reflection away from the cone.
    // 1.00 is the 4x12 the block shipped with, so the default patch keeps its voicing;
    // a smaller box lifts every resonance and a bigger one lowers it.
    const float sizeScale = 1.0f - (2.0f - clampf(sizeNorm_, 0.0f, 2.0f)) * 0.07f;
    const int micType = clampf(micTypeNorm_, 0.0f, 2.0f) < 0.5f
                            ? 0
                            : (micTypeNorm_ < 1.5f ? 1 : 2);
    static const float kMicTop[3] = {1.00f, 0.97f, 0.88f};
    static const float kMicAirDb[3] = {0.0f, -1.2f, -3.0f};
    const float micDist = clampf(micDistNorm_, 0.0f, 100.0f) / 100.0f;
    const float roomAmt = clampf(roomNorm_, 0.0f, 100.0f) / 100.0f;
    const float micSamples = ((0.35f + mic * 0.011f) + micDist * 1.4f) * 0.001f * sr_;

    if (ir_.pending()) ir_.prepareQueued(sr_);
    if (irOn_ && ir_.ready()) {
      // An impulse is the whole speaker + mic, so the analog voicing is bypassed and only
      // the two cuts stay in front of it; LEVEL trims and MIX blends against the raw input.
      hp_.setHighpass(sr_, clampf(lowCut_, 30.0f, 300.0f), 0.72f);
      lp_.setLowpass(sr_, clampf(highCut_, 1500.0f, 12000.0f), 0.62f);
      const float level = 0.5f + levelNorm;
      const float mix = clampf(mixNorm, 0.0f, 1.0f);
      const int frames = std::min(n, static_cast<int>(dry_.size()));
      for (int i = 0; i < frames; ++i) {
        dry_[i] = b[i];
        b[i] = lp_.process(hp_.process(b[i])) * level;
      }
      ir_.process(b, frames, 1.0f);
      for (int i = 0; i < frames; ++i) b[i] = dry_[i] * (1.0f - mix) + b[i] * mix;
      return;
    }

    hp_.setHighpass(sr_, clampf(lowCut_, 30.0f, 300.0f), 0.72f);
    thump_.setLowShelf(sr_, 130.0f, kProxDb[t] * (0.15f + mic * 0.007f));
    reso_.setPeaking(sr_, kResoHz[t] / sizeScale, 1.25f, 0.6f + reso * 0.016f);
    box_.setPeaking(sr_, 190.0f / sizeScale, 1.1f, 0.8f);
    dip_.setPeaking(sr_, 430.0f / sizeScale, 0.85f, kDipDb[t]);
    cone_.setPeaking(sr_, kConeHz[t] * sizeScale, 1.05f, 1.2f + presence * 0.018f);
    air_.setPeaking(sr_, 4200.0f, 1.2f, 0.5f + (mic - 35.0f) * 0.012f + kMicAirDb[micType]);
    lp_.setLowpass(sr_, std::min(clampf(highCut_, 1500.0f, 12000.0f),
                                 kTopHz[t] * sizeScale * kMicTop[micType]), 0.62f);

    // The speaker curve carries more low mid than the old one-pole pair, so the
    // block is trimmed to leave the preset library where it was measured.
    const float level = (0.5f + levelNorm * 1.0f) * kMakeup;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      line_.write(dry);
      // The baffle reflection is duller than the direct wave: 2.5 kHz one-pole.
      reflection_ = 0.985f * reflection_ + 0.015f * line_.readInterp(micSamples);
      // ROOM is the second reflection off the back wall, a duller and later tap
      room2_ = 0.985f * room2_ + 0.015f * line_.readInterp(micSamples * 2.2f);
      const float room = dry + (0.16f + roomAmt * 0.10f) * reflection_ +
                         roomAmt * 0.22f * room2_;
      float y = hp_.process(room);
      y = thump_.process(y);
      y = reso_.process(y);
      y = box_.process(y);
      y = dip_.process(y);
      y = cone_.process(y);
      y = air_.process(y);
      y = lp_.process(y) * level;
      b[i] = dry * (1.0f - mix) + y * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  // Speaker roll-off costs ~4.5 dB of broadband level; 0.9 keeps the cab at unity so
  // a cab pedal is not a volume drop. Anything past this needs a new level balance.
  static constexpr float kMakeup = 0.90f;
  float lowCut_ = 80.0f, highCut_ = 6500.0f;
  float presenceNorm_ = 45.0f, resoNorm_ = 40.0f, micNorm_ = 35.0f;
  float sizeNorm_ = 2.0f, micTypeNorm_ = 0.0f, micDistNorm_ = 30.0f, roomNorm_ = 20.0f;
  Biquad hp_, thump_, reso_, box_, dip_, cone_, air_, lp_;
  DelayLine line_;
  CabinetIr ir_;
  std::vector<float> dry_;
  bool irOn_ = false;
  float reflection_ = 0.0f, room2_ = 0.0f;
};

// Five-band tone stack with a sweepable parametric mid and output level.
class Eq {
 public:
  // GRAPHIC / PARAMETRIC / VINTAGE / MODERN. GRAPHIC is the fixed eight-band voicing the
  // pedal shipped with; PARAMETRIC hands the mid band to FREQ/Q and flattens the fixed
  // ones; VINTAGE widens every band and tilts it down; MODERN tightens it and lifts it.
  enum Type { kGraphic = 0, kParametric = 1, kVintage = 2, kModern = 3 };

  void prepare(float sr) {
    sr_ = sr;
    reset();
    update(50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, 50.0f, 50.0f, 50.0f, kGraphic);
  }

  void reset() {
    low_.reset();
    lowMid_.reset();
    mid_.reset();
    highMid_.reset();
    high_.reset();
    sub_.reset();
    presence_.reset();
    air_.reset();
  }

  void update(float low, float lowMid, float mid, float highMid, float high, float freqHz, float q,
              float sub, float presence, float air, int type) {
    const int t = type < 0 ? 0 : (type > 3 ? 3 : type);
    const float scale = t == kVintage ? 0.24f : (t == kModern ? 0.36f : 0.30f);
    const float peakQ = t == kVintage ? 0.60f : (t == kModern ? 1.60f : 0.90f);
    const float lowHz[4] = {110.0f, 110.0f, 90.0f, 130.0f};
    const float lowMidHz[4] = {320.0f, 320.0f, 280.0f, 400.0f};
    const float highMidHz[4] = {2600.0f, 2600.0f, 2200.0f, 3200.0f};
    const float presenceHz[4] = {3200.0f, 3200.0f, 2800.0f, 4000.0f};
    const float airHz[4] = {11000.0f, 11000.0f, 9500.0f, 12500.0f};
    // PARAMETRIC switches the four fixed bands off, so FREQ/Q really is the only filter
    // that moves - otherwise the label would be a lie.
    const bool parametric = t == kParametric;
    const float fixed = parametric ? 0.0f : 1.0f;
    sub_.setLowShelf(sr_, 60.0f, (sub - 50.0f) * scale);
    low_.setLowShelf(sr_, lowHz[t], (low - 50.0f) * scale);
    lowMid_.setPeaking(sr_, lowMidHz[t], peakQ, (lowMid - 50.0f) * scale * fixed);
    mid_.setPeaking(sr_, clampf(freqHz, 200.0f, 4000.0f),
                    parametric ? clampf(q, 0.3f, 8.0f) : clampf(q, 0.3f, 8.0f),
                    (mid - 50.0f) * scale);
    highMid_.setPeaking(sr_, highMidHz[t], peakQ, (highMid - 50.0f) * scale * fixed);
    presence_.setPeaking(sr_, presenceHz[t], t == kModern ? 1.6f : 1.1f,
                         (presence - 50.0f) * scale * fixed);
    high_.setHighShelf(sr_, 6800.0f, (high - 50.0f) * scale);
    air_.setHighShelf(sr_, airHz[t], (air - 50.0f) * scale);
  }

  void process(float* b, int n, float levelNorm) {
    const float level = 0.5f + levelNorm;
    for (int i = 0; i < n; ++i) {
      float y = sub_.process(b[i]);
      y = low_.process(y);
      y = lowMid_.process(y);
      y = mid_.process(y);
      y = highMid_.process(y);
      y = presence_.process(y);
      y = high_.process(y);
      y = air_.process(y);
      b[i] = y * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  Biquad low_, lowMid_, mid_, highMid_, high_, sub_, presence_, air_;
};

}  // namespace am
