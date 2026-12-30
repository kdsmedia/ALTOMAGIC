// The four modules the 30-module spec lists on top of the original board:
// ring modulator (RM-3), bitcrusher (BC-4), seven-band graphic EQ (EQ-7) and the
// output maximizer (LM-1).
#pragma once

#include "Common.h"

namespace am {

/**
 * Ring modulator: multiplies the guitar by an audio-rate carrier.
 *
 * The carrier phase is free-running, so a note changes timbre without the pedal
 * needing pitch tracking; the wet path is lowpassed so a 4 kHz carrier at full mix
 * does not leave the aliased grit that makes ring mods unlistenable in a chain.
 */
class RingMod {
 public:
  enum Wave { kSine = 0, kTriangle = 1, kSquare = 2 };

  void prepare(float sr) {
    sr_ = sr;
    phase_ = 0.0f;
    reset();
    updateTone(55.0f);
  }

  void reset() {
    tone_.reset();
    reso_.reset();
  }

  void updateTone(float toneNorm) {
    const float hz = 400.0f * std::pow(30.0f, clampf(toneNorm, 0.0f, 1.0f));
    tone_.setLowpass(sr_, clampf(hz, 400.0f, 12000.0f), 0.7f);
  }

  void process(float* b, int n, int wave, float freqHz, float mixNorm, float rateHz,
               float depthNorm, float intensityNorm, float resoNorm) {
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // RATE and DEPTH move the carrier itself, which is what turns the static ring mod
    // into a siren; INTENSITY drives the multiplier harder and RESONANCE rings the
    // carrier's own band, so the metallic tone has a pitch instead of a hiss.
    const float base = clampf(freqHz, 20.0f, 4000.0f);
    const float depth = clampf(depthNorm, 0.0f, 1.0f);
    const float intensity = 1.0f + clampf(intensityNorm, 0.0f, 1.0f) * 1.6f;
    const float reso = clampf(resoNorm, 0.0f, 1.0f);
    lfo_.setRate(clampf(rateHz, 0.1f, 20.0f), sr_);
    reso_.setPeaking(sr_, base, 2.4f, reso * 10.0f);

    for (int i = 0; i < n; ++i) {
      const float sweep = std::pow(2.0f, lfo_.next() * depth * 2.0f);
      const float inc = clampf(base * sweep, 20.0f, 6000.0f) / sr_;
      phase_ += inc;
      if (phase_ >= 1.0f) phase_ -= 1.0f;
      float carrier;
      switch (wave) {
        case kTriangle:
          carrier = 4.0f * std::fabs(phase_ - 0.5f) - 1.0f;
          break;
        case kSquare:
          carrier = phase_ < 0.5f ? 1.0f : -1.0f;
          break;
        default:
          carrier = std::sin(2.0f * kPi * phase_);
          break;
      }
      const float dry = b[i];
      // Multiplying by a carrier halves the energy of a two-tone product; without the
      // make-up the ring mod always sounded like a volume drop.
      const float wet = reso_.process(tone_.process(dry * carrier * intensity)) * 2.1f;
      b[i] = dry * (1.0f - mix) + wet * mix;
    }
  }

 private:
  float sr_ = 48000.0f;
  float phase_ = 0.0f;
  Biquad tone_;
  Biquad reso_;
  Lfo lfo_;
};

/**
 * Bitcrusher: quantises the amplitude and holds samples, with the telephone mode
 * band-limiting the result so the lo-fi colour is a choice instead of a hiss.
 */
class Bitcrush {
 public:
  enum Type { kRetro = 0, kCrush = 1, kTelephone = 2 };

  void prepare(float sr) {
    sr_ = sr;
    reset();
    updateFilter(kRetro, 50.0f);
  }

  void reset() {
    held_ = 0.0f;
    counter_ = 0;
    lp_.reset();
    hp_.reset();
  }

  void updateFilter(int type, float filterNorm) {
    if (type == kTelephone) {
      hp_.setHighpass(sr_, 320.0f, 0.707f);
      lp_.setLowpass(sr_, 3200.0f, 0.707f);
    } else {
      hp_.setHighpass(sr_, 20.0f, 0.707f);
      const float hz = 800.0f * std::pow(16.0f, clampf(filterNorm, 0.0f, 1.0f));
      lp_.setLowpass(sr_, clampf(hz, 800.0f, 12000.0f), 0.707f);
    }
  }

  void process(float* b, int n, int type, float bitsNorm, float rateNorm, float mixNorm) {
    const float mix = clampf(mixNorm, 0.0f, 1.0f);
    // 2 bits is the crushed end; 16 bits is "just a sampler".
    const float bits = 2.0f + clampf(bitsNorm, 0.0f, 1.0f) * 14.0f;
    const float steps = std::pow(2.0f, bits - 1.0f);
    const int hold = 1 + static_cast<int>(clampf(rateNorm, 0.0f, 1.0f) * 47.0f);
    const float bite = type == kCrush ? 1.35f : 1.0f;

    for (int i = 0; i < n; ++i) {
      const float dry = b[i];
      if (counter_ <= 0) {
        counter_ = hold;
        const float shaped = clampf(dry * bite, -1.5f, 1.5f);
        held_ = std::round(shaped * steps) / steps;
      }
      --counter_;
      float wet = hp_.process(held_);
      wet = lp_.process(wet);
      // Quantising to a few bits throws away level as well as detail.
      b[i] = dry * (1.0f - mix) + wet * mix * 1.35f;
    }
  }

