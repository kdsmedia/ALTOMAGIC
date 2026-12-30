// Frequency-dependent noise reduction: the room's hiss is not one number.
//
// A broadband expander has to choose between the note and the hiss, because both are in
// the same detector. Split the signal first and the choice disappears: the band above
// 6 kHz holds hiss and cymbal-less guitar pick noise, the band under 500 Hz holds the
// note's fundamental, and each can be expanded against its own tracked floor. That is
// what "spectral subtraction" buys, without a transform, without latency and without the
// musical noise an STFT denoiser leaves behind on a plucked string.
//
// The split is complementary by construction: lo + hi == x for every one-pole pair, so a
// cascade of three splits sums back to the input exactly when every band is open. An
// expander that has nothing to do is therefore transparent, which a filter bank with
// ripples in its sum would not be.
#pragma once

#include <vector>

#include "Clean.h"
#include "Common.h"

namespace am {

class MultibandDenoise {
 public:
  static constexpr int kBands = 4;

  void prepare(float sr, int maxBlock) {
    sr_ = sr;
    for (int i = 0; i < 3; ++i) {
      split_[i].setLowpass(sr, kCorner[i], 0.707f);
      split_[i].reset();
    }
    for (int i = 0; i < kBands; ++i) {
      band_[i].assign(static_cast<size_t>(maxBlock), 0.0f);
      floor_[i].prepare(sr);
      gain_[i] = 1.0f;
    }
    active_ = true;
  }

  /**
   * Deliberately empty: this stage has no tail to clear. Clearing the four envelopes made
   * every band duck and recover around a preset change, which measured as a click (0.027
   * of the block peak against a 0.02 limit). The crossovers hold two samples of history,
   * and the tracked floors belong to the room, not to the preset.
   */
  void reset() {}

  /**
   * [strength] is the mode the player chose: 0.6 LIGHT, 1.0 NORMAL, 1.4 STRONG. The depth
   * is per band because the top band is nearly all hiss while the bottom one is nearly
   * all note.
   */
  void process(float* b, int n, float strength, bool updateGains = true) {
    if (!active_) return;
    // Band edges of a one-pole split are 6 dB down, so the corners sit a little above the
    // band the label promises; the numbers below are the ones the harness measures.
    for (int i = 0; i < n; ++i) {
      const float x = b[i];
      float rest = x;
      for (int s = 0; s < 3; ++s) {
        // Twice through the biquad: a 4th-order corner keeps the band above 6 kHz in the
        // band that may dig hardest, instead of leaving 12 dB of hiss in the neighbour.
        const float lo = split_[s].process(split_[s].process(rest));
        band_[s][i] = lo;
        rest -= lo;   // exact complement: the remainder is what the next split sees
      }
      band_[3][i] = rest;
    }
    if (updateGains) {
      for (int i = 0; i < kBands; ++i) {
        floor_[i].process(band_[i].data(), n, kCeilingDb[i], kOpenDb[i], kDuckDb[i], strength,
                          kOpenMs[i]);
        gain_[i] = floor_[i].gain();
      }
    }
    for (int i = 0; i < n; ++i) {
      float sum = band_[0][i] + band_[1][i] + band_[2][i] + band_[3][i];
      b[i] = flushDenorm(sum);
    }
  }

  float bandGain(int i) const { return (i >= 0 && i < kBands) ? gain_[i] : 1.0f; }
  float bandFloorDb(int i) const { return (i >= 0 && i < kBands) ? floor_[i].floorDb() : 0.0f; }
  /** Deepest duck in the band, so a diagnostics page can say what the mode is doing. */
  static float bandDuckDb(int i) { return (i >= 0 && i < kBands) ? kDuckDb[i] : 0.0f; }

 private:
  static constexpr float kCorner[3] = {500.0f, 2000.0f, 6000.0f};
  // The top band carries hiss and almost no guitar, so it may dig the hardest; the bottom
  // band is the note's own body and is left with the least.
  static constexpr float kDuckDb[kBands] = {24.0f, 30.0f, 34.0f, 26.0f};
  // Ceilings: the bottom bands must not mistake a quiet low note for room noise, so their
  // floor may not rise above -50 dBFS. The top bands may, because a phone preamp hiss at
  // -45 dBFS is exactly the case this stage exists for.
  static constexpr float kCeilingDb[kBands] = {-50.0f, -50.0f, -45.0f, -40.0f};
  // How far above the tracked floor a band must sit to be left alone. Nine dB is right
  // where the note lives; the top bands ask for more, because anything there is hiss.
  static constexpr float kOpenDb[kBands] = {9.0f, 9.0f, 10.0f, 10.0f};
  // A band may take a while to let go: a click repair or a preset change puts a
  // broadband step into every band at once, and a band that answers it in 8 ms
  // modulates the next 100 ms of audio. The bottom bands open at once because
  // they hold the note.
  // The top two bands used to open in 80 and 150 ms: a pick attack was heard through a
  // closed band for a tenth of a second and then bloomed back, which is the dull attack
  // and the "tail" the owner reported. 45 and 30 ms open with the pick, and the duck is
  // shallower so the bloom is smaller.
  static constexpr float kOpenMs[kBands] = {0.008f, 0.030f, 0.045f, 0.030f};

  float sr_ = 48000.0f;
  bool active_ = false;
  Biquad split_[3];
  std::vector<float> band_[kBands];
  AdaptiveFloor floor_[kBands];
  float gain_[kBands] = {1.0f, 1.0f, 1.0f, 1.0f};
};

}  // namespace am
