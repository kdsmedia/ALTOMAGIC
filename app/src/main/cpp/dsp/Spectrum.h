#pragma once

#include <algorithm>
#include <atomic>
#include <cmath>

#include "Common.h"

namespace am {

/**
 * Log-spaced magnitude bars of the processed output, published for the panel graph.
 *
 * The audio thread only appends samples; the transform runs once per kFft samples so the
 * cost stays flat, and the panel reads atomics instead of ever touching the working
 * buffers. Rising bands climb fast and fall slowly, which is what makes a spectrum read
 * as playing rather than as a row of flickering LEDs.
 */
class SpectrumAnalyzer {
 public:
  static constexpr int kFft = 1024;
  static constexpr int kBands = 48;
  /** Levels first, then the falling peak caps. */
  static constexpr int kValues = kBands * 2;
  static constexpr float kMinHz = 40.0f;
  static constexpr float kMaxHz = 16000.0f;
  static constexpr float kFloorDb = -78.0f;
  static constexpr float kCeilDb = -3.0f;

  void prepare(float sampleRate) {
    sr_ = (std::isfinite(sampleRate) && sampleRate >= 8000.0f) ? sampleRate : 48000.0f;
    write_ = 0;
    since_ = 0;
    std::fill(ring_, ring_ + kFft, 0.0f);
    for (int i = 0; i < kFft; ++i) {
      // Hann keeps a loud bass note from smearing into its neighbours.
      window_[i] = 0.5f - 0.5f * std::cos(2.0f * kPi * static_cast<float>(i) / (kFft - 1));
    }
    buildBands();
    for (int b = 0; b < kBands; ++b) {
      level_[b] = 0.0f;
      peak_[b] = 0.0f;
    }
    publish();
  }

  void clear() {
    for (int b = 0; b < kBands; ++b) {
      level_[b] = 0.0f;
      peak_[b] = 0.0f;
    }
    std::fill(ring_, ring_ + kFft, 0.0f);
    write_ = 0;
    since_ = 0;
    publish();
  }

  /** Appends one processed block; the transform runs when a full window has arrived. */
  void push(const float* left, const float* right, int frames) {
    if (left == nullptr || frames <= 0) return;
    for (int i = 0; i < frames; ++i) {
      ring_[write_] = right != nullptr ? 0.5f * (left[i] + right[i]) : left[i];
      if (++write_ == kFft) write_ = 0;
      if (++since_ >= kFft) {
        since_ = 0;
        analyse();
      }
    }
  }

  /** Copies the levels and then the peak caps; returns how many values were written. */
  int read(float* out, int count) const {
    if (out == nullptr) return 0;
    const int n = std::min(count, kValues);
    for (int i = 0; i < n; ++i) out[i] = values_[i].load(std::memory_order_relaxed);
    return n;
  }

  float sampleRate() const { return sr_; }

 private:
  void buildBands() {
    const float top = std::min(kMaxHz, sr_ * 0.45f);
    const float ratio = top / kMinHz;
    for (int b = 0; b < kBands; ++b) {
      // The geometric centre of the band, turned into a fractional FFT bin. Reading the
      // bins directly would leave the lowest dozen bands sharing one bin and turn the
      // whole bass end into a plateau.
      bandHz_[b] = kMinHz * std::pow(ratio, (static_cast<float>(b) + 0.5f) / kBands);
      binPos_[b] = clampf(bandHz_[b] * kFft / sr_, 1.0f, static_cast<float>(kFft / 2 - 2));
    }
  }

  void analyse() {
    // The ring is time-ordered from the oldest sample so the window lines up with it.
    const int first = kFft - write_;
    for (int i = 0; i < first; ++i) {
      re_[i] = ring_[write_ + i] * window_[i];
      im_[i] = 0.0f;
    }
    for (int i = first; i < kFft; ++i) {
      re_[i] = ring_[i - first] * window_[i];
      im_[i] = 0.0f;
    }
    fft();
    updateBands();
    publish();
  }

  void fft() {
    for (int i = 1, j = 0; i < kFft; ++i) {
      int bit = kFft >> 1;
      for (; j & bit; bit >>= 1) j ^= bit;
      j ^= bit;
      if (i < j) {
        std::swap(re_[i], re_[j]);
        std::swap(im_[i], im_[j]);
      }
    }
    for (int len = 2; len <= kFft; len <<= 1) {
      const float ang = -2.0f * kPi / static_cast<float>(len);
      for (int i = 0; i < kFft; i += len) {
        for (int k = 0; k < len / 2; ++k) {
          const float wr = std::cos(ang * k);
          const float wi = std::sin(ang * k);
          const int a = i + k;
          const int b = a + len / 2;
          const float tr = re_[b] * wr - im_[b] * wi;
          const float ti = re_[b] * wi + im_[b] * wr;
          re_[b] = re_[a] - tr;
          im_[b] = im_[a] - ti;
          re_[a] += tr;
          im_[a] += ti;
        }
      }
    }
  }

  void updateBands() {
    const float norm = 2.0f / static_cast<float>(kFft);
    for (int k = 0; k < kFft / 2; ++k) {
      mags_[k] = std::sqrt(re_[k] * re_[k] + im_[k] * im_[k]) * norm;
    }
    for (int b = 0; b < kBands; ++b) {
      const int k = static_cast<int>(binPos_[b]);
      const float frac = binPos_[b] - static_cast<float>(k);
      const float mag = mags_[k] * (1.0f - frac) + mags_[k + 1] * frac;
      // A gentle 3 dB/octave lift: without it the top of a guitar rig reads as dead.
      const float tilt = 3.0f * std::log2(std::max(bandHz_[b], kMinHz) / 1000.0f);
      const float db = 20.0f * std::log10(std::max(mag, 1e-7f)) + tilt;
      const float target = clampf((db - kFloorDb) / (kCeilDb - kFloorDb), 0.0f, 1.0f);
      const float coeff = target > level_[b] ? 0.55f : 0.18f;
      level_[b] += (target - level_[b]) * coeff;
      peak_[b] = std::max(level_[b], peak_[b] - 0.012f);
    }
  }

  void publish() {
    for (int b = 0; b < kBands; ++b) {
      values_[b].store(level_[b], std::memory_order_relaxed);
      values_[kBands + b].store(peak_[b], std::memory_order_relaxed);
    }
  }

  float sr_ = 48000.0f;
  float ring_[kFft]{};
  float window_[kFft]{};
  float re_[kFft]{};
  float im_[kFft]{};
  int write_ = 0;
  int since_ = 0;
  float level_[kBands]{};
  float peak_[kBands]{};
  float binPos_[kBands]{};
  float bandHz_[kBands]{};
  float mags_[kFft / 2]{};
  std::atomic<float> values_[kValues]{};
};

}  // namespace am
