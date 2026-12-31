#include "AudioEngine.h"

#include <android/log.h>

#include <chrono>
#include <thread>

#define LOG_TAG "AltomagicEngine"
#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)

namespace am {

namespace {

/** Marks a callback as in flight for as long as the scope lives. */
class CallbackScope {
 public:
  explicit CallbackScope(std::atomic<int>& counter) : counter_(counter) {
    counter_.fetch_add(1, std::memory_order_acquire);
  }
  ~CallbackScope() { counter_.fetch_sub(1, std::memory_order_release); }

 private:
  std::atomic<int>& counter_;
};

constexpr int32_t kMaxFrames = 4096;
/** Buffers are allocated once at this size and never replaced, so the audio thread can
 *  never be handed a pointer that a restart just freed. */
constexpr int32_t kBufferFrames = 8192;
constexpr int kRingSize = 16384;  // power of two, hard ceiling only
constexpr int kStarveFade = 256;  // cosine ramp after the ring ran dry or re-aligned
/** Hard ceiling on ring occupancy. Anything above this is audio the player would hear
 *  late, so the read pointer is pulled back to the newest samples instead. */
constexpr double kMaxRingMs = 120.0;
/** Largest read-rate correction: 0.2 % is ~3.5 cents, below what a guitar shows. */
constexpr double kMaxDrift = 0.001;
/** Slow enough that the correction itself is sub-audio: it used to chase every block. */
constexpr double kDriftGain = 0.02;
/** Pump ticks (about 30 a second) without an xrun before the grown buffer is returned. */
constexpr int kCalmBlocks = 300;
}  // namespace

AudioEngine::AudioEngine() {
  capacity_ = kBufferFrames;
  monoBuffer_.reset(new float[capacity_]);
  outL_.reset(new float[capacity_]);
  outR_.reset(new float[capacity_]);
  chain.params_ = &params;
  chain.prepare(48000.0f, capacity_);
  ring_.resize(kRingSize);
  restartThread_ = std::thread([this] { restartLoop(); });
}

AudioEngine::~AudioEngine() {
  stop();
  {
    std::lock_guard<std::mutex> lock(restartMutex_);
    shuttingDown_ = true;
  }
  restartCv_.notify_all();
  if (restartThread_.joinable()) restartThread_.join();
}

void AudioEngine::requestRestart() {
  std::lock_guard<std::mutex> lock(restartMutex_);
  if (shuttingDown_) return;
  restartWanted_ = true;
  restartCv_.notify_one();
}

void AudioEngine::restartLoop() {
  std::unique_lock<std::mutex> lock(restartMutex_);
  while (true) {
    restartCv_.wait(lock, [this] { return restartWanted_ || shuttingDown_; });
    if (shuttingDown_) return;
    restartWanted_ = false;
    const bool wantInput = wantInput_;
    lock.unlock();
    start(requestedSampleRate_, requestedFramesPerBurst_, wantInput);
    lock.lock();
  }
}

int32_t AudioEngine::start(int32_t sampleRate, int32_t framesPerBurst, bool wantInput) {
  std::lock_guard<std::mutex> lock(mutex_);
  closeStreams();
  // 0 means AUTO: the stream is opened at the device's own rate, so nothing is
  // resampled. Forcing 48 kHz on a 44.1 kHz codec cost a conversion stage in the
  // callback and a few milliseconds of latency for no audible gain.
  requestedSampleRate_ = sampleRate > 0 ? sampleRate : 0;
  requestedFramesPerBurst_ = framesPerBurst > 0 ? framesPerBurst : 192;
  wantInput_ = wantInput;

  if (!openOutput()) return -1;
  const bool inputOk = wantInput && openInput();
  ring_.reset();  // counter only: the storage stays put, the input callback may be live
  readPos_ = 0.0;
  readRate_ = 1.0;
  lastGood_ = 0.0f;
  starveFade_ = kStarveFade;
  ceilingLogged_ = false;
  hasInput_.store(inputOk);
  params.demoSource.store(!inputOk);
  running_.store(true);
  ringMs_.store(0.0f);
  updateLatency();
  LOGI("engine started: %d Hz, input=%d, burst=%d, out=%d in=%d frames, "
       "outDev=%d inDev=%d, outLat=%.1f inLat=%.1f ms",
       sampleRate_.load(), inputOk ? 1 : 0, requestedFramesPerBurst_,
       outputBufferFrames_.load(), inputBufferFrames_.load(), outputDeviceId(),
       inputDeviceId(), latencyMs_.load(), inputLatencyMs_.load());
  return 0;
}

bool AudioEngine::openOutput() {
  const int32_t wantOut = wantOutDevice_.load();
  // The phone's own speaker is never a valid output: the jack carries the guitar and
  // the amp, and a loudspeaker playing the dry signal is the noise the owner complained
  // about. A headset-only engine therefore needs an explicit endpoint.
  if (headsetOnly_.load(std::memory_order_relaxed) && wantOut <= 0) {
    LOGW("output refused: no headset endpoint (speaker is disabled)");
    return false;
  }
  oboe::AudioStreamBuilder builder;
  builder.setDirection(oboe::Direction::Output)
      ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
      ->setSharingMode(oboe::SharingMode::Exclusive)
      ->setFormat(oboe::AudioFormat::Float)
      ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::High)
      ->setChannelCount(oboe::ChannelCount::Stereo)
      ->setFramesPerDataCallback(requestedFramesPerBurst_)
      ->setDataCallback(&outputCallback_)
      ->setErrorCallback(&errorCallback_);
  if (requestedSampleRate_ > 0) builder.setSampleRate(requestedSampleRate_);
  // A device id pins the stream to one endpoint, which is how the jack wins over a
  // paired Bluetooth speaker: A2DP buffers 0.2-2 s, a guitar played through it answers
  // late. Verified after opening, because the device may refuse the request.
  builder.setDeviceId(wantOut);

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
  float rate = static_cast<float>(outputStream_->getSampleRate());
  if (!std::isfinite(rate) || rate < 8000.0f) {
    rate = requestedSampleRate_ > 0 ? static_cast<float>(requestedSampleRate_) : 48000.0f;
  }
  if (!std::isfinite(rate) || rate < 8000.0f) rate = 48000.0f;
  sampleRate_.store(static_cast<int32_t>(rate));
  // The buffers belong to the object, not to this stream: reallocating them here would
  // pull the memory out from under a callback that is still running.
  chain.prepare(rate, capacity_);
  spectrum.prepare(static_cast<float>(rate));

