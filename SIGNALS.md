# Signal layer: devices, signals and commands

`dev.bwr.mod.signal` is a CC-independent view of the plant, built for control panels and any other
in-game consumer. `SignalProviders.at(level, pos)` returns a `SignalProvider` for the device at a position
(any cell of a multiblock resolves to its controller, exactly as the CC peripheral lookup does), or `null`
when nothing is there or the chunk is not loaded. It never loads a chunk and never acts on its own.

* Values are the numbers the CC peripherals report, from the same getters and in the same units. A signal
  with no value (reactor not formed, room with no linked reactor) reads empty; panels show "no signal".
* Booleans read as 0 / 1. `Infinity` passes through as the peripheral reports it (an infinite reactor
  period). Ranges are display hints for gauges, not clamps on the reading.
* Commands go through the same code as the CC setters (`DeviceCommands`), so power requirements,
  interlocks and `computerControlled` behave identically. A refused command returns `false` and changes
  nothing. A command that is NaN, or outside its range, is refused. For BOOLEAN commands a value of 0.5 or
  more means on. A PULSE command fires once whatever value is sent.
* The MSIV `open` command is the exception to "refused changes nothing": it records the demand exactly like
  CC's `open()` (the valve opens when power returns) and returns whether the valve can move now, so an
  unpowered open returns `false` with the demand stored.
* Keys are lowercase snake_case and stable. A LEVEL is a whole-number step (a rod notch, a damage stage).
* Drywell and wetwell pressure signals read separate gas volumes.
  `containment_pressure_nodes` or `pressure_nodes` reads `2`. The older
  `containment_pressure`/`pressure` signal reports the greater current pressure.
* Flow, head and energy ranges for pumps and cooling units differ per design; the table range is an upper
  bound and the device also reports `rated_flow` for scaling.
* A command whose key equals a signal key (for example `open` on a valve) is the writable half of that
  signal; the two lists are separate.
* Every device also has a `name` TEXT signal: its machine name (the equipment tag set on the Networking screen or with
  `setName`), empty when it has none. It is not listed in the per-device tables below.
* Every signal has a **quantity** worked out from its unit and kind (`dev.bwr.mod.signal.Quantity`), the table a gauge's
  Measures setting uses so a water level gauge can never be wired to a kW signal:

  | Quantity | Units |
  | --- | --- |
  | LEVEL | in, m, mB; fraction or % only when the key contains `level` |
  | PRESSURE | psig, psi, psia, inHg |
  | TEMPERATURE | degC, degF |
  | RATE | degC/h |
  | FLOW | kg/s, gpm, Mlb/hr |
  | POWER | MW, W, kW, FE/t, FE/s (and a plain FE on a rate key) |
  | ENERGY | FE, MJ, MWh |
  | POSITION | fraction open, notch, rod |
  | PERCENT | %, fraction, % rated, fraction of rated |
  | SPEED | rpm |
  | CHEMISTRY | ppm, ppm/min |
  | COUNT | everything else |
  | BOOLEAN | the BOOLEAN kind |
  | TEXT | the TEXT kind |
  | DOSE_RATE | mSv/h, uSv/h, Sv/h (appended after TEXT: no earlier quantity's number moved) |
  | VIBRATION | mm/s (appended after DOSE_RATE: shaft vibration velocity) |
  | MASS | kg, g (a running total or a mass of water in a pipe; what a tank holds is LEVEL) |
  | FREQUENCY | Hz |
  | ACTIVITY | Bq, Bq/kg, Bq/s |
  | VOLUME | L |

* Units fixed to say what the key says: `generated_fe_tick`, `delivered_fe_tick` and `buffer_delta_fe_tick` are per-tick
  rates and now read `FE/t` (they said `FE`).

This file is generated from the adapter sources in `dev.bwr.mod.signal.adapters`; keep it in step when a
signal is added. Coverage: reactor controller, MSIV, SRV, turbine valves, motor-operated water valve, lube oil valve, turbine steam outlet, RPV steam
outlet, feedwater pump, recirculation pump, ECCS pumps, suppression pool, RHR heat exchanger, condenser,
condensate tank, cooling, power module, feedwater heaters and moisture separator reheater (below), RWCU stainless steel nanofilter (below), new fuel elevator (below), containment controller, penetrations, vault door, airlock, and
containment atmosphere equipment, the ADS controller (its three switch inputs, below), the steam jet air ejector, the condenser air removal pump,
the off-gas holdup bed, the fission gas station, the dry cask, the spent fuel pool, the SLC tank, the water discharge, the cavity drain and fill
ports, the hydrogen recombiner, and the RWCU pump and both RWCU heat exchangers (each mirrors the readings and orders of its CC peripheral).
Other passive hardware has CC peripherals but is not in coverage. The Grid Tie and FE meter signals have plain-language labels now (for
example "Grid frequency" and "Generator (shaft) frequency"); their keys are unchanged.

## Reactor controller

Block entity `ReactorControllerBlockEntity`; CC peripheral `bwr_reactor`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `formed` | Reactor formed |  | 0 to 1 | BOOLEAN |
| `power` | Total power | fraction of rated | 0 to 1.2 | NUMBER |
| `neutron_power` | Neutron power | fraction of rated | 0 to 1.5 | NUMBER |
| `decay_heat` | Decay heat | fraction of rated | 0 to 0.1 | NUMBER |
| `thermal_mw` | Thermal power | MW | 0 to 4295 | NUMBER |
| `period` | Reactor period | s | -100 to 100 | NUMBER |
| `aprm_percent` | Average power range | % | 0 to 125 | NUMBER |
| `heat_balance_mw` | Heat-balance thermal power (steady state only) | MW | 0 to 4295 | NUMBER |
| `heat_balance_percent` | Heat-balance thermal power (steady state only) | % rated | 0 to 120 | NUMBER |
| `aprm_<n>_percent` | APRM n indication (n from 1 to 6) | % | 0 to 125 | NUMBER |
| `aprm_<n>_gain` | APRM n gain adjustment factor | factor | 0.5 to 2 | NUMBER |
| `aprm_<n>_heat_balance_error` | APRM n indication minus heat balance | % rated | -125 to 125 | NUMBER |
| `reactivity_dollars` | Reactivity | $ | -5 to 1 | NUMBER |
| `pressure` | Dome pressure | psig | 0 to 1400 | NUMBER |
| `level` | Indicated water level | in | -200 to 100 | NUMBER |
| `level_shutdown` | Shutdown range water level | in | 0 to the vessel's top (400 on Columbia's proportions) | NUMBER |
| `level_upset` | Upset range water level | in | 0 to 180 | NUMBER |
| `level_fuel_zone` | Fuel zone water level, compensated | in | -310 to -110 | NUMBER |
| `level_fuel_zone_uncompensated` | Fuel zone water level, uncompensated | in | -310 to -110 | NUMBER |
| `core_flow` | Core flow | fraction of rated | 0 to 1.2 | NUMBER |
| `void_fraction` | Core void fraction | fraction | 0 to 1 | NUMBER |
| `natural_circulation` | Natural circulation flow | fraction of rated | 0 to 1 | NUMBER |
| `recirc_flow_demand` | Recirculation flow demand | fraction of rated | 0 to 1.2 | NUMBER |
| `recirc_capacity` | Recirculation capacity | fraction of rated | 0 to 1.2 | NUMBER |
| `steam_generation` | Steam generation | kg/s | 0 to 2500 | NUMBER |
| `steam_outlet_flow` | Steam outlet flow | kg/s | 0 to 2500 | NUMBER |
| `feedwater_flow` | Feedwater flow demand | kg/s | 0 to 2500 | NUMBER |
| `feedwater_delivered` | Feedwater flow delivered | kg/s | 0 to 2500 | NUMBER |
| `injection_flow` | Injection flow | kg/s | 0 to 2500 | NUMBER |
| `break_steam_flow` | Break steam flow | kg/s | 0 to 2500 | NUMBER |
| `break_liquid_flow` | Break liquid flow | kg/s | 0 to 5000 | NUMBER |
| `shutdown_cooling_mw` | RHR shutdown cooling | MW | 0 to 500 | NUMBER |
| `vessel_metal_temp_c` | Vessel steel temperature | degC | 0 to 600 | NUMBER |
| `cooldown_rate_c_per_hour` | Vessel cooldown rate | degC/h | 0 to 500 | NUMBER |
| `cooldown_thermal_stress` | Cooldown thermal-stress life used | fraction | 0 to 5 | NUMBER |
| `interfacing_systems_loca` | Interfacing systems LOCA |  | 0 to 1 | BOOLEAN |
| `coolant_temp_c` | Coolant temperature | degC | 0 to 400 | NUMBER |
| `fuel_temp_c` | Fuel temperature | degC | 0 to 3000 | NUMBER |
| `clad_temp_c` | Cladding temperature | degC | 0 to 2500 | NUMBER |
| `peak_clad_temp_c` | Peak cladding temperature | degC | 0 to 2500 | NUMBER |
| `oxidation` | Cladding oxidation | fraction | 0 to 1 | NUMBER |
| `hydrogen_kg` | Hydrogen generated | kg | 0 to 5000 | NUMBER |
| `boron_ppm` | Boron concentration | ppm | 0 to 1000 | NUMBER |
| `xenon_worth` | Xenon reactivity | dk/k | -0.12 to 0 | NUMBER |
| `xenon_percent` | Xenon inventory | % of rated equilibrium | 0 to 300 | NUMBER |
| `samarium_worth` | Samarium reactivity | dk/k | -0.02 to 0 | NUMBER |
| `samarium_percent` | Samarium inventory | % of equilibrium | 0 to 250 | NUMBER |
| `core_damage_stage` | Core damage stage | stage | 0 to 8 | LEVEL |
| `containment_h2_percent` | Containment hydrogen | % | 0 to 100 | NUMBER |
| `containment_o2_percent` | Containment oxygen | % | 0 to 25 | NUMBER |
| `containment_pressure` | Containment pressure | psig | -5 to 150 | NUMBER |
| `containment_steam_percent` | Containment steam | % | 0 to 100 | NUMBER |
| `containment_gas_temp_c` | Containment gas temperature | degC | 0 to 400 | NUMBER |
| `containment_drywell_pressure` | Drywell pressure | psig | -5 to 150 | NUMBER |
| `containment_wetwell_pressure` | Wetwell pressure | psig | -5 to 150 | NUMBER |
| `containment_pressure_nodes` | Containment pressure nodes | nodes | 0 to 2 | NUMBER |
| `containment_spray_flow` | Containment spray | kg/s | 0 to 2500 | NUMBER |
| `containment_inerted` | Containment inerted |  | 0 to 1 | BOOLEAN |
| `containment_vent_open` | Containment vent open |  | 0 to 1 | BOOLEAN |
| `containment_failed` | Containment failed |  | 0 to 1 | BOOLEAN |
| `scram` | Scram active |  | 0 to 1 | BOOLEAN |
| `scram_channel_a` / `scram_channel_b` | Manual scram channel A / B tripped (sealed in until a scram reset; both tripped scram the reactor) |  | 0 to 1 | BOOLEAN |
| `end_of_cycle` | End of cycle |  | 0 to 1 | BOOLEAN |
| `crd_powered` | Control rod drive powered |  | 0 to 1 | BOOLEAN |
| `crd_water_supplied` | Control rod drive water supplied |  | 0 to 1 | BOOLEAN |
| `average_burnup` | Average burnup | MWd/t | 0 to 60000 | NUMBER |
| `rod_count` | Control rod count | rods | 0 to 300 | NUMBER |
| `charged_accumulators` | Charged accumulators | rods | 0 to 300 | NUMBER |
| `rods_not_at_demand` | Rods not at demand | rods | 0 to 300 | NUMBER |
| `vessel_state` | Vessel state |  | text | TEXT |
| `core_damage_stage_name` | Core damage stage name |  | text | TEXT |
| `rod_<n>_position` | Rod n position (n from 1) | notch | 0 to 48 | LEVEL |
| `rod_<n>_demand` | Rod n demand | notch | 0 to 48 | LEVEL |
| `rod_<n>_accumulator` | Rod n accumulator charge | fraction | 0 to 1 | NUMBER |
| `selected_rod` | Selected rod (0 = none; 1-based like n) | rod | 0 to 400 | LEVEL |
| `rod_<n>_drift` | Rod n away from its demand with nothing driving it | | 0 to 1 | BOOLEAN |
| `rod_<n>_scram` | Rod n: scram latched and the rod not yet fully in | | 0 to 1 | BOOLEAN |
| `rod_<n>_full_in` | Rod n at notch 00 | | 0 to 1 | BOOLEAN |
| `rod_<n>_full_out` | Rod n at notch 48 | | 0 to 1 | BOOLEAN |
| `rod_<n>_accum_trouble` | Rod n accumulator below 0.9 of a full charge | | 0 to 1 | BOOLEAN |
| `rod_<n>_lattice_x` | Rod n core x (XX of XX-YY) | | 0 to 99 | LEVEL |
| `rod_<n>_lattice_y` | Rod n core y (YY of XX-YY) | | 0 to 99 | LEVEL |
| `rod_<n>_label` | Rod n coordinate, `XX-YY` | | text | TEXT |
| `lprm_count` | LPRM strings | strings | 0 to 100 | LEVEL |
| `lprm_<s>_label` | LPRM string s coordinate, `XX-YY` | | text | TEXT |
| `lprm_<s>_<a-d>_percent` | LPRM string s, level a to d, indication | % | 0 to 125 | NUMBER |
| `lprm_<s>_<a-d>_bypassed` / `_failed` / `_downscale` / `_upscale` | LPRM level flags | | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `scram` | Scram | PULSE |  |
| `scram_channel_a` / `scram_channel_b` | Scram channel A / B (half scram: the reactor scrams when both are tripped; the same call as the reactor panel's SCRAM A / SCRAM B) | PULSE |  |
| `reset_scram` | Reset scram | PULSE |  |
| `recirc_flow` | Recirculation flow demand | NUMBER | 0 to 1.2 |
| `boron_injection` | Boron injection rate | NUMBER | 0 to 100 |
| `containment_inerting` | Containment inerting | BOOLEAN | 0 to 1 |
| `containment_vent` | Containment vent | BOOLEAN | 0 to 1 |
| `aprm_<n>_gain` | APRM n gain (n from 1 to 6; manual calibration) | NUMBER | 0.5 to 2 |
| `rod_<n>_position` | Rod n position (even notch labels only) | LEVEL | 0 to 48 |
| `select_rod` | Select rod n (0 clears the selection) | LEVEL | 0 to 400 |
| `selected_rod_insert` | Selected rod: insert one notch | PULSE |  |
| `selected_rod_withdraw` | Selected rod: withdraw one notch | PULSE |  |
| `selected_rod_insert_continuous` | Selected rod: insert continuously (1 holds, 0 releases) | BOOLEAN | 0 to 1 |
| `selected_rod_withdraw_continuous` | Selected rod: withdraw continuously (1 holds, 0 releases) | BOOLEAN | 0 to 1 |

### APRM calibration (heat balance, gain, error)

The real procedure is to compare each APRM with core thermal power from a heat balance and adjust that APRM's
gain until the two agree. The mod publishes the pieces and one bounded actuator; **it never calibrates a channel
by itself** (no automatic calibration, no drift correction, no interlock), and a gain you set is saved with the
reactor.

* `heat_balance_mw` / `heat_balance_percent` are a **heat balance**, not the simulation's power: steam flow that
  actually left the vessel times (saturated steam enthalpy at dome pressure minus feedwater enthalpy), divided by
  rated thermal power for the percent. They are right only while the plant is **steady** (steam out equals feedwater
  in, pressure not moving). In a transient the vessel stores or releases energy and they lag or lead the true power,
  like a real heat balance; with no steam leaving (no outlet, MSIVs shut) they read 0 whatever the core is doing.
  `thermal_mw` above is the simulator's own total power, which no real plant can read; keep the two apart. The
  heat balance does not know about shutdown cooling, heat lost to metal, or a breached boundary.
* `aprm_<n>_percent` is APRM n's indication (n from 1 to 6, as on the panels). `aprm_percent` is unchanged and
  reads APRM 2. `aprm_<n>_gain` is its gain adjustment factor (1.0 as built) and `aprm_<n>_heat_balance_error` is
  indicated minus heat-balance percent, in percentage points of rated: positive reads high. The error is only as
  meaningful as the heat balance beside it.
* `aprm_<n>_gain` is also a command. Procedure: `newGain = gain * heat_balance_percent / aprm_<n>_percent`, then
  send it. **Bounds: 0.5 to 2.0**, a gameplay bound and not a citation (real gain-adjustment trims are a few percent;
  the shipped fuels differ by -1.4 % to +4.4 % heat per fission). A value outside the bounds, NaN or infinite is
  refused and changes nothing; an unformed reactor refuses too. The indication settles within a fraction of a second
  (the averaging amplifier's 0.1 s lag). The channel also carries a constant gamma background (about 0.5 % rated), so a
  channel that started far off lands a little short in one pass; repeat the procedure once and it closes.
* CC (`bwr_reactor`): `getHeatBalancePower()` (MW), `getAprmCalibration()` (a table with `heatBalanceMW`,
  `heatBalancePercent` and `channels[1..6]` of `percent`, `gain`, `heatBalanceErrorPercent`) and
  `setAprmGain(channel, gain)` (channel 1 to 6, unlike the 0-based SRM and IRM channels; a refused value raises a Lua
  error). Both paths run the same `DeviceCommands.reactorAprmGain`.

### Per-rod indications and LPRM strings (full core display)

These are plain facts for the full core display and for any program; none of them acts on the plant. They read no
signal unless the reactor is formed. Rods and strings are numbered from 1.

* **Coordinates.** `rod_<n>_label` is the rod's coordinate in the `XX-YY` convention and `rod_<n>_lattice_x/_y` are its
  two numbers. Columns run 02, 06 ... 58 from west to east and rows 03, 07 ... 59 from south to north (so the number
  rises up the core, as on the Browns Ferry display); a core with fewer than 15 rods across is centred in that grid
  (its middle rod is `30-31`), a wider one starts at 02 and runs on. The rod number n is the drive's number, as for
  `rod_<n>_position`.
* **full_in / full_out**: the rod is at notch 00 or 48. **scram**: the scram signal is latched and the rod is not fully
  in (the core has no per-rod scram state). **accum_trouble**: the accumulator holds less than 0.9 of a full charge; the
  core has no notion of low charge (only charged or empty), so 0.9 is a gameplay default and a display component has a
  setting for it.
* **drift**: a rod between notches with no driving command, including passive outward motion after a collet
  fails to latch. A deliberate powered move or scram does not light this alarm. The previous indication for
  a rod away from demand with an unavailable drive is retained. Random collet failures default **off**;
  enable `rodColletFailureHazardPerSecond` in server gameplay config (per rod per simulated second).
  `rodDriftNotchesPerSecond` controls travel, default 0.1. Both are gameplay calibrations.
  Fault state, physical travel, outstanding command and random sequence survive saves. A repaired collet
  catches the next notch. There is no automatic rod command or trip in response to a drift alarm.
* **LPRM strings.** A string stands in the gap between four rods; the mod places one wherever the display grid has a point
  (`x` a multiple of 8, `y` one more than a multiple of 8, as in `08-49`) with a rod on all four sides: 39 strings in the
  185-rod core, fewer in a smaller one. They are numbered in reading order (top row first, west to east). `lprm_<s>_label`
  is the coordinate. Each string has four levels, a (bottom) to d (top).
* Each level now samples the nodal flux at its string's lattice location and axial height (A-D at
  1/8, 3/8, 5/8, 7/8 of active height, using the containing axial node). Six APRMs receive spatially
  interleaved inputs: strings are ordered by radius and distributed back and forth across six channels,
  with the assignment rotated for each axial level. Channel names preserve the first string's
  A-D rack addresses (channels 1-4, input 1). Every chamber has a unique
  input index counted within that channel. Each channel samples all four axial levels across the core.
  There is **no modulo-144 wrap**: the 39-string formed core has 156 separate detectors. The standalone
  177-rod default has 37 strings / 148 detectors. Each amplifier averages its assigned inputs; bypass
  removes a detector from numerator and divisor, failure contributes zero while remaining in the divisor.
  Initialization commissions fixed channel reference gains; later rod/void changes do not recalibrate them.
  Wiring, calibration, bypass and failure survive saves; old saves acquire healthy physical strings.
  `_downscale` below 5% and `_upscale` above 110% remain gameplay defaults for working, unbypassed chambers.
  See REFERENCE-DATA.md for the assignment basis and the explicit layout approximations.

### Rod selection (rod select matrix and rod motion pushbuttons)

The reactor keeps one **selected rod** (saved with the controller; a world from before the feature loads with none;
a rod renumbered by a drive layout change is deselected). `select_rod` sets it and moves nothing; a value that is not
a rod of the formed core, not a whole number, or any command while the reactor is not formed is refused and changes
nothing. The step commands act on the selected rod only (refused when none is selected), and do not use any path of
their own: they change that rod's one standing demand in the control rod drive network by one notch (two on the 00
to 48 label scale), exactly as `rod_<n>_position` does, so the drive carries it out only while it has power and water.
A drive that cannot move keeps the demand standing, and the display then shows DRIFT for the rod (below).
`selected_rod_insert` and `selected_rod_withdraw` are PULSE commands: a panel button wired to one acts on press.

