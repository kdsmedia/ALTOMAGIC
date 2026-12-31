// JNI surface for the Kotlin layer. Param ids follow dsp/Params.h ordering.
#include <jni.h>

#include <algorithm>

#include "AudioEngine.h"
#include "dsp/Params.h"
#include "dsp/PedalStrip.h"

using am::AudioEngine;

namespace {

/** A destroyed engine leaves a null handle behind; a JNI call that arrives afterwards
 *  used to dereference it and take the process down. */
AudioEngine* engine(jlong handle) {
  return handle == 0 ? nullptr : reinterpret_cast<AudioEngine*>(handle);
}

int paramIdFor(int module, int param) {
  if (module < 0 || module >= am::kModuleCount) return -1;
  if (param < 0 || param >= am::kParamCount[module]) return -1;
  return am::kBase[module] + param;
}

}  // namespace

extern "C" {

JNIEXPORT jlong JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeCreate(JNIEnv*, jobject) {
  return reinterpret_cast<jlong>(new AudioEngine());
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeDestroy(JNIEnv*, jobject, jlong handle) {
  if (engine(handle) == nullptr) return;
  delete engine(handle);
}

JNIEXPORT jint JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeStart(
    JNIEnv*, jobject, jlong handle, jint sampleRate, jint framesPerBurst, jboolean wantInput) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return -1;
  return e->start(sampleRate, framesPerBurst, wantInput == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeStop(JNIEnv*, jobject, jlong handle) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->stop();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetParam(
    JNIEnv*, jobject, jlong handle, jint module, jint param, jfloat value) {
  AudioEngine* e = engine(handle);
  const int id = paramIdFor(module, param);
  if (e != nullptr && id >= 0) {
    e->params.value[id].store(value, std::memory_order_relaxed);
  } else if (e != nullptr && module >= 0 && module < am::kModuleCount) {
    const int extra = param - am::kParamCount[module];
    if (extra >= 0 && extra < 8) e->params.strip[module][extra].store(value, std::memory_order_relaxed);
  }
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetStrip(
    JNIEnv*, jobject, jlong handle, jint module, jint slot, jfloat value) {
  AudioEngine* e = engine(handle);
  if (e != nullptr && module >= 0 && module < am::kModuleCount && slot >= 0 &&
      slot < am::kStripSlots) {
    e->params.strip[module][slot].store(value, std::memory_order_relaxed);
  }
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetEnabled(
    JNIEnv*, jobject, jlong handle, jint module, jboolean enabled) {
  AudioEngine* e = engine(handle);
  if (e != nullptr && module >= 0 && module < am::kModuleCount) {
    e->params.enabled[module].store(enabled == JNI_TRUE);
  }
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetType(
    JNIEnv*, jobject, jlong handle, jint slot, jint type) {
  AudioEngine* e = engine(handle);
  if (e != nullptr && slot >= 0 && slot < am::kTypeCount) e->params.type[slot].store(type);
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetTempo(JNIEnv*, jobject, jlong handle,
                                                               jfloat bpm) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.tempo.store(bpm);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetMute(
    JNIEnv*, jobject, jlong handle, jboolean muted) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.muted.store(muted == JNI_TRUE);
}

// The order arrives as the pedal ids in the sequence the player wants. ParamStore
// copies them into the idle buffer and flips the index, so this call never blocks the
// audio thread and never tears a block apart mid-walk.
JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetChainOrder(
    JNIEnv* env, jobject, jlong handle, jintArray order) {
  if (order == nullptr) return;
  const jsize n = env->GetArrayLength(order);
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  jint ids[am::kModuleCount];
  const jsize copy = n < am::kModuleCount ? n : am::kModuleCount;
  env->GetIntArrayRegion(order, 0, copy, ids);
  e->params.setChainOrder(ids, copy);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetPresetTrim(
    JNIEnv*, jobject, jlong handle, jfloat db) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.presetTrimDb.store(db, std::memory_order_relaxed);
}

// Only flags the request: the fade-out, the tail clear and the fade-in all run on
// the audio thread, so a preset change never cuts a block in half.
JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSoftReset(
    JNIEnv*, jobject, jlong handle) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->chain.requestSoftReset();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetHum(
    JNIEnv*, jobject, jlong handle, jboolean enabled, jfloat freq, jfloat depth,
    jboolean pinned) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.humNotch.store(enabled == JNI_TRUE);
  e->params.humFreq.store(freq);
  e->params.humDepth.store(depth);
  e->params.humPinned.store(pinned == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetRumble(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.rumble.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetNoiseMode(
    JNIEnv*, jobject, jlong handle, jint mode) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.noiseMode.store(mode < 0 ? 0 : (mode > 3 ? 3 : static_cast<int>(mode)));
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetWindMode(
    JNIEnv*, jobject, jlong handle, jint mode) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.windMode.store(mode < 0 ? 0 : (mode > 2 ? 2 : static_cast<int>(mode)));
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetLimiter(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.limiter.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetCrosstalk(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.crosstalk.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetDemoSource(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.demoSource.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetTuner(
    JNIEnv*, jobject, jlong handle, jboolean active) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->params.tunerActive.store(active == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativePluck(
    JNIEnv*, jobject, jlong handle, jfloat freq) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->chain.pluck(freq);
}

JNIEXPORT jfloat JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeNoiseFloorDb(
    JNIEnv*, jobject, jlong handle) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return 0.0f;
  return e->chain.noiseFloorDb();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeGetMeters(
    JNIEnv* env, jobject, jlong handle, jfloatArray out) {
  AudioEngine* e = engine(handle);
  if (e == nullptr || out == nullptr || env->GetArrayLength(out) < 13) return;
  const float values[13] = {
      e->chain.inputPeak(),  e->chain.outputPeak(), e->chain.gainReductionDb(),
      e->chain.gateOpen() ? 1.0f : 0.0f, e->chain.pitchHz(), e->chain.pitchConfidence(),
      e->latencyMs(), static_cast<float>(e->sampleRate()), static_cast<float>(e->xruns()),
      e->hasInput() ? 1.0f : 0.0f, e->roundTripMs(),
      static_cast<float>(e->inputDeviceId()), static_cast<float>(e->outputDeviceId()),
  };
  env->SetFloatArrayRegion(out, 0, 13, values);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetDevices(
    JNIEnv*, jobject, jlong handle, jint inDevice, jint outDevice) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->setDeviceIds(inDevice, outDevice);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetHeadsetOnly(
    JNIEnv*, jobject, jlong handle, jboolean on) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->setHeadsetOnly(on == JNI_TRUE);
}

JNIEXPORT jint JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeGetSpectrum(
    JNIEnv* env, jobject, jlong handle, jfloatArray out) {
  AudioEngine* e = engine(handle);
  if (e == nullptr || out == nullptr) return 0;
  const jsize room = env->GetArrayLength(out);
  const int want = static_cast<int>(std::min<jsize>(room, am::SpectrumAnalyzer::kValues));
  if (want <= 0) return 0;
  float values[am::SpectrumAnalyzer::kValues] = {0.0f};
  const int got = e->spectrum.read(values, want);
  env->SetFloatArrayRegion(out, 0, got, values);
  return got;
}

JNIEXPORT jboolean JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetCabIr(
    JNIEnv* env, jobject, jlong handle, jfloatArray taps, jfloat sourceRate) {
  AudioEngine* e = engine(handle);
  if (e == nullptr || taps == nullptr) return JNI_FALSE;
  const jsize n = env->GetArrayLength(taps);
  if (n < 8) return JNI_FALSE;
  // One allocation on the JNI thread; the engine copies again under its own lock.
  std::vector<float> buf(static_cast<size_t>(n));
  env->GetFloatArrayRegion(taps, 0, n, buf.data());
  if (env->ExceptionCheck()) {
    env->ExceptionClear();
    return JNI_FALSE;
  }
  return e->setCabIr(buf.data(), static_cast<int>(n), sourceRate) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeClearCabIr(
    JNIEnv*, jobject, jlong handle) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->clearCabIr();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetCabIrEnabled(
    JNIEnv*, jobject, jlong handle, jboolean on) {
  AudioEngine* e = engine(handle);
  if (e == nullptr) return;
  e->setCabIrEnabled(on == JNI_TRUE);
}

}  // extern "C"
