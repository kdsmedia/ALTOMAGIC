// Fatal-signal capture. A native crash leaves no Java stack, so the trace is written to
// the file the app reads on the next launch: signal, fault address, the load base of this
// library and a backtrace of raw return addresses, which addr2line turns back into
// function names offline against the same .so.
#include <jni.h>

#include <csignal>
#include <cstdarg>
#include <initializer_list>
#include <cstdio>
#include <cstring>
#include <fcntl.h>
#include <unistd.h>
#include <unwind.h>

namespace {

char gPath[512] = {0};

struct Backtrace {
  uintptr_t frames[32];
  int count;
};

_Unwind_Reason_Code collect(_Unwind_Context* context, void* arg) {
  auto* bt = static_cast<Backtrace*>(arg);
  const uintptr_t pc = _Unwind_GetIP(context);
  if (pc != 0 && bt->count < 32) bt->frames[bt->count++] = pc;
  return _URC_NO_REASON;
}

int writeAll(int fd, const char* text, int len) {
  int done = 0;
  while (done < len) {
    const ssize_t n = write(fd, text + done, static_cast<size_t>(len - done));
    if (n <= 0) break;
    done += static_cast<int>(n);
  }
  return done;
}

void writeFmt(int fd, const char* format, ...) {
  char buffer[256];
  va_list args;
  va_start(args, format);
  const int len = vsnprintf(buffer, sizeof(buffer), format, args);
  va_end(args);
  if (len > 0) writeAll(fd, buffer, len < static_cast<int>(sizeof(buffer)) ? len : static_cast<int>(sizeof(buffer)) - 1);
}

/** The mapping line tells us where the library was loaded, so an address becomes an offset. */
void writeLibraryMapping(int fd) {
  const int maps = open("/proc/self/maps", O_RDONLY);
  if (maps < 0) return;
  char buffer[4096];
  const ssize_t n = read(maps, buffer, sizeof(buffer) - 1);
  close(maps);
  if (n <= 0) return;
  buffer[n] = '\0';
  const char* line = buffer;
  while (line != nullptr && *line != '\0') {
    const char* next = strchr(line, '\n');
    if (strstr(line, "libaltomagic.so") != nullptr) {
      const int len = next != nullptr ? static_cast<int>(next - line) : static_cast<int>(strlen(line));
      writeAll(fd, "map ", 4);
      writeAll(fd, line, len);
      writeAll(fd, "\n", 1);
      break;
    }
    line = next != nullptr ? next + 1 : nullptr;
  }
}

void handleSignal(int sig, siginfo_t* info, void*) {
  if (gPath[0] != '\0') {
    const int fd = open(gPath, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (fd >= 0) {
      writeFmt(fd, "native crash: signal %d at %p\n", sig,
               info != nullptr ? info->si_addr : nullptr);
      Backtrace bt{};
      _Unwind_Backtrace(collect, &bt);
      for (int i = 0; i < bt.count; ++i) {
        writeFmt(fd, "#%02d %p\n", i, reinterpret_cast<void*>(bt.frames[i]));
      }
      writeLibraryMapping(fd);
      close(fd);
    }
  }
  ::signal(SIGSEGV, SIG_DFL);
  ::signal(SIGABRT, SIG_DFL);
  ::signal(SIGFPE, SIG_DFL);
  ::signal(SIGILL, SIG_DFL);
  ::signal(SIGBUS, SIG_DFL);
  ::raise(sig);
}

void install() {
  struct sigaction action{};
  action.sa_sigaction = handleSignal;
  action.sa_flags = SA_SIGINFO | SA_ONSTACK;
  sigemptyset(&action.sa_mask);
  for (int sig : {SIGSEGV, SIGABRT, SIGFPE, SIGILL, SIGBUS}) {
    sigaction(sig, &action, nullptr);
  }
}

}  // namespace

extern "C" {

JNIEXPORT jint JNICALL JNI_OnLoad(JavaVM*, void*) {
  install();
  return JNI_VERSION_1_6;
}

JNIEXPORT void JNICALL
Java_com_altomedia_altomagic_audio_NativeEngine_nativeSetCrashPath(JNIEnv* env, jobject, jstring path) {
  if (path == nullptr) {
    gPath[0] = '\0';
    return;
  }
  const char* utf = env->GetStringUTFChars(path, nullptr);
  if (utf == nullptr) return;
  strncpy(gPath, utf, sizeof(gPath) - 1);
  gPath[sizeof(gPath) - 1] = '\0';
  env->ReleaseStringUTFChars(path, utf);
}

}  // extern "C"
