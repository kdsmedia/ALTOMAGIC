// Renders every shipped preset through the real native chain and reports what the
// player would hear: level, clipping, how long the tail rings, and the noise floor
// with no input at all.
//
//   g++ -O2 -std=c++17 -I app/src/main/cpp tools/presetcheck.cpp -o /tmp/presetcheck
//   /tmp/presetcheck /tmp/altomagic-presets.json
#include <algorithm>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <map>
#include <string>
#include <vector>

#include "dsp/Chain.h"

namespace {

struct Module {
  std::string id;
  bool on = false;
  int type = 0;
  std::vector<float> params;
};

struct Preset {
  std::string name;
  double trimDb = 0.0;
  std::vector<Module> modules;
};

// ---- tiny JSON reader, enough for the dump the Kotlin test writes -------------
struct Reader {
  const char* p;
  void ws() {
    while (*p == ' ' || *p == '\n' || *p == '\r' || *p == '\t') ++p;
  }
  bool eat(char c) {
    ws();
    if (*p != c) return false;
    ++p;
    return true;
  }
  void expect(char c) {
    if (!eat(c)) {
      std::printf("json: expected '%c' at %.20s\n", c, p);
      std::exit(2);
    }
  }
  std::string str() {
    ws();
    expect('"');
    std::string out;
    while (*p && *p != '"') {
      if (*p == '\\') {
        ++p;
        switch (*p) {
          case 'n': out += '\n'; break;
          case 't': out += '\t'; break;
          case 'u': {
            // \uXXXX - presets only use it for punctuation we do not need.
            p += 4;
            break;
          }
          default: out += *p;
        }
        ++p;
        continue;
      }
      out += *p++;
    }
    expect('"');
    return out;
  }
  bool boolean() {
    ws();
    if (std::strncmp(p, "true", 4) == 0) { p += 4; return true; }
    if (std::strncmp(p, "false", 5) == 0) { p += 5; return false; }
    return num() != 0.0;
  }
  double num() {
    ws();
    char* end = nullptr;
    const double v = std::strtod(p, &end);
    p = end;
    return v;
  }
  void skip() {
    ws();
    if (*p == '"') { str(); return; }
    if (*p == '{' || *p == '[') {
      const char open = *p;
      const char close = open == '{' ? '}' : ']';
      int depth = 0;
      while (*p) {
        if (*p == '"') { str(); continue; }
        if (*p == open) ++depth;
        if (*p == close && --depth == 0) { ++p; return; }
        ++p;
      }
      return;
    }
    num();
  }
};

std::vector<Preset> load(const char* path) {
  std::FILE* f = std::fopen(path, "rb");
  if (!f) {
    std::printf("cannot open %s\n", path);
    std::exit(2);
  }
  std::string text;
  char buf[65536];
  size_t n;
  while ((n = std::fread(buf, 1, sizeof(buf), f)) > 0) text.append(buf, n);
  std::fclose(f);

  Reader r{text.c_str()};
  std::vector<Preset> presets;
  r.expect('[');
  if (r.eat(']')) return presets;
  do {
    Preset preset;
    r.expect('{');
    do {
      const std::string key = r.str();
      r.expect(':');
      if (key == "name") {
        preset.name = r.str();
      } else if (key == "trim") {
        preset.trimDb = r.num();
      } else if (key == "modules") {
        r.expect('[');
        if (!r.eat(']')) {
          do {
            Module m;
            r.expect('{');
            do {
              const std::string mk = r.str();
              r.expect(':');
              if (mk == "id") {
                m.id = r.str();
              } else if (mk == "on") {
                m.on = r.boolean();
              } else if (mk == "type") {
                m.type = (int)r.num();
              } else if (mk == "params") {
                r.expect('[');
                if (!r.eat(']')) {
                  do {
                    m.params.push_back((float)r.num());
                  } while (r.eat(','));
                  r.expect(']');
                }
              } else {
                r.skip();
              }
            } while (r.eat(','));
            r.expect('}');
            preset.modules.push_back(std::move(m));
          } while (r.eat(','));
          r.expect(']');
        }
      } else {
        r.skip();
      }
    } while (r.eat(','));
    r.expect('}');
    presets.push_back(std::move(preset));
  } while (r.eat(','));
  r.expect(']');
  return presets;
}

// Module ids in Modules.kt order == ModuleIndex order in Params.h.
const char* kIds[am::kModuleCount] = {
    "gate", "comp", "wah", "swell", "booster", "drive", "dist", "fuzz", "preamp",
    "cab", "eq", "pitch", "harmonist", "chorus", "flanger", "phaser", "tremolo",
    "delay", "tapeecho", "reverb", "spring", "ringmod", "bitcrush", "eq7", "maximizer",
    "vibrato", "rotary", "acoustic", "global"};

// Type slots in the order Params.h declares them (Modules.kt `typeSlot`). Both tables
// must name every entry: a short list leaves nullptrs and comparing an id against one
// walks into the zero page.
const char* kTypeIds[am::kTypeCount] = {
    "drive", "preamp", "dist", "fuzz", "cab", "pitch", "delay", "reverb",
    "harmonist", "tapeecho", "spring", "ringmod", "bitcrush", "maximizer", "rotary"};

int moduleIndex(const std::string& id) {
  for (int i = 0; i < am::kModuleCount; ++i)
    if (id == kIds[i]) return i;
  return -1;
}

int typeIndex(const std::string& id) {
  for (int i = 0; i < am::kTypeCount; ++i)
    if (id == kTypeIds[i]) return i;
  return -1;
}

void apply(am::ParamStore& p, const Preset& preset) {
  p.presetTrimDb.store((float)preset.trimDb);
  for (const auto& m : preset.modules) {
    const int mi = moduleIndex(m.id);
    if (mi < 0) continue;
    const int base = am::kBase[mi];
    const int count = am::kParamCount[mi];
    for (int i = 0; i < count && i < (int)m.params.size(); ++i) p.value[base + i].store(m.params[i]);
    p.enabled[mi].store(m.on);
    const int ti = typeIndex(m.id);
    if (ti >= 0) p.type[ti].store(m.type);
  }
}

struct Stats {
  double noteRms = 0, notePeak = 0;
  double tailHalf = 0, tail1 = 0, tail2 = 0, tail4 = 0;  // level at +0.5/1/2/4 s
  double floorDb = -200;         // self-noise once everything has decayed
  double rt60 = -1;              // seconds until the tail is 60 dB down
  bool finite = true;
};

Stats render(const Preset& preset) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  apply(p, preset);
  p.tempo.store(96.0f);

