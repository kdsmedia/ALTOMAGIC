// Full signal chain: trim/DC/hum filter + notch bank/noise floor -> gate -> comp ->
// wah -> swell -> boost -> octaver -> harmonizer -> drive -> dist -> fuzz -> preamp
// -> eq -> cab -> acoustic -> chorus -> flanger -> phaser -> tremolo -> ring mod
// -> bitcrusher -> seven-band eq -> spring -> vibrato -> rotary -> delay -> tape
// -> reverb -> maximizer -> blend, master and safety limiter, with metering and a
// tuner tap.
#pragma once

#include <atomic>

#include "Color.h"
#include "Common.h"
#include "Dirt.h"
#include "Extra.h"
#include "ModFx.h"
#include "Motion.h"
#include "Clean.h"
#include "Denoise.h"
#include "Modules.h"
#include "Params.h"
#include "Studio.h"
#include "TimeFx.h"

namespace am {

// Two shelves after a pedal. At 0 dB it is skipped, so old presets are untouched.
struct PedalEq {
  Biquad low, high;
  void process(float* b, int n, float sr, float bassDb, float trebleDb) {
    if (bassDb == 0.0f && trebleDb == 0.0f) return;
    low.setLowShelf(sr, 180.0f, bassDb);
    high.setHighShelf(sr, 2800.0f, trebleDb);
    for (int i = 0; i < n; ++i) b[i] = high.process(low.process(b[i]));
  }
};

class PitchDetector {
 public:
  void prepare(float sr) {
    sr_ = sr;
    buffer_.assign(kWindow, 0.0f);
    write_ = 0;
    filled_ = 0;
    freq_ = 0.0f;
    confidence_ = 0.0f;
  }

  void push(const float* in, int n) {
    for (int i = 0; i < n; ++i) {
      buffer_[write_] = in[i];
      write_ = (write_ + 1) % kWindow;
      if (filled_ < kWindow) ++filled_;
    }
    if (filled_ >= kWindow && (++blocks_ % 3) == 0) analyse();
  }

  float frequency() const { return freq_; }
  float confidence() const { return confidence_; }

 private:
  static constexpr int kWindow = 2048;

  void analyse() {
    // Copy the ring into chronological order.
    for (int i = 0; i < kWindow; ++i) tmp_[i] = buffer_[(write_ + i) % kWindow];

    float mean = 0.0f;
    for (int i = 0; i < kWindow; ++i) mean += tmp_[i];
    mean /= kWindow;
    float energy = 0.0f;
    for (int i = 0; i < kWindow; ++i) {
      tmp_[i] -= mean;
      energy += tmp_[i] * tmp_[i];
    }
    if (energy < 1e-6f) {
      freq_ = 0.0f;
      confidence_ = 0.0f;
      return;
    }

    const int minLag = static_cast<int>(sr_ / 1200.0f);
    const int maxLag = std::min(kWindow / 2, static_cast<int>(sr_ / 55.0f));
    float best = 0.0f;
    int bestLag = -1;
    for (int lag = minLag; lag < maxLag; ++lag) {
      float sum = 0.0f;
      for (int i = 0; i < kWindow - lag; i += 2) sum += tmp_[i] * tmp_[i + lag];
      if (sum > best) {
        best = sum;
        bestLag = lag;
      }
    }
    if (bestLag < 0) {
      freq_ = 0.0f;
      confidence_ = 0.0f;
      return;
    }
    // Parabolic refinement around the best lag.
    float refined = static_cast<float>(bestLag);
    if (bestLag > minLag && bestLag < maxLag - 1) {
      float s0 = 0.0f, s1 = 0.0f, s2 = 0.0f;
      for (int i = 0; i < kWindow - bestLag; i += 2) {
        s0 += tmp_[i] * tmp_[i + bestLag - 1];
        s1 += tmp_[i] * tmp_[i + bestLag];
        s2 += tmp_[i] * tmp_[i + bestLag + 1];
      }
      const float denom = (s0 - 2.0f * s1 + s2);
      if (std::fabs(denom) > 1e-9f) refined += 0.5f * (s0 - s2) / denom;
    }
    confidence_ = best / (energy * 0.5f);
    freq_ = (confidence_ > 0.25f) ? sr_ / refined : 0.0f;
  }

  float sr_ = 48000.0f;
  std::vector<float> buffer_;
  float tmp_[kWindow] = {0.0f};
  int write_ = 0, filled_ = 0, blocks_ = 0;
  float freq_ = 0.0f, confidence_ = 0.0f;
};

/**
 * Plucked string for the demo source, used when no guitar is connected.
 *
 * Karplus-Strong, with the three things the first version got wrong fixed:
 * the excitation is a pick-shaped burst instead of raw white noise, the loop
 * carries a one-pole damping filter so the highs die before the fundamental
 * (that is what used to leave a hiss hanging on the tail), and the note ends on
 * its own exponential decay instead of being switched off inside one sample.
 */
/**
 * Plucked string for the demo source, used when no guitar is connected.
 *
 * Karplus-Strong, with the three things the first version got wrong fixed:
 * the excitation is a pick-shaped burst instead of raw white noise, the loop
 * carries a one-pole damping filter so the highs die before the fundamental
 * (that is what used to leave a hiss hanging on the tail), and the note ends on
 * its own exponential decay instead of being switched off inside one sample.
 * The loop keeps an integer period on purpose: the fractional-delay variant
 * locks into a slow subharmonic beat that never dies.
 */
class DemoString {
 public:
  void prepare(float sr) {
    sr_ = sr;
    size_ = static_cast<int>(sr / 40.0f) + 4;  // room for a low B string
    buffer_.assign(static_cast<size_t>(size_), 0.0f);
    reset();
  }

  void reset() {
    std::fill(buffer_.begin(), buffer_.end(), 0.0f);
    index_ = 0;
    period_ = 400;
    lp_ = 0.0f;
    ring_ = false;
  }

  void pluck(float freq) {
    pendingFreq_.store(freq);
    trigger_.store(true);
  }

