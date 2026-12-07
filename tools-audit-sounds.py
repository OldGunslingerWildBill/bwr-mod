#!/usr/bin/env python3
"""Audit L4 sound resources (the silent placeholders and, apart, the synthesised sounds) without third-party packages or repository writes.

Run: py -3.13 tools-audit-sounds.py --self-test
Ogg structure/header checks complement SoundClientCheck's actual Minecraft decoder.
"""
import argparse
import copy
import json
from pathlib import Path
import struct
import sys

EXPECTED = frozenset((
    "pump_motor", "turbine_whine", "steam_flow", "srv_lift", "msiv_slam",
    "edg_start", "edg_run", "geiger_click",
))
# Real (not silent) looping sounds, made by tools-make-rumble-sounds.py (RUMBLE.md; the pool loop is the owner's recording). They are audited apart from the silent
# placeholders: the event, the subtitle and the file must exist, and the file must be a well-formed mono 48 kHz Vorbis stream.
# event -> (its files, shortest and longest length in seconds, largest file in bytes). Every file must be a mono 48 kHz Vorbis stream.
SYNTHESISED = {
    "rumble_pool": (("rumble_pool",), 3.0, 8.0, 150_000),
    "rumble_turbine": (("rumble_turbine",), 3.0, 8.0, 150_000),
    # Turbine accident sounds (tools-make-turbine-sounds.py, TURBINE-MAINTENANCE.md "Sounds"): one-shots and the pseudo-loops the server
    # repeats once a second (1.6 s each, so that two overlap). The fires have two variants each; the game picks one at random.
    "turbine_missile_bang": (("turbine_missile_bang",), 1.0, 4.0, 80_000),
    "turbine_missile_impact": (("turbine_missile_impact",), 0.5, 3.0, 60_000),
    "turbine_missile_bang_distant": (("turbine_missile_bang_distant",), 1.0, 4.0, 80_000),
    "turbine_missile_bang_muffled": (("turbine_missile_bang_muffled",), 1.0, 4.0, 80_000),
    # The excursion is the owner's recording (tools-make-turbine-sounds.py --excursion-from; the synthesised one is the fallback, 9.6 s), 3 to 14 s.
    "turbine_excursion": (("turbine_excursion",), 3.0, 14.0, 200_000),
    "turbine_excursion_distant": (("turbine_excursion_distant",), 3.0, 14.0, 200_000),
    "turbine_excursion_muffled": (("turbine_excursion_muffled",), 3.0, 14.0, 200_000),
    "turbine_overspeed_whine": (("turbine_overspeed_whine",), 1.5, 1.7, 60_000),
    "turbine_fire_oil": (("turbine_fire_oil_a", "turbine_fire_oil_b"), 1.5, 1.7, 60_000),
    "turbine_fire_hydrogen": (("turbine_fire_hydrogen_a", "turbine_fire_hydrogen_b"), 1.5, 1.7, 60_000),
    # A running hall (the same pseudo-loops, 1.6 s): a bearing run dry of oil wails (two variants), a loaded set roars (three variants,
    # one picked at random for each section of a set).
    "turbine_bearing_wail": (("turbine_bearing_wail_a", "turbine_bearing_wail_b"), 1.5, 1.7, 60_000),
    "turbine_hall_roar": (("turbine_hall_roar_a", "turbine_hall_roar_b", "turbine_hall_roar_c"), 1.5, 1.7, 60_000),
    # The control-room alarm and panel sounds (tools-make-alarm-sounds.py, docs/ALARM-SOUNDS.md). They were silent placeholders until alpha.64; the fifth
    # figure is their own smallest size: a 4 kB file is a silent placeholder (3,981 bytes), a real click of a quarter second is 4.9 kB or more.
    # The horn is a seamless loop of four whole 0.64 s cycles: exactly 2.56 s (122,880 samples), nothing else loops without a click.
    "annunciator_horn": (("annunciator_horn",), 2.56, 2.56, 20_000, 8_000),
    # The Acknowledge sound is just the button click (the same samples as panel_button_click, 0.28 s; owner, 2026-12-06).
    "alarm_acknowledge": (("alarm_acknowledge",), 0.26, 0.30, 10_000, 4_600),
    "scram_buzzer": (("scram_buzzer",), 2.9, 3.1, 40_000, 8_000),
    # The ring-back bell: a ding every 0.75 s, two dings, 1.5 s (owner, 2026-12-05).
    "alarm_clear": (("alarm_clear",), 1.46, 1.54, 24_000, 4_600),
    # The annunciator TEST sound is the alarm horn (the same samples, from the same function of the generator): the horn's length, 2.56 s.
    "annunciator_test_tone": (("annunciator_test_tone",), 2.56, 2.56, 20_000, 8_000),
    "relay_click": (("relay_click",), 0.2, 0.3, 10_000, 4_600),
    # The annunciator buttons' click: the one recorded sound of the set (Pixabay, SOUND-CREDITS.md), cut and encoded by the same script.
    "panel_button_click": (("panel_button_click",), 0.2, 0.3, 12_000, 4_600),
    "contactor_click": (("contactor_click",), 0.4, 0.5, 14_000, 4_600),
    # The control switch detent: a recording (Marsh, from OpenLWR, used with the author's permission; SOUND-CREDITS.md), cut by the same script.
    "control_switch_detent": (("control_switch_detent",), 0.15, 0.25, 10_000, 4_600),
    # The handle returning to the middle: the second event of the same recording, cut by the same script.
    "control_switch_return": (("control_switch_return",), 0.12, 0.2, 10_000, 4_600),
    # The Reactor Mode Switch (alpha.67): two synthesised clicks, the turn clockwise and the turn back; the sound is about 0.105 s and 0.08 s, the rest of each file is silence.
    "mode_switch_turn": (("mode_switch_turn",), 0.12, 0.2, 10_000, 4_600),
    "mode_switch_return": (("mode_switch_return",), 0.1, 0.16, 10_000, 4_600),
    "breaker_close": (("breaker_close",), 0.55, 0.65, 16_000, 4_600),
    "breaker_trip": (("breaker_trip",), 0.65, 0.75, 18_000, 4_600),
}
#: A synthesised file smaller than this cannot hold audible audio of its length (the silent placeholders are 4 kB); a cheap guard against a silent file.
MIN_SYNTH_BYTES = 8_000
SAMPLE_RATE = 48_000
PCM_FRAMES = 12_000


