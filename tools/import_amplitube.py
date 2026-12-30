#!/usr/bin/env python3
"""Convert AmpliTube .at5p patches into the ALTOMAGIC curated library.

An .at5p file is XML. Every gear slot carries its own parameters, and an amp carries
its model name inside the parameter keys ("Volume_TwinAmp", "Crunch_Gain_JVM"), which
is how the amp family and the selected channel are identified without IK's model
database.

What this tool does NOT do is ship the reference files. It reads them, maps the
control values onto the knobs ALTOMAGIC actually has, and writes Kotlin. The library
is our own data; the reference only decides how the knobs are set.

    python3 tools/import_amplitube.py --src /tmp/atpresets          # print the table
    python3 tools/import_amplitube.py --src /tmp/atpresets --write  # rewrite the Kotlin
"""
from __future__ import annotations

import argparse
import glob
import math
import os
import re
import xml.etree.ElementTree as ET

# The reference files are named after players and songs. Those names are other
# people's trademarks and they never reach the product: each patch is renamed for
# what it sounds like.
NAMES = {
    "SRV": ("TEXAS BLUES", "Blues"),
    "SRV + Vox": ("TEXAS VOX", "Blues"),
    "SRV + Vox Mids drop": ("TEXAS VOX SCOOP", "Blues"),
    "SRV + Andy Timmons Lead": ("TEXAS LEAD", "Lead"),
    "Clapton": ("BRIT BLUES", "Blues"),
    "Clapton High Gain": ("BRIT LEAD", "Rock"),
    "Andy Timmons": ("DELUXE LEAD", "Lead"),
    "Fake Lukather": ("5150 LEAD", "Hard Rock"),
    "Fake Lukather Rectifier": ("RECT RHYTHM", "Metal"),
    "Fake Lukather Rectifier Lead": ("RECT LEAD", "Metal"),
    "Shine on you": ("AMBIENT FUZZ", "Ambient"),
    "Sultans of Chorus": ("DELUXE CLEAN", "Clean"),
}

# Amp model -> (preamp mode, cabinet mode). preamp: 0 VINTAGE, 1 CLEAN, 2 HOT.
# cabinet: 0 4x12, 1 2x12, 2 1x12, 3 COMBO.
AMPS = {
    "TwinAmp": (1, 1),
    "VibroVerb": (1, 1),
    "Deluxe57": (0, 3),
    "DeluxeReverb": (0, 3),
    "AmericanTubeClean": (1, 3),
    "VOXCopperAC30": (0, 1),
    "MarshallJVMSatriani": (0, 0),
    "JCM800AT4": (2, 0),
    "Peavey5150Satriani": (2, 0),
    "MesaTripleRectifier": (2, 0),
}

# Gain staging, in dB, applied to the preamp level of individual patches. The preset
# trim in PresetLevels is clamped to +-6 dB on purpose, so a patch that arrives hotter
# than that is pulled down here instead of being left to ride the limiter.
LEVEL_TRIM_DB = {
    "TEXAS LEAD": -1.8,
    "TEXAS VOX": -1.5,
    "TEXAS VOX SCOOP": -1.5,
    "TEXAS BLUES": -1.0,
}

# Knob names that only exist on some models; the rest fall back to the shared name.
CHANNEL_WORDS = ("clean", "crunch", "od1", "od2", "ch1", "ch2", "ch3", "lead", "rhythm")

KNOBS = {
    "gain": ("gain", "pregain", "preamp", "normalvol", "brillantvol"),
    "bass": ("bass", "low"),
    "middle": ("middle", "mid"),
    "treble": ("treble", "tone", "high"),
    "presence": ("presence",),
    "master": ("master", "volume", "instvol", "postgain"),
}


def clamp(v: float, lo: float, hi: float) -> float:
    return lo if v < lo else (hi if v > hi else v)


def num(value, default=0.0) -> float:
    try:
        return float(value)
    except (TypeError, ValueError):
        return default


def ten(value, default=5.0) -> float:
    """AmpliTube writes most knobs on 0..10; a few are already 0..100."""
    v = num(value, default)
    return v * 10.0 if abs(v) <= 10.0 else v