  inline float next() {
    if (trigger_.exchange(false)) excite(pendingFreq_.load());
    if (!ring_) return 0.0f;

    const int nextIndex = index_ + 1 < period_ ? index_ + 1 : 0;
    const float out = buffer_[index_];
    // Damping inside the loop: every round trip costs the highs more than the
    // fundamental, so the tail darkens the way a real string does.
    lp_ += kDamp * (out - lp_);
    buffer_[index_] = 0.5f * (lp_ + buffer_[nextIndex]) * loopGain_;
    index_ = nextIndex;

    if (--stopCountdown_ <= 0) {
      stopCountdown_ = period_;
      float peak = 0.0f;
      for (int i = 0; i < period_; ++i) peak = std::max(peak, std::fabs(buffer_[i]));
      if (peak < 1.0e-4f) reset();  // -80 dB: clearing cannot click
    }
    return out;
  }

 private:
  void excite(float freq) {
    const float f = clampf(freq, 40.0f, 1200.0f);
    period_ = std::max(8, static_cast<int>(std::lround(sr_ / f)));
    // One round trip is one multiply, so the decay has to be expressed per pass.
    loopGain_ = std::exp(-6.9f * (static_cast<float>(period_) / sr_) / kT60Seconds);
    std::fill(buffer_.begin(), buffer_.end(), 0.0f);

    float lp1 = 0.0f, lp2 = 0.0f, peak = 0.0f, mean = 0.0f;
    for (int i = 0; i < period_; ++i) {
      // A pick, not a noise burst: two poles of lowpass leave the loop with
      // something that decays, instead of white noise circulating forever.
      lp1 += kPickCoef * (noise_.next() - lp1);
      lp2 += kPickCoef * (lp1 - lp2);
      buffer_[i] = lp2;
      peak = std::max(peak, std::fabs(lp2));
      mean += lp2;
    }
    const float norm = peak > 1.0e-6f ? 0.85f / peak : 0.0f;
    mean = mean / static_cast<float>(period_) * norm;
    for (int i = 0; i < period_; ++i) buffer_[i] = buffer_[i] * norm - mean;

    // Plucking away from the bridge notches the harmonics a pick excites there.
    const int pick = std::max(1, static_cast<int>(period_ * 0.16f));
    for (int i = period_ - 1; i >= pick; --i) buffer_[i] -= 0.55f * buffer_[i - pick];

    index_ = 0;
    lp_ = 0.0f;
    stopCountdown_ = period_;
    ring_ = true;
  }

  static constexpr float kT60Seconds = 2.5f;
  static constexpr float kDamp = 0.30f;      // loop lowpass, ~2 kHz at 48 kHz
  static constexpr float kPickCoef = 0.25f;  // pick burst, ~2 kHz

  float sr_ = 48000.0f;
  std::vector<float> buffer_;
  int size_ = 1204, period_ = 400, index_ = 0, stopCountdown_ = 400;
  float lp_ = 0.0f, loopGain_ = 0.99f;
  bool ring_ = false;
  Noise noise_;
  std::atomic<bool> trigger_{false};
  std::atomic<float> pendingFreq_{110.0f};
};

class Chain {
 public:
  void prepare(float sr, int maxBlock) {
    // The stream can report 0 Hz before it starts; a chain built on that turns every filter
    // coefficient into NaN and the delay reads then walk off the buffer.
    if (!std::isfinite(sr) || sr < 8000.0f || sr > 384000.0f) sr = 48000.0f;
    sr_ = sr;
    maxBlock_ = maxBlock;
    a_.assign(maxBlock, 0.0f);
    low_.assign(maxBlock, 0.0f);
    b_.assign(maxBlock, 0.0f);
    dry_.assign(maxBlock, 0.0f);
    modL_.assign(maxBlock, 0.0f);
    modR_.assign(maxBlock, 0.0f);
    dlyL_.assign(maxBlock, 0.0f);
    dlyR_.assign(maxBlock, 0.0f);
    limDryL_.assign(maxBlock, 0.0f);
    limDryR_.assign(maxBlock, 0.0f);
    srDryL_.assign(maxBlock, 0.0f);
    srDryR_.assign(maxBlock, 0.0f);

    gate_.prepare(sr);
    floor_.prepare(sr);
    humDetect_.prepare(sr);
    clicks_.prepare(sr);
    clipGuard_.prepare(sr);
    comp_.prepare(sr);
    wah_.prepare(sr);
    swell_.prepare(sr);
    booster_.prepare(sr);
    drive_.prepare(sr);
    dist_.prepare(sr);
    fuzz_.prepare(sr);
    preamp_.prepare(sr);
    cab_.prepare(sr);
    eq_.prepare(sr);
    octaver_.prepare(sr);
    harmonist_.prepare(sr);
    chorus_.prepare(sr);
    flanger_.prepare(sr);
    phaser_.prepare(sr);
    tremolo_.prepare(sr);
    spring_.prepare(sr);
    delay_.prepare(sr);
    tape_.prepare(sr);
    reverb_.prepare(sr);
    ringMod_.prepare(sr);
    bitcrush_.prepare(sr);
    graphic_.prepare(sr);
    maximizer_.prepare(sr);
    vibrato_.prepare(sr);
    rotary_.prepare(sr);
    acoustic_.prepare(sr);
    pitch_.prepare(sr);
    demo_.prepare(sr);

    for (int i = 0; i < kHumNotches; ++i) hum_[i].reset();
    // 75 Hz high-pass, always on: it is the wall between mains hum / handling
    // rumble and everything downstream. The gate detector cannot be fooled by hum
    // that never reaches it, and no preset can switch it off.
    humHp_.setHighpass(sr, 75.0f, 0.707f);
    humHp_.reset();
    windLp_.reset();
    lowFloor_.reset();
    denoise_.reset();
    windLp_.setLowpass(sr, 150.0f, 0.707f);
    windLp_.reset();
    lowFloor_.prepare(sr);
    driveFloorMix_ = 1.0f;
    denoise_.prepare(sr, maxBlock);
    dc_.setHighpass(sr, 16.0f, 0.707f);
    dc_.reset();
    dcOut_.setHighpass(sr, 12.0f, 0.707f);
    dcOut_.reset();
    xDelay_.prepare(sr, 0.01f);

    resetState_ = kResetIdle;
    resetFade_ = 0;
    softResetPending_.store(false);
    for (int i = 0; i < kModuleCount; ++i) bypass_[i].reset(0.0f, 0.02f, sr);
    mixDelay_.reset(0.0f, 0.2f, sr);
    mixTape_.reset(0.0f, 0.2f, sr);
    mixReverb_.reset(0.0f, 0.2f, sr);
    masterGain_.reset(0.0f, 0.05f, sr);
    muteGain_.reset(1.0f, 0.01f, sr);
    inputPeak_ = 0.0f;
    outputPeak_ = 0.0f;
  }

