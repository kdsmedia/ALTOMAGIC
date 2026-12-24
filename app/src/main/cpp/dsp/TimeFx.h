// Stereo time-domain effects: modulation (chorus/flanger/phaser/tremolo),
// delay with trails and a Freeverb-style reverb with pre-delay and tone.
#pragma once

#include "Common.h"

namespace am {

class DelayLine {
 public:
  void prepare(float sampleRate, float maxSeconds) {
    size_ = static_cast<int>(sampleRate * maxSeconds) + 4;
    buffer_.assign(size_, 0.0f);
    write_ = 0;
    sr_ = sampleRate;
  }
  void clear() { std::fill(buffer_.begin(), buffer_.end(), 0.0f); }
  inline void write(float x) {
    buffer_[write_] = x;
    if (++write_ >= size_) write_ = 0;
  }
  inline float readInterp(float delaySamples) const {
    float d = clampf(delaySamples, 1.0f, static_cast<float>(size_ - 2));
    float pos = static_cast<float>(write_) - d;
    while (pos < 0.0f) pos += size_;
    const int i0 = static_cast<int>(pos);
    const float frac = pos - static_cast<float>(i0);
    const int i1 = (i0 + 1) % size_;
    return buffer_[i0] * (1.0f - frac) + buffer_[i1] * frac;
  }
  int size() const { return size_; }
  float sampleRate() const { return sr_; }