def db_to_knob(db: float) -> float:
    """Our EQ knobs are 0..100 with 50 flat and about +-12 dB of travel."""
    return round(clamp(50.0 + db * (50.0 / 12.0), 0.0, 100.0), 1)


def hz_to_knob(hz: float, lo: float = 500.0, hi: float = 8000.0) -> float:
    if hz <= 0:
        return 50.0
    return round(clamp(100.0 * math.log2(hz / lo) / math.log2(hi / lo), 0.0, 100.0), 1)


def model_of(key: str) -> str | None:
    """'Crunch_Gain_JCM800AT4' -> 'JCM800AT4'; 'Presence_Mode_X' -> 'X'."""
    parts = key.split("_")
    for i in range(1, len(parts)):
        candidate = "_".join(parts[i:])
        if candidate in AMPS:
            return candidate
    return None


def channel_prefix(amp, model: str) -> str:
    """Which channel is selected, as the prefix its parameters carry.

    Multi-channel amps store every channel at once ("Clean_Bass_...", "Ch3Gain_...")
    and name the active one in "Mode_<model>" or "Channele_<model>". Without this the
    converter would read channel 1 of a patch that is playing channel 3.
    """
    selected = None
    for key, value in amp.attrib.items():
        if not key.endswith(model):
            continue
        head = key[: -len(model)].rstrip("_")
        if head in ("Mode", "Channele", "Channel"):
            selected = str(value).strip()
    # A channel is a token that several knobs share ("Crunch_Gain", "Crunch_Bass");
    # a lone knob such as "Bass_TwinAmp" is just the knob's own name and must not be
    # mistaken for a prefix, or the Bass knob disappears from every Fender.
    shared: dict[str, set] = {}
    for key in amp.attrib:
        if not key.endswith(model):
            continue
        head = key[: -len(model)].rstrip("_")
        token, rest = "", ""
        if "_" in head:
            token, rest = head.split("_", 1)
        else:
            # Some models glue the channel on without a separator ("Ch3Gain").
            for known in CHANNEL_WORDS:
                if head.lower().startswith(known):
                    token, rest = head[: len(known)], head[len(known):]
                    break
        if token and rest:
            shared.setdefault(token, set()).add(rest)
    prefixes = {t for t, rests in shared.items() if len(rests) >= 3 or re.fullmatch(r"ch\d?", t.lower())}
    if not prefixes:
        return ""
    if selected:
        want = re.sub(r"[^a-z0-9]", "", selected.lower())
        if want.isdigit():
            want = "ch" + want
        for p in prefixes:
            if re.sub(r"[^a-z0-9]", "", p.lower()) == want:
                return p
        for p in prefixes:
            if want and want in re.sub(r"[^a-z0-9]", "", p.lower()):
                return p
    for p in sorted(prefixes):
        if any(k.startswith(p + "_Gain_") or k.startswith(p + "Gain_") for k in amp.attrib):
            return p
    return sorted(prefixes)[0]


