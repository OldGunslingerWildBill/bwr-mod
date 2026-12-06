#!/usr/bin/env python3
"""Listening previews of the running turbine hall's sounds (TURBINE-MAINTENANCE.md, "A running hall"), mixed from the SHIPPED .ogg files the
way the game plays them. Nothing here is used by the mod; it writes two .m4a files (AAC) for a person to listen to.

    py -3.13 tools-make-turbine-sound-previews.py --ffmpeg <ffmpeg.exe> --out <dir>

  turbine-bearing-wail-preview.m4a  20 s  a train run at rated speed with no oil pump, from just before its bearings pass 115 C (first
                                          damage) to 300 C (where the oil lights), 45 s of game time played 2.25 times as fast: the bearing
                                          temperature and the shaft damage follow the game's own laws (TurbineAux), the wail's volume and
                                          pitch follow TurbineSounds. One section's wail, heard from 6 blocks.
  turbine-hall-roar-preview.m4a     15 s  one LP section at rated speed, its steam flow rising from nothing to full load over 12 s and held
                                          3 s, heard from 6 blocks, with the existing blade-passing whine (turbine_overspeed_whine, volume
                                          0.1 at rated speed) and the shaking rumble of a healthy train (rumble_turbine, RumbleLaw) mixed in
                                          at the levels the game plays them at there.

The game's mixing, copied here: a pseudo-loop is one copy a second (each 1.6 s, already faded at both ends), a random variant each time, at a
pitch (the copy is resampled) and a volume; a vanilla sound's gain at d blocks is min(volume, 1) x (1 - d / (16 x max(volume, 1))). The
rumble is a seamless loop whose volume and pitch come from RumbleLaw. No make-up gain by default (--gain-db 0): full scale is a sound at gain 1 with the game's
sliders at 100 %, so the previews are as loud, against each other and against any other block sound, as the game plays them. ffmpeg decodes the .ogg files and encodes the AAC; numpy does the rest.
"""
import argparse
import math
import subprocess
import sys
from pathlib import Path

RATE = 48_000
PERIOD_S = 1.0
RATED_RPM = 1800.0
# TurbineAux / TurbineFire
AMBIENT_C, BEARING_TAU_S, BEARING_DAMAGE_C, BEARING_IGNITION_C, STARVED_TARGET_C = 20.0, 90.0, 115.0, 300.0, 600.0
# TurbineSounds
WAIL_MIN_VOLUME, WAIL_MAX_VOLUME, WAIL_MIN_PITCH, WAIL_MAX_PITCH, WAIL_HEAT_SHARE, WAIL_RATE_POWER = 0.08, 2.5, 0.9, 1.15, 0.55, 0.75
ROAR_MAX_VOLUME, ROAR_IDLE_SHARE, ROAR_MIN_PITCH, ROAR_MAX_PITCH = 2.0, 0.2, 0.85, 1.0
WHINE_RATED_VOLUME = 0.10


def unit(x):
    return min(1.0, max(0.0, x))


def bearing_distress(bearing_c, damage):
    if not bearing_c > BEARING_DAMAGE_C:
        return 0.0
    rate = unit((bearing_c - BEARING_DAMAGE_C) / (BEARING_IGNITION_C - BEARING_DAMAGE_C))
    return rate ** WAIL_RATE_POWER * (WAIL_HEAT_SHARE + (1 - WAIL_HEAT_SHARE) * unit(damage))


def wail(bearing_c, damage, rpm):
    """(volume, pitch) or None."""
    i = bearing_distress(bearing_c, damage) * math.sqrt(unit(rpm / RATED_RPM)) if rpm >= 1 else 0.0
    if i <= 0:
        return None
    return WAIL_MIN_VOLUME + (WAIL_MAX_VOLUME - WAIL_MIN_VOLUME) * i, WAIL_MIN_PITCH + (WAIL_MAX_PITCH - WAIL_MIN_PITCH) * i


