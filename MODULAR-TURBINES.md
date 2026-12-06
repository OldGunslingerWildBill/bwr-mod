# Modular main turbines and generator

Three new placeable objects are modeled in Blender, inspired by Toshiba's
TX-10 nuclear steam turbine and TX-NLCH generator. These are game-scale exterior
interpretations, not CAD replicas or manufacturer performance simulations.

| Item | Width x height x length | Connections | Game rating |
| --- | --- | --- | --- |
| TX-10 Style HP Turbine | 5 x 5 x 9 | Top steam inlet; left HP steam exhaust; two end shafts | 2,200 kg/s |
| TX-10 Style LP Turbine | 7 x 5 x 7 | Top crossover steam inlet; bottom condenser interface; two end shafts | 750 kg/s |
| TX-NLCH Style Nuclear Generator | 5 x 5 x 9 | Two end shafts; copper FE terminal on right | 1,500 MW electrical |

Left/right are relative to a module's front. All shaft centers are 2.5 blocks
above the placement floor. Each item reserves its full footprint, creates one
controller block entity, and dismantles as one object when any part is broken. The
placement anchor is the center cell of the floor. Leave the footprint clear.

## Build a plant

1. Place modules end to end with touching shaft ends, aligned horizontally and
   at the same height. One HP, three LP and one generator is a useful starting
   layout; two HP and four LP also work. Steam headers may feed LP modules on a
   different shaft train, provided each working train has a generator.
2. Use **High-Pressure Steam Pipe** from RPV steam outlet nozzles to HP top
   inlets. Valve positions and finite nozzle capacity still determine supply.
3. Pipe HP left-side exhausts to LP top inlets. A common header can join several
   HP exhausts and several LP inlets. Shafts transmit work, not steam.
4. Place one **compact condenser six blocks directly below each LP center-base
   placement block**. Click the LP underside for automatic alignment: the
   condenser faces 90 degrees clockwise from the shaft, with main pipes toward
   the hall sides. Exhaust transfers through the
   seated bottom interface. Supply cold cooling water and remove hot return water.
   Connect the condenser’s separate condensate outlet to storage/feedwater suction
   with BWR water pipes or Mekanism mechanical pipes. LPs have no water outlet.
5. Connect energy cables/storage to the generator's copper terminal. Its other
   faces have no FE capability; the terminal is output-only.
6. Put a **Steam Stop Valve** and **Turbine Steam Control Valve** upstream of the
   common HP supply header. Open the stop valve and adjust the control valve
   from 0–100% in 0.1% increments. Turbine sections use their supplied steam
   automatically. Right-click HP, LP or generator sections for readouts.
   See [the steam valve guide](STEAM-VALVES.md), including save/API migration.

All sections in a straight shaft train share speed and available generator
load. Reversing a module is allowed when the couplings remain coaxial. A gap,
height mismatch or sideways offset separates trains. Up to 32 modules can join
one train; unloaded/incomplete assemblies cannot supply work. Searches never
load chunks. Arrange chunk loading for the complete plant when operating it.

## Auxiliaries

A turbine section placed new also needs its lube oil system, a turning gear and generator cooling, or it wears out and overheats:
see [TURBINE-AUX.md](TURBINE-AUX.md). Sections already in a world are not changed.

## Blades, missiles and maintenance

An LP section's rotor is two blade sections (one per flow) with their own condition. Wet steam, an out-of-phase breaker close,
reverse power (a generator motored by the grid with no steam) and overspeed wear them; a failed section on a shaft over half speed
throws a blade (a disc bursts at 150 % speed) as a missile that breaks blocks by its energy. The building crane, built over the
turbines, lifts an LP's hood off (COVER OFF) onto a Casing Laydown Stand and its blade sections out and in (BLADES OUT / IN) from an
LP Blade Storage Stand. A burst disc bursts the casing open (it holds no steam until rebuilt with a Turbine Rebuild Kit); a burst
rotor driven on past 180 % breaks loose and its rotor half rolls out across the floor, wrecking the train; dry bearings and cut oil
lines start fires. See [TURBINE-MAINTENANCE.md](TURBINE-MAINTENANCE.md). Nothing trips anything.

## Power and water accounting

- HP and LP sections have finite steam inventories. Multiple consumers share
  each RPV nozzle's existing per-tick allocation, and LP sections consume actual
  HP exhaust inventory. No section can generate repeatedly from the same steam.
  Available header supply is apportioned by the connected sections' steam
  demand, so one early-ticking LP does not consume every other LP's share.
- The simplified expansion model uses pressure-dependent drops capped at
  280 kJ/kg in HP and 570 kJ/kg in LP. It conserves mass and keeps the energy
  of each steam batch, but the shaft work booked for a moisture separator
  reheater and for feedwater heater extraction is an adjustment on the shaft
  only: it is not taken back out of the exhaust enthalpy, and heating steam
  drains return to the condenser at a fixed 100 C. It is not a full wet-steam
  stage calculation. Steam temperatures shown in panels are
  saturation estimates from each segment's pressure.
