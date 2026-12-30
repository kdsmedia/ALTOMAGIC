// Input ring shared by the capture and playback streams.
#pragma once

#include <atomic>
#include <vector>

namespace am {

/**
 * Input ring with a fractional read pointer.
 *
 * Capture and playback are two Oboe streams, so their clocks differ by a few ppm.
 * Reading whole blocks at a fixed rate made the ring slowly drain or overflow, and
 * every correction was a hard jump: that is the stutter and the "kretek" crackle on
 * a long take. Reading at a *slightly* adjustable rate (a few cents of pitch, which
 * nobody hears) keeps the occupancy pinned instead.
 *
 * The pointer is fractional, so every sample is interpolated. Linear interpolation
 * leaves a position-dependent error that a bright guitar turns into a grainy, rough
 * top end; the 4-point Hermite below is a low-pass at the same time, which is what
 * makes a drifting read inaudible.
 */
class FloatRing {
 public:
  /** Clears the counter only: the storage is allocated once and never moved while
   *  the input callback may be writing into it. */
  void reset() { write_.store(0, std::memory_order_release); }

  void resize(int sizePow2) {
    size_ = sizePow2;
    mask_ = size_ - 1;
    data_.assign(size_, 0.0f);
    write_.store(0);
  }

  void writeBlock(const float* src, int n) {
    const int w = write_.load(std::memory_order_relaxed);
    for (int i = 0; i < n; ++i) data_[(w + i) & mask_] = src[i];
    write_.store(w + n, std::memory_order_release);
  }

  int writeIndex() const { return write_.load(std::memory_order_acquire); }

  /** Catmull-Rom / Hermite interpolation at a fractional absolute index. */
  inline float sampleAt(double pos) const {
    const int i1 = static_cast<int>(pos);
    const float t = static_cast<float>(pos - i1);
    const float y0 = data_[(i1 - 1) & mask_];
    const float y1 = data_[i1 & mask_];
    const float y2 = data_[(i1 + 1) & mask_];
    const float y3 = data_[(i1 + 2) & mask_];
    const float c0 = y1;
    const float c1 = 0.5f * (y2 - y0);
    const float c2 = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
    const float c3 = 0.5f * (y3 - y0) + 1.5f * (y1 - y2);
    return ((c3 * t + c2) * t + c1) * t + c0;
  }

  /** Linear interpolation, kept for the harness so the two can be compared. */
  inline float sampleAtLinear(double pos) const {
    const int i0 = static_cast<int>(pos);
    const float f = static_cast<float>(pos - i0);
    return data_[i0 & mask_] * (1.0f - f) + data_[(i0 + 1) & mask_] * f;
  }

 private:
  std::vector<float> data_;
  int size_ = 0, mask_ = 0;
  std::atomic<int> write_{0};
};

}  // namespace am
