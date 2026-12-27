// The three pedals the 20-pedal spec asks for that the board did not have:
// vibrato (12), acoustic simulator (17) and rotary speaker (18).
//
// Vibrato and rotary are stereo on purpose: they are the two pedals whose whole
// character is movement between the speakers, and a mono sum of a Leslie is just a
// tremolo. The chain hands them a stereo pair and they modulate each side on its
// own LFO phase.
#pragma once

#include "Common.h"
#include "TimeFx.h"  // DelayLine

namespace am {

/**
 * True-pitch vibrato: a short delay line swept by an LFO with no dry path inside
 * the pedal (that would be a chorus). Rate, depth, waveform shape and the phase
 * offset between the two channels are the whole algorithm.
 */
class Vibrato {
 public:
  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 0.04f);
    lineR_.prepare(sr, 0.04f);
    lfoL_.setPhase(0.0f);
    lfoR_.setPhase(0.0f);
    reset();
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
  }

  void process(float* l, float* r, int n, float rateHz, float depthNorm, float shapeNorm,
               float stereoNorm, float mixNorm) {
    lfoL_.setRate(rateHz, sr_);
    lfoR_.setRate(rateHz, sr_);
    // STEREO is the phase offset between the sides, not a dry mix: at 0 both
    // channels sweep together, at 100 % they sweep against each other.
    lfoR_.setPhase(0.5f * clampf(stereoNorm, 0.0f, 1.0f));
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float shape = clampf(shapeNorm, 0.0f, 1.0f);
    // 3.5 ms of base delay keeps the sweep inside the 1..8 ms window where a
    // vibrato still reads as pitch and not as a slapback.
    const float base = 0.0035f;
    const float swing = 0.0045f * depth;

    for (int i = 0; i < n; ++i) {
      const float waveL = shaped(lfoL_.next(), shape);
      const float waveR = shaped(lfoR_.next(), shape);
      lineL_.write(l[i]);
      lineR_.write(r[i]);
      const float dL = clampf((base + swing * (0.5f + 0.5f * waveL)) * sr_, 1.0f, lineL_.size() - 3);
      const float dR = clampf((base + swing * (0.5f + 0.5f * waveR)) * sr_, 1.0f, lineR_.size() - 3);
      const float wetL = lineL_.readInterp(dL);
      const float wetR = lineR_.readInterp(dR);
      l[i] = l[i] * (1.0f - mix) + wetL * mix * 1.12f;
      r[i] = r[i] * (1.0f - mix) + wetR * mix * 1.12f;
    }
  }

 private:
  /** Morphs the sine towards a triangle and then a soft square. */
  static float shaped(float sine, float shape) {
    const float s = clampf(sine, -1.0f, 1.0f);
    const float tri = 2.0f * std::asin(s) / kPi;
    const float square = std::tanh(s * 3.0f);
    if (shape < 0.5f) return lerpf(s, tri, shape * 2.0f);
    return lerpf(tri, square, (shape - 0.5f) * 2.0f);
  }

  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  Lfo lfoL_, lfoR_;
};

/**
 * Rotary speaker (Leslie): a treble horn and a bass drum turning at their own
 * rates, with Doppler (delay modulation), amplitude and stereo movement on each.
 *
 * SLOW, FAST and BRAKE are the three rotor states a real Leslie foot switch has;
 * the ACCELERATION pot sets how slowly the rotor walks between them, which is the
 * whole point of the effect.
 */
class Rotary {
 public:
  enum Speed { kSlow = 0, kFast = 1, kBrake = 2 };

  void prepare(float sr) {
    sr_ = sr;
    hornL_.prepare(sr, 0.02f);
    hornR_.prepare(sr, 0.02f);
    hornLfoR_.setPhase(0.25f);
    drumLfoR_.setPhase(0.25f);
    reset();
  }

  void reset() {
    hornL_.clear();
    hornR_.clear();
    speed_ = 0.0f;
  }

