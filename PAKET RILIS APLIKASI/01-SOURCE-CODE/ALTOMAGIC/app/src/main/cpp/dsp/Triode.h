// A 12AX7 gain stage solved from its anode circuit instead of from a tanh curve.
//
// The stage runs the published triode equation
//
//     Ia = g(Vgk) * (Vak / h + Vgk)^3,   g(Vgk) = gInf + (g0 - gInf) * exp(Vgk / D)
//
// and solves the plate load  Vak + Ra * Ia = Vb - Vk  with three warm-started Newton
// steps, so one stage costs about twenty flops per sample. The current is a cubic in
// the grid voltage, so the two halves of a note clip at different levels: that
// asymmetry is the second harmonic an amp is recognised by, and no symmetric shaper
// can produce it. The cathode RC moves the bias with the signal, which is the
// compression a fixed-bias curve cannot fake.
//
// Model and coefficients: N. Koren, "Improved vacuum tube models for SPICE
// simulations" (1996); the ECC83 fit is the one published in the HS-Ulm triode thesis
// that AudioTK and GuitarAmp build on. This implementation is ours - normalised audio
// units, warm-started Newton, grid conduction, no dependency on either project.
#pragma once

#include "Common.h"

namespace am {

class TriodeStage {
 public:
  struct Circuit {
    float vb = 250.0f;      // supply, volts
    float ra = 100.0e3f;    // anode load, ohms
    float rk = 1500.0f;     // cathode resistor, ohms
    float ck = 22.0e-6f;    // cathode bypass, farads
    float ri = 33.0e3f;     // grid stopper, ohms
    float rleak = 1.0e6f;   // grid leak, ohms
    float cin = 22.0e-9f;   // input coupling, farads
    float cout = 22.0e-9f;  // output coupling, farads
    float vgamma = 0.6f;    // grid conduction threshold, volts
    float inVolts = 1.0f;   // audio 1.0 -> grid volts (the caller scales)
    float outVolts = 25.0f; // anode swing -> audio 1.0
  };

  void prepare(float sr, const Circuit& c) {
    c_ = c;
    sr_ = (std::isfinite(sr) && sr >= 8000.0f) ? sr : 48000.0f;
    dt_ = 1.0f / sr_;
    inA_ = poleHz(1.0f / (2.0f * kPi * std::max(c_.rleak, 1.0e3f) * std::max(c_.cin, 1.0e-12f)));
    outA_ = poleHz(1.0f / (2.0f * kPi * 1.0e6f * std::max(c_.cout, 1.0e-12f)));
    envA_ = std::exp(-1.0f / (0.004f * sr_));
    envR_ = std::exp(-1.0f / (0.090f * sr_));
    reset();
  }

  /**
   * Clears the state and parks the stage on its own bias point. Settling here, not
   * only in prepare(), matters: a preset load resets the chain, and a stage that
   * started at an arbitrary anode voltage would thump for a fifth of a second while
   * the cathode capacitor found its charge.
   */
  void reset() {
    parkOnBias();
    inZ_ = outZ_ = 0.0f;
    env_ = 0.0f;
    ref_ = vak_;
  }

  /** Swaps the valve circuit without dropping the running bias. */
  void setCircuit(const Circuit& c) {
    const float sr = sr_;
    c_ = c;
    sr_ = sr;
    dt_ = 1.0f / sr_;
    inA_ = poleHz(1.0f / (2.0f * kPi * std::max(c_.rleak, 1.0e3f) * std::max(c_.cin, 1.0e-12f)));
    outA_ = poleHz(1.0f / (2.0f * kPi * 1.0e6f * std::max(c_.cout, 1.0e-12f)));
  }

  /** Supply droop: a real rail cannot hold a transient. 0 = stiff. */
  inline void setSag(float amount) { sag_ = clampf(amount, 0.0f, 1.0f); }