  void process(const float* in, int n, float* outL, float* outR) {
    // Anything longer than the prepared block would run past every scratch buffer.
    if (n <= 0) return;
    if (n > maxBlock_) n = maxBlock_;
    curN_ = n;
    if (softResetPending_.exchange(false, std::memory_order_acquire) && resetState_ == kResetIdle) {
      // Clearing the DC blockers and the notch bank mid-signal puts a 60 ms step into the
      // conditioner. The output is faded while that happens, but the frequency-dependent
      // stage would read the step as signal and open every band for a tenth of a second,
      // which is measurable as a click on the way back in. It therefore holds its gains
      // until the transient has died away.
      denoiseFreeze_ = static_cast<int>(0.15f * sr_);
      driveFloorFreeze_ = static_cast<int>(0.15f * sr_);
      resetState_ = kResetFadeOut;
      resetFade_ = kResetFadeSamples;
    }
    const float trim = dbToLin(params_->get(InputTrim));
    const bool hum = params_->humNotch.load(std::memory_order_relaxed);
    const float humParam = params_->humFreq.load(std::memory_order_relaxed);
    const float humDepth = clampf(params_->humDepth.load(std::memory_order_relaxed), 0.0f, 1.0f);

    // ---- capture conditioning
    // Everything below runs at the level the ADC handed us, never at the user's trim:
    // the hum notches, the rumble filter and the adaptive expander all measure the
    // room, and the trim is clean gain added afterwards. Applying it first used to
    // multiply the phone's own hiss by up to 24 dB *before* the expander saw it, and
    // the floor tracking then saturated at its -50 dBFS ceiling and stopped ducking
    // anything - the "input raised, always noisy" report.
    for (int i = 0; i < n; ++i) {
      float x = in[i];
      if (params_->demoSource.load(std::memory_order_relaxed)) x += demo_.next();
      // A bad frame from the driver must never poison the chain with NaN/inf.
      a_[i] = std::isfinite(x) ? x : 0.0f;
    }
    clipGuard_.process(a_.data(), n);
    clicks_.process(a_.data(), n);
    humDetect_.push(a_.data(), n);
    // AUTO follows the room, not the region: a phone set to Indonesia plugged into a
    // 60 Hz supply used to notch 50 Hz and leave the buzz untouched.
    const float detected = humDetect_.detectedHz();
    const float humFreq = detected > 0.0f ? detected : humParam;
    // A notch rings for as long as its Q says: twelve of them at Q 24 kept a 200 Hz
    // ring audible for a third of a second after an abruptly stopped note, which is
    // heard as a tail that will not die. The bank is therefore only engaged while the
    // detector actually hears mains (the spec asks for exactly that), and each notch is
    // Q 16 so its ring is about 100 ms.
    // The bank stays engaged for five seconds after the last sign of mains, so a note
    // that masks the detector cannot switch the notches off mid-phrase. Two bins that
    // differ by 4 dB mean one mains frequency dominates, which a hiss never does.
    const float humLevel = humDetect_.humLevel();
    const bool humSign = hum && humLevel > 0.0012f && humDetect_.marginDb() > 4.0f;
    if (humSign) {
      humHold_ = static_cast<int>(5.0f * sr_);
    } else if (humHold_ > 0) {
      humHold_ -= n;
    }
    const bool humHeard = humHold_ > 0;
    const float humMixTarget = humHeard ? 1.0f : 0.0f;
    const float humMixCoef = std::exp(-static_cast<float>(n) / (0.15f * sr_));
    humMix_ = flushDenorm(humMixTarget + humMixCoef * (humMix_ - humMixTarget));
    const bool humActive = humMix_ > 1.0e-4f;
    if (humActive) {
      for (int i = 0; i < kHumNotches; ++i) {
        hum_[i].setNotch(sr_, humFreq * static_cast<float>(i + 1), 16.0f);
      }
    } else {
      for (int i = 0; i < kHumNotches; ++i) hum_[i].reset();
    }
    // Optional second high-pass below the guitar range: with the fixed 75 Hz stage
    // it doubles the slope under 45 Hz, which is where floor rumble lives.
    const bool rumble = params_->rumble.load(std::memory_order_relaxed);
    if (rumble) rumble_.setHighpass(sr_, 45.0f, 0.707f);
    const bool crosstalk = params_->crosstalk.load(std::memory_order_relaxed);

    // ---- input stage
    for (int i = 0; i < n; ++i) {
      float x = a_[i];
      // A phone's microphone hands a hot pickup more than full scale. Clipping that in
      // the first biquad is what the player hears as crackle, so the input is rounded
      // off before any filter sees it.
      x = inputGuard(x);
      x = dc_.process(x);
      x = humHp_.process(x);
      if (humActive) {
        const float dry = x;
        float notched = x;
        for (int k = 0; k < kHumNotches; ++k) notched = hum_[k].process(notched);
        x = dry + (notched - dry) * (humDepth * humMix_);
      }
      if (rumble) x = rumble_.process(x);
      if (crosstalk) {
        const float cancel = xDelay_.readInterp(28.0f) * 0.12f;
        x -= cancel;
      }
      xDelay_.write(x);
      a_[i] = flushDenorm(x);
    }

    // Wind, breath and handling noise: everything under 150 Hz is expanded on its own.
    // The split is complementary (low + (x - low) is exactly x), so with the low band
    // open the guitar passes bit for bit, and only a band that is sitting on its own
    // floor - a rumble, never a note - is pushed down.
    const int windMode = params_->windMode.load(std::memory_order_relaxed);
    if (windMode > 0) {
      for (int i = 0; i < n; ++i) {
        const float low = windLp_.process(a_[i]);
        low_[i] = low;
        a_[i] -= low;               // the guitar's own band, untouched by the split
      }
      // HIGH holds the band down to -46 dBFS and digs harder; LOW leaves more room so a
      // quiet low note is never touched.
      lowFloor_.process(low_.data(), n, windMode >= 2 ? -42.0f : -46.0f, 6.0f, 30.0f,
                        windMode >= 2 ? 1.4f : 1.0f);
      for (int i = 0; i < n; ++i) a_[i] = flushDenorm(a_[i] + low_[i]);
    } else {
      windLp_.reset();
      lowFloor_.reset();
    }

    // Always-on expander unless the player sets NOISE REDUCTION to OFF: it tracks the
    // room's own noise floor, so hiss from a phone preamp sitting at -55 dBFS is pushed
    // down as well, and a note is never touched.
    if (denoiseFreeze_ > 0) denoiseFreeze_ -= n;
    const int noiseMode = params_->noiseMode.load(std::memory_order_relaxed);
    const float noiseStrength = noiseMode == 1 ? 0.6f : (noiseMode >= 3 ? 1.4f : 1.0f);
    if (noiseMode > 0) {
      floor_.process(a_.data(), n, -50.0f, 9.0f, 30.0f, noiseStrength);
      // Frequency-dependent pass: the band over 6 kHz is hiss and almost no guitar, so it
      // may be dug out while a note is playing, which the broadband stage above cannot do
      // without touching the note. Runs after the broadband duck, so it only has to deal
      // with what is left.
      denoise_.process(a_.data(), n, noiseStrength, denoiseFreeze_ <= 0);
    } else {
      floor_.reset();
      denoise_.reset();
    }

    // ---- input gain, after the conditioning
    // One multiplication for the whole block: the expander has already pushed the noise
    // down, so what the trim amplifies is the note, not the hiss.
    if (trim != 1.0f) {
      for (int i = 0; i < n; ++i) a_[i] = flushDenorm(a_[i] * trim);
    }

    for (int i = 0; i < n; ++i) {
      dry_[i] = a_[i];
      const float abs = std::fabs(a_[i]);
      if (abs > inputPeak_) inputPeak_ = abs;
    }
    if (params_->tunerActive.load(std::memory_order_relaxed)) pitch_.push(a_.data(), n);

    runMono(kGate, [&](float* buf) {
      gate_.process(buf, n, params_->get(GateThreshold),
                    params_->get(GateDecay) * 0.001f, params_->get(GateSens) / 100.0f,
                    params_->get(GateAttack), params_->get(GateHold),
                    params_->get(GateDepth) / 100.0f, params_->get(GateHysteresis));
    });

    // ---- the rest of the mono lane runs in the order the preset asks for
    //
    // The gate above is the input stage, not a pedal, so it stays in front of the
    // lane. The EDIT screen rewrites this order, and `chainOrder()` hands back the
    // buffer the UI is not writing to, so the walk is always a whole permutation.
    const int* order = params_->chainOrder();
    for (int slot = 0; slot < kModuleCount; ++slot) {
      switch (order[slot]) {
        case kComp:
          runMono(kComp, [&](float* buf) {
      comp_.process(buf, n, params_->get(CompThreshold), params_->get(CompRatio),
                    params_->get(CompAttack), params_->get(CompRelease),
                    params_->get(CompLevel) / 100.0f, params_->get(CompKnee),
                    params_->get(CompSustain) / 100.0f);
      blendWet(buf, n, params_->get(CompMix) / 100.0f);
          });
          break;
        case kWah:
          runMono(kWah, [&](float* buf) {
      wah_.process(buf, n, params_->get(WahSens) / 100.0f, params_->get(WahAttack),
                   params_->get(WahDecay), params_->get(WahFreq),
                   params_->get(WahReso) / 100.0f, params_->get(WahQ),
                   params_->get(WahRange) / 100.0f);
      blendWet(buf, n, params_->get(WahMix) / 100.0f);
          });
          break;
        case kSwell:
          runMono(kSwell, [&](float* buf) {
      swell_.process(buf, n, params_->get(SwellSens) / 100.0f, params_->get(SwellAttack),
                     params_->get(SwellCurve) / 100.0f, params_->get(SwellLevel) / 100.0f,
                     params_->get(SwellMix) / 100.0f);
      swellEq_.process(buf, n, sr_, 0.0f, params_->get(SwellTreble));
          });
          break;
        case kBooster:
          runMono(kBooster, [&](float* buf) {
      booster_.process(buf, n, params_->get(BoostGain), params_->get(BoostTone) / 100.0f,
                       params_->get(BoostLevel) / 100.0f, params_->get(BoostMix) / 100.0f);
      boosterEq_.process(buf, n, sr_, params_->get(BoostBass), params_->get(BoostTreble));
          });
          break;
        case kPitch:
          runMono(kPitch, [&](float* buf) {
      octaver_.process(buf, n, params_->getType(kTypePitch), params_->get(PitchOct1) / 100.0f,
                       params_->get(PitchOct2) / 100.0f, params_->get(PitchDry) / 100.0f,
                       params_->get(PitchTone) / 100.0f, params_->get(PitchMix) / 100.0f);
      pitchEq_.process(buf, n, sr_, 0.0f, params_->get(PitchTreble));
          });
          break;
        case kHarmonist:
          runMono(kHarmonist, [&](float* buf) {
      harmonist_.process(buf, n, params_->getType(kTypeHarmonist), params_->get(HarmShift),
                         params_->get(HarmMix) / 100.0f, params_->get(HarmFeedback) / 100.0f,
                         params_->get(HarmVoice) / 100.0f);
      harmonistEq_.process(buf, n, sr_, params_->get(HarmBass), params_->get(HarmTreble));
          });
          break;
        case kDrive:
          runMono(kDrive, [&](float* buf) {
      drive_.updateTone(params_->get(DriveBass), params_->get(DriveMiddle),
                        params_->get(DriveTreble), params_->get(DrivePresence));
      drive_.process(buf, n, params_->getType(kTypeDrive), params_->get(DriveGain) / 100.0f,
                     params_->get(DriveVolume) / 100.0f);
      blendWet(buf, n, params_->get(DriveMix) / 100.0f);
          });
          break;
        case kDist:
          runMono(kDist, [&](float* buf) {
      dist_.updateTone(params_->get(DistTone), params_->get(DistBite));
      dist_.updateExtra(params_->get(DistBass), params_->get(DistMid), params_->get(DistTreble),
                        params_->get(DistPresence) / 100.0f, params_->get(DistSustain) / 100.0f,
                        params_->get(DistGate) / 100.0f);
      dist_.process(buf, n, params_->getType(kTypeDist), params_->get(DistGain) / 100.0f,
                    params_->get(DistLevel) / 100.0f, params_->get(DistMix) / 100.0f);
          });
          break;
        case kFuzz:
          runMono(kFuzz, [&](float* buf) {
      fuzz_.updateTone(params_->get(FuzzTone));
      fuzz_.process(buf, n, params_->getType(kTypeFuzz), params_->get(FuzzGain) / 100.0f,
                    params_->get(FuzzBias) / 100.0f, params_->get(FuzzLevel) / 100.0f,
                    params_->get(FuzzMix) / 100.0f);
      fuzzEq_.process(buf, n, sr_, params_->get(FuzzBass), 0.0f);
          });
          break;
        case kPreamp:
          runMono(kPreamp, [&](float* buf) {
      preamp_.updateTone(params_->get(PreampBass), params_->get(PreampMiddle),
                         params_->get(PreampTreble));
      preamp_.process(buf, n, params_->getType(kTypePreamp), params_->get(PreampGain) / 100.0f,
                      params_->get(PreampLevel) / 100.0f);
      blendWet(buf, n, params_->get(PreampMix) / 100.0f);
          });
          break;
        case kEq:
          runMono(kEq, [&](float* buf) {
      eq_.update(params_->get(EqBass), params_->get(EqLowMid), params_->get(EqMid),
                 params_->get(EqHighMid), params_->get(EqTreble), params_->get(EqFreq),
                 params_->get(EqQ), params_->get(EqSub), params_->get(EqPresence),
                 params_->get(EqAir));
      eq_.process(buf, n, params_->get(EqLevel) / 100.0f);
          });
          break;
        case kCab:
          runMono(kCab, [&](float* buf) {
      cab_.update(params_->get(CabLowCut), params_->get(CabHighCut),
                  params_->get(CabPresence) / 100.0f, params_->get(CabReso) / 100.0f,
                  params_->get(CabMic) / 100.0f, params_->get(CabSize),
                  params_->get(CabMicType), params_->get(CabMicDist), params_->get(CabRoom));
      cab_.process(buf, n, params_->getType(kTypeCab), params_->get(CabLevel) / 100.0f,
                   params_->get(CabMix) / 100.0f);
          });
          break;
        case kChorus:
          runMono(kChorus, [&](float* buf) {
      chorus_.updateTone(params_->get(ChorusTone) / 100.0f);
      chorus_.process(buf, n, params_->get(ChorusRate), params_->get(ChorusDepth) / 100.0f,
                      params_->get(ChorusWidth) / 100.0f, params_->get(ChorusMix) / 100.0f,
                      params_->get(ChorusDelay), params_->get(ChorusDetune),
                      params_->get(ChorusFeedback) / 100.0f);
          });
          break;
        case kFlanger:
          runMono(kFlanger, [&](float* buf) {
      flanger_.process(buf, n, params_->get(FlangerRate), params_->get(FlangerDepth) / 100.0f,
                       params_->get(FlangerFeedback) / 100.0f,
                       params_->get(FlangerManual) / 100.0f, params_->get(FlangerMix) / 100.0f,
                       params_->get(FlangerDelay), params_->get(FlangerReso) / 100.0f,
                       params_->get(FlangerWidth) / 100.0f, params_->get(FlangerWave) / 100.0f);
          });
          break;
        case kPhaser:
          runMono(kPhaser, [&](float* buf) {
      phaser_.process(buf, n, params_->get(PhaserRate), params_->get(PhaserDepth) / 100.0f,
                      params_->get(PhaserFeedback) / 100.0f, params_->get(PhaserStages),
                      params_->get(PhaserMix) / 100.0f, params_->get(PhaserCenter),
                      params_->get(PhaserReso) / 100.0f, params_->get(PhaserWidth) / 100.0f,
                      params_->get(PhaserStereo) / 100.0f);
          });
          break;
        case kTremolo:
          runMono(kTremolo, [&](float* buf) {
      tremolo_.process(buf, n, params_->get(TremoloRate), params_->get(TremoloDepth) / 100.0f,
                       params_->get(TremoloShape) / 100.0f, params_->get(TremoloStereo) / 100.0f,
                       params_->get(TremoloMix) / 100.0f, params_->get(TremoSymmetry) / 100.0f,
                       params_->get(TremoPhase), params_->get(TremoOffset) / 100.0f);
          });
          break;
        case kAcoustic:
          runMono(kAcoustic, [&](float* buf) {
      acoustic_.update(params_->get(AcBody) / 100.0f, params_->get(AcTop) / 100.0f,
                       params_->get(AcReso) / 100.0f, params_->get(AcBrill) / 100.0f,
                       params_->get(AcTone) / 100.0f);
      acoustic_.process(buf, n, params_->get(AcMix) / 100.0f, params_->get(AcLevel) / 100.0f);
          });
          break;
        case kRingMod:
          runMono(kRingMod, [&](float* buf) {
      ringMod_.updateTone(params_->get(RingTone) / 100.0f);
      ringMod_.process(buf, n, params_->getType(kTypeRing), params_->get(RingFreq),
                       params_->get(RingMix) / 100.0f, params_->get(RingRate),
                       params_->get(RingDepth) / 100.0f, params_->get(RingIntensity) / 100.0f,
                       params_->get(RingReso) / 100.0f);
          });
          break;
        case kBitcrush:
          runMono(kBitcrush, [&](float* buf) {
      bitcrush_.updateFilter(params_->getType(kTypeCrush), params_->get(CrushFilter) / 100.0f);
      bitcrush_.process(buf, n, params_->getType(kTypeCrush), params_->get(CrushBits) / 100.0f,
                        params_->get(CrushRate) / 100.0f, params_->get(CrushMix) / 100.0f);
          });
          break;
        case kGraphicEq:
          runMono(kGraphicEq, [&](float* buf) {
      graphic_.update(params_->get(Eq7B63), params_->get(Eq7B160), params_->get(Eq7B400),
                      params_->get(Eq7B1k), params_->get(Eq7B2k5), params_->get(Eq7B6k3),
                      params_->get(Eq7B12k));
      graphic_.process(buf, n, params_->get(Eq7Level) / 100.0f);
          });
          break;
        case kSpring:
          runMono(kSpring, [&](float* buf) {
      spring_.process(buf, n, params_->getType(kTypeSpring), params_->get(SpringDwell) / 100.0f,
                      params_->get(SpringTone) / 100.0f, params_->get(SpringMix) / 100.0f,
                      params_->get(SpringSplash) / 100.0f);
          });
          break;
        default:
          break;
      }
    }

    // ---- the noise the shapers made
    //
    // Every expander before this point works at the level the ADC handed us, so it can only
    // clean what arrives. A fuzz with 40 dB of gain lifts that residual straight back into
    // the room: measured with a -40 dBFS mains hum and -55 dBFS hiss, the tail after a note
    // sat at -39 dBFS behind the fuzz and -41 dBFS behind the distortion, while the clean
    // chain held -62 dBFS. No output-side floor tracker can tell that residual from a quiet
    // passage - a ceiling low enough to catch it also ducks a softly played note - so the
    // stage is keyed from the *guitar* instead: it follows the gain the input expander is
    // holding, and mutes the pedal lane exactly while the input is silent. Nothing about a
    // note changes, because the input expander is open for as long as a note sounds.
    if (noiseMode > 0) {
      const float keyDb = linToDb(floor_.gain());
      const float keyTarget = clampf((keyDb + 30.0f) / 24.0f, 0.0f, 1.0f);
      const float keyCoef = std::exp(-static_cast<float>(n) / (0.030f * sr_));
      if (driveFloorFreeze_ > 0) {
        driveFloorFreeze_ -= n;
      } else {
        driveFloorMix_ = flushDenorm(keyTarget + keyCoef * (driveFloorMix_ - keyTarget));
      }
      for (int i = 0; i < n; ++i) a_[i] = flushDenorm(a_[i] * driveFloorMix_);
    }

    // ---- stereo time-based effects (dry always passes, wet trails out on bypass)
    mixDelay_.setTarget(params_->isOn(kDelay) ? params_->get(DelayMix) / 100.0f : 0.0f,
                        params_->isOn(kDelay) ? 0.25f : 1.2f, sr_);
    mixTape_.setTarget(params_->isOn(kTapeEcho) ? params_->get(TapeMix) / 100.0f : 0.0f,
                       params_->isOn(kTapeEcho) ? 0.25f : 1.2f, sr_);
    mixReverb_.setTarget(params_->isOn(kReverb) ? params_->get(ReverbMix) / 100.0f : 0.0f,
                         params_->isOn(kReverb) ? 0.25f : 1.2f, sr_);

    // A time effect that is switched off keeps its loop running, so its tail would
    // be waiting the next time the module is switched on. Once the wet has faded to
    // zero, empty the line exactly once.
    if (params_->isOn(kDelay)) {
      delayDirty_ = true;
    } else if (delayDirty_ && mixDelay_.value() <= 0.0001f) {
      delay_.reset();
      delayDirty_ = false;
    }
    if (params_->isOn(kTapeEcho)) {
      tapeDirty_ = true;
    } else if (tapeDirty_ && mixTape_.value() <= 0.0001f) {
      tape_.reset();
      tapeDirty_ = false;
    }
    if (params_->isOn(kReverb)) {
      reverbDirty_ = true;
    } else if (reverbDirty_ && mixReverb_.value() <= 0.0001f) {
      reverb_.reset();
      reverbDirty_ = false;
    }

    // Mono chain feeds both sides; the time effects create the stereo image.
    std::copy(a_.begin(), a_.begin() + n, modL_.data());
    std::copy(a_.begin(), a_.begin() + n, modR_.data());

    // ---- stereo modulation pedals: each side gets its own LFO phase
    runStereo(kVibrato, [&](float* l, float* r) {
      vibrato_.process(l, r, n, params_->get(VibRate), params_->get(VibDepth) / 100.0f,
                       params_->get(VibShape) / 100.0f, params_->get(VibStereo) / 100.0f,
                       params_->get(VibMix) / 100.0f);
    });
    runStereo(kRotary, [&](float* l, float* r) {
      rotary_.process(l, r, n, params_->getType(kTypeRotary), params_->get(RotSlow),
                      params_->get(RotFast), params_->get(RotAccel) / 100.0f,
                      params_->get(RotDepth) / 100.0f, params_->get(RotBalance) / 100.0f,
                      params_->get(RotWidth) / 100.0f, params_->get(RotMix) / 100.0f);
    });

    delay_.setWidth(params_->get(DelayWidth) / 100.0f);
    delay_.process(modL_.data(), modR_.data(), n, params_->getType(kTypeDelay),
                   params_->get(DelayTime), params_->get(DelayFeedback) / 100.0f,
                   params_->get(DelayTone) / 100.0f, params_->get(DelayMod) / 100.0f,
                   mixDelay_, dlyL_.data(), dlyR_.data());

    tape_.process(dlyL_.data(), dlyR_.data(), n, params_->getType(kTypeTape),
                  params_->get(TapeTime), params_->get(TapeFlutter) / 100.0f,
                  params_->get(TapeFeedback) / 100.0f, mixTape_);
    if (params_->isOn(kTapeEcho)) {
      tapeEqL_.process(dlyL_.data(), n, sr_, params_->get(TapeBass), params_->get(TapeTreble));
      tapeEqR_.process(dlyR_.data(), n, sr_, params_->get(TapeBass), params_->get(TapeTreble));
    }

    reverb_.setShape(params_->get(ReverbLowCut) / 100.0f, params_->get(ReverbWidth) / 100.0f);
    reverb_.process(dlyL_.data(), dlyR_.data(), n, params_->getType(kTypeReverb),
                    params_->get(ReverbDecay), params_->get(ReverbPreDelay),
                    params_->get(ReverbTone) / 100.0f, mixReverb_, modL_.data(),
                    modR_.data());

    // ---- output maximizer (LM-1), linked stereo, ahead of the master volume
    bypass_[kMaximizer].setTarget(params_->isOn(kMaximizer) ? 1.0f : 0.0f, 0.02f, sr_);
    std::copy(modL_.begin(), modL_.begin() + n, limDryL_.begin());
    std::copy(modR_.begin(), modR_.begin() + n, limDryR_.begin());
    maximizer_.process(modL_.data(), modR_.data(), n, params_->getType(kTypeMaximizer),
                       params_->get(MaxThreshold), params_->get(MaxCeiling),
                       params_->get(MaxRelease), params_->get(MaxGain));
    for (int i = 0; i < n; ++i) {
      const float m = bypass_[kMaximizer].next();
      modL_[i] = limDryL_[i] * (1.0f - m) + modL_[i] * m;
      modR_[i] = limDryR_[i] * (1.0f - m) + modR_[i] * m;
    }

    // ---- blend, master, safety limiter
    const float blend = params_->get(MixBlend) / 100.0f;
    // Unity at 100 %: the earlier 2.5x "loudness" boost drove the limiter into
    // saturation and made every patch sound crushed.
    const float master = clampf(params_->get(MasterVol) / 100.0f, 0.0f, 1.0f);
    const float phones = 0.5f + params_->get(PhoneVol) / 100.0f * 0.7f;
    // Preset trim: measured per patch against an RMS target *and* a peak ceiling, so
    // no patch asks the limiter for headroom. The window is wide because one family
    // can sit 10 dB off the rest; the measurement, not the recipe, sets the level.
    const float presetTrim = dbToLin(
        clampf(params_->presetTrimDb.load(std::memory_order_relaxed), -24.0f, 12.0f));
    masterGain_.setTarget(master * phones * presetTrim, 0.05f, sr_);
    const bool limiter = params_->limiter.load(std::memory_order_relaxed);
    const bool muted = params_->muted.load(std::memory_order_relaxed);
    muteGain_.setTarget(muted ? 0.0f : 1.0f, 0.01f, sr_);

    for (int i = 0; i < n; ++i) {
      const float wetL = modL_[i] * blend + dry_[i] * (1.0f - blend);
      const float wetR = modR_[i] * blend + dry_[i] * (1.0f - blend);
      float resetGain = 1.0f;
      if (resetState_ == kResetFadeOut) {
        resetGain = static_cast<float>(resetFade_) / kResetFadeSamples;
        if (--resetFade_ <= 0) {
          clearTails();
          resetState_ = kResetHold;
          resetFade_ = kResetHoldSamples;
        }
      } else if (resetState_ == kResetHold) {
        resetGain = 0.0f;
        if (--resetFade_ <= 0) {
          resetState_ = kResetFadeIn;
          resetFade_ = kResetInSamples;
        }
      } else if (resetState_ == kResetFadeIn) {
        resetGain = 1.0f - static_cast<float>(resetFade_) / kResetInSamples;
        if (--resetFade_ <= 0) resetState_ = kResetIdle;
      }
      const float g = masterGain_.next() * muteGain_.next() * resetGain;
      // DC blocker on the way out: a patch that carries offset would thump the
      // amp and eat headroom, and the speaker would read it as a hum.
      const float dcL = dcOut_.process(wetL * g);
      const float dcR = dcOut_.process(wetR * g);
      // The limiter is transparent below the knee, so clean patches stay clean.
      float l = limiter ? softLimit(dcL) : clampf(dcL, -1.0f, 1.0f);
      float r = limiter ? softLimit(dcR) : clampf(dcR, -1.0f, 1.0f);
      if (!std::isfinite(l)) l = 0.0f;
      if (!std::isfinite(r)) r = 0.0f;
      outL[i] = flushDenorm(l);
      outR[i] = flushDenorm(r);
      const float abs = std::max(std::fabs(outL[i]), std::fabs(outR[i]));
      if (abs > outputPeak_) outputPeak_ = abs;
    }
  }

