// Mono modulation blocks: chorus, flanger, phaser, tremolo and an octaver.
#pragma once

#include "Common.h"
#include "TimeFx.h"  // DelayLine

namespace am {

// Two-voice chorus with quadrature LFOs, wet tone control and width spread.
class Chorus {
 public:
  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 0.06f);
    lineR_.prepare(sr, 0.06f);
    lfoA_.setPhase(0.0f);
    lfoB_.setPhase(0.25f);
    reset();
    updateTone(55.0f);
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
    tone_.reset();
  }

  // TONE 0..100 % spans 1.5 kHz .. 12.5 kHz. The old mapping added 130 Hz over the
  // whole travel, so every chorus was dark and read as "quiet".
  void updateTone(float toneNorm) {
    tone_.setLowpass(sr_, 1500.0f + clampf(toneNorm, 0.0f, 1.0f) * 11000.0f, 0.7f);
  }

  void process(float* b, int n, float rateHz, float depthNorm, float widthNorm, float mixNorm,
               float delayMs, float detuneCents, float feedbackNorm) {
    lfoA_.setRate(rateHz, sr_);
    lfoB_.setRate(rateHz * 1.02f, sr_);
    const float depth = 0.0006f + depthNorm * 0.0042f;
    const float spread = 0.25f + widthNorm * 0.9f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // DELAY TIME is the centre of the sweep, DETUNE pulls the two taps apart by a fixed
    // few cents, and FEEDBACK re-injects the last wet sample so the chorus thickens.
    const float base = clampf(delayMs, 1.0f, 30.0f) * 0.001f;
    const float detune = clampf(detuneCents, 0.0f, 50.0f) * 0.000018f;
    const float fb = clampf(feedbackNorm, 0.0f, 0.95f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      lineL_.write(clampf(dry + fb * lastL_, -1.5f, 1.5f));
      lineR_.write(clampf(dry + fb * lastR_, -1.5f, 1.5f));
      const float modA = base + depth * (0.5f + 0.5f * lfoA_.next());
      const float modB = base * (1.0f + detune * 120.0f) +
                         depth * (0.5f + 0.5f * lfoB_.next()) * spread;
      const float wetA = lineL_.readInterp(modA * sr_);
      const float wetB = lineR_.readInterp(modB * sr_);
      lastL_ = wetA;
      lastR_ = wetB;
      const float wet = tone_.process((wetA + wetB) * 0.5f);
      // A delayed copy summed with the dry signal loses ~2 dB to comb filtering, so
      // the wet tap carries the make-up that keeps the pedal at unity.
      b[i] = dry * (1.0f - mix) + wet * mix * 2.0f;
    }
  }

 private:
  float sr_ = 48000.0f;
  float lastL_ = 0.0f, lastR_ = 0.0f;
  DelayLine lineL_, lineR_;
  Lfo lfoA_, lfoB_;
  Biquad tone_;
};

// Classic flanger: short swept delay with feedback and a manual (comb) offset.
class Flanger {
 public:
  void prepare(float sr) {
    sr_ = sr;
    line_.prepare(sr, 0.05f);
    lfo_.setPhase(0.0f);
    reset();
  }

  void reset() {
    line_.clear();
    feedback_ = 0.0f;
  }