The continuous commands are held controls: `1` starts stepping the selected rod, `0` stops. While held, the rod is stepped
one more notch each time it has reached its demand, which is the normal rod speed; a drive that cannot move leads its
demand by one notch at most. Both held at once cancel. Selecting another rod, a scram, or the reactor unforming releases
a held control, and a reload never resumes one. Wire them in *follow* mode so release sends `0` (the linker
suggests that for these two commands); a panel push button also lets go by itself 1.5 s after the last press repeat.
CC (`bwr_reactor`): `selectRod(n)`, `getSelectedRod()`, `stepSelectedRodIn()`, `stepSelectedRodOut()`,
`setSelectedRodInsertHeld(bool)`, `setSelectedRodWithdrawHeld(bool)`.

The mod adds no rod block, no sequence control and no worth minimiser: RWM, RSCS and RBM are protection logic, and
building them from these signals is the player's job.

## Main steam isolation valve

Block entity `MainSteamIsolationValveBlockEntity`; CC peripheral `bwr_msiv`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `demand_open` | Demanded open |  | 0 to 1 | BOOLEAN |
| `position` | Valve position | fraction open | 0 to 1 | NUMBER |
| `powered` | Actuator powered |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Actuator energy | FE | 0 to 20000 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `open` | Open / close | BOOLEAN | 0 to 1 |

## Safety relief valve

Block entity `SafetyReliefValveBlockEntity`; CC peripheral `bwr_safety_relief_valve`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `open` | Open |  | 0 to 1 | BOOLEAN |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |
| `discharge_submerged` | Discharge submerged |  | 0 to 1 | BOOLEAN |
| `flow` | Relief flow | kg/s | 0 to 42 | NUMBER |
| `division` | ADS division | division | 0 to 4 | LEVEL |
| `ads_allowed` | ADS may open this valve |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `open` | Open / close | BOOLEAN | 0 to 1 |
| `division` | ADS division | LEVEL | 0 to 4 |
| `ads_allow` | ADS may open this valve | BOOLEAN | 0 to 1 |

`ads_allow` is the valve's own ADS permit and is 1 unless something wired to it clears it. The OPEN/AUTO/CLOSE
switch of a relief valve is what players wire here: AUTO only means "the ADS may open this valve", CLOSE means it
may not. It only decides whether an ADS controller may hold the valve open; redstone and Lua still work the valve.

## ADS controller

Block entity `AdsControllerBlockEntity`; CC peripheral `bwr_ads`. The controller opens its valves only when a program or
a player's hands tell it to; these are the inputs the control room's ADS switches are wired to, not logic.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `open` | Bank open requested |  | 0 to 1 | BOOLEAN |
| `allowed` | Allowed to open |  | 0 to 1 | BOOLEAN |
| `activate_a` | Manual activation A |  | 0 to 1 | BOOLEAN |
| `activate_b` | Manual activation B |  | 0 to 1 | BOOLEAN |
| `valves` | Relief valves available | valves | 0 to 64 | NUMBER |
| `valves_open` | Relief valves held open | valves | 0 to 64 | NUMBER |
| `nitrogen` | Nitrogen charge | fraction | 0 to 1 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `ads_allow` | Allow ADS to open | BOOLEAN | 0 to 1 |
| `ads_activate_a` | Manual activation A | BOOLEAN | 0 to 1 |
| `ads_activate_b` | Manual activation B | BOOLEAN | 0 to 1 |

- `ads_allow` is 1 unless something wired to it clears it (a controller from before this input behaves as before). While
  it is 0 no valve is held open, whatever else asks; an open request stays on record and takes effect again when it is
  set. `bwr_ads` has `isAllowed()` and `setAllowed(bool)`.
