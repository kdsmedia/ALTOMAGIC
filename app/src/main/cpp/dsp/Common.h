// Shared DSP primitives for the ALTOMAGIC engine.
#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <vector>

namespace am {

constexpr float kPi = 3.14159265358979f;

inline float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }

/**
 * Kills denormals and any NaN/inf that slipped in. A reverb tail decaying towards
 * -300 dBFS turns into denormal arithmetic on ARM, which is both slow and audible
 * as a low buzz once it reaches the DAC: every recursive state runs through here.
 */
inline float flushDenorm(float v) { return (std::fabs(v) < 1.0e-15f) ? 0.0f : v; }
inline float dbToLin(float db) { return std::pow(10.0f, db * 0.05f); }
inline float linToDb(float lin) { return 20.0f * std::log10(std::max(lin, 1e-7f)); }
inline float lerpf(float a, float b, float t) { return a + (b - a) * t; }

// Smooth parameter ramps so UI moves never click.
class SmoothedValue {
 public:
  void reset(float value, float rampSeconds, float sampleRate) {
    current_ = target_ = value;
    rampSamples_ = std::max(1, static_cast<int>(rampSeconds * sampleRate));
    step_ = 0;
  }
  void setTarget(float value, float rampSeconds, float sampleRate) {
    if (value == target_) return;
    target_ = value;
    rampSamples_ = std::max(1, static_cast<int>(rampSeconds * sampleRate));
    step_ = 0;
    start_ = current_;
  }
  inline float next() {
    if (step_ < rampSamples_) {
      ++step_;
      current_ = start_ + (target_ - start_) * (static_cast<float>(step_) / rampSamples_);
    }
    return current_;
  }
  inline float value() const { return current_; }
  inline float target() const { return target_; }

 private:
  float current_ = 0.0f, target_ = 0.0f, start_ = 0.0f;
  int rampSamples_ = 1, step_ = 0;
};

// Transposed direct form II biquad (RBJ cookbook coefficients).
class Biquad {
 public:
  void reset() { z1_ = z2_ = 0.0f; }

  inline float process(float x) {
    const float y = b0_ * x + z1_;
    z1_ = flushDenorm(b1_ * x - a1_ * y + z2_);
    z2_ = flushDenorm(b2_ * x - a2_ * y);
    return y;
  }

  void setLowpass(float sr, float f, float q) {
    const float w = omega(sr, f), alpha = std::sin(w) / (2.0f * q), cs = std::cos(w);
    set((1.0f - cs) * 0.5f, 1.0f - cs, (1.0f - cs) * 0.5f, 1.0f + alpha, -2.0f * cs, 1.0f - alpha);
  }
  void setHighpass(float sr, float f, float q) {
    const float w = omega(sr, f), alpha = std::sin(w) / (2.0f * q), cs = std::cos(w);
    set((1.0f + cs) * 0.5f, -(1.0f + cs), (1.0f + cs) * 0.5f, 1.0f + alpha, -2.0f * cs, 1.0f - alpha);
  }
  void setBandpass(float sr, float f, float q) {
    const float w = omega(sr, f), alpha = std::sin(w) / (2.0f * q), cs = std::cos(w);
    set(alpha, 0.0f, -alpha, 1.0f + alpha, -2.0f * cs, 1.0f - alpha);
  }
  void setNotch(float sr, float f, float q) {
    const float w = omega(sr, f), alpha = std::sin(w) / (2.0f * q), cs = std::cos(w);
    set(1.0f, -2.0f * cs, 1.0f, 1.0f + alpha, -2.0f * cs, 1.0f - alpha);
  }
  void setPeaking(float sr, float f, float q, float gainDb) {
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w = omega(sr, f), alpha = std::sin(w) / (2.0f * q), cs = std::cos(w);
    set(1.0f + alpha * A, -2.0f * cs, 1.0f - alpha * A, 1.0f + alpha / A, -2.0f * cs, 1.0f - alpha / A);
  }
  void setLowShelf(float sr, float f, float gainDb) {
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w = omega(sr, f), cs = std::cos(w), sn = std::sin(w);
    const float alpha = sn * 0.5f * std::sqrt(2.0f);
    const float twoSqrtAalpha = 2.0f * std::sqrt(A) * alpha;
    set(A * ((A + 1.0f) - (A - 1.0f) * cs + twoSqrtAalpha),
        2.0f * A * ((A - 1.0f) - (A + 1.0f) * cs),
        A * ((A + 1.0f) - (A - 1.0f) * cs - twoSqrtAalpha),
        (A + 1.0f) + (A - 1.0f) * cs + twoSqrtAalpha,
        -2.0f * ((A - 1.0f) + (A + 1.0f) * cs),
        (A + 1.0f) + (A - 1.0f) * cs - twoSqrtAalpha);
  }
  void setHighShelf(float sr, float f, float gainDb) {
    const float A = std::pow(10.0f, gainDb / 40.0f);
    const float w = omega(sr, f), cs = std::cos(w), sn = std::sin(w);
    const float alpha = sn * 0.5f * std::sqrt(2.0f);
    const float twoSqrtAalpha = 2.0f * std::sqrt(A) * alpha;
    set(A * ((A + 1.0f) + (A - 1.0f) * cs + twoSqrtAalpha),
        -2.0f * A * ((A - 1.0f) + (A + 1.0f) * cs),
        A * ((A + 1.0f) + (A - 1.0f) * cs - twoSqrtAalpha),
        (A + 1.0f) - (A - 1.0f) * cs + twoSqrtAalpha,
        2.0f * ((A - 1.0f) - (A + 1.0f) * cs),
        (A + 1.0f) - (A - 1.0f) * cs - twoSqrtAalpha);
  }

