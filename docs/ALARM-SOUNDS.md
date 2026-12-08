# Alarm and panel sounds

The control-room sounds of the plant: the annunciator horn, the acknowledge sound, the reactor scram buzzer and the clicks of panel
controls. All were silent placeholders until alpha.64. They are now **synthesised from code**
([`tools-make-alarm-sounds.py`](../tools-make-alarm-sounds.py)); no recording is used in them or kept in the jar (the owner's own Audacity horn is kept in `art/sounds` as the horn's design reference). The one exception, since alpha.66, is the annunciator buttons' click
(`panel_button_click`, and the start of `alarm_acknowledge`): a royalty-free recording, see "The button click" below.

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
| Acknowledge / clear sound | **none in the clip**: no tonal event other than the chirp and the voice, so `alarm_acknowledge` is just the button click (since 2026-12-06) |

## Timbre and envelope of the second clip (alpha.66, measurement only)

The owner found the horn "a little too off still". The second clip was measured again, for tone and level this time. As before it was only
**measured**: no sample of it, no filtered or shifted copy, no STFT, phase, envelope-follower or vocoder data of it goes into the horn or the
repository. What is taken from it is the short list of numbers below; the horn is synthesised from the constants they led to.

**Method.** Seven clean cycles (0.28 to 4.69 s). A linear chirp is fitted to each cycle; each harmonic k is then read by multiplying the
clip with a sine at k times the fitted phase and averaging over 20 ms, in 12 equal steps of the rise; the median of the seven cycles is
taken. The same reading at k + 0.5 (between the harmonics) gives the recording's own floor: room noise and voices, about -21 dB re the
fundamental at the 1st harmonic and -41 dB at the 10th.

| Quantity | Measured |
| --- | --- |
| Period | **0.630 s** (rise starts 0.6303, 0.6298, 0.6382, 0.6231, 0.6260, 0.6322, 0.6293 s apart; sd 0.005) |
| Rise | linear, **563 to 786 Hz** (fitted start and end of the rise; slope 372 Hz/s, sd 6 across cycles; deviation from a straight line under 3.2 Hz). The earlier reading (565 to 772 Hz) came from a 43 ms window, which averages the top of the rise down |
| Drop | the best fit is a smooth glide of **20 to 30 ms** (12 to 30 ms fit almost equally well; 40 ms and more, and a cut of 4 ms, fit worse) |
| Dip during the drop | the fundamental falls by a median of **3.5 to 6.6 dB** for about 15 ms in the middle of the glide |
| Harmonics, mean over the rise, re the fundamental (floor removed) | 2nd **-12.7 dB**, 3rd **-21.7**, 4th **-25.0**, 5th **-30.7**, 7th **-33.2**; the 6th and the 8th to 12th are within 1.1 dB of the floor (under about -36 to -42 dB): not resolved |
| Odd and even | the even harmonics lead: 2nd + 4th together -12.4 dB, 3rd + 5th + 7th together -20.9 dB |
| Fundamental over the rise (12 steps, dB re its mean; 583 to 775 Hz) | +1.7, +3.8, +3.7, -4.6, -6.0, -0.9, -3.7, -1.0, -2.2, -1.6, -1.2, +0.6: stronger near 600 to 620 Hz, a narrow dip near 635 to 655 Hz, then nearly flat (sd across cycles 1.9 dB) |
| 2nd harmonic over the rise (dB re its mean; 1166 to 1550 Hz) | -2.6, -3.2, +3.7, -1.5, -3.1, +1.0, +5.5, -2.0, -0.7, -1.2, -7.8, -7.1: strongest around 1.24 to 1.38 kHz, 7 dB down above 1.5 kHz |
| 3rd, 4th harmonic over the rise | within about 2.5 dB of flat |
| Buzz or roughness | **no line** of amplitude or frequency modulation between 15 and 150 Hz. The level does flutter irregularly at all of those rates (about 10 dB over the floor reading), as the room's reflections would make a sweeping tone do; it is not a property that can be given to the horn as a number, and none is |
| Noise | not separable from the room and the voices; none is added |

