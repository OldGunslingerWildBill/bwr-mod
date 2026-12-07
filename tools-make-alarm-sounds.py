#!/usr/bin/env python3
"""Synthesise the control-room alarm and panel sounds of the plant (docs/ALARM-SOUNDS.md) and encode them to Ogg Vorbis.

    py -3.13 tools-make-alarm-sounds.py --blender "C:/Program Files (x86)/Steam/steamapps/common/Blender/blender.exe"

Everything but the panel button click and the control switch detent is generated here from fixed-seed noise and sine waves with numpy: no other recording or sample is used or kept.
The parameters (pitch, pulse rate, on/off ratio) are the numbers in docs/ALARM-SOUNDS.md; the reference clip that was analysed to choose
them is a reference only and nothing of it is copied. Encoding is done by a separate headless Blender through Audaspace (Blender ships
FFmpeg), the way tools-make-turbine-sounds.py and tools-make-rumble-sounds.py do; the script never touches a scene or a running Blender.
All files are mono, 48 kHz, 96 kbit/s Vorbis (the horn HORN_BITRATE). Every run writes byte-identical files (seeded noise, no clock, a fixed Ogg stream serial).

  annunciator_horn.ogg        2.56 s  the annunciator horn: a chirp rising 568 to 782 Hz every 0.64 s with soft harmonics and a horn body, four whole cycles, a seamless loop.
  alarm_acknowledge.ogg       0.28 s the Acknowledge pushbutton: just the panel button click (the same samples as panel_button_click.ogg), no blip.
  annunciator_test_tone.ogg   2.56 s the annunciator TEST sound: the alarm horn itself (the same samples as annunciator_horn.ogg, from the same function, encoded the same way), looped while TEST is held.
  alarm_clear.ogg             1.8 s  the ring-back bell: a soft bell (1.18 kHz, inharmonic partials at 2.76x and 5.40x) struck gently every 0.9 s, the tails ringing on under the next ding and wrapped round the end of the file: a seamless loop that never falls silent.
  panel_button_click.ogg      0.28 s a panel pushbutton: the one recorded sound here (Pixabay, Dragon Studio, see SOUND-CREDITS.md), cut, faded and peak-normalised.
  scram_buzzer.ogg            3.0 s  the reactor scram alarm: twelve 4 Hz beeps of a 1.1 kHz buzzer, clearly not the horn.
  relay_click.ogg             0.25 s a small relay's armature: pull-in click, a bounce, the frame ringing.
  contactor_click.ogg         0.45 s a power contactor closing: a heavy clack, the frame's low modes and the magnet's 120 Hz hum dying away.
  control_switch_detent.ogg   0.2 s  a control switch turned into its detent: a recording (Marsh, from OpenLWR, used with the author's permission), cut and faded.
  control_switch_return.ogg   0.15 s the handle returning to the middle: the second event of the same recording, cut and faded the same way.
  mode_switch_turn.ogg        0.15 s the Reactor Mode Switch turned one position clockwise: a heavy cam switch's clunk, synthesised (noise in seven bands and six damped modes).
  mode_switch_return.ogg      0.12 s the Reactor Mode Switch turned back counter-clockwise: a lighter, sharper click of the same switch, synthesised the same way, 3 dB quieter.
  breaker_close.ogg           0.6 s  a breaker closing: latch clack, then the closing thud and the cabinet ringing.
  breaker_trip.ogg            0.7 s  a breaker tripping: a sharp crack, the cabinet ringing and the mechanism rattling.

The scram buzzer is matched in RMS to the turbine pseudo-loops (turbine_overspeed_whine, the fires); the
impulsive ones are peak-normalised (clicks 0.80, thumps 0.90). --report prints each sound's length, peak, RMS and dominant frequency.
"""
import argparse
import importlib.util
import subprocess
import sys
import tempfile
import wave
from pathlib import Path

import numpy as np

SAMPLE_RATE = 48_000
BITRATE = 96_000
#: The decoded file must not pass this (the game would clip it); a file that does is scaled to PEAK_TARGET and encoded again.
PEAK_LIMIT, PEAK_TARGET = 0.98, 0.93

