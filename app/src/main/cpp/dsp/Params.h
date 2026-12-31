// Parameter storage shared between the UI thread (JNI writes) and the audio thread.
// Module order here must match model/Modules.kt; each module owns a contiguous
// block of ParamId values so JNI can map (module, param) -> id with kBase.
//
// 29 modules: the always-on gate and global block plus the 27 pedals the panel
// shows, fourteen per row. The board carries every pedal the 20-pedal spec names
// plus the extra families from the 30-module audit; anything that would only
// duplicate another pedal (a second cab sim, ping-pong on top of delay) stays off
// the board until its own DSP exists.
#pragma once

#include <array>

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
  kDelay,
  kTapeEcho,
  kReverb,
  kSpring,
  kRingMod,
  kBitcrush,
  kGraphicEq,
  kMaximizer,
  kVibrato,
  kRotary,
  kAcoustic,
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
  kTypeTape,
  kTypeSpring,
  kTypeRing,
  kTypeCrush,
  kTypeMaximizer,
  kTypeRotary,
  kTypeChorus,
  kTypeFlanger,
  kTypePhaser,
  kTypeTrem,
  kTypeEq,
  kTypeCount
};

// Physical units (dB, ms, Hz, percent, Q, semitones) - the same numbers the LCD
// shows. ParamId order equals the module order so kDefaults stays readable.
enum ParamId : int {
  // gate
  GateThreshold, GateDecay, GateSens, GateAttack, GateHold, GateDepth, GateHysteresis,
  // comp
  CompThreshold, CompRatio, CompAttack, CompRelease, CompLevel, CompMix, CompKnee,
  CompSustain,
  // wah
  WahSens, WahAttack, WahDecay, WahFreq, WahReso, WahMix, WahRange, WahQ,
  // swell
  SwellSens, SwellAttack, SwellCurve, SwellLevel, SwellMix,
  // booster
  BoostGain, BoostTone, BoostLevel, BoostMix, BoostBass, BoostTreble,
  // drive
  DriveGain, DriveBass, DriveMiddle, DriveTreble, DrivePresence, DriveVolume,
  DriveMix,
  // dist
  DistGain, DistTone, DistBite, DistLevel, DistMix,
  DistDrive, DistBass, DistMid, DistTreble, DistPresence, DistSustain, DistGate,
  // fuzz
  FuzzGain, FuzzBias, FuzzTone, FuzzLevel, FuzzMix,
  FuzzDrive, FuzzBass, FuzzMid, FuzzTreble, FuzzGate,
  // preamp
  PreampGain, PreampBass, PreampMiddle, PreampTreble, PreampLevel, PreampMix,
  PreampPresence, PreampReso,
  // cab
  CabLowCut, CabHighCut, CabPresence, CabReso, CabMic, CabLevel, CabMix,
  CabSize, CabMicType, CabMicDist, CabRoom,
  // eq
  EqBass, EqLowMid, EqMid, EqHighMid, EqTreble, EqFreq, EqQ, EqLevel,
  EqSub, EqPresence, EqAir,
  // pitch
  PitchOct1, PitchOct2, PitchDry, PitchTone, PitchMix,
  // harmonist
  HarmShift, HarmMix, HarmFeedback, HarmVoice,
  // chorus
  ChorusRate, ChorusDepth, ChorusWidth, ChorusTone, ChorusMix,
  ChorusDelay, ChorusDetune, ChorusFeedback,
  // flanger
  FlangerRate, FlangerDepth, FlangerFeedback, FlangerManual, FlangerMix,
  FlangerDelay, FlangerReso, FlangerWidth, FlangerWave,
  // phaser
  PhaserRate, PhaserDepth, PhaserFeedback, PhaserStages, PhaserMix,
  PhaserCenter, PhaserReso, PhaserWidth, PhaserStereo,
  // tremolo
  TremoloRate, TremoloDepth, TremoloShape, TremoloStereo, TremoloMix,
  TremoSymmetry, TremoPhase, TremoOffset,
  // delay
  DelayTime, DelayFeedback, DelayTone, DelayMod, DelayMix,
  // tape echo
  TapeTime, TapeFlutter, TapeFeedback, TapeMix,
  // reverb
  ReverbDecay, ReverbPreDelay, ReverbTone, ReverbMix,
  // spring
  SpringDwell, SpringTone, SpringMix, SpringSplash,
  // ring mod
  RingFreq, RingMix, RingTone,
  RingRate, RingDepth, RingIntensity, RingReso,
  // bitcrush
  CrushBits, CrushRate, CrushMix, CrushFilter,
  // seven-band graphic eq
  Eq7B63, Eq7B160, Eq7B400, Eq7B1k, Eq7B2k5, Eq7B6k3, Eq7B12k, Eq7Level,
  // maximizer
  MaxThreshold, MaxCeiling, MaxRelease, MaxGain,
  // vibrato
  VibRate, VibDepth, VibShape, VibStereo, VibMix,
  // rotary speaker
  RotSlow, RotFast, RotAccel, RotDepth, RotBalance, RotWidth, RotMix,
  // acoustic simulator
  AcBody, AcTop, AcReso, AcBrill, AcTone, AcLevel, AcMix,
  // global
  InputTrim, MasterVol, MixBlend, PhoneVol, SendReturn,
  ParamCount
};

