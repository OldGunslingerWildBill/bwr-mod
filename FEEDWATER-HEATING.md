# Feedwater heaters and the moisture separator reheater (a65)

Until now the heater string was modelled, not built: `FeedwaterHeating` interpolated the feedwater temperature between the
condensate temperature and 215.6 C with feedwater flow, and the turbine paid nothing for it. This round adds the hardware, three
real-size machines on the `BigMachineBlock` framework (the vacuum machines' way: one controller block entity, any cell answers for it,
break one and the whole machine goes):

| Block | What it is | Flanges |
| --- | --- | --- |
| `bwr:lp_feedwater_heater` | horizontal U-tube shell-and-tube heater on low-pressure extraction steam, on the condensate side of the feed pumps | `FEEDWATER_IN`, `FEEDWATER_OUT` (water pipe), `EXTRACTION_STEAM_IN` (steam line), `DRAIN_OUT`, `DRAIN_IN` (water pipe) |
| `bwr:hp_feedwater_heater` | the same, heavier, on high-pressure extraction steam, downstream of the feed pumps | same |
| `bwr:moisture_separator_reheater` | long horizontal vessel between the HP and LP turbines: chevron separator over a reheater bundle | `COLD_REHEAT_IN_1/2`, `HOT_REHEAT_OUT_1/2`, `HEATING_STEAM_1_IN`, `HEATING_STEAM_2_IN` (steam line), `SEPARATOR_DRAIN_OUT`, `REHEATER_DRAIN_OUT` (water pipe) |

The models are the real ones from the models branch: LP heater 3 x 12 x 4, HP heater 3 x 11 x 4, MSR 5 x 20 x 6, layouts in `data/bwr/offgas/<id>.json`, ports as in `docs/A65-MODELS-SPEC.md`. Pipes (`bwr:high_pressure_water_pipe`, `bwr:pressurised_tube`) join only the modelled flanges. The shell vents and relief valves of the real machines are model only (no air-line port).

`DRAIN_IN` (cascade from the heater above) may be piped, but the cascade works without it: it follows the string order. The MSR's twin cold reheat and hot reheat nozzles are one node each (pipe either or both); the two heating steam flanges are both searched for live steam (a vessel nozzle) or HP extraction.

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
  **32 % of feedwater flow**: 4.8, 5.4, 6.2, 7.1 and 8.4 % per stage from the coldest to the hottest (real plants: 25-30 % for five or six stages; this model is
  a little high because it carries no feed pump heat and no MSR drain recovery).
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
* **Drains** go out at `DRAIN_OUT`. Pipe it to a condenser's *make-up* flange to return the condensed steam to the hotwell; a heater whose drain is not piped there cascades its drain to the next lower heater in service, and the lowest one's drain (nowhere to go) is counted as lost and the shell level reads 100 %.
* **The MSR** sits in the cold reheat line (HP exhaust into `STEAM_IN`, `STEAM_OUT` to the LP: the LP finds the HP through it) or is teed onto the header by either flange. `HEATING_STEAM` takes live steam (a line to a vessel steam nozzle) or HP extraction steam
  (a line to the header). The separated water and the condensed heating steam leave at `DRAIN_OUT`.
* **Controls.** Right-click reads the machine out (inlet and outlet temperature, TTD, DCA, shell pressure, level, extraction flow, in service). Sneak and right-click with an empty hand takes it in or out of service. The same switch is
  the CC peripheral's `setInService` (`bwr_lp_feedwater_heater`, `bwr_hp_feedwater_heater`, `bwr_moisture_separator_reheater`) and the panel signal layer's `in_service` command (SIGNALS.md). **Nothing acts automatically**:
  nothing trips, isolates or bypasses a heater for you.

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

New NBT keys only when not their default: a heater or MSR writes `OutOfService: true` when it is out of service and nothing else; extraction requests, the heater string and readouts are not saved (a heater asks again every tick).

## Tests

`core`: `FeedwaterHeaterStringTest` (the string, TTD and DCA, extraction per stage, cascade, out of service, starved, load, partial strings, the work cost, the MSR and the
loss-of-heating reactor transient). GameTests, namespace `bwrfwheat` (`FeedwaterHeatingTests`): no heaters changes nothing, a heater string raises feedwater temperature and
costs the generator the extraction, a heater out of service lowers feedwater temperature and raises reactor power, the MSR improves LP output, drains cascade, save/load.
