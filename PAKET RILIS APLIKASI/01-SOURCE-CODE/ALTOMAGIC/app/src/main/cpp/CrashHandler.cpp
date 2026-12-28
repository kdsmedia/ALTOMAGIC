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

#include <dlfcn.h>

namespace {

char gPath[512] = {0};

struct sigaction gPrevious[5];
const int gSignals[5] = {SIGSEGV, SIGABRT, SIGFPE, SIGILL, SIGBUS};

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
  while (true) {
    const ssize_t n = read(maps, buffer, sizeof(buffer) - 1);
    if (n <= 0) break;
    buffer[n] = '\0';
    const char* line = buffer;
    while (line != nullptr && *line != '\0') {
      const char* next = strchr(line, '\n');
      if (strstr(line, "libaltomagic.so") != nullptr) {
        const int len = next != nullptr ? static_cast<int>(next - line)
                                        : static_cast<int>(strlen(line));
        writeAll(fd, "map ", 4);
        writeAll(fd, line, len);
        writeAll(fd, "\n", 1);
        close(maps);
        return;
      }
      line = next != nullptr ? next + 1 : nullptr;
    }
  }
  close(maps);
}

/** Hands the signal back to the handler that was there before us (ART installs one for
 *  its null checks); killing it here would turn every NullPointerException into a crash. */
[[noreturn]] void chainToPrevious(int sig, siginfo_t* info, void* context) {
  for (int i = 0; i < 5; ++i) {
    if (gSignals[i] != sig) continue;
    if (gPrevious[i].sa_flags & SA_SIGINFO) {
      if (gPrevious[i].sa_sigaction != nullptr) gPrevious[i].sa_sigaction(sig, info, context);
    } else if (gPrevious[i].sa_handler != SIG_IGN && gPrevious[i].sa_handler != SIG_DFL &&
               gPrevious[i].sa_handler != nullptr) {
      gPrevious[i].sa_handler(sig);
    }
    sigaction(sig, &gPrevious[i], nullptr);
    break;
  }
  raise(sig);
  _exit(128 + sig);
}

void handleSignal(int sig, siginfo_t* info, void* context) {
  if (gPath[0] != '\0') {
    const int fd = open(gPath, O_WRONLY | O_CREAT | O_TRUNC, 0600);
    if (fd >= 0) {
      writeFmt(fd, "native crash: signal %d at %p\n", sig,
               info != nullptr ? info->si_addr : nullptr);
      Backtrace bt{};
      _Unwind_Backtrace(collect, &bt);
      for (int i = 0; i < bt.count; ++i) {
        const void* pc = reinterpret_cast<void*>(bt.frames[i]);
        Dl_info info{};
        // dladdr turns the raw address into "library+offset symbol", so a trace can be read
        // without the exact unstripped library at hand.
        if (dladdr(pc, &info) != 0 && info.dli_fname != nullptr) {
          const char* base = strrchr(info.dli_fname, '/');
          writeFmt(fd, "#%02d %p %s+0x%lx %s\n", i, pc,
                   base != nullptr ? base + 1 : info.dli_fname,
                   static_cast<unsigned long>(
                       reinterpret_cast<uintptr_t>(pc) - reinterpret_cast<uintptr_t>(info.dli_fbase)),
                   info.dli_sname != nullptr ? info.dli_sname : "?");
        } else {
          writeFmt(fd, "#%02d %p ?\n", i, pc);
        }
      }
      writeLibraryMapping(fd);
      close(fd);
    }
  }
  chainToPrevious(sig, info, context);
}

void install() {
  struct sigaction action{};
  action.sa_sigaction = handleSignal;
  action.sa_flags = SA_SIGINFO | SA_ONSTACK;
  sigemptyset(&action.sa_mask);
  for (int i = 0; i < 5; ++i) {
    sigaction(gSignals[i], &action, &gPrevious[i]);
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