def unique_object(pairs):
    result = {}
    for key, value in pairs:
        if key in result:
            raise ValueError(f"duplicate JSON key {key}")
        result[key] = value
    return result


def read_json(path):
    return json.loads(path.read_text(encoding="utf-8-sig"), object_pairs_hook=unique_object)


def ogg_crc(data):
    crc = 0
    for value in data:
        crc ^= value << 24
        for _ in range(8):
            crc = ((crc << 1) ^ (0x04C11DB7 if crc & 0x80000000 else 0)) & 0xFFFFFFFF
    return crc


def inspect_ogg(data):
    """Reject malformed/truncated pages and validate a single mono Vorbis stream.

    This is deliberately not a Vorbis audio decoder. JOrbisAudioStream supplies
    the independent, real decode-and-silence check in the opt-in client test.
    """
    packets, partial = [], bytearray()
    offset = sequence = 0
    serial = None
    eos = False
    final_granule = None
    while offset < len(data):
        if eos:
            raise ValueError("bytes after end-of-stream page")
        if len(data) - offset < 27 or data[offset:offset + 4] != b"OggS":
            raise ValueError("missing or truncated Ogg page header")
        if data[offset + 4] != 0:
            raise ValueError("unsupported Ogg version")
        flags = data[offset + 5]
        if flags & ~7 or bool(flags & 1) != bool(partial):
            raise ValueError("invalid Ogg flags/packet continuation")
        if bool(flags & 2) != (sequence == 0):
            raise ValueError("invalid beginning-of-stream page")
        page_serial, page_sequence, checksum = struct.unpack_from("<III", data, offset + 14)
        if serial is None:
            serial = page_serial
        if page_serial != serial or page_sequence != sequence:
            raise ValueError("multiple streams or discontinuous page sequence")
        count = data[offset + 26]
        header_end = offset + 27 + count
        if header_end > len(data):
            raise ValueError("truncated Ogg segment table")
        segments = data[offset + 27:header_end]
        page_end = header_end + sum(segments)
        if page_end > len(data):
            raise ValueError("truncated Ogg page body")
        page = bytearray(data[offset:page_end])
        page[22:26] = b"\0" * 4
        if ogg_crc(page) != checksum:
            raise ValueError("Ogg page checksum mismatch")
        cursor = header_end
        for size in segments:
            partial.extend(data[cursor:cursor + size])
            cursor += size
            if size < 255:
                packets.append(bytes(partial))
                partial.clear()
        eos = bool(flags & 4)
        if eos:
            final_granule = struct.unpack_from("<Q", data, offset + 6)[0]
        offset, sequence = page_end, sequence + 1
    if not eos or partial or len(packets) < 4:
        raise ValueError("missing EOS, unfinished packet, or missing audio data")
    identification, comment, setup = packets[:3]
    if len(identification) != 30 or identification[:7] != b"\x01vorbis":
        raise ValueError("invalid Vorbis identification header")
    if struct.unpack_from("<I", identification, 7)[0] != 0:
        raise ValueError("unsupported Vorbis version")
    channels = identification[11]
    sample_rate = struct.unpack_from("<I", identification, 12)[0]
    small, large = identification[28] & 15, identification[28] >> 4
    if channels != 1:
        raise ValueError(f"placeholder must be mono, got {channels} channels")
    if not 8000 <= sample_rate <= 192000 or not 6 <= small <= large <= 13 or identification[29] != 1:
        raise ValueError("invalid Vorbis rate, block sizes, or framing")
    if comment[:7] != b"\x03vorbis" or len(comment) < 16:
        raise ValueError("missing Vorbis comment header")
    cursor = 7

    def sized_string():
        nonlocal cursor
        if cursor + 4 > len(comment):
            raise ValueError("truncated Vorbis comment length")
        size = struct.unpack_from("<I", comment, cursor)[0]
        cursor += 4
        if cursor + size > len(comment):
            raise ValueError("truncated Vorbis comment text")
        result = comment[cursor:cursor + size]
        cursor += size
        return result

    vendor = sized_string().decode("utf-8", errors="strict")
    if cursor + 4 > len(comment):
        raise ValueError("missing Vorbis comment count")
    count = struct.unpack_from("<I", comment, cursor)[0]
    cursor += 4
    if count > len(comment) // 4:
        raise ValueError("unbounded Vorbis comment count")
    for _ in range(count):
        sized_string().decode("utf-8", errors="strict")
    if comment[cursor:] != b"\x01":
        raise ValueError("invalid Vorbis comment framing")
    if len(setup) < 8 or setup[:7] != b"\x05vorbis":
        raise ValueError("missing Vorbis setup header")
    if not final_granule or final_granule == (1 << 64) - 1:
        raise ValueError("no finite positive decoded frame count")
    return {"channels": channels, "sample_rate": sample_rate, "frames": final_granule,
            "seconds": final_granule / sample_rate, "pages": sequence, "vendor": vendor}