  const int n = 256;
  std::vector<float> in(n), l(n), r(n);
  Stats s;

  auto block = [&]() {
    chain.process(in.data(), n, l.data(), r.data());
    for (int i = 0; i < n; ++i) {
      if (!std::isfinite(l[i]) || !std::isfinite(r[i])) s.finite = false;
    }
  };

  // 0.5 s of silence first: any noise here is self-noise, not a tail.
  std::fill(in.begin(), in.end(), 0.0f);
  double floorPeak = 0;
  for (int b = 0; b < 94; ++b) {
    block();
    if (b > 40) for (int i = 0; i < n; ++i) floorPeak = std::max(floorPeak, (double)std::fabs(l[i]));
  }
  s.floorDb = 20.0 * std::log10(std::max(floorPeak, 1e-12));

  // 2 s of a plucked chord-ish source at -14 dBFS.
  double ph1 = 0, ph2 = 0, ph3 = 0;
  double sum = 0, peak = 0;
  long count = 0;
  for (int b = 0; b < 375; ++b) {
    for (int i = 0; i < n; ++i) {
      const double env = 0.55 + 0.45 * std::sin(2 * M_PI * 1.3 * (b * n + i) / 48000.0);
      in[i] = (float)(0.10 * env * (std::sin(ph1) + 0.7 * std::sin(ph2) + 0.45 * std::sin(ph3)));
      ph1 += 2 * M_PI * 110.0 / 48000.0;
      ph2 += 2 * M_PI * 220.0 / 48000.0;
      ph3 += 2 * M_PI * 330.0 / 48000.0;
    }
    block();
    if (b > 100) {
      for (int i = 0; i < n; ++i) {
        sum += l[i] * (double)l[i];
        peak = std::max(peak, (double)std::fabs(l[i]));
        ++count;
      }
    }
  }
  s.noteRms = std::sqrt(sum / std::max(1L, count));
  s.notePeak = peak;

