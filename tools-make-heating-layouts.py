#!/usr/bin/env python3
"""Provisional cell layouts of the a65 feedwater heating machines (data/bwr/offgas/NAME.json), in the vacuum machines' format.

These are placeholders sized by hand (full cells, ports where the plumbing needs them) until the models agent's real layouts land
(docs/A65-MODELS-SPEC.md): then the exporter's JSON replaces these files and BigMachineRenderer takes the models over. Standard library only.
Authored facing north: the north end is z = 0. Roles: FW_IN / FW_OUT (water pipe), STEAM (extraction steam line), DRAIN_OUT (water pipe),
HEATER_VENT (air line); the MSR has STEAM_IN (cold reheat from the HP exhaust), STEAM_OUT (hot reheat to the LP), HEATING_STEAM.
"""
import json
from pathlib import Path

OUT = Path(__file__).resolve().parent / "mod/src/main/resources/data/bwr/offgas"

MACHINES = {
    # name: (size x, y, z; controller; ports role -> (cell, face))
    "lp_feedwater_heater": ((2, 2, 6), (0, 0, 2), {
        "FW_IN": ((0, 0, 5), "south"), "FW_OUT": ((0, 0, 0), "north"), "STEAM": ((0, 1, 3), "up"),
        "DRAIN_OUT": ((1, 0, 2), "east"), "HEATER_VENT": ((1, 1, 4), "up")}),
    "hp_feedwater_heater": ((2, 2, 5), (0, 0, 2), {
        "FW_IN": ((0, 0, 4), "south"), "FW_OUT": ((0, 0, 0), "north"), "STEAM": ((0, 1, 2), "up"),
        "DRAIN_OUT": ((1, 0, 2), "east"), "HEATER_VENT": ((1, 1, 3), "up")}),
    "moisture_separator_reheater": ((3, 3, 10), (1, 0, 5), {
        "STEAM_IN": ((0, 2, 8), "up"), "STEAM_OUT": ((2, 2, 8), "up"), "HEATING_STEAM": ((1, 2, 1), "up"),
        "DRAIN_OUT": ((2, 0, 5), "east"), "HEATER_VENT": ((1, 2, 5), "up")}),
}

for name, (size, controller, ports) in MACHINES.items():
    cells = []
    index = 0
    for z in range(size[2]):
        for y in range(size[1]):
            for x in range(size[0]):
                cells.append({"index": index, "cell": [x, y, z], "bounds": [0, 0, 0, 1, 1, 1], "ordinal": index})
                index += 1
    data = {"size": list(size), "controller": list(controller),
            "ports": [{"role": r, "cell": list(c), "face": f} for r, (c, f) in ports.items()], "cells": cells}
    (OUT / f"{name}.json").write_text(json.dumps(data, indent=2) + "\n")
    print(name, len(cells), "cells")