  /** Input guard: unity below 0.90, then a tanh shoulder that tops out at 0.995. */
  static inline float inputGuard(float x) {
    const float a = std::fabs(x);
    if (a <= 0.90f) return x;
    const float shaped = 0.90f + 0.095f * std::tanh((a - 0.90f) / 0.10f);
    return x < 0.0f ? -shaped : shaped;
  }

  /** Unity up to the knee, then a tanh shoulder that tops out at -0.7 dBFS. */
  static inline float softLimit(float x) {
    constexpr float kKnee = 0.80f;
    constexpr float kCeiling = 0.92f;
    const float a = std::fabs(x);
    if (a <= kKnee) return x;
    const float over = (a - kKnee) / (kCeiling - kKnee);
    const float shaped = kKnee + (kCeiling - kKnee) * std::tanh(over);
    return x < 0.0f ? -shaped : shaped;
  }

  /**
   * Asks the audio thread to empty every delay, reverb and shaper state.
   *
   * A preset change moves dozens of knobs at once, so the old patch's tail kept
   * ringing over the new one ("berekor") and the jump in every filter coefficient
   * clicked. The reset runs behind a short fade: down, clear, up. Never call the
   * clear from the UI thread - it would tear a block in half.
   */
  void requestSoftReset() { softResetPending_.store(true, std::memory_order_release); }

