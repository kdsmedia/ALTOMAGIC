#include "AudioEngine.h"

#include <android/log.h>

#define LOG_TAG "AltomagicEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace am {

namespace {
constexpr int32_t kMaxFrames = 4096;
constexpr int kRingSize = 16384;  // power of two, ~340 ms at 48 kHz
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

  const int got = ring_.readBlock(mono, numFrames);
  if (got < numFrames) {
    std::fill(mono + got, mono + numFrames, 0.0f);
    xruns_.fetch_add(1);
  }
  // Keep the buffer near two bursts; drop the excess to limit latency.
  if (ring_.available() > numFrames * 4) ring_.drop(ring_.available() - numFrames * 2);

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
    if (xruns) xruns_.store(xruns.value());
  }
}

void AudioEngine::onStreamError(oboe::Result error) {
  LOGW("stream error: %s", oboe::convertToText(error));
  if (error == oboe::Result::ErrorDisconnected) {
    start(requestedSampleRate_, requestedFramesPerBurst_, hasInput_.load());
  }
}

}  // namespace am