def validate(definitions, language, files, credits):
    problems, metadata = [], {}
    if not isinstance(definitions, dict):
        return ["sounds.json must be an object"], metadata
    if set(definitions) != EXPECTED:
        problems.append(f"event set differs: missing={sorted(EXPECTED-set(definitions))}, extra={sorted(set(definitions)-EXPECTED)}")
    expected_files = {name + ".ogg" for name in EXPECTED}
    if set(files) != expected_files:
        problems.append(f"sound files differ: missing={sorted(expected_files-set(files))}, extra={sorted(set(files)-expected_files)}")
    for name in sorted(EXPECTED):
        entry = definitions.get(name)
        if not isinstance(entry, dict):
            problems.append(f"{name}: missing/object event definition required")
            continue
        subtitle = "subtitle.bwr." + name
        if entry.get("subtitle") != subtitle or not isinstance(language.get(subtitle), str) or not language[subtitle].strip():
            problems.append(f"{name}: missing/incorrect subtitle or empty English translation")
        sounds = entry.get("sounds")
        if not isinstance(sounds, list) or len(sounds) != 1:
            problems.append(f"{name}: exactly one file placeholder required")
        else:
            sound = sounds[0]
            path = sound if isinstance(sound, str) else sound.get("name") if isinstance(sound, dict) else None
            kind = sound.get("type", "file") if isinstance(sound, dict) else "file"
            if path != "bwr:" + name or kind != "file":
                problems.append(f"{name}: expected distinct file bwr:{name}, not event alias")
        if name + ".ogg" in files:
            try:
                metadata[name] = inspect_ogg(files[name + ".ogg"])
                if metadata[name]["sample_rate"] != SAMPLE_RATE or metadata[name]["frames"] != PCM_FRAMES:
                    problems.append(f"{name}.ogg: expected {SAMPLE_RATE} Hz / {PCM_FRAMES} EOS frames")
            except (ValueError, struct.error, UnicodeError) as error:
                problems.append(f"{name}.ogg: {error}")
        if name + ".ogg" not in credits:
            problems.append(f"{name}: missing per-file SOUND-CREDITS.md attribution")
    lower = credits.lower()
    if not all(word in lower for word in ("silent", "placeholder", "license")):
        problems.append("SOUND-CREDITS.md must identify silent placeholder status and license")
    return problems, metadata