  inline float process(float vin) {
    // Supply droop, as a slow gain envelope: a real reservoir cannot follow a note,
    // so the stage is compressed rather than re-biased. Modulating the rail itself
    // would slide the operating point and leave a signal-correlated offset behind
    // the coupling cap, which reads as a huge second harmonic at any level.
    const float mag = std::fabs(vin);
    env_ = flushDenorm(mag > env_ ? envA_ * env_ + (1.0f - envA_) * mag
                                 : envR_ * env_ + (1.0f - envR_) * mag);
    const float in = vin * (1.0f - sag_ * clampf(env_, 0.0f, 1.0f));

    // Grid circuit: the coupling cap blocks the bias, a forward grid pulls current
    // through the stopper and the stage self-biases on the peak.
    inZ_ = flushDenorm(inA_ * inZ_ + (1.0f - inA_) * in);
    float vg = (in - inZ_) * c_.inVolts;
    const float vgk = vg - vk_;
    if (vgk > c_.vgamma) vg -= 0.5f * (vgk - c_.vgamma);

    const float g = conductance(vg - vk_);
    const float vak = solve(vg - vk_, c_.vb, g);
    const float ia = anodeCurrent(vak, vg - vk_, g);

    vk_ += (dt_ / (c_.rk * c_.ck)) * (c_.rk * ia - vk_);
    vk_ = clampf(vk_, 0.0f, c_.vb * 0.45f);
    vak_ = clampf(vak, 0.0f, c_.vb);

    // The reference is the settled anode voltage, not a fraction of the supply: the
    // output must be zero at rest, whatever the circuit's quiescent point is.
    const float raw = (ref_ - vak_) / c_.outVolts;
    outZ_ = flushDenorm(outA_ * outZ_ + (1.0f - outA_) * raw);
    return raw - outZ_;
  }

  float quiescent() const { return vak_; }

 private:
  /**
   * Parks the stage on its quiescent point. The cathode sits where the anode
   * current through Rk matches the grid bias, so a bisection over the cathode
   * voltage converges in 40 steps - no need to grind the RC for a second of audio
   * (which would stall the audio thread on every preset load).
   */
  void parkOnBias() {
    float lo = 0.0f, hi = c_.vb * 0.45f;
    for (int i = 0; i < 40; ++i) {
      const float mid = 0.5f * (lo + hi);
      const float g = conductance(-mid);
      const float ia = anodeCurrent(solveAt(-mid, c_.vb, g, mid), -mid, g);
      if (c_.rk * ia > mid) lo = mid; else hi = mid;
    }
    vk_ = 0.5f * (lo + hi);
    const float g = conductance(-vk_);
    vak_ = clampf(solveAt(-vk_, c_.vb, g, vk_), 0.0f, c_.vb);
  }

  inline float poleHz(float hz) const {
    if (!std::isfinite(hz) || hz <= 0.0f) hz = 1.0f;
    return std::exp(-2.0f * kPi * clampf(hz, 0.5f, sr_ * 0.45f) * dt_);
  }

  inline float conductance(float vgk) const {
    const float v = clampf(vgk, -12.0f, 4.0f);
    if (v >= 0.0f) return kG0;
    return kGInf + (kG0 - kGInf) * std::exp(v / kD);
  }

  inline float anodeCurrent(float vak, float vgk, float g) const {
    const float b = vak / kH + vgk;
    return b <= 0.0f ? 0.0f : g * b * b * b;
  }

  inline float solve(float vgk, float vb, float g) const { return solveAt(vgk, vb, g, vk_); }

  inline float solveAt(float vgk, float vb, float g, float vk) const {
    const float target = vb - vk;
    float x = clampf(vak_, 0.0f, c_.vb);
    for (int i = 0; i < 3; ++i) {
      const float b = x / kH + vgk;
      if (b <= 0.0f) {
        x = target;
        break;
      }
      const float f = x + c_.ra * g * b * b * b - target;
      const float df = 1.0f + 3.0f * c_.ra * g * b * b / kH;
      x -= f / (std::fabs(df) < 1e-6f ? 1e-6f : df);
      if (!std::isfinite(x)) {
        x = target;
        break;
      }
    }
    return clampf(x, 0.0f, c_.vb);
  }

  // ECC83 coefficients of the cubic fit.
  static constexpr float kG0 = 1.6097e-15f;
  static constexpr float kGInf = 2.1408e-23f;
  static constexpr float kD = 0.6175f;
  static constexpr float kH = 1.0008e-2f;

  Circuit c_{};
  float sr_ = 48000.0f, dt_ = 1.0f / 48000.0f;
  float inA_ = 0.0f, outA_ = 0.0f, envA_ = 0.0f, envR_ = 0.0f;
  float inZ_ = 0.0f, outZ_ = 0.0f;
  float vk_ = 1.5f, vak_ = 150.0f, ref_ = 150.0f, env_ = 0.0f, sag_ = 0.0f;
};

}  // namespace am