  result = outputStream_->requestStart();
  if (result != oboe::Result::OK) {
    LOGW("output requestStart failed: %s", oboe::convertToText(result));
    return false;
  }
  return true;
}

bool AudioEngine::openInput() {
  const int32_t wantIn = wantInDevice_.load();
  // Same rule for the capture side: the built-in microphone picks up the room, not the
  // guitar, so it is never opened.
  if (headsetOnly_.load(std::memory_order_relaxed) && wantIn <= 0) {
    LOGW("input refused: no headset microphone (built-in mic is disabled)");
    return false;
  }
  oboe::AudioStreamBuilder builder;
  builder.setDirection(oboe::Direction::Input)
      ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
      ->setSharingMode(oboe::SharingMode::Exclusive)
      ->setFormat(oboe::AudioFormat::Float)
      ->setSampleRate(sampleRate_.load())
      ->setSampleRateConversionQuality(oboe::SampleRateConversionQuality::High)
      ->setChannelCount(oboe::ChannelCount::Mono)
      ->setFramesPerDataCallback(std::max(1, requestedFramesPerBurst_))
      ->setInputPreset(oboe::InputPreset::Unprocessed)
      ->setDataCallback(&inputCallback_)
      ->setErrorCallback(&errorCallback_);
  builder.setDeviceId(wantIn);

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

void AudioEngine::setDeviceIds(int32_t inDevice, int32_t outDevice) {
  wantInDevice_.store(std::max(0, inDevice));
  wantOutDevice_.store(std::max(0, outDevice));
}

int32_t AudioEngine::inputDeviceId() const {
  return inputStream_ ? inputStream_->getDeviceId() : 0;
}

int32_t AudioEngine::outputDeviceId() const {
  return outputStream_ ? outputStream_->getDeviceId() : 0;
}

void AudioEngine::stop() {
  std::lock_guard<std::mutex> lock(mutex_);
  closeStreams();
}

void AudioEngine::waitForCallbacks() {
  // Closing the streams should already have stopped the callbacks, but the DSP buffers are
  // reallocated right after this and a single straggler would read freed memory.
  for (int i = 0; i < 200 && activeCallbacks_.load(std::memory_order_acquire) > 0; ++i) {
    std::this_thread::sleep_for(std::chrono::milliseconds(1));
  }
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
  waitForCallbacks();
  spectrum.clear();
  hasInput_.store(false);
}

void AudioEngine::updateLatency() {
  if (outputStream_) {
    const auto latency = outputStream_->calculateLatencyMillis();
    if (latency) latencyMs_.store(static_cast<float>(latency.value()));
    outputBufferFrames_.store(outputStream_->getBufferSizeInFrames());
  }
  if (inputStream_) {
    const auto latency = inputStream_->calculateLatencyMillis();
    if (latency) inputLatencyMs_.store(static_cast<float>(latency.value()));
    inputBufferFrames_.store(inputStream_->getBufferSizeInFrames());
  }
  // Capture, the ring that joins the two clocks, and playback: the number that matches
  // what the player hears, not just the output half.
  roundTripMs_.store(inputLatencyMs_.load() + ringMs_.load() + latencyMs_.load());
}

void AudioEngine::onInputAudio(const float* data, int32_t numFrames) {
  if (data == nullptr || numFrames <= 0) return;
  CallbackScope scope(activeCallbacks_);
  ring_.writeBlock(data, std::min(numFrames, kRingSize));
}

// Fading reverb and filter tails decay into denormal numbers, which some cores compute many
// times slower; that spike is heard as crackle. Flush them to zero on the audio thread.
static inline void flushToZero() {
#if defined(__aarch64__)
  uint64_t fpcr;
  __asm__ __volatile__("mrs %0, fpcr" : "=r"(fpcr));
  __asm__ __volatile__("msr fpcr, %0" : : "r"(fpcr | (1ULL << 24)));
#elif defined(__arm__) && defined(__ARM_FP)
  uint32_t fpscr;
  __asm__ __volatile__("vmrs %0, fpscr" : "=r"(fpscr));
  __asm__ __volatile__("vmsr fpscr, %0" : : "r"(fpscr | (1u << 24)));
#endif
}

void AudioEngine::onOutputAudio(float* out, int32_t numFrames, int32_t channels) {
  flushToZero();
  if (out == nullptr || numFrames <= 0) return;
  CallbackScope scope(activeCallbacks_);
  if (numFrames > capacity_) numFrames = capacity_;
  float* mono = monoBuffer_.get();

  // Occupancy is the input latency. One callback plus one burst is the least that
  // cannot run dry mid-block; holding two full callbacks added a whole buffer of delay
  // the player hears as a guitar that answers late.
  const int target = numFrames + burst_;
  const float rate = static_cast<float>(sampleRate_.load());
  // Never let the ring hold more than 120 ms of audio: a slow capture clock must not turn
  // into a late guitar. Below that the drift controller keeps the occupancy pinned.
  const int ceiling = std::max<int>(target * 2, static_cast<int>(rate * kMaxRingMs / 1000.0f));
  const int w = ring_.writeIndex();
  int occupancy = w - static_cast<int>(readPos_);
  if (occupancy > ceiling || occupancy > kRingSize - 4 || occupancy < 0) {
    // A real overflow (or the counter wrapped): re-align once, then fade back in.
    const int stale = occupancy;
    readPos_ = static_cast<double>(w - target);
    occupancy = target;
    starveFade_ = kStarveFade;
    if (!ceilingLogged_) {
      ceilingLogged_ = true;
      LOGW("input ring was %d samples behind (ceiling %d, burst %d): dropped to %d",
           stale, ceiling, burst_, target);
    }
  }
  if (rate > 0.0f) ringMs_.store(static_cast<float>(occupancy) * 1000.0f / rate);

  // Nudge the read rate instead of jumping the pointer: the ring can then neither
  // drain nor overflow, which is what used to crackle on every long take.
  const double err = static_cast<double>(occupancy - target) / static_cast<double>(target);
  const double want = 1.0 + clampf(static_cast<float>(err * kDriftGain), -kMaxDrift, kMaxDrift);
  readRate_ += (want - readRate_) * 0.02;

  int got = 0;
  double pos = readPos_;
  const double end = static_cast<double>(w) - 2.0;
  for (; got < numFrames && pos <= end; ++got, pos += readRate_) {
    // Hermite, not a nearest-neighbour slip: an integer read ticks once every thousand
    // samples, and that tick is the "kretek" the owner hears on a clean patch.
    mono[got] = ring_.sampleAt(pos);
  }
  if (got < numFrames) {
    // A hard zero here was a step in the waveform, i.e. an audible click on every
    // underrun. The last good sample is held and decayed instead, which the fade below
    // then blends back into live audio.
    const float hold = got > 0 ? mono[got - 1] : lastGood_;
    const int missing = numFrames - got;
    for (int i = 0; i < missing; ++i) {
      const float k = 1.0f - static_cast<float>(i) / static_cast<float>(missing);
      mono[got + i] = hold * k;
    }
    // Nothing captured yet (or the input stopped): resume at the newest sample
    // rather than replaying history.
    pos = end > 0.0 ? end : 0.0;
    if (hasInput_.load()) {
      xruns_.fetch_add(1);
      starveFade_ = kStarveFade;
    }
  } else if (numFrames > 0) {
    lastGood_ = mono[numFrames - 1];
  }
  readPos_ = pos;

  // A dry block and a re-alignment both leave a step in the waveform; ramp it out.
  if (starveFade_ > 0) {
    const int fade = std::min(starveFade_, numFrames);
    const int done = kStarveFade - starveFade_;
    for (int i = 0; i < fade; ++i) {
      // A raised cosine: the linear ramp still left an audible edge on every resync.
      const float t = static_cast<float>(done + i) / kStarveFade;
      mono[i] *= 0.5f - 0.5f * std::cos(3.14159265f * t);
    }
    starveFade_ -= fade;
  }

  chain.resetMeters();
  // A queued impulse is installed here, never from the JNI thread: the partition spectra
  // are built at a block boundary so the callback never sees a half-written table.
  if (irDirty_ && irMutex_.try_lock()) {
    if (irWanted_) chain.setCabIr(irTaps_.data(), static_cast<int>(irTaps_.size()), irRate_);
    chain.useCabIr(irWanted_);
    irDirty_ = false;
    irMutex_.unlock();
  }

  chain.process(mono, numFrames, outL_.get(), outR_.get());
  spectrum.push(outL_.get(), outR_.get(), numFrames);

  if (channels >= 2) {
    for (int32_t i = 0; i < numFrames; ++i) {
      out[i * 2] = outL_[i];
      out[i * 2 + 1] = outR_[i];
    }
  } else {
    for (int32_t i = 0; i < numFrames; ++i) out[i] = 0.5f * (outL_[i] + outR_[i]);
  }

  // The stream properties behind calculateLatencyMillis are cheap but not free: sample
  // them about twice a second, which is plenty for a read-out.
  if (++latencyTicks_ >= 64) {
    latencyTicks_ = 0;
    updateLatency();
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
        // Four bursts is the ceiling: past that the guitar answers late enough to be
        // unplayable, and a quieter patch is better than a buffer the player can hear.
        const int cap = burst_ * 4;
        if (current < cap) {
          growingBuffer_ = true;
          const int want = std::min(cap, current + burst_ * 2);
          const auto grown = outputStream_->setBufferSizeInFrames(want);
          growingBuffer_ = false;
          if (grown) {
            LOGW("xruns=%d, buffer %d -> %d frames", lastXruns_, current, grown.value());
            calmBlocks_ = 0;
          }
        }
      }
    } else if (calmBlocks_ < kCalmBlocks) {
      // No new xrun for ten seconds: hand the latency back to the player.
      if (++calmBlocks_ == kCalmBlocks) {
        const int current = outputStream_->getBufferSizeInFrames();
        const int floorFrames = burst_ * 2;
        if (current > floorFrames) {
          outputStream_->setBufferSizeInFrames(floorFrames);
          lastXruns_ = 0;
          LOGI("buffer %d -> %d frames after a calm stretch", current, floorFrames);
        }
      }
    }
  }
}

bool AudioEngine::setCabIr(const float* taps, int count, float sourceRate) {
  if (taps == nullptr || count < 8) return false;
  std::lock_guard<std::mutex> lock(irMutex_);
  irTaps_.assign(taps, taps + count);
  irRate_ = (std::isfinite(sourceRate) && sourceRate >= 8000.0f) ? sourceRate : 48000.0f;
  irWanted_ = true;
  irDirty_ = true;
  return true;
}

void AudioEngine::clearCabIr() {
  std::lock_guard<std::mutex> lock(irMutex_);
  irTaps_.clear();
  irWanted_ = false;
  irDirty_ = true;
}

void AudioEngine::setCabIrEnabled(bool on) {
  std::lock_guard<std::mutex> lock(irMutex_);
  irWanted_ = on && !irTaps_.empty();
  irDirty_ = true;
}

void AudioEngine::onStreamError(oboe::Result error) {
  LOGW("stream error: %s", oboe::convertToText(error));
  // Reopening from this thread would close the very stream whose callback is on the
  // stack, so the work is handed to the restart thread.
  if (error == oboe::Result::ErrorDisconnected) requestRestart();
}

}  // namespace am
