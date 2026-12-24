// Parameter storage shared between the UI thread (JNI writes) and the audio thread.
// Module order here must match model/Modules.kt; each module owns a contiguous
// block of ParamId values so JNI can map (module, param) -> id with kBase.
#pragma once

#include <atomic>

namespace am {

enum ModuleIndex : int {
  kGate,
  kComp,
  kWah,
  kSwell,
  kBooster,
  kDrive,
  kDist,
  kFuzz,
  kAmp,
  kCab,
  kEq,
  kExciter,
  kPitch,
  kChorus,
  kFlanger,
  kPhaser,
  kVibrato,
  kRotary,
  kTremolo,
  kRingMod,
  kBitCrush,
  kDelay,
  kReverb,
  kDoubler,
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

// Physical units (dB, ms, Hz, percent, Q) - the same numbers the LCD shows.
// ParamId order equals the module order so kDefaults stays readable.
enum ParamId : int {
  // gate
  GateThreshold, GateDecay, GateSens, GateAttack, GateHold, GateDepth,
  // comp
  CompThreshold, CompRatio, CompAttack, CompRelease, CompLevel, CompMix,
  // wah
  WahSens, WahAttack, WahDecay, WahFreq, WahReso, WahMix,
  // swell
  SwellSens, SwellAttack, SwellCurve, SwellLevel, SwellMix,
  // booster
  BoostGain, BoostTone, BoostLevel, BoostMix,
  // drive
  DriveGain, DriveBass, DriveMiddle, DriveTreble, DrivePresence, DriveVolume,
  DriveMix,
  // dist
  DistGain, DistTone, DistBite, DistLevel, DistMix,
  // fuzz
  FuzzGain, FuzzBias, FuzzTone, FuzzLevel, FuzzMix,
  // amp
  AmpDrive, AmpBass, AmpMid, AmpTreble, AmpMaster, AmpSag,
  AmpBias, AmpPresence,
  // cab
  CabLowCut, CabHighCut, CabPresence, CabReso, CabMic, CabLevel,
  CabMix,
  // eq
  EqBass, EqLowMid, EqMid, EqHighMid, EqTreble, EqFreq,
  EqQ, EqLevel,
  // exciter
  ExciterFreq, ExciterDrive, ExciterLevel, ExciterMix,
  // pitch
  PitchOct1, PitchOct2, PitchDry, PitchTone, PitchMix,
  // chorus
  ChorusRate, ChorusDepth, ChorusWidth, ChorusTone, ChorusMix,
  // flanger
  FlangerRate, FlangerDepth, FlangerFeedback, FlangerManual, FlangerMix,
  // phaser
  PhaserRate, PhaserDepth, PhaserFeedback, PhaserStages, PhaserMix,
  // vibrato
  VibratoRate, VibratoDepth, VibratoTone, VibratoMix,
  // rotary
  RotaryRate, RotaryDepth, RotaryWidth, RotaryMix,
  // tremolo
  TremoloRate, TremoloDepth, TremoloShape, TremoloStereo, TremoloMix,
  // ringmod
  RingFreq, RingTone, RingMix,
  // bitcrush
  CrushBits, CrushRate, CrushTone, CrushMix,
  // delay
  DelayTime, DelayFeedback, DelayTone, DelayMod, DelayMix,
  // reverb
  ReverbDecay, ReverbPreDelay, ReverbTone, ReverbMix,
  // doubler
  DoublerTime, DoublerWidth, DoublerLevel, DoublerMix,
  // global
  InputTrim, MasterVol, MixBlend, PhoneVol, SendReturn,
  ParamCount
};

constexpr int kBase[kModuleCount] = {
    GateThreshold, CompThreshold, WahSens, SwellSens,
    BoostGain, DriveGain, DistGain, FuzzGain,
    AmpDrive, CabLowCut, EqBass, ExciterFreq,
    PitchOct1, ChorusRate, FlangerRate, PhaserRate,
    VibratoRate, RotaryRate, TremoloRate, RingFreq,
    CrushBits, DelayTime, ReverbDecay, DoublerTime,
    InputTrim,
};

constexpr int kParamCount[kModuleCount] = {
    6,  // gate
    6,  // comp
    6,  // wah
    5,  // swell
    4,  // booster
    7,  // drive
    5,  // dist
    5,  // fuzz
    8,  // amp
    7,  // cab
    8,  // eq
    4,  // exciter
    5,  // pitch
    5,  // chorus
    5,  // flanger
    5,  // phaser
    4,  // vibrato
    4,  // rotary
    5,  // tremolo
    3,  // ringmod
    4,  // bitcrush
    5,  // delay
    4,  // reverb
    4,  // doubler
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
  /** 0..1 how much of the notch path replaces the dry signal. */
  std::atomic<float> humDepth{1.0f};
  std::atomic<bool> rumble{true};
  std::atomic<bool> limiter{true};

  ParamStore() {
    static const float kDefaults[ParamCount] = {
        -55.0f, 120.0f, 55.0f, 5.0f, 60.0f, 100.0f,  // gate
        -24.0f, 4.0f, 8.0f, 180.0f, 50.0f, 100.0f,  // comp
        55.0f, 12.0f, 220.0f, 600.0f, 4.5f, 100.0f,  // wah
        55.0f, 120.0f, 40.0f, 60.0f, 100.0f,  // swell
        12.0f, 50.0f, 60.0f, 100.0f,  // booster
        45.0f, 50.0f, 52.0f, 55.0f, 40.0f, 60.0f, 100.0f,  // drive
        60.0f, 55.0f, 45.0f, 55.0f, 100.0f,  // dist
        62.0f, 45.0f, 55.0f, 50.0f, 100.0f,  // fuzz
        48.0f, 50.0f, 50.0f, 55.0f, 62.0f, 35.0f, 50.0f, 50.0f,  // amp
        80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 55.0f, 100.0f,  // cab
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, 50.0f,  // eq
        2500.0f, 45.0f, 60.0f, 100.0f,  // exciter
        55.0f, 0.0f, 70.0f, 50.0f, 40.0f,  // pitch
        0.8f, 55.0f, 60.0f, 55.0f, 45.0f,  // chorus
        0.25f, 50.0f, 35.0f, 45.0f, 45.0f,  // flanger
        0.4f, 60.0f, 30.0f, 4.0f, 50.0f,  // phaser
        4.5f, 40.0f, 50.0f, 100.0f,  // vibrato
        0.9f, 55.0f, 60.0f, 100.0f,  // rotary
        4.0f, 55.0f, 30.0f, 40.0f, 100.0f,  // tremolo
        220.0f, 50.0f, 40.0f,  // ringmod
        8.0f, 12.0f, 50.0f, 35.0f,  // bitcrush
        380.0f, 38.0f, 55.0f, 20.0f, 32.0f,  // delay
        2.6f, 24.0f, 55.0f, 28.0f,  // reverb
        18.0f, 70.0f, 55.0f, 100.0f,  // doubler
        0.0f, 72.0f, 100.0f, 60.0f, 50.0f,  // global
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
