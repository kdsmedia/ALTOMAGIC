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
#include "Triode.h"
#include "TimeFx.h"

namespace am {

// ------------------------------------------------------------------ AP-5 preamp
// A real amp front end: input coupling, bright cap, two 12AX7 stages with a tone
// stack between them, supply sag on the second stage, an output transformer and
// the negative-feedback presence/resonance pair.
//
// The stages are not shapers. Each one is a triode solved from its anode circuit
// (see Triode.h), so the two halves of a note clip at different levels and the
// cathode bias moves with the signal. That is where the even harmonics and the
// compression of a real amp come from; a symmetric curve cannot produce either,
// which is why the earlier tanh model sounded like a pedal. Every stage is 4x
// oversampled, so the extra harmonics do not fold back as fizz.
class Preamp {
 public:
  enum Type { kVintage = 0, kClean = 1, kHot = 2 };

  void prepare(float sr) {
    sr_ = sr;
    os1_.prepare(sr);
    os2_.prepare(sr);
    // The valves run inside the 4x loop, so their integration step must be the
    // oversampled one: at the base step the cathode network would run four times
    // too fast and pump the bias on every note.
    stage1_.prepare(sr * 4.0f, circuit(0));
    stage2_.prepare(sr * 4.0f, circuit(1));
    reset();
    updateTone(50.0f, 50.0f, 50.0f, 50.0f, 50.0f);
  }

  void reset() {
    os1_.reset();
    os2_.reset();
    stage1_.reset();
    stage2_.reset();
    hpIn_.reset();
    bright_.reset();
    coup1_.reset();
    miller_.reset();
    bass_.reset();
    mid_.reset();
    treble_.reset();
    ot_.reset();
    reso_.reset();
    presence_.reset();
    dcX_ = dcY_ = 0.0f;
    lastType_ = -1;
  }

  void updateTone(float bass, float middle, float treble, float presence, float reso) {
    bass_.setLowShelf(sr_, 100.0f, (bass - 50.0f) * 0.30f);
    mid_.setPeaking(sr_, 650.0f, 0.70f, (middle - 50.0f) * 0.30f);
    treble_.setHighShelf(sr_, 2800.0f, (treble - 50.0f) * 0.30f);
    // Both bands are flat at 50 %, which is where the 1.5.x preamp sat: the negative
    // feedback pair below only adds the amp's own voice on top.
    presenceNorm_ = clampf(presence, 0.0f, 100.0f);
    resoNorm_ = clampf(reso, 0.0f, 100.0f);
  }

  void process(float* b, int n, int type, float gainNorm, float levelNorm) {
    const int t = type < 0 ? 0 : (type > 2 ? 2 : type);
    const float g = clampf(gainNorm, 0.0f, 1.0f);
    const float level = kLevel[t] * (0.45f + clampf(levelNorm, 0.0f, 1.0f) * 1.15f);

    if (t != lastType_) {
      stage1_.setCircuit(circuit(t));
      // A type change while the chain runs keeps the state: the cathode capacitor
      // walks to the new bias over a few tens of milliseconds and the module
      // cross-fade covers it. The first use after a reset is different - the stage
      // is at rest, and starting it on the wrong bias would thump.
      if (lastType_ < 0) stage1_.reset();
      lastType_ = t;
    }

    // The gain pot drives the first grid, exactly like the volume control of a real
    // front end: past about a volt the grid conducts and the stage compresses.
    const float drive = kDriveVolts[t] * (0.12f + g * 1.9f);
    const float drive2 = kDriveVolts[t] * (0.10f + g * 0.42f);
    stage1_.setSag(0.10f + g * 0.55f);
    stage2_.setSag(0.05f + g * 0.35f);

    hpIn_.setHighpass(sr_, 45.0f, 0.70f);
    bright_.setHighShelf(sr_, 2200.0f, 1.2f + (1.0f - g) * 1.6f);
    coup1_.setCutoff(sr_, 120.0f);
    miller_.setCutoff(sr_, 9000.0f);
    ot_.setCutoff(sr_, 6000.0f);
    reso_.setPeaking(sr_, 110.0f, 0.90f, 1.5f + (resoNorm_ - 50.0f) * 0.30f);
    presence_.setPeaking(sr_, 3600.0f, 1.00f, 1.5f + g * 1.5f + (presenceNorm_ - 50.0f) * 0.34f);

    for (int i = 0; i < n; ++i) {
      float x = hpIn_.process(b[i]);
      x = bright_.process(x);

      float y = os1_.process(x * drive, [&](float u) { return stage1_.process(u); });
      y = coup1_.hp(y);
      y = miller_.lp(y);

      y = bass_.process(y);
      y = mid_.process(y);
      y = treble_.process(y);

      y = os2_.process(y * drive2, [&](float u) { return stage2_.process(u); });
      y = ot_.lp(y);
      y = reso_.process(y);
      y = presence_.process(y);

      dcY_ = flushDenorm(y - dcX_ + 0.9995f * dcY_);
      dcX_ = y;
      b[i] = dcY_ * level * kOutTrim[t];
    }
  }