constexpr int kBase[kModuleCount] = {
    GateThreshold, CompThreshold, WahSens, SwellSens,
    BoostGain, DriveGain, DistGain, FuzzGain,
    PreampGain, CabLowCut, EqBass, PitchOct1,
    HarmShift, ChorusRate, FlangerRate, PhaserRate,
    TremoloRate, DelayTime, TapeTime, ReverbDecay,
    SpringDwell, RingFreq, CrushBits, Eq7B63, MaxThreshold, VibRate, RotSlow, AcBody,
    InputTrim,
};

constexpr int kParamCount[kModuleCount] = {
    7,  // gate
    8,  // comp
    8,  // wah
    5,  // swell
    6,  // booster
    7,  // drive
    12, // dist
    10, // fuzz
    8,  // preamp
    11, // cab
    11, // eq
    5,  // pitch
    4,  // harmonist
    8,  // chorus
    9,  // flanger
    9,  // phaser
    8,  // tremolo
    5,  // delay
    4,  // tape echo
    4,  // reverb
    4,  // spring
    7,  // ring mod
    4,  // bitcrush
    8,  // seven-band graphic eq
    4,  // maximizer
    5,  // vibrato
    7,  // rotary speaker
    7,  // acoustic simulator
    5,  // global
};

/**
 * Signal order of the mono lane, which the EDIT screen lets the player rewrite.
 *
 * The gate is not a pedal and always leads. Everything after it is the order the
 * chain shipped with, so a preset that never touched the order sounds identical to
 * the build before this table existed.
 *
 * The stereo bus (vibrato, rotary, delay, tape, reverb) is not in this list: those
 * stages hand a left/right pair to each other and are pinned after the lane.
 */
inline constexpr int kDefaultChainOrder[kModuleCount] = {
    kGate,     kComp,      kWah,       kSwell,   kBooster,  kPitch,     kHarmonist,
    kDrive,    kDist,      kFuzz,      kPreamp,  kEq,       kCab,       kAcoustic,
    kChorus,   kFlanger,   kPhaser,    kTremolo, kRingMod,  kBitcrush,  kGraphicEq,
    kSpring,   kVibrato,   kRotary,    kDelay,   kTapeEcho, kReverb,    kMaximizer,
};

struct ParamStore {
  std::atomic<float> value[ParamCount];
  std::atomic<bool> enabled[kModuleCount];
  // Studio strip knobs (PedalStrip.h), all neutral at zero.
  std::atomic<float> strip[kModuleCount][8]{};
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
  /** The player pinned 50 or 60 Hz: the notch runs even when the detector hears nothing. */
  std::atomic<bool> humPinned{false};
  std::atomic<bool> rumble{true};
  // 0 OFF, 1 LIGHT, 2 NORMAL, 3 STRONG - the expander depth the player asked for.
  std::atomic<int> noiseMode{1};
  // 0 OFF, 1 LOW (the default), 2 HIGH - how hard the band under the guitar is held.
  std::atomic<int> windMode{1};
  std::atomic<bool> limiter{true};
  /** Level trim of the loaded preset, in dB. Matched by measurement so switching
   *  presets does not jump 12 dB louder or quieter. */
  std::atomic<float> presetTrimDb{0.0f};

  /**
   * Two copies of the mono-lane order. The UI fills the idle one and then flips the
   * index, so the audio thread always walks a complete array and a reorder never
   * lands in the middle of a block.
   */
  std::array<int, kModuleCount> order[2];
  std::atomic<int> orderLive{0};

  const int* chainOrder() const {
    return order[orderLive.load(std::memory_order_acquire)].data();
  }

