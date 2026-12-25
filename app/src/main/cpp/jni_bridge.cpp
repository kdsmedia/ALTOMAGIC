// JNI surface for the Kotlin layer. Param ids follow dsp/Params.h ordering.
#include <jni.h>

#include "AudioEngine.h"
#include "dsp/Params.h"

using am::AudioEngine;

namespace {

AudioEngine* engine(jlong handle) { return reinterpret_cast<AudioEngine*>(handle); }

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
  delete engine(handle);
}

JNIEXPORT jint JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeStart(
    JNIEnv*, jobject, jlong handle, jint sampleRate, jint framesPerBurst, jboolean wantInput) {
  return engine(handle)->start(sampleRate, framesPerBurst, wantInput == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeStop(JNIEnv*, jobject, jlong handle) {
  engine(handle)->stop();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetParam(
    JNIEnv*, jobject, jlong handle, jint module, jint param, jfloat value) {
  const int id = paramIdFor(module, param);
  if (id >= 0) engine(handle)->params.value[id].store(value, std::memory_order_relaxed);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetEnabled(
    JNIEnv*, jobject, jlong handle, jint module, jboolean enabled) {
  if (module >= 0 && module < am::kModuleCount) {
    engine(handle)->params.enabled[module].store(enabled == JNI_TRUE);
  }
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetType(
    JNIEnv*, jobject, jlong handle, jint slot, jint type) {
  if (slot >= 0 && slot < am::kTypeCount) engine(handle)->params.type[slot].store(type);
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetTempo(JNIEnv*, jobject, jlong handle,
                                                               jfloat bpm) {
  engine(handle)->params.tempo.store(bpm);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetMute(
    JNIEnv*, jobject, jlong handle, jboolean muted) {
  engine(handle)->params.muted.store(muted == JNI_TRUE);
}

// The order arrives as the pedal ids in the sequence the player wants. ParamStore
// copies them into the idle buffer and flips the index, so this call never blocks the
// audio thread and never tears a block apart mid-walk.
JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetChainOrder(
    JNIEnv* env, jobject, jlong handle, jintArray order) {
  if (order == nullptr) return;
  const jsize n = env->GetArrayLength(order);
  jint ids[am::kModuleCount];
  const jsize copy = n < am::kModuleCount ? n : am::kModuleCount;
  env->GetIntArrayRegion(order, 0, copy, ids);
  engine(handle)->params.setChainOrder(ids, copy);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetPresetTrim(
    JNIEnv*, jobject, jlong handle, jfloat db) {
  engine(handle)->params.presetTrimDb.store(db, std::memory_order_relaxed);
}

// Only flags the request: the fade-out, the tail clear and the fade-in all run on
// the audio thread, so a preset change never cuts a block in half.
JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSoftReset(
    JNIEnv*, jobject, jlong handle) {
  engine(handle)->chain.requestSoftReset();
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetHum(
    JNIEnv*, jobject, jlong handle, jboolean enabled, jfloat freq, jfloat depth) {
  engine(handle)->params.humNotch.store(enabled == JNI_TRUE);
  engine(handle)->params.humFreq.store(freq);
  engine(handle)->params.humDepth.store(depth);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetRumble(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  engine(handle)->params.rumble.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetLimiter(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  engine(handle)->params.limiter.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetCrosstalk(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  engine(handle)->params.crosstalk.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetDemoSource(
    JNIEnv*, jobject, jlong handle, jboolean enabled) {
  engine(handle)->params.demoSource.store(enabled == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetTuner(
    JNIEnv*, jobject, jlong handle, jboolean active) {
  engine(handle)->params.tunerActive.store(active == JNI_TRUE);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativePluck(
    JNIEnv*, jobject, jlong handle, jfloat freq) {
  engine(handle)->chain.pluck(freq);
}

JNIEXPORT void JNICALL Java_com_altomedia_altomagic_audio_NativeEngine_nativeGetMeters(
    JNIEnv* env, jobject, jlong handle, jfloatArray out) {
  AudioEngine* e = engine(handle);
  const float values[10] = {
      e->chain.inputPeak(),  e->chain.outputPeak(), e->chain.gainReductionDb(),
      e->chain.gateOpen() ? 1.0f : 0.0f, e->chain.pitchHz(), e->chain.pitchConfidence(),
      e->latencyMs(), static_cast<float>(e->sampleRate()), static_cast<float>(e->xruns()),
      e->hasInput() ? 1.0f : 0.0f,
  };
  env->SetFloatArrayRegion(out, 0, 10, values);
}

}  // extern "C"