  // 9 s of silence. The tail is sampled at fixed instants so a long reverb reads
  // as a long tail instead of being hidden by the first block after the note.
  std::fill(in.begin(), in.end(), 0.0f);
  const double refDb = 20.0 * std::log10(std::max(s.noteRms, 1e-12));
  bool fell60 = false;
  for (int b = 0; b < 1700; ++b) {
    block();
    const double t = b * n / 48000.0;
    double blk = 0;
    for (int i = 0; i < n; ++i) blk = std::max(blk, (double)std::fabs(l[i]));
    if (t >= 0.5 && t < 0.6) s.tailHalf = std::max(s.tailHalf, blk);
    if (t >= 1.0 && t < 1.1) s.tail1 = std::max(s.tail1, blk);
    if (t >= 2.0 && t < 2.1) s.tail2 = std::max(s.tail2, blk);
    if (t >= 4.0 && t < 4.1) s.tail4 = std::max(s.tail4, blk);
    if (!fell60 && 20.0 * std::log10(std::max(blk, 1e-12)) < refDb - 60.0) {
      s.rt60 = t;
      fell60 = true;
    }
    if (t >= 8.0) s.floorDb = std::max(s.floorDb, 20.0 * std::log10(std::max(blk, 1e-12)));
  }
  return s;
}

// Which block is making noise on its own? Runs one module at a time with the
// preset's own knob values and reports the level with no input at all.
void floorByModule(const Preset& preset) {
  std::printf("\nself-noise per module (%s)\n", preset.name.c_str());
  for (int m = 0; m < am::kModuleCount; ++m) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    apply(p, preset);
    for (int k = 0; k < am::kModuleCount; ++k) p.enabled[k].store(k == m);
    p.enabled[am::kGlobal].store(true);
    const int n = 256;
    std::vector<float> in(n, 0.0f), l(n), r(n);
    double peak = 0;
    for (int b = 0; b < 380; ++b) {  // 2 s of nothing
      chain.process(in.data(), n, l.data(), r.data());
      if (b > 200) for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
    }
    const double db = 20.0 * std::log10(std::max(peak, 1e-12));
    if (db > -120.0) std::printf("  %-10s floor %6.1f dBFS\n", kIds[m], db);
  }
}

// Leave-one-out: which block, when removed, silences the drone?
void floorLeaveOneOut(const Preset& preset) {
  for (int skip = -1; skip < am::kModuleCount; ++skip) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    apply(p, preset);
    if (skip >= 0) p.enabled[skip].store(false);
    const int n = 256;
    std::vector<float> in(n, 0.0f), l(n), r(n);
    double peak = 0;
    for (int b = 0; b < 380; ++b) {
      chain.process(in.data(), n, l.data(), r.data());
      if (b > 200) for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
    }
    const double db = 20.0 * std::log10(std::max(peak, 1e-12));
    std::printf("  %-12s floor %6.1f dBFS\n", skip < 0 ? "(all on)" : kIds[skip], db);
  }
}

// Startup transient: a click or a boing when a preset loads is the first thing a
// player hears, and it is invisible to an average level meter.
void startup(const Preset& preset) {
  am::ParamStore p;
  am::Chain chain;
  chain.params_ = &p;
  chain.prepare(48000.0f, 256);
  apply(p, preset);
  const int n = 256;
  std::vector<float> in(n, 0.0f), l(n), r(n);
  std::printf("startup envelope of %s (10 ms windows)\n", preset.name.c_str());
  for (int b = 0; b < 94; ++b) {
    chain.process(in.data(), n, l.data(), r.data());
    double peak = 0;
    for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
    if (b < 30 || b % 10 == 0)
      std::printf("  t=%5.1f ms  %6.1f dBFS\n", b * 1000.0 * n / 48000.0,
                  20.0 * std::log10(std::max(peak, 1e-12)));
  }
}

