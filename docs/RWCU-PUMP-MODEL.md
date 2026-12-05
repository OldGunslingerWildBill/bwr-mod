# RWCU pump: full-size model (A63)

The reactor water cleanup pump used to be a one-block unit buried in the skid piping. It is now a full-size pump package on one baseplate,
a multiblock on the old block id (`bwr:rwcu_pump`). One block is one metre.

## What real RWCU pumps are

| Fact | Value | Source |
| --- | --- | --- |
| Number and share | ABWR: 2 pumps, 50 % of system flow each; the system takes 2 % of rated feedwater flow, 152,500 kg/h | ABWR DCD Tier 2 Rev. 7, section 5.4.8 and Table 5.4-6 (NRC ML20076D968) |
| Type | ABWR: vertical sealless (canned-motor) centrifugal, motor cavity purged with CRD water. Earlier BWRs (BWR/4 to BWR/6): horizontal motor-driven centrifugal pumps with an externally supplied mechanical seal | ABWR DCD Table 5.4-6 and section 5.4.8; GE Systems Technology Manual chapter 2.8 as hosted by the NRC (ML11258A313) |
| Duty | Design flow 207 gpm of water at 545 F (285 C) with about 565 ft (172 m) developed head; ABWR discharge head at shutoff 160 m, design pressure 10.2 MPaG | GE Systems Technology Manual chapter 2.8; ABWR DCD Table 5.4-6 |
| Cooling | Pump bearings and seals cooled by the reactor building closed cooling water system | GE Systems Technology Manual chapter 2.8 |
| Isolation | Containment isolation valves on the suction (and the return); a suction shutoff valve and a check valve on the discharge | ABWR DCD section 5.4.8 |
| Motor size | Tens of horsepower on the real plants (a training text puts it at 50 hp, which could not be confirmed here); the mod's own pump is rated 60 kg/s at 130 psid and 120 kW (160 hp), about three times a real pump's flow, so its motor is sized to that rating | `RwcuPumpDesign` |

The mod keeps its own rating (60 kg/s, 120 kW), so the model is the horizontal pump of the older BWRs, scaled to that rating. The following sizes are
engineering estimates for a 160 hp, 3600 rpm totally enclosed motor and an end-suction single-stage pump of that duty (a NEMA 445T class motor is about
1.5 m long and 0.7 m across; a pump of this size has a casing of about 0.7 m across):

| Part | Size in the model |
| --- | --- |
| Whole package (baseplate, pump train, cooler, stand) | 2 m wide, 5 m long, 2 m high |
| Motor (TEFC, fan cowl at the back) | 0.66 m across, ribs to 0.71 m, 1.6 m long with cowl and drive-end bell |
| Coupling guard | 0.40 m x 0.45 m x 0.40 m, safety yellow |
| Bearing frame and seal housing | 0.34 m across, 0.6 m long; mechanical seal gland and flush connections |
| Volute casing | 0.72 m across, 0.33 m wide, split joint with 16 studs, teal water band (the RWCU's identification) |
| Suction | on the shaft axis at the back, 0.45 m pipe, motor-operated isolation valve, gauge, flange on the face |
| Discharge | off the top of the casing, 0.45 m pipe over the motor to the front, swing check valve, motor-operated isolation valve, flange on the front face one metre above the suction |
| Seal-water cooler | shell-and-tube, 0.34 m x 1.2 m, with its pot and seal legs; the cooling water nozzles run to the skid edge and are blind-flanged (the mod models no seal cooling) |
| Baseplate | steel channels and cross members under a drip deck, drain funnel under the casing drain |
| Local stand | start/stop lamps and ammeters; the lamps follow the pump (green running, red stopped) |
| Drain, vent | casing drain with valve and funnel, casing vent with valve |

Colours are the plant palette of the vacuum machines: dark steel casing and pipes, RWCU teal band, motor blue, closed-cooling-water blue, safety
yellow guard, skid steel, dark drain deck.

## In the game

* Item: the **RWCU Pump** (same item, same recipe). Place it on the floor: it fills 2 x 5 x 2 blocks around the block you aim at and faces you (a green
  outline shows the space, red means something is in the way).
* **Flanges** sit on real nozzles, centred on the block faces the mod's High-Pressure Water Pipes use: the suction on the back face of the last
  block at the shaft height, the discharge on the front face of the first block of the upper row, one block higher. A pipe connects to them like to any machine.
* FE (any face of any block), redstone (any block of the pump), the screen (right-click any block), the computer peripheral and the signal layer
  (a control panel) all reach the controller from any cell of the pump. An order from a panel or from a computer takes the pump from redstone: a
  panel's start, stop or speed order marks the pump panel controlled (saved with it) and redstone is ignored from then on, as a program's order
  does for the computer. The pump's `taken_from_redstone` signal reads 1 while either has the control. Break one block and the whole pump comes down, one item drops.
* Collision is per block (the machinery's own boxes, not a full cube).
* **Old pumps**: a pump placed before this change loads as the compact one-block pump (`formed=false`), unchanged: same model, same flanges on its back and
  front faces, same behaviour and saves. Right-click it with the pump item and it rebuilds at full size in place (the item is not used up) when the 2 x 5 x 2
  space is free; it keeps its speed demand, run state, control mode and stored energy.
* The circuit is unchanged (`RwcuCircuit`): the pump's flanges are now found through `RwcuPumpBlock.flangePos` and `flangeFace`, so a full-size pump
  and a compact one trace the same loop.

## Files

* Blender sources: `art/models/rwcu_pump/` (`pump.py`, `build_models.py`, `rwcu_pump.blend`, previews). Headless only:
  `blender.exe --background --factory-startup --python art/models/rwcu_pump/build_models.py -- all`.
* Exporter: `tools-export-rwcu-pump.py` (`--check` verifies byte for byte): OBJ models in `block/rwcu/pump_big/`, the cell layout in `data/bwr/offgas/rwcu_pump.json`,
  blockstate, item model and loot table. `tools-export-rwcu.py` keeps the compact unit's model and the recipe.
* Code: `RwcuPumpBlock` (a `BigMachineBlock` and `ProcessAssembly`), `RwcuPumpBlockEntity` (unchanged apart from the lamp), `BigMachineRenderer`.
* Tests: `RwcuBigPumpTests` (namespace `bwrrwcu`), the existing `RwcuTests` (they place the compact pump, so they keep covering old saves), `RwcuClientCheck` (`rwcu`).
