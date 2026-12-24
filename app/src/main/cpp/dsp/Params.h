// Parameter storage shared between the UI thread (JNI writes) and the audio thread.
// Module order here must match model/Modules.kt; each module owns a contiguous
// block of ParamId values so JNI can map (module, param) -> id with kBase.
//
// 30 modules, 151 knobs: the ALTOMAGIC 1.4.0 board (17 core models + 13 more).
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
  kPreamp,
  kCab,
  kEq,
  kPitch,
  kHarmonist,
  kChorus,
  kFlanger,
  kPhaser,
  kTremolo,
  kRingMod,
  kBitCrush,
  kDelay,
  kTapeEcho,
  kPingPong,
  kReverb,
  kSpring,
  kShimmer,
  kIr,
  kEq7,
  kLimiter,
  kSendRet,
  kGlobal,
  kModuleCount
};

/** One slot per module family that carries modes (see Modules.kt `typeSlot`). */
enum TypeSlot : int {
  kTypeDrive = 0,
  kTypePreamp,
  kTypeDist,
  kTypeFuzz,
  kTypeCab,
  kTypePitch,
  kTypeDelay,
  kTypeReverb,
  kTypeHarmonist,
  kTypeRingMod,
  kTypeCrush,
  kTypeTape,
  kTypePingPong,
  kTypeSpring,
  kTypeShimmer,
  kTypeIr,
  kTypeLimiter,
  kTypeSendRet,
  kTypeCount
};

// Physical units (dB, ms, Hz, percent, Q, semitones) - the same numbers the LCD
// shows. ParamId order equals the module order so kDefaults stays readable.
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
  // preamp
  PreampGain, PreampBass, PreampMiddle, PreampTreble, PreampLevel, PreampMix,
  // cab
  CabLowCut, CabHighCut, CabPresence, CabReso, CabMic, CabLevel, CabMix,
  // eq
  EqBass, EqLowMid, EqMid, EqHighMid, EqTreble, EqFreq, EqQ, EqLevel,
  // pitch
  PitchOct1, PitchOct2, PitchDry, PitchTone, PitchMix,
  // harmonist
  HarmShift, HarmMix, HarmFeedback, HarmVoice,
  // chorus
  ChorusRate, ChorusDepth, ChorusWidth, ChorusTone, ChorusMix,
  // flanger
  FlangerRate, FlangerDepth, FlangerFeedback, FlangerManual, FlangerMix,
  // phaser
  PhaserRate, PhaserDepth, PhaserFeedback, PhaserStages, PhaserMix,
  // tremolo
  TremoloRate, TremoloDepth, TremoloShape, TremoloStereo, TremoloMix,
  // ringmod
  RingFreq, RingTone, RingMix,
  // bitcrush
  CrushBits, CrushRate, CrushTone, CrushMix,
  // delay
  DelayTime, DelayFeedback, DelayTone, DelayMod, DelayMix,
  // tape echo
  TapeTime, TapeFlutter, TapeFeedback, TapeMix,
  // ping-pong
  PingTime, PingFeedback, PingSpread, PingMix,
  // reverb
  ReverbDecay, ReverbPreDelay, ReverbTone, ReverbMix,
  // spring
  SpringDwell, SpringTone, SpringMix, SpringSplash,
  // shimmer
  ShimmerDecay, ShimmerAmount, ShimmerMix, ShimmerLowCut,
  // ir
  IrLowCut, IrHighCut, IrLevel, IrMix,
  // eq7
  Eq7Low, Eq7LowMid, Eq7Mid, Eq7K1, Eq7K25, Eq7K63, Eq7High, Eq7Level,
  // limiter
  LimThreshold, LimCeiling, LimRelease, LimGain,
  // send/return
  SendLevel, ReturnLevel, SendBlend, SendPhase,
  // global
  InputTrim, MasterVol, MixBlend, PhoneVol, SendReturn,
  ParamCount
};

constexpr int kBase[kModuleCount] = {
    GateThreshold, CompThreshold, WahSens, SwellSens,
    BoostGain, DriveGain, DistGain, FuzzGain,
    PreampGain, CabLowCut, EqBass, PitchOct1,
    HarmShift, ChorusRate, FlangerRate, PhaserRate,
    TremoloRate, RingFreq, CrushBits, DelayTime,
    TapeTime, PingTime, ReverbDecay, SpringDwell,
    ShimmerDecay, IrLowCut, Eq7Low, LimThreshold,
    SendLevel, InputTrim,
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
    6,  // preamp
    7,  // cab
    8,  // eq
    5,  // pitch
    4,  // harmonist
    5,  // chorus
    5,  // flanger
    5,  // phaser
    5,  // tremolo
    3,  // ringmod
    4,  // bitcrush
    5,  // delay
    4,  // tape echo
    4,  // ping-pong
    4,  // reverb
    4,  // spring
    4,  // shimmer
    4,  // ir
    8,  // eq7
    4,  // limiter
    4,  // send/return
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
  /** Level trim of the loaded preset, in dB. Matched by measurement so switching
   *  presets does not jump 12 dB louder or quieter. */
  std::atomic<float> presetTrimDb{0.0f};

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
        48.0f, 50.0f, 50.0f, 55.0f, 62.0f, 100.0f,  // preamp
        80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 55.0f, 100.0f,  // cab
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, 50.0f,  // eq
        55.0f, 0.0f, 70.0f, 50.0f, 40.0f,  // pitch
        0.0f, 35.0f, 0.0f, 50.0f,  // harmonist
        0.8f, 55.0f, 60.0f, 55.0f, 45.0f,  // chorus
        0.25f, 50.0f, 35.0f, 45.0f, 45.0f,  // flanger
        0.4f, 60.0f, 30.0f, 4.0f, 50.0f,  // phaser
        4.0f, 55.0f, 30.0f, 40.0f, 100.0f,  // tremolo
        220.0f, 50.0f, 40.0f,  // ringmod
        8.0f, 12.0f, 50.0f, 35.0f,  // bitcrush
        380.0f, 38.0f, 55.0f, 20.0f, 32.0f,  // delay
        420.0f, 25.0f, 38.0f, 30.0f,  // tape echo
        380.0f, 40.0f, 65.0f, 30.0f,  // ping-pong
        2.6f, 24.0f, 55.0f, 28.0f,  // reverb
        45.0f, 55.0f, 28.0f, 30.0f,  // spring
        60.0f, 45.0f, 30.0f, 120.0f,  // shimmer
        70.0f, 5200.0f, 75.0f, 100.0f,  // ir
        0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 0.0f, 50.0f,  // eq7
        -6.0f, -1.0f, 120.0f, 0.0f,  // limiter
        100.0f, 100.0f, 100.0f, 0.0f,  // send/return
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