// Peak of the first 50 ms of silence, one module removed at a time.
void startupLeaveOneOut(const Preset& preset) {
  for (int skip = -1; skip < am::kModuleCount; ++skip) {
    am::ParamStore p;
    am::Chain chain;
    chain.params_ = &p;
    chain.prepare(48000.0f, 256);
    apply(p, preset);
    if (skip >= 0) p.enabled[skip].store(false);
    const int n = 256;
    std::vector<float> in(n, 0.0f), l(n), r(n);
    double peak = 0;
    for (int b = 0; b < 10; ++b) {
      chain.process(in.data(), n, l.data(), r.data());
      for (int i = 0; i < n; ++i) peak = std::max(peak, (double)std::fabs(l[i]));
    }
    std::printf("  %-12s startup peak %6.1f dBFS\n", skip < 0 ? "(all on)" : kIds[skip],
                20.0 * std::log10(std::max(peak, 1e-12)));
  }
}

}  // namespace

int main(int argc, char** argv) {
  const char* path = argc > 1 ? argv[1] : "/tmp/altomagic-presets.json";
  const std::vector<Preset> presets = load(path);
  if (argc > 3 && std::strcmp(argv[2], "--startup-drop") == 0) {
    const int index = std::atoi(argv[3]);
    if (index >= 0 && index < (int)presets.size()) startupLeaveOneOut(presets[index]);
    return 0;
  }
  if (argc > 3 && std::strcmp(argv[2], "--startup") == 0) {
    const int index = std::atoi(argv[3]);
    if (index >= 0 && index < (int)presets.size()) startup(presets[index]);
    return 0;
  }
  if (argc > 3 && std::strcmp(argv[2], "--drop") == 0) {
    const int index = std::atoi(argv[3]);
    if (index >= 0 && index < (int)presets.size()) floorLeaveOneOut(presets[index]);
    return 0;
  }
  if (argc > 3 && std::strcmp(argv[2], "--floor") == 0) {
    const int index = std::atoi(argv[3]);
    if (index >= 0 && index < (int)presets.size()) floorByModule(presets[index]);
    return 0;
  }
  const bool csv = argc > 2 && std::strcmp(argv[2], "--csv") == 0;
  if (csv) std::printf("index,rms,peak\n");
  else std::printf("%d presets from %s\n\n", (int)presets.size(), path);

  int silent = 0, clipping = 0, ringing = 0, runaway = 0, noisy = 0, broken = 0;
  std::map<std::string, int> worst;

  for (const auto& preset : presets) {
    const Stats s = render(preset);
    const double rmsDb = 20.0 * std::log10(std::max(s.noteRms, 1e-12));
    const double t2 = 20.0 * std::log10(std::max(s.tail2, 1e-12));
    const double t4 = 20.0 * std::log10(std::max(s.tail4, 1e-12));
    const char* flag = "";
    if (!s.finite) { flag = " BROKEN"; ++broken; }
    else if (rmsDb < -45.0) { flag = " SILENT"; ++silent; }
    else if (s.notePeak > 0.95) { flag = " CLIP"; ++clipping; }
    else if (s.floorDb > -60.0) { flag = " RUNAWAY"; ++runaway; }
    else if (t4 > -45.0 || s.rt60 > 6.0) { flag = " RING"; ++ringing; }
    else if (s.floorDb > -80.0) { flag = " NOISE"; ++noisy; }
    if (csv) {
      std::printf("%d,%.2f,%.4f\n", (int)(&preset - presets.data()), rmsDb, s.notePeak);
      continue;
    }
    std::printf("%-28s rms %6.1f peak %5.3f  t2 %6.1f t4 %6.1f  rt60 %5.2f  floor %6.1f%s\n",
                preset.name.c_str(), rmsDb, s.notePeak, t2, t4, s.rt60, s.floorDb, flag);
  }

  if (csv) return (broken + runaway + silent + clipping) == 0 ? 0 : 1;
  std::printf("\nsilent %d  clipping %d  ringing %d  runaway %d  noisy %d  broken %d  (of %d)\n",
              silent, clipping, ringing, runaway, noisy, broken, (int)presets.size());
  return (broken + runaway + silent + clipping) == 0 ? 0 : 1;
}