**What it means.** The tone is soft but not as pure as the horn was: more 2nd harmonic, and a 4th, 5th and 7th that the horn lacked.
The level is not constant over a sweep: it swells early and dips near 645 Hz in every cycle. Part of that is surely the room
of the recording, but it is what the clip sounds like, so the horn gets a small "body" that does the same.

## The sounds (all mono, 48 kHz, Ogg Vorbis 96 kbit/s, the horn 112 kbit/s, fixed seeds)

| Event | Length | What it is |
| --- | --- | --- |
| `annunciator_horn` | 2.56 s loop | **Synthesised from code, to the project owner's design** (their Audacity horn, `art/sounds/annunciator_horn_owner.wav`, set the pitch, timing and soft tone; none of its samples are used), moved towards the measured station alarm in alpha.66. A chirp: the fundamental rises linearly from 568 to 782 Hz in 0.612 s and glides back in 0.028 s with a 4.5 dB dip, a cycle of 0.640 s with no pause; harmonics 2, 3, 4, 5 and 7 at -14.5, -21.5, -25, -31 and -33.5 dB, shaped by a three-resonance horn body; RMS 0.082. Four identical cycles. See "The horn" below. |
| `alarm_acknowledge` | 0.28 s | Just the annunciator button click: the same samples as `panel_button_click` (the recording, see below), from the same function (`alarm_acknowledge()` returns `panel_button_click()`). The falling blip it had until 2026-12-06 is gone (owner request). The event name is kept. |
| `alarm_clear` | 1.50 s loop | The ring-back bell, **continuous since alpha.66**: a soft bell struck gently every 0.75 s whose tail rings on under the next dings, so the bell never falls silent (the level between dings stays within 22 dB of the ding's). Fundamental 1,180 Hz with inharmonic partials at 2.76x and 5.40x (amplitudes 1, 0.22, 0.05), exponential decays (the fundamental falls 60 dB in 2.4 s, the higher partials faster), an 18 ms raised-cosine attack (a soft strike, no click), everything under 8 kHz, peak 0.13 (RMS 0.034: 7.7 dB under the horn). The file holds two dings; every tail is wrapped round the end of the file, so the loop point is as smooth as any other sample. Constants `CLEAR_*` at the top of the script. Designed, not measured. |
| `annunciator_test_tone` | 2.56 s loop | The annunciator TEST sound: **the alarm horn itself** (the alert tone), at the owner's request ("test tone uses same alarm as alert"; it was the ring-back bell from 2026-12-05 to 2026-12-06). The generator makes it with the same function as `annunciator_horn` (`annunciator_test_tone()` returns `annunciator_horn()`) and encodes it the same way (24 bit PCM in, `HORN_BITRATE`), so the two cannot drift and it loops seamlessly: the same samples, and the two files decode to the same PCM (they differ only in the Ogg stream serial). The event and file name are kept, so code, subtitle and the one-tone-per-set logic are unchanged. (It was a two-tone warble, 850 and 1,062 Hz, until 2026-12-05.) |
| `panel_button_click` | 0.28 s | The annunciator buttons' click, press and release: **a recording**, not synthesised. See "The button click" below. |
| `scram_buzzer` | 3.00 s | Twelve beeps at 4 Hz (125 ms on, 125 ms off) of a 1.1 kHz square wave (odd harmonics, 1/k), 4 ms attack, 6 ms release: faster, higher and drier than the horn, so a scram is never mistaken for an ordinary alarm. **Not in the reference; invented.** |
| `relay_click` | 0.25 s | A small relay armature: 0.9 ms noise burst at 1.8-9 kHz, the frame ringing at 2.25, 3.1 and 4.7 kHz (decay 4-9 ms), a 260 to 140 Hz thud, and one bounce 1.9 ms later. |
| `contactor_click` | 0.45 s | A power contactor closing: a clack burst, the frame's modes at 680, 1330, 2380 and 3550 Hz (decay 30 to 8 ms), a 190 to 72 Hz thump, the armature seating 11 ms later and the magnet's 120 Hz hum dying over 90 ms. |
| `control_switch_detent` | 0.20 s | A control switch turned into its detent: **a recording** by Marsh (OpenLWR's switch sound, used with the author's permission). See "The control switch" below. |
| `control_switch_return` | 0.15 s | The control switch handle returning to the middle: the second event of the same **recording** by Marsh (OpenLWR's switch sound, used with the author's permission). See "The control switch" below. |
| `mode_switch_turn` | 0.15 s | The Reactor Mode Switch turned one position clockwise: synthesised. A first contact, then 13.5 ms later the cam dropping into its detent: noise in seven bands (40 Hz to 16 kHz, the top dying about three times faster than the bottom), modes at 143, 414, 1193, 1657, 2721 and 3486 Hz (decay 30 to 10 ms), gated out between 78 and 100 ms; the rest is silence. Peak 0.85. See "The mode switch" below. |
| `mode_switch_return` | 0.12 s | The Reactor Mode Switch turned back counter-clockwise: synthesised the same way, sharper and lighter. A light contact, a short hard click 10.5 ms later (decay 6 ms), a low tail, modes at 129, 379, 700, 971, 1407 and 1700 Hz (decay 22 to 7 ms), gated out between 74 and 81 ms. Peak 0.55. |
| `breaker_close` | 0.60 s | The latch clack, then 26 ms later the main contacts meeting: a burst, the cabinet's modes at 330, 610, 1150 and 1980 Hz (decay 90 to 16 ms) and a 150 to 58 Hz thump. |
| `breaker_trip` | 0.70 s | A sharp crack, the cabinet ringing at 360, 690, 1240, 2250 and 3400 Hz (decay 110 to 14 ms), a 170 to 62 Hz thump and four decreasing rattles at 42, 78, 131 and 190 ms. |

**Loudness.** The scram buzzer is scaled so the RMS of its sounding part equals the mean RMS of the turbine pseudo-loops
(`turbine_overspeed_whine`, `turbine_fire_oil`, `turbine_fire_hydrogen`: 0.259), computed from the generator functions of
`tools-make-turbine-sounds.py` at run time. The impulsive sounds are peak-normalised: clicks 0.80, thumps 0.90 (the encoder's overshoot guard
keeps every decoded peak under 0.98 as in the turbine sounds). `py tools-make-alarm-sounds.py --report` prints each sound's length, peak,
RMS and strongest line.

## The horn (how it is made)

The owner made a horn in Audacity after the second clip, and that horn is the design: a smooth linear rise in about 0.60 s, a very fast
drop back, no pause, a period of 0.64 s, a soft tone, a soft level (RMS 0.082). Its file (`art/sounds/annunciator_horn_owner.wav`, made by
`tools-process-owner-horn.py`) was shipped for a while; it carries a noise bed and is now **only the design reference**: the generator does
not read it and it is not in the jar. In alpha.66 the horn was moved towards the measured station alarm (section above): the owner's
period, level and soft character are kept; the pitch ends, the drop, the harmonics and the level over a sweep follow the measurement.
The shipped horn is synthesised from these constants of `tools-make-alarm-sounds.py`, and from nothing else:

| Constant | Value (until alpha.66) | Meaning |
| --- | --- | --- |
| `HORN_F_START`, `HORN_F_END` | 568, 782 Hz (574, 773) | the fundamental at the start and the end of the rise (measured 563, 786) |
| `HORN_RISE_S` | 0.612 s (0.60) | the linear rise; 350 Hz/s (measured 372: the owner's longer cycle is kept) |
| `HORN_GLIDE_S` | 0.028 s (0.04) | the drop: a raised-cosine glide in **frequency**, not a cut (measured 20 to 30 ms) |
| `HORN_DROP_DIP_DB` | 4.5 dB (none) | a raised-cosine dip in level as long as the glide (measured 3.5 to 6.6 dB) |
| `HORN_HARMONICS_DB` | -14.5, -21.5, -25, -31, none, -33.5 dB (-16, -22) | harmonics 2 to 7 re the fundamental before the body, phase-locked to it (sines of k times the same phase). Nothing above the 7th (5.5 kHz), so nothing can alias |
| `HORN_BODY` | (609 Hz, +3.5 dB, 46 Hz), (647 Hz, -5.5 dB, 36 Hz), (1340 Hz, +3.5 dB, 260 Hz) (none) | the horn body: three resonances (centre, gain, width), each `gain / (1 + ((f - centre) / (width / 2))^2)` dB, applied to every harmonic at its own instantaneous frequency. It makes the fundamental swell early in the sweep and dip near 647 Hz, and lifts the 2nd harmonic around 1.3 kHz |
| `HORN_RMS` | 0.082 (same) | the level (peak 0.150, was 0.115) |
| `HORN_CYCLES` | 4 (same) | whole cycles in the file (2.56 s, 122,880 samples) |
| `HORN_BITRATE`, `HORN_PCM_BITS` | 112 kbit/s, 24 bit (192) | the horn's own Vorbis bitrate, and the PCM handed to the encoder. With the harmonics the 192 kbit/s file was 23.8 kB, over the audit's 20 kB; 112 kbit/s gives 19.1 kB and measures the same (decoded minus source: -38.3 dB against -38.7 dB) |

* **Phase.** The phase is the exact integral of the instantaneous frequency (a closed formula, no running sum), so the wave has no step
  anywhere, and the frequency is continuous where the rise meets the glide.
* **Loop.** A cycle is 30,720 samples exactly. Both pitches are shifted by the same small trim, which makes a cycle a whole number of
  turns of the fundamental (432): every cycle is then the same 30,720 samples, harmonics, body and dip included, and the end of the file
  runs into its start exactly as one cycle runs into the next.
* **No noise, no filter state.** Six sines, each with a gain that depends only on its frequency at that instant; the mean is removed.

**How close it is (alpha.66).** The old and the new horn were read with the method used on the clip (same 12 steps, same 20 ms averaging)
and compared with the clip's numbers:

| Error against the clip | Horn until alpha.66 | Horn now |
| --- | --- | --- |
| Harmonic levels, 2nd and 3rd (rms) | 3.4 dB (-16.9, -24.1 against -12.7, -21.7) | 0.4 dB (-12.2, -21.5) |
| Harmonic levels, all five resolved (2, 3, 4, 5, 7; a missing harmonic counted as -60 dB) | 23.8 dB (4th, 5th and 7th missing) | 0.44 dB (-12.2, -21.5, -25.1, -31.2, -33.9) |
| Fundamental level over the rise (rms over 12 steps) | 3.04 dB (flat) | 1.77 dB |
| 2nd harmonic level over the rise | 3.51 dB | 3.54 dB (not improved: its fine up-and-down is the room's and is not copied) |
| Pitch contour over the rise (rms, time counted from the middle of the drop) | 7.3 Hz | 3.9 Hz |
| Averaged spectrum, third-octave bands 500 Hz to 5 kHz, floored at -30 dB (rms) | 14.0 dB | 11.7 dB (the rest is the clip's room noise and voices between the harmonics, which the horn does not have) |
| Period | 0.640 s against 0.630 s | the same: the owner's 0.640 s is kept (the audit pins the file to 2.56 s) |

**Not derived from the clip.** The generator reads no audio for the horn. As a check, the normalised cross-correlation (NCC) of the shipped
horn, decoded, against the whole clip, at every lag: the whole 2.56 s file **0.137** (old horn 0.105); one 0.64 s cycle 0.42 (old horn
0.28). For scale: a slice of the clip against the clip is 1.000, the same slice resampled 1 % sharp is 0.40, white noise is 0.025. A
copy or a filtered copy of the clip would score near 1; a clean chirp with the same pitch course must score some tenths against a
recording of such a chirp, and the new horn scores more than the old only because its pitch course is nearer.

**The shipped file, decoded.** Peak 0.151, RMS 0.0827. Played twice in a row, the step across the join is 0.0170 (largest step inside the
file 0.0254) and the second difference at the join 0.0019 (largest inside 0.0044); in a 43 ms frame on the join the spectrum above 9 kHz
is at most -87 dB re the tone. The measurements of the earlier, three-sine horn (THD + noise -127 dB before encoding and so on) no longer
apply and were removed with it; analysis scripts are kept outside the repository.

## The ring-back bell's loop (alpha.66)

Until alpha.66 the bell rang for 1.2 s and was silent to 1.8 s. Now a ding is struck every 0.75 s (`CLEAR_PERIOD_S`, the horn's cycle) and rings for 1.71 s
to -60 dB (`CLEAR_RING_S`), so each ding sounds over the tails of the ones before: the level falls 22.5 dB between dings. (History: the
first continuous bell had a ding every 0.9 s; the owner then asked for it 1.25 times as fast, 0.72 s ringing 1.92 s; on 2026-12-05 the
owner found that one "still too fast" and too aggressive and chose 0.9 s again, with the same tone but a softer strike: the attack went
from 5 ms to 18 ms, the two upper partials from 0.35 and 0.12 to 0.22 and 0.05 of the fundamental (4 and 7.6 dB less of the hard metallic
part of the onset), the peak from 0.16 to 0.13. Pitch and partial ratios are the same.) The same day the owner tried the horn's pace, 0.64 s, and settled on 0.75 s, the ring scaled with it. The file is two periods, 1.5 s. Each ding is
added to the file modulo its length (the tail wraps to the start), which makes the loop exact. Decoded file: peak 0.131, 20 ms level
between 0.0060 and 0.075 (21.9 dB), never under -40 dB re its loudest; step across the loop join 0.002 (largest inside 0.028, was 0.044);
above 8 kHz -86 dB re the strongest line; RMS 0.034, 7.7 dB under the horn.

## The button click (alpha.66)

`panel_button_click` is the one recorded sound of this set: "button-press-3" by Dragon Studio on Pixabay (file
`dragon-studio-button-press-3-386171.mp3`, id 386171), supplied by the project owner and used under the
[Pixabay Content License](https://pixabay.com/service/license-summary/) (use in a game or mod is allowed, no attribution is required, the
sound may not be sold or passed on by itself as a sound file). `art/sounds/panel_button_click_source.wav` is its 48 kHz mono conversion
(ffmpeg, `-ac 1 -ar 48000`, metadata dropped). The script cuts 0.28 s out of it, from 6 ms before the press to after the release, removes
the mean, fades 3 ms in and out (raised cosine) and normalises the peak to 0.80, the level of `relay_click`; it is encoded like the others.
`alarm_acknowledge` is this same click, nothing added. `relay_click` is unchanged and still what relays play.

## The mode switch (alpha.67)

`mode_switch_turn` and `mode_switch_return` are synthesised (`mode_switch()` with `MODE_TURN` and `MODE_RETURN` in the script): no
recording. A short clip of OpenLWR's mode switch was analysed as a reference only, and nothing of it is copied or kept. What was measured
there and used as parameters: the turn is about 105 ms long, builds for about 15 ms, then falls about 16 dB in 50 ms; the turn back is
about 75 ms, peaks within 10 to 15 ms, drops 12 dB in 15 ms and holds a tail near -18 dB; the share of the energy in the bands 0-200,
200-500, 500-1000, 1000-2000, 2000-4000, 4000-8000 and 8000-16000 Hz (turn: -11.4, -10.2, -13.6, -6.8, -7.8, -5.4, -8.9 dB of the total;
turn back: -15.5, -12.7, -11.8, -5.6, -6.2, -7.6, -7.8 dB); the frequencies of the strongest modes; and the turn back being about 3 dB
under the turn in peak. The Reactor Mode Switch plays `mode_switch_turn` for an accepted step clockwise (toward RUN) and
`mode_switch_return` for a step counter-clockwise (toward S/D), at the control switches' volume; nothing else plays them.

## The control switch (alpha.66)

`control_switch_detent` is also a recording: Switch sound by Marsh, from OpenLWR, used with the author's permission (2026-12-05). `art/sounds/control_switch_detent_source.wav` is its
48 kHz mono conversion (ffmpeg, `-ac 1 -ar 48000`, metadata dropped); the clip holds two events, the handle turned into its position (at
about 1.16 s) and the handle returning to the middle (at about 1.45 s). The script cuts the first, 0.20 s from 6 ms before it starts (it
ends before the second event), removes the mean, fades 3 ms in and out and normalises the peak to 0.80. It replaces the synthesised
cam-switch snap of alpha.64. `control_switch_return` is the second event of the same recording (Marsh, from OpenLWR, used with the
author's permission): 0.15 s from 6 ms before the first loud sample after the first cut ends, with the same fades and peak. A control
switch plays `control_switch_detent` when its handle is turned to the left or right position and `control_switch_return` when the handle
goes back to the middle (the spring return, or a turn back by hand). Only the turn-handle control switches play them; push-turn, key and
toggle switches are unchanged.

## Where they play

* **Horn.** `AlarmHorns` (server) keeps one looping horn per **reactor controller**, per **turbine train** (at its first section) and per
  **panel group** (at the group's first block). It starts when a *new* alarm window comes in (a window in the machine's `AlarmSequence`, or
  an annunciator window of a panel going into alarm) and stops when the last unacknowledged window is acknowledged, when a machine's windows
  clear, or when SILENCE is pressed on an annunciator control module. A panel window that clears before anyone acknowledges it rings back (see below), so its horn stops at the clear. One horn per key however many windows (or tiles of an Annunciator Box, each a window of its own) alarm.
  **Only a panel window whose Mode is Alarm sounds.** A window set to **Silent** (it flashes, acknowledges and resets like any other) or to
  **Indicator** (a plain ON/OFF light) is left out of the horn and the bell altogether (`AnnunciatorData.sounds`): going into alarm or
  ring-back it raises no edge, so it never starts or restarts either sound, and `AnnunciatorGroups.anyAlarming` / `anyRingingBack`, which the
  horn and the bell ask every second, do not count it, so it never holds one either. A sounding window set to Silent or Indicator (editor
  or CC `setTileMode`) lets go at once. An Acknowledge that changes a Silent window still plays the button click.
  It is a **positional loop**: the server sends the players within 48 blocks an "on" when it starts and again every second; each client plays
  a looping sound at the horn's position with a 24 block attenuation distance (`sounds.json`), and lets it lapse 70 ticks after the repeats
  stop, so a lost "off", a broken block or an unloaded chunk cannot leave it ringing (the horn also asks its owner every second whether an
  unacknowledged alarm is still there). Loading a world, loading a chunk or re-reading a panel never starts a horn, even with an alarm saved in
  it: only a new alarm seen while the world runs does. Horns are not saved. At most 256 horns sound at once.
* **Acknowledge sound.** Played at the machine or the panel block when an Acknowledge changes something: the reactor panel's and the turbine
  screen's ACK button, a panel pushbutton with the ACK role, the annunciator control module's ACK. It is just the button click.
* **Button click.** `panel_button_click`, played at the panel block when an **annunciator button** is pressed (not on release): ACK, RESET,
  SILENCE and TEST of the annunciator control module, and a pushbutton whose role is ACK or RESET. An Acknowledge that changes something
  plays the acknowledge sound instead, which is the same click, so the click is never heard twice. Other pushbuttons and all
  switches keep their sounds (a plain pushbutton is silent, a control switch plays `control_switch_detent` and `control_switch_return`).
* **Ring-back (alarm cleared).** The windows follow ISA-18.1 sequence R. When a window's condition clears, whether it was acknowledged or not, it does not go dark but **rings back**: it flashes slowly (0.5 Hz, against the 1.25 Hz of a new alarm) and a **ring-back bell**, the looped `alarm_clear` (a soft ding every 0.75 s, ringing on in between), sounds at the same place as the group's horn until a player presses Acknowledge, which takes every ring-back window dark and silences the bell. If the condition returns while ringing back it is a new alarm (fast flash, horn). Machines: reactor controller and turbine train windows (`AlarmSequence`: level code 3 of a window's bits is ring-back, saved in the same `AlarmWindows` value, only while a window is in or ringing back); panels: `AnnunciatorLogic` states `RINGBACK` (saved as state 3). One bell per machine or panel group like the horn (`AlarmHorns`, kind ring-back), sent to the players within 48 blocks when it starts and every second after, lapsing on the client when the repeats stop, never started by a world or chunk load, a panel re-read or a rebind, and played at the **`alarmHornVolume` option** (0 silences it). A horn and a bell can sound at once when a group has a new alarm and a cleared one. SILENCE on an annunciator control module silences both. With `alarmWindowFlash` off a ring-back window is steadily lit with a black mark in each *bottom* corner (an unacknowledged alarm's marks are at the top).
* **TEST tone (not used since 2026-12-08).** The TEST button of an annunciator control module no longer starts this tone. One press of TEST
  now puts a simulated trip on every alarm window of the set, so the **alarm horn itself** sounds, as for a real alarm, until ACK
  (`AnnunciatorGroups.test`; see CONTROL-PANELS.md). The sound, its event and the `AlarmHorns` loop below are kept but nothing starts
  them. What follows describes the tone as it was: the looped `annunciator_test_tone` (the same samples as the alarm horn, 2.56 s, four whole cycles) sounded while a **TEST** button of an annunciator control module was held, at the same
  place as the horn of that connected set of panel blocks (`AnnunciatorGroups.hornKey`). It is a third kind of loop in `AlarmHorns`
  (`TEST_TONE`, next to the horn and the bell), sent and repeated like a horn: one per connected set however many TEST buttons are
  held, started on the press and stopped when the last TEST is let go (released, slid to another button, or let go by the hold fail-safe
  1.5 s after a player who left stopped holding it). Every second the server asks whether a TEST button is still held on the set, so a
  broken module or panel or an unloaded chunk stops it within a second, and the client lets it lapse after 70 ticks without a repeat
  and stops everything on logout. While it sounds every annunciator window of the connected set flashes at 2 Hz on the client,
  whatever its group number. It reads no alarm and changes none: horn, bell, and every window's state go on underneath.
* **Scram buzzer.** Played once at the reactor controller when its SCRAM window goes red (the scram signal comes in; a half scram is not a
  scram). A scram already in progress when the world loads makes no sound.
* **Relay click**: an interlock relay trips or is reset. **Control switch detent**: a panel control switch handle is turned to its left or right position. **Control switch return**: the handle goes back to the middle.
  **Breaker close / trip**: the grid tie's export breaker closes or trips. **`contactor_click`** has no natural event in the mod yet and is
  not played anywhere.

## Options (client, `bwr-visuals.toml`)

* `alarmWindowFlash` (existing): the windows flash while unacknowledged; unchanged and independent of the horn.
* `alarmHornVolume` (new, 0.0 to 1.0, default 1.0): the volume of the horn, the ring-back bell and the TEST tone on top of the game's Blocks slider; 0 turns them off (no sound
  instance is created). The acknowledge sound, buzzer and clicks follow the Blocks slider only.

## Regenerating

`py -3.13 tools-make-alarm-sounds.py --blender "C:/Program Files (x86)/Steam/steamapps/common/Blender/blender.exe"` rewrites the twelve files
byte for byte (fixed seeds, fixed Ogg serial; the button click from `art/sounds/panel_button_click_source.wav`, the control switch from `art/sounds/control_switch_detent_source.wav`). `tools-audit-sounds.py` checks them (mono, 48 kHz, length, size floor that a silent placeholder
cannot meet; the horn must be exactly 2.56 s, four whole cycles; the bell 1.46 to 1.54 s; the TEST tone, which is the horn, exactly 2.56 s; the Acknowledge sound, which is the button click, 0.26 to 0.30 s).
