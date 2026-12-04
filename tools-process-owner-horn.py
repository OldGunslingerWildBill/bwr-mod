#!/usr/bin/env python3
"""Turn the project owner's own horn (made in Audacity) into the authoring source of the annunciator_horn sound.

    py -3.13 tools-process-owner-horn.py <alarm_rebuilt_preview.wav> [art/sounds/annunciator_horn_owner.wav]

The owner's file (alarm_synthesized_close_v2_preview.wav) is a 24-bit mono WAV of a clean synthesised chirp (about 574 to 773 Hz, a cycle of
about 0.64 s, 2nd and 3rd harmonics at -16.3 and -21.6 dB) with a faint broadband hiss. This script changes nothing about its sound except:
(0) a light denoise, a smooth zero-phase low-pass at LOWPASS_HZ (order LOWPASS_ORDER) that takes the hiss above the tone's harmonics down and
leaves the tone alone; (1) mixes to mono if it is not; (2) cuts exactly
one cycle between two drop points (the cut points are searched near the first and second drop for the best waveform match across the seam,
and the seam is a 3 ms equal-power crossfade); (3) repeats that cycle CYCLES times, so the file is a whole number of cycles and loops with
no click; (4) applies one gain so the RMS equals TARGET_RMS (the level of the previous synthesised horn, 0.0819: a soft horn); (5) writes 16-bit mono
48 kHz PCM. That file was the shipped horn for a while; it is now the design reference only: tools-make-alarm-sounds.py synthesises
the horn from its measured pitch, timing and tone and does not read it.
"""
import sys
import wave
from pathlib import Path

import numpy as np

SR = 48_000
CYCLES = 4
TARGET_RMS = 0.0819
CROSSFADE_S = 0.003
PERIOD_S = (0.62, 0.65)
LOWPASS_HZ, LOWPASS_ORDER = 3500.0, 4


def read_mono(path):
    with wave.open(str(path), "rb") as w:
        sw, ch, rate = w.getsampwidth(), w.getnchannels(), w.getframerate()
        raw = np.frombuffer(w.readframes(w.getnframes()), dtype=np.uint8).reshape(-1, sw)
    if rate != SR:
        raise SystemExit(f"expected {SR} Hz, got {rate}")
    v = sum(raw[:, i].astype(np.int64) << (8 * i) for i in range(sw))
    v = np.where(v >= 1 << (8 * sw - 1), v - (1 << (8 * sw)), v) / float(1 << (8 * sw - 1))
    return v.reshape(-1, ch).mean(axis=1)


def denoise(x):
    """A smooth, zero-phase low-pass (magnitude 1/sqrt(1+(f/fc)^(2n))): the tone and its harmonics (all below 2.5 kHz) are not touched."""
    X = np.fft.rfft(x)
    f = np.fft.rfftfreq(len(x), 1.0 / SR)
    return np.fft.irfft(X / np.sqrt(1.0 + (f / LOWPASS_HZ) ** (2 * LOWPASS_ORDER)), len(x))


def levels(x):
    """(fundamental, 2nd, 3rd harmonic, hiss) in dB re full scale, as band RMS: 500-850, 1000-1700, 1500-2550 Hz and 4-16 kHz."""
    X = np.abs(np.fft.rfft(x * np.hanning(len(x)))) ** 2
    f = np.fft.rfftfreq(len(x), 1.0 / SR)
    norm = np.sum(np.hanning(len(x)) ** 2)
    band = lambda lo, hi: 10 * np.log10(2 * X[(f >= lo) & (f < hi)].sum() / norm / len(x) + 1e-20) + 3.0
    return band(500, 850), band(1000, 1700), band(1700, 2550), band(4000, 16000)


def best_cut(x):
    """(start, end) of one cycle: starts near the first drop, ends near the second, minimising the jump across the seam."""
    w = 96
    best = None
    for s in range(int(0.100 * SR), int(0.140 * SR)):
        for e in range(s + int(PERIOD_S[0] * SR), min(s + int(PERIOD_S[1] * SR), len(x) - w - int(CROSSFADE_S * SR) - 1)):
            a, b = x[s:s + w], x[e:e + w]
            d = float(np.sum((a - b) ** 2))
            if best is None or d < best[0]:
                best = (d, s, e)
    return best[1], best[2]


def make(x):
    s, e = best_cut(x)
    n = int(CROSSFADE_S * SR)
    cyc = x[s:e].copy()
    t = np.linspace(0, np.pi / 2, n)
    # the cycle's first n samples fade in from the audio that follows the end of the cycle: x[e:e+n] continues the cycle into the next one
    cyc[:n] = x[s:s + n] * np.sin(t) + x[e:e + n] * np.cos(t)
    out = np.tile(cyc, CYCLES)
    rms = float(np.sqrt(np.mean(out ** 2)))
    gain = TARGET_RMS / rms
    return out * gain, s, e, gain, rms


def main():
    src = Path(sys.argv[1])
    dst = Path(sys.argv[2]) if len(sys.argv) > 2 else Path(__file__).resolve().parent / "art/sounds/annunciator_horn_owner.wav"
    raw = read_mono(src)
    clean = denoise(raw)
    before, after = levels(raw), levels(clean)
    print("band levels dB (fund, 2nd, 3rd, hiss 4-16k) before %s after %s; hiss %.1f dB, tone changes %s dB" % (
        np.round(before, 1), np.round(after, 1), after[3] - before[3], np.round(np.array(after[:3]) - np.array(before[:3]), 2)))
    out, s, e, gain, rms = make(clean)
    dst.parent.mkdir(parents=True, exist_ok=True)
    with wave.open(str(dst), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(2)
        w.setframerate(SR)
        w.writeframes((np.clip(out, -1, 1) * 32767).astype("<i2").tobytes())
    print(f"cycle {s / SR:.4f}-{e / SR:.4f} s ({(e - s) / SR:.4f} s, {(e - s)} samples) x {CYCLES} = {len(out) / SR:.3f} s; "
          f"source rms {rms:.4f}, gain {gain:.4f} ({20 * np.log10(gain):+.1f} dB), peak {np.max(np.abs(out)):.3f} -> {dst}")


if __name__ == "__main__":
    main()
