# a65 models: feedwater heaters, moisture separator reheater, radwaste

The real-size models for the a65 round (`A65-ROUND.md`), what they are modelled on, their footprints and **every port**.
This is the contract between the models branch (`a65-models`) and the two behaviour branches (`a65-fwheat`, `a65-radwaste`).

- 1 block = 1 m. Sizes are **W x L x H** in blocks: W across (x), L front to back (z), H up (y).
- A cell is `(x, y, z)` counted from the model's west / bottom / north corner, as authored **facing north**
  (the front is the north face, `z = 0`). `BigLayout` turns cells and faces for the other three facings.
- Placing the item puts the **controller cell** on the block you aim at; the machine faces the player
  (`BigMachineBlock.getStateForPlacement`), so the *front* is the side towards whoever placed it.
- A port is on the **centre of a cell face**, and the model has the pipe's own machine flange there
  (`tools-export-a65.py` refuses to export otherwise). A pipe laid against that face joins it; nothing else on the machine takes a pipe.

## Pipe types

| `pipe` in the layout | Block in the mod | The model's flange | Who decides that it joins |
|---|---|---|---|
| `water` | High-Pressure Water Pipe, `bwr:high_pressure_water_pipe` | r 0.31, bore 0.205, 8 studs (`a65kit.water_port`, the RWCU pump's flange) | `WaterLineNetwork.acceptsLineOn` |
| `steam` | High-Pressure Steam Pipe, `bwr:pressurised_tube` (`PressurisedTubeBlock`) | r 0.40, bore 0.205, 12 studs (`a65kit.steam_port`, the air ejector's steam flange) | `SteamLineNetwork.acceptsLineOn` |
| `air` | Air Line, `bwr:air_line` | r 0.37, bore 0.25 (`kit.air_port`) | `AirLineNetwork` via `AirPort` (none of the a65 models has one) |
| `item` | no pipe: a hatch, door or hopper (hoppers, any item mover, or a click) | modelled door / hopper at that face | the block's item capability on that face |
| FE | none: the mod gives energy on **any cell** of a machine (`RwcuCapabilities` is the pattern) | a motor terminal box or cabinet, no flange | the block's energy capability |

Resin slurry, drains and decant water all travel in the water pipe: the mod has one liquid pipe.

## What is in the branch

| Thing | Where |
|---|---|
| Blender sources (headless) | `art/models/a65_build.py` (driver), `art/models/a65kit.py` (kit: materials, flanges, vessels, instruments, signs, collision helpers; extends `art/models/vacuum/kit.py`), `art/models/fwheat/fwheat_models.py`, `art/models/radwaste/radwaste_models.py` |
| Build | `blender.exe --background --factory-startup --python art/models/a65_build.py -- [all\|fwheat\|radwaste\|<model>] [--noshots]` |
| Mesh snapshots, previews, `.blend` | `art/models/fwheat/`, `art/models/radwaste/` (`<model>.json`, `preview_<model>_front\|rear.png`, `fwheat.blend`, `radwaste.blend`) |
| Export | `python tools-export-a65.py` (`--check` verifies byte for byte) |
| Models | `assets/bwr/models/block/fwheat/<model>/` and `.../radwaste/<model>/`: `body.obj` + `body.json` (the full-size mesh), `compact.*` (the one-block copy the item shows), `materials.mtl` |
| Layouts | `data/bwr/offgas/<block id>.json`: `size`, `controller`, `ports` (`role`, `cell`, `face`, `pipe`), `cells` (`cell`, `ordinal`, `bounds` = the collision box in that cell). Load with `BigLayout.of("<block id>")` |
| Blockstates, item models, loot tables, placeholder recipes | `assets/bwr/blockstates/<id>.json`, `assets/bwr/models/item/<id>.json`, `data/bwr/loot_table/blocks/<id>.json`, `data/bwr/recipe/<id>.json` + `<id>_mekanism.json` |
| In-game pictures | `art/a65-models/` (1920 x 1080, player model for scale, front and rear) |

No texture files: like the vacuum machines, every surface is a flat plant colour from the MTL on `minecraft:block/white_concrete`.
The radiation signs are geometry (a yellow plate with a magenta trefoil), not a texture.

## Feedwater heating

Sources:
- ESBWR Design Control Document, Tier 2, Rev. 7, chapter 10 (NRC ML101340356): the MSRs are "horizontal, cylindrical-shell, combined"
  units between the HP and LP turbines; cold reheat steam "is piped into the bottom", moisture is removed in chevron separators, the steam
  "passes upward across the two reheater stages" (first stage on extraction steam, second on main steam), relief valves on the shell, a drain
  tank on each separator and reheater drain circuit (10.2.2.2.3, 10.4.7.2.2.4). Feedwater heaters: strings of low-pressure heaters whose drains
  cascade to the next lower heater, high-pressure heaters with integral drain coolers, carbon steel shells, stainless tubes, shell relief valves
  and startup / operating vents piped to the condenser (10.4.7.2.2.2, 10.4.7.2.2.3).
- POWER magazine, "Monster moisture separators" (Fermi 2, a BWR): two MSRs, each 13 ft (4.0 m) in diameter, 110 ft (33.5 m) long, about 300 tons.
- Arabelle Solutions, moisture separator reheaters (vendor table, read as a search summary; the page itself would not load): shells 4.3 m x 18.6 m,
  4.3 m x 18.8 m and 5.8 m x 16.2 m; 260 to 440 t in operation.
- R. Senosi, "Sizing of Low Pressure Feedwater Heaters for the AM600", Korean Nuclear Society, Oct. 2018 (kns.org 18A-412): LP heater tube
  bundles of 1.58 to 1.64 m and installed (shell plus insulation) diameters of 1.97 to 2.06 m.
- World Nuclear News and Barnhart (Palo Verde heater replacements): a low-pressure feedwater heater weighs about 43 to 50 t. Neither gives a length.
- General arrangement (horizontal U-tube heater: channel with a pass partition and both feedwater nozzles at one end, tubesheet, shell with the
  steam inlet over an impingement plate, drain cooling zone at the tubesheet end, saddles with one sliding, relief valve, vents, level columns):
  the usual layout of closed feedwater heaters (Heat Exchange Institute standard). Not fetched for this work; no single public drawing gives an
  overall length, so the 10 to 12 m lengths are the range given in the brief, consistent with the 43 to 50 t weights.

### `bwr:lp_feedwater_heater`: 3 x 12 x 4

A horizontal U-tube heater. Shell 1.76 m (1.90 m over the aluminium jacket), 11.5 m over the heads, axis 2.5 m above the floor on two concrete
piers with steel saddles (the rear one slides). Front: the painted channel with an ellipsoidal head and a manway, bolted to the shell through the
tubesheet. Jacket straps, lap seam, gored head jacket, shell relief valve, two valved vents, level column with a magnetic gauge, transmitter and
level switches at the drain-cooler end and a second column at the rear, pressure gauge and thermowell, lifting lugs, a blank data plate.
The two feedwater nozzles are opposed and horizontal on the channel (pass partition vertical), so that both land on cell-face centres.
Controller cell `(1, 0, 4)` (the front pier). 116 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `FEEDWATER_IN` | (0, 2, 1) | west | water | tube side in (channel, 2.5 m up) |
| `FEEDWATER_OUT` | (2, 2, 1) | east | water | tube side out (channel, 2.5 m up) |
| `EXTRACTION_STEAM_IN` | (1, 3, 5) | up | steam | shell side: turbine extraction steam, lagged nozzle on top |
| `DRAIN_OUT` | (0, 0, 3) | west | steam | condensed drains leaving the drain cooler, brought down to floor level (cascade: steam line since a66, was water) |
| `DRAIN_IN` | (2, 2, 8) | east | steam | cascaded drains from the next higher heater (optional to use) (cascade: steam line since a66, was water) |

Two heaters set side by side with one block between them line `FEEDWATER_OUT` up with the next one's `FEEDWATER_IN`.

### `bwr:hp_feedwater_heater`: 3 x 11 x 4

The heavier heater downstream of the feed pumps. Shell 1.86 m (2.00 m over the jacket), 10.2 m over the heads, same axis height and piers.
Front: a hemispherical channel head (2.0 m) with a heavy bolted manway closure, welded to a 2.18 m tubesheet forging 0.36 m thick with lifting
lugs; forged conical nozzle roots; two relief valves; four-rib saddles. Otherwise the same fittings as the LP heater. Blue channel (the LP one is
green) so the two tell apart at a distance. Controller cell `(1, 0, 4)`. 107 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `FEEDWATER_IN` | (0, 2, 1) | west | water | tube side in |
| `FEEDWATER_OUT` | (2, 2, 1) | east | water | tube side out |
| `EXTRACTION_STEAM_IN` | (1, 3, 3) | up | steam | shell side: HP extraction steam (desuperheating zone, near the channel) |
| `DRAIN_OUT` | (0, 0, 3) | west | steam | drains out (cascade: steam line since a66, was water) |
| `DRAIN_IN` | (2, 2, 7) | east | steam | cascaded drains in (optional) (cascade: steam line since a66, was water) |

### `bwr:moisture_separator_reheater`: 5 x 20 x 6

**Scale chosen:** the short 4 m class, not the long one. Real units run from 4.3 m x 18.6 m (vendor table) to 4.0 m x 33.5 m (Fermi 2). The model
is a 3.74 m shell (3.90 m over the jacket), 18.8 m over the heads and 19.7 m with the reheater headers: full real diameter, and the length of the
shortest real units, which is still the largest machine in the plant after the turbine and condenser. It stands on three piers with its axis
3.5 m up, so the two cold reheat (cross-under) nozzles leave the **bottom** of the shell as they really do and are brought out to the west at floor
level. The two hot reheat nozzles are on top. The two reheater tube-bundle headers (first stage below, second stage above) come through the
front head, each with its heating steam nozzle. Under the shell: the reheater drain tank (front, east) and the moisture separator drain tank (mid
length, east) with level columns, the separator drain header along the shell bottom. Three relief valves, three manways (two west with an access
platform and ladder at the first, one east) and one on the rear head, lifting trunnions, vent, gauges, transmitters, jacket straps and gored head
jackets, a local instrument rack with impulse lines by the front pier, a blank data plate. Controller cell `(2, 0, 3)` (the front pier). 497 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `COLD_REHEAT_IN_1` | (0, 0, 5) | west | steam | cross-under steam from the HP turbine exhaust |
| `COLD_REHEAT_IN_2` | (0, 0, 14) | west | steam | the second cross-under nozzle (same node; use either or both) |
| `HOT_REHEAT_OUT_1` | (2, 5, 5) | up | steam | dried, reheated steam to the LP turbine |
| `HOT_REHEAT_OUT_2` | (2, 5, 14) | up | steam | the second outlet (same node; use either or both) |
| `HEATING_STEAM_1_IN` | (2, 2, 0) | north | steam | first-stage reheater bundle: HP extraction steam |
| `HEATING_STEAM_2_IN` | (2, 4, 0) | north | steam | second-stage reheater bundle: main steam |
| `SEPARATOR_DRAIN_OUT` | (4, 0, 12) | east | steam | separator outlet to the heater cascade (steam line since a66, was water) |
| `REHEATER_DRAIN_OUT` | (4, 0, 2) | east | steam | reheater outlet to the heater cascade (steam line since a66, was water) |

A one-stage reheater in the physics can use `HEATING_STEAM_2_IN` alone and leave the other flange unused.

## Radwaste

Sources (what was read for this work, and what was not):
- ABWR Design Control Document, Tier 2, Rev. 7, chapter 11 (NRC ML20007E342), read in full text. Table 11.2-4: LCW collector tanks 430 m3
  each, HCW collector tanks 45 m3 each, LCW filters and demineralizers 15 to 36 m3/h. Section 11.4.2: "The waste resins are stored in the spent
  resin tank which has a capacity of 50 m3"; spent resins and sludges go to "vendor-supplied mobile dewatering systems"; filled
  **high-integrity containers** are shipped or stored behind shielding; 208 litre drums on a drum conveyor; "incombustible and compressible
  dry wastes in drums are reduced in volume by using a compactor"; the compactor's own vent system keeps dust out of the work space. Tanks have
  overflows, drains and sample lines routed to radwaste and a dike or curb round them.
- Dewatering fill head (fill, dewatering and vent connections, level detection, a TV camera and light for remote viewing): Chem-Nuclear Systems
  dewatering reports filed with the NRC (ML20235Z049, ML20083E096). Only the search summaries were read; the PDFs would not open.
- HIC sizes. Read: Ferralium FL-50 / EA-50, about 1.19 m x 1.30 m (NRC topical report summary); an INEL concrete HIC, 1.56 m outside
  diameter, 2.13 m high (EGG-TMI report summary). **Not confirmed from a public data sheet:** the polyethylene cask-liner HICs; the model uses
  the commonly quoted 120 ft3 (3.4 m3) size, about 1.56 m (61.5 in) in diameter and 1.8 m high, which also matches the "about 1.7 m" asked for.
- 208 litre (55 US gal) steel drum: 572 mm inside diameter, about 880 mm high, two rolling hoops, bolted closing ring (the standard open-head drum).
- In-drum compactors for low-level waste (vendor listings, search summaries): 20,000 to 60,000 lbf of force; Westinghouse mobile supercompactor
  data sheet: drums of 510 to 625 mm diameter and up to 900 mm high. The 2.5 to 3 m height with the ram on top is typical of those machines.

### `bwr:radwaste_collector_tank`: 5 x 5 x 7

A vertical drain collector tank of the 45 m3 (ABWR HCW collector) class: 3.6 m diameter, 4.3 m shell on a skirt, about 47 m3, pale plant green.
It stands in a coated containment pad with a 0.42 m curb, a floor sump and a steel penetration plate where the outlet passes the curb.
Manway on the front, roof manway, filtered vent, radar level and a full-height level column, overflow line with a loop seal, caged ladder and roof
guard rail, sample tap, a radiation sign and a blank data plate. Controller cell `(2, 0, 0)` (front middle of the pad). 137 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `INLET` | (0, 4, 2) | west | water | equipment / floor drains in (4.5 m up) |
| `OUTLET` | (4, 0, 2) | east | water | to the filter / demineralizer (floor level, with the tank's isolation valve) |

### `bwr:radwaste_filter_demineralizer`: 5 x 4 x 4

One lifting-frame skid: a stainless cartridge filter (0.76 m) and two mixed-bed demineralizer vessels (1.2 m diameter, 2.5 m) in series, with the
valved risers between them, a resin trap on the outlet, differential pressure gauges, a resin sluice header along the back, a local panel and
a sample point. Demineralizer A has the resin fill hopper on top. Controller cell `(2, 0, 0)`. 74 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `INLET` | (0, 1, 1) | west | water | dirty water in (1.5 m up) |
| `OUTLET` | (4, 1, 1) | east | water | clean water out, after the resin trap |
| `RESIN_OUT` | (2, 0, 3) | south | water | spent resin slurry to the spent resin tank |
| `RESIN_FILL` | (2, 3, 2) | up | item | fresh resin (`bwr:demineralizer_resin`) into the hopper |
| FE | any cell | | | |

### `bwr:radwaste_sample_tank`: 3 x 4 x 6

A sample (monitor) tank: 2.4 m diameter, 3.6 m shell on four legs, about 18 m3, pale plant blue, in its own curbed pad. In front of it: the
recirculation pump that mixes the tank before a sample is taken (riser to the roof) and a stainless sample station (sink, three sample valves,
sample cooler). The bottom outlet tees to two valved outlets. Level column, radar level, filtered vent, manways, ladder.
**Scale chosen:** a small monitor tank. ABWR's own sample tanks are as large as its collector tanks; this one is sized to stand beside the skid.
Controller cell `(1, 0, 0)`. 60 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `INLET` | (0, 3, 2) | west | water | cleaned water in (3.5 m up) |
| `RECYCLE_OUT` | (2, 0, 2) | east | water | sampled water back to the plant (condensate storage) |
| `DISCHARGE_OUT` | (1, 0, 3) | south | water | sampled water to discharge, or back to the collector tank for another pass |
| FE | any cell | | | the recirculation pump |

If the behaviour needs only one outlet, use `RECYCLE_OUT` and leave the other blanked.

### `bwr:spent_resin_tank`: 5 x 5 x 8

Stainless spent resin storage tank: 3.2 m diameter, 4.2 m shell over a cone, about 38 m3 (ABWR: 50 m3; the cone bottom is this model's choice, for sluicing), on four braced legs with a ring
girder, in a curbed pad. Resin slurry comes in high; the slurry outlet is at the cone's apex with its valve; sluice water connection into the cone;
decant outlet through a strainer housing on the back; two sight glasses, manway, level probes, filtered vent, flush connection, caged ladder
and roof rail, a large radiation sign. Controller cell `(2, 0, 0)`. 172 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `RESIN_IN` | (0, 6, 2) | west | water | resin slurry from the RWCU and radwaste demineralizers (6.5 m up) |
| `SLURRY_OUT` | (4, 0, 2) | east | water | resin slurry to the HIC dewatering station |
| `DECANT_OUT` | (2, 4, 4) | south | water | decanted transport water back to the collector tank (optional) |

### `bwr:hic_dewatering_station`: 4 x 3 x 5

A three-sided concrete shield bay (2.25 m walls) for one container, open to the front behind a chain; a gantry with a trolley hoist carrying the
**fill head** (fill, dewatering and vent hose connections, level probe, camera and light); east of the bay the dewatering skid: an air-operated
diaphragm pump, a water receiver, a HEPA vent filter and a control cabinet with the camera monitor. Radiation signs on the wall ends and on the
outside of the west and rear walls; a cable tray along the rear wall.
Two models: `hic_dewatering_station_empty` (fill head raised, bay empty) and `hic_dewatering_station_loaded` (a container in the bay, fill head
lowered onto it). The collision is the same for both: the bay counts as occupied. Controller cell `(1, 0, 0)` (the bay opening). 50 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `SLURRY_IN` | (0, 2, 1) | west | water | resin slurry from the spent resin tank (2.5 m up, over the shield wall) |
| `DEWATER_OUT` | (3, 0, 2) | east | water | the water pumped out of the container, back to the collector tank |
| `HIC_HATCH` | (1, 0, 0) | north | item | the bay opening: an empty container in, a filled one out |
| FE | any cell | | | |

### `bwr:waste_drum_compactor`: 2 x 2 x 3

An in-drum compactor for dry active waste: a four-column press frame round one drum with a barred door, a vertical hydraulic cylinder on the
crosshead with its rod and platen, a roller infeed, the hydraulic power unit (reservoir, motor, valve block, hoses), a HEPA-filtered vent unit
with its fan behind the press, and a control box. Two models: `waste_drum_compactor_empty` and `waste_drum_compactor_loaded` (a drum in the press).
Controller cell `(0, 0, 0)` (the press). 9 cells.

| Port (`role`) | Cell | Face | Pipe | What it is |
|---|---|---|---|---|
| `DRUM_HATCH` | (0, 0, 0) | north | item | the door and roller infeed: an empty drum in, a full one out |
| `WASTE_IN` | (0, 1, 0) | west | item | the loading hatch above the drum: dry active waste in |
| FE | any cell | | | the hydraulic power unit |

### `bwr:waste_drum`: 1 block

A 208 litre drum with real proportions (572 mm inside diameter to 880 mm height), **scaled 1.13 times** so that it is exactly one block high and
drums stack without a gap (0.69 m across the hoops). Two rolling hoops, bottom chime, lid with closing ring and bolt, a radiation label and a blank
waste label. Blockstate property `facing` (north, east, south, west): the side the label is on; the provisional block faces the player.
Collision 0.70 x 1.0 x 0.70 m. No layout, no ports. The model is `bwr:block/radwaste/waste_drum/body`; the compactor's loaded model
holds a drum at real size.

### `bwr:high_integrity_container`: 2 x 2 x 2

A polyethylene HIC of the 3.4 m3 (120 ft3) class at real size: 1.56 m in diameter, 1.80 m high, on a 1.6 m steel pallet (1.95 m overall).
Moulded hoop ribs, a wide screwed closure with driving lugs, a bolted fill-port plug and a passive vent, four lifting loops, radiation signs front
and back, a blank label.

**It is not one block.** `A65-ROUND.md` lists it as a single-block item, but at 1.56 m it would overhang a block by 0.3 m on every side, and two
set next to each other would run into one another. So it is a small `BigMachineBlock` layout: 2 x 2 x 2, eight cells, each with a quarter of the
cylinder as its collision, controller cell `(0, 0, 0)`, no ports. Everything else is as for any big machine: one item, a placement outline, break one
cell and all go, one controller block entity to hold the contents. The framework's one-block form (`formed=false`, model
`bwr:block/radwaste/high_integrity_container/compact`, the container shrunk to 0.9 m) is exported too, should a single block be wanted after all.

## What is registered in this branch (provisional)

Only what is needed to place the models and photograph them. No behaviour, no tags, no capabilities.

- `dev.bwr.mod.a65.A65Models`: its **own** `DeferredRegister`s (not BwrBlocks / BwrItems / BwrBlockEntities), called once from `BwrMod`
  (`dev.bwr.mod.a65.A65Models.register(modBus)`). It registers
  - the ten big blocks above as `ModelMachineBlock` (a `BigMachineBlock` with `facing`, `formed`, `cell`; the dewatering station and the
    compactor also have `loaded`), each with a `BigMachineItem`;
  - `bwr:waste_drum` as `WasteDrumBlock` (`facing`) with a plain block item;
  - one block entity type `bwr:a65_model_machine` (`ModelMachineBlockEntity`, empty) for all ten controllers;
  - the items into the main creative tab.
- `dev.bwr.mod.a65.client.A65ModelRenderer`: draws the model from the controller cell, as `BigMachineRenderer` does.
  `A65ModelRenderer.model(group, name)` gives the `ModelResourceLocation` of any of the meshes.
- Two small additions to shared code, both meant to stay:
  - `BigLayout.Port` has a fourth component, `pipe` (empty for the older layouts);
  - `dev.bwr.mod.water.WaterLinePort` (the water-side twin of `SteamLinePort`) and one line at the top of `WaterLineNetwork.acceptsLineOn`.
    `ModelMachineBlock` implements both interfaces from the layout's `pipe` values, so pipes join exactly the modelled flanges.
- `en_us.json`: the eleven block names.
- `data/bwr/recipe/<id>.json` and `<id>_mekanism.json`: eleven **placeholder** crafting recipe pairs (iron, copper, pipes, a dye; with
  Mekanism: steel and bronze), written by `tools-export-a65.py` with the functions of `tools-generate-mekanism-recipes.py`, whose table lists the
  ids. They exist only because every item must be craftable, in both installs (GameTests `everyCraftableItemHasARecipeAndTheRestDoNot` and
  `exactlyOneRecipeIsLiveForEveryTieredItemAndTheTierNamesMekanism`). The behaviour branches or the owner should replace them with considered
  ones: change the `RECIPES` table in `tools-export-a65.py`, or take a block out of it and write its recipe elsewhere.
- `devtest/A65ModelsCheck` and its `a65models` entry in `BatchCheck`.

**To adopt a block:** register the real block under the same id in BwrBlocks / BwrItems / BwrBlockEntities as usual, give it
`BigLayout.of("<id>")`, delete its `machine(...)` line in `A65Models` (or the two waste drum fields), and register a renderer for its block
entity that draws `A65ModelRenderer.model(group, model)` the way `A65ModelRenderer.render` does. The blockstates written by
`tools-export-a65.py` cover `facing`, `formed`, `cell` and ignore any further property (so `loaded`, `running` and the like need no blockstate
change). Keep the loot table: it drops one item from the controller cell. The real blocks need the `mineable/pickaxe` tag, proper recipes in
place of the placeholders and whatever capabilities they expose; none of that is here. Until a block is adopted, `A65ModelsCheck` uses the provisional one; a block that has been
adopted must be taken out of that check's list or the check pointed at the new class.

`tools-audit-assets.py` (section 3b) reads `A65Models.java`: every provisional block must have its blockstate, item model, loot table, layout
and name, and a block that is in BwrBlocks as well is reported, so a forgotten line here cannot survive adoption. `tools-audit-recipes.py`
reads it too, so the provisional items need their recipes like any other item. Tags and blockstate coverage are checked the usual way once a
block is in BwrBlocks. Until then the game checks the blockstates: the client check loads and places
every one.

## Checks

- `python tools-export-a65.py --check`: every exported file is what the sources give; every pipe port is on a cell face centre with its
  flange there and its bore clear, the port's cell reaches that face, a port never faces another cell of its own machine, port roles are unique.
- Client check `a65models` (`gates\run-check.ps1 -Ids a65models`, or `:mod:runTurbineModelCheck -PbwrCheckBatch=a65models` through run-mc.ps1):
  places every machine as its item would, checks that every cell is there, lays a two-block stub of the right pipe on every pipe flange and checks
  that the pipe grew its arm onto it, checks that no other face of any cell takes a pipe, stacks drums, and saves the pictures.
  Verdict line: `A65 MODELS CHECK PASS`.
