#include "AudioEngine.h"

#include <android/log.h>

#define LOG_TAG "AltomagicEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace am {

namespace {
constexpr int32_t kMaxFrames = 4096;
constexpr int kRingSize = 16384;  // power of two, hard ceiling only
constexpr int kResyncFade = 64;   // short ramp after the ring is re-aligned
}  // namespace

AudioEngine::AudioEngine() {
  chain.params_ = &params;
  chain.prepare(48000.0f, kMaxFrames);
  ring_.resize(kRingSize);
}

AudioEngine::~AudioEngine() { stop(); }

int32_t AudioEngine::start(int32_t sampleRate, int32_t framesPerBurst, bool wantInput) {
  std::lock_guard<std::mutex> lock(mutex_);
  closeStreams();
  requestedSampleRate_ = sampleRate > 0 ? sampleRate : 48000;
  requestedFramesPerBurst_ = framesPerBurst > 0 ? framesPerBurst : 192;
  ring_.resize(kRingSize);

  if (!openOutput()) return -1;
  const bool inputOk = wantInput && openInput();
  ring_.resize(kRingSize);  // drop anything captured while the streams were opening
  resyncFade_ = kResyncFade;
  hasInput_.store(inputOk);
  params.demoSource.store(!inputOk);
  running_.store(true);
  updateLatency();
  LOGI("engine started: %d Hz, input=%d, burst=%d, latency=%.1f ms", sampleRate_.load(),
       inputOk ? 1 : 0, requestedFramesPerBurst_, latencyMs_.load());
  return 0;
}

bool AudioEngine::openOutput() {
  oboe::AudioStreamBuilder builder;
  builder.setDirection(oboe::Direction::Output)
      ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
      ->setSharingMode(oboe::SharingMode::Exclusive)
      ->setFormat(oboe::AudioFormat::Float)
      ->setSampleRate(requestedSampleRate_)
      ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
      ->setChannelCount(oboe::ChannelCount::Stereo)
      ->setFramesPerDataCallback(requestedFramesPerBurst_)
      ->setDataCallback(&outputCallback_)
      ->setErrorCallback(&errorCallback_);

  oboe::Result result = builder.openStream(outputStream_);
  if (result != oboe::Result::OK) {
    builder.setSharingMode(oboe::SharingMode::Shared);
    result = builder.openStream(outputStream_);
  }
  if (result != oboe::Result::OK) {
    LOGW("output stream failed: %s", oboe::convertToText(result));
    return false;
  }

  const int32_t burst = outputStream_->getFramesPerBurst();
  burst_ = std::max(1, burst);
  outputStream_->setBufferSizeInFrames(burst * 2);
  sampleRate_.store(outputStream_->getSampleRate());
  capacity_ = std::max(kMaxFrames, burst * 8);
  monoBuffer_.reset(new float[capacity_]);
  outL_.reset(new float[capacity_]);
  outR_.reset(new float[capacity_]);
  chain.prepare(static_cast<float>(outputStream_->getSampleRate()), capacity_);

  result = outputStream_->requestStart();
  if (result != oboe::Result::OK) {
    LOGW("output requestStart failed: %s", oboe::convertToText(result));
    return false;
  }
  return true;
}

bool AudioEngine::openInput() {
  oboe::AudioStreamBuilder builder;
  builder.setDirection(oboe::Direction::Input)
      ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
      ->setSharingMode(oboe::SharingMode::Exclusive)
      ->setFormat(oboe::AudioFormat::Float)
      ->setSampleRate(sampleRate_.load())
      ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::Medium)
      ->setChannelCount(oboe::ChannelCount::Mono)
      ->setFramesPerDataCallback(std::max(1, requestedFramesPerBurst_))
      ->setInputPreset(oboe::InputPreset::Unprocessed)
      ->setDataCallback(&inputCallback_)
      ->setErrorCallback(&errorCallback_);

  oboe::Result result = builder.openStream(inputStream_);
  if (result != oboe::Result::OK) {
    LOGW("input (unprocessed) failed: %s, retrying voice recognition",
         oboe::convertToText(result));
    builder.setSharingMode(oboe::SharingMode::Shared)
        ->setInputPreset(oboe::InputPreset::VoiceRecognition);
    result = builder.openStream(inputStream_);
  }
  if (result != oboe::Result::OK) {
    LOGW("input stream unavailable: %s", oboe::convertToText(result));
    return false;
  }
  // A large capture buffer is the usual cause of a guitar that answers late, so
  // hold the input to two bursts as well.
  inputStream_->setBufferSizeInFrames(inputStream_->getFramesPerBurst() * 2);
  result = inputStream_->requestStart();
  if (result != oboe::Result::OK) {
    LOGW("input requestStart failed: %s", oboe::convertToText(result));
    inputStream_->close();
    inputStream_.reset();
    return false;
  }
  return true;
}