 private:
  static float omega(float sr, float f) {
    return 2.0f * kPi * clampf(f, 10.0f, sr * 0.45f) / sr;
  }
  void set(float nb0, float nb1, float nb2, float na0, float na1, float na2) {
    const float inv = 1.0f / na0;
    b0_ = nb0 * inv;
    b1_ = nb1 * inv;
    b2_ = nb2 * inv;
    a1_ = na1 * inv;
    a2_ = na2 * inv;
  }

  float b0_ = 1.0f, b1_ = 0.0f, b2_ = 0.0f, a1_ = 0.0f, a2_ = 0.0f;
  float z1_ = 0.0f, z2_ = 0.0f;
};

class OnePole {
 public:
  void setCutoff(float sr, float hz) {
    if (!std::isfinite(sr) || sr < 8000.0f) sr = 48000.0f;
    if (!std::isfinite(hz)) hz = 1000.0f;
    a_ = std::exp(-2.0f * kPi * clampf(hz, 5.0f, sr * 0.49f) / sr);
  }
  inline float lp(float x) {
    z_ = flushDenorm(x + a_ * (z_ - x));
    return z_;
  }
  inline float hp(float x) { return x - lp(x); }
  void reset() { z_ = 0.0f; }

 private:
  float a_ = 0.0f, z_ = 0.0f;
};

// Cheap deterministic white noise for dither, tape hiss and the demo string.
class Noise {
 public:
  float next() {
    state_ ^= state_ << 13;
    state_ ^= state_ >> 17;
    state_ ^= state_ << 5;
    return (static_cast<int32_t>(state_) * 4.6566129e-10f);
  }

 private:
  uint32_t state_ = 0x9e3779b9u;
};

/**
 * Four-band voicing shared by the dirt pedals: BASS / MID / TREBLE shelves plus a
 * PRESENCE peak. Every band is flat at 0.5, so a pedal that ships with all four at
 * 50 % sounds exactly like it did before they existed.
 */
class ToneStack {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
    set(0.5f, 0.5f, 0.5f, 0.5f);
  }

  void reset() {
    bass_.reset();
    mid_.reset();
    treble_.reset();
    presence_.reset();
  }

  void set(float bass, float mid, float treble, float presence) {
    bass_.setLowShelf(sr_, 110.0f, (clampf(bass, 0.0f, 1.0f) - 0.5f) * 26.0f);
    mid_.setPeaking(sr_, 650.0f, 0.9f, (clampf(mid, 0.0f, 1.0f) - 0.5f) * 22.0f);
    treble_.setHighShelf(sr_, 3000.0f, (clampf(treble, 0.0f, 1.0f) - 0.5f) * 26.0f);
    presence_.setPeaking(sr_, 3600.0f, 1.1f, (clampf(presence, 0.0f, 1.0f) - 0.5f) * 18.0f);
  }

  /** Same stack with the three bands in dB, which is what the DIST console prints. */
  void setDb(float bassDb, float midDb, float trebleDb, float presence) {
    bass_.setLowShelf(sr_, 110.0f, clampf(bassDb, -12.0f, 12.0f));
    mid_.setPeaking(sr_, 650.0f, 0.9f, clampf(midDb, -12.0f, 12.0f));
    treble_.setHighShelf(sr_, 3000.0f, clampf(trebleDb, -12.0f, 12.0f));
    presence_.setPeaking(sr_, 3600.0f, 1.1f, (clampf(presence, 0.0f, 1.0f) - 0.5f) * 18.0f);
  }

  inline float process(float x) {
    return presence_.process(treble_.process(mid_.process(bass_.process(x))));
  }

 private:
  float sr_ = 48000.0f;
  Biquad bass_, mid_, treble_, presence_;
};

/**
 * The noise gate that lives inside a dirt pedal. At 0 it is a wire; turning it up
 * lowers the threshold and deepens the cut, the way the pedal's own gate pot does.
 */
class GateStage {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
  }

  void reset() {
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  inline float process(float x, float amount) {
    if (amount <= 0.001f) {
      env_ = std::fabs(x);
      gain_ = 1.0f;
      return x;
    }
    const float rect = std::fabs(x);
    // 5 ms attack, 80 ms release: fast enough to catch a pick, slow enough not to chop
    env_ = rect > env_ ? 0.9958f * env_ + 0.0042f * rect : 0.99974f * env_ + 0.00026f * rect;
    const float thr = dbToLin(-66.0f + clampf(amount, 0.0f, 1.0f) * 30.0f);
    const float open = clampf((env_ - thr * 0.55f) / (thr * 0.9f), 0.0f, 1.0f);
    gain_ += (open - gain_) * 0.0015f;
    return x * (1.0f - amount + amount * gain_);
  }

 private:
  float sr_ = 48000.0f;
  float env_ = 0.0f, gain_ = 1.0f;
};

class Lfo {
 public:
  void setRate(float hz, float sr) { inc_ = clampf(hz, 0.01f, 20.0f) / sr; }
  inline float next() {
    phase_ += inc_;
    if (phase_ >= 1.0f) phase_ -= 1.0f;
    return std::sin(2.0f * kPi * phase_);
  }
  inline float value() const { return std::sin(2.0f * kPi * phase_); }
  void setPhase(float p) { phase_ = p; }
  /** Phase advance per sample, so a block can run a second LFO in step with this one. */
  inline float inc() const { return inc_; }

 private:
  float phase_ = 0.0f, inc_ = 0.0f;
};

}  // namespace am