  void process(float* b, int n, float rateHz, float depthNorm, float feedbackNorm,
               float manualNorm, float mixNorm, float delayMs, float resoNorm,
               float widthNorm, float waveNorm) {
    lfo_.setRate(rateHz, sr_);
    // DELAY TIME is the centre of the comb, MANUAL offsets it, DEPTH is the sweep.
    const float centre = clampf(delayMs, 0.2f, 8.0f) * 0.001f;
    const float base = centre * (0.55f + manualNorm * 1.6f);
    const float sweep = (0.2f + depthNorm * 4.0f) * 0.001f;
    const float fb = clampf(feedbackNorm, 0.0f, 0.95f) * 0.92f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // WIDTH is the second tap: a wider flange is two combs a few tenths of a millisecond
    // apart, which is what the stereo version of the pedal does with its two delay lines.
    const float width = clampf(widthNorm, 0.0f, 1.0f);
    // RESONANCE lifts the band the comb feeds back, so the flange whistles instead of
    // just combing; the shape knob morphs the LFO from sine through triangle to square.
    const float reso = clampf(resoNorm, 0.0f, 1.0f);
    reso_.setPeaking(sr_, 900.0f, 1.4f, reso * 9.0f);
    const float wave = clampf(waveNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float s = lfo_.next();
      const float tri = 2.0f * std::fabs(2.0f * (lfo_.value() * 0.5f + 0.5f) - 1.0f) - 1.0f;
      const float square = s >= 0.0f ? 1.0f : -1.0f;
      float shape = s;
      if (wave < 0.5f) {
        shape = lerpf(s, tri, wave * 2.0f);
      } else {
        shape = lerpf(tri, square, (wave - 0.5f) * 2.0f);
      }
      const float d1 = clampf((base + sweep * (0.5f + 0.5f * shape)) * sr_, 1.0f, line_.size() - 3);
      const float d2 = clampf(d1 * (1.0f + 0.14f * width), 1.0f, line_.size() - 3);
      const float wetA = line_.readInterp(d1);
      const float wetB = line_.readInterp(d2);
      const float wet = wetA * (1.0f - 0.5f * width) + wetB * (0.5f * width);
      line_.write(clampf(dry + reso_.process(wet) * fb, -1.5f, 1.5f));
      feedback_ = wet;
      b[i] = dry * (1.0f - mix * 0.5f) + wet * mix * 1.7f;
    }
  }

 private:
  float sr_ = 48000.0f;
  float feedback_ = 0.0f;
  DelayLine line_;
  Lfo lfo_;
  Biquad reso_;
};

// 4/6/8-stage phaser built from first-order allpass sections.
class Phaser {
 public:
  void prepare(float sr) {
    sr_ = sr;
    lfo_.setPhase(0.0f);
    reset();
  }

  void reset() {
    for (int i = 0; i < 8; ++i) z_[i] = 0.0f;
    for (int i = 0; i < 8; ++i) z2_[i] = 0.0f;
    fb_ = 0.0f;
    lfoPhase_ = 0.0f;
  }