  /**
   * Installs a user cabinet impulse. Called from the audio thread only, at a block
   * boundary: the partition spectra are built here (a few hundred microseconds) and the
   * pending copy is never touched again, so the UI thread cannot tear it.
   */
  bool setCabIr(const float* taps, int count, float sourceRate) {
    return cab_.setImpulse(taps, count, sourceRate);
  }
  void clearCabIr() { cab_.clearImpulse(); }
  void useCabIr(bool on) { cab_.useImpulse(on); }
  bool cabHasIr() const { return cab_.hasImpulse(); }
  bool cabUsesIr() const { return cab_.usesImpulse(); }

  void resetMeters() {
    inputPeak_ = 0.0f;
    outputPeak_ = 0.0f;
  }

  float inputPeak() const { return inputPeak_; }
  float outputPeak() const { return outputPeak_; }
  /** How much of the hum bank is engaged, 0..1: the diagnostics page reads this. */
  float humMix() const { return humMix_; }
  /** The floor the low-band (wind) expander is holding, in dBFS. */
  float lowFloorDb() const { return lowFloor_.floorDb(); }
  /** How far the post-drive stage has faded the pedal lane: 1.0 open, 0 with it muted. */
  float driveFloorGain() const { return driveFloorMix_; }
  float denoiseGain(int band) const { return denoise_.bandGain(band); }
  float denoiseFloorDb(int band) const { return denoise_.bandFloorDb(band); }
  float lowGain() const { return lowFloor_.gain(); }
  float expanderGain() const { return floor_.gain(); }
  bool gateOpen() const { return gate_.isOpen(); }
  /** Mains frequency the input is notching, or 0 while the detector has no opinion. */
  float humHz() const { return humDetect_.detectedHz(); }
  /** How hard the input clip guard is pulling the gain back, in dB (0 = not at all). */
  float inputTrimGuardDb() const { return clipGuard_.trimDb(); }
  float noiseFloorDb() const { return floor_.floorDb(); }
  int clickRepairs() const { return clicks_.repairs(); }
  float gateEnvDbg() const { return gate_.envDbg(); }
  float gainReductionDb() const { return comp_.gainReductionDb(); }
  float pitchHz() const { return pitch_.frequency(); }
  float pitchConfidence() const { return pitch_.confidence(); }
  void pluck(float freq) { demo_.pluck(freq); }

