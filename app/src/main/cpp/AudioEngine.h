// Oboe engine: a low-latency input stream (TRRS jack) feeds a lock-free ring that
// the output stream pulls from, so the DSP chain runs on the output callback.
#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <condition_variable>
#include <memory>
#include <mutex>
#include <thread>
#include <vector>

#include "dsp/Chain.h"
#include "dsp/Ring.h"
#include "dsp/Spectrum.h"

namespace am {

class AudioEngine {
 public:
  AudioEngine();
  ~AudioEngine();

  int32_t start(int32_t sampleRate, int32_t framesPerBurst, bool wantInput);
  void stop();
  /** Physical endpoints to open on (Java AudioDeviceInfo ids); 0 = system default. */
  void setDeviceIds(int32_t inDevice, int32_t outDevice);
  /** Refuses any stream that would land on the phone's own speaker or microphone: with
   *  this on, a stream without an explicit device id is an error, not a default. */
  void setHeadsetOnly(bool on) { headsetOnly_.store(on, std::memory_order_relaxed); }

  ParamStore params;
  Chain chain;

  /**
   * Queues a user cabinet impulse for the audio thread, which builds the partition
   * spectra at the top of its next block. The copy is guarded because the caller is a JNI
   * thread; the audio thread only ever try_locks, so a load can never stall playback.
   */
  bool setCabIr(const float* taps, int count, float sourceRate);
  void clearCabIr();
  void setCabIrEnabled(bool on);
  /** Feeds the panel's spectrum graph from the processed output. */
  SpectrumAnalyzer spectrum;

  float latencyMs() const { return latencyMs_.load(); }
  /** What the player actually hears: capture + ring + playback, in milliseconds. */
  float roundTripMs() const { return roundTripMs_.load(); }
  int32_t sampleRate() const { return sampleRate_.load(); }
  int32_t xruns() const { return xruns_.load(); }
  bool hasInput() const { return hasInput_.load(); }
  /** Ids of the streams that are actually open, 0 while closed. */
  int32_t inputDeviceId() const;
  int32_t outputDeviceId() const;
  bool running() const { return running_.load(); }

  void onInputAudio(const float* data, int32_t numFrames);
  void onOutputAudio(float* out, int32_t numFrames, int32_t channels);
  void onStreamError(oboe::Result error);

 private:
  class InputCallback : public oboe::AudioStreamDataCallback {
   public:
    explicit InputCallback(AudioEngine* engine) : engine_(engine) {}
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream*, void* audioData,
                                          int32_t numFrames) override {
      engine_->onInputAudio(static_cast<const float*>(audioData), numFrames);
      return oboe::DataCallbackResult::Continue;
    }

   private:
    AudioEngine* engine_;
  };

  class OutputCallback : public oboe::AudioStreamDataCallback {
   public:
    explicit OutputCallback(AudioEngine* engine) : engine_(engine) {}
    oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData,
                                          int32_t numFrames) override {
      engine_->onOutputAudio(static_cast<float*>(audioData), numFrames, stream->getChannelCount());
      return oboe::DataCallbackResult::Continue;
    }

   private:
    AudioEngine* engine_;
  };

  class ErrorCallback : public oboe::AudioStreamErrorCallback {
   public:
    explicit ErrorCallback(AudioEngine* engine) : engine_(engine) {}
    void onErrorAfterClose(oboe::AudioStream*, oboe::Result error) override {
      engine_->onStreamError(error);
    }

   private:
    AudioEngine* engine_;
  };

  void restartLoop();
  void requestRestart();
  /** Waits until no Oboe callback is running, so prepare() cannot free a live buffer. */
  void waitForCallbacks();

  bool openOutput();
  bool openInput();
  void closeStreams();
  void updateLatency();

  std::atomic<bool> headsetOnly_{true};

  std::mutex irMutex_;
  std::vector<float> irTaps_;
  float irRate_ = 48000.0f;
  bool irDirty_ = false;
  bool irWanted_ = false;

  std::mutex mutex_;
  /** Restart requests never run on an Oboe thread: closing and reopening a stream from
   *  inside its own error callback tears down buffers the audio thread is using. */
  std::thread restartThread_;
  std::mutex restartMutex_;
  std::condition_variable restartCv_;
  bool restartWanted_ = false;
  bool shuttingDown_ = false;
  std::shared_ptr<oboe::AudioStream> inputStream_;
  std::shared_ptr<oboe::AudioStream> outputStream_;
  InputCallback inputCallback_{this};
  OutputCallback outputCallback_{this};
  ErrorCallback errorCallback_{this};

  FloatRing ring_;
  std::unique_ptr<float[]> monoBuffer_;
  std::unique_ptr<float[]> outL_;
  std::unique_ptr<float[]> outR_;

  bool wantInput_ = true;
  int32_t requestedSampleRate_ = 48000;
  int32_t requestedFramesPerBurst_ = 192;
  /** Fixed for the life of the object: the audio thread always owns this much. */
  int32_t capacity_ = 0;
  int32_t burst_ = 192;
  /** Fractional read position in the input ring, in absolute samples. */
  double readPos_ = 0.0;
  /** Read rate relative to nominal; the drift controller nudges it by a few ppm. */
  double readRate_ = 1.0;
  int starveFade_ = 0;
  /** Last sample handed to the chain: an underrun holds it instead of stepping to 0. */
  float lastGood_ = 0.0f;

  /** Counts callbacks that are inside the DSP right now. */
  std::atomic<int> activeCallbacks_{0};
  std::atomic<bool> running_{false};
  std::atomic<bool> hasInput_{false};
  std::atomic<float> latencyMs_{0.0f};
  std::atomic<float> roundTripMs_{0.0f};
  /** Ring occupancy in milliseconds, written by the output callback. */
  std::atomic<float> ringMs_{0.0f};
  std::atomic<float> inputLatencyMs_{0.0f};
  std::atomic<int32_t> inputBufferFrames_{0};
  std::atomic<int32_t> wantInDevice_{0};
  std::atomic<int32_t> wantOutDevice_{0};
  std::atomic<int32_t> outputBufferFrames_{0};
  std::atomic<int32_t> sampleRate_{48000};
  std::atomic<int32_t> xruns_{0};
  int32_t lastXruns_ = 0;
  /** Pump ticks since the last xrun; the grown buffer is returned after this many. */
  int calmBlocks_ = 0;
  int latencyTicks_ = 0;
  /** One warning per start when the ring ceiling has to drop audio; a field trace. */
  bool ceilingLogged_ = false;
  bool growingBuffer_ = false;
};

}  // namespace am
