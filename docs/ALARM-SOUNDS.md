# Alarm and panel sounds

The control-room sounds of the plant: the annunciator horn, the acknowledge sound, the reactor scram buzzer and the clicks of panel
controls. All eight were silent placeholders until alpha.64. They are now **synthesised from code**
([`tools-make-alarm-sounds.py`](../tools-make-alarm-sounds.py)); no recording is used in them or kept in the jar (the owner's own Audacity horn is kept in `art/sounds` as the horn's design reference).

## What the reference clip contains (measured)

The owner supplied a 5.4 s clip of the Columbia Generating Station control room to say how the alarms sound. It was analysed outside the
repository (extracted to 48 kHz mono, analysed with numpy; the clip, its audio and any spectrograms are not committed).

The clip is a screen recording of a video: a man in a green shirt stands at the control boards (caption "SIMULATION") and talks over the
alarm. The frames show no window acknowledged and no button pressed. The owner says the alarm in it is **a rising tone that drops and rises
again**, a repeating upward sweep. A first search for a steady line (dominant line within 3 % for at most 140 ms) found nothing, which fits a
sweep; the second analysis below looks for the sweep itself.

| Measure | Value |
| --- | --- |
| Length, format | 5.23 s, AAC stereo 48 kHz (mono for analysis); peak 0.685 (-3.3 dBFS), RMS 0.105 (-19.6 dBFS) |
| Speech | male voice, 90 voiced frames, pitch median 172 Hz (96-378 Hz), syllable rate 3.3-5.4 Hz; 120 Hz mains hum (+9 dB) |
| Spectrogram | 2048-point FFT, hop 256 (`spectrogram.png`), 3072-point, hop 128, steady lines subtracted (`spectrogram-whitened.png`, `spectrogram-zoom.png`), all in `sound-ref\`, not the repo |

**The sweep (hard to see, speech sits on top of it).** The alarm is far below the voice and shows only after the steady lines are removed
(per-frequency median over time). Thin straight rising ridges with harmonics (a buzzy, harmonic-rich tone, not a sine: the ridges repeat up
to at least 4-5 kHz) can be followed in 0.3-1.5 s and 2.85-4.05 s, and they end abruptly at about **1.5-1.6 s and 4.05 s**. Fitting one
sweep model (linear rise, harmonics 1-10) jointly to both cycles, against random placements of the same model:

| Quantity | Measured |
| --- | --- |
| Repetition period (drop to drop) | **2.50-2.55 s** (best fits 2.525); two drops in the clip, so only 2 cycles seen |
| Pitch at the drop (top of the sweep) | **775-825 Hz** (fundamental) |
| Pitch at the start | about **520-580 Hz** at 0.0-0.3 s and 580 Hz at 2.95 s (read off the whitened spectrogram); extrapolated to the drop, about 300 Hz |
| Sweep rate | roughly **200-400 Hz/s** (a linear rise; the span fits gave 330-400 Hz/s for the harmonic series); a rise of a factor 1.4-1.75 in the fundamental |
| Rise duration | **the whole period**: the integrated ridge score cannot separate 0.3 s from 2.5 s rises (see below); the point readings below fit the full-period rise |
| Drop | abrupt, within one analysis frame (under 20 ms) |
| Pause between sweeps | none. Ridge read from `spectrogram-whitened.png`: 520-560 Hz at t = 0, 580 Hz at 0.3 s, 790 Hz at the 1.55 s drop, 580 Hz at 2.95 s, 800 Hz at the 4.05 s drop. One 200 Hz/s linear rise from 300 to 800 Hz over 2.525 s (drops at 1.55 and 4.075 s) predicts 493, 552, 790, 577 and 795 Hz: within 50 Hz everywhere, and 2.95 s is 1.4 s after the 1.55 s drop. I use it: no pause. |
| Repeats | 2 drops (about 1.5 s and 4.05 s) in 5.2 s |
| Waveform | harmonic-rich (square/saw-like buzzer), not a pure tone |
| Level vs speech | well below the voice formants; not separable by level, so no level is taken from it |

**Confidence.** The period (2.5 s), the top pitch (about 800 Hz), the abrupt drop and the harmonic, rising character are supported (score
2.8-4.7 against a random-placement mean of 1.1). The level and the start pitch under 500 Hz (hidden by the voice) are **not** determined by this clip, and the full-period rise comes from reading the spectrogram: the numeric ridge score (summed harmonics along the line) puts it at the level of random placements (0.7 against mean 0.9, sd 0.26), so it does not confirm it. A cleaner recording of the alarm alone would. They are constants at the top of the script (`HORN_*`).

## Second reference clip (the one the horn follows)

The owner then supplied a cleaner clip (7.7 s, 48 kHz AAC, an old control board; a child and later a voice at 5.5 s on). **Reference only**:
the owner's licence claim for the video is unverified, so nothing of its audio is copied, filtered, pitch-shifted or kept; the clip, its WAV,
frames and spectrograms (`sound-ref\spectrogram2.png`, `spectrogram2-zoom.png`) stay outside the repository and jar. The horn is synthesised
from the numbers below. The alarm is plainly visible from 0 to 4.7 s as a **sawtooth chirp** with harmonics:

| Quantity | Measured |
| --- | --- |
| Repetition period | **0.635 s** (drops at 0.24, 0.88, 1.50 / 2.13, 2.78, 3.40, 4.05, 4.68 s; clean intervals 0.640, 0.626, 0.638, mean about 0.635, sd about 0.01; 1.57 Hz); 8 cycles seen |
| Rise | linear, about **565-570 Hz to 772 Hz** (average of 3 clean cycles: 564 at 0.03 s, 615 at 0.15 s, 668 at 0.30 s, 721 at 0.45 s, 771 at 0.60 s; slope about 345 Hz/s, sd of the frequency across cycles 3-8 Hz) |
| Rise duration | about **0.60 s** of the 0.635 s cycle |
| Drop | **about 20-25 ms**, from about 770 Hz to about 570-600 Hz, with a short amplitude dip (5-9 dB) during it; no pause between cycles |
| Timbre | nearly pure: 2nd harmonic **-13.3 dB** median, 3rd **-21.2 dB** (re the fundamental): a soft tone, not a buzzer |
| Amplitude over a cycle | flat within about 5 dB (slightly lower near the middle) |
| Level | the fundamental peaks near 0.013-0.02 (about -38 dBFS), 15-20 dB under the speech peaks (0.27); the horn is set to our own loudness scale (below) instead |
| Acknowledge / clear sound | **none in the clip**: no tonal event other than the chirp and the voice, so `alarm_acknowledge` keeps its design (relay click and a falling blip) |

## The sounds (all mono, 48 kHz, Ogg Vorbis 96 kbit/s, the horn 192 kbit/s, fixed seeds)

| Event | Length | What it is |
| --- | --- | --- |
| `annunciator_horn` | 2.56 s loop | **Synthesised from code, to the project owner's design** (their Audacity horn, `art/sounds/annunciator_horn_owner.wav`, set the pitch, timing and tone; none of its samples are used). A clean chirp: the fundamental rises linearly from 574 to 773 Hz in 0.60 s and glides back in 0.04 s, a cycle of 0.640 s with no pause; 2nd and 3rd harmonics at -16 and -22 dB; constant level, RMS 0.082. Four identical cycles. See "The horn" below. |
| `alarm_acknowledge` | 0.40 s | A relay click (the Acknowledge pushbutton's contact) then a soft falling blip, 720 Hz down to 540 Hz (time constant 50 ms) with a 25 % second harmonic, decaying with 70 ms. |
| `alarm_clear` | 1.80 s loop | The ring-back bell: a soft bell ding, repeated by looping the file (a ding every 1.8 s: the bell rings for 1.2 s and is silent to 1.8 s). Fundamental 1,180 Hz with inharmonic partials at 2.76x and 5.40x (amplitudes 1, 0.35, 0.12), exponential decays (the fundamental falls 60 dB in 1.0 s, the higher partials faster), a 5 ms raised-cosine attack (no click), everything under 8 kHz, peak 0.25 (RMS 0.033: much quieter than the horn). Constants `CLEAR_*` at the top of the script. Designed, not measured. |
| `scram_buzzer` | 3.00 s | Twelve beeps at 4 Hz (125 ms on, 125 ms off) of a 1.1 kHz square wave (odd harmonics, 1/k), 4 ms attack, 6 ms release: faster, higher and drier than the horn, so a scram is never mistaken for an ordinary alarm. **Not in the reference; invented.** |
| `relay_click` | 0.25 s | A small relay armature: 0.9 ms noise burst at 1.8-9 kHz, the frame ringing at 2.25, 3.1 and 4.7 kHz (decay 4-9 ms), a 260 to 140 Hz thud, and one bounce 1.9 ms later. |
| `contactor_click` | 0.45 s | A power contactor closing: a clack burst, the frame's modes at 680, 1330, 2380 and 3550 Hz (decay 30 to 8 ms), a 190 to 72 Hz thump, the armature seating 11 ms later and the magnet's 120 Hz hum dying over 90 ms. |
| `control_switch_detent` | 0.20 s | A cam switch into its detent: a 2.5-11 kHz snap (1.6 ms), 2.9, 4.3 and 5.9 kHz ringing, a 950 and 1500 Hz body and a 330 to 190 Hz plastic knock. |
| `breaker_close` | 0.60 s | The latch clack, then 26 ms later the main contacts meeting: a burst, the cabinet's modes at 330, 610, 1150 and 1980 Hz (decay 90 to 16 ms) and a 150 to 58 Hz thump. |
| `breaker_trip` | 0.70 s | A sharp crack, the cabinet ringing at 360, 690, 1240, 2250 and 3400 Hz (decay 110 to 14 ms), a 170 to 62 Hz thump and four decreasing rattles at 42, 78, 131 and 190 ms. |

**Loudness.** The scram buzzer is scaled so the RMS of its sounding part equals the mean RMS of the turbine pseudo-loops
(`turbine_overspeed_whine`, `turbine_fire_oil`, `turbine_fire_hydrogen`: 0.259), computed from the generator functions of
`tools-make-turbine-sounds.py` at run time. The impulsive sounds are peak-normalised: clicks 0.80, thumps 0.90 (the encoder's overshoot guard
keeps every decoded peak under 0.98 as in the turbine sounds). `py tools-make-alarm-sounds.py --report` prints each sound's length, peak,
RMS and strongest line.

## The horn (how it is made, and how clean it is)

The owner made a horn in Audacity after the second clip, and that horn is the design: a smooth linear rise from about 574 to 773 Hz in
about 0.60 s, a very fast drop back, no pause, a period of about 0.64 s; a nearly pure tone (2nd harmonic about -16 dB, 3rd about -22 dB);
soft (RMS 0.082). Its file (`art/sounds/annunciator_horn_owner.wav`, made by `tools-process-owner-horn.py`) was shipped for a while; it
carries a noise bed and is now **only the design reference**: the generator does not read it and it is not in the jar. The shipped horn is
synthesised from these constants of `tools-make-alarm-sounds.py`:

| Constant | Value | Meaning |
| --- | --- | --- |
| `HORN_F_START`, `HORN_F_END` | 574, 773 Hz | the fundamental at the start and the end of the rise |
| `HORN_RISE_S` | 0.60 s | the linear rise (28,800 samples) |
| `HORN_GLIDE_S` | 0.04 s | the drop: a raised-cosine glide in **frequency** from 773 back to 574 Hz (1,920 samples; 10 to 90 % of it in 24 ms), not a cut, and no dip in level |
| `HORN_HARMONICS_DB` | -16, -22 dB | the 2nd and 3rd harmonics re the fundamental, phase-locked to it (sines of 2 and 3 times the same phase). Nothing above the 3rd (2,319 Hz), so nothing can alias |
| `HORN_RMS` | 0.082 | the level (peak 0.115) |
| `HORN_CYCLES` | 4 | whole cycles in the file (2.56 s, 122,880 samples) |
| `HORN_BITRATE`, `HORN_PCM_BITS` | 192 kbit/s, 24 bit | the horn's own Vorbis bitrate, and the PCM handed to the encoder |

* **Phase.** The phase is the exact integral of the instantaneous frequency (a closed formula, no running sum), so the wave has no step
  anywhere, and the frequency is continuous where the rise meets the glide.
* **Loop.** A cycle is 30,720 samples exactly. Both pitches are shifted by the same trim of -0.0625 Hz (573.9375 to 772.9375 Hz), which
  makes a cycle exactly 431 turns of the fundamental: every cycle is then the same 30,720 samples, harmonics included, and the end of the
  file runs into its start exactly as one cycle runs into the next.
* **No noise, no envelope, no filter.** Three sines at a constant level; the mean is removed (it was -145 dB).

**Measured (alpha.64, analysis scripts outside the repository; spectrogram `sound-ref\annunciator_horn_synth_spectrogram.png`).**
"Order spectrum" means the signal resampled onto equal steps of its own phase, which turns the sweeping harmonics into three single lines,
so that everything else is noise or distortion.

| Measure | Before encoding (24-bit PCM) | The shipped file, decoded |
| --- | --- | --- |
| 2nd, 3rd harmonic re the fundamental | -16.00, -22.00 dB | -16.01, -22.02 dB |
| Largest line that is not one of the three harmonics | -159 dB | -61 dB (within 0.5 % of the fundamental: the codec's slow modulation of the tone) |
| Everything that is not a harmonic, summed (THD + noise) | **-127 dB** (16-bit PCM would give -78 dB) | -48.7 dB, all of it close to the three harmonics; -39.8 dB at 96 kbit/s |
| 4th and higher harmonics | under -163 dB | under -122 dB |
| Floor above 3 kHz (8192-point frames in the rise) | -140 dB | -139 dB |
| DC | -145 dB | -105 dB |
| Pitch from the upward zero crossings | 574.2 to 772.8 Hz (whole turns), within 0.011 Hz of the design in the rise | 574.1 to 772.8 Hz, within 0.38 Hz in the rise (0.09 Hz rms); 2.2 Hz at 96 kbit/s |
| Largest sample-to-sample step | 0.01792 (the tone's own steepest slope allows 0.01797) | 0.01810 |
| Peak, RMS | 0.1150, 0.0820 | 0.1178, 0.0829 |
| Loop: the file played twice | the 4,000 samples around the join equal those around an inner cycle boundary bit for bit; no content between the lines of the doubled file's spectrum (-320 dB) | step across the join 0.0129 (the source's own step there is 0.0133: a jump of 0.0004, 49 dB under the tone's amplitude); in a 43 ms frame on the join the spectrum above 3 kHz is at most -83 dB re the tone (above 6 kHz -94 dB); the three inner cycle boundaries decode as the source does (-121 dB) |

So the source is clean far beyond the 70 dB asked for; what is left in the game's file is what Ogg Vorbis does to a sweeping tone. **Vorbis
quality:** the bitrate was raised from 96 to 192 kbit/s for the horn alone because it measurably helps (non-harmonic content -39.8 to
-48.7 dB, pitch wobble 2.2 to 0.4 Hz, the join's jump 0.0028 to 0.0004 in the second difference); 208 to 240 kbit/s measured the same within
1.5 dB, and above 240 kbit/s this encoder silently falls back to a lower quality (-38 dB). The file is 15.8 kB.

## Where they play

* **Horn.** `AlarmHorns` (server) keeps one looping horn per **reactor controller**, per **turbine train** (at its first section) and per
  **panel group** (at the group's first block). It starts when a *new* alarm window comes in (a window in the machine's `AlarmSequence`, or
  an annunciator window of a panel going into alarm) and stops when the last unacknowledged window is acknowledged, when a machine's windows
  clear, or when SILENCE is pressed on an annunciator control module. A panel window that clears before anyone acknowledges it rings back (see below), so its horn stops at the clear. One horn per key however many windows alarm.
  It is a **positional loop**: the server sends the players within 48 blocks an "on" when it starts and again every second; each client plays
  a looping sound at the horn's position with a 24 block attenuation distance (`sounds.json`), and lets it lapse 70 ticks after the repeats
  stop, so a lost "off", a broken block or an unloaded chunk cannot leave it ringing (the horn also asks its owner every second whether an
  unacknowledged alarm is still there). Loading a world, loading a chunk or re-reading a panel never starts a horn, even with an alarm saved in
  it: only a new alarm seen while the world runs does. Horns are not saved. At most 256 horns sound at once.
* **Acknowledge sound.** Played at the machine or the panel block when an Acknowledge changes something: the reactor panel's and the turbine
  screen's ACK button, a panel pushbutton with the ACK role, the annunciator control module's ACK. No sound when there is nothing to acknowledge.
* **Ring-back (alarm cleared).** The windows follow ISA-18.1 sequence R. When a window's condition clears, whether it was acknowledged or not, it does not go dark but **rings back**: it flashes slowly (0.5 Hz, against the 1.25 Hz of a new alarm) and a **ring-back bell**, the looped `alarm_clear` ding (every 1.8 s), sounds at the same place as the group's horn until a player presses Acknowledge, which takes every ring-back window dark and silences the bell. If the condition returns while ringing back it is a new alarm (fast flash, horn). Machines: reactor controller and turbine train windows (`AlarmSequence`: level code 3 of a window's bits is ring-back, saved in the same `AlarmWindows` value, only while a window is in or ringing back); panels: `AnnunciatorLogic` states `RINGBACK` (saved as state 3). One bell per machine or panel group like the horn (`AlarmHorns`, kind ring-back), sent to the players within 48 blocks when it starts and every second after, lapsing on the client when the repeats stop, never started by a world or chunk load, a panel re-read or a rebind, and played at the **`alarmHornVolume` option** (0 silences it). A horn and a bell can sound at once when a group has a new alarm and a cleared one. SILENCE on an annunciator control module silences both. With `alarmWindowFlash` off a ring-back window is steadily lit with a black mark in each *bottom* corner (an unacknowledged alarm's marks are at the top).
* **Scram buzzer.** Played once at the reactor controller when its SCRAM window goes red (the scram signal comes in; a half scram is not a
  scram). A scram already in progress when the world loads makes no sound.
* **Relay click**: an interlock relay trips or is reset. **Control switch detent**: a panel control switch handle moves to a new position.
  **Breaker close / trip**: the grid tie's export breaker closes or trips. **`contactor_click`** has no natural event in the mod yet and is
  not played anywhere.

## Options (client, `bwr-visuals.toml`)

* `alarmWindowFlash` (existing): the windows flash while unacknowledged; unchanged and independent of the horn.
* `alarmHornVolume` (new, 0.0 to 1.0, default 1.0): the horn's volume on top of the game's Blocks slider; 0 turns the horn off (no sound
  instance is created). The acknowledge sound, buzzer and clicks follow the Blocks slider only.

## Regenerating

`py -3.13 tools-make-alarm-sounds.py --blender "C:/Program Files (x86)/Steam/steamapps/common/Blender/blender.exe"` rewrites the eight files
byte for byte (fixed seeds, fixed Ogg serial). `tools-audit-sounds.py` checks them (mono, 48 kHz, length, size floor that a silent placeholder
cannot meet; the horn must be exactly 2.56 s, four whole cycles).