  ParamStore* params_ = nullptr;

 private:
  // Crossfades a processed block back towards *its own* input (a_), so a MIX pot
  // blends the pedal with the signal arriving at that pedal, not with the raw
  // guitar. Blending with the raw input made every mix knob sound broken.
  void blendWet(float* buf, int n, float mix) {
    const float m = clampf(mix, 0.0f, 1.0f);
    if (m >= 0.999f) return;
    for (int i = 0; i < n; ++i) buf[i] = a_[i] * (1.0f - m) + buf[i] * m;
  }

  /**
   * Stereo sibling of runMono, for the pedals that must move both channels on
   * their own phase (vibrato, rotary). A pedal that is fully bypassed is skipped
   * entirely, so an OFF pedal costs nothing.
   */
  template <typename Fn>
  void runStereo(int module, Fn&& fn) {
    const bool on = params_->isOn(module);
    bypass_[module].setTarget(on ? 1.0f : 0.0f, 0.02f, sr_);
    if (!on && bypass_[module].value() <= 0.0001f) return;
    std::copy(modL_.begin(), modL_.begin() + curN_, srDryL_.begin());
    std::copy(modR_.begin(), modR_.begin() + curN_, srDryR_.begin());
    fn(modL_.data(), modR_.data());
    SmoothedValue& g = bypass_[module];
    for (int i = 0; i < curN_; ++i) {
      const float m = g.next();
      modL_[i] = srDryL_[i] * (1.0f - m) + modL_[i] * m;
      modR_[i] = srDryR_[i] * (1.0f - m) + modR_[i] * m;
    }
  }