  void process(float* l, float* r, int n, int speedMode, float slowHz, float fastHz,
               float accelNorm, float depthNorm, float balanceNorm, float widthNorm,
               float mixNorm) {
    const float target = speedMode == kFast ? 1.0f : 0.0f;
    const bool braking = speedMode == kBrake;
    // Acceleration pot: a 40 ms snap up to a three second swell, like a heavy rotor.
    const float ramp = 0.04f * std::pow(75.0f, clampf(accelNorm, 0.0f, 1.0f));
    const float step = 1.0f / (ramp * sr_);
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float balance = clampf(balanceNorm, 0.0f, 1.0f);
    const float width = clampf(widthNorm, 0.0f, 1.0f);
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float rotorHz = lerpf(slowHz, fastHz, speed_);
    // The drum rotor turns slower than the horn; that ratio is what gives a Leslie
    // its two-speed swirl instead of one wobble.
    hornLfo_.setRate(rotorHz, sr_);
    hornLfoR_.setRate(rotorHz, sr_);
    drumLfo_.setRate(rotorHz * 0.80f, sr_);
    drumLfoR_.setRate(rotorHz * 0.80f, sr_);
    hornHpL_.setHighpass(sr_, kCrossover, 0.707f);
    hornHpR_.setHighpass(sr_, kCrossover, 0.707f);
    drumLpL_.setLowpass(sr_, kCrossover, 0.707f);
    drumLpR_.setLowpass(sr_, kCrossover, 0.707f);

    for (int i = 0; i < n; ++i) {
      if (braking) {
        speed_ = std::max(0.0f, speed_ - step);
      } else {
        speed_ += clampf(target - speed_, -step, step);
      }
      const float hornA = hornLfo_.next();
      const float hornB = hornLfoR_.next();
      const float drumA = drumLfo_.next();
      const float drumB = drumLfoR_.next();

      // Doppler: the horn moving towards you shortens the path, away lengthens it.
      const float doppler = 0.0016f + 0.0006f * depth;
      const float dopL = (doppler + 0.0006f * depth * hornA) * sr_;
      const float dopR = (doppler + 0.0006f * depth * hornB) * sr_;
      hornL_.write(l[i]);
      hornR_.write(r[i]);
      const float hornWL = hornL_.readInterp(clampf(dopL, 1.0f, hornL_.size() - 3));
      const float hornWR = hornR_.readInterp(clampf(dopR, 1.0f, hornR_.size() - 3));

      const float amHornL = 1.0f - depth * 0.5f * (0.5f - 0.5f * hornA);
      const float amHornR = 1.0f - depth * 0.5f * (0.5f - 0.5f * hornB);
      const float amDrumL = 1.0f - depth * 0.4f * (0.5f - 0.5f * drumA);
      const float amDrumR = 1.0f - depth * 0.4f * (0.5f - 0.5f * drumB);

      float wetL = hornHpL_.process(hornWL) * amHornL * (0.4f + balance)
                 + drumLpL_.process(l[i]) * amDrumL * (1.4f - balance);
      float wetR = hornHpR_.process(hornWR) * amHornR * (0.4f + balance)
                 + drumLpR_.process(r[i]) * amDrumR * (1.4f - balance);

      // Width: pull the two sides apart (or together) after the rotors.
      const float mid = 0.5f * (wetL + wetR);
      const float side = 0.5f * (wetL - wetR) * (0.4f + width * 1.6f);
      wetL = mid + side;
      wetR = mid - side;
      // The horn/drum split loses ~2.5 dB of the broadband signal; 1.3 puts a Leslie
      // on top of the dry level instead of under it.
      l[i] = l[i] * (1.0f - mix) + wetL * mix * 1.3f;
      r[i] = r[i] * (1.0f - mix) + wetR * mix * 1.3f;
    }
  }

 private:
  static constexpr float kCrossover = 800.0f;

  float sr_ = 48000.0f;
  float speed_ = 0.0f;
  DelayLine hornL_, hornR_;
  Lfo hornLfo_, hornLfoR_, drumLfo_, drumLfoR_;
  Biquad hornHpL_, hornHpR_, drumLpL_, drumLpR_;
};

/**
 * Acoustic simulator: the resonances a dreadnought body adds to an electric
 * pickup, as a fixed air/body/top resonator trio plus brilliance and tone shaping.
 */
class Acoustic {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
    update(50.0f, 50.0f, 50.0f, 50.0f, 50.0f);
  }

  void reset() {
    body_.reset();
    top_.reset();
    air_.reset();
    brilliance_.reset();
    hp_.reset();
    tone_.reset();
  }

  void update(float bodyNorm, float topNorm, float resoNorm, float brillNorm, float toneNorm) {
    const float body = clampf(bodyNorm, 0.0f, 1.0f);
    const float top = clampf(topNorm, 0.0f, 1.0f);
    const float reso = clampf(resoNorm, 0.0f, 1.0f);
    // Air resonance 95..135 Hz, body boom 190..260 Hz, top plate 900..1400 Hz: a
    // smaller body moves all three up, and RESONANCE makes them ring harder.
    air_.setPeaking(sr_, 95.0f + body * 40.0f, 1.1f, 2.0f + reso * 5.0f);
    body_.setPeaking(sr_, 190.0f + body * 70.0f, 1.0f + reso * 2.5f, 3.0f + reso * 6.0f);
    top_.setPeaking(sr_, 900.0f + top * 500.0f, 1.2f, 2.5f + top * 5.5f);
    brilliance_.setHighShelf(sr_, 4800.0f, (clampf(brillNorm, 0.0f, 1.0f) - 0.5f) * 12.0f);
    hp_.setHighpass(sr_, 70.0f, 0.707f);
    tone_.setLowShelf(sr_, 220.0f, (0.5f - clampf(toneNorm, 0.0f, 1.0f)) * 9.0f);
  }

  void process(float* b, int n, float mixNorm, float levelNorm) {
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    const float level = 0.5f + clampf(levelNorm, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      float wet = hp_.process(dry);
      wet = air_.process(wet);
      wet = body_.process(wet);
      wet = top_.process(wet);
      wet = brilliance_.process(wet);
      wet = tone_.process(wet);
      b[i] = (dry * (1.0f - mix) + wet * mix) * level;
    }
  }

 private:
  float sr_ = 48000.0f;
  Biquad body_, top_, air_, brilliance_, hp_, tone_;
};

}  // namespace am