def check_synthesised(name, definitions, language, files):
    """Problems with one synthesised event: its definition (one entry per file, in order, each a distinct file), its subtitle, and each
    file (a well-formed mono 48 kHz Vorbis stream of the right length and size, not too small to be audible)."""
    names, shortest, longest, largest, *floor = SYNTHESISED[name]
    floor = floor[0] if floor else MIN_SYNTH_BYTES
    problems = []
    entry = definitions.get(name)
    subtitle = "subtitle.bwr." + name.removesuffix("_distant").removesuffix("_muffled")  # the variants of a blast share its subtitle
    if not isinstance(entry, dict) or entry.get("subtitle") != subtitle or not language.get(subtitle):
        return [f"{name}: missing event or subtitle"]
    sounds = entry.get("sounds")
    listed = [s.get("name") if isinstance(s, dict) and s.get("type", "file") == "file" else s if isinstance(s, str) else None for s in sounds]         if isinstance(sounds, list) else None
    if listed != ["bwr:" + file for file in names]:
        problems.append(f"{name}: expected the files {['bwr:' + file for file in names]}, got {listed}")
    for file in names:
        data = files.get(file + ".ogg")
        if data is None:
            problems.append(f"{file}: missing {file}.ogg")
            continue
        try:
            info = inspect_ogg(data)
            if info["channels"] != 1 or info["sample_rate"] != SAMPLE_RATE or not shortest * SAMPLE_RATE <= info["frames"] <= longest * SAMPLE_RATE                     or not floor <= len(data) <= largest:
                problems.append(f"{file}.ogg: expected a mono 48 kHz stream of {shortest} to {longest} s, {floor} to {largest} bytes, got {info}, {len(data)} bytes")
        except (ValueError, struct.error, UnicodeError) as error:
            problems.append(f"{file}.ogg: {error}")
    return problems