 private:
  std::vector<float> buffer_;
  int size_ = 0, write_ = 0;
  float sr_ = 48000.0f;
};

class Modulation {
 public:
  enum Type { kChorus = 0, kFlanger = 1, kPhaser = 2, kTremolo = 3 };

  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 0.12f);
    lineR_.prepare(sr, 0.12f);
    lfoL_.setPhase(0.0f);
    lfoR_.setPhase(0.25f);
    reset();
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
    for (int i = 0; i < 4; ++i) {
      apL_[i].reset();
      apR_[i].reset();
    }
    phL_ = 0.0f;
    phR_ = 0.0f;
  }

  void process(float* in, int n, int type, float speedHz, float depthNorm, float widthNorm,
               float regenNorm, float mixNorm, float* outL, float* outR) {
    const float speed = clampf(speedHz, 0.02f, 12.0f);
    lfoL_.setRate(speed, sr_);
    lfoR_.setRate(speed, sr_);

    const float depth = 0.0015f + depthNorm * 0.008f;   // 1.5 ms .. 9.5 ms
    const float baseDelay = type == kFlanger ? 0.0012f : 0.012f;
    const float feedback = type == kFlanger ? regenNorm * 0.85f : regenNorm * 0.45f;
    const float mix = mixNorm;
    const float spread = 0.15f + widthNorm * 0.85f;

    for (int i = 0; i < n; ++i) {
      const float x = in[i];
      float wetL, wetR;

      if (type == kPhaser) {
        const float modL = 400.0f + 1400.0f * (0.5f + 0.5f * lfoL_.next()) * (0.3f + depthNorm);
        const float modR = 400.0f + 1400.0f * (0.5f + 0.5f * lfoR_.next()) * (0.3f + depthNorm);
        if ((i & 7) == 0) {
          for (int s = 0; s < 4; ++s) {
            apL_[s].setBandpass(sr_, modL * (1.0f + s * 0.35f), 1.2f);
            apR_[s].setBandpass(sr_, modR * (1.0f + s * 0.35f), 1.2f);
          }
        }
        float yL = x, yR = x;
        for (int s = 0; s < 4; ++s) {
          yL = apL_[s].process(yL);
          yR = apR_[s].process(yR);
        }
        phL_ = yL + feedback * phL_;
        phR_ = yR + feedback * phR_;
        wetL = phL_ * 0.6f;
        wetR = phR_ * 0.6f;
      } else if (type == kTremolo) {
        const float mL = 0.5f + 0.5f * lfoL_.next();
        const float mR = 0.5f + 0.5f * lfoR_.next();
        const float depthT = depthNorm;
        wetL = x * (1.0f - depthT + depthT * mL);
        wetR = x * (1.0f - depthT + depthT * mR);
        outL[i] = wetL;
        outR[i] = wetR;
        continue;
      } else {
        const float modL = (0.5f + 0.5f * lfoL_.next()) * depth;
        const float modR = (0.5f + 0.5f * lfoR_.next()) * depth * spread;
        wetL = lineL_.readInterp((baseDelay + modL) * sr_);
        wetR = lineR_.readInterp((baseDelay + modR) * sr_);
        lineL_.write(x + wetL * feedback);
        lineR_.write(x + wetR * feedback);
      }

      outL[i] = x * (1.0f - mix * 0.5f) + wetL * mix;
      outR[i] = x * (1.0f - mix * 0.5f) + wetR * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  Lfo lfoL_, lfoR_;
  Biquad apL_[4], apR_[4];
  float phL_ = 0.0f, phR_ = 0.0f;
};

class Delay {
 public:
  enum Type { kDigital = 0, kAnalog = 1, kTape = 2 };

  void prepare(float sr) {
    sr_ = sr;
    lineL_.prepare(sr, 2.2f);
    lineR_.prepare(sr, 2.2f);
    reset();
  }

  void reset() {
    lineL_.clear();
    lineR_.clear();
    lpL_.reset();
    lpR_.reset();
    wowPhase_ = 0.0f;
  }

  void process(float* inL, float* inR, int n, int type, float timeMs, float feedbackNorm,
               float toneNorm, float modNorm, float mixNorm, float* outL, float* outR) {
    const float delayMs = clampf(timeMs, 10.0f, 2000.0f);
    const float feedback = feedbackNorm * 0.92f;
    const float toneHz = 800.0f + toneNorm * 9000.0f;
    lpL_.setCutoff(sr_, type == kDigital ? 16000.0f : toneHz);
    lpR_.setCutoff(sr_, type == kDigital ? 16000.0f : toneHz);
    const float wowDepth = (type == kTape ? 0.0022f : 0.0006f) * modNorm;
    const float wowInc = 0.7f / sr_;
    const float mix = mixNorm;

    for (int i = 0; i < n; ++i) {
      wowPhase_ += wowInc;
      if (wowPhase_ >= 1.0f) wowPhase_ -= 1.0f;
      const float wow = std::sin(2.0f * kPi * wowPhase_) * wowDepth;

      const float dL = (delayMs * (1.0f + wow)) * 0.001f * sr_;
      const float dR = (delayMs * (1.0f - wow * 0.6f)) * 0.001f * sr_;

      float wetL = lineL_.readInterp(dL);
      float wetR = lineR_.readInterp(dR);

      if (type != kDigital) {
        wetL = lpL_.lp(wetL);
        wetR = lpR_.lp(wetR);
        if (type == kAnalog) {
          wetL = std::tanh(wetL * 1.4f) * 0.8f;
          wetR = std::tanh(wetR * 1.4f) * 0.8f;
        }
      }

      lineL_.write(inL[i] + wetR * feedback);
      lineR_.write(inR[i] + wetL * feedback);

      outL[i] = inL[i] + wetL * mix;
      outR[i] = inR[i] + wetR * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  OnePole lpL_, lpR_;
  float wowPhase_ = 0.0f;
};

class Reverb {
 public:
  enum Type { kHall = 0, kSpring = 1, kPlate = 2, kShimmer = 3 };

  void prepare(float sr) {
    sr_ = sr;
    static const int combTuning[8] = {1116, 1188, 1277, 1356, 1422, 1491, 1557, 1617};
    static const int allpassTuning[4] = {556, 441, 341, 225};
    const float scale = sr / 44100.0f;
    const int spread = static_cast<int>(23 * scale);

    for (int i = 0; i < 8; ++i) {
      combL_[i].prepare(static_cast<int>(combTuning[i] * scale) + 2);
      combR_[i].prepare(static_cast<int>(combTuning[i] * scale) + spread + 2);
    }
    for (int i = 0; i < 4; ++i) {
      apL_[i].prepare(static_cast<int>(allpassTuning[i] * scale) + 2);
      apR_[i].prepare(static_cast<int>(allpassTuning[i] * scale) + spread + 2);
    }
    preDelay_.prepare(sr, 0.25f);
    reset();
  }

  void reset() {
    for (int i = 0; i < 8; ++i) {
      combL_[i].clear();
      combR_[i].clear();
    }
    for (int i = 0; i < 4; ++i) {
      apL_[i].clear();
      apR_[i].clear();
    }
    preDelay_.clear();
    toneL_.reset();
    toneR_.reset();
    lfo_.setPhase(0.0f);
  }

  void process(float* inL, float* inR, int n, int type, float decaySeconds, float preDelayMs,
               float toneNorm, float mixNorm, float* outL, float* outR) {
    const float decayNorm = clampf(std::log(std::max(0.05f, decaySeconds) / 0.3f) / std::log(40.0f),
                                   0.0f, 1.0f);
    const float feedback = clampf(0.62f + decayNorm * 0.35f, 0.3f, 0.97f);
    const float damp = clampf(0.65f - decayNorm * 0.35f + (type == kSpring ? 0.2f : 0.0f), 0.05f, 0.9f);
    const float preSamples = clampf(preDelayMs, 0.0f, 200.0f) * 0.001f * sr_;
    const float toneHz = 900.0f + toneNorm * 9000.0f;
    toneL_.setCutoff(sr_, toneHz);
    toneR_.setCutoff(sr_, toneHz);
    const float shimmer = type == kShimmer ? 0.35f : 0.0f;
    const float mix = mixNorm;
    lfo_.setRate(0.35f, sr_);

    for (int i = 0; i < n; ++i) {
      float in = (inL[i] + inR[i]) * 0.5f;
      preDelay_.write(in);
      in = preDelay_.readInterp(preSamples + 1.0f);

      float accL = 0.0f, accR = 0.0f;
      for (int c = 0; c < 8; ++c) {
        accL += combL_[c].process(in, feedback, damp);
        accR += combR_[c].process(in, feedback, damp);
      }
      for (int a = 0; a < 4; ++a) {
        accL = apL_[a].process(accL);
        accR = apR_[a].process(accR);
      }

      if (shimmer > 0.0f) {
        const float mod = lfo_.next() * shimmer * 0.004f;
        accL += preDelay_.readInterp(preSamples + mod * sr_ + 30.0f) * shimmer;
        accR += preDelay_.readInterp(preSamples - mod * sr_ + 46.0f) * shimmer;
      }

      const float wetL = toneL_.lp(accL) * 0.28f;
      const float wetR = toneR_.lp(accR) * 0.28f;

      outL[i] = inL[i] + wetL * mix;
      outR[i] = inR[i] + wetR * mix;
    }
  }

 private:
  struct Comb {
    void prepare(int size) {
      buffer_.assign(static_cast<size_t>(std::max(4, size)), 0.0f);
      index_ = 0;
      store_ = 0.0f;
    }
    void clear() {
      std::fill(buffer_.begin(), buffer_.end(), 0.0f);
      store_ = 0.0f;
    }
    inline float process(float in, float feedback, float damp) {
      const float out = buffer_[index_];
      store_ = out * (1.0f - damp) + store_ * damp;
      buffer_[index_] = in + store_ * feedback;
      if (++index_ >= static_cast<int>(buffer_.size())) index_ = 0;
      return out;
    }
    std::vector<float> buffer_;
    int index_ = 0;
    float store_ = 0.0f;
  };

  struct Allpass {
    void prepare(int size) {
      buffer_.assign(static_cast<size_t>(std::max(4, size)), 0.0f);
      index_ = 0;
    }
    void clear() {
      std::fill(buffer_.begin(), buffer_.end(), 0.0f);
    }
    inline float process(float in) {
      const float bufOut = buffer_[index_];
      const float out = -in + bufOut;
      buffer_[index_] = in + bufOut * 0.5f;
      if (++index_ >= static_cast<int>(buffer_.size())) index_ = 0;
      return out;
    }
    std::vector<float> buffer_;
    int index_ = 0;
  };

  float sr_ = 48000.0f;
  Comb combL_[8], combR_[8];
  Allpass apL_[4], apR_[4];
  DelayLine preDelay_;
  OnePole toneL_, toneR_;
  Lfo lfo_;
};

}  // namespace am
