// Parameter storage shared between the UI thread (JNI writes) and the audio thread.
// Module order here must match model/Modules.kt; each module owns a contiguous
// block of ParamId values so JNI can map (module, param) -> id with kBase.
#pragma once

#include <atomic>

namespace am {

enum ModuleIndex : int {
  kGate = 0,
  kComp,
  kWah,
  kDrive,
  kDist,
  kFuzz,
  kAmp,
  kCab,
  kEq,
  kChorus,
  kFlanger,
  kPhaser,
  kTremolo,
  kPitch,
  kDelay,
  kReverb,
  kGlobal,
  kModuleCount
};

enum TypeSlot : int {
  kTypeDrive = 0,
  kTypeAmp,
  kTypeDist,
  kTypeFuzz,
  kTypeCab,
  kTypePitch,
  kTypeDelay,
  kTypeReverb,
  kTypeCount
};

// Physical units (dB, ms, Hz, %, Q) - the same numbers the LCD shows.
enum ParamId : int {
  // gate
  GateThreshold = 0, GateDecay, GateSens,
  // comp
  CompThreshold, CompRatio, CompAttack, CompRelease, CompLevel, CompMix,
  // wah
  WahSens, WahAttack, WahDecay, WahFreq, WahReso, WahMix,
  // drive
  DriveGain, DriveBass, DriveMiddle, DriveTreble, DrivePresence, DriveVolume, DriveMix,
  // dist
  DistGain, DistTone, DistBite, DistLevel, DistMix,
  // fuzz
  FuzzGain, FuzzBias, FuzzTone, FuzzLevel, FuzzMix,
  // amp
  AmpDrive, AmpBass, AmpMid, AmpTreble, AmpMaster, AmpSag, AmpBias, AmpPresence,
  // cab
  CabLowCut, CabHighCut, CabPresence, CabReso, CabMic, CabLevel, CabMix,
  // eq
  EqBass, EqLowMid, EqMid, EqHighMid, EqTreble, EqFreq, EqQ, EqLevel,
  // chorus
  ChorusRate, ChorusDepth, ChorusWidth, ChorusTone, ChorusMix,
  // flanger
  FlangerRate, FlangerDepth, FlangerFeedback, FlangerManual, FlangerMix,
  // phaser
  PhaserRate, PhaserDepth, PhaserFeedback, PhaserStages, PhaserMix,
  // tremolo
  TremoloRate, TremoloDepth, TremoloShape, TremoloStereo, TremoloMix,
  // pitch
  PitchOct1, PitchOct2, PitchDry, PitchTone, PitchMix,
  // delay
  DelayTime, DelayFeedback, DelayTone, DelayMod, DelayMix,
  // reverb
  ReverbDecay, ReverbPreDelay, ReverbTone, ReverbMix,
  // global
  InputTrim, MasterVol, MixBlend, PhoneVol, SendReturn,
  ParamCount
};

constexpr int kBase[kModuleCount] = {
    GateThreshold, CompThreshold, WahSens,     DriveGain,  DistGain, FuzzGain,
    AmpDrive,      CabLowCut,      EqBass,     ChorusRate, FlangerRate, PhaserRate,
    TremoloRate,   PitchOct1,      DelayTime,  ReverbDecay, InputTrim,
};

constexpr int kParamCount[kModuleCount] = {
    3,  // gate
    6,  // comp
    6,  // wah
    7,  // drive
    5,  // dist
    5,  // fuzz
    8,  // amp
    7,  // cab
    8,  // eq
    5,  // chorus
    5,  // flanger
    5,  // phaser
    5,  // tremolo
    5,  // pitch
    5,  // delay
    4,  // reverb
    5,  // global
};

struct ParamStore {
  std::atomic<float> value[ParamCount];
  std::atomic<bool> enabled[kModuleCount];
  std::atomic<int> type[kTypeCount];
  std::atomic<float> tempo{96.0f};
  std::atomic<bool> muted{false};
  std::atomic<bool> humNotch{true};
  std::atomic<bool> crosstalk{false};
  std::atomic<bool> demoSource{false};
  std::atomic<bool> tunerActive{false};
  std::atomic<float> humFreq{50.0f};

  ParamStore() {
    static const float kDefaults[ParamCount] = {
        -55.0f, 120.0f, 55.0f,                                       // gate
        -24.0f, 4.0f, 8.0f, 180.0f, 50.0f, 100.0f,                    // comp
        55.0f, 12.0f, 220.0f, 600.0f, 4.5f, 100.0f,                   // wah
        45.0f, 50.0f, 52.0f, 55.0f, 40.0f, 60.0f, 100.0f,             // drive
        60.0f, 55.0f, 45.0f, 55.0f, 100.0f,                           // dist
        62.0f, 45.0f, 55.0f, 50.0f, 100.0f,                           // fuzz
        48.0f, 50.0f, 50.0f, 55.0f, 62.0f, 35.0f, 50.0f, 50.0f,       // amp
        80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 55.0f, 100.0f,           // cab
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, 50.0f,      // eq
        0.8f, 55.0f, 60.0f, 55.0f, 45.0f,                             // chorus
        0.25f, 50.0f, 35.0f, 45.0f, 45.0f,                            // flanger
        0.4f, 60.0f, 30.0f, 4.0f, 50.0f,                              // phaser
        4.0f, 55.0f, 30.0f, 40.0f, 100.0f,                            // tremolo
        55.0f, 0.0f, 70.0f, 50.0f, 40.0f,                             // pitch
        380.0f, 38.0f, 55.0f, 20.0f, 32.0f,                           // delay
        2.6f, 24.0f, 55.0f, 28.0f,                                    // reverb
        0.0f, 72.0f, 100.0f, 60.0f, 50.0f,                            // global
    };
    for (int i = 0; i < ParamCount; ++i) value[i].store(kDefaults[i]);
    for (int i = 0; i < kModuleCount; ++i) enabled[i].store(false);
    for (int i = 0; i < kTypeCount; ++i) type[i].store(0);
  }

  inline float get(int id) const { return value[id].load(std::memory_order_relaxed); }
  inline bool isOn(int module) const { return enabled[module].load(std::memory_order_relaxed); }
  inline int getType(int slot) const { return type[slot].load(std::memory_order_relaxed); }
};

}  // namespace am