# ---- the numbers of docs/ALARM-SOUNDS.md
# The annunciator horn, synthesised to the project owner's design: their own Audacity horn (art/sounds/annunciator_horn_owner.wav, kept as
# the design reference and never read here) set the pitch, the timing and the tone. No sample of it or of any recording is used.
#: The fundamental rises linearly from HORN_F_START to HORN_F_END (Hz) in HORN_RISE_S, then glides back (a raised cosine) in HORN_GLIDE_S.
#: alpha.66: moved a little towards the measured station alarm (563 to 786 Hz, a drop of 20 to 30 ms); the 0.640 s cycle is the owner's.
HORN_F_START, HORN_F_END = 568.0, 782.0
HORN_RISE_S, HORN_GLIDE_S = 0.612, 0.028
#: Level of the harmonics from the 2nd up, re the fundamental (dB), phase-locked to it; None: left out. The even ones lead, as measured
#: (2nd -12.7, 3rd -21.7, 4th -25.0, 5th -30.8, 7th -33.3 dB; the 6th and everything above the 7th were under the recording's floor).
#: Nothing above the 7th (5.5 kHz): nothing can alias.
HORN_HARMONICS_DB = (-14.5, -21.5, -25.0, -31.0, None, -33.5)
#: The horn body: (centre Hz, gain dB, width Hz) of three resonances, each gain / (1 + ((f - centre) / (width / 2)) ** 2) dB, applied to
#: every harmonic at its own instantaneous frequency. They give the level its measured course over a sweep: the fundamental a little
#: stronger near 608 Hz, weaker near 645 Hz, and the 2nd harmonic strongest near 1.3 kHz and falling above 1.45 kHz.
HORN_BODY = ((609.0, 3.5, 46.0), (647.0, -5.5, 36.0), (1340.0, 3.5, 260.0))
#: The short dip in level during the drop (dB), a raised cosine as long as the glide.
HORN_DROP_DIP_DB = 4.5
#: RMS of the file (a soft horn) and the number of whole cycles in it.
HORN_RMS, HORN_CYCLES = 0.082, 4
#: The horn's own Vorbis bitrate and PCM width of the encoder's input (the others: BITRATE, 16 bit).
HORN_BITRATE, HORN_PCM_BITS = 112_000, 24
HORN_ENCODED = ("annunciator_horn", "annunciator_test_tone")  # the horn and the TEST tone (the same samples) are encoded alike
SCRAM_F0, SCRAM_BEEP_HZ, SCRAM_DUTY, SCRAM_BEEPS = 1100.0, 4.0, 0.5, 12
# The alarm-cleared ding (informational: quieter than the horn).
CLEAR_F0, CLEAR_RATIOS, CLEAR_AMPS = 1180.0, (1.0, 2.76, 5.40), (1.0, 0.22, 0.05)
#: CLEAR_RING_S: the fundamental's time to fall 60 dB (22.5 dB in one CLEAR_PERIOD_S, so a ding sounds over the tail of the last
#: ones and the bell never falls silent). CLEAR_LENGTH_S: the file, a whole number of periods; the tails wrap round its end.
#: CLEAR_ATTACK_S: the strike, a raised cosine. The owner found the first continuous bell (5 ms attack, partials 1, 0.35, 0.12, peak 0.16,
#: a ding every 0.72 s) too aggressive and too fast (2026-12-05): same pitch and partial ratios, but a gentler strike (18 ms), less of the
#: two upper partials (the hard metallic part of the onset), a lower peak, and a ding every 0.9 s again.
#: Then (same day) the owner tried the alarm horn's pace (0.64 s) and settled on a ding every 0.75 s; the ring is scaled with the period
#: (2.4 s x 0.75 / 0.9 = 2.0 s) so the fall between dings stays 22.5 dB, and the file is two dings, 1.5 s.
CLEAR_RING_S, CLEAR_DECAY_SLOPE, CLEAR_ATTACK_S, CLEAR_LENGTH_S, CLEAR_PEAK = 2.4 * 0.75 / 0.9, 0.5, 0.018, 1.5, 0.13
CLEAR_PERIOD_S = 0.75
#: The panel pushbutton click: a recording (Pixabay, "button-press-3" by Dragon Studio, id 386171, Pixabay Content License; see
#: SOUND-CREDITS.md), converted to 48 kHz mono in art/sounds/panel_button_click_source.wav. The cut starts BUTTON_PRE_S before the first
#: sample over BUTTON_ONSET of the peak and is BUTTON_LENGTH_S long (the press and the release), with BUTTON_FADE_S fades at both ends.
BUTTON_SOURCE = "art/sounds/panel_button_click_source.wav"
BUTTON_PRE_S, BUTTON_ONSET, BUTTON_LENGTH_S, BUTTON_FADE_S, BUTTON_PEAK = 0.006, 0.05, 0.28, 0.003, 0.80
#: The control switch turning into its detent: a recording by Marsh, the switch sound of OpenLWR, used with the author's permission
#: (2026-12-05, see SOUND-CREDITS.md), converted to 48 kHz mono in art/sounds/control_switch_detent_source.wav. The source holds two
#: events: the handle turned into its position (at about 1.16 s) and the handle returning to the middle (at about 1.45 s). The
#: detent cut is the first (it starts SWITCH_PRE_S before the first sample over SWITCH_ONSET of the peak, SWITCH_LENGTH_S long,
#: which ends before the second event), with SWITCH_FADE_S fades at both ends. The return cut (control_switch_return) is the second:
#: the same rule, the onset looked for after the end of the first cut, SWITCH_RETURN_LENGTH_S long (the recording ends 0.153 s
#: after its start), the same fades and peak.
SWITCH_SOURCE = "art/sounds/control_switch_detent_source.wav"
SWITCH_PRE_S, SWITCH_ONSET, SWITCH_LENGTH_S, SWITCH_FADE_S, SWITCH_PEAK = 0.006, 0.05, 0.20, 0.003, 0.80
SWITCH_RETURN_LENGTH_S = 0.15
# The Reactor Mode Switch: a bigger, heavier cam switch than the control switches, synthesised (no recording). A short clip of OpenLWR's
# mode switch was analysed as a reference only: the numbers below (lengths, the course of the level, the share of the energy in each
# band, the frequencies of the strongest modes) were chosen to come close to what was measured, and no sample of that clip is read,
# copied or kept anywhere. Each sound is noise in the seven MODE_BANDS plus a few damped modes, struck by "hits".
#: The band edges (Hz) of the noise.
MODE_BANDS = ((40, 200), (200, 500), (500, 1000), (1000, 2000), (2000, 4000), (4000, 8000), (8000, 16000))
#: Each sound: length of the file (s); peak; seed; the hits (at s, gain, attack s, decay s); the level of the noise in each band (dB);
#: how much faster or slower each band dies than the hit's decay (the top dies first, the bottom rings on); the modes (Hz, decay s,
#: amplitude) and when they are struck (s); the gate that ends the sound (from s, to s: a raised cosine).
MODE_TURN = dict(length=0.15, peak=0.85, seed=91,
                 hits=((0.0, 0.58, 0.0006, 0.030), (0.0135, 0.85, 0.0020, 0.034)),
                 band_db=(-12.3, -6.1, -7.7, 0.0, -0.3, 4.7, 2.2),
                 band_decay=(1.6, 1.5, 1.3, 1.0, 0.9, 0.6, 0.5),
                 modes=((143.0, 0.030, 1.0), (414.0, 0.028, 0.9), (1193.0, 0.020, 0.8), (1657.0, 0.016, 0.6), (2721.0, 0.012, 0.5), (3486.0, 0.010, 0.4)),
                 modes_at=0.0135, mode_gain=0.9, gate=(0.078, 0.100))