  /** Copies [ids]/[count] into the idle buffer, then publishes it. */
  void setChainOrder(const int* ids, int count) {
    const int idle = 1 - orderLive.load(std::memory_order_relaxed);
    int* dst = order[idle].data();
    bool seen[kModuleCount] = {};
    int w = 0;
    dst[w++] = kGate;
    seen[kGate] = true;
    for (int i = 0; i < count && w < kModuleCount; ++i) {
      const int id = ids[i];
      if (id < 0 || id >= kModuleCount || seen[id] || id == kGate || id == kGlobal) continue;
      dst[w++] = id;
      seen[id] = true;
    }
    // A preset written before a pedal existed still runs that pedal: whatever the
    // caller left out keeps its factory place at the end of the lane.
    for (int id = 0; id < kModuleCount && w < kModuleCount; ++id) {
      if (seen[id] || id == kGlobal) continue;
      dst[w++] = id;
    }
    while (w < kModuleCount) dst[w++] = kGlobal;
    orderLive.store(idle, std::memory_order_release);
  }

  ParamStore() {
    for (int lane = 0; lane < 2; ++lane) {
      for (int i = 0; i < kModuleCount; ++i) order[lane][i] = kDefaultChainOrder[i];
    }
    static const float kDefaults[ParamCount] = {
        -55.0f, 120.0f, 55.0f, 5.0f, 60.0f, 100.0f, 5.0f,  // gate
        -24.0f, 4.0f, 8.0f, 180.0f, 50.0f, 100.0f, 0.0f, 0.0f,  // comp
        55.0f, 12.0f, 220.0f, 600.0f, 0.0f, 100.0f, 55.0f, 4.5f,  // wah
        55.0f, 120.0f, 40.0f, 60.0f, 100.0f,  // swell
        12.0f, 50.0f, 60.0f, 100.0f,  // booster
        50.0f, 50.0f,  // booster: bass, treble
        45.0f, 50.0f, 52.0f, 55.0f, 40.0f, 60.0f, 100.0f,  // drive
        60.0f, 55.0f, 45.0f, 55.0f, 100.0f,  // dist
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 0.0f, 0.0f,  // dist: drive, bass, mid, treble, presence, sustain, gate
        62.0f, 45.0f, 55.0f, 50.0f, 100.0f,  // fuzz
        50.0f, 50.0f, 50.0f, 50.0f, 0.0f,  // fuzz: drive, bass, mid, treble, gate
        48.0f, 50.0f, 50.0f, 55.0f, 62.0f, 100.0f,  // preamp
        50.0f, 50.0f,  // preamp: presence, resonance
        80.0f, 6500.0f, 45.0f, 40.0f, 35.0f, 55.0f, 100.0f,  // cab
        2.0f, 0.0f, 30.0f, 20.0f,  // cab: size, mic type, mic distance, room
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 1000.0f, 0.9f, 50.0f,  // eq
        50.0f, 50.0f, 50.0f,  // eq: sub, presence, air
        55.0f, 0.0f, 70.0f, 50.0f, 40.0f,  // pitch
        0.0f, 35.0f, 0.0f, 50.0f,  // harmonist
        0.8f, 55.0f, 60.0f, 55.0f, 45.0f, 8.0f, 0.0f, 0.0f,  // chorus
        0.25f, 50.0f, 35.0f, 45.0f, 45.0f,  // flanger
        2.0f, 0.0f, 0.0f, 0.0f,  // flanger: delay, reso, width, wave
        0.4f, 60.0f, 30.0f, 4.0f, 50.0f,  // phaser
        170.0f, 0.0f, 60.0f, 0.0f,  // phaser: centre, reso, width, stereo
        4.0f, 55.0f, 30.0f, 40.0f, 100.0f,  // tremolo
        50.0f, 0.0f, 0.0f,  // tremolo: symmetry, phase, offset
        380.0f, 38.0f, 55.0f, 20.0f, 32.0f,  // delay
        420.0f, 25.0f, 38.0f, 30.0f,  // tape echo
        2.6f, 24.0f, 55.0f, 28.0f,  // reverb
        45.0f, 55.0f, 28.0f, 30.0f,  // spring
        440.0f, 40.0f, 55.0f,  // ring mod
        0.5f, 0.0f, 0.0f, 0.0f,  // ring mod: rate, depth, intensity, reso
        8.0f, 55.0f, 40.0f, 50.0f,  // bitcrush
        50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 50.0f, 50.0f,  // seven-band graphic eq
        -6.0f, -0.5f, 80.0f, 0.0f,  // maximizer
        4.5f, 40.0f, 30.0f, 40.0f, 100.0f,  // vibrato
        0.8f, 6.5f, 55.0f, 70.0f, 50.0f, 60.0f, 100.0f,  // rotary speaker
        50.0f, 50.0f, 50.0f, 50.0f, 55.0f, 55.0f, 100.0f,  // acoustic simulator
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
