# Feedwater heaters and the moisture separator reheater (a65)

Until now the heater string was modelled, not built: `FeedwaterHeating` interpolated the feedwater temperature between the
condensate temperature and 215.6 C with feedwater flow, and the turbine paid nothing for it. This round adds the hardware, three
real-size machines on the `BigMachineBlock` framework (the vacuum machines' way: one controller block entity, any cell answers for it,
break one and the whole machine goes):

| Block | What it is | Flanges |
| --- | --- | --- |
| `bwr:lp_feedwater_heater` | horizontal U-tube shell-and-tube heater on low-pressure extraction steam, on the condensate side of the feed pumps | `FEEDWATER_IN`, `FEEDWATER_OUT` (water pipe), `EXTRACTION_STEAM_IN`, `DRAIN_OUT`, `DRAIN_IN` (steam line) |
| `bwr:hp_feedwater_heater` | the same, heavier, on high-pressure extraction steam, downstream of the feed pumps | same |
| `bwr:moisture_separator_reheater` | long horizontal vessel between the HP and LP turbines: chevron separator over a reheater bundle | `COLD_REHEAT_IN_1/2`, `HOT_REHEAT_OUT_1/2`, `HEATING_STEAM_1_IN`, `HEATING_STEAM_2_IN`, `SEPARATOR_DRAIN_OUT`, `REHEATER_DRAIN_OUT` (all steam line) |

The models are the real ones from the models branch: LP heater 3 x 12 x 4, HP heater 3 x 11 x 4, MSR 5 x 20 x 6, layouts in `data/bwr/offgas/<id>.json`, ports as in `docs/A65-MODELS-SPEC.md`. Pipes (`bwr:high_pressure_water_pipe`, `bwr:pressurised_tube`) join only the modelled flanges. The shell vents and relief valves of the real machines are model only (no air-line port).

