// Stereo time-domain effects: modulation (chorus/flanger/phaser/tremolo),
// delay with trails and a Freeverb-style reverb with pre-delay and tone.
#pragma once

#include <cmath>

#include "Common.h"

namespace am {

class DelayLine {
 public:
  void prepare(float sampleRate, float maxSeconds) {
    // A stream that reports 0 Hz would make every coefficient below NaN, so the rate is
    // sanitised here once and never trusted again.
    if (!std::isfinite(sampleRate) || sampleRate < 8000.0f) sampleRate = 48000.0f;
    if (!std::isfinite(maxSeconds) || maxSeconds <= 0.0f) maxSeconds = 1.0f;
    size_ = static_cast<int>(sampleRate * maxSeconds) + 4;
    if (size_ < 8) size_ = 8;
    buffer_.assign(static_cast<size_t>(size_), 0.0f);
    write_ = 0;
    sr_ = sampleRate;
  }
  void clear() { std::fill(buffer_.begin(), buffer_.end(), 0.0f); }
  inline void write(float x) {
    buffer_[write_] = x;
    if (++write_ >= size_) write_ = 0;
  }
  inline float readInterp(float delaySamples) const {
    // A NaN delay used to cast to an arbitrary int and read outside the buffer, which is
    // exactly the SIGSEGV seen from the Oboe callback. Every guard here is load bearing.
    if (size_ < 4) return 0.0f;
    if (!std::isfinite(delaySamples)) return 0.0f;
    const float d = clampf(delaySamples, 1.0f, static_cast<float>(size_ - 2));
    float pos = static_cast<float>(write_) - d;
    while (pos < 0.0f) pos += static_cast<float>(size_);
    if (!(pos >= 0.0f) || pos >= static_cast<float>(size_)) pos = 0.0f;
    int i0 = static_cast<int>(pos);
    if (i0 < 0) i0 = 0;
    if (i0 >= size_) i0 = size_ - 1;
    const float frac = pos - static_cast<float>(i0);
    const int i1 = i0 + 1 >= size_ ? 0 : i0 + 1;
    return buffer_[i0] * (1.0f - frac) + buffer_[i1] * frac;
  }
  int size() const { return size_; }
  float sampleRate() const { return sr_; }

 private:
  std::vector<float> buffer_;
  int size_ = 0, write_ = 0;
  float sr_ = 48000.0f;
};

class Delay {
 public:
  // PING PONG flips every repeat to the other side, REVERSE reads the line backwards.
  enum Type { kDigital = 0, kAnalog = 1, kTape = 2, kPingPong = 3, kReverse = 4 };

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
    smoothedSamples_ = -1.0f;
  }

