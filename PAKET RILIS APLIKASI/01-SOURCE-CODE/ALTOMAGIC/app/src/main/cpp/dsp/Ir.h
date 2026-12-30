// Cabinet impulse responses: user IRs convolved in the frequency domain.
//
// A real cabinet IR is 20-40 ms of measured speaker + mic, i.e. thousands of taps at
// 48 kHz. A direct FIR of that length costs 200 M multiply-adds a second per channel,
// which a phone cannot afford, so the impulse is split into 128-sample partitions and
// convolved with an overlap-save FFT (2 FFTs of 256 points plus 32 complex multiplies
// per 128 samples, about 8 Mflop/s). The cost of that trick is 128 samples of latency
// (2.7 ms at 48 kHz); the cab sits mid-chain, so it is paid once.
#pragma once

#include <cmath>
#include <cstring>
#include <vector>

#include "Common.h"

namespace am {

/** Complex FFT of a power-of-two size, in place. Same radix-2 kernel the spectrum uses. */
class IrFft {
 public:
  void init(int size) {
    size_ = size;
    cos_.resize(size / 2);
    sin_.resize(size / 2);
    for (int i = 0; i < size / 2; ++i) {
      const float a = -2.0f * kPi * static_cast<float>(i) / static_cast<float>(size);
      cos_[i] = std::cos(a);
      sin_[i] = std::sin(a);
    }
  }

  /** Forward transform; inverse uses the conjugate twiddles and a 1/N scale. */
  void run(float* re, float* im, bool inverse) const {
    for (int i = 1, j = 0; i < size_; ++i) {
      int bit = size_ >> 1;
      for (; j & bit; bit >>= 1) j ^= bit;
      j ^= bit;
      if (i < j) {
        std::swap(re[i], re[j]);
        std::swap(im[i], im[j]);
      }
    }
    for (int len = 2; len <= size_; len <<= 1) {
      const int half = len >> 1;
      const int step = size_ / len;
      for (int i = 0; i < size_; i += len) {
        for (int k = 0; k < half; ++k) {
          const float wr = cos_[k * step];
          const float wi = inverse ? -sin_[k * step] : sin_[k * step];
          const int a = i + k;
          const int b = a + half;
          const float tr = re[b] * wr - im[b] * wi;
          const float ti = re[b] * wi + im[b] * wr;
          re[b] = re[a] - tr;
          im[b] = im[a] - ti;
          re[a] += tr;
          im[a] += ti;
        }
      }
    }
    if (inverse) {
      const float s = 1.0f / static_cast<float>(size_);
      for (int i = 0; i < size_; ++i) {
        re[i] *= s;
        im[i] *= s;
      }
    }
  }

 private:
  int size_ = 0;
  std::vector<float> cos_, sin_;
};

/**
 * One cabinet impulse, resampled to the engine rate and prepared for convolution.
 *
 * Loading is a two-step contract because the audio thread must never allocate: `queue`
 * copies the taps and raises a flag, and `prepareQueued` builds the partition spectra at
 * the top of the next block. Everything else is allocation free.
 */
class CabinetIr {
 public:
  static constexpr int kBlock = 128;
  static constexpr int kFft = kBlock * 2;
  static constexpr int kBins = kFft / 2 + 1;
  static constexpr int kMaxParts = 32;
  static constexpr int kMaxTaps = kBlock * kMaxParts;
  static constexpr int kMaxInputTaps = 32768;
  /** Below this the impulse is silence, not a cab. */
  static constexpr float kMinEnergy = 1.0e-9f;

  CabinetIr() {
    fft_.init(kFft);
    reset();
    for (int p = 0; p < kMaxParts; ++p) {
      partRe_[p].assign(kBins, 0.0f);
      partIm_[p].assign(kBins, 0.0f);
      inRe_[p].assign(kBins, 0.0f);
      inIm_[p].assign(kBins, 0.0f);
    }
  }

  void reset() {
    std::fill(hist_, hist_ + kBlock, 0.0f);
    std::fill(pending_, pending_ + kMaxInputTaps, 0.0f);
    for (int p = 0; p < kMaxParts; ++p) {
      std::fill(inRe_[p].begin(), inRe_[p].end(), 0.0f);
      std::fill(inIm_[p].begin(), inIm_[p].end(), 0.0f);
    }
    fill_ = 0;
    read_ = 0;
    cursor_ = 0;
    parts_ = 0;
    gain_ = 1.0f;
    ready_ = false;
    pendingLen_ = 0;
    pendingRate_ = 0.0f;
    pendingFlag_ = false;
  }

  bool ready() const { return ready_; }
  int taps() const { return parts_ * kBlock; }

