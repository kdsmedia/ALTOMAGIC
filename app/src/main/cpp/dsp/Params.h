// Parameter storage shared between the UI thread (JNI writes) and the audio thread.
#pragma once

#include <atomic>

namespace am {

enum ModuleIndex : int {
  kGate = 0,
  kComp = 1,
  kDrive = 2,
  kAmp = 3,
  kMod = 4,
  kDelay = 5,
  kReverb = 6,
  kWah = 7,
  kGlobal = 8,
  kModuleCount = 9
};

enum TypeIndex : int { kTypeDrive = 0, kTypeAmp = 1, kTypeMod = 2, kTypeDelay = 3, kTypeReverb = 4 };

// Values are normalised 0..100 exactly like the panel knobs.
enum ParamId : int {
  GateThreshold = 0,
  GateDecay,
  GateSens,
  CompThreshold,
  CompRatio,
  CompAttack,
  CompRelease,
  CompLevel,
  DriveGain,
  DriveBass,
  DriveMiddle,
  DriveTreble,
  DrivePresence,
  DriveVolume,
  AmpDrive,
  AmpBass,
  AmpMid,
  AmpTreble,
  AmpMaster,
  AmpSag,
  AmpBias,
  ModSpeed,
  ModDepth,
  ModWidth,
  ModRegen,
  ModMix,
  DelayTime,
  DelayFeedback,
  DelayTone,
  DelayMod,
  DelayMix,
  ReverbDecay,
  ReverbPreDelay,
  ReverbTone,
  ReverbMix,
  WahSens,
  WahAttack,
  WahDecay,
  WahFreq,
  WahReso,
  InputTrim,
  MasterVol,
  MixBlend,
  PhoneVol,
  SendReturn,
  ParamCount
};

struct ParamStore {
  std::atomic<float> value[ParamCount];
  std::atomic<bool> enabled[kModuleCount];
  std::atomic<int> type[5];
  std::atomic<float> tempo{96.0f};
  std::atomic<bool> muted{false};
  std::atomic<bool> humNotch{true};
  std::atomic<bool> crosstalk{false};
  std::atomic<bool> demoSource{false};
  std::atomic<bool> tunerActive{false};
  std::atomic<float> humFreq{50.0f};

  ParamStore() {
    static const float kDefaults[ParamCount] = {
        -55.0f, 120.0f, 55.0f,                                  // gate
        -24.0f, 4.0f, 8.0f, 180.0f, 50.0f,                      // comp
        45.0f, 50.0f, 52.0f, 55.0f, 40.0f, 60.0f,               // drive
        48.0f, 50.0f, 50.0f, 55.0f, 62.0f, 35.0f, 50.0f,        // amp
        0.8f, 55.0f, 60.0f, 30.0f, 45.0f,                       // mod
        380.0f, 38.0f, 55.0f, 20.0f, 32.0f,                     // delay
        2.6f, 24.0f, 55.0f, 28.0f,                              // reverb
        55.0f, 12.0f, 220.0f, 600.0f, 4.5f,                     // wah
        0.0f, 72.0f, 100.0f, 60.0f, 50.0f,                      // global
    };
    for (int i = 0; i < ParamCount; ++i) value[i].store(kDefaults[i]);
    for (int i = 0; i < kModuleCount; ++i) enabled[i].store(false);
    for (int i = 0; i < 5; ++i) type[i].store(0);
  }

  inline float get(int id) const { return value[id].load(std::memory_order_relaxed); }
  inline bool isOn(int module) const { return enabled[module].load(std::memory_order_relaxed); }
  inline int getType(int slot) const { return type[slot].load(std::memory_order_relaxed); }
};

}  // namespace am