  void process(float* inL, float* inR, int n, int type, float timeMs, float feedbackNorm,
               float toneNorm, float modNorm, SmoothedValue& mixRamp, float* outL, float* outR) {
    const float delayMs = clampf(timeMs, 10.0f, 2000.0f);
    // 0.85 is the most a delay can repeat before the last echoes outlive the phrase
    // and the next preset inherits them ("berekor").
    const bool pingPong = type == kPingPong;
    const bool reverse = type == kReverse;
    const float feedback = clampf(feedbackNorm, 0.0f, 1.0f) * (pingPong ? 0.9f : 0.85f);
    const float toneHz = 800.0f + toneNorm * 9000.0f;
    lpL_.setCutoff(sr_, type == kDigital ? 16000.0f : toneHz);
    lpR_.setCutoff(sr_, type == kDigital ? 16000.0f : toneHz);
    const float wowDepth = (type == kTape ? 0.0022f : 0.0006f) * modNorm;
    const float wowInc = 0.7f / sr_;
    // TIME is a knob, so the read pointer has to glide: stepping it straight to the
    // new distance cut the waveform and clicked on every turn.
    const float targetSamples = delayMs * 0.001f * sr_;
    if (smoothedSamples_ < 0.0f) smoothedSamples_ = targetSamples;
    const float glide = 1.0f - std::exp(-1.0f / (0.080f * sr_));

    for (int i = 0; i < n; ++i) {
      smoothedSamples_ += glide * (targetSamples - smoothedSamples_);
      wowPhase_ += wowInc;
      if (wowPhase_ >= 1.0f) wowPhase_ -= 1.0f;
      const float wow = std::sin(2.0f * kPi * wowPhase_) * wowDepth;

      const float dL = smoothedSamples_ * (1.0f + wow);
      const float dR = smoothedSamples_ * (1.0f - wow * 0.6f);

      // REVERSE reads the same line from the far end, so the tap runs backwards and the
      // repeats play the note in mirror image instead of repeating it.
      const float rL = reverse ? clampf(lineL_.size() - 2.0f - dL, 1.0f, lineL_.size() - 3.0f) : dL;
      const float rR = reverse ? clampf(lineR_.size() - 2.0f - dR, 1.0f, lineR_.size() - 3.0f) : dR;
      float wetL = lineL_.readInterp(rL);
      float wetR = lineR_.readInterp(rR);

      if (type != kDigital) {
        wetL = lpL_.lp(wetL);
        wetR = lpR_.lp(wetR);
        if (type == kAnalog) {
          wetL = std::tanh(wetL * 1.4f) * 0.8f;
          wetR = std::tanh(wetR * 1.4f) * 0.8f;
        }
      }

      // PING PONG sends the whole repeat to the other channel; the other characters only
      // leak a little across, which is what keeps them centred.
      const float crossL = pingPong ? wetR : wetL;
      const float crossR = pingPong ? wetL : wetR;
      lineL_.write(inL[i] + crossL * feedback);
      lineR_.write(inR[i] + crossR * feedback);

      const float mix = mixRamp.next();
      // 1.22 on the tap: the old level put every repeat 4 dB under the dry note, which
      // read as a delay that "did nothing" unless the MIX was past half.
      if (pingPong) {
        // Hard pan: the first repeat answers on the right, the second on the left.
        outL[i] = inL[i] + wetL * mix * 0.9f + wetR * mix * 0.35f;
        outR[i] = inR[i] + wetR * mix * 0.9f + wetL * mix * 0.35f;
      } else {
        outL[i] = inL[i] + wetL * mix * 1.22f;
        outR[i] = inR[i] + wetR * mix * 1.22f;
      }
    }
  }

 private:
  float sr_ = 48000.0f;
  DelayLine lineL_, lineR_;
  OnePole lpL_, lpR_;
  float wowPhase_ = 0.0f;
  float smoothedSamples_ = -1.0f;
};

class Reverb {
 public:
  // ROOM is the small, dense, dark box: short decay, more damping, early reflection.
  enum Type { kHall = 0, kSpring = 1, kPlate = 2, kShimmer = 3, kRoom = 4 };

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
               float toneNorm, SmoothedValue& mixRamp, float* outL, float* outR) {
    const float decayNorm = clampf(std::log(std::max(0.05f, decaySeconds) / 0.3f) / std::log(40.0f),
                                   0.0f, 1.0f);
    const bool room = type == kRoom;
    // A room is not a hall with a shorter knob: it decays faster, damps harder and shows
    // its first reflection, so the type scales the feedback and the damping too.
    const float feedback = clampf((0.62f + decayNorm * 0.30f) * (room ? 0.84f : 1.0f), 0.3f, 0.92f);
    const float damp = clampf(0.65f - decayNorm * 0.35f + (type == kSpring ? 0.2f : 0.0f) +
                                  (room ? 0.18f : 0.0f), 0.05f, 0.9f);
    const float preSamples = clampf(preDelayMs, 0.0f, 200.0f) * 0.001f * sr_;
    const float toneHz = 900.0f + toneNorm * 9000.0f;
    toneL_.setCutoff(sr_, toneHz);
    toneR_.setCutoff(sr_, toneHz);
    const float shimmer = type == kShimmer ? 0.35f : 0.0f;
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

      if (room) {
        // One early reflection at 13 ms on the left and 17 ms on the right gives the box
        // its walls; without it the tail reads as a hall again.
        accL += preDelay_.readInterp(preSamples + 0.013f * sr_) * 0.35f;
        accR += preDelay_.readInterp(preSamples + 0.017f * sr_) * 0.35f;
      }
      if (shimmer > 0.0f) {
        const float mod = lfo_.next() * shimmer * 0.004f;
        accL += preDelay_.readInterp(preSamples + mod * sr_ + 30.0f) * shimmer;
        accR += preDelay_.readInterp(preSamples - mod * sr_ + 46.0f) * shimmer;
      }

      const float wetL = toneL_.lp(accL) * 0.33f;
      const float wetR = toneR_.lp(accR) * 0.33f;

      const float mix = mixRamp.next();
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