The cascade flanges (`DRAIN_OUT`, `DRAIN_IN`, and the MSR's two outlets) take steam line since a66; before that they took water pipe. See "The heater cascade" below. A `DRAIN_OUT` that is not piped still cascades by the string order. The MSR's twin cold reheat and hot reheat nozzles are one node each (pipe either or both); the two heating steam flanges are both searched for live steam (a vessel nozzle) or HP extraction.

## The model: REALISTIC for new worlds, SIMPLIFIED for existing ones

Each world has its own setting, kept in the world's saved data (`data/bwr_feedwater_heating.dat` of the overworld), so a dedicated server and a singleplayer world behave alike.

**How a world's age is told.** When the server has started, the overworld's data storage is asked for this entry. Present: the saved choice stands. Absent (the first load under this version):
the overworld's game time decides. **0 ticks played = a brand-new level, REALISTIC; any other value = a world that existed before, SIMPLIFIED.** The choice is written at once, so it never flips by itself.
Change it either way with the command **`/bwr feedwaterheating realistic|simplified`** (operators, permission 2; with no argument it reports), or override every world with the server option
`feedwaterHeatingModel` in `bwr-gameplay.toml` (`WORLD`, the default, means each world's own setting; `REALISTIC` or `SIMPLIFIED` forces it).

| | REALISTIC | SIMPLIFIED |
| --- | --- | --- |
| No heater block | the feedwater arrives at the condensate temperature (32 C); a reactor fed that water cannot be held at rated power: 183 K of lost heating is three times the design case and drives it to about 1.6 of rated in a minute in the core test (nothing scrams in the fixture) | the old implicit string: `FeedwaterHeating.finalTemperatureC`, hotter with more flow, 215.6 C at rated flow, free |
| Heaters built | the string you built, exactly as below | the same (a heater you build is real either way) |
| No MSR | the HP exhaust reaches the LP 13.5 % wet: about 10 % less LP work (7 % of the train), blade erosion | dry LP steam, no loss, as before |
| MSR built | dries and reheats; about 4 % more than no MSR | the same |

SIMPLIFIED reproduces every figure the plant had before this round (the older GameTests run under it). **Upgrade note:** new worlds use realistic feedwater heating; existing worlds keep the simplified model
unless you switch it. In a world you switch to REALISTIC, build the string (three LP and two HP heaters on the feedwater line) and an MSR first, or the plant loses power.

The switch is still at the reactor bus: heaters call `ReactorEccsBus.reportHeater`; `applyTo` uses `FeedwaterHeaterString.solve` while a heater has reported in the last three ticks,
and otherwise the condensate temperature (REALISTIC) or `FeedwaterHeating.finalTemperatureC` (SIMPLIFIED). Both, and the LP when no MSR is in its line, ask `GameplayConfig.realisticFeedwaterHeating()` (override, property, option, world setting, in that order) when no MSR is in its line.
With one heater built the feedwater temperature is what *that string* gives (a single HP heater makes about 70 K of rise). A full string (three LP heaters, two HP heaters) at rated flow and load gives 215.6 C.
For tests and tooling the model can be forced (`GameplayConfig.overrideFeedwaterHeatingModel`) or set with `-Dbwr.feedwaterHeatingModel=SIMPLIFIED`; the GameTest run sets that property.

## The core physics (`core/.../feedwater`)

**`FeedwaterHeaterString`.** Five stages, coldest first: LP 0..2 and HP 3..4. They split the 32 to 215.6 C rise into five equal steps of 36.7 K.
Each stage has a design shell pressure (saturation of its outlet plus its terminal temperature difference): 4.4, 20.4, 63.5, 155 and 329 psia.

* **Terminal temperature difference** 2.8 C (LP) and 2.2 C (HP); **drain cooler approach** 5.6 C and 5.0 C (the drain leaves at the feedwater
  *inlet* temperature plus the approach). Real closed heaters are specified this way (the Heat Exchange Institute's convention): TTD about 0-3 C with a desuperheating zone, DCA about 5.5 C (10 F). These are textbook design values, not a vendor's data sheet; the mod's other source figures (rated feedwater 215.6 C, 15.4 Mlb/hr, 1015 psia) are the ones in `REFERENCE-DATA.md`.
* The heater is one exchanger of fixed area: `T_out = T_in + (1 - exp(-NTU)) (T_sat - T_in)`, with NTU fixed by the design TTD and rising as flow falls
  (UA goes with flow to the 0.8). The design TTD therefore holds only at the design duty. A heater cannot add more than 1.25 times the rise it makes at
  its design duty (its extraction line is sized for it): that is what keeps one heater from doing the work of a missing string.
* **Shell pressure follows turbine load** (extraction pressure is proportional to flow), so feedwater is cold at low load, as in a real plant.
* **Extraction steam** is the energy balance `m_ext (h_ext - h_drain) + m_drain_in (h_drain_in - h_drain) = m_fw (h_out - h_in)`, the tap steam wet
  (3 % HP, 5 % LP). The `m_drain_in` term is the cascade: a hotter heater's drain brings heat to the next lower one. A full string at rated flow draws about
  **32 % of feedwater flow** with nothing from the MSR: 4.8, 5.4, 6.2, 7.1 and 8.4 % per stage from the coldest to the hottest. With the MSR's two outlets
  piped into the top heater it is **28 %** (real plants: 25-30 % for five or six stages; the model carries no feed pump heat).
* **Out of service** (extraction isolated, water bypassed): the water passes through unchanged, no steam is drawn, the heaters above find colder water and
  work harder. Losing the top HP heater costs 36.7 K of feedwater temperature; losing a low heater about 9 K.
* **Starved** (it got a share of the steam it asked for): effectiveness falls in proportion.

**`ExtractionSteam`.** Steam drawn from the turbine does not make the power it would have: it loses the work still to come downstream of its tap
(`PowerTurbine`'s logarithmic expansion law: 280 kJ/kg HP, 570 kJ/kg LP). The mod's HP turbine puts its exhaust in a buffer with the full HP work already booked, so the
adjustment for each kg is the LP work minus the work still to come at the tap: a debit for an HP tap (about -118 kJ/kg at 329 psia), a credit for a low LP tap (+406 kJ/kg at 4.4 psia).
A full string costs the train **18 % of its work** at constant steam flow.

**`MoistureSeparatorReheater`.** HP exhaust at 145 psia from 2770 kJ/kg steam is, thermodynamically, 13.5 % water (86.5 % quality; real BWR HP exhaust 87-90 %).
In service the separator leaves **99.5 % quality**, the reheater boils off the rest and superheats **25 K**, taking about 3.9 kg of live steam (or HP
extraction steam) per 100 kg of exhaust and the LP gets work in proportion to the enthalpy each kg brings (about what it did with dry steam, less the reheat steam drawn). Out of service the steam goes on wet, and the turbine model's existing wet-steam work loss
(about 1 % per 1 % moisture) and blade erosion (`PowerTurbine.erosionIncrement`) apply: **a plant without an MSR, or with one out of service, loses about a tenth of its LP work (4 % of the train's output) and wears its blades**; an MSR in service does about 3 % less than the old dry-steam plant did (it draws reheat steam, and the model's dry LP steam never paid for any) and 4 % more than with the MSR out; a plant with
no MSR block is unchanged.

## In the world

* **Feedwater** goes in at `FW_IN` and out at `FW_OUT`. The water walk treats a heater as a machine in the line: a walk that reaches one flange continues from the other
  (`HeatingPlumbing`), so a feed pump's discharge reaches the reactor through the heaters and the heaters find their reactor and feed pump. A heater with its water side in a
  line that reaches a formed reactor (an RPV water injection port, directly or through other heaters, or a feed pump bound to one) reports to that reactor's bus.
  The heater string orders itself by the pipes (the most heaters downstream is the coldest) and takes up to three LP and two HP heaters; a surplus heater says so.
* **Steam** goes in at `STEAM`: pipe it (steam tube) to the HP turbine's exhaust line (the cold reheat header between the HP and the LP). Each tick the heater asks that HP turbine for its steam; the turbine serves it from its exhaust
  buffer after the HP step and books the work. Without a steam connection the heater runs with no steam (colder feedwater, flagged).
* **The cascade** leaves at `DRAIN_OUT` on a steam line: to the `DRAIN_IN` of the next colder heater, and from the coldest heater to the condenser (next section). A heater whose `DRAIN_OUT` is not piped
  still cascades to the next lower heater in service, and the lowest one's (nowhere to go) is counted as lost and the shell level reads 100 %.
* **The MSR** sits in the cold reheat line (HP exhaust into `STEAM_IN`, `STEAM_OUT` to the LP: the LP finds the HP through it) or is teed onto the header by either reheat flange (a cold reheat inlet or a hot reheat outlet; a header that touches only a drain or a heating steam flange does not make the MSR treat anything). Either or both cold inlets, and either or both hot outlets, may be piped: the LP finds the HP through whichever are, and an HP reached by two of them counts once. `HEATING_STEAM` takes live steam (a line to a vessel steam nozzle) or HP extraction steam
  (a line to the header). What the separator took out leaves at `SEPARATOR_DRAIN_OUT` and the heating steam, after the reheater, at `REHEATER_DRAIN_OUT`: both steam line, to the `DRAIN_IN` of HP heater 1.
* **Controls.** Right-click reads the machine out (inlet and outlet temperature, TTD, DCA, shell pressure, level, extraction flow, in service). Sneak and right-click with an empty hand takes it in or out of service. The same switch is
  the CC peripheral's `setInService` (`bwr_lp_feedwater_heater`, `bwr_hp_feedwater_heater`, `bwr_moisture_separator_reheater`) and the panel signal layer's `in_service` command (SIGNALS.md). **Nothing acts automatically**:
  nothing trips, isolates or bypasses a heater for you.

## The heater cascade (a66)

Confirmed with a plant operator: the MSR does not drain to the condenser. Its outlets go to the high-pressure feedwater heaters, those cascade into the low-pressure heaters, and only after the
last, coldest heater does the flow reach the condenser.

```
MSR separator outlet --+
MSR reheater outlet  --+--> HP heater 1 --> HP heater 2 --> LP heater 3 --> LP heater 2 --> LP heater 1 --> condenser (cascade inlet)
                            (hottest)                                                      (coldest)
```

**Pipe it with steam line (`bwr:pressurised_tube`), every leg, machine to machine. There are no tanks.**

* MSR `SEPARATOR_DRAIN_OUT` and `REHEATER_DRAIN_OUT` to the `DRAIN_IN` of HP heater 1 (one line may join the two: a flange has one face).
* Each heater's `DRAIN_OUT` to the `DRAIN_IN` of the next colder heater.
* LP heater 1's `DRAIN_OUT` to the condenser: **end the steam line on any face of the condenser shell**. That face becomes a cascade inlet, the line joins it, and a nozzle is drawn where it
  meets the shell (CONDENSER-AND-MSIV.md).

**The model is mass and enthalpy, nothing else.** No phases, no quality, no flashing, no water drains. Each stream is a flow in kg/s and an energy in kJ/kg:

| Stream | Enthalpy | At rated |
| --- | --- | --- |
| MSR separator outlet | saturated-water enthalpy at the HP exhaust pressure (145 psia) | 758 kJ/kg |
| MSR reheater outlet, live steam heating | saturated-water enthalpy at the dome pressure (about 1015 psia): the heating steam with its latent heat given to the reheat | 1270 kJ/kg |
| MSR reheater outlet, HP extraction heating | the same at the 400 psia tap | 981 kJ/kg |
| Leaving a heater | the enthalpy of water at the heater's feedwater inlet temperature plus its drain cooler approach | 783, 622, 466, 310, 156 kJ/kg (HP 1 to LP 1) |

A heater's balance is `m_ext (h_ext - h_out) + m_in (h_in - h_out) = m_fw (h_fw_out - h_fw_in)`: it takes heat from what comes in on top of its extraction steam, and passes on the same mass plus its own
extraction steam at `h_out`. The energy given up on the way is extraction steam not drawn. The condenser receives the whole mass at the last heater's energy. Mass and energy balance to 1e-9
for every routing (core test). If more heat comes in than the feedwater takes, the heater draws no steam and passes the surplus on.

Rated full string, core test, MSR on live steam, both outlets into HP heater 1 (237 kg/s, mixed 875 kJ/kg):

| | LP 1 | LP 2 | LP 3 | HP 2 | HP 1 | Total |
| --- | --- | --- | --- | --- | --- | --- |
| Extraction without the MSR outlets, kg/s | 92 | 105 | 121 | 137 | 162 | 617 (31.8 % of feedwater) |
| Extraction with them, kg/s | 80 | 91 | 106 | 120 | 151 | 548 (28.3 %) |
| Leaving the heater, kg/s | 786 | 705 | 614 | 508 | 388 | |
| Leaving the heater, kJ/kg | 156 | 310 | 466 | 622 | 783 | |
| The same as a water temperature, degC | 37.6 | 74.3 | 111.0 | 147.2 | 183.9 | |

**69 kg/s of extraction saved (11 %), worth about 32 MW of turbine work.** 786 kg/s reaches the condenser at 156 kJ/kg (37.6 C).

In a world (GameTest, rated steam, MSR heated with HP extraction steam at 400 psia: outlets 175 kg/s at 758 kJ/kg and 46 kg/s at 981 kJ/kg): extraction 617 to 559 kg/s (58 kg/s, 9.4 % saved),
the train 1312 to 1335 MW, feedwater temperature unchanged, 780 kg/s into the hotwell and none lost.

**Where the piping is not the picture above**, the heat goes where the line goes: an MSR outlet piped to an LP heater helps that heater and those below it only (about the same mass of steam saved, but
low-pressure steam, which was worth less work); a `DRAIN_OUT` piped past a heater skips it; a line to a hotter heater is no route (the string order is used); a heater that is out of service passes on
what reaches it, unchanged; an MSR outlet that is not piped goes with the other one, and with neither piped the mass is lost and the readout says NOT CONNECTED. A steam valve in a line is not a loss, it is a throttle (next section).

**A steam valve in a cascade line (a66).** Put a steam valve (the Turbine Steam Control Valve, STEAM-VALVES.md) in any cascade line: MSR outlet to HP 1, a heater to the next heater, the last heater to the condenser. The line then passes
its opening (0 to 1) of what it carries, and what the valve holds back is **not lost**: it goes straight to the condenser, as the heater's alternate path, with the enthalpy it had, to the condenser
the cascade ends at (the one that line is piped to, or the one the heater below it cascades to, and so on down; the nearest the cascade reaches). Closed passes nothing: the whole cascade
below the valve gets no heat from above, and that drain goes to the condenser. Half open is half and half.

* The heaters below count only the heat that arrives, so they draw more extraction steam the more the valve holds back (core: `Spec.cascadeFraction`; the string's mass and energy still balance to 1e-9).
* If no condenser can be reached the held-back mass is lost as before (readout NOT CONNECTED, `lostDrainKg`) and also counted in `valveBypassLostKg`.
* The valve moves only when the player, redstone, a panel switch or CC moves it, the same as that valve always has. Nothing here opens or closes it for you. New valves start closed: a plant piped with a new valve in its cascade
  sends that part straight to the condenser until the valve is opened. The opening is read every tick (a valve is not noticed late).
* Several valves in series: the narrowest opening counts. A valve in the line to the condenser itself changes nothing (its share goes to the same condenser).
* Readouts: the second chat line adds "Steam valve in the line N % open: X kg/s passed on, Y kg/s held back and sent to the condenser" whenever a valve is not fully open or something was held back. CC `getStatus()` (heaters and MSR): `valveOpening` (1 with no valve; the MSR reports its narrower outlet line),
  `valvePassedKgPerS`, `valveBypassKgPerS`, `valveBypassLostKg`. Panel signals `valve_opening`, `valve_passed_flow`, `valve_bypass_flow` (SIGNALS.md).

**A feed pump turbine's exhaust into the cascade (a66).** The exhaust flange of a Turbine-Driven Reactor Feed Pump may be piped (steam line) to a heater's `DRAIN_IN`, or straight onto a condenser's shell
(a cascade inlet), instead of to the receiver it has always had (TURBINE-DRIVEN-PUMPS.md, *Exhaust*). It joins the cascade like the MSR's outlets: a flow in kg/s and an energy in kJ/kg, nothing else. The energy is
what the steam came in with less the shaft work it did: about **2,170 kJ/kg** on main steam and **2,470 kJ/kg** on hot reheat steam (core `RftSteam.exhaustEnthalpyKJPerKg`). The exhaust is saturated steam at
the turbine's exhaust pressure (14.7 psia), **99 C**, so:

* **A heater takes it only while the exhaust is hotter than the saturation temperature of the heater's shell** (it cannot give heat to a hotter shell). At rated load that is **LP heater 1 only** (4.4 psia, 69 C);
  LP heater 2 (20.4 psia, 109 C) and everything above it are hotter. Shell pressure follows turbine load, so at part load LP heater 2 takes it too (below about 72 % load), and a heater that is out of service or
  has no stage (no shell pressure) passes it on like any other stream that reaches it.
* **A heater that does not take it is passed by**: the exhaust goes on, with its enthalpy, to the condenser that heater's cascade ends at, and the turbine's readout says `NOT TAKEN by <heater> (shell ... C)`
  (signal `exhaust_not_taken`). Nothing re-pipes it for you.
* **If that heater's cascade reaches no condenser**, the exhaust waits in the line (5 kg at most) and the turbine gets no more steam until it has somewhere to go (`exhaust_blocked`). No mass is lost in any case.
* A steam valve in the exhaust line throttles the turbine (its opening limits the steam the turbine can pass), as a valve in a turbine exhaust does; it is not the cascade's bypass valve.

What it is worth: 24 kg/s of main-steam exhaust into LP heater 1 brings about 48 MW of heat to a heater whose duty at rated flow is about 300 MW, so that heater draws about 20 kg/s less extraction steam.

**Readouts.** Right-click a heater or the MSR, on any block of it, for its screen: the temperatures, the shell (or the steam and the reheater), the cascade in and out with where it goes, a steam valve in the line when there is one, and the In / Out service switch. Sneak and right-click with an empty hand still takes it in or out of service at once and gives the two readout lines (the action bar, and the cascade in chat). The CC `getStatus()` tables and the panel signals carry the same
(SIGNALS.md).

**Older builds.** Before a66 the drains were water pipe to a condenser make-up flange. Those flanges are steam line now, so a water pipe no longer joins them, but a water pipe that still stands on a
`DRAIN_OUT` or an MSR outlet is followed to the make-up flange and the plant keeps returning its drains (readout: "old water pipe to a make-up flange"). Re-pipe with steam line when convenient.

## What the core does with cold feedwater

The mixing balance `rise (h_f - h_fw)/(h_g - h_fw)` is the energy balance for feedwater that mixes completely into the core flow, and it set the rated point (52.5 kJ/kg inlet subcooling). For a feedwater
temperature *transient* it overstated the effect: with it a 55 K loss of heating (the FSAR chapter 15 design case, 100 F) gave +37 % power with rods fixed and pressure held, where the safety analyses
(loss of feedwater heating, for example GESSAR-II and ABWR DCD 15.1.1; the order of magnitude, +15 to +25 %, was used, the documents were not re-read for this) show a rise of that order before protection acts.
The cold sparger water first meets the separator return flow and the carryunder steam in the annulus and downcomer, condensing steam with the very subcooling it brought, and reaches the jet pump suction
mixed and warmed. So `VoidModel.FEEDWATER_DEPARTURE_EFFECTIVENESS` (0.55) scales how much of a feedwater temperature *departure from the design value* reaches the inlet as subcooling. It is zero at the
design temperature, so the rated point and every transient that does not move the feedwater temperature are exactly as before; the void coefficient, the void transit and Doppler are untouched.

Core test, rated plant, rods fixed, harness level and pressure control (steam sink capped at 1.25 of rated flow, no scram, no runback), power at 120 s after the feedwater temperature drops:

| Drop | Before | After |
| --- | --- | --- |
| 10 K | 1.066 | 1.038 |
| 20 K | 1.131 | 1.073 |
| 36.7 K (one heater, the top HP heater out) | 1.243 | 1.132 |
| 55 K (design case) | 1.370 | 1.198 |
| 100 K | runs away (pressure to 5000 psig) | 1.367, pressure held |
| 183.6 K (32 C feedwater) | runs away (3.65 at 60 s, 1787 psig) | 1.62 at 60 s, pressure held |

No feedwater heating at all is therefore an overpower of about 1.6 to 1.7 with the fixture's sink holding pressure (steam 2205 kg/s against its 2435 cap), not an escape; a plant cannot be run at rated
power on it. A startup ramp from 5 % to rated with the full string (heaters coming in with load, 10 s lag) peaks at 1.001 of rated and 1025 psig (core test), and 1.007 with the temperatures the built string gives in a world (GameTest).

## Loss of feedwater heating

Take the top HP heater out of service at power and the feedwater arrives 37 K colder; the core's existing subcooling model does the rest. In the core acceptance test the
total thermal power goes from 1.004 to 1.134 of rated in two minutes with nothing else touched, the transient a real BWR is analysed for. Nothing here responds for you: no runback, no scram, no alarm.

## Old worlds

New NBT keys only when not their default: a heater or MSR writes `OutOfService: true` when it is out of service; `DrainHoldKg`, `DrainHoldKJ`, `LostDrainKg` and the MSR's `ReheaterHoldKg`, `ReheaterHoldKJ` only when not zero
(a save without `DrainHoldKJ` takes the held mass at 40 C). Extraction requests, the heater string and readouts are not saved (a heater asks again every tick). The condenser's cascade inlets are six block state flags, false in every older save.

## Tests

`core`: `FeedwaterHeaterStringTest` (the string, TTD and DCA, extraction per stage, cascade, out of service, starved, load, partial strings, the work cost, the MSR and the
loss-of-heating reactor transient); `HeaterDrainCascadeTest` (the MSR outlets, the saving at every stage, mass and energy balance for every routing, piped and skipped heaters, out of service, surplus heat, a throttled line: closed, half open, open). GameTests, namespace `bwrfwheat` (`FeedwaterHeatingTests`; the feed pump turbine's exhaust into the cascade is `RftOilTests.theExhaustGoesIntoAHeaterOnlyWhenItIsHotterThanTheShell`, namespace `bwroil`): no heaters changes nothing, a heater string raises feedwater temperature and
costs the generator the extraction, a heater out of service lowers feedwater temperature and raises reactor power, the MSR improves LP output, drains cascade, save/load, and the whole cascade piped MSR to HP 1, HP 2, LP 3, LP 2, LP 1 and a cascade inlet on the condenser shell (no mass lost, less extraction), and a steam valve in the HP 2 to LP 3 line at 1, 0.5 and 0 (the split, no mass lost, more extraction below the valve).