 private:
  float sr_ = 48000.0f;
  float held_ = 0.0f;
  int counter_ = 0;
  Biquad lp_, hp_;
};

/**
 * Seven-band graphic EQ: the fixed bands the spec names (63, 160, 400 Hz, 1, 2.5,
 * 6.3 and 12 kHz), each a peaking filter except the two ends, which are shelves so
 * the extremes actually move air instead of ringing.
 */
class GraphicEq {
 public:
  void prepare(float sr) {
    sr_ = sr;
    reset();
    update(50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 50.0f);
  }

  void reset() {
    for (int i = 0; i < kBands; ++i) band_[i].reset();
  }

  void update(float b63, float b160, float b400, float b1k, float b2k5, float b6k3, float b12k) {
    const float bands[kBands] = {b63, b160, b400, b1k, b2k5, b6k3, b12k};
    for (int i = 0; i < kBands; ++i) {
      const float gain = (bands[i] - 50.0f) * 0.30f;
      if (i == 0) {
        band_[i].setLowShelf(sr_, kFreqs[i], gain);
      } else if (i == kBands - 1) {
        band_[i].setHighShelf(sr_, kFreqs[i], gain);
      } else {
        band_[i].setPeaking(sr_, kFreqs[i], 1.2f, gain);
      }
    }
  }

  void process(float* b, int n, float levelNorm) {
    // Unity at 50 %, the same convention the other level pots use, so an EQ in the
    // chain can be made louder or quieter without touching the mix.
    const float level = 0.5f + clampf(levelNorm, 0.0f, 1.0f);
    for (int i = 0; i < n; ++i) {
      float y = b[i];
      for (int k = 0; k < kBands; ++k) y = band_[k].process(y);
      b[i] = y * level;
    }
  }

 private:
  static constexpr int kBands = 7;
  static constexpr float kFreqs[kBands] = {63.0f, 160.0f, 400.0f, 1000.0f, 2500.0f, 6300.0f, 12000.0f};

  float sr_ = 48000.0f;
  Biquad band_[kBands];
};

/**
 * Output maximizer (LM-1).
 *
 * A linked-stereo peak limiter with a soft knee, sitting on the last stage of the
 * chain: it lifts a quiet patch towards the ceiling instead of asking the safety
 * clipper to shave the peaks. Release is a one-pole on the gain, so a decaying
 * chord breathes back up instead of pumping.
 */
class Maximizer {
 public:
  enum Type { kSoft = 0, kTape = 1, kBrickwall = 2 };

  void prepare(float sr) {
    sr_ = sr;
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  void reset() {
    env_ = 0.0f;
    gain_ = 1.0f;
  }

  /** Block-in-place on a linked stereo pair; returns nothing, writes both buffers. */
  void process(float* l, float* r, int n, int type, float threshDb, float ceilingDb,
               float releaseMs, float gainDb) {
    const float ceiling = dbToLin(clampf(ceilingDb, -12.0f, 0.0f));
    const float thresh = dbToLin(clampf(threshDb, -24.0f, 0.0f));
    const float drive = dbToLin(clampf(gainDb, -12.0f, 24.0f));
    const float rel = std::exp(-1.0f / (std::max(5.0f, releaseMs) * 0.001f * sr_));
    const float atk = std::exp(-1.0f / (0.0015f * sr_));
    const float knee = std::max(0.02f, ceiling - thresh);

    for (int i = 0; i < n; ++i) {
      const float peak = std::max(std::fabs(l[i]), std::fabs(r[i])) * drive;
      env_ = peak > env_ ? atk * env_ + (1.0f - atk) * peak : rel * env_ + (1.0f - rel) * peak;
      float target = 1.0f;
      if (env_ > thresh) {
        // Between threshold and ceiling the output rises on a soft curve instead of
        // stopping dead at the threshold (that is a compressor, not a maximizer):
        // level walks from thresh up to thresh + knee = ceiling.
        const float over = (env_ - thresh) / knee;
        const float level = thresh + knee * std::tanh(over);
        target = (type == kBrickwall ? ceiling : level) / env_;
      }
      // Attack is instantaneous (a peak must not slip through), release is smooth.
      gain_ = target < gain_ ? target : rel * gain_ + (1.0f - rel) * target;
      float gl = l[i] * drive * gain_;
      float gr = r[i] * drive * gain_;
      if (type == kTape) {
        gl = std::tanh(gl / ceiling) * ceiling;
        gr = std::tanh(gr / ceiling) * ceiling;
      } else {
        gl = clampf(gl, -ceiling, ceiling);
        gr = clampf(gr, -ceiling, ceiling);
      }
      l[i] = flushDenorm(gl);
      r[i] = flushDenorm(gr);
    }
  }

  float gainReductionDb() const { return linToDb(std::max(gain_, 1.0e-4f)); }

 private:
  float sr_ = 48000.0f;
  float env_ = 0.0f, gain_ = 1.0f;
};

}  // namespace am