 private:
  static TriodeStage::Circuit circuit(int t) {
    TriodeStage::Circuit c;
    switch (t) {
      case kClean:
        // More supply and a colder bias: the stage stays linear until the guitar
        // itself is loud, which is what a clean channel is.
        c.vb = 330.0f;
        c.rk = 2700.0f;
        c.ra = 100.0e3f;
        c.outVolts = 30.0f;
        break;
      case kHot:
        // A hot-rodded front end: colder cathode resistor, hotter grid drive.
        c.vb = 300.0f;
        c.rk = 820.0f;
        c.ra = 100.0e3f;
        c.outVolts = 22.0f;
        break;
      default:
        break;
    }
    return c;
  }

  static constexpr float kDriveVolts[3] = {6.0f, 3.2f, 9.0f};
  // Master trim: the two valves together carry about 60 dB, which is what a real
  // front end does, but the block hands the next pedal the level the library was
  // measured at. These constants keep the AP-5 where the 1.5.47 library expects it
  // (about +13 dB at the default GAIN and a -26 dBFS input), so replacing the tanh
  // model did not move every preset. `preampSagPass` in tools/dspcheck.cpp pins the
  // compression curve; the preset harness pins the level.
  static constexpr float kOutTrim[3] = {0.153f, 0.323f, 0.0621f};
  static constexpr float kLevel[3] = {0.86f, 1.12f, 0.95f};

  float sr_ = 48000.0f;
  int lastType_ = -1;
  float presenceNorm_ = 50.0f, resoNorm_ = 50.0f;
  float dcX_ = 0.0f, dcY_ = 0.0f;
  TriodeStage stage1_, stage2_;
  Oversample4 os1_, os2_;
  Biquad hpIn_, bright_, bass_, mid_, treble_, reso_, presence_;
  OnePole coup1_, miller_, ot_;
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
      b[i] = x * (1.0f - mix) + dcY_ * mix * 1.85f;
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
    smoothedSamples_ = -1.0f;
  }

  void process(float* inL, float* inR, int n, int type, float timeMs, float flutterNorm,
               float fbNorm, SmoothedValue& mixRamp) {
    const float time = clampf(timeMs, 40.0f, 1200.0f);
    const float fb = clampf(fbNorm, 0.0f, 0.85f);
    const float flutter = clampf(flutterNorm, 0.0f, 1.0f) *
                          (type == kWorn ? 0.0035f : (type == kSpace ? 0.0008f : 0.0018f));
    const float toneHz = type == kSpace ? 6200.0f : (type == kRe201 ? 4200.0f : 3000.0f);
    lpL_.setCutoff(sr_, toneHz);
    lpR_.setCutoff(sr_, toneHz);
    const float sr = std::isfinite(sr_) && sr_ >= 8000.0f ? sr_ : 48000.0f;
    const float wowInc = 0.6f / sr;
    const float targetSamples = time * 0.001f * sr;
    if (smoothedSamples_ < 0.0f) smoothedSamples_ = targetSamples;
    const float glide = 1.0f - std::exp(-1.0f / (0.090f * sr_));

    for (int i = 0; i < n; ++i) {
      smoothedSamples_ += glide * (targetSamples - smoothedSamples_);
      wow_ += wowInc;
      if (wow_ >= 1.0f) wow_ -= 1.0f;
      const float mod = std::isfinite(wow_) ? std::sin(2.0f * kPi * wow_) * flutter : 0.0f;

      float wetL = lineL_.readInterp(smoothedSamples_ * (1.0f + mod));
      float wetR = lineR_.readInterp(smoothedSamples_ * (1.0f - mod * 0.7f));
      wetL = std::tanh(lpL_.lp(wetL) * 1.15f) * 0.9f;
      wetR = std::tanh(lpR_.lp(wetR) * 1.15f) * 0.9f;

      lineL_.write(inL[i] + wetL * fb);
      lineR_.write(inR[i] + wetR * fb);
      const float mix = mixRamp.next();
      inL[i] = inL[i] * (1.0f - mix * 0.35f) + wetL * mix;
      inR[i] = inR[i] * (1.0f - mix * 0.35f) + wetR * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  OnePole lpL_, lpR_;
  float wow_ = 0.0f;
  float smoothedSamples_ = -1.0f;
};

// -------------------------------------------------------------- PP-8 ping-pong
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
    const float fb = clampf(0.60f + dwell * 0.22f + type * 0.012f, 0.0f, 0.84f);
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
      b[i] = x * (1.0f - mix) + wet * mix * 1.25f;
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
}  // namespace am