def synthesised_negative_checks(definitions, language, files):
    """The synthesised checks must catch each corruption of a good set; returns how many cases were caught."""
    good = {name: definitions[name] for name in SYNTHESISED}
    cases = 0

    def must_fail(label, name="turbine_fire_oil", defs=good, lang=language, fls=files):
        nonlocal cases
        if not check_synthesised(name, defs, lang, fls):
            raise AssertionError("audit self-test missed " + label)
        cases += 1
    for name in SYNTHESISED:
        if check_synthesised(name, good, language, files):
            raise AssertionError(f"audit self-test: {name} should pass: {check_synthesised(name, good, language, files)}")
    changed = copy.deepcopy(good)
    del changed["turbine_fire_oil"]
    must_fail("a missing synthesised event", defs=changed)
    changed = copy.deepcopy(good)
    changed["turbine_fire_oil"]["sounds"].pop()
    must_fail("a missing variant in the definition", defs=changed)
    changed = copy.deepcopy(good)
    changed["turbine_fire_oil"]["sounds"].reverse()
    must_fail("variants out of order", defs=changed)
    changed = copy.deepcopy(good)
    changed["turbine_fire_oil"]["sounds"][0] = {"name": "bwr:turbine_fire_hydrogen_a", "type": "file"}
    must_fail("a variant that is another event's file", defs=changed)
    must_fail("a missing subtitle", lang={k: v for k, v in language.items() if k != "subtitle.bwr.turbine_fire_oil"})
    must_fail("a missing file", fls={k: v for k, v in files.items() if k != "turbine_fire_oil_b.ogg"})
    must_fail("a truncated file", fls=dict(files, **{"turbine_fire_oil_a.ogg": files["turbine_fire_oil_a.ogg"][:-1]}))
    must_fail("a file that is not Ogg", fls=dict(files, **{"turbine_fire_oil_a.ogg": b"not an Ogg stream" * 600}))
    # a one-shot where a pseudo-loop belongs: the wrong length
    must_fail("a wrong length", fls=dict(files, **{"turbine_fire_oil_a.ogg": files["turbine_excursion.ogg"]}))
    must_fail("a silent placeholder in place of a sound", name="turbine_overspeed_whine", fls=dict(files, **{"turbine_overspeed_whine.ogg": files["turbine_whine.ogg"]}))
    must_fail("a silent placeholder in place of the alarm horn", name="annunciator_horn", fls=dict(files, **{"annunciator_horn.ogg": files["turbine_whine.ogg"]}))
    must_fail("a horn that is not four whole cycles long", name="annunciator_horn", fls=dict(files, **{"annunciator_horn.ogg": files["scram_buzzer.ogg"]}))
    must_fail("a silent placeholder in place of the TEST tone", name="annunciator_test_tone", fls=dict(files, **{"annunciator_test_tone.ogg": files["turbine_whine.ogg"]}))
    must_fail("a TEST tone that is not the horn", name="annunciator_test_tone", fls=dict(files, **{"annunciator_test_tone.ogg": files["alarm_clear.ogg"]}))
    must_fail("a silent-sized file in place of a click", name="relay_click", fls=dict(files, **{"relay_click.ogg": files["turbine_whine.ogg"]}))
    return cases


def fix_checksums(data):
    """Used only by adversarial fixtures to isolate header checks from CRC checks."""
    changed = bytearray(data)
    offset = 0
    while offset < len(changed):
        table_end = offset + 27 + changed[offset + 26]
        end = table_end + sum(changed[offset + 27:table_end])
        changed[offset + 22:offset + 26] = b"\0" * 4
        struct.pack_into("<I", changed, offset + 22, ogg_crc(changed[offset:end]))
        offset = end
    return bytes(changed)