- `ads_activate_a` and `ads_activate_b` are the two manual activation switches ("push both to activate"). Bringing both
  to 1 together, while allowed, opens the bank once (and claims it for control, like `start()`); letting go does
  nothing, and a program still has to `stop()` it. Wire each to the position of a push-to-turn switch. They are not
  saved: they are held switches.

## Turbine stop, control and bypass valves

Block entity `TurbineValveBlockEntity`; CC peripheral `bwr_steam_stop_valve / bwr_turbine_control_valve / bwr_bypass_steam_valve`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `target` | Demanded opening | fraction open | 0 to 1 | NUMBER |
| `position` | Valve position | fraction open | 0 to 1 | NUMBER |
| `flow` | Steam flow | kg/s | 0 to 2500 | NUMBER |
| `stop_valve` | Is a stop valve |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `position` | Opening demand | NUMBER | 0 to 1 |

## Motor-operated water valve

Block entity `MotorOperatedWaterValveBlockEntity`; CC peripheral `bwr_motor_operated_water_valve`. See [WATER-PLUMBING.md](WATER-PLUMBING.md#motor-operated-water-valve).

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `target` | Demanded opening | fraction open | 0 to 1 | NUMBER |
| `position` | Valve position | fraction open | 0 to 1 | NUMBER |
| `open` | Fully open |  | 0 to 1 | BOOLEAN |
| `closed` | Fully closed |  | 0 to 1 | BOOLEAN |
| `flow` | Water flow | kg/s | 0 to 2500 | NUMBER |
| `powered` | Motor powered |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Actuator energy | FE | 0 to 20000 | NUMBER |
| `fail_mode` | Fail position (0 as-is, 1 open, 2 closed) | mode | 0 to 2 | LEVEL |
| `rating_psi` | Pressure rating | psi | 0 to 5000 | NUMBER |
| `wear_above_psig` | Wear and failure above | psig | 0 to 5000 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `position` | Opening demand | NUMBER | 0 to 1 |
| `open` | Open / close | BOOLEAN | 0 to 1 |
| `fail_mode` | Fail position | LEVEL | 0 to 2 |

`flow` is the water that passed the valve on a cavity drain line on the latest tick (kg/s); a pump line is throttled by the valve but not metered. `position` is a POSITION quantity.
`open` as a command: 0.5 or more demands fully open, less demands closed. Any demand is the latest command (redstone included); `fail_mode` is refused for anything but 0, 1 or 2.

The reactor's `getCavity()` (CC) now also lists the cavity drain ports; see [REFUELLING-BRIDGE.md](REFUELLING-BRIDGE.md#draining-the-well-the-cavity-drain-port). The ports have no signals of their own.

## Redstone Converter

Block entity `RedstoneConverterBlockEntity`; CC peripheral `bwr_redstone_converter` (all six sides). A small adaptor placed against a vanilla (or other mod's) block: while ON it gives the block it faces redstone strength 15, otherwise nothing. It has no ticker and decides nothing; only a linked switch or button, a wired signal or a program turns it on or off. It gives nothing to a `bwr` block it faces and no strong power to a block that touches one; weak power through dust or a repeater is the player's wiring, like a lever's.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `on` | On (redstone out) |  | 0 to 1 | BOOLEAN |
| `off` | Off |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `turn_on` | Turn on | PULSE | 0 to 1 |
| `turn_off` | Turn off | PULSE | 0 to 1 |
| `toggle` | Switch on / off each press | PULSE | 0 to 1 |
| `follow` | Follow a switch (on while it is on) | BOOLEAN | 0 to 1 (0.5 or more is on) |

Right-clicking a switch or button with the converter selected in the Networking Wrench links it (control switch: right turn, its `close` output = `turn_on`, left turn, its `open` output = `turn_off`; pushbutton: on, off or toggle by role; toggle, key and push-turn switch: `follow`, and the converter takes the switch's present position at once). A lamp or any other part opens its normal binding screen, so `on` and `off` can be wired to lamps and relays by hand.
CC: `isOn()`, `setOn(bool)`, `toggle()`.

## Lube oil valve

Block entity `LubeOilValveBlockEntity`; CC peripheral `bwr_lube_oil_valve` (all six sides). A gear-operated hand valve (side handwheel,
valve limit switch box with an indicator drum under a clear dome; TURBINE-AUX.md, *Lube oil piping*), 12 positions: step 0 is shut, step 11 wide open, and it passes step / 11 of the oil. Its
position is the block state. The open limit switch is made at step 11 only and the closed one at step 0 only; between the ends neither is.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `open` | Open limit switch made (valve open) |  | 0 to 1 | BOOLEAN |
| `closed` | Closed limit switch made (valve shut) |  | 0 to 1 | BOOLEAN |
| `position` | Valve position | fraction open | 0 to 1 | NUMBER |
| `step` | Valve step (0 shut to 11 wide open) | notch | 0 to 11 | LEVEL |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `open` | Open / close | BOOLEAN | 0 to 1 |
| `step` | Set the step (0 shut to 11 wide open) | LEVEL | 0 to 11 |

`open` as a command: 0.5 or more opens it, less shuts it; a redstone change and a right-click are the same kind of command, the latest wins.
CC: `open()`, `close()`, `setOpen(bool)`, `isOpen()`, `isClosed()`, `getPosition()`, `getStatus()` (`open`, `closed`, `limitOpen`, `limitClosed`, `position`).
Nothing in the plant ever closes it for you.

## Turbine steam outlet

Block entity `TurbineSteamOutletBlockEntity`; CC peripheral `bwr_turbine_steam_outlet`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `attached` | Attached |  | 0 to 1 | BOOLEAN |
| `commanded_flow` | Commanded flow | kg/s | 0 to 1940 | NUMBER |
| `actual_flow` | Delivered flow | kg/s | 0 to 1940 | NUMBER |
| `steam_production` | Steam production | kg/s | 0 to 1940 | NUMBER |
| `buffer_fill` | Steam buffer fill | fraction | 0 to 1 | NUMBER |
| `buffered_mb` | Buffered steam | mB | 0 to 1e9 | NUMBER |
| `nozzle_fed` | Nozzle fed |  | 0 to 1 | BOOLEAN |
| `feed_nozzles` | Feed nozzle count | nozzles | 0 to 64 | NUMBER |
| `nozzle_flow` | Nozzle flow | kg/s | 0 to 1940 | NUMBER |
| `nozzle_supply` | Nozzle supply | kg/s | 0 to 1940 | NUMBER |
| `isolation_valve_open` | Isolation valve open fraction | fraction open | 0 to 1 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `flow` | Steam flow demand | NUMBER | 0 to 1940 |
| `flow_fraction` | Steam flow demand (fraction of rated) | NUMBER | 0 to 1 |

## RPV steam outlet

Block entity `RpvSteamOutletBlockEntity`; CC peripheral `bwr_rpv_steam_outlet`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `position` | Nozzle position | fraction open | 0 to 1 | NUMBER |
| `flow` | Steam flow | kg/s | 0 to 485 | NUMBER |
| `steam_line_attached` | Steam line attached |  | 0 to 1 | BOOLEAN |
| `part_of_formed_reactor` | Part of formed reactor |  | 0 to 1 | BOOLEAN |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |

No commands (read only).

## ECCS pump (LPCS, HPCS, RHR, SLC, RCIC, HPCI)

Block entity `EccsPumpBlockEntity`; CC peripheral `bwr_ plus the design id`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `running` | Running |  | 0 to 1 | BOOLEAN |
| `speed` | Speed | fraction | 0 to 1 | NUMBER |
| `speed_demand` | Speed demand | fraction | 0 to 1 | NUMBER |
| `flow` | Delivered flow | kg/s | 0 to 1500 | NUMBER |
| `demanded_flow` | Demanded flow | kg/s | 0 to 1500 | NUMBER |
| `available_flow` | Available flow | kg/s | 0 to 1500 | NUMBER |
| `rated_flow` | Rated flow | kg/s | 0 to 1500 | NUMBER |
| `differential_pressure` | Differential pressure | psi | 0 to 1500 | NUMBER |
| `developed_head` | Developed head | psi | 0 to 1500 | NUMBER |
| `above_shutoff_head` | Above shutoff head |  | 0 to 1 | BOOLEAN |
| `drive_limited` | Drive limited |  | 0 to 1 | BOOLEAN |
| `suction_temperature` | Suction temperature | degC | 0 to 300 | NUMBER |
| `suction_shortfall` | Suction shortfall | kg/s | 0 to 1500 | NUMBER |
| `steam_consumption` | Drive steam consumption | kg/s | 0 to 100 | NUMBER |
| `energy_fe` | Stored energy | FE | 0 to 1e6 | NUMBER |
| `energy_capacity_fe` | Energy capacity | FE | 0 to 1e6 | NUMBER |
| `boron_rate` | Boron injection rate | ppm/min | 0 to 20 | NUMBER |
| `pool_cooling_mode` | Lined up for pool cooling |  | 0 to 1 | BOOLEAN |
| `shutdown_cooling_mode` | Lined up for shutdown cooling |  | 0 to 1 | BOOLEAN |
| `mode` | Lineup mode |  | text | TEXT |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `run` | Start / stop | BOOLEAN | 0 to 1 |
| `speed` | Speed demand | NUMBER | 0 to 1 |
| `flow_demand` | Flow demand | NUMBER | 0 to 1 |
| `pool_cooling` | Pool cooling lineup | BOOLEAN | 0 to 1 |
| `shutdown_cooling` | Shutdown cooling lineup | BOOLEAN | 0 to 1 |

## Feedwater pump (motor and turbine driven)

Block entity `FeedwaterPumpBlockEntity`; CC peripheral `bwr_ plus the design id`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `running` | Running |  | 0 to 1 | BOOLEAN |
| `speed` | Speed | fraction | 0 to 1 | NUMBER |
| `speed_demand` | Speed demand | fraction | 0 to 1 | NUMBER |
| `achievable_speed` | Achievable speed | fraction | 0 to 1 | NUMBER |
| `flow_demand` | Flow demand | fraction | 0 to 1 | NUMBER |
| `flow` | Delivered flow | kg/s | 0 to 1500 | NUMBER |
| `rated_flow` | Rated flow | kg/s | 0 to 1500 | NUMBER |
| `differential_pressure` | Differential pressure | psi | 0 to 1500 | NUMBER |
| `developed_head` | Developed head | psi | 0 to 1500 | NUMBER |
| `above_shutoff_head` | Above shutoff head |  | 0 to 1 | BOOLEAN |
| `suction_shortfall` | Suction shortfall | kg/s | 0 to 1500 | NUMBER |
| `suction_buffer` | Suction buffer | kg | 0 to 1e5 | NUMBER |
| `drive_steam` | Drive steam | kg/s | 0 to 100 | NUMBER |
| `power_demand` | Electrical demand | W | 0 to 1e7 | NUMBER |
| `energy_fe` | Stored energy | FE | 0 to 1e6 | NUMBER |
| `energy_capacity_fe` | Energy capacity | FE | 0 to 1e6 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |
| `attached` | Attached |  | 0 to 1 | BOOLEAN |
| `turbine_driven` | Turbine driven |  | 0 to 1 | BOOLEAN |
| `oil_piped` | Lube oil piped to the main oil system (a Lube Oil Pipe on the supply or drain connection) |  | 0 to 1 | BOOLEAN |
| `oil_pressure` | Bearing oil pressure ("no signal" while the oil is not piped: the turbine's own console is not modelled) | psig | 0 to 30 | NUMBER |
| `oil_film` | Bearing oil film (same) | fraction | 0 to 1 | NUMBER |
| `oil_temp` | Oil temperature (same) | degC | 0 to 150 | NUMBER |
| `bearing_temp` | Bearing temperature (same) | degC | 0 to 600 | NUMBER |
| `bearing_damage` | Bearing damage (1 is seized) | fraction | 0 to 1 | NUMBER |
| `aux_oil_pump_running` | AC auxiliary oil pump delivering |  | 0 to 1 | BOOLEAN |
| `shaft_oil_pump_running` | Shaft-driven oil pump delivering (5 % of the rated flow or more) |  | 0 to 1 | BOOLEAN |
| `oil_return_filtered` | The oil drain returns through a filter housing |  | 0 to 1 | BOOLEAN |
| `oil_pressure_alarm` | Bearing oil pressure under 15 psig while the shaft turns |  | 0 to 1 | BOOLEAN |
| `bearing_alarm` | Bearing temperature over 100 C |  | 0 to 1 | BOOLEAN |
| `bearing_seized` | Bearings wiped, shaft seized |  | 0 to 1 | BOOLEAN |
| `lp_steam` | Low-pressure (hot reheat) admission steam | kg/s | 0 to 60 | NUMBER |
| `hp_steam` | Main steam admission | kg/s | 0 to 30 | NUMBER |
| `lp_steam_pressure` | Low-pressure admission line pressure ("no signal" with none piped) | psia | 0 to 200 | NUMBER |
| `exhaust_to_cascade` | Exhaust piped into the heater cascade or onto a condenser shell |  | 0 to 1 | BOOLEAN |
| `exhaust_not_taken` | Exhaust too cool for the heater it is piped to: sent on to the condenser |  | 0 to 1 | BOOLEAN |
| `exhaust_blocked` | Exhaust has nowhere to go: the turbine is held back |  | 0 to 1 | BOOLEAN |
| `exhaust_to_heater` | Exhaust into the heater cascade | kg/s | 0 to 60 | NUMBER |
| `exhaust_to_condenser` | Exhaust sent to the condenser by the cascade line | kg/s | 0 to 60 | NUMBER |
| `exhaust_heater_shell_temp` | Shell saturation temperature of the heater the exhaust is piped to ("no signal" with none) | degC | 0 to 300 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `run` | Start / stop | BOOLEAN | 0 to 1 |
| `speed` | Speed demand | NUMBER | 0 to 1 |
| `flow_demand` | Flow demand | NUMBER | 0 to 1 |

The oil, bearing, steam admission and exhaust readings are the turbine-driven pump's (TURBINE-DRIVEN-PUMPS.md); on a motor-driven pump they
read 0 or "no signal". None is a command: the oil pump's switch is on the auxiliary oil pump (below, *Turbine auxiliary skids*), the steam
and exhaust lines are worked by their valves. CC `getStatus()` carries the same as `oilPiped`, `oilPump` ("console", "none", "aux", "shaft",
"both"), `oilPressurePsig`, `oilFilm`, `oilTempC`, `bearingTempC`, `auxOilPumpRunning`, `shaftOilPumpRunning`, `oilSupplyPiped`,
`oilDrainPiped`, `oilReturnFiltered`, `oilPressureAlarm`, `bearingAlarm` (these only while the oil is piped), `bearingDamage`,
`bearingSeized`, `lpSteam`, `hpSteam`, `lpSteamPiped`, `hpSteamPiped`, `lpSteamPsia`, `exhaustToCascade` and, with a cascade line,
`exhaustTempC`, `exhaustKJPerKg`, `exhaustNotTaken`, `exhaustBlocked`, `exhaustToHeater`, `exhaustToCondenser`, `exhaustHeaterShellC`.

## Recirculation pump

Block entity `RecirculationPumpBlockEntity`; CC peripheral `bwr_recirculation_pump`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `speed_demand` | Speed demand | fraction | 0 to 1 | NUMBER |
| `speed` | Actual speed | fraction | 0 to 1 | NUMBER |
| `achievable_speed` | Achievable speed | fraction | 0 to 1 | NUMBER |
| `power_limited` | Power limited |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to 1e6 | NUMBER |
| `energy_capacity_fe` | Energy capacity | FE | 0 to 1e6 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |
| `attached` | Attached to reactor |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `speed` | Speed demand | NUMBER | 0 to 1 |

## Suppression pool

Block entity `SuppressionPoolBlockEntity`; CC peripheral `bwr_suppression_pool`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `formed` | Pool formed |  | 0 to 1 | BOOLEAN |
| `temperature` | Pool temperature | degC | 0 to 200 | NUMBER |
| `saturation_temperature` | Saturation temperature | degC | 0 to 200 | NUMBER |
| `subcooling` | Subcooling | degC | 0 to 100 | NUMBER |
| `condensation_effectiveness` | Condensation effectiveness | fraction | 0 to 1 | NUMBER |
| `uncondensed_steam` | Uncondensed steam | kg/s | 0 to 2500 | NUMBER |
| `boiling` | Boiling |  | 0 to 1 | BOOLEAN |
| `remaining_heat_capacity` | Remaining heat capacity | MJ | 0 to 1e6 | NUMBER |
| `mass` | Pool mass | kg | 0 to 1e7 | NUMBER |
| `level` | Pool level | fraction | 0 to 1 | NUMBER |
| `rhr_duty` | RHR duty demand | fraction | 0 to 1 | NUMBER |
| `rhr_duty_effective` | RHR duty effective | fraction | 0 to 1 | NUMBER |
| `discharging_valves` | Discharging relief valves | valves | 0 to 64 | NUMBER |
| `steam_in` | Steam inflow | kg/s | 0 to 2500 | NUMBER |
| `passive_cooling` | Passive cooling | MW | 0 to 100 | NUMBER |
| `spray_mode` | Spray mode |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `rhr_duty` | RHR duty demand | NUMBER | 0 to 1 |
| `drains_open` | Drain valves open | BOOLEAN | 0 to 1 |

## RHR heat exchanger

Block entity `RhrHeatExchangerBlockEntity`; CC peripheral `bwr_rhr_heat_exchanger`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `pool_connected` | Pool connected |  | 0 to 1 | BOOLEAN |
| `cold_water` | Cold side water | kg | 0 to 1e6 | NUMBER |
| `hot_water` | Hot side water | kg | 0 to 1e6 | NUMBER |
| `heat_rejected` | Heat rejected | MW | 0 to 500 | NUMBER |
| `hot_water_temp` | Hot side temperature | degC | 0 to 200 | NUMBER |
| `cold_water_temp` | Cold side temperature | degC | 0 to 200 | NUMBER |
| `primary_flow` | Primary flow | kg/s | 0 to 2000 | NUMBER |
| `secondary_flow` | Secondary flow | kg/s | 0 to 2000 | NUMBER |
| `primary_outlet_temp` | Primary outlet temperature | degC | 0 to 200 | NUMBER |
| `primary_inlet_temp` | Tube side inlet temperature | degC | 0 to 200 | NUMBER |
| `secondary_inlet_temp` | Shell side inlet temperature | degC | 0 to 200 | NUMBER |
| `secondary_outlet_temp` | Shell side outlet temperature | degC | 0 to 200 | NUMBER |
| `shell_outlet_backed_up` | Shell outlet backed up |  | 0 to 1 | BOOLEAN |

No commands (read only). "Primary" is the tube side (RHR water), "secondary" the shell side (cooling water).

## Water outlet chute

Block entity `WaterOutletChuteBlockEntity`; CC peripheral `bwr_water_outlet_chute`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `facing_water` | Facing open water |  | 0 to 1 | BOOLEAN |
| `enabled` | Chute open |  | 0 to 1 | BOOLEAN |
| `flow` | Discharge flow | kg/s | 0 to 60000 | NUMBER |
| `discharge_temp` | Discharge temperature | degC | 0 to 200 | NUMBER |
| `heat_to_river` | Heat returned to the river | MW | 0 to 500 | NUMBER |
| `returned` | Water returned | kg | 0 to 1e12 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `enabled` | Chute open | BOOLEAN | 0 to 1 |

## Condenser

Block entity `CondenserBlockEntity`; CC peripheral `bwr_condenser`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `ready` | Ready |  | 0 to 1 | BOOLEAN |
| `cold_water` | Cold water | kg | 0 to 1000000 | NUMBER |
| `hot_water` | Hot water | kg | 0 to 1000000 | NUMBER |
| `condensate` | Hotwell condensate | kg | 0 to 200000 | NUMBER |
| `steam` | Steam in condenser | kg | 0 to 1e6 | NUMBER |
| `hotwell_temp` | Hotwell temperature | degC | 0 to 150 | NUMBER |
| `makeup_space` | Hotwell makeup space | kg | 0 to 200000 | NUMBER |
| `steam_rate` | Steam inflow | kg/s | 0 to 2500 | NUMBER |
| `cooling_rate` | Cooling water flow | kg/s | 0 to 20000 | NUMBER |
| `heat_rejected` | Heat rejected | MW | 0 to 4000 | NUMBER |
| `cold_water_temp` | Cold water temperature | degC | 0 to 100 | NUMBER |
| `hot_water_temp` | Hot water temperature | degC | 0 to 100 | NUMBER |
| `backpressure` | Backpressure | psia | 0 to 30 | NUMBER |
| `vacuum` | Vacuum | inHg | 0 to 30 | NUMBER |

No commands (read only).

## Condensate storage tank

Block entity `CondensateStorageTankBlockEntity`; CC peripheral `bwr_condensate_tank`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `stored` | Stored water | kg | 0 to 1e7 | NUMBER |
| `capacity` | Capacity | kg | 0 to 1e7 | NUMBER |
| `level` | Level | fraction | 0 to 1 | NUMBER |
| `temperature` | Temperature | degC | 0 to 150 | NUMBER |
| `ready` | Ready |  | 0 to 1 | BOOLEAN |

No commands (read only).

## Cooling unit

Block entity `CoolingBlockEntity`; CC peripheral `bwr_ plus the design id`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `ready` | Ready |  | 0 to 1 | BOOLEAN |
| `speed_demand` | Speed demand | fraction | 0 to 1 | NUMBER |
| `speed` | Actual speed | fraction | 0 to 1 | NUMBER |
| `input` | Inlet water | kg | 0 to 1e6 | NUMBER |
| `output` | Outlet water | kg | 0 to 1e6 | NUMBER |
| `flow` | Water flow | kg/s | 0 to 20000 | NUMBER |
| `rated_flow` | Rated flow | kg/s | 0 to 20000 | NUMBER |
| `makeup` | Makeup rate | kg/s | 0 to 1000 | NUMBER |
| `heat_rejected` | Heat rejected | MW | 0 to 4000 | NUMBER |
| `energy_fe` | Stored energy | FE | 0 to 1e7 | NUMBER |
| `draw_fe_per_tick` | Electrical draw | FE/t | 0 to 1e5 | NUMBER |
| `inlet_temp` | Inlet temperature | degC | 0 to 100 | NUMBER |
| `outlet_temp` | Outlet temperature | degC | 0 to 100 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `speed` | Speed demand | NUMBER | 0 to 1 |

## Power module (HP turbine, LP turbine, generator)

Block entity `PowerModuleBlockEntity`; CC peripheral `bwr_hp_turbine / bwr_lp_turbine / bwr_generator`.

The signal layer lists a different set for each kind. A **generator** lists everything below except the turbine-only rows (`rotor_temp`,
`rotor_bow`, `wrecked`, `wreck`); a **turbine** (HP or LP) lists no winding, gear, grid or delivered-power signals and no `turning_gear`
order (`delivered_*`, `generated_*`, `buffer_delta_fe_tick`, `sample_ticks`, `window_ready_*`, `counter_saturated`, `on_line`,
`external_load_mw`, `electric_mw`, `turning_gear*`, `winding_*`, `stator_flow`, `h2_*`, `coolant_temp`). The CC peripheral still has them all.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `running` | Running |  | 0 to 1 | BOOLEAN |
| `rpm` | Shaft speed (rated 1,800 rpm; overspeed limit 1,980) | rpm | 0 to 4000 | NUMBER |
| `frequency_hz` | Electrical frequency: 60 x shaft rpm / 1,800 (60 Hz at rated speed); reads the shaft whether or not the breaker is closed | Hz | 0 to 100 | NUMBER |
| `speed_percent` | Rated shaft speed | % | 0 to 300 | NUMBER |
| `overspeed` | Shaft overspeed | | 0 to 1 | BOOLEAN |
| `kinetic_energy_mj` | Module rotor energy | MJ | 0 to 1000000 | NUMBER |
| `shaft_loss_mw` | Train mechanical losses | MW | 0 to 100000 | NUMBER |
| `damage` | Shaft damage | fraction | 0 to 1 | NUMBER |
| `failed` | Generator failed | | 0 to 1 | BOOLEAN |
| `on_line` | Generator on line: a bound Grid Tie's breaker is closed and the generator has not failed (the GridSource `online()`) | | 0 to 1 | BOOLEAN |
| `external_load_mw` | Load an add-on consumer reports through the GridSource capability; 0 unless one reported in the last 4 ticks | MW | 0 to 1000000 | NUMBER |
| `flow` | Steam flow | kg/s | 0 to 2500 | NUMBER |
| `shaft_mw` | Shaft power | MW | 0 to 1500 | NUMBER |
| `electric_mw` | Electrical output; negative (minus the reverse power) while the generator motors on the grid | MW | -1500 to 1500 | NUMBER |
| `train_mw` | Train power | MW | 0 to 1500 | NUMBER |
| `inlet_pressure` | Inlet pressure | psia | 0 to 1200 | NUMBER |
| `outlet_pressure` | Outlet pressure | psia | 0 to 1200 | NUMBER |
| `inlet_temp` | Inlet temperature | degC | 0 to 350 | NUMBER |
| `outlet_temp` | Outlet temperature | degC | 0 to 350 | NUMBER |
| `water` | Water stored | kg | 0 to 20000 | NUMBER |
| `stored_fe` | Stored energy | FE | 0 to 2000000000 | NUMBER |
| `delivered_mw_now` | Delivered last completed tick | MW | nonnegative | NUMBER |
| `delivered_mw_1s` | Delivered over 20 ticks | MW | nonnegative | NUMBER |
| `delivered_mw_1min` | Delivered over 1200 ticks | MW | nonnegative | NUMBER |
| `delivered_mwh` | Lifetime delivered energy | MWh | nonnegative | NUMBER |
| `generated_mw_1s` | Generated over 20 ticks | MW | nonnegative | NUMBER |
| `generated_fe_tick` | Generated last completed tick | FE/t | nonnegative | NUMBER |
| `delivered_fe_tick` | Delivered last completed tick | FE/t | nonnegative | NUMBER |
| `buffer_delta_fe_tick` | Storage change last completed tick | FE/t | signed | NUMBER |
| `sample_ticks` | Completed samples since load | ticks | 0 to 1200 | NUMBER |
| `window_ready_1s` | One-second history ready | | 0 to 1 | BOOLEAN |
| `window_ready_1min` | One-minute history ready | | 0 to 1 | BOOLEAN |
| `counter_saturated` | Lifetime counter saturated | | 0 to 1 | BOOLEAN |
| `status` | Status |  | text | TEXT |
| `aux_governed` | Auxiliaries govern this train |  | 0 to 1 | BOOLEAN |
| `oil_pressure` | Lube oil pressure | psig | 0 to 40 | NUMBER |
| `oil_temp` | Lube oil temperature | degC | 0 to 120 | NUMBER |
| `oil_level` | Lube oil level | fraction | 0 to 1 | NUMBER |
| `oil_film` | Bearing oil film | fraction | 0 to 1 | NUMBER |
| `bearing_temp` | Bearing temperature | degC | 0 to 200 | NUMBER |
| `vibration` | Shaft vibration | mm/s | 0 to 30 | NUMBER |
| `rotor_temp` | Rotor temperature (turbine sections) | degC | 0 to 400 | NUMBER |
| `rotor_bow` | Rotor bow (turbine sections) | fraction | 0 to 1 | NUMBER |
| `turning_gear` | Turning gear engaged (generator) |  | 0 to 1 | BOOLEAN |
| `turning_gear_rolling` | Turning gear rolling the shaft (generator) |  | 0 to 1 | BOOLEAN |
| `winding_temp` | Generator winding temperature | degC | 0 to 250 | NUMBER |
| `stator_flow` | Stator water flow | fraction | 0 to 1 | NUMBER |
| `h2_pressure` | Hydrogen pressure | psig | 0 to 40 | NUMBER |
| `coolant_temp` | Generator coolant temperature | degC | 0 to 150 | NUMBER |
| `oil_pressure_alarm`, `oil_level_alarm`, `oil_temp_alarm`, `bearing_alarm` | Oil system alarms |  | 0 to 1 | BOOLEAN |
| `vibration_alarm`, `winding_alarm`, `h2_alarm` | Vibration, winding and hydrogen alarms |  | 0 to 1 | BOOLEAN |
| `oil_fed` | Lube oil reaches this section's bearings (the integral header, or its piped supply and drain) |  | 0 to 1 | BOOLEAN |
| `oil_supply_piped`, `oil_drain_piped` | On a piped train (TURBINE-AUX.md, Piping): this section's supply run joins a pump discharge; its drain run joins a tank return (no signal where nothing is piped) |  | 0 to 1 | BOOLEAN |
| `oil_filter_life` | Oil filter cartridge life left (no signal without a housing on the tank) | fraction | 0 to 1 | NUMBER |
| `oil_filter_dp` | Oil filter pressure drop (no signal without a housing) | psi | 0 to 25 | NUMBER |
| `oil_filter_bypass`, `oil_filter_alarm` | Oil goes round the filter (slot empty or cartridge full); a cartridge change is due (no signal without a housing) |  | 0 to 1 | BOOLEAN |
| `oil_flow` | Bearing oil flow: the oil delivered to this section over what its speed needs (1.0 is just enough; the AC pump alone at rated speed is 0.70; TURBINE-AUX.md, Bearing oil flow) | fraction | 0 to 1.5 | NUMBER |
| `oil_flow_good` | Bearing oil flow 100 % or more |  | 0 to 1 | BOOLEAN |
| `oil_flow_low_alarm`, `oil_flow_very_low_alarm` | Bearing oil flow under 90 % / 70 % or under, while the shaft turns (readings like `oil_pressure_alarm`; nothing trips) |  | 0 to 1 | BOOLEAN |
| `oil_flow_restricted` | The filter housings on the tank's return line hold the circulating flow back (a fine cartridge passes only 0.3 of a train's rated flow; no signal without a tank) |  | 0 to 1 | BOOLEAN |
| `oil_cleanliness` | Lube oil cleanliness, worst tank (a particulate index; 0.2 is the oil the plant has always run; dirtier oil wears, shakes and degrades; no signal without a tank) | fraction | 0 to 1 | NUMBER |
| `fire` | Turbine fire (TURBINE-MAINTENANCE.md) |  | 0 to 1 | BOOLEAN |
| `fire_fuel` | Fire fuel left (oil L, hydrogen kg) |  | 0 to 20000 | NUMBER |
| `wrecked` | Casing wrecked (burst or shaft out) |  | 0 to 1 | BOOLEAN |
| `wreck` | Wreck: 0 sound, 1 holed, 2 burst, 3 shaft out |  | 0 to 3 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `turning_gear` | Turning gear on / off (generator; refused above 10 rpm) | BOOLEAN | 0 to 1 |

The turbine auxiliaries (TURBINE-AUX.md) read "no signal" on a train that does not have the system, and on the section kinds that have
no such part (a winding on a turbine, a rotor bow on the generator). The alarms are readings; nothing operates on them.

Shaft additions in `getStatus()` are `speedPercent`, `overspeed`,
`kineticEnergyMJ`, `shaftLossMW`, `damage`, and `failed`. Kinetic energy belongs
to this module; sum modules once for total rotor energy. Loss power is the shared
train's last-step mechanical/coupling loss, so do not sum it across modules.
Overspeed above 110% accumulates damage; neither signal operates a valve or trips
a breaker. At damage 1 a generator produces no new FE; stored FE remains usable.
The calibration is documented in `GRID-TIE-SPEC.md` §4.3.

Delivery counts actual terminal extraction, including generator push, exactly once.
Simulation and rejected transfers count zero. These rates use completed ticks,
include idle zeros, and restart at load; lifetime delivery and damage survive normal
item drops. A new placement has a new world UUID. Cached capabilities reconnect to
the same saved machine but cannot extract from its replacement. Generated energy
minus delivered energy equals buffer change, including fractional FE precision.
Buffer discharge can exceed current generation; delivered MW is not rating-capped.

## Turbine auxiliary skids (Main Oil Tank, Shaft-Driven Main Oil Pump, Generator Cooling Skid)

Block entity `TurbineAuxBlockEntity`; CC peripherals `bwr_main_oil_tank`, `bwr_shaft_oil_pump`, `bwr_generator_cooling_skid`. Each kind
has its own list. The train steps a skid; none has a ticker.

Main Oil Tank: `attached` (bolted on a train), `discharge_piped` (its discharge port has a run that reaches a section's supply), `ac_pump`, `dc_pump` (switches), `ac_running`, `dc_running`, `oil_level` (fraction), `oil_litres` (L),
`oil_temp` (degC), `oil_pressure` (psig), `oil_film`, `cooler_duty` (kW), `cold_water`, `hot_water` (kg), `ac_fe`, `dc_fe` (FE),
`filter_housing` (an Oil Filter Housing is bolted on it), `filter_life` (fraction), `filter_dp` (psi), `filter_bypass` (the last three "no signal" without a housing),
`oil_cleanliness` (fraction), `flow_limited` (the housings hold the pumps back), `filter_flow_limit` (the flow they pass, of a train's rated flow; no signal when nothing limits it),
and for the train it serves `oil_flow`, `oil_flow_good`, `oil_flow_low_alarm`, `oil_flow_very_low_alarm` (no signal when it is not on a lube-governed train);
commands `ac_pump`, `dc_pump` (BOOLEAN). Shaft-Driven Main Oil Pump: `attached`, `suction_piped`, `discharge_piped`, `delivery` (fraction); no commands. Oil Filter Housing (CC `bwr_oil_filter`, read-only, no commands):
`attached` (serves a Main Oil Tank, bolted on or in-line), `selected_side` (the transfer valve: 0 side A, 1 side B; also a LEVEL command 0 or 1),
`a_cartridge`, `a_life`, `a_dp`, `a_change_due` and `b_cartridge`, `b_life`, `b_dp`, `b_change_due` (each side), and, for the side in service,
`cartridge`, `filter_life` (fraction), `filter_dp` (psi), `filter_bypass`, `change_due`, and the cartridge grade: `grade` (0 coarse, 1 standard, 2 fine; the side in service),
`a_grade`, `b_grade` (no signal with no cartridge), `flow_capacity` (the flow the cartridge in service passes, of a train's rated flow; no signal when it does not limit),
and the flow of the train its tank serves: `oil_flow`, `oil_flow_low_alarm`, `oil_flow_very_low_alarm`. Lube Oil Conditioner (CC `bwr_lube_oil_conditioner`):
`attached`, `on` (switch, and a BOOLEAN command), `running`, `fe`, `degradation_factor` (1 stopped, 0.30 running). Tank: `conditioner` (one serves it),
`conditioner_running` (no signal without one). Power modules: `oil_conditioner_running` (no signal without one). Feed Pump Turbine
Auxiliary Oil Pump (CC `bwr_rft_aux_oil_pump`: `getStatus()` with `attached`, `on`, `running`, `supplyFE`, `suction`, `dischargePiped`; `start()`, `stop()`, `setRunning(bool)`):
`attached` (its suction is piped to a Main Oil Tank's suction outlet), `on` (switch, and a BOOLEAN command), `running` (on, fed, oil at its suction, a turbine on its discharge), `fe`, `suction` (0 to 1). Generator
Cooling Skid: `attached`, `stator_pumps` (switch), `stator_running`, `stator_flow`, `h2_pressure` (psig), `h2_kg` (kg), `coolant_temp`,
`winding_temp` (degC), `cooler_duty` (kW), `cold_water`, `hot_water` (kg), `supply_fe` (FE); command `stator_pumps` (BOOLEAN).

## Grid tie

Peripheral `bwr_grid_tie`. All rates use completed ticks.

| Signal | CC status key | Units / kind |
| --- | --- | --- |
| `demand_mode` | `demandMode` | NUMBER |
| `fixed_mw` | `fixedMW` | MW |
| `remote_mw` | `remoteMW` | MW |
| `demand_mw` | `demandMW` | MW |
| `demand_mw_1s` | `demandMW1s` | MW |
| `curve_min_mw` | `curveMinMW` | MW |
| `curve_max_mw` | `curveMaxMW` | MW |
| `curve_period_ticks` | `curvePeriodTicks` | ticks |
| `curve_phase_ticks` | `curvePhaseTicks` | ticks |
| `maximum_mw` | `maximumMW` | MW |
| `delivered_mw_now` | `deliveredMWNow` | MW |
| `delivered_mw_1s` | `deliveredMW1s` | MW |
| `delivered_mw_1min` | `deliveredMW1min` | MW |
| `delivered_mwh` | `deliveredMWh` | MWh |
| `grid_shortfall_mw` | `gridShortfallMW` | MW |
| `observed_base_mw` | `observedBaseMW` | MW |
| `requested_total_mw` | `requestedTotalMW` | MW |
| `mw_error` | `mwError` | MW |
| `aggregate_valid` | `aggregateValid` | BOOLEAN |
| `selected_meter_count` | `selectedMeterCount` | NUMBER |
| `valid_meter_count` | `validMeterCount` | NUMBER |
| `breaker_closed` | `breakerClosed` | BOOLEAN |
| `export_enabled` | `exportEnabled` | BOOLEAN |
| `binding_valid` | `bindingValid` | BOOLEAN |
| `bound_generator` | `boundGenerator` | TEXT |
| `rpm` | `rpm` | rpm |
| `shaft_frequency_hz` | `shaftFrequencyHz` | Hz |
| `frequency_hz` | `frequencyHz` | Hz |
| `external_load_mw` | `externalLoadMW` | MW |
| `islanded` | `islanded` | BOOLEAN |
| `slip_hz` | `slipHz` | Hz |
| `phase_degrees` | `phaseDegrees` | degrees |
| `sync_valid` | `syncValid` | BOOLEAN |
| `within_sync_window` | `withinSyncWindow` | BOOLEAN |
| `last_close_angle_degrees` | `lastCloseAngleDegrees` | degrees |
| `last_close_slip_hz` | `lastCloseSlipHz` | Hz |
| `last_close_fault` | `lastCloseFault` | BOOLEAN |
| `status` | `status` | TEXT |
| `sample_ticks` | `sampleTicks` | ticks |
| `window_ready_1s` | `windowReady1s` | BOOLEAN |
| `window_ready_1min` | `windowReady1min` | BOOLEAN |
| `counter_saturated` | `counterSaturated` | BOOLEAN |

## FE meter

Peripheral `bwr_fe_meter`. All rates use completed ticks.

| Signal | CC status key | Units / kind |
| --- | --- | --- |
| `mw_now` | `mwNow` | MW |
| `mw_1s` | `mw1s` | MW |
| `mw_1min` | `mw1min` | MW |
| `fe_per_tick_now` | `fePerTickNow` | FE/t |
| `fe_per_tick_1s` | `fePerTick1s` | FE/t |
| `fe_per_tick_1min` | `fePerTick1min` | FE/t |
| `mwh` | `mwh` | MWh |
| `label` | `label` | TEXT |
| `display_units` | `displayUnits` | TEXT |
| `direction` | `direction` | TEXT |
| `sample_ticks` | `sampleTicks` | ticks |
| `window_ready_1s` | `windowReady1s` | BOOLEAN |
| `window_ready_1min` | `windowReady1min` | BOOLEAN |
| `counter_saturated` | `counterSaturated` | BOOLEAN |

Frequency and the breaker for player-built interlocks. The frequency of the bound generator is `frequency_hz` (Hz = 60 x
rpm / 1,800; `shaft_frequency_hz` is the same figure; the generator's own `frequency_hz` is on the Power module list), so a
gauge or the Interlock Relay can read it. `trip_breaker` is the actuator that opens the breaker: wire a relay's output to
it ("frequency below 57.5 Hz for 10 s: trip the breaker"). The mod never trips the breaker on its own. While an add-on
consumer reports its load through the `bwr:grid_source` capability (docs/GRID-SOURCE-API.md) `islanded` reads 1, the
tie's `demand_mw` reads 0 and `status` reads `external_load`: the reported load replaces the tie's demand.

Tie numeric commands: `demand_mode` (0 fixed, 1 daily, 2 remote), `fixed_mw`,
`remote_mw`, `curve_min_mw`, `curve_max_mw`, `curve_period_ticks` (20–1728000).
Pulse commands: `reset_curve`, `close_breaker`, `trip_breaker`. Finite pulse values
0–1 are accepted; values >=0.5 issue the action. Close is never gated on sync angle
or slip. Meter commands: `direction` (0 down, 1 up, 2 north, 3 south, 4 west,
5 east) and `display_units` (0 MW, 1 FE/t). Invalid values reject atomically.

CC methods: tie `getStatus`, `setDemandMode`, `setFixedDemandMW`,
`setRemoteDemandMW`, `setDailyCurve(min,max,periodTicks)`, `resetCurve`,
`closeBreaker`, `tripBreaker`, `bindGenerator(x,y,z)`, `clearGenerator`,
`setMeters({{x=...,y=...,z=...},...})`, `getMeters`. Meter `getStatus`,
`setLabel` (<=64 characters), `setDisplayUnits("MW"|"FE/t")`,
`setDirection("north"|"south"|"east"|"west"|"up"|"down")`.

Selected readings have keys `meter.<uuid>.label`, `.valid`, `.mw_1s`, `.mwh`.
A warming, unloaded or replaced endpoint makes numeric aggregates unavailable,
not zero. `aggregate_valid` requires the generator, tie and all selected meters to
have 20 completed ticks ending at the same game tick. Empty selection explicitly
means zero observed base load. Select disjoint base feeders only; do not select
an export meter or serial copies. MW error is observed base plus requested export
minus generated power; it does not know unmet demand inside foreign machines.

Linker gestures (also work without CC): sneak-right-click the generator, then
right-click the open tie to bind it; sneak-right-click a meter, then right-click
the tie to toggle its selection. Selection uses the existing configured panel
link range, same-dimension loaded endpoints and world-edit permissions. Normal
panel linking is unchanged. See [grid wiring](docs/grid-wiring.md) for a setup.

## Rod worth minimizer

Block entity `RodWorthMinimizerBlockEntity` (ROD-WORTH-MINIMIZER.md); CC peripheral `bwr_rod_worth_minimizer`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `enabled` | Rod worth minimizer on |  | 0 to 1 | BOOLEAN |
| `bypassed` | Rod worth minimizer bypassed |  | 0 to 1 | BOOLEAN |
| `enforcing` | Enforcing the rod sequence |  | 0 to 1 | BOOLEAN |
| `rod_block` | Rod block |  | 0 to 1 | BOOLEAN |
| `message` | Rod block reason |  |  | TEXT |
| `power` | Neutron power seen | % rated | 0 to 125 | NUMBER |
| `low_power_setpoint` | Low power setpoint | % rated | 1 to 30 | NUMBER |
| `refusals` | Withdrawals refused | count | 0 to 1000 | NUMBER |

Commands: `enabled` (BOOLEAN), `bypass` (BOOLEAN, the keylock), `low_power_setpoint` (NUMBER, 1 to 30 % of rated).

## Area radiation monitor

Block entity `AreaRadiationMonitorBlockEntity`; CC peripheral `bwr_radiation_monitor`. Dose rates are in **mSv/h**
(quantity DOSE_RATE); how the plant's hazard model becomes mSv/h is in [RADIATION.md](RADIATION.md). The reading is at most
5 ticks old; the booleans carry a 10 % hysteresis (they drop out below 90 % of their setpoint).

| Signal key | CC status key | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `dose_rate` | `doseRate` | mSv/h | 0 to 1000 | NUMBER |
| `high_radiation` | `highRadiation` | | | BOOLEAN, at or above the alarm setpoint |
| `radiation_alert` | `alert` | | | BOOLEAN, at or above the alert setpoint (a tenth of the alarm) |
| `alarm_setpoint` | `alarmSetpoint` | mSv/h | 0 to 1000 | NUMBER |
| `alert_setpoint` | `alertSetpoint` | mSv/h | 0 to 1000 | NUMBER |

Command: `alarm_setpoint` (0.001 to 1,000,000 mSv/h), the writable half of the signal of the same key. CC methods:
`getDoseRate`, `isHighRadiation`, `isAlert`, `getAlarmSetpoint`, `getAlertSetpoint`, `setAlarmSetpoint(mSvPerHour)` and
`getStatus` (which also splits the dose rate into `airborne`, `deposited`, `release`, `core` and `other`).

## Feedwater heaters and the moisture separator reheater

Block entities `FeedwaterHeaterBlockEntity` (block ids `lp_feedwater_heater`, `hp_feedwater_heater`) and `MoistureSeparatorReheaterBlockEntity`
(`moisture_separator_reheater`); CC peripherals `bwr_lp_feedwater_heater`, `bwr_hp_feedwater_heater` and `bwr_moisture_separator_reheater`. Any
cell of a machine resolves to its controller. The one command is `in_service`, taking the machine in or out of service (extraction steam isolated and
feedwater bypassed; the MSR's steam goes round it); nothing takes a machine out for you ([FEEDWATER-HEATING.md](FEEDWATER-HEATING.md)). Readings are 0
for a heater that has no stage on a reactor's feedwater path (not piped to a reactor, or a surplus heater).

Feedwater heater (LP or HP):

| Signal key | CC status key | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `inlet_temperature` | `inletTemperatureC` | degC | 0 to 250 | NUMBER, feedwater in |
| `outlet_temperature` | `outletTemperatureC` | degC | 0 to 250 | NUMBER, feedwater out |
| `ttd` | `terminalTemperatureDifferenceC` | degC | 0 to 50 | NUMBER, shell saturation minus feedwater out |
| `dca` | `drainCoolerApproachC` | degC | 0 to 50 | NUMBER, drain out minus feedwater in |
| `shell_pressure` | `shellPressurePsia` | psia | 0 to 400 | NUMBER, follows turbine load |
| `shell_level` | `level` | fraction | 0 to 1 | NUMBER, 0.5 is the normal band, 1 a drain with nowhere to go |
| `extraction_flow` | `extractionSteamKgPerS` | kg/s | 0 to 300 | NUMBER, steam drawn from the turbine |
| `steam_supply` | `steamSupply` | fraction | 0 to 1 | NUMBER, share of the steam it asked for that it got |
| `drain_flow` | `drainKgPerS` | kg/s | 0 to 1000 | NUMBER, cascade out: what came in plus the heater's own extraction steam |
| `drain_enthalpy`, `drain_temperature` | `drainEnthalpyKJPerKg`, `drainTemperatureC` | kJ/kg, degC | 0 to 1500, 0 to 300 | NUMBER, energy of the cascade leaving |
| `drain_in_flow`, `drain_in_enthalpy` | `drainInKgPerS`, `drainInEnthalpyKJPerKg` | kg/s, kJ/kg | 0 to 1000, 0 to 1500 | NUMBER, cascade coming in (heater above and MSR) |
| | `drainFromMsrKgPerS`, `drainInTemperatureC`, `stage`, `drainTo`, `lostDrainKg` | | | CC only: the part from the MSR, the stage name ("HP heater 1" is the hottest), the readout line, mass that had nowhere to go |
| `valve_opening` | `valveOpening` | fraction | 0 to 1 | NUMBER, the steam valve in the cascade line out (1 with none; the narrowest if several) |
| `valve_passed_flow`, `valve_bypass_flow` | `valvePassedKgPerS`, `valveBypassKgPerS` | kg/s | 0 to 1000 | NUMBER, the cascade the valve passed on, and the part it held back and sent straight to the condenser. CC also `valveBypassLostKg` (held-back mass with no condenser to go to) |
| `in_service` | `inService` | | | BOOLEAN; command `in_service` (TOGGLE), CC `setInService(on)` |
| `water_piped`, `steam_piped`, `drain_piped` | `waterPiped`, `steamPiped`, `drainPiped` | | | BOOLEAN, which flanges reach something useful |

Moisture separator reheater:

| Signal key | CC status key | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `inlet_quality`, `outlet_quality` | `inletQualityPercent`, `outletQualityPercent` | % | 0 to 100 | NUMBER, steam quality in and out |
| `inlet_temperature`, `outlet_temperature` | `inletTemperatureC`, `outletTemperatureC` | degC | 0 to 350 | NUMBER |
| `reheat_steam_flow` | `heatingSteamKgPerS` | kg/s | 0 to 200 | NUMBER |
| `separated_flow` | `waterRemovedKgPerS` | kg/s | 0 to 400 | NUMBER |
| `reheat_power` | `reheatMW` | MW | 0 to 500 | NUMBER |
| `in_service` | `inService` | | | BOOLEAN; command `in_service` (TOGGLE), CC `setInService(on)` |
| `separator_outlet_enthalpy` | `separatorOutletEnthalpyKJPerKg` (flow: `separatorOutletKgPerS`, same as `waterRemovedKgPerS`) | kJ/kg | 0 to 1500 | NUMBER |
| `valve_opening` | `valveOpening` | fraction | 0 to 1 | NUMBER, the narrower steam valve opening in the two outlet lines (1 with none) |
| `valve_passed_flow`, `valve_bypass_flow` | `valvePassedKgPerS`, `valveBypassKgPerS` | kg/s | 0 to 1000 | NUMBER, outlets passed on by the valves, and held back and sent to the condenser. CC also `valveBypassLostKg` |
| `reheater_outlet_flow`, `reheater_outlet_pressure`, `reheater_outlet_enthalpy` | `reheaterOutletKgPerS`, `reheaterOutletPressurePsia`, `reheaterOutletEnthalpyKJPerKg` | kg/s, psia, kJ/kg | 0 to 200, 0 to 1500, 0 to 1500 | NUMBER, the heating steam after the reheater |
| `heating_steam_piped`, `live_steam`, `drain_piped` | `heatingSteamPiped`, `liveSteam`, `drainPiped` | | | BOOLEAN; `drain_piped`: an outlet reaches a heater or a condenser. CC also `reheaterOutletPiped`, `drainTo`, `lostDrainKg` |

## RWCU stainless steel nanofilter

Block entity `RwcuDeminBlockEntity` (block id `rwcu_filter_demineralizer`); CC peripheral `bwr_rwcu_filter_demineralizer`. Read only: the
pump (its own section, below) starts the water and a player changes the element ([RWCU.md](RWCU.md)). Flow and temperature read 0 when no water is moving.

| Signal key | CC status key | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `element_used` | `elementUsed` (fraction) | % | 0 to 100 | NUMBER |
| `crud_held` | `crudLoadG` | g | 0 to 200 | NUMBER |
| `ions_held` | `ionicLoadG` | g | 0 to 100 | NUMBER |
| `pressure_drop` | `pressureDropPsid` (rated flow) | psi | 0 to 150 | NUMBER, at the flow now |
| `flow` | | kg/s | 0 to 100 | NUMBER |
| `water_temperature` | | degC | 0 to 350 | NUMBER |
| `activity` | `activityBq` | Bq | 0 to 1e15 | NUMBER |
| `gamma_power` | `gammaWatts` | W | 0 to 100 | NUMBER |
| `element_present` | `elementPresent` | | | BOOLEAN |
| `spent` | | | | BOOLEAN, an element that is full |
| `filtering` | `flowing` | | | BOOLEAN, the pump is moving water through it |

## Radwaste machines

Block entities `CollectorTankBlockEntity`, `FilterSkidBlockEntity`, `SampleTankBlockEntity`, `SpentResinTankBlockEntity`, `HicStationBlockEntity`, `DrumCompactorBlockEntity`
(block ids `radwaste_collector_tank`, `radwaste_filter_demineralizer`, `radwaste_sample_tank`, `spent_resin_tank`, `hic_dewatering_station`, `waste_drum_compactor`; any block of a machine answers for it);
CC peripherals `bwr_radwaste_collector_tank`, `bwr_radwaste_filter_demineralizer`, `bwr_radwaste_sample_tank`, `bwr_spent_resin_tank`, `bwr_hic_dewatering_station`, `bwr_waste_drum_compactor`
([docs/A65-RADWASTE-DESIGN.md](docs/A65-RADWASTE-DESIGN.md)). The toggles are the screens' buttons; nothing starts by itself.

| Machine | Signal key | Unit | Kind |
| --- | --- | --- | --- |
| collector tank | `water`, `activity`, `concentration`, `limit_fraction`, `conductivity` | kg, Bq, Bq/kg, x, uS/cm | NUMBER |
| filter skid | `running`, `cartridge_fitted` | | BOOLEAN |
| filter skid | `flow`, `resin_charges`, `resin_used`, `resin_activity`, `cartridge_activity`, `energy_fe` | kg/s, -, %, Bq, Bq, FE | NUMBER |
| filter skid | `run`, `sluice` | | TOGGLE commands (`sluice` is a pulse; CC `setRunning(bool)`, `sluice()`) |
| sample tank | `recycling`, `discharging`, `sampled`, `sample_stale` | | BOOLEAN |
| sample tank | `water`, `sample_concentration`, `sample_limit_fraction`, `released_bq`, `released_kg`, `over_limit_batches`, `over_limit_bq` | kg, Bq/kg, x, Bq, kg, -, Bq | NUMBER |
| sample tank | `sample`, `recycle`, `discharge` | | TOGGLE commands (CC `takeSample()`, `setRecycling(bool)`, `setDischarging(bool)`) |
| spent resin tank | `resin`, `activity`, `gamma_power` | L, Bq, W | NUMBER |
| HIC station | `container_present`, `filling`, `dewatering`, `dewatered` | | BOOLEAN |
| HIC station | `resin`, `free_water`, `activity` | L, kg, Bq | NUMBER |
| HIC station | `fill`, `dewater` | | TOGGLE commands (CC `fill()`, `dewater()`, `stop()`) |
| compactor | `running`, `drum_present` | | BOOLEAN |
| compactor | `packs`, `activity`, `energy_fe` | -, Bq, FE | NUMBER |
| compactor | `run` | | TOGGLE command (CC `setRunning(bool)`) |

A placed waste drum or HIC has the CC peripheral `bwr_waste_container` (`getStatus()`: `activityBq`, `gammaWatts`, `litres`, `packs`, `dewatered`, `fillTick`, `byNuclideBq`); it has no signals.

The CC `getStatus()` of each also gives the activity by nuclide (`byNuclideBq`), the release ledger (`releasedBq`, `releasedKg`, `releaseBatches`, `overLimitBatches`, `overLimitBq`, `worstLimitFraction`) and the sample (`sampleBqPerKg`, `sampleLimitFraction`, `sampleConductivityUsPerCm`).

## New fuel elevator

Block entity `NewFuelElevatorBlockEntity`; CC peripheral `bwr_new_fuel_elevator` ([SPENT-FUEL-POOL.md](SPENT-FUEL-POOL.md#the-new-fuel-elevator)). Loading is items (the hatch); the one command is the
player's or the program's own.

| Signal key | CC status key | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `linked` | `linked` | | | BOOLEAN, on the rim of a formed pool |
| `busy` | | | | BOOLEAN, the carriage is on a trip |
| `assembly_at_hatch` | `landing` | | | BOOLEAN, a raised assembly waits for someone to take it |
| `water_ok` | | | | BOOLEAN, 1.5 m or more over an assembly's handle at the transfer height |
| `waiting` | `queued` | | 0 to 5 | NUMBER, assemblies in the hatch and the one on its way down |
| `free_cells` | `freeCells` | | 0 to 192 | NUMBER |
| `water_over_handle` | `waterOverTransferM` | m | 0 to 12 | NUMBER |
| `trip_progress` | `progress` | fraction | 0 to 1 | NUMBER |

Command: `raise` (a pulse): bring the assembly that has cooled longest up to the hatch, the same as the screen's RAISE COOLEST and `raise()`.

## Containment controller

Block entity `ContainmentControllerBlockEntity`; CC peripheral `bwr_containment`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `sealed` | Room sealed |  | 0 to 1 | BOOLEAN |
| `free_volume` | Free volume | m3 | 0 to 1e6 | NUMBER |
| `failure_pressure` | Failure pressure | psig | 0 to 300 | NUMBER |
| `isolated` | Steam and water isolated |  | 0 to 1 | BOOLEAN |
| `openings` | Openings | openings | 0 to 256 | NUMBER |
| `bypass_flow` | Bypass flow | fraction | 0 to 1 | NUMBER |
| `h2_percent` | Hydrogen | % | 0 to 100 | NUMBER |
| `o2_percent` | Oxygen | % | 0 to 25 | NUMBER |
| `pressure` | Containment pressure | psig | -5 to 150 | NUMBER |
| `steam_percent` | Steam | % | 0 to 100 | NUMBER |
| `gas_temperature` | Gas temperature | degC | 0 to 400 | NUMBER |
| `drywell_pressure` | Drywell pressure | psig | -5 to 150 | NUMBER |
| `wetwell_pressure` | Wetwell pressure | psig | -5 to 150 | NUMBER |
| `pressure_nodes` | Pressure nodes | nodes | 0 to 2 | NUMBER |
| `spray_flow` | Containment spray | kg/s | 0 to 2500 | NUMBER |
| `drywell_spray_flow` | Drywell spray flow | kg/s | 0 to 2500 | NUMBER |
| `wetwell_spray_flow` | Wetwell spray flow | kg/s | 0 to 2500 | NUMBER |
| `spray_mode` | Sprays in use | | | TEXT: `off`, `drywell`, `wetwell` or `both` |

`spray_flow` is the total; `drywell_spray_flow` and `wetwell_spray_flow` split it by header, and `spray_mode` says which sprays are
in use (the controller screen shows the same as one "Sprays: drywell / wetwell" line). Drywell and wetwell pressures are separate. Downcomers carry drywell steam
through the suppression pool and noncondensables into wetwell airspace; passive
vacuum breakers carry gas back when wetwell pressure exceeds drywell pressure.

No commands (read only).

## Containment spray header

Block entity `ContainmentSprayHeaderBlockEntity`; CC peripheral `bwr_containment_spray_header`.
The CC `getStatus()` table reports `waterKg`, `waterTemperatureC`, `flowKgPerS`, and `capacityKg`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `water` | Spray header water | kg | 0 to 1000 | NUMBER |
| `water_temperature` | Spray water temperature | degC | 0 to 300 | NUMBER |
| `flow` | Spray flow | kg/s | 0 to 500 | NUMBER |

The header meters its inventory once per containment tick. Its inlet accepts water from a pump line. No commands (read only).

## Containment penetration

Block entity `ContainmentPenetrationBlockEntity`; CC peripheral `bwr_containment_penetration`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `position` | Isolation valve position | fraction open | 0 to 1 | NUMBER |
| `isolated` | Isolated |  | 0 to 1 | BOOLEAN |
| `demand_open` | Demanded open |  | 0 to 1 | BOOLEAN |
| `ruptured` | Ruptured |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to 1e5 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |
| `service` | Service |  | text | TEXT |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `open` | Open / close | BOOLEAN | 0 to 1 |

## Containment vault door

Block entity `ContainmentVaultDoorBlockEntity`; CC peripheral `bwr_containment_vault_door`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `open_fraction` | Door opening | fraction open | 0 to 1 | NUMBER |
| `sealed` | Sealed |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to 1e6 | NUMBER |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |
| `state` | State |  | text | TEXT |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `open` | Open / close | BOOLEAN | 0 to 1 |

## Containment airlock

Block entity `ContainmentAirlockBlockEntity`; CC peripheral `bwr_containment_airlock`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `inner_open` | Inner door open |  | 0 to 1 | BOOLEAN |
| `outer_open` | Outer door open |  | 0 to 1 | BOOLEAN |
| `forced_override` | Interlock override |  | 0 to 1 | BOOLEAN |
| `sealed` | Sealed |  | 0 to 1 | BOOLEAN |
| `damaged` | Damaged |  | 0 to 1 | BOOLEAN |
| `computer_controlled` | Computer controlled |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `inner` | Inner door open / close | BOOLEAN | 0 to 1 |
| `outer` | Outer door open / close | BOOLEAN | 0 to 1 |
| `override` | Interlock override | BOOLEAN | 0 to 1 |

## Containment vent and nitrogen equipment

Block entity `ContainmentEquipmentBlockEntity`; CC peripheral `bwr_containment_vent / bwr_containment_nitrogen`. The two share a block entity but
not a meaning, so each lists its own signals: the vent lists no nitrogen and its switch opens and closes it; the nitrogen supply lists its
canister and gas and its switch starts and stops it. Same orders as the computer face.

**Vent valve**

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `demand` | Demanded open |  | 0 to 1 | BOOLEAN |
| `supplied` | Powered |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to 20000 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `active` | Open / close | BOOLEAN | 0 to 1 |

**Nitrogen supply**

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `demand` | Demanded on |  | 0 to 1 | BOOLEAN |
| `supplied` | Powered and supplied |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to 20000 | NUMBER |
| `nitrogen_ticks` | Nitrogen left in the canister (20 ticks = 1 second) | ticks | 0 to 72000 | NUMBER |
| `nitrogen_canister` | Nitrogen left in the canister | % | 0 to 100 | NUMBER |
| `nitrogen_gas_mb` | Nitrogen gas | mB | 0 to capacity | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `active` | Start / stop | BOOLEAN | 0 to 1 |

## Steam jet air ejector (SJAE)

Block entity `SjaeBlockEntity`. Air flows are in g/s, as on the machine's own screen. Read only: it has no order of its own.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `connected` | Connected to a condenser |  | 0 to 1 | BOOLEAN |
| `motive_pressure` | Motive steam pressure | psig | 0 to 1200 | NUMBER |
| `motive_flow` | Motive steam flow | kg/s | 0 to 0.5 | NUMBER |
| `ejected_air` | Air removed from the condenser | g/s | 0 to 50 | NUMBER |
| `to_off_gas` | Discharging to the off-gas system |  | 0 to 1 | BOOLEAN |
| `vented_bq` | Released to the atmosphere (running total) | Bq | 0 to 1e15 | NUMBER |

No commands (read only).

## Condenser air removal pump (CAR)

Block entity `CarPumpBlockEntity`. The `run` order is the player's own switch, as on the computer face.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `running` | Switched on |  | 0 to 1 | BOOLEAN |
| `connected` | Connected to a condenser |  | 0 to 1 | BOOLEAN |
| `speed` | Pump speed | fraction | 0 to 1 | NUMBER |
| `pulled_air` | Air removed from the condenser | g/s | 0 to 500 | NUMBER |
| `to_off_gas` | Discharging to the off-gas system |  | 0 to 1 | BOOLEAN |
| `energy_fe` | Stored energy | FE | 0 to its capacity | NUMBER |
| `vented_bq` | Released to the atmosphere (running total) | Bq | 0 to 1e15 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `run` | Start / stop | BOOLEAN | 0 to 1 |

## Off-gas holdup bed and recombiner switch

Block entity `OffGasBlockEntity`. The recombiner switch is the same order as the computer face.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `inlet_rate` | Activity arriving | Bq/s | 0 to 1e+12 | NUMBER |
| `held` | Activity held in the bed | Bq | 0 to 1e15 | NUMBER |
| `stack_rate` | Release up the stack | Bq/s | 0 to 1e+12 | NUMBER |
| `stack_total` | Released up the stack (running total) | Bq | 0 to 1e15 | NUMBER |
| `recombiner` | Recombiner switched on |  | 0 to 1 | BOOLEAN |
| `hydrogen` | Hydrogen held | kg | 0 to its capacity | NUMBER |
| `oxygen` | Oxygen held | kg | 0 to its capacity | NUMBER |
| `krypton` | Krypton held | mB | 0 to its capacity | NUMBER |
| `xenon` | Xenon held | mB | 0 to its capacity | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `recombiner` | Recombiner on / off | BOOLEAN | 0 to 1 |

## Fission gas station

Block entity `FissionGasStationBlockEntity`. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `bundle_present` | Fuel assembly in the station |  | 0 to 1 | BOOLEAN |
| `working` | Drawing gas |  | 0 to 1 | BOOLEAN |
| `progress` | Progress on this assembly | fraction | 0 to 1 | NUMBER |
| `energy_fe` | Stored energy | FE | 0 to its capacity | NUMBER |
| `krypton` | Krypton held | mB | 0 to its capacity | NUMBER |
| `xenon` | Xenon held | mB | 0 to its capacity | NUMBER |

No commands (read only).

## Dry cask

Block entity `CaskBlockEntity`; any block of the cask resolves to its controller. `seconds_to_limit` reads -1 when the cladding never reaches its limit at the present heat and cooling. `sealed` is the screen's seal button.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `sealed` | Canister sealed |  | 0 to 1 | BOOLEAN |
| `in_water` | Standing in the pool |  | 0 to 1 | BOOLEAN |
| `assemblies` | Fuel assemblies loaded | assemblies | 0 to 68 | NUMBER |
| `heat` | Decay heat | kW | 0 to 100 | NUMBER |
| `cladding_temperature` | Hottest fuel cladding | degC | 0 to 500 | NUMBER |
| `cladding_limit` | Cladding temperature limit | degC | 0 to 500 | NUMBER |
| `shell_temperature` | Canister shell | degC | 0 to 400 | NUMBER |
| `surface_temperature` | Outer surface | degC | 0 to 400 | NUMBER |
| `air_in_temperature` | Cooling air in | degC | 0 to 100 | NUMBER |
| `air_out_temperature` | Cooling air out | degC | 0 to 300 | NUMBER |
| `air_flow` | Cooling air flow | kg/s | 0 to 10 | NUMBER |
| `inlets_open` | Air inlets open (of 4) | vents | 0 to 4 | NUMBER |
| `outlets_open` | Air outlets open (of 4) | vents | 0 to 4 | NUMBER |
| `water_over_fuel` | Water over the fuel | m | 0 to 10 | NUMBER |
| `seconds_to_limit` | Seconds until the cladding limit (-1 = never) | s | -1 to 1e+07 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `sealed` | Seal / unseal the canister (as the screen's button) | BOOLEAN | 0 to 1 |

## Spent fuel pool

Block entity `SpentFuelPoolBlockEntity`. A time of -1 means it never happens at the present heat and cooling.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `formed` | Pool formed |  | 0 to 1 | BOOLEAN |
| `level` | Pool level | fraction | 0 to 1 | NUMBER |
| `level_m` | Water depth | m | 0 to 30 | NUMBER |
| `temperature` | Pool temperature | degC | 0 to 150 | NUMBER |
| `water_above_fuel` | Water above the fuel | m | -10 to 30 | NUMBER |
| `assemblies` | Fuel assemblies stored | assemblies | 0 to 8192 | NUMBER |
| `decay_heat` | Decay heat | kW | 0 to 50000 | NUMBER |
| `cooling_power` | Cooling | kW | 0 to 50000 | NUMBER |
| `evaporation` | Evaporation | kg/s | 0 to 50 | NUMBER |
| `boil_off` | Boil off | kg/s | 0 to 100 | NUMBER |
| `seconds_to_boil` | Seconds until boiling (-1 = never) | s | -1 to 1e+07 | NUMBER |
| `seconds_to_uncover` | Seconds until the fuel is uncovered (-1 = never) | s | -1 to 1e+07 | NUMBER |
| `boiling` | Boiling |  | 0 to 1 | BOOLEAN |
| `fuel_uncovered` | Fuel uncovered |  | 0 to 1 | BOOLEAN |
| `cooling_switched_on` | Cooling pump switched on |  | 0 to 1 | BOOLEAN |
| `cooling_running` | Cooling pump running |  | 0 to 1 | BOOLEAN |
| `damaged_assemblies` | Damaged assemblies | assemblies | 0 to 8192 | NUMBER |
| `burning_assemblies` | Burning assemblies | assemblies | 0 to 8192 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `cooling` | Cooling pump on / off | BOOLEAN | 0 to 1 |

## SLC boron solution tank

Block entity `SlcTankBlockEntity`. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `ready` | Tank complete |  | 0 to 1 | BOOLEAN |
| `solution_kg` | Solution held | kg | 0 to its capacity | NUMBER |
| `level` | Tank level | fraction | 0 to 1 | NUMBER |
| `borate` | Borate in the solution | kg | 0 to its capacity | NUMBER |
| `boron` | Boron concentration | ppm | 0 to 25000 | NUMBER |
| `temperature` | Solution temperature | degC | 0 to 100 | NUMBER |

No commands (read only).

## Water discharge (outlet chute)

Block entity `WaterDischargeBlockEntity`.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `enabled` | Open |  | 0 to 1 | BOOLEAN |
| `mouth_clear` | Facing open water |  | 0 to 1 | BOOLEAN |
| `flow` | Discharge flow | kg/s | 0 to its rating | NUMBER |
| `temperature` | Discharge temperature | degC | 0 to 200 | NUMBER |
| `discharged` | Water discharged (running total) | kg | 0 to 1e+09 | NUMBER |
| `heat_discharged` | Heat discharged (running total) | MJ | 0 to 1e+09 | NUMBER |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `enabled` | Open / close | BOOLEAN | 0 to 1 |

## Cavity drain port

Block entity `CavityDrainPortBlockEntity`. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `draining` | Draining the well |  | 0 to 1 | BOOLEAN |
| `state` | What the port is doing |  |  | TEXT |
| `flow` | Drain flow | kg/s | 0 to 5000 | NUMBER |
| `depth` | Water over the port | m | 0 to 30 | NUMBER |
| `head` | Head to the tank | m | -50 to 50 | NUMBER |
| `valve_opening` | Line valve opening | fraction open | 0 to 1 | NUMBER |
| `valves` | Valves on the line | valves | 0 to 16 | NUMBER |
| `drained` | Water drained (running total) | kg | 0 to 1e+09 | NUMBER |

No commands (read only).

## Cavity fill port

Block entity `CavityFillPortBlockEntity`. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `filling` | Filling the well |  | 0 to 1 | BOOLEAN |
| `state` | What the port is doing |  |  | TEXT |
| `flow` | Fill flow | kg/s | 0 to 5000 | NUMBER |
| `head` | Head from the tank | m | -50 to 50 | NUMBER |
| `valve_opening` | Line valve opening | fraction open | 0 to 1 | NUMBER |
| `valves` | Valves on the line | valves | 0 to 16 | NUMBER |
| `filled` | Water supplied (running total) | kg | 0 to 1e+09 | NUMBER |

No commands (read only).

## Hydrogen recombiner

Block entity `HydrogenRecombinerBlockEntity`. Read only; it works by itself once the room hydrogen reaches its start level.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `working` | Working |  | 0 to 1 | BOOLEAN |
| `in_formed_room` | In a formed containment room |  | 0 to 1 | BOOLEAN |
| `chimney_clear` | Chimney clear above |  | 0 to 1 | BOOLEAN |
| `start_hydrogen` | Starts at room hydrogen of | % | 0 to 100 | NUMBER |
| `recombiners_in_room` | Recombiners working in the room | recombiners | 0 to 64 | NUMBER |
| `room_removal` | Hydrogen removed by the room's recombiners | kg/h | 0 to 1000 | NUMBER |
| `drywell_hydrogen` | Drywell hydrogen | % | 0 to 100 | NUMBER |
| `drywell_oxygen` | Drywell oxygen | % | 0 to 100 | NUMBER |

No commands (read only).

## RWCU pump

Block entity `RwcuPumpBlockEntity`; any cell of the pump resolves to its controller. An order from a panel takes the pump from redstone (it becomes panel controlled, saved with the pump), exactly as a program's order does for the computer.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `running` | Switched on |  | 0 to 1 | BOOLEAN |
| `circuit_complete` | Loop complete |  | 0 to 1 | BOOLEAN |
| `status` | Status |  |  | TEXT |
| `speed` | Actual speed | fraction | 0 to 1 | NUMBER |
| `speed_demand` | Speed demand | fraction | 0 to 1 | NUMBER |
| `flow` | Loop flow | kg/s | 0 to 100 | NUMBER |
| `filter_flow` | Flow through the nanofilter | kg/s | 0 to 100 | NUMBER |
| `blowdown_flow` | Blowdown flow | kg/s | 0 to 100 | NUMBER |
| `filter_temperature` | Water temperature at the nanofilter | degC | 0 to 350 | NUMBER |
| `return_temperature` | Return water temperature | degC | 0 to 350 | NUMBER |
| `vessel_heat_loss` | Heat taken from the vessel | MW | 0 to 20 | NUMBER |
| `cooler_duty` | Heat removed by the cooler | MW | 0 to 8 | NUMBER |
| `regen_duty` | Heat recovered by the regenerative exchanger | MW | 0 to 20 | NUMBER |
| `filter_pressure_drop` | Pressure drop across the nanofilter | psi | 0 to 100 | NUMBER |
| `energy_fe` | Stored energy | FE | 0 to its capacity | NUMBER |
| `draw_fe_per_tick` | Electrical draw | FE/t | 0 to its rating | NUMBER |
| `taken_from_redstone` | Controlled from a panel or computer (redstone ignored) |  | 0 to 1 | BOOLEAN |

| Command key | Label | Kind | Range |
| --- | --- | --- | --- |
| `run` | Start / stop | BOOLEAN | 0 to 1 |
| `speed` | Speed demand (0 to 1) | NUMBER | 0 to 1 |

## RWCU regenerative heat exchanger

Block entity `RwcuRegenBlockEntity`. It holds no water; these are what the pump reports through it. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `active` | Recovering heat |  | 0 to 1 | BOOLEAN |
| `hot_in` | Reactor water in (hot side) | degC | 0 to 350 | NUMBER |
| `hot_out` | Reactor water out (onward) | degC | 0 to 350 | NUMBER |
| `cold_in` | Cleaned water in (from the nanofilter) | degC | 0 to 350 | NUMBER |
| `return_temperature` | Water back to feedwater | degC | 0 to 350 | NUMBER |
| `duty` | Heat recovered | MW | 0 to 20 | NUMBER |

No commands (read only).

## RWCU cooling water heat exchanger

Block entity `RwcuCoolerBlockEntity`. Read only.

| Signal key | Label | Unit | Range | Kind |
| --- | --- | --- | --- | --- |
| `active` | Cooling the process water |  | 0 to 1 | BOOLEAN |
| `no_cooling_water` | No cooling water |  | 0 to 1 | BOOLEAN |
| `duty` | Heat removed | MW | 0 to its rating | NUMBER |
| `cold_water` | Cooling water held | kg | 0 to its capacity | NUMBER |
| `hot_water` | Heated water waiting | kg | 0 to its capacity | NUMBER |
| `cooling_in` | Cooling water in | degC | 0 to 100 | NUMBER |
| `cooling_out` | Cooling water out | degC | 0 to 100 | NUMBER |
| `cooling_flow` | Cooling water flow | kg/s | 0 to 100 | NUMBER |

No commands (read only).

### Startup detector locations

`srm_<1-4>_lattice_x`, `_lattice_y`, `_lprm_string` and
`irm_<1-8>_lattice_x`, `_lattice_y`, `_lprm_string` expose typical core coordinates and the adjacent
LPRM string number. CC `getDetectorLocations()` also includes the fuel-lattice position and marks
placement as `typical`. Browns Ferry FCD strips carry the matching SRM-A through D / IRM-A through H
legends above them. These are representative placements, not an as-built plant map.