- Generator efficiency is 98.5%, with a 1,500 MW electrical limit per generator.
  Conversion uses the existing pump calibration: **1 FE/t = 13.4 W**.
  A 1,000 MW output therefore generates about **74.6 million FE/t**.
  Cable and storage throughput can constrain usable output.
- A generator stores up to 2 billion FE. With no generator capacity available,
  turbine sections stop accepting further work. A full HP exhaust buffer or LP
  condenser steam buffer also limits flow. These are physical inventory limits, not
  automatic reactor controls.
- LPs discharge residual steam enthalpy into their external condenser. Only the
  condenser converts that steam into water, requiring cooling water, hot-water
  storage room and condensate storage room. A missing or full condenser stops
  LP expansion. The mod convention is **1 mB = 1 kg**.
- LP work now uses the connected condenser's backpressure, which rises with
  warmer cooling water and accumulated steam. Water enthalpy propagates through
  BWR buffers and pipes. The moisture separator/reheater and the heaters are in
  [FEEDWATER-HEATING.md](FEEDWATER-HEATING.md); air removal and the condenser
  vacuum are in [CONDENSER-AND-MSIV.md](CONDENSER-AND-MSIV.md).
- Old LP water inventories survive updating and migrate into the matched
  condenser as room becomes available, including fractional amounts. Reconnect
  old LP outlet piping to the condenser. Do not dismantle a water-filled old LP
  before that transfer completes.
- Steam, energy and fractional condensate inventories survive saves. Speed is
  the shaft's kinetic energy (it spins up and coasts down on the work and the
  load). No automatic turbine or reactor protection is added.

The existing nozzle model can discharge unclaimed steam when the line is open.
The new inline valves restrict vessel discharge through that line without
commanding the nozzle's own actuator. Manage them manually or by computer.

## ComputerCraft

Attach a modem to any accessible part. Peripheral types:
`bwr_hp_turbine`, `bwr_lp_turbine`, `bwr_generator`.

```lua
local hp = peripheral.find("bwr_hp_turbine")
local valve = peripheral.find("bwr_turbine_control_valve")
valve.setPosition(0.75) -- fraction, 0 to 1; open the upstream stop valve too
print(textutils.serialize(hp.getStatus()))
```

`getStatus()` reports running state, rpm, steam flow, section/train MW, generator MW,
inlet/outlet psia and C, stored water/FE, train section counts and connection
status. Steam controls live on the physical valves; the last valve panel/computer
command wins. Local turbine `setAdmission` and `setRunning` are removed.

## Models and references

- Blender authoring script: `art/models/power_turbines/build_models.py`, headless:
  `blender --background --factory-startup --python art/models/power_turbines/build_models.py`. It writes the HP, LP and
  generator sources (`*.json`) and `art/models/power_turbines/power_turbines.blend` (the three modules and a train review scene).
  `lp_turbine.blend` is the superseded first LP scene, kept for reference.
- Resource exporter: `python tools-export-power-turbines.py` (cells, compact models, blockstates with the LP's `open` variants)
- Reproducibility check: `python tools-export-power-turbines.py --check`
- Review pictures without the game: `blender --background --factory-startup --python art/models/power_turbines/render_previews.py -- <dir>`;
  in game: `:mod:runTurbineModelCheck -PbwrMainTurbineShots=<label>` (`MainTurbineShots`) and `-PbwrTurbineHallCheck`.
- The HP and LP were remodelled in 2026-10 after large nuclear tandem-compound practice (one double-flow HP and double-flow LPs on
  their condensers, half speed): the HP's horizontally split casing with its bolted joint flange, inlet chamber and four upper and four
  lower steam leads, the exhaust nozzles at both ends into a crossaround header, bearing pedestals, couplings and lagging bands on a
  foundation table; the LP's fabricated box exhaust hood with the crossover inlet and the atmospheric relief diaphragms on its roof,
  stiffened end walls, bolted joint at exactly y = 3 (the crane-lifted hood is everything above), manways, outboard bearings, and an
  inner casing lower half that the drawn blade sections sit in when the hood is off. Generic and brand-free; the generator is unchanged.
  Before and after pictures: `art/turbine-remodel/`.
- [Toshiba Steam Turbines and Generators catalogue](https://www.global.toshiba/content/dam/toshiba/jp/products-solutions/thermal/products-technical-services/generation-technologies/STGcatalogue2024_web.pdf):
  PDF page 6 shows TX-10 nuclear turbine casings and the multi-cylinder train;
  PDF page 13 shows the TX-NLCH generator exterior and cutaways. The catalogue's
  generator rating is up to 1,700 MVA; this mod's 1,500 MW limit is a gameplay
  choice informed by that class of machine.

Verification entry points: `PowerTurbineTest` (pure Java mass/energy accounting),
`PowerModuleRuntimeCheck` (actual server assemblies and pipes), and
`runTurbineModelCheck -PbwrPowerPanelCheck` (actual client models and panels).