def roar(flow_fraction, rpm):
    if rpm < 1:
        return None
    s = unit(rpm / RATED_RPM)
    volume = ROAR_MAX_VOLUME * unit(ROAR_IDLE_SHARE * s * s + (1 - ROAR_IDLE_SHARE) * unit(flow_fraction))
    return (volume, ROAR_MIN_PITCH + (ROAR_MAX_PITCH - ROAR_MIN_PITCH) * s) if volume >= 0.02 else None


def vanilla_gain(volume, distance):
    return min(volume, 1.0) * max(0.0, 1.0 - distance / (16.0 * max(volume, 1.0)))


def rumble_healthy(distance, rpm=RATED_RPM):
    """(volume, pitch) of the rumble loop of a healthy train (RumbleLaw.turbinePowerW, Profile.MACHINE, soundVolume, soundPitch)."""
    s = min(1.5, rpm / RATED_RPM)
    power = 2.0e7 * 0.004 * s ** 3
    raw = 0.9 * math.sqrt(power / 2.0e7) * (6.0 / (distance + 6.0)) * math.exp(-distance / 60.0)
    intensity = raw if raw >= 0.02 else 0.0
    level = math.tanh(intensity / 0.15)
    return min(1.0, level ** 0.8), 0.70 + 0.30 * level


def decode(ffmpeg, path):
    import numpy as np
    done = subprocess.run([str(ffmpeg), "-v", "error", "-i", str(path), "-f", "f32le", "-ac", "1", "-ar", str(RATE), "pipe:1"], capture_output=True)
    if done.returncode or not done.stdout:
        raise SystemExit(f"ffmpeg could not decode {path}: {done.stderr.decode(errors='replace')}")
    return np.frombuffer(done.stdout, dtype="<f4").astype(np.float64)


def repitch(x, pitch):
    """Played at this pitch: the same samples read `pitch` times as fast (linear interpolation, as OpenAL does)."""
    import numpy as np
    n = int(len(x) / pitch)
    return np.interp(np.arange(n) * pitch, np.arange(len(x)), x)


def pseudo_loop(seconds, variants, law, seed):
    """One copy a second: law(t) gives (gain, pitch) or None for the copy that starts at t."""
    import numpy as np
    out = np.zeros(int((seconds + 3) * RATE))
    r = np.random.default_rng(seed)
    for k in range(int(seconds / PERIOD_S)):
        played = law(k * PERIOD_S)
        clip = variants[int(r.integers(0, len(variants)))]
        if played is None:
            continue
        gain, pitch = played
        copy = repitch(clip, pitch) * gain
        s = int(k * PERIOD_S * RATE)
        out[s:s + len(copy)] += copy
    return out[:int(seconds * RATE)]