  template <typename Fn>
  void runMono(int module, Fn&& fn) {
    const bool on = params_->isOn(module);
    bypass_[module].setTarget(on ? 1.0f : 0.0f, 0.02f, sr_);
    const float target = on ? 1.0f : 0.0f;
    std::copy(a_.begin(), a_.begin() + curN_, b_.begin());
    fn(b_.data());
    SmoothedValue& g = bypass_[module];
    if (g.value() == target && g.target() == target) {
      if (target >= 0.999f) std::copy(b_.begin(), b_.begin() + curN_, a_.begin());
      return;
    }
    for (int i = 0; i < curN_; ++i) {
      const float m = g.next();
      a_[i] = a_[i] * (1.0f - m) + b_[i] * m;
    }
  }

 private:
  float sr_ = 48000.0f;
  int maxBlock_ = 512;
  int curN_ = 0;

  std::vector<float> a_, b_, dry_, modL_, modR_, dlyL_, dlyR_, limDryL_, limDryR_;
  std::vector<float> srDryL_, srDryR_;

  Gate gate_;
  AdaptiveFloor floor_;
  // Wind, breath and handling noise live under the guitar. The band below 150 Hz is
  // expanded on its own so a rumble is buried while a low E (82 Hz) passes untouched.
  Biquad windLp_;
  AdaptiveFloor lowFloor_;
  MultibandDenoise denoise_;
  int denoiseFreeze_ = 0;
  // Post-drive mute, keyed from the input expander: the high-gain pedals amplify whatever
  // the input stage left, and only the guitar's own level can tell that from a quiet note.
  float driveFloorMix_ = 1.0f;
  int driveFloorFreeze_ = 0;
  std::vector<float> low_;
  HumDetector humDetect_;
  ClickGuard clicks_;
  ClipGuard clipGuard_;
  Swell swell_;
  Booster booster_;
  Compressor comp_;
  Wah wah_;
  Drive drive_;
  Distortion dist_;
  Fuzz fuzz_;
  PedalEq swellEq_, boosterEq_, fuzzEq_, pitchEq_, harmonistEq_, tapeEqL_, tapeEqR_;
  Preamp preamp_;
  Cab cab_;
  Eq eq_;
  Harmonist harmonist_;
  Chorus chorus_;
  Flanger flanger_;
  Phaser phaser_;
  Tremolo tremolo_;
  Octaver octaver_;
  SpringReverb spring_;
  Delay delay_;
  TapeEcho tape_;
  Reverb reverb_;
  RingMod ringMod_;
  Bitcrush bitcrush_;
  GraphicEq graphic_;
  Maximizer maximizer_;
  Vibrato vibrato_;
  Rotary rotary_;
  Acoustic acoustic_;
  PitchDetector pitch_;
  DemoString demo_;

