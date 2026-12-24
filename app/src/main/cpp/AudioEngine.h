// Oboe engine: a low-latency input stream (TRRS jack) feeds a lock-free ring that
// the output stream pulls from, so the DSP chain runs on the output callback.
#pragma once

#include <oboe/Oboe.h>

#include <atomic>
#include <memory>
#include <mutex>
#include <vector>

#include "dsp/Chain.h"

namespace am {

class FloatRing {
 public:
  void resize(int sizePow2) {
    size_ = sizePow2;
    mask_ = size_ - 1;
    data_.assign(size_, 0.0f);
    write_.store(0);
    read_.store(0);
  }
  void writeBlock(const float* src, int n) {
    int w = write_.load(std::memory_order_relaxed);
    for (int i = 0; i < n; ++i) data_[(w + i) & mask_] = src[i];
    write_.store(w + n, std::memory_order_release);
  }
  int available() const {
    return write_.load(std::memory_order_acquire) - read_.load(std::memory_order_relaxed);
  }
  int readBlock(float* dst, int n) {
    int r = read_.load(std::memory_order_relaxed);
    const int avail = write_.load(std::memory_order_acquire) - r;
    const int take = std::min(n, avail);
    for (int i = 0; i < take; ++i) dst[i] = data_[(r + i) & mask_];
    read_.store(r + take, std::memory_order_release);
    return take;
  }
  void drop(int n) { read_.store(read_.load(std::memory_order_relaxed) + n); }

 private:
  std::vector<float> data_;
  int size_ = 0, mask_ = 0;
  std::atomic<int> write_{0};
  std::atomic<int> read_{0};
};

class AudioEngine {
 public:
  AudioEngine();
  ~AudioEngine();

  int32_t start(int32_t sampleRate, int32_t framesPerBurst, bool wantInput);
  void stop();

  ParamStore params;
  Chain chain;

  float latencyMs() const { return latencyMs_.load(); }
  int32_t sampleRate() const { return sampleRate_.load(); }
  int32_t xruns() const { return xruns_.load(); }
  bool hasInput() const { return hasInput_.load(); }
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

  bool openOutput();
  bool openInput();
  void closeStreams();
  void updateLatency();

  std::mutex mutex_;
  std::shared_ptr<oboe::AudioStream> inputStream_;
  std::shared_ptr<oboe::AudioStream> outputStream_;
  InputCallback inputCallback_{this};
  OutputCallback outputCallback_{this};
  ErrorCallback errorCallback_{this};

  FloatRing ring_;
  std::unique_ptr<float[]> monoBuffer_;
  std::unique_ptr<float[]> outL_;
  std::unique_ptr<float[]> outR_;

  int32_t requestedSampleRate_ = 48000;
  int32_t requestedFramesPerBurst_ = 192;
  int32_t capacity_ = 0;
  int32_t burst_ = 192;
  int resyncFade_ = 0;

  std::atomic<bool> running_{false};
  std::atomic<bool> hasInput_{false};
  std::atomic<float> latencyMs_{0.0f};
  std::atomic<int32_t> sampleRate_{48000};
  std::atomic<int32_t> xruns_{0};
  int32_t lastXruns_ = 0;
  bool growingBuffer_ = false;
};

}  // namespace am