MODE_RETURN = dict(length=0.12, peak=0.55, seed=97,
                   hits=((0.0, 0.20, 0.0006, 0.040), (0.0105, 1.0, 0.0004, 0.0062), (0.0105, 0.14, 0.0040, 0.150)),
                   band_db=(-12.1, -8.6, -13.1, 0.0, -0.6, 1.2, 1.8),
                   band_decay=(2.0, 1.8, 1.6, 1.0, 0.85, 0.5, 0.4),
                   modes=((129.0, 0.022, 0.35), (379.0, 0.018, 0.5), (700.0, 0.014, 0.6), (971.0, 0.010, 0.9), (1407.0, 0.008, 0.9), (1700.0, 0.007, 0.8)),
                   modes_at=0.0105, mode_gain=0.45, gate=(0.074, 0.081))

_HERE = Path(__file__).resolve().parent


def _turbine_tools():
    """The shared building blocks (noise shaping, struck-plate modes, loudness helpers) of tools-make-turbine-sounds.py."""
    spec = importlib.util.spec_from_file_location("bwr_turbine_sound_tools", _HERE / "tools-make-turbine-sounds.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def _placeholder_tools():
    """normalise_serial of tools-generate-sound-placeholders.py: replaces the encoder's random Ogg stream serial and fixes the page CRCs."""
    spec = importlib.util.spec_from_file_location("bwr_placeholder_sound_tools", _HERE / "tools-generate-sound-placeholders.py")
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def rng(seed):
    return np.random.default_rng(seed)


def tt(length_s):
    return np.arange(int(round(length_s * SAMPLE_RATE))) / SAMPLE_RATE


def place(buf, start_s, chunk):
    s = int(round(start_s * SAMPLE_RATE))
    if s < 0 or s >= len(buf):
        return
    m = min(len(chunk), len(buf) - s)
    buf[s:s + m] += chunk[:m]


def hp_noise(length_s, seed, lo, hi, tau, attack=0.0002):
    """A burst of noise between lo and hi Hz with an exponential decay: the sound of a hard contact."""
    t = tt(length_s)
    n = len(t)
    spectrum = np.fft.rfft(rng(seed).standard_normal(n))
    f = np.fft.rfftfreq(n, 1.0 / SAMPLE_RATE)
    spectrum *= ((f >= lo) & (f <= hi)) * 1.0
    x = np.fft.irfft(spectrum, n)
    x /= np.sqrt(np.mean(x ** 2)) + 1e-12
    return x * np.exp(-t / tau) * (1 - np.exp(-t / attack))


def modes(length_s, freqs, decays, amps, seed):
    """Damped sines (a struck frame's modes: not harmonic), a 0.2 ms attack."""
    t = tt(length_s)
    r = rng(seed)
    out = np.zeros(len(t))
    for f, d, a in zip(freqs, decays, amps):
        out += a * np.sin(2 * np.pi * f * t + r.uniform(0, 6.283)) * np.exp(-t / d)
    return out * (1 - np.exp(-t / 0.0002))


def falling_thump(length_s, f_hi, f_lo, sweep_tau, tau):
    t = tt(length_s)
    freq = f_lo + (f_hi - f_lo) * np.exp(-t / sweep_tau)
    return np.sin(2 * np.pi * np.cumsum(freq) / SAMPLE_RATE) * np.exp(-t / tau) * (1 - np.exp(-t / 0.0015))


def normalise_peak(x, peak):
    x = x - np.mean(x)
    return x / (np.max(np.abs(x)) + 1e-12) * peak


def fade_end(x, fade_s):
    """A short fade-out at the very end (the sound is a decay already); the start is left alone, a click's attack is the sound."""
    n = min(int(fade_s * SAMPLE_RATE), len(x) // 2)
    x = x.copy()
    if n > 0:
        x[-n:] *= np.linspace(1.0, 0.0, n)
    return x


# ---------------------------------------------------------------------------------------------------- alarms


def horn_cycle_phase():
    """(phase in turns of every sample of one cycle, the pitch trim in Hz, the whole turns per cycle, the frequency of every sample in Hz).

    The phase is the exact integral of the instantaneous frequency (no running sum), so it has no steps. A cycle is a whole number of
    samples, and both pitches are shifted by the same small trim (under 0.8 Hz) so that a cycle is also a whole number of turns: every
    cycle is then the same samples, the harmonics (whole multiples of the phase) return too, and the file loops sample-exactly.
    """
    rise, glide = int(round(HORN_RISE_S * SAMPLE_RATE)), int(round(HORN_GLIDE_S * SAMPLE_RATE))
    period_s = (rise + glide) / SAMPLE_RATE
    mean = (HORN_F_START + HORN_F_END) / 2.0  # the mean pitch of the rise and of the glide alike
    turns = round(mean * period_s)
    trim = turns / period_s - mean
    f0, f1 = HORN_F_START + trim, HORN_F_END + trim
    t = np.arange(rise) / SAMPLE_RATE
    up = f0 * t + (f1 - f0) * t * t / (2.0 * HORN_RISE_S)
    u = np.arange(glide) / SAMPLE_RATE
    # the glide's frequency is f1 + (f0 - f1) * (1 - cos(pi u / T)) / 2: continuous with the rise at both ends
    down = (f0 + f1) / 2.0 * HORN_RISE_S + f1 * u + (f0 - f1) * (u / 2.0 - HORN_GLIDE_S / (2.0 * np.pi) * np.sin(np.pi * u / HORN_GLIDE_S))
    freq = np.concatenate((f0 + (f1 - f0) * t / HORN_RISE_S, f1 + (f0 - f1) * (1.0 - np.cos(np.pi * u / HORN_GLIDE_S)) / 2.0))
    return np.concatenate((up, down)), trim, turns, freq


def horn_body_gain(freq):
    """The linear gain of the horn body at `freq` (Hz): the sum in dB of the HORN_BODY resonances. Smooth in frequency, so a harmonic
    sweeping through it changes level without a step."""
    db = np.zeros_like(freq, dtype=np.float64)
    for centre, gain, width in HORN_BODY:
        db += gain / (1.0 + ((freq - centre) / (width / 2.0)) ** 2)
    return 10.0 ** (db / 20.0)


def annunciator_horn():
    """HORN_CYCLES whole cycles of the chirp: a sine and its harmonics, each shaped by the horn body at its own frequency, and a short
    dip in level during the drop. No noise, no filter state: every cycle is the same samples."""
    phase, _, _, freq = horn_cycle_phase()
    cycle = np.zeros(len(phase))
    for k, db in enumerate((0.0,) + HORN_HARMONICS_DB, start=1):
        if db is not None:
            cycle += 10.0 ** (db / 20.0) * horn_body_gain(k * freq) * np.sin(2 * np.pi * k * phase)
    glide = int(round(HORN_GLIDE_S * SAMPLE_RATE))
    dip = 1.0 - (1.0 - 10.0 ** (-HORN_DROP_DIP_DB / 20.0)) * (0.5 - 0.5 * np.cos(2 * np.pi * np.arange(glide) / glide))
    cycle[-glide:] *= dip
    cycle -= np.mean(cycle)
    cycle *= HORN_RMS / np.sqrt(np.mean(cycle ** 2))
    return np.tile(cycle, HORN_CYCLES)


def scram_buzzer():
    beep = 1.0 / SCRAM_BEEP_HZ
    on = beep * SCRAM_DUTY
    t = tt(on)
    wave_ = np.zeros(len(t))
    for k in range(1, 18, 2):  # a square wave: odd harmonics at 1/k
        wave_ += np.sin(2 * np.pi * SCRAM_F0 * k * t) / k
    wave_ *= np.minimum(1.0, t / 0.004) * np.minimum(1.0, (on - t) / 0.006)
    out = np.zeros(int(round(SCRAM_BEEPS * beep * SAMPLE_RATE)))
    for i in range(SCRAM_BEEPS):
        place(out, i * beep, wave_)
    return out


def alarm_clear():
    """The ring-back bell as a seamless loop: a soft bell ding every CLEAR_PERIOD_S whose tail rings on under the next ones. A ding is three
    inharmonic partials (a struck bell's ratios) with a CLEAR_ATTACK_S raised-cosine attack (a soft strike, no click) and exponential decays that are shorter for
    the higher partials. Each ding is written round the end of the file (its tail wraps to the start), so the file's end runs into its
    start exactly as one ding runs into the next (every ding meets the tails before it in the same way). Everything is under 8 kHz, so nothing needs a filter."""
    n = int(round(CLEAR_LENGTH_S * SAMPLE_RATE))
    dings = int(round(CLEAR_LENGTH_S / CLEAR_PERIOD_S))
    t = tt(3.0 * CLEAR_RING_S)  # down to -180 dB: nothing is cut
    ding = np.zeros(len(t))
    for ratio, amp in zip(CLEAR_RATIOS, CLEAR_AMPS):
        tau = CLEAR_RING_S / np.log(1000.0) / ratio ** CLEAR_DECAY_SLOPE  # CLEAR_RING_S is the fundamental's time to fall 60 dB
        ding += amp * np.sin(2 * np.pi * CLEAR_F0 * ratio * t + 0.3 * ratio) * np.exp(-t / tau)
    attack = np.minimum(1.0, t / CLEAR_ATTACK_S)
    ding *= 0.5 - 0.5 * np.cos(np.pi * attack)
    out = np.zeros(n)
    for i in range(dings):
        np.add.at(out, (int(round(i * CLEAR_PERIOD_S * SAMPLE_RATE)) + np.arange(len(ding))) % n, ding)
    return normalise_peak(out, CLEAR_PEAK)


def annunciator_test_tone():
    """The annunciator TEST sound is the alarm horn itself (owner, 2026-12-06): the same function, so the two never drift."""
    return annunciator_horn()


def cut_recording(source, pre_s, onset_fraction, length_s, fade_s, after_s=None):
    """A cut out of a recorded source (16-bit mono 48 kHz): from pre_s before the first sample over onset_fraction of the peak,
    length_s long, mean removed, faded at both ends over fade_s, peak 1. With after_s, the cut is of a later event: the onset
    is the first such sample at least after_s after the first one."""
    with wave.open(str(_HERE / source), "rb") as w:
        if (w.getnchannels(), w.getframerate(), w.getsampwidth()) != (1, SAMPLE_RATE, 2):
            raise SystemExit(f"{source}: expected 16-bit mono 48 kHz")
        x = np.frombuffer(w.readframes(w.getnframes()), dtype="<i2").astype(np.float64) / 32768.0
    loud = np.abs(x) > onset_fraction * np.max(np.abs(x))
    onset = int(np.argmax(loud))
    if after_s is not None:
        later = onset + int(round(after_s * SAMPLE_RATE))
        onset = later + int(np.argmax(loud[later:]))
    start = max(0, onset - int(pre_s * SAMPLE_RATE))
    cut = x[start:start + int(round(length_s * SAMPLE_RATE))].copy()
    if len(cut) != int(round(length_s * SAMPLE_RATE)):
        raise SystemExit(f"{source}: the cut runs past the end of the recording")
    cut -= np.mean(cut)
    fade = int(fade_s * SAMPLE_RATE)
    ramp = 0.5 - 0.5 * np.cos(np.pi * np.arange(fade) / fade)
    cut[:fade] *= ramp
    cut[-fade:] *= ramp[::-1]
    return cut / np.max(np.abs(cut))


def panel_button_click_raw():
    """The pushbutton click cut out of the recording (BUTTON_SOURCE): the press and the release, faded at both ends, peak 1."""
    return cut_recording(BUTTON_SOURCE, BUTTON_PRE_S, BUTTON_ONSET, BUTTON_LENGTH_S, BUTTON_FADE_S)


def panel_button_click():
    return BUTTON_PEAK * panel_button_click_raw()


def alarm_acknowledge():
    """The Acknowledge pushbutton: just the panel button click (owner, 2026-12-06), the same samples as panel_button_click()."""
    return panel_button_click()


# ---------------------------------------------------------------------------------------------------- panel sounds


def relay_click_raw(length_s, seed):
    n = int(length_s * SAMPLE_RATE)
    out = np.zeros(n)
    place(out, 0.0, 1.0 * hp_noise(0.006, seed, 1800, 9000, 0.0009))
    place(out, 0.0, 0.8 * modes(0.04, (3100, 4700, 2250), (0.006, 0.004, 0.009), (1.0, 0.55, 0.7), seed + 1))
    place(out, 0.0, 0.5 * falling_thump(0.02, 260, 140, 0.004, 0.006))
    place(out, 0.0019, 0.45 * hp_noise(0.004, seed + 2, 2500, 9000, 0.0007))  # the armature bounces once
    place(out, 0.0019, 0.3 * modes(0.02, (3100, 4700), (0.004, 0.003), (1.0, 0.5), seed + 3))
    return out


def relay_click():
    return fade_end(normalise_peak(relay_click_raw(0.25, 31), 0.80), 0.002)


def contactor_click():
    out = np.zeros(int(0.45 * SAMPLE_RATE))
    place(out, 0.0, 1.0 * hp_noise(0.02, 41, 700, 6000, 0.004))
    place(out, 0.0, 1.0 * modes(0.3, (680, 1330, 2380, 3550), (0.030, 0.020, 0.012, 0.008), (1.0, 0.8, 0.45, 0.25), 42))
    place(out, 0.0, 1.1 * falling_thump(0.15, 190, 72, 0.012, 0.030))
    place(out, 0.011, 0.5 * hp_noise(0.012, 43, 1000, 7000, 0.003))  # the armature seats
    t = tt(0.3)
    place(out, 0.004, 0.22 * np.sin(2 * np.pi * 120.0 * t) * np.exp(-t / 0.09)
          + 0.08 * np.sin(2 * np.pi * 240.0 * t) * np.exp(-t / 0.07))  # the magnet's hum
    return fade_end(normalise_peak(out, 0.90), 0.004)


def control_switch_detent():
    """The control switch turned into its detent: the first turn cut out of Marsh's recording (SWITCH_SOURCE)."""
    return SWITCH_PEAK * cut_recording(SWITCH_SOURCE, SWITCH_PRE_S, SWITCH_ONSET, SWITCH_LENGTH_S, SWITCH_FADE_S)


def control_switch_return():
    """The control switch handle returning to the middle: the second event of Marsh's recording (SWITCH_SOURCE)."""
    return SWITCH_PEAK * cut_recording(SWITCH_SOURCE, SWITCH_PRE_S, SWITCH_ONSET, SWITCH_RETURN_LENGTH_S, SWITCH_FADE_S,
                                       after_s=SWITCH_LENGTH_S - SWITCH_PRE_S)


def band_noise(n, seed, lo, hi):
    """n samples of noise between lo and hi Hz, RMS 1."""
    spectrum = np.fft.rfft(rng(seed).standard_normal(n))
    f = np.fft.rfftfreq(n, 1.0 / SAMPLE_RATE)
    spectrum *= ((f >= lo) & (f < hi)) * 1.0
    x = np.fft.irfft(spectrum, n)
    return x / (np.sqrt(np.mean(x ** 2)) + 1e-12)


def mode_switch(spec):
    """One sound of the Reactor Mode Switch (MODE_TURN, MODE_RETURN): every hit drives noise in each of MODE_BANDS (a band's level is
    band_db, its decay the hit's times band_decay) and the main hit strikes the modes; a gate ends the sound, the rest of the file is silent."""
    t = tt(spec["length"])
    n = len(t)
    out = np.zeros(n)
    for b, ((lo, hi), db, decay) in enumerate(zip(MODE_BANDS, spec["band_db"], spec["band_decay"])):
        envelope = np.zeros(n)
        for at, gain, attack, tau in spec["hits"]:
            u = np.maximum(t - at, 0.0)
            envelope += gain * (1 - np.exp(-u / attack)) * np.exp(-u / (tau * decay)) * (t >= at)
        out += 10.0 ** (db / 20.0) * envelope * band_noise(n, spec["seed"] + b, lo, hi)
    u = np.maximum(t - spec["modes_at"], 0.0)
    r = rng(spec["seed"] + 50)
    for f, tau, amp in spec["modes"]:
        out += spec["mode_gain"] * amp * np.sin(2 * np.pi * f * u + r.uniform(0, 6.283)) * np.exp(-u / tau) * (1 - np.exp(-u / 0.0008)) * (t >= spec["modes_at"])
    g0, g1 = spec["gate"]
    out *= np.where(t < g0, 1.0, np.where(t < g1, 0.5 + 0.5 * np.cos(np.pi * (t - g0) / (g1 - g0)), 0.0))
    return normalise_peak(out, spec["peak"])


def mode_switch_turn():
    """The Reactor Mode Switch turned one position clockwise (toward RUN): the heavy clunk."""
    return mode_switch(MODE_TURN)


def mode_switch_return():
    """The Reactor Mode Switch turned back one position counter-clockwise (toward SHUTDOWN): the lighter click, 3 dB under the turn."""
    return mode_switch(MODE_RETURN)


def breaker_close():
    out = np.zeros(int(0.6 * SAMPLE_RATE))
    place(out, 0.0, 0.5 * hp_noise(0.01, 61, 1500, 8000, 0.002))  # the latch clack
    place(out, 0.0, 0.4 * modes(0.05, (1900, 2800), (0.006, 0.004), (1.0, 0.6), 62))
    place(out, 0.026, 1.0 * hp_noise(0.04, 63, 300, 5000, 0.009))  # the main contacts meet
    place(out, 0.026, 1.0 * modes(0.5, (330, 610, 1150, 1980), (0.090, 0.055, 0.030, 0.016), (1.0, 0.9, 0.5, 0.3), 64))
    place(out, 0.026, 1.2 * falling_thump(0.3, 150, 58, 0.020, 0.070))
    return fade_end(normalise_peak(out, 0.90), 0.004)


def breaker_trip():
    out = np.zeros(int(0.7 * SAMPLE_RATE))
    place(out, 0.0, 1.0 * hp_noise(0.03, 71, 400, 12000, 0.004, 0.0001))  # the sharp crack of the trip latch
    place(out, 0.0, 1.0 * modes(0.55, (360, 690, 1240, 2250, 3400), (0.110, 0.070, 0.040, 0.024, 0.014), (1.0, 0.9, 0.6, 0.4, 0.25), 72))
    place(out, 0.0, 1.1 * falling_thump(0.3, 170, 62, 0.015, 0.060))
    for i, (at, gain) in enumerate(((0.042, 0.45), (0.078, 0.32), (0.131, 0.20), (0.19, 0.12))):  # the mechanism rattles to rest
        place(out, at, gain * hp_noise(0.02, 73 + i, 800, 7000, 0.003))
        place(out, at, gain * modes(0.05, (980 + 130 * i, 1700), (0.010, 0.006), (1.0, 0.4), 80 + i))
    return fade_end(normalise_peak(out, 0.90), 0.006)


# ---------------------------------------------------------------------------------------------------- loudness


def reference_rms():
    """RMS of the turbine pseudo-loops (the mod's other sustained synthesised sounds): what the buzzer is matched to."""
    tools = _turbine_tools()
    levels = [float(np.sqrt(np.mean(x ** 2))) for name, x in tools.sounds() if name in ("turbine_overspeed_whine", "turbine_fire_oil_a", "turbine_fire_hydrogen_a")]
    return float(np.mean(levels))


def match_rms(x, rms, limit=0.9):
    """Scale x so its RMS over its *sounding* part is `rms`, unless that would push the peak over `limit`."""
    live = np.abs(x) > 0.01 * np.max(np.abs(x))
    current = float(np.sqrt(np.mean(x[live] ** 2)))
    scale = rms / current
    peak = float(np.max(np.abs(x))) * scale
    return x * (min(scale, limit / peak * scale) if peak > limit else scale)


def sounds():
    """(name, samples) of everything a run writes."""
    target = reference_rms()
    horn = annunciator_horn()
    scram = match_rms(scram_buzzer(), target)
    return [("annunciator_horn", horn), ("alarm_acknowledge", alarm_acknowledge()), ("scram_buzzer", scram), ("alarm_clear", alarm_clear()), ("annunciator_test_tone", annunciator_test_tone()),
            ("relay_click", relay_click()), ("panel_button_click", panel_button_click()), ("contactor_click", contactor_click()), ("control_switch_detent", control_switch_detent()), ("control_switch_return", control_switch_return()),
            ("mode_switch_turn", mode_switch_turn()), ("mode_switch_return", mode_switch_return()),
            ("breaker_close", breaker_close()), ("breaker_trip", breaker_trip())]


def report(name, x):
    a = np.abs(x)
    live = a > 0.01 * a.max()
    seg = x[: min(len(x), 1 << 15)]
    spec = np.abs(np.fft.rfft(seg * np.hanning(len(seg))))
    dominant = np.fft.rfftfreq(len(seg), 1.0 / SAMPLE_RATE)[int(np.argmax(spec))]
    print(f"{name}: {len(x) / SAMPLE_RATE:.3f} s, peak {a.max():.3f}, rms {np.sqrt(np.mean(x ** 2)):.3f}, "
          f"rms of the sounding part {np.sqrt(np.mean(x[live] ** 2)):.3f}, strongest line {dominant:.0f} Hz")


# ---------------------------------------------------------------------------------------------------- files


def write_wav(path, x, bits=16):
    if bits == 16:
        data = (np.clip(x, -1, 1) * 32767).astype("<i2").tobytes()
    else:  # 24 bit, rounded: the horn, whose 16-bit rounding error would be its loudest flaw
        data = np.rint(np.clip(x, -1, 1) * 8388607).astype("<i4").view(np.uint8).reshape(-1, 4)[:, :3].tobytes()
    with wave.open(str(path), "wb") as w:
        w.setnchannels(1)
        w.setsampwidth(bits // 8)
        w.setframerate(SAMPLE_RATE)
        w.writeframes(data)


def blender_encode(wav, ogg, bitrate=BITRATE):
    """Run inside a background Blender. The codec overshoots a sharp attack, so if the decoded peak passes PEAK_LIMIT the source is
    scaled to bring it to PEAK_TARGET and encoded again."""
    import aud
    for _ in range(6):
        aud.Sound.file(str(wav)).write(str(ogg), SAMPLE_RATE, aud.CHANNELS_MONO, aud.FORMAT_FLOAT32,
                                       aud.CONTAINER_OGG, aud.CODEC_VORBIS, int(bitrate), 1024)
        back = aud.Sound.file(str(ogg))
        pcm = back.data()
        if back.specs != (SAMPLE_RATE, 1) or pcm.shape[0] < SAMPLE_RATE // 20:
            raise RuntimeError(f"unexpected encoded audio {back.specs} {pcm.shape}")
        decoded = pcm[:, 0] if pcm.ndim == 2 else pcm
        peak = float(np.max(np.abs(decoded)))
        if peak <= PEAK_LIMIT:
            return decoded
        with wave.open(str(wav), "rb") as w:  # 16 bit: the horn (24 bit, peak far under the limit) never comes here
            source = np.frombuffer(w.readframes(w.getnframes()), dtype="<i2").astype(np.float64) / 32767.0
        write_wav(wav, source * (PEAK_TARGET / peak))
    raise RuntimeError(f"the decoded peak of {ogg} stays over {PEAK_LIMIT}")


def run_blender(blender, *extra):
    done = subprocess.run([str(blender), "--background", "--factory-startup", "--python-exit-code", "1",
                           "--python", str(Path(__file__).resolve()), "--", *map(str, extra)],
                          capture_output=True, text=True, creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
    if done.returncode:
        raise SystemExit(f"Blender failed:\n{done.stdout}\n{done.stderr}")
    return done.stdout


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--blender", type=Path, help="blender.exe, for the Ogg Vorbis encoding")
    parser.add_argument("--out", type=Path, default=_HERE / "mod/src/main/resources/assets/bwr/sounds")
    parser.add_argument("--report", action="store_true", help="only print each sound's length, peak and RMS; write nothing")
    parser.add_argument("--only", nargs="+", metavar="NAME", help="write only these sounds (the others are left as they are)")
    parser.add_argument("--encode", nargs=3, metavar=("WAV", "OGG", "BITRATE"), help="(internal) encode inside Blender")
    args = parser.parse_args(sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else sys.argv[1:])
    if args.encode:
        blender_encode(Path(args.encode[0]), Path(args.encode[1]), int(args.encode[2]))
        return 0
    if args.report:
        for name, signal in sounds():
            report(name, signal)
        return 0
    if not args.blender:
        parser.error("--blender is required")
    args.out.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="bwr-alarm-") as tmp:
        chosen = sounds()
        if args.only:
            unknown = sorted(set(args.only) - {name for name, _ in chosen})
            if unknown:
                parser.error(f"unknown sound(s): {', '.join(unknown)}")
            chosen = [(name, signal) for name, signal in chosen if name in args.only]
        for name, signal in chosen:
            report(name, signal)
            wav = Path(tmp) / (name + ".wav")
            horn = name in HORN_ENCODED  # the pure looping tone: 24 bit PCM in
            write_wav(wav, signal, HORN_PCM_BITS if horn else 16)
            target = args.out / (name + ".ogg")
            run_blender(args.blender, "--encode", wav, target, HORN_BITRATE if horn else BITRATE)
            target.write_bytes(_placeholder_tools().normalise_serial(target.read_bytes(), name))  # a fixed stream serial: the same bytes every run
            print(f"{target.name}: {target.stat().st_size} bytes")
    return 0


if __name__ == "__main__":
    sys.exit(main())
