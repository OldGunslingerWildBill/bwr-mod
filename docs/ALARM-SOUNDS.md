# Alarm and panel sounds

The control-room sounds of the plant: the annunciator horn, the acknowledge sound, the reactor scram buzzer and the clicks of panel
controls. All eight were silent placeholders until alpha.64. They are now **synthesised from code**
([`tools-make-alarm-sounds.py`](../tools-make-alarm-sounds.py)); no recording is used or kept in the repository or the jar.

## What the reference clip contains (measured)

The owner supplied a 5.4 s clip of the Columbia Generating Station control room to say how the alarms sound. It was analysed outside the
repository (extracted to 48 kHz mono, analysed with numpy; the clip, its audio and any spectrograms are not committed).

**The clip contains no alarm sound.** It is a screen recording of a video of a man in a green shirt standing in front of the control boards,
captioned "SIMULATION", talking to the camera. The frames show no lit or flashing window being acknowledged and no button pressed. The audio
is speech and nothing else:

| Measure | Value |
| --- | --- |
| Length, format | 5.23 s of audio, AAC stereo 48 kHz (mixed to mono for analysis) |
| Level | peak 0.685 (-3.3 dBFS), RMS 0.105 (-19.6 dBFS); 50 ms windows run 0.05 to 0.17 RMS |
| Spectrum | energy band 0.5-1 kHz +54.7 dB (arbitrary ref), 0.2-0.5 kHz +50.6, 1-2 kHz +48.2, 0-0.2 kHz +47.6, 2-4 kHz +38.9, 4-8 kHz +34.0, 8-16 kHz +31.8; nothing above 16 kHz (AAC lowpass) |
| Dominant line | wanders 105-1260 Hz from one 50 ms window to the next; the longest run of one steady line (within 3 %) is **140 ms** |
| Pitch | 90 voiced frames, autocorrelation f0 median **172 Hz** (range 96-378 Hz): a male speaking voice |
| Envelope modulation | 3.3-5.4 Hz peaks: the syllable rate (about 4-5 a second), not an alarm pulse rate |
| Bursts above 6 kHz | at a few instants (sibilants), up to 29 times the median, no repetition |
| Mains hum | a weak 120 Hz line (+9 dB over its neighbourhood, +17 dB at 240 Hz): room tone, not a horn |

So there is **no horn, no scram buzzer, no acknowledge click and no pulse pattern in the clip to measure**: no pitch, harmonics, on/off
rate, attack, decay or relative loudness of an alarm. Everything below was therefore **chosen, not measured**. It is a plausible
control-room alarm design from general knowledge of annunciator horns (a buzzing diaphragm horn of a few hundred hertz, pulsed about once a
second) and is meant to be re-tuned when a clip that actually contains the alarms is available: the parameters are constants at the top of
the script (`HORN_*`, `SCRAM_*`, `ACK_BLIP_HZ`), and analysis of such a clip would change only those numbers. The only thing the clip did suggest is the 120 Hz mains ripple, which the horn's amplitude carries (below).

## The sounds (all mono, 48 kHz, Ogg Vorbis 96 kbit/s, fixed seeds)