def read_amp(root):
    """The amps the chain actually uses, with their selected channel's knobs.

    Every .at5p carries three amp slots; only the ones named by <Chain Preset="Chain11">
    are in the signal path, the rest hold AmpliTube's factory defaults.
    """
    chain = root.find("Chain")
    chain_name = (chain.get("Preset") if chain is not None else "") or "Chain11"
    amps_in_chain = max(1, int(re.sub(r"\D", "", chain_name) or "11") // 11)

    found = []
    for tag in ("AmpA", "AmpB", "AmpC")[:amps_in_chain]:
        sec = root.find(tag)
        if sec is None or sec.get("Bypass") == "1":
            continue
        for amp in sec:
            model = None
            for key in amp.attrib:
                model = model or model_of(key)
            if model is None:
                continue
            prefix = channel_prefix(amp, model)
            params = {}
            for key, value in amp.attrib.items():
                if not key.endswith(model):
                    continue
                head = key[: -len(model)].rstrip("_")
                if prefix and head.startswith(prefix):
                    head = head[len(prefix):].lstrip("_")
                if not head or "_" in head:
                    continue
                params[head.lower()] = num(value)
            found.append((model, params))
    return found


def stomps(root):
    """Every stomp slot that is switched on, as (kind, params)."""
    out = []
    for tag in ("StompA1", "StompA2", "StompStereo", "StompB1", "StompB2", "StompB3"):
        sec = root.find(tag)
        if sec is None or sec.get("Bypass") == "1":
            continue
        for slot in sec:
            if slot.get("Bypass") == "1" or not slot.attrib:
                continue
            p = {k: v for k, v in slot.attrib.items() if len(v) != 36}
            keys = {k.lower() for k in p}
            if {"threshold", "filter", "release"} <= keys:
                out.append(("gate", p))
            elif "choruslevel" in keys:
                out.append(("chorus", p))
            elif {"drive", "attack", "release", "ratio"} <= keys or "comp" in keys:
                out.append(("comp", p))
            elif "eqlo" in keys or {"drive", "level", "eql", "eqhi"} <= keys:
                out.append(("drive", p))
            elif {"drive", "level", "tone"} <= keys:
                out.append(("dist", p))
            elif any(k.startswith("band") for k in keys):
                out.append(("graphic", p))
    return out


def rack(root):
    """Rack FX that are on, as (kind, params)."""
    out = []
    for tag in ("RackA", "RackB", "RackC", "RackMaster"):
        sec = root.find(tag)
        if sec is None or sec.get("Bypass") == "1":
            continue
        for slot in sec:
            if slot.get("Bypass") == "1" or not slot.attrib:
                continue
            p = {k: v for k, v in slot.attrib.items() if len(v) != 36}
            keys = {k.lower() for k in p}
            if "delaytime" in keys:
                out.append(("delay", p))
            elif "echolevel" in keys:
                out.append(("tape", p))
            elif "decaytime" in keys:
                out.append(("reverb", p))
            elif "bassgain" in keys or "midgain" in keys:
                out.append(("parametric", p))
            elif any(k.startswith("band") for k in keys):
                out.append(("graphic", p))
    return out


def graphic_bands(p):
    """Band<Hz> -> dB, used by both the stomp EQ and the 31-band rack EQ."""
    bands = {}
    for key, value in p.items():
        m = re.match(r"band(\d+)", key.lower())
        if m:
            bands[int(m.group(1))] = num(value)
    return bands


def eq_from_bands(bands: dict, linear: bool = False) -> dict | None:
    """Fold a multi-band curve into the five knobs our EQ module has.

    The pedal EQ writes linear gain (0.578 = -4.8 dB) while the 31-band rack EQ writes
    dB, so the caller says which one it is; a curve that is flat in either scale is
    dropped rather than written into the preset as a no-op block.
    """
    if not bands:
        return None
    if linear:
        bands = {hz: 20.0 * math.log10(max(0.05, v)) for hz, v in bands.items()}

    def around(centre: float) -> float:
        vals = [db for hz, db in bands.items() if centre / 1.8 <= hz <= centre * 1.8]
        return sum(vals) / len(vals) if vals else 0.0

    bass, lowmid, mid = around(100), around(300), around(1000)
    highmid, treble = around(3000), around(8000)
    if max(abs(bass), abs(lowmid), abs(mid), abs(highmid), abs(treble)) < 0.4:
        return None
    return {
        "bass": db_to_knob(bass),
        "lowmid": db_to_knob(lowmid),
        "mid": db_to_knob(mid),
        "highmid": db_to_knob(highmid),
        "treble": db_to_knob(treble),
        "freq": 1000.0,
        "q": 0.9,
    }


def convert(path: str) -> dict:
    root = ET.parse(path).getroot()
    stem = os.path.basename(path)[:-5]
    name, genre = NAMES.get(stem, (stem.upper(), "Patch"))

    amps = read_amp(root)
    model, params = amps[0] if amps else ("?", {})
    mode, cab_mode = AMPS.get(model, (1, 1))

    # A dual-chain patch averages its two amps: the player hears both, and the pair's
    # EQ is what a single preamp block should reproduce.
    for _, other in amps[1:]:
        for param in ("bass", "middle", "treble", "presence"):
            for key in KNOBS[param]:
                if key in other and key in params:
                    params[key] = (params[key] + num(other[key])) / 2

    def knob(param: str, default: float = 5.0) -> float:
        for key in KNOBS[param]:
            if key in params:
                return ten(params[key])
        return default * 10.0

    # A single-knob amp (tweed Deluxe) has no gain: its loudness knob is the drive.
    gain = knob("gain") if any(k in params for k in KNOBS["gain"]) else knob("master")
    if mode == 2:  # hot-rodded amps carry a master, so the gain knob is the drive
        gain = clamp(gain * 0.9 + 15.0, 0.0, 100.0)
    elif mode == 1:  # a clean amp on 8 is loud, not saturated
        gain = clamp(gain * 0.8, 0.0, 100.0)
    else:  # vintage amps break up late: keep the loudness knob from running away
        gain = clamp(gain * 0.85, 0.0, 82.0)

    level = clamp(45.0 + knob("master") * 0.25, 40.0, 75.0)
    # The preamp level is (0.45 + norm * 1.15) * kLevel, so a dB correction has to be
    # applied to that curve rather than to the 0..100 number.
    factor = 10.0 ** (LEVEL_TRIM_DB.get(name, 0.0) / 20.0)
    level = ((factor * (0.45 + (level / 100.0) * 1.15)) - 0.45) / 1.15 * 100.0

    patch = {
        "name": name,
        "genre": genre,
        "source": stem,
        "amp": model,
        "preamp": {
            "type": mode,
            "gain": round(gain, 1),
            "bass": round(knob("bass"), 1),
            "middle": round(knob("middle"), 1),
            "treble": round(knob("treble"), 1),
            "presence": round(knob("presence"), 1),
            "level": round(clamp(level, 25.0, 80.0), 1),
        },
        "cab": {"type": cab_mode},
        "gate": None,  # filled from the amplifier's own gate knob below
        "comp": None,
        "drive": None,
        "dist": None,
        "chorus": None,
        "eq": None,
        "delay": None,
        "tape": None,
        "reverb": None,
    }

    # Most of the reference patches use the amplifier's built-in noise gate rather than
    # a pedal, so the amp's Gate knob is the threshold our gate should sit at.
    if num(params.get("gate"), 0.0) > 0.0:
        patch["gate"] = {"threshold": round(clamp(-70.0 + 0.5 * ten(params["gate"]), -70.0, -20.0), 1)}

    for kind, p in stomps(root):
        low = {k.lower(): v for k, v in p.items()}
        if kind == "gate" and patch["gate"] is None and num(low.get("threshold"), 0.0) > 0.0:
            # Our gate threshold is in dBFS (-70..-20), the reference is 0..10.
            patch["gate"] = {"threshold": round(clamp(-70.0 + 0.5 * ten(low["threshold"]), -70.0, -20.0), 1)}
        elif kind == "comp" and patch["comp"] is None:
            if "comp" in low:
                threshold = clamp(-8.0 - ten(low["comp"], 5) * 3.5, -48.0, -6.0)
                attack, release = 8.0, 180.0
            else:
                threshold = clamp(-6.0 - ten(low.get("drive", 3), 3) * 3.0, -48.0, -6.0)
                attack = clamp(num(low.get("attack"), 25.0), 0.1, 100.0)
                release = clamp(num(low.get("release"), 200.0), 10.0, 1000.0)
            patch["comp"] = {
                "threshold": round(threshold, 1),
                "ratio": round(clamp(num(low.get("ratio"), 3.0), 1.0, 20.0), 1),
                "attack": round(attack, 1),
                "release": round(release, 1),
                "level": round(clamp(50.0 + 20.0 * math.log10(max(0.05, num(low.get("outlevel"), 1.0))) * 2.0,
                                     30.0, 85.0), 1),
            }
        elif kind == "drive" and patch["drive"] is None:
            patch["drive"] = {
                "gain": round(ten(low.get("drive", 5)), 1),
                "bass": round(ten(low.get("eqlo", 5)), 1),
                "middle": 50.0,
                "treble": round(ten(low.get("eqhi", 5)), 1),
                "presence": 50.0,
                "volume": round(clamp(ten(low.get("level", 5)), 25.0, 90.0), 1),
            }
        elif kind == "dist" and patch["dist"] is None:
            patch["dist"] = {
                "gain": round(ten(low.get("drive", 5)), 1),
                "tone": round(ten(low.get("tone", 5)), 1),
                "bite": 45.0,
                "level": round(clamp(ten(low.get("level", 5)), 25.0, 90.0), 1),
            }
        elif kind == "chorus" and patch["chorus"] is None:
            patch["chorus"] = {
                "rate": round(clamp(num(low.get("rate"), 0.8), 0.05, 8.0), 2),
                "depth": round(clamp(ten(low.get("depth", 4.5)), 0, 100), 1),
                "width": round(clamp(ten(low.get("phase", 6.0)), 0, 100), 1),
                "mix": round(clamp(ten(low.get("choruslevel", 5)), 5, 70), 1),
            }
        elif kind == "graphic" and patch["eq"] is None:
            # The stomp EQ has eight bands and writes linear gain.
            patch["eq"] = eq_from_bands(graphic_bands(p), linear=True)

    for kind, p in rack(root):
        low = {k.lower(): v for k, v in p.items()}
        if kind == "parametric" and patch["eq"] is None:
            def gain_db(key):
                return 20.0 * math.log10(max(0.05, num(low.get(key), 1.0)))

            patch["eq"] = {
                "bass": db_to_knob(gain_db("bassgain")),
                "lowmid": db_to_knob((gain_db("bassgain") + gain_db("midgain")) / 2),
                "mid": db_to_knob(gain_db("midgain")),
                "highmid": db_to_knob((gain_db("midgain") + gain_db("highgain")) / 2),
                "treble": db_to_knob(gain_db("highgain")),
                "freq": round(clamp(num(low.get("midfreq"), 1000.0), 200.0, 4000.0), 0),
                "q": round(clamp(num(low.get("midq"), 0.9), 0.3, 8.0), 1),
            }
        elif kind == "graphic" and patch["eq"] is None:
            patch["eq"] = eq_from_bands(graphic_bands(p))
        elif kind == "delay" and patch["delay"] is None:
            mix = num(low.get("mix"), 20.0)
            patch["delay"] = {
                "time": round(clamp(num(low.get("delaytime"), 380.0), 20.0, 1500.0), 0),
                "feedback": round(clamp(num(low.get("feedback"), 30.0), 0.0, 95.0), 1),
                "tone": hz_to_knob(num(low.get("filter"), 4500.0), 800.0, 12000.0),
                "mix": round(clamp(mix * 10.0 if mix <= 10.0 else mix, 5.0, 55.0), 1),
            }
        elif kind == "tape" and patch["tape"] is None:
            mix = num(low.get("echolevel"), 20.0)
            patch["tape"] = {
                "time": round(clamp(num(low.get("time"), 420.0), 40.0, 1200.0), 0),
                "feedback": round(clamp(ten(low.get("feedback", 3.0)), 0.0, 95.0), 1),
                "flutter": round(clamp(ten(low.get("wowfilter", 3.0)), 0.0, 100.0), 1),
                "mix": round(clamp(mix * 10.0 if mix <= 10.0 else mix, 5.0, 55.0), 1),
            }
        elif kind == "reverb" and patch["reverb"] is None:
            mix = num(low.get("mix"), 20.0)
            patch["reverb"] = {
                "decay": round(clamp(num(low.get("decaytime"), 2.5), 0.3, 12.0), 2),
                "tone": hz_to_knob(num(low.get("color"), 3000.0), 700.0, 9000.0),
                "mix": round(clamp(mix * 10.0 if mix <= 10.0 else mix, 8.0, 55.0), 1),
            }
    return patch


def kotlin(patch: dict) -> str:
    pre = patch["preamp"]
    lines = [
        "        Patch(",
        '            name = "%s", genre = "%s",' % (patch["name"], patch["genre"]),
        "            preampType = %d, gain = %.1ff, bass = %.1ff, middle = %.1ff,"
        % (pre["type"], pre["gain"], pre["bass"], pre["middle"]),
        "            treble = %.1ff, presence = %.1ff, level = %.1ff,"
        % (pre["treble"], pre["presence"], pre["level"]),
        "            cabType = %d," % patch["cab"]["type"],
    ]
    if patch["gate"]:
        lines.append("            gateThreshold = %.1ff," % patch["gate"]["threshold"])
    if patch["comp"]:
        c = patch["comp"]
        lines.append(
            "            comp = CompPatch(%.1ff, %.1ff, %.1ff, %.1ff, %.1ff),"
            % (c["threshold"], c["ratio"], c["attack"], c["release"], c["level"])
        )
    if patch["drive"]:
        d = patch["drive"]
        lines.append(
            "            drive = DrivePatch(%.1ff, %.1ff, %.1ff, %.1ff, %.1ff, %.1ff),"
            % (d["gain"], d["bass"], d["middle"], d["treble"], d["presence"], d["volume"])
        )
    if patch["dist"]:
        d = patch["dist"]
        lines.append(
            "            dist = DistPatch(%.1ff, %.1ff, %.1ff, %.1ff),"
            % (d["gain"], d["tone"], d["bite"], d["level"])
        )
    if patch["chorus"]:
        c = patch["chorus"]
        lines.append(
            "            chorus = ChorusPatch(%.2ff, %.1ff, %.1ff, %.1ff),"
            % (c["rate"], c["depth"], c["width"], c["mix"])
        )
    if patch["eq"]:
        e = patch["eq"]
        lines.append(
            "            eq = EqPatch(%.1ff, %.1ff, %.1ff, %.1ff, %.1ff, %.0ff, %.1ff),"
            % (e["bass"], e["lowmid"], e["mid"], e["highmid"], e["treble"], e["freq"], e["q"])
        )
    if patch["delay"]:
        d = patch["delay"]
        lines.append(
            "            delay = DelayPatch(%.0ff, %.1ff, %.1ff, %.1ff),"
            % (d["time"], d["feedback"], d["tone"], d["mix"])
        )
    if patch["tape"]:
        t = patch["tape"]
        lines.append(
            "            tape = TapePatch(%.0ff, %.1ff, %.1ff, %.1ff),"
            % (t["time"], t["feedback"], t["flutter"], t["mix"])
        )
    if patch["reverb"]:
        r = patch["reverb"]
        lines.append(
            "            reverb = ReverbPatch(%.2ff, %.1ff, %.1ff)," % (r["decay"], r["tone"], r["mix"])
        )
    lines.append("        ),")
    return "\n".join(lines)


def main() -> None:
    ap = argparse.ArgumentParser()
    ap.add_argument("--src", default="/tmp/atpresets", help="folder with .at5p files")
    ap.add_argument("--write", action="store_true", help="rewrite CuratedPresets.kt")
    args = ap.parse_args()

    files = sorted(glob.glob(os.path.join(args.src, "*.at5p")))
    if not files:
        raise SystemExit("no .at5p files in %s" % args.src)

    patches = [convert(f) for f in files]
    for p in patches:
        print("%-16s %-10s %-22s g%5.1f  %s"
              % (p["name"], p["genre"], p["amp"], p["preamp"]["gain"],
                 " ".join(k for k in ("comp", "drive", "dist", "chorus", "eq", "delay", "tape", "reverb")
                          if p[k])))

    if not args.write:
        print("\n" + "\n".join(kotlin(p) for p in patches))
        return

    target = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                          "app/src/main/java/com/altomedia/altomagic/model/CuratedPresets.kt")
    source = open(target, encoding="utf-8").read()
    block = "\n".join(kotlin(p) for p in patches)
    new, count = re.subn(r"(// <generated>\n)(.*?)(\s*// </generated>)",
                         lambda m: m.group(1) + block + "\n        " + m.group(3).lstrip(),
                         source, count=1, flags=re.S)
    if count != 1:
        raise SystemExit("generated markers not found in %s" % target)
    open(target, "w", encoding="utf-8").write(new)
    print("\nwrote %d patches into %s" % (len(patches), target))


if __name__ == "__main__":
    main()
