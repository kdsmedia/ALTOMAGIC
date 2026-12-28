// Per-pedal level check on the host: runs one module at a time with the factory
// parameter defaults over a plucked-guitar test signal and prints how loud the
// pedal is compared with the same chain with every pedal bypassed.
//
//   g++ -O2 -std=c++17 -I app/src/main/cpp tools/modulelevel.cpp -o /tmp/modulelevel
//   /tmp/modulelevel
//
// A pedal whose output is much quieter than its input cannot be fixed by the preset
// trims: those are clamped to +-6 dB, so anything past that needs gain in the DSP.
#include <cmath>
#include <cstdio>
#include <cstring>
#include <vector>

#include "dsp/Chain.h"
#include "dsp/Params.h"

namespace {

constexpr float kSr = 48000.0f;
constexpr int kBlock = 128;

// A plucked low E: twenty harmonics with a 1/n roll-off, a short pick attack and a
// natural decay, repeated so the measurement window always holds a fresh note.
std::vector<float> guitarSignal(double seconds) {
  const int total = static_cast<int>(kSr * seconds);
  const double f0 = 82.4;
  std::vector<float> out(total, 0.0f);
  const double period = 0.9;
  for (int i = 0; i < total; ++i) {
    const double t = i / kSr;
    const double phase = std::fmod(t, period);
    if (phase < 0.004) continue;
    const double env = std::exp(-phase * 2.6);
    const double pick = 1.0 - std::exp(-phase * 900.0);
    double s = 0.0;
    for (int h = 1; h <= 20; ++h) {
      s += std::sin(2.0 * M_PI * f0 * h * phase) / std::pow(static_cast<double>(h), 0.8);
    }
    out[i] = static_cast<float>(0.30 * s * env * pick * 0.35);
  }
  return out;
}

// Wet-only: every mix pot is opened, so what is measured is the pedal's own engine.
int mixParam(int module) {
  switch (module) {
    case am::kComp: return am::CompMix;
    case am::kWah: return am::WahMix;
    case am::kSwell: return am::SwellMix;
    case am::kBooster: return am::BoostMix;
    case am::kDrive: return am::DriveMix;
    case am::kDist: return am::DistMix;
    case am::kFuzz: return am::FuzzMix;
    case am::kPreamp: return am::PreampMix;
    case am::kCab: return am::CabMix;
    case am::kPitch: return am::PitchMix;
    case am::kHarmonist: return am::HarmMix;
    case am::kChorus: return am::ChorusMix;
    case am::kFlanger: return am::FlangerMix;
    case am::kPhaser: return am::PhaserMix;
    case am::kTremolo: return am::TremoloMix;
    case am::kDelay: return am::DelayMix;
    case am::kTapeEcho: return am::TapeMix;
    case am::kReverb: return am::ReverbMix;
    case am::kSpring: return am::SpringMix;
    case am::kRingMod: return am::RingMix;
    case am::kBitcrush: return am::CrushMix;
    case am::kVibrato: return am::VibMix;
    case am::kRotary: return am::RotMix;
    case am::kAcoustic: return am::AcMix;
    default: return -1;
  }
}

struct Result {
  double rms;
  double peak;
};

Result run(am::ParamStore& params, int module, const std::vector<float>& in, bool wetOnly = false) {
  am::Chain chain;
  chain.params_ = &params;
  chain.prepare(kSr, kBlock);
  for (int i = 0; i < am::kModuleCount; ++i) params.enabled[i].store(i == module);
  const int mix = mixParam(module);
  if (wetOnly && mix >= 0) params.value[mix].store(100.0f);
  std::vector<float> l(kBlock), r(kBlock);
  const int skip = static_cast<int>(kSr * (wetOnly ? 1.4 : 0.25));
  double sum = 0.0, peak = 0.0;
  long count = 0;
  for (int pos = 0; pos + kBlock <= static_cast<int>(in.size()); pos += kBlock) {
    chain.process(in.data() + pos, kBlock, l.data(), r.data());
    if (pos < skip) continue;
    for (int i = 0; i < kBlock; ++i) {
      const double m = 0.5 * (l[i] + r[i]);
      sum += m * m;
      peak = std::max(peak, std::fabs(m));
      ++count;
    }
  }
  return {std::sqrt(sum / std::max(1L, count)), peak};
}

}  // namespace

int main() {
  const auto in = guitarSignal(5.0);
  const char* names[am::kModuleCount] = {
      "gate", "comp", "wah", "swell", "booster", "drive", "dist", "fuzz", "preamp",
      "cab", "eq", "pitch", "harmonist", "chorus", "flanger", "phaser", "tremolo",
      "delay", "tapeecho", "reverb", "spring", "ringmod", "bitcrush", "graphiceq",
      "maximizer", "vibrato", "rotary", "acoustic", "global"};

  am::ParamStore baselineParams;
  const Result base = run(baselineParams, -1, in);
  const double refDb = 20.0 * std::log10(base.rms + 1e-12);
  std::printf("baseline rms %.4f (%.1f dBFS)  peak %.3f\n", base.rms, refDb, base.peak);
  std::printf("%-11s %7s %7s %7s %7s\n", "module", "dflt", "wet", "rms", "peak");

  for (int m = 0; m < am::kModuleCount; ++m) {
    if (m == am::kGate || m == am::kGlobal) continue;
    am::ParamStore params;
    const Result r = run(params, m, in);
    const double db = 20.0 * std::log10((r.rms + 1e-12) / (base.rms + 1e-12));
    am::ParamStore wetParams;
    const Result w = run(wetParams, m, in, true);
    const double wetDb = 20.0 * std::log10((w.rms + 1e-12) / (base.rms + 1e-12));
    std::printf("%-11s %+7.1f %7.1f %7.4f %7.3f%s\n", names[m], db, wetDb, r.rms, r.peak,
                std::fabs(wetDb) > 3.0 ? "   <-- wet level off" : "");
  }
  return 0;
}