  /** Copies the taps for the next block; returns false when the impulse is unusable. */
  bool queue(const float* taps, int count, float sourceRate) {
    if (taps == nullptr || count < 8) return false;
    if (count > kMaxInputTaps) count = kMaxInputTaps;
    float energy = 0.0f;
    for (int i = 0; i < count; ++i) {
      const float v = taps[i];
      if (!std::isfinite(v)) return false;
      pending_[i] = v;
      energy += v * v;
    }
    if (energy < kMinEnergy) return false;
    pendingLen_ = count;
    pendingRate_ = sourceRate;
    pendingFlag_ = true;
    return true;
  }

  void clear() {
    pendingFlag_ = false;
    pendingLen_ = 0;
    ready_ = false;
    parts_ = 0;
    gain_ = 1.0f;
    fill_ = 0;
    read_ = 0;
    cursor_ = 0;
    std::fill(hist_, hist_ + kBlock, 0.0f);
    std::fill(delay_, delay_ + kBlock, 0.0f);
    std::fill(in_, in_ + kBlock, 0.0f);
    for (int p = 0; p < kMaxParts; ++p) {
      std::fill(inRe_[p].begin(), inRe_[p].end(), 0.0f);
      std::fill(inIm_[p].begin(), inIm_[p].end(), 0.0f);
    }
  }

  bool pending() const { return pendingFlag_; }

  /** Builds the partition spectra. Called from the audio thread at a block boundary. */
  bool prepareQueued(float sampleRate) {
    if (!pendingFlag_) return ready_;
    pendingFlag_ = false;
    const int inLen = pendingLen_;
    pendingLen_ = 0;
    if (inLen < 8) return ready_;
    const float sr = (std::isfinite(sampleRate) && sampleRate >= 8000.0f) ? sampleRate : 48000.0f;

    // Resample to the engine rate, then trim the leading silence so the impulse does not
    // add its own delay on top of the block latency.
    const float srcRate = (std::isfinite(pendingRate_) && pendingRate_ >= 8000.0f) ? pendingRate_ : sr;
    const float ratio = sr / srcRate;
    int outLen = static_cast<int>(std::lround(static_cast<float>(inLen) * ratio));
    if (outLen < 8) outLen = 8;
    if (outLen > kMaxTaps) outLen = kMaxTaps;
    for (int i = 0; i < outLen; ++i) {
      work_[i] = resample(pending_, inLen, static_cast<float>(i) / ratio);
    }

    int start = 0;
    for (int i = 0; i < outLen; ++i) {
      if (std::fabs(work_[i]) > 1.0e-4f) {
        start = i > 8 ? i - 8 : 0;
        break;
      }
    }
    const int len = std::min(outLen - start, kMaxTaps);
    if (len < 8) return ready_;

    // Normalised at 1 kHz: a cab IR is a filter, not a level control, so swapping one IR
    // for another must not move the patch's level. Unit energy would: a long, dark 4x12
    // carries far more energy than a close-mic'd 1x12, and the difference lands on the
    // user as a volume jump.
    float re = 0.0f;
    float im = 0.0f;
    for (int i = 0; i < len; ++i) {
      const float w = 2.0f * kPi * 1000.0f * static_cast<float>(i) / sr;
      re += work_[start + i] * std::cos(w);
      im -= work_[start + i] * std::sin(w);
    }
    const float mag = std::sqrt(re * re + im * im);
    gain_ = mag > 1.0e-5f ? clampf(1.0f / mag, 0.02f, 50.0f) : 1.0f;

    parts_ = (len + kBlock - 1) / kBlock;
    if (parts_ < 1) parts_ = 1;
    if (parts_ > kMaxParts) parts_ = kMaxParts;

    for (int p = 0; p < kMaxParts; ++p) {
      std::fill(partRe_[p].begin(), partRe_[p].end(), 0.0f);
      std::fill(partIm_[p].begin(), partIm_[p].end(), 0.0f);
      std::fill(inRe_[p].begin(), inRe_[p].end(), 0.0f);
      std::fill(inIm_[p].begin(), inIm_[p].end(), 0.0f);
    }
    for (int p = 0; p < parts_; ++p) {
      float re[kFft];
      float im[kFft];
      std::fill(re, re + kFft, 0.0f);
      std::fill(im, im + kFft, 0.0f);
      for (int i = 0; i < kBlock; ++i) {
        const int src = start + p * kBlock + i;
        re[i] = src < len ? work_[src] * gain_ : 0.0f;
      }
      fft_.run(re, im, false);
      std::copy(re, re + kBins, partRe_[p].begin());
      std::copy(im, im + kBins, partIm_[p].begin());
    }
    fill_ = 0;
    read_ = 0;
    cursor_ = 0;
    std::fill(hist_, hist_ + kBlock, 0.0f);
    std::fill(delay_, delay_ + kBlock, 0.0f);
    std::fill(in_, in_ + kBlock, 0.0f);
    ready_ = true;
    return true;
  }