  /** Mains hum is a harmonic series, not a single tone: 50..600 Hz (60..720 at 60 Hz). */
  static constexpr int kHumNotches = 12;
  Biquad hum_[kHumNotches];
  Biquad humHp_, rumble_, dc_, dcOut_;
  DelayLine xDelay_;

  SmoothedValue bypass_[kModuleCount];
  SmoothedValue mixDelay_, mixTape_, mixReverb_, masterGain_, muteGain_;

  float inputPeak_ = 0.0f, outputPeak_ = 0.0f;
  float humMix_ = 0.0f;
  int humHold_ = 0;
  bool delayDirty_ = false, tapeDirty_ = false, reverbDirty_ = false;

  // ---- soft reset (fade out, clear the tails, fade in)
  enum ResetState { kResetIdle = 0, kResetFadeOut, kResetHold, kResetFadeIn };
  std::atomic<bool> softResetPending_{false};
  int resetState_ = kResetIdle;
  int resetFade_ = 0;
  // 6 ms down, 20 ms of silence for the UI to write the new patch, 10 ms up. The
  // hold is what makes a preset change silent while the knobs jump.
  static constexpr int kResetFadeSamples = 288;   // 6 ms at 48 kHz
  static constexpr int kResetHoldSamples = 960;   // 20 ms
  static constexpr int kResetInSamples = 480;     // 10 ms

  void clearTails() {
    delay_.reset();
    tape_.reset();
    reverb_.reset();
    spring_.reset();
    octaver_.reset();
    harmonist_.reset();
    ringMod_.reset();
    bitcrush_.reset();
    graphic_.reset();
    maximizer_.reset();
    vibrato_.reset();
    rotary_.reset();
    acoustic_.reset();
    chorus_.reset();
    flanger_.reset();
    phaser_.reset();
    drive_.reset();
    dist_.reset();
    fuzz_.reset();
    preamp_.reset();
    cab_.reset();
    eq_.reset();
    for (int i = 0; i < kHumNotches; ++i) hum_[i].reset();
    humHp_.reset();
    rumble_.reset();
    dc_.reset();
    dcOut_.reset();
    floor_.prepare(sr_);
    gate_.prepare(sr_);
    clicks_.prepare(sr_);
  }
};

}  // namespace am