| Event | Length | What it is |
| --- | --- | --- |
| `annunciator_horn` | 1.00 s loop | A vibrator-type horn: harmonic series on 410 Hz (amplitudes 1/k^0.85, k up to 20, with a bell resonance bump of +1.6 centred near 1.6 kHz, half an octave wide), 120 Hz mains ripple at 30 % depth on the amplitude, a 3 % pitch rise over 18 ms as the diaphragm starts, 4 % noise. 12 ms attack, 25 ms release. On for 0.55 s, off for 0.45 s: the 0.45 s of silence at the end is the loop seam, so it repeats seamlessly at 1 pulse a second. |
| `alarm_acknowledge` | 0.40 s | A relay click (the Acknowledge pushbutton's contact) then a soft falling blip, 720 Hz down to 540 Hz (time constant 50 ms) with a 25 % second harmonic, decaying with 70 ms. |
| `scram_buzzer` | 3.00 s | Twelve beeps at 4 Hz (125 ms on, 125 ms off) of a 1.1 kHz square wave (odd harmonics, 1/k), 4 ms attack, 6 ms release: faster, higher and drier than the horn, so a scram is never mistaken for an ordinary alarm. **Not in the reference; invented.** |
| `relay_click` | 0.25 s | A small relay armature: 0.9 ms noise burst at 1.8-9 kHz, the frame ringing at 2.25, 3.1 and 4.7 kHz (decay 4-9 ms), a 260 to 140 Hz thud, and one bounce 1.9 ms later. |
| `contactor_click` | 0.45 s | A power contactor closing: a clack burst, the frame's modes at 680, 1330, 2380 and 3550 Hz (decay 30 to 8 ms), a 190 to 72 Hz thump, the armature seating 11 ms later and the magnet's 120 Hz hum dying over 90 ms. |
| `control_switch_detent` | 0.20 s | A cam switch into its detent: a 2.5-11 kHz snap (1.6 ms), 2.9, 4.3 and 5.9 kHz ringing, a 950 and 1500 Hz body and a 330 to 190 Hz plastic knock. |
| `breaker_close` | 0.60 s | The latch clack, then 26 ms later the main contacts meeting: a burst, the cabinet's modes at 330, 610, 1150 and 1980 Hz (decay 90 to 16 ms) and a 150 to 58 Hz thump. |
| `breaker_trip` | 0.70 s | A sharp crack, the cabinet ringing at 360, 690, 1240, 2250 and 3400 Hz (decay 110 to 14 ms), a 170 to 62 Hz thump and four decreasing rattles at 42, 78, 131 and 190 ms. |

**Loudness.** The horn and the scram buzzer are scaled so the RMS of their sounding part equals the mean RMS of the turbine pseudo-loops
(`turbine_overspeed_whine`, `turbine_fire_oil`, `turbine_fire_hydrogen`: 0.259), computed from the generator functions of
`tools-make-turbine-sounds.py` at run time. The impulsive sounds are peak-normalised: clicks 0.80, thumps 0.90 (the encoder's overshoot guard
keeps every decoded peak under 0.98 as in the turbine sounds). `py tools-make-alarm-sounds.py --report` prints each sound's length, peak,
RMS and strongest line.

## Where they play

* **Horn.** `AlarmHorns` (server) keeps one looping horn per **reactor controller**, per **turbine train** (at its first section) and per
  **panel group** (at the group's first block). It starts when a *new* alarm window comes in (a window in the machine's `AlarmSequence`, or
  an annunciator window of a panel going into alarm) and stops when the last unacknowledged window is acknowledged, when a machine's windows
  clear, or when SILENCE is pressed on an annunciator control module. A panel window that clears before anyone acknowledges it keeps
  flashing, so its horn keeps sounding until ACK, as in the ISA-18.1 sequence the panel follows. One horn per key however many windows alarm.
  It is a **positional loop**: the server sends the players within 48 blocks an "on" when it starts and again every second; each client plays
  a looping sound at the horn's position with a 24 block attenuation distance (`sounds.json`), and lets it lapse 70 ticks after the repeats
  stop, so a lost "off", a broken block or an unloaded chunk cannot leave it ringing (the horn also asks its owner every second whether an
  unacknowledged alarm is still there). Loading a world, loading a chunk or re-reading a panel never starts a horn, even with an alarm saved in
  it: only a new alarm seen while the world runs does. Horns are not saved. At most 256 horns sound at once.
* **Acknowledge sound.** Played at the machine or the panel block when an Acknowledge changes something: the reactor panel's and the turbine
  screen's ACK button, a panel pushbutton with the ACK role, the annunciator control module's ACK. No sound when there is nothing to acknowledge.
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
cannot meet).