def negative_checks(definitions, language, files, credits):
    cases = []
    def check(label, definitions=definitions, language=language, files=files, credits=credits):
        if not validate(definitions, language, files, credits)[0]:
            raise AssertionError("audit self-test missed " + label)
        cases.append(label)
    changed = copy.deepcopy(definitions)
    changed.pop("pump_motor")
    check("missing event", definitions=changed)
    changed = copy.deepcopy(definitions)
    changed["pump_motor"] = {"sounds": "bwr:pump_motor"}
    check("malformed definition", definitions=changed)
    changed = copy.deepcopy(definitions)
    changed["pump_motor"]["sounds"] = [{"name": "bwr:relay_click", "type": "event"}]
    check("event alias/shared file", definitions=changed)
    check("missing subtitle", language={k: v for k, v in language.items() if k != "subtitle.bwr.pump_motor"})
    check("missing resource", files={k: v for k, v in files.items() if k != "pump_motor.ogg"})
    check("missing credits", credits="")
    valid = files["pump_motor.ogg"]
    for label, malformed in (("truncated file", valid[:-1]), ("not Ogg", b"not an Ogg stream")):
        changed = dict(files, **{"pump_motor.ogg": malformed})
        check(label, files=changed)
    changed = bytearray(valid)
    changed[-1] ^= 1
    check("corrupt CRC", files=dict(files, **{"pump_motor.ogg": bytes(changed)}))
    first_packet = 27 + valid[26]
    changed = bytearray(valid)
    changed[first_packet + 11] = 2
    check("stereo header with valid CRC", files=dict(files, **{"pump_motor.ogg": fix_checksums(changed)}))
    changed = bytearray(valid)
    changed[first_packet + 12:first_packet + 16] = b"\0" * 4
    check("zero sample rate with valid CRC", files=dict(files, **{"pump_motor.ogg": fix_checksums(changed)}))
    changed = bytearray(valid)
    struct.pack_into("<I", changed, first_packet + 12, 44100)
    check("wrong valid sample rate", files=dict(files, **{"pump_motor.ogg": fix_checksums(changed)}))
    changed = bytearray(valid)
    offset = 0
    while not changed[offset + 5] & 4:
        table_end = offset + 27 + changed[offset + 26]
        offset = table_end + sum(changed[offset + 27:table_end])
    struct.pack_into("<Q", changed, offset + 6, PCM_FRAMES + 1)
    check("wrong duration with valid CRC", files=dict(files, **{"pump_motor.ogg": fix_checksums(changed)}))
    try:
        json.loads('{"pump_motor": {}, "pump_motor": {}}', object_pairs_hook=unique_object)
    except ValueError:
        cases.append("duplicate JSON key")
    else:
        raise AssertionError("audit self-test missed duplicate JSON key")
    return len(cases)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--repo", type=Path, default=Path(__file__).resolve().parent)
    parser.add_argument("--resources", type=Path, help="Optional staged resource root")
    parser.add_argument("--lang-additions", type=Path)
    parser.add_argument("--credits", type=Path, help="Optional staged SOUND-CREDITS.md")
    parser.add_argument("--self-test", action="store_true")
    args = parser.parse_args()
    try:
        base = args.repo.resolve() / "mod/src/main/resources"
        resources = args.resources.resolve() if args.resources else base
        assets = resources / "assets/bwr"
        definitions = read_json(assets / "sounds.json")
        language = read_json(base / "assets/bwr/lang/en_us.json")
        if args.lang_additions:
            language.update(read_json(args.lang_additions))
        files = {p.relative_to(assets / "sounds").as_posix(): p.read_bytes()
                 for p in (assets / "sounds").rglob("*.ogg")}
        credits = (args.credits or args.repo / "SOUND-CREDITS.md").read_text(encoding="utf-8-sig")
        synthesised = []
        synth_definitions = {name: definitions.pop(name) for name in SYNTHESISED if name in definitions}
        synth_files = {}
        for name, (names, *_rest) in SYNTHESISED.items():
            for file in names:
                if file + ".ogg" in files:
                    synth_files[file + ".ogg"] = files.pop(file + ".ogg")
        for name in sorted(SYNTHESISED):
            synthesised += check_synthesised(name, synth_definitions, language, synth_files)
        problems, metadata = validate(definitions, language, files, credits)
        problems += synthesised
        if args.self_test and not problems:
            print(f"Audit negative checks: {negative_checks(definitions, language, files, credits)} corruptions detected")
            print(f"Synthesised audit negative checks: {synthesised_negative_checks(synth_definitions, language, dict(files, **synth_files))} corruptions detected")
        for problem in problems:
            print("ERROR:", problem)
        for name, info in metadata.items():
            print(f"{name}: mono Vorbis, {info['sample_rate']} Hz, {info['frames']} frames, {info['seconds']:.3f} s")
        print(f"Sound audit: {len(definitions)} definitions, {len(files)} files, {len(problems)} errors")
        print("PCM silence is verified separately by SoundClientCheck using Minecraft's JOrbisAudioStream.")
        return 1 if problems else 0
    except (OSError, ValueError, TypeError, AttributeError, AssertionError) as error:
        print("ERROR:", error)
        return 1


if __name__ == "__main__":
    sys.exit(main())
