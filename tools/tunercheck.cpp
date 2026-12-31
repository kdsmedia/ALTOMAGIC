// Uji akurasi tuner: g++ -std=c++17 -O2 -Iapp/src/main/cpp tools/tunercheck.cpp
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include "dsp/Chain.h"

int main() {
  const float notes[] = {73.42f, 82.41f, 110.0f, 146.83f, 196.0f, 246.94f, 329.63f, 659.26f};
  float worst = 0.0f;
  int bad = 0;
  for (float sr : {44100.0f, 48000.0f})
    for (float base : notes)
      for (float off : {-20.0f, 0.0f, 7.0f}) {
        const float f = base * std::pow(2.0f, off / 1200.0f);
        static am::PitchDetector det;
        det.prepare(sr);
        float block[192];
        for (int b = 0; b < 200; ++b) {
          for (int i = 0; i < 192; ++i) {
            const double t = (b * 192 + i) / static_cast<double>(sr);
            // Second harmonic louder than the fundamental, like a real low string.
            block[i] = static_cast<float>(0.08 * std::sin(6.283185307 * f * t) +
                                          0.12 * std::sin(6.283185307 * 2 * f * t) +
                                          0.05 * std::sin(6.283185307 * 3 * f * t) +
                                          0.004 * (std::rand() / double(RAND_MAX) - 0.5));
          }
          det.push(block, 192);
        }
        const float c = det.frequency() > 0 ? 1200.0f * std::log2(det.frequency() / f) : 9999.0f;
        if (std::fabs(c) > worst) worst = std::fabs(c);
        if (std::fabs(c) > 3.0f) { ++bad; std::printf("meleset %.2f Hz @%.0f: %.1f cent\n", f, sr, c); }
      }
  std::printf("kasus gagal: %d, selisih terburuk: %.2f cent\n", bad, worst);
  return bad != 0;
}