void AudioEngine::stop() {
  std::lock_guard<std::mutex> lock(mutex_);
  closeStreams();
}

void AudioEngine::closeStreams() {
  running_.store(false);
  if (inputStream_) {
    inputStream_->requestStop();
    inputStream_->close();
    inputStream_.reset();
  }
  if (outputStream_) {
    outputStream_->requestStop();
    outputStream_->close();
    outputStream_.reset();
  }
  hasInput_.store(false);
}

void AudioEngine::updateLatency() {
  if (!outputStream_) return;
  const auto latency = outputStream_->calculateLatencyMillis();
  if (latency) latencyMs_.store(static_cast<float>(latency.value()));
}

void AudioEngine::onInputAudio(const float* data, int32_t numFrames) {
  if (numFrames <= 0) return;
  ring_.writeBlock(data, numFrames);
}

void AudioEngine::onOutputAudio(float* out, int32_t numFrames, int32_t channels) {
  if (numFrames > capacity_) numFrames = capacity_;
  float* mono = monoBuffer_.get();

  // Latency is the ring occupancy, so pin it: anything above the target is stale
  // audio that only adds delay. A short ramp hides the jump.
  const int targetFrames = std::max<int>(numFrames, burst_ * 2);
  const int available = ring_.available();
  // Only re-align on a real overflow: a tight margin made the fade fire every
  // callback, which is heard as a constant warble on top of every effect.
  if (available > targetFrames + burst_ * 4) {
    ring_.drop(available - targetFrames);
    resyncFade_ = kResyncFade;
  }
  const int got = ring_.readBlock(mono, numFrames);
  if (got < numFrames) {
    std::fill(mono + got, mono + numFrames, 0.0f);
    xruns_.fetch_add(1);
  }
  if (resyncFade_ > 0) {
    const int fade = std::min(resyncFade_, numFrames);
    for (int i = 0; i < fade; ++i) mono[i] *= static_cast<float>(i) / fade;
    resyncFade_ -= fade;
  }

  chain.resetMeters();
  chain.process(mono, numFrames, outL_.get(), outR_.get());

  if (channels >= 2) {
    for (int32_t i = 0; i < numFrames; ++i) {
      out[i * 2] = outL_[i];
      out[i * 2 + 1] = outR_[i];
    }
  } else {
    for (int32_t i = 0; i < numFrames; ++i) out[i] = 0.5f * (outL_[i] + outR_[i]);
  }

  if (outputStream_) {
    const auto xruns = outputStream_->getXRunCount();
    if (xruns) {
      xruns_.store(xruns.value());
      // A device that cannot keep up with the requested buffer would crackle on
      // every patch, so grow the buffer instead of dropping frames.
      if (xruns.value() > lastXruns_ + 2 && !growingBuffer_) {
        lastXruns_ = xruns.value();
        const int current = outputStream_->getBufferSizeInFrames();
        const int cap = burst_ * 8;
        if (current < cap) {
          growingBuffer_ = true;
          const int want = std::min(cap, current + burst_ * 2);
          const auto grown = outputStream_->setBufferSizeInFrames(want);
          growingBuffer_ = false;
          if (grown) {
            LOGW("xruns=%d, buffer %d -> %d frames", lastXruns_, current, grown.value());
          }
        }
      }
    }
  }
}

void AudioEngine::onStreamError(oboe::Result error) {
  LOGW("stream error: %s", oboe::convertToText(error));
  if (error == oboe::Result::ErrorDisconnected) {
    start(requestedSampleRate_, requestedFramesPerBurst_, hasInput_.load());
  }
}

}  // namespace am