  /**
   * Convolves one block in place. `mix` blends the dry block back in, so the block's own
   * MIX knob works whether the cab is the analog model or an IR. The block is emitted one
   * kBlock behind the input: overlap-save can only produce a block once all of it has
   * arrived, and the delay ring is what turns that into a fixed, documented latency.
   */
  void process(float* b, int n, float mix) {
    if (!ready_ || parts_ == 0) return;
    const float wet = clampf(mix, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      const float y = delay_[read_];
      in_[fill_] = dry;
      ++fill_;
      ++read_;
      if (fill_ >= kBlock) {
        convolveBlock();
        for (int k = 0; k < kBlock; ++k) delay_[k] = out_[k];
        fill_ = 0;
        read_ = 0;
      }
      b[i] = dry * (1.0f - wet) + y * wet;
    }
  }

 private:
  void convolveBlock() {
    // Overlap-save: frame = previous block + current block.
    float re[kFft];
    float im[kFft];
    for (int i = 0; i < kBlock; ++i) {
      re[i] = hist_[i];
      im[i] = 0.0f;
    }
    for (int i = 0; i < kBlock; ++i) {
      re[kBlock + i] = in_[i];
      im[kBlock + i] = 0.0f;
    }
    fft_.run(re, im, false);

    // Frequency-domain delay line: shift the input spectra one partition back.
    for (int p = parts_ - 1; p > 0; --p) {
      std::copy(inRe_[p - 1].begin(), inRe_[p - 1].end(), inRe_[p].begin());
      std::copy(inIm_[p - 1].begin(), inIm_[p - 1].end(), inIm_[p].begin());
    }
    std::copy(re, re + kBins, inRe_[0].begin());
    std::copy(im, im + kBins, inIm_[0].begin());

    float accRe[kFft];
    float accIm[kFft];
    std::fill(accRe, accRe + kFft, 0.0f);
    std::fill(accIm, accIm + kFft, 0.0f);
    for (int p = 0; p < parts_; ++p) {
      for (int k = 0; k < kBins; ++k) {
        const float ar = inRe_[p][k];
        const float ai = inIm_[p][k];
        const float hr = partRe_[p][k];
        const float hi = partIm_[p][k];
        accRe[k] += ar * hr - ai * hi;
        accIm[k] += ar * hi + ai * hr;
      }
    }
    // The upper half is the conjugate of the lower one; mirror it so the inverse is real.
    for (int k = 1; k < kFft / 2; ++k) {
      accRe[kFft - k] = accRe[k];
      accIm[kFft - k] = -accIm[k];
    }
    accIm[0] = 0.0f;
    accIm[kFft / 2] = 0.0f;
    fft_.run(accRe, accIm, true);

    for (int i = 0; i < kBlock; ++i) hist_[i] = in_[i];
    for (int i = 0; i < kBlock; ++i) out_[i] = flushDenorm(accRe[kBlock + i]);
    ++cursor_;
  }

  /** Catmull-Rom read of the source impulse at a fractional index. */
  float resample(const float* src, int len, float pos) const {
    if (pos <= 0.0f) return src[0];
    if (pos >= static_cast<float>(len - 1)) return src[len - 1];
    const int i = static_cast<int>(pos);
    const float t = pos - static_cast<float>(i);
    const float y0 = src[i > 0 ? i - 1 : 0];
    const float y1 = src[i];
    const float y2 = src[i + 1];
    const float y3 = src[i + 2 < len ? i + 2 : len - 1];
    const float a = -0.5f * y0 + 1.5f * y1 - 1.5f * y2 + 0.5f * y3;
    const float b = y0 - 2.5f * y1 + 2.0f * y2 - 0.5f * y3;
    const float c = -0.5f * y0 + 0.5f * y2;
    return ((a * t + b) * t + c) * t + y1;
  }

  IrFft fft_;
  std::vector<float> partRe_[kMaxParts];
  std::vector<float> partIm_[kMaxParts];
  std::vector<float> inRe_[kMaxParts];
  std::vector<float> inIm_[kMaxParts];
  float hist_[kBlock] = {0.0f};
  float in_[kBlock] = {0.0f};
  float out_[kBlock] = {0.0f};
  float delay_[kBlock] = {0.0f};
  float pending_[kMaxInputTaps] = {0.0f};
  float work_[kMaxTaps] = {0.0f};
  int fill_ = 0;
  int read_ = 0;
  int cursor_ = 0;
  int parts_ = 0;
  int pendingLen_ = 0;
  float pendingRate_ = 0.0f;
  float gain_ = 1.0f;
  bool ready_ = false;
  bool pendingFlag_ = false;
};

}  // namespace am