def encode(ffmpeg, x, path):
    import numpy as np
    peak = float(np.max(np.abs(x)))
    if peak > 0.99:
        raise SystemExit(f"{path.name}: the mix peaks at {peak:.2f}; lower --gain-db")
    k = int(0.05 * RATE)
    x = x.copy()
    x[-k:] *= np.linspace(1, 0, k)
    done = subprocess.run([str(ffmpeg), "-v", "error", "-y", "-f", "f32le", "-ar", str(RATE), "-ac", "1", "-i", "pipe:0", "-c:a", "aac", "-b:a", "160k", str(path)],
                          input=x.astype("<f4").tobytes(), capture_output=True)
    if done.returncode:
        raise SystemExit(f"ffmpeg could not write {path}: {done.stderr.decode(errors='replace')}")
    print(f"{path}: {len(x) / RATE:.1f} s, peak {peak:.3f}, rms {float(np.sqrt(np.mean(x ** 2))):.3f}")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--ffmpeg", type=Path, required=True)
    parser.add_argument("--out", type=Path, required=True)
    parser.add_argument("--sounds", type=Path, default=Path(__file__).resolve().parent / "mod/src/main/resources/assets/bwr/sounds")
    parser.add_argument("--distance", type=float, default=6.0, help="blocks from the section's shaft to the listener")
    parser.add_argument("--gain-db", type=float, default=0.0, help="fixed make-up gain of both previews (0: full scale is a sound at gain 1 with the sliders at 100 %)")
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    makeup = 10 ** (args.gain_db / 20)
    d = args.distance

    def load(*names):
        return [decode(args.ffmpeg, args.sounds / (n + ".ogg")) for n in names]

    # --- the wail: 45 s of a starved train at rated speed, from 15 s after the oil stopped (the bearing at 109 C) to 60 s (300 C), in 20 s
    wails = load("turbine_bearing_wail_a", "turbine_bearing_wail_b")
    speed, game_from = 2.25, 15.0
    state = {"t": 0.0, "c": AMBIENT_C, "damage": 0.0}

    def advance(to):  # TurbineAux.bearingStepC and bearingDamage, 20 steps a second
        while state["t"] < to:
            state["c"] += (STARVED_TARGET_C - state["c"]) * (1 - math.exp(-0.05 / BEARING_TAU_S))
            state["damage"] = min(1.0, state["damage"] + 0.012 * max(0.0, min(3.0, (state["c"] - BEARING_DAMAGE_C) / 60)) * 0.05)
            state["t"] += 0.05

    def wail_law(t):
        advance(game_from + t * speed)
        played = wail(state["c"], state["damage"], RATED_RPM)
        print(f"  wail preview {t:4.0f} s (game {state['t']:5.1f} s): bearing {state['c']:5.1f} C, shaft damage {state['damage'] * 100:5.1f} %, "
              + ("silent" if played is None else f"volume {played[0]:.2f}, pitch {played[1]:.3f}, gain at {d:g} blocks {vanilla_gain(played[0], d):.3f}"))
        return None if played is None else (vanilla_gain(played[0], d) * makeup, played[1])
    encode(args.ffmpeg, pseudo_loop(20.0, wails, wail_law, 1), args.out / "turbine-bearing-wail-preview.m4a")

    # --- the roar: one LP at rated speed, no load to full load in 12 s, held 3 s; the whine and the healthy rumble at their game levels
    roars = load("turbine_hall_roar_a", "turbine_hall_roar_b", "turbine_hall_roar_c")
    whine = load("turbine_overspeed_whine")
    rumble = load("rumble_turbine")[0]

    def roar_law(t):
        load_fraction = unit(t / 12.0)
        volume, pitch = roar(load_fraction, RATED_RPM)
        print(f"  roar preview {t:4.0f} s: load {load_fraction * 100:5.1f} %, volume {volume:.2f}, pitch {pitch:.2f}, gain at {d:g} blocks {vanilla_gain(volume, d):.3f}")
        return vanilla_gain(volume, d) * makeup, pitch
    mix = pseudo_loop(15.0, roars, roar_law, 2)
    whine_gain = vanilla_gain(WHINE_RATED_VOLUME, d)
    mix += pseudo_loop(15.0, whine, lambda t: (whine_gain * makeup, 1.0), 3)
    rumble_volume, rumble_pitch = rumble_healthy(d)
    import numpy as np
    loop = repitch(rumble, rumble_pitch)
    mix += np.tile(loop, int(len(mix) / len(loop)) + 1)[:len(mix)] * rumble_volume * makeup
    print(f"  with the whine at volume {WHINE_RATED_VOLUME} (gain {whine_gain:.3f}) and the rumble loop at volume {rumble_volume:.3f}, pitch {rumble_pitch:.2f}; "
          f"make-up gain {args.gain_db:g} dB on everything")
    encode(args.ffmpeg, mix, args.out / "turbine-hall-roar-preview.m4a")
    return 0


if __name__ == "__main__":
    sys.exit(main())