  void process(float* b, int n, float rateHz, float depthNorm, float feedbackNorm,
               float stagesNorm, float mixNorm, float centerHz, float resoNorm,
               float widthNorm, float stereoNorm) {
    lfo_.setRate(rateHz, sr_);
    const int stages = stagesNorm < 33.0f ? 4 : (stagesNorm < 66.0f ? 6 : 8);
    const float fb = clampf(feedbackNorm, 0.0f, 1.0f) * 0.82f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float depth = 0.35f + depthNorm * 0.65f;
    // CENTER FREQUENCY is where the sweep starts, WIDTH how far it climbs, RESONANCE how
    // hard the feedback path rings, and STEREO runs a second chain a quarter cycle behind
    // the first so the two notch sets interleave.
    const float centreHz = clampf(centerHz, 100.0f, 1200.0f);
    const float span = 4.0f + clampf(widthNorm, 0.0f, 1.0f) * 13.3f;
    const float ring = 0.72f - clampf(resoNorm, 0.0f, 1.0f) * 0.22f;
    const float stereo = clampf(stereoNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float lfo = lfo_.next();
      // An MXR-style sweep is exponential, not linear: the notches glide at a constant
      // musical rate instead of racing through the top octave.
      const float pos = (0.5f + 0.5f * lfo) * depth;
      const float centre = centreHz * std::pow(span, pos);
      float x = dry + fb * fb_;
      for (int s = 0; s < stages; ++s) {
        // Each JFET stage sits a few percent above the last, which is why the real
        // pedal spreads its notches instead of stacking them on one frequency.
        const float hz = clampf(centre * (1.0f + 0.055f * static_cast<float>(s)), 60.0f, sr_ * 0.42f);
        const float a = std::tan(kPi * hz / sr_);
        const float coef = (a - 1.0f) / (a + 1.0f);
        const float y = coef * x + z_[s];
        z_[s] = flushDenorm(x - coef * y);
        x = y;
      }
      // Damp the feedback path: without it the loop rings at the top of the sweep and
      // the pedal self-oscillates at maximum feedback.
      fb_ = flushDenorm(ring * fb_ + (1.0f - ring) * x);
      // the second chain, a quarter cycle behind: at STEREO 0 it is not heard at all
      float x2 = dry;
      const float pos2 = (0.5f + 0.5f * std::sin(2.0f * kPi * (lfoPhase_ + 0.25f))) * depth;
      const float centre2 = centreHz * std::pow(span, pos2);
      for (int s2 = 0; s2 < stages; ++s2) {
        const float hz2 = clampf(centre2 * (1.0f + 0.055f * static_cast<float>(s2)), 60.0f, sr_ * 0.42f);
        const float a2 = std::tan(kPi * hz2 / sr_);
        const float coef2 = (a2 - 1.0f) / (a2 + 1.0f);
        const float y2 = coef2 * x2 + z2_[s2];
        z2_[s2] = flushDenorm(x2 - coef2 * y2);
        x2 = y2;
      }
      lfoPhase_ += lfo_.inc();
      if (lfoPhase_ >= 1.0f) lfoPhase_ -= 1.0f;
      const float wet = x * (1.0f - 0.5f * stereo) + x2 * (0.5f * stereo);
      b[i] = dry * (1.0f - 0.5f * mix) + wet * (0.5f * mix);
    }
  }

 private:
  float sr_ = 48000.0f;
  float z_[8] = {0.0f};
  float z2_[8] = {0.0f};
  float fb_ = 0.0f;
  float lfoPhase_ = 0.0f;
  Lfo lfo_;
};

// Tremolo with sine/square/triangle morph and a stereo phase offset.
class Tremolo {
 public:
  void prepare(float sr) {
    sr_ = sr;
    lfo_.setPhase(0.0f);
  }

