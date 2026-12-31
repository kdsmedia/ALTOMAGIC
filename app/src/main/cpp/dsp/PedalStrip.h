#pragma once
// Extra knobs that bring every pedal to 12. All are neutral at zero, so old presets
// sound unchanged. Generated band list per module; -1 marks an unused slot.
#include "Common.h"
#include "Params.h"

namespace am {

constexpr int kStripSlots = 8;
static_assert(kStripSlots == 8, "ParamStore::strip is declared with eight slots");

struct StripTable {
  int band[kModuleCount][kStripSlots];
  int count[kModuleCount];
};

inline const StripTable& stripTable() {
  static const StripTable table = [] {
    StripTable t{};
    auto add = [&t](int m, std::initializer_list<int> bands) {
      for (int b : bands) t.band[m][t.count[m]++] = b;
    };
    add(kComp, {0, 1, 2, 3});
    add(kWah, {0, 1, 2, 3});
    add(kSwell, {0, 1, 2, 3, 4, 5, 6});
    add(kBooster, {0, 1, 2, 4, 6, 7});
    add(kDrive, {0, 1, 2, 7, 8});
    add(kFuzz, {0, 1});
    add(kPreamp, {0, 1, 2, 7});
    add(kCab, {0});
    add(kEq, {1});
    add(kPitch, {0, 1, 2, 3, 4, 5, 6});
    add(kHarmonist, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kChorus, {0, 1, 2, 3});
    add(kFlanger, {0, 1, 2});
    add(kPhaser, {0, 1, 2});
    add(kRingMod, {0, 1, 2, 3, 4});
    add(kTremolo, {0, 1, 2, 3});
    add(kTapeEcho, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kReverb, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kDelay, {0, 1, 2, 3, 4, 5, 6});
    // The pedals whose own console is shorter than twelve: these bands fill the rest.
    add(kSpring, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kBitcrush, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kGraphicEq, {0, 3, 4, 7});
    add(kMaximizer, {0, 1, 2, 3, 4, 5, 6, 7});
    add(kVibrato, {0, 1, 2, 3, 4, 5, 6});
    add(kRotary, {0, 1, 2, 3, 4});
    add(kAcoustic, {0, 1, 2, 3, 4});
    return t;
  }();
  return table;
}

class PedalStrip {
 public:
  void process(float* x, int n, float sr, int module, const std::atomic<float>* values) {
    const StripTable& t = stripTable();
    for (int s = 0; s < t.count[module]; ++s) {
      const float v = values[s].load(std::memory_order_relaxed);
      if (v == 0.0f) continue;
      Biquad& f = f_[s];
      switch (t.band[module][s]) {
        case 0: {
          const float g = dbToLin(v);
          for (int i = 0; i < n; ++i) x[i] *= g;
          continue;
        }
        case 1: f.setHighpass(sr, 20.0f + 3.8f * v, 0.707f); break;
        case 2: f.setLowpass(sr, 16000.0f - 140.0f * v, 0.707f); break;
        case 3: f.setLowShelf(sr, 120.0f, v); break;
        case 4: f.setPeaking(sr, 900.0f, 0.8f, v); break;
        case 5: f.setHighShelf(sr, 3500.0f, v); break;
        case 6: f.setPeaking(sr, 5000.0f, 0.9f, v); break;
        case 7: f.setHighShelf(sr, 9000.0f, v); break;
        case 8: f.setPeaking(sr, 200.0f, 0.8f, v); break;
        case 9: f.setPeaking(sr, 400.0f, 0.9f, v); break;
        default: f.setPeaking(sr, 2200.0f, 0.9f, v); break;
      }
      for (int i = 0; i < n; ++i) x[i] = f.process(x[i]);
    }
  }

 private:
  Biquad f_[kStripSlots];
};

}  // namespace am
