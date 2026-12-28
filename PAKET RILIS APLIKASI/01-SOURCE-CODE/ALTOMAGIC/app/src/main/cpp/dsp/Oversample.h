// 4x oversampler for the waveshaping pedals.
//
// The shapers used to run at the base rate with their anti-alias filters placed at
// 0.42 * oversampledRate, i.e. far above the audio band. Nothing above the base
// Nyquist was rejected, so every clipped harmonic folded back as inharmonic hash:
// that is the harsh, broken "pecah" sound on the drive, distortion, fuzz and amp
// models. Here the interpolation and decimation filters sit at the *base* band edge
// with an 8th-order Butterworth response, which is what keeps the fizz out.
#pragma once

#include "Common.h"

namespace am {

class Oversample4 {
 public:
  void prepare(float sr) {
    const float os = sr * 4.0f;
    // Cut just below the base-rate Nyquist: the decimator must not let 24-96 kHz
    // content fold back, and the interpolator must not send images into the shaper.
    const float fc = 0.42f * sr;
    static const float kQ[4] = {0.50980f, 0.60134f, 0.89998f, 2.56292f};
    for (int i = 0; i < 4; ++i) {
      up_[i].setLowpass(os, fc, kQ[i]);
      down_[i].setLowpass(os, fc, kQ[i]);
    }
    reset();
  }

  void reset() {
    for (int i = 0; i < 4; ++i) {
      up_[i].reset();
      down_[i].reset();
    }
  }

  /** Runs [shape] four times per base sample and returns one decimated sample. */
  template <typename Fn>
  inline float process(float x, Fn&& shape) {
    float acc = 0.0f;
    for (int k = 0; k < 4; ++k) {
      float u = (k == 0) ? x * 4.0f : 0.0f;
      for (int i = 0; i < 4; ++i) u = up_[i].process(u);
      float y = shape(u);
      for (int i = 3; i >= 0; --i) y = down_[i].process(y);
      acc = y;
    }
    return acc;
  }

 private:
  Biquad up_[4];
  Biquad down_[4];
};

}  // namespace am