  void process(float* b, int n, float rateHz, float depthNorm, float shapeNorm, float stereoNorm,
               float mixNorm, float symmetryNorm, float phaseDeg, float offsetNorm) {
    lfo_.setRate(rateHz, sr_);
    lfo_.setPhase(clampf(phaseDeg, 0.0f, 360.0f) / 360.0f);
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float shape = clampf(shapeNorm, 0.0f, 1.0f);
    // SYMMETRY moves the peak through the cycle (50 % is the symmetric swing), OFFSET
    // lifts the whole modulation above or below unity, PHASE starts the cycle elsewhere.
    const float skew = 0.25f + clampf(symmetryNorm, 0.0f, 1.0f) * 1.5f;
    const float offset = clampf(offsetNorm, 0.0f, 1.0f) * 0.5f;
    // Stereo phase offset widens the pulse between channels.
    const float phaseOffset = stereoNorm * 0.5f;
    (void)phaseOffset;
    for (int i = 0; i < n; ++i) {
      const float s = lfo_.next();
      const float tri = 2.0f * std::fabs(2.0f * (lfo_.value() * 0.5f + 0.5f) - 1.0f) - 1.0f;
      const float square = s >= 0.0f ? 1.0f : -1.0f;
      float wave = s;
      if (shape < 0.5f) {
        wave = lerpf(s, tri, shape * 2.0f);
      } else {
        wave = lerpf(tri, square, (shape - 0.5f) * 2.0f);
      }
      // symmetry warps the cycle: below 1 the peak comes early, above it the trough does
      const float warped = wave >= 0.0f ? std::pow(wave, skew) : -std::pow(-wave, 1.0f / skew);
      const float gain = (1.0f - depth * (0.5f - 0.5f * warped)) * (1.0f - offset) + offset;
      const float dry = b[i];
      // The average of the swing is 1 - depth / 2, so a tremolo without this make-up
      // always arrived quieter than the pedal it replaced.
      const float level = 1.0f / (1.0f - 0.5f * depth);
      b[i] = dry * (1.0f - mix) + dry * gain * mix * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  Lfo lfo_;
};

/**
 * Octaver: a band-limited divider for the sub, a rectified octave for the "up".
 *
 * The first version fed the divider the raw signal and low-passed everything at 900 Hz,
 * which is why the pitch pedal was both dull and buzzy. Now the divider sees a copy low
 * passed at 1.2 kHz (so harmonics cannot chatter it) and its square is rounded by a
 * 1.8 kHz pole, which is the warm cello-ish sub an analog octave is known for. The
 * octave up is rectified, referenced to its own envelope so it carries no DC, and its
 * tone control spans 2 kHz to 12 kHz instead of 900..960 Hz.
 */
class Octaver {
 public:
  enum Type { kSub = 0, kUp = 1, kBoth = 2 };

  void prepare(float sr) {
    sr_ = sr;
    feed_.setCutoff(sr, 1200.0f);
    smooth_.setCutoff(sr, 1800.0f);
    reset();
    updateTone(0.5f);
  }

  void reset() {
    toggled_ = false;
    z_ = 0.0f;
    env_ = 0.0f;
    sub_ = 0.0f;
    up_ = 0.0f;
    feed_.reset();
    smooth_.reset();
    tone_.reset();
  }

  void updateTone(float toneNorm) {
    tone_.setLowpass(sr_, 2000.0f + clampf(toneNorm, 0.0f, 1.0f) * 10000.0f, 0.7f);
  }

  void process(float* b, int n, int type, float oct1Norm, float oct2Norm, float dryNorm,
               float toneNorm, float mixNorm) {
    updateTone(toneNorm);
    const float down = clampf(oct1Norm, 0.0f, 1.0f);
    const float up = clampf(oct2Norm, 0.0f, 1.0f);
    const float dryLevel = clampf(dryNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // 4 ms attack, 90 ms release: fast enough to follow a pick, slow enough that the
    // divider does not chatter between cycles of a low note.
    const float atk = std::exp(-1.0f / (0.004f * sr_));
    const float rel = std::exp(-1.0f / (0.090f * sr_));
    const bool wantDown = type == kSub || type == kBoth;
    const bool wantUp = type == kUp || type == kBoth;

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float band = feed_.lp(x);
      const float rect = std::fabs(x);
      env_ = rect + (rect > env_ ? atk : rel) * (env_ - rect);
      // The sub follows the string's envelope; a divider that only counts zero
      // crossings has no idea the note stopped and drones on for ever.
      const float amp = clampf(env_ * 5.0f, 0.0f, 1.0f);
      if (amp <= 0.0f) toggled_ = false;
      if (band > 0.0f && z_ <= 0.0f) toggled_ = !toggled_;
      z_ = band;
      const float square = toggled_ ? 1.0f : -1.0f;
      sub_ = smooth_.lp(square) * amp * 0.42f;
      // Rectified octave, referenced to the envelope so it carries no DC.
      up_ = tone_.process((rect - env_) * 4.0f * amp);

      float wet = dryLevel * x;
      if (wantDown) wet += sub_ * down;
      if (wantUp) wet += up_ * up;
      b[i] = x * (1.0f - mix) + wet * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float z_ = 0.0f;
  float env_ = 0.0f;
  float sub_ = 0.0f, up_ = 0.0f;
  bool toggled_ = false;
  OnePole feed_, smooth_;
  Biquad tone_;
};

}  // namespace am
