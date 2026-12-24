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

  void updateTone(float toneNorm) { tone_.setLowpass(sr_, 1200.0f + toneNorm * 130.0f, 0.7f); }

  void process(float* b, int n, float rateHz, float depthNorm, float widthNorm, float mixNorm) {
    lfoA_.setRate(rateHz, sr_);
    lfoB_.setRate(rateHz * 1.02f, sr_);
    const float depth = 0.0006f + depthNorm * 0.0042f;
    const float spread = 0.25f + widthNorm * 0.9f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      lineL_.write(dry);
      lineR_.write(dry);
      const float modA = 0.008f + depth * (0.5f + 0.5f * lfoA_.next());
      const float modB = 0.008f + depth * (0.5f + 0.5f * lfoB_.next()) * spread;
      const float wetA = lineL_.readInterp(modA * sr_);
      const float wetB = lineR_.readInterp(modB * sr_);
      const float wet = tone_.process((wetA + wetB) * 0.5f);
      b[i] = dry * (1.0f - mix) + wet * mix * 1.1f;
    }
  }

 private:
  float sr_ = 48000.0f;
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
               float manualNorm, float mixNorm) {
    lfo_.setRate(rateHz, sr_);
    const float base = (0.4f + manualNorm * 4.6f) * 0.001f;
    const float sweep = (0.2f + depthNorm * 4.0f) * 0.001f;
    const float fb = clampf(feedbackNorm, 0.0f, 0.95f) * 0.92f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float lfo = lfo_.next();
      const float delay = clampf((base + sweep * (0.5f + 0.5f * lfo)) * sr_, 1.0f, line_.size() - 3);
      const float wet = line_.readInterp(delay);
      line_.write(dry + wet * fb);
      feedback_ = wet;
      b[i] = dry * (1.0f - mix * 0.5f) + wet * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float feedback_ = 0.0f;
  DelayLine line_;
  Lfo lfo_;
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
    fb_ = 0.0f;
  }

  void process(float* b, int n, float rateHz, float depthNorm, float feedbackNorm,
               float stagesNorm, float mixNorm) {
    lfo_.setRate(rateHz, sr_);
    const int stages = stagesNorm < 33.0f ? 4 : (stagesNorm < 66.0f ? 6 : 8);
    const float fb = clampf(feedbackNorm, 0.0f, 0.9f) * 0.8f;
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float depth = 0.35f + depthNorm * 0.65f;

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float lfo = lfo_.next();
      const float sweep = 300.0f + (0.5f + 0.5f * lfo) * depth * 1800.0f;
      const float a = std::tan(kPi * clampf(sweep, 80.0f, sr_ * 0.45f) / sr_);
      const float coef = (a - 1.0f) / (a + 1.0f);
      float x = dry + fb_ * fb;
      for (int s = 0; s < stages; ++s) {
        const float y = coef * x + z_[s];
        z_[s] = x - coef * y;
        x = y;
      }
      fb_ = x;
      b[i] = dry * (1.0f - mix * 0.5f) + x * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float z_[8] = {0.0f};
  float fb_ = 0.0f;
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
               float mixNorm) {
    lfo_.setRate(rateHz, sr_);
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float shape = clampf(shapeNorm, 0.0f, 1.0f);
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
      const float gain = 1.0f - depth * (0.5f - 0.5f * wave);
      const float dry = b[i];
      b[i] = dry * (1.0f - mix) + dry * gain * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  Lfo lfo_;
};

// Octaver: flip-flop sub octave plus a rectified "up" octave, with dry blend.
class Octaver {
 public:
  enum Type { kSub = 0, kUp = 1, kBoth = 2 };

  void prepare(float sr) {
    sr_ = sr;
    reset();
    tone_.setLowpass(sr, 2200.0f, 0.7f);
  }

  void reset() {
    toggled_ = false;
    z_ = 0.0f;
    env_ = 0.0f;
    tone_.reset();
  }

  void process(float* b, int n, int type, float oct1Norm, float oct2Norm, float dryNorm,
               float toneNorm, float mixNorm) {
    tone_.setLowpass(sr_, 900.0f + toneNorm * 60.0f, 0.7f);
    const float sub = clampf(oct1Norm, 0.0f, 1.0f);
    const float up = clampf(oct2Norm, 0.0f, 1.0f);
    const float dryLevel = clampf(dryNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // 4 ms attack, 90 ms release: fast enough to follow a pick, slow enough that
    // the flip-flop does not chatter between cycles of a low note.
    const float atk = std::exp(-1.0f / (0.004f * sr_));
    const float rel = std::exp(-1.0f / (0.090f * sr_));

    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      const float rect = std::fabs(x);
      env_ = rect + (rect > env_ ? atk : rel) * (env_ - rect);
      // The sub follows the string's envelope. A flip-flop that only switches on
      // zero crossings has no idea the note stopped: it used to hold a +-0.55
      // square for ever (a constant DC after the last crossing), which is the
      // drone that rang on after every bass and octave preset.
      const float amp = clampf(env_ * 5.0f, 0.0f, 1.0f);
      if (amp <= 0.0f) toggled_ = false;
      if (x > 0.0f && z_ <= 0.0f) toggled_ = !toggled_;
      z_ = x;
      const float subWave = (toggled_ ? 0.45f : -0.45f) * amp;
      // Rectified octave-up, referenced to the envelope so it carries no DC.
      const float upWave = (rect - env_) * 2.0f * amp;
      float wet = dryLevel * x;
      if (type == kSub || type == kBoth) wet += subWave * sub;
      if (type == kUp || type == kBoth) wet += tone_.process(upWave) * up;
      b[i] = x * (1.0f - mix) + wet * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float z_ = 0.0f;
  float env_ = 0.0f;
  bool toggled_ = false;
  Biquad tone_;
};

}  // namespace am
