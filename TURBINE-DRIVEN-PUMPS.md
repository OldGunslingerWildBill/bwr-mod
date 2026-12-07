# Turbine-driven pump models

The three steam-turbine-driven pumps have new exterior models:

- `bwr:turbine_feed_pump`: the reactor feed pump turbine (RFPT) and its barrel feed pump.
- `bwr:rcic_twl`: the RCIC Terry turbine and pump skid.
- `bwr:hpci_turbine`: the HPCI Terry turbine and pump skid.

Only the appearance changed in that remodel. Since a66 the feed pump turbine also has a lube oil supply from the main turbine's oil system, a second steam inlet for low-pressure steam and a choice of exhaust: see [Feed pump turbine: lube oil, steam sources and exhaust](#feed-pump-turbine-lube-oil-steam-sources-and-exhaust) below. Each machine keeps all of these:

- the same block ID and footprint;
- the same controller cell;
- the same four process ports, at the same cells and faces;
- the same flange centres. Existing pipes still meet the flanges exactly.

The legacy layouts used by old saves are untouched. These include:

- the `modern=false` Terry cells (`models/block/turbines/...`);
- the non-modern `turbine_feed_pump` cells;
- the compact migration models;
- the retired `hpci_turbine_pump` and `rcic_turbine_pump` single blocks.

These are chunk-baked block models. They have no block entity renderer and no animation. Neither the old models nor the new ones had a spinning shaft.

## What the models show

### Feed pump turbine (9 x 3 x 3)

The skid is a fabricated baseplate with a drip rim and anchor bolts. On it, from west to east:

- **Barrel feed pump.** It has a horizontal outer barrel and a heavy bolted discharge cover with 16 studs and nuts. Both ends have bearing housings with split caps, and the drive end has a mechanical seal housing. The barrel sits on centreline support feet. Conical suction and discharge nozzles rise to the existing top flanges. Each nozzle has a pressure gauge, and there is a top vent valve, a balance leak-off line and a nameplate.
- **Coupling.** The coupling is yellow, with a guard that carries warning labels on both sides.
- **Condensing turbine.** The casing is horizontally split, with a bolted joint flange running its full length. The exhaust hood has stiffener ribs, an inspection cover and lifting lugs. The exhaust leaves through a side nozzle on the south face, with a reinforcing pad, gussets and a bolted joint, to the existing exhaust flange.
- **HP end and front standard.** The HP casing tapers down to the front standard. The front standard carries a red hand-trip knob, a speed pickup and an oil-pressure gauge.
- **Steam admission.** All of it sits above the casing. Steam comes down from the existing inlet flange through an insulated elbow with jacket bands. It then passes the main stop valve, which has a horizontal hydraulic actuator, a spring can, a limit-switch box and oil tubing. Next comes the control-valve steam chest, with steam leads down into the casing. The control valves use a bar lift: posts, a crossbar and valve stems, worked by a hydraulic servomotor with its lever.
- **Lube oil console (south side).** It has a reservoir, two motor-driven oil pumps, a duplex filter with a transfer handle, an oil cooler on saddles and a gauge. An oil supply header runs along the north side, with risers to all four bearings.
- **Local gauge board (north side).** It has three gauges with impulse tubing.
- **Low-pressure steam inlet (north side, a66).** A second admission flange at shaft height, beside the gauge board, with its own LP stop valve (actuator standing on it) and a lead into the casing's low-pressure stages. It is on the north side and not beside the main inlet on top because steam lines in neighbouring cells join.
- **Oil connections (south side, a66).** Two Lube Oil Pipe flanges on the console, the size of the pipe's own machine flange (as on the Oil Filter Housing): **supply in**, cobalt blue band, on the reservoir (cell 4,0,2 south) and **drain out**, brown band, past the oil cooler (cell 6,0,2 south). They are two cells apart because Lube Oil Pipes in neighbouring cells join.

### RCIC Terry skid (5 x 4 x 5)

- **Terry turbine.** It is a single-wheel turbine with a horizontally split drum casing and bolted joint lips. Both side covers carry a bolt circle of 16, the look in the Terry reference photographs. The casing also has bearing bosses, a lifting lug, a support pedestal with bolted feet, and a nameplate.
- **Bearing housings.** They have split caps, oil-level sight glasses and temperature elements.
- **Governor end.** It has a mechanical overspeed trip with a red tappet lever and reset knob. The hydraulic governor actuator sits on the governor drive and carries oil tubing.
- **Steam admission.** Steam enters at the existing west inlet flange. It passes the trip and throttle valve, which has a bonnet, yoke, stem, red handwheel and red trip latch. It then passes the governor valve, which has an opening spring, a lever and a linkage rod to the actuator. An insulated elbow carries it down into a bolted steam chest with a gauge. A pipe stanchion supports the valve train.
- **Exhaust.** An insulated line runs north. On the way it has a swing check valve with a bolted hinge cover, a rupture-diaphragm branch with two holder flanges and a drain. A reducer brings it down to the existing exhaust flange.
- **Pump.** The yellow coupling and guard lead to a horizontal multistage ring-section pump. The pump has these parts:
  - stage casings and tie rods;
  - bolted casing flanges and centreline feet;
  - a nameplate.

  Its discharge is a tangential nozzle that runs south to the existing flange, with an orifice flange pair, a gauge and a minimum-flow bypass valve. Its suction is an end boss with the nozzle at the existing east flange, plus a gauge.
- **Lube oil cooler.** It is cooled from the pump discharge and has oil lines to both bearings and an oil filter.
- **Barometric condenser.** The vessel has dished heads, a gauge and a level glass. It comes with a vacuum pump, a condensate pump and gland leak-off piping.
- **Local control panel.** It sits at the north face of local cell (3,2,0), where the CC:Tweaked note in [TERRY-TURBINES.md](TERRY-TURBINES.md) says to attach a modem. It has a mimic diagram, lamp pairs and selector switches, with a three-gauge board below.

### HPCI Terry skid (7 x 5 x 5)

The HPCI skid is laid out like the RCIC skid, but it is larger and uses BWR/3-4 HPCI details:

- **Turbine casing.** It is insulated, with an aluminium jacket and bands. The side covers and joint are bolted steel.
- **Stop valve.** It is hydraulically operated, with no handwheel. It has a hydraulic cylinder, a spring housing, a limit switch and oil tubing.
- **Governor valve.** It has an opening spring and a linkage to the hydraulic governor actuator on the turbine end.
- **Exhaust line.** The exhaust line is larger. It has a check valve, a rupture-diaphragm branch and a drain pot.
- **Pump.** The main pump has a booster-style suction casing on the same shaft. It has the same tangential discharge and end suction as the RCIC pump, at the existing HPCI ports.
- **Gland seal condenser.** It is fed from both turbine glands and comes with a gland exhauster blower and motor.
- **Lube oil console (north-east).** It has a reservoir, a cooler, a duplex filter and an auxiliary oil pump with its motor. Risers run to all four bearings.
- **Valve-access platform.** It stands over the gland condenser, with grating, posts, handrails, toe plates and a ladder. The HPCI room photographs show the same thing.
- **Local control panel.** It is at the north face of local cell (4,2,0).

### Materials and textures

Most surfaces are flat colours, through `minecraft:block/white_concrete` with an `Kd` colour, as before:

- painted casings: feed-turbine grey, feed-pump blue-grey, Terry grey and ECCS green;
- dark baseplates;
- aluminium insulation jackets with darker bands;
- dark fasteners;
- a yellow coupling guard;
- red handwheels and trip levers;
- ochre lube-oil lines.

Nine small generated textures add detail: gauge dials, nameplates, panel faces and a guard warning label. They are `assets/bwr/textures/block/modern/tdp_*.png`, made by `art/models/turbine_pumps/make_textures.py`. All text is generic, such as "FEED PUMP TURBINE", "RCIC TURBINE" and "INJECTION PUMP". There are no vendor names or logos.

Columbia Generating Station (BWR/5) is the reference plant. It has RCIC and a motor-driven HPCS, but no HPCI. The HPCI details therefore come from BWR/3-4 references.

### Size

| Model | Source triangles, old | Source triangles, new | Cells |
| --- | ---: | ---: | ---: |
| Feed pump turbine | 8,580 | 16,342 (19,094 with the a66 flanges) | 81 |
| RCIC skid | 19,832 | 22,148 | 100 |
| HPCI skid | 22,480 | 24,932 | 175 |

Baked quads reported by the client model check, across all four rotations including the legacy layouts, old to new:

- feed pump turbine: 103,192 to 136,728;
- RCIC: 116,216 to 115,100;
- HPCI: 141,240 to 143,352.

These machines are ordinary chunk-baked block models. The machine mesh cache in [MACHINE-RENDERING.md](MACHINE-RENDERING.md) does not hold them. They cost chunk-mesh vertices only when a chunk section rebuilds. Hidden stud ends and the seated ends of fasteners are not modelled. Segment counts were reduced until the RCIC and HPCI skids were within about 10 % of the old models.

## Feed pump turbine: lube oil, steam sources and exhaust

House rule, as everywhere: **nothing acts on its own.** No pump starts or stops itself, no steam source changes over, nothing trips. Every reading below is a fact for your screen, panel or program. The laws are `dev.bwr.core.feedwater.RftLube` and `RftSteam` (core test `RftLubeTest`); the machine is `FeedwaterPumpBlockEntity`. All numbers are game calibration.

### Lube oil from the main turbine oil system

```
 MAIN OIL TANK --suction outlet (below)--> [ FEED PUMP TURBINE AUXILIARY OIL PUMP ] --> supply (blue) --> RFT bearings
       ^                                     AC, 15 kW, you switch it                                        |
       |                                                                                                     v
   return inlet <-- OIL FILTER HOUSING(S) <-- main turbine return line <----------------------------- drain (brown)
```

- **The new block: Feed Pump Turbine Auxiliary Oil Pump** (`rft_aux_oil_pump`). A real-size pump set, **two blocks wide** and one deep: a motor-driven three-screw pump on a baseplate (see [The auxiliary oil pump set](#the-auxiliary-oil-pump-set) below). The oil flanges are on the **pump cell**, the block you aim at when you place it: **suction on its back** from a Main Oil Tank's **suction outlet** (the tank's bottom face, the same outlet the shaft-driven main oil pump and the conditioner use); **discharge on its front** to the turbine's supply connection. FE on any free face of the **motor cell** (its terminal box) or on any other face of the pump cell, **15 kW (1,119 FE/t)** while it runs. It is switched on and off by its screen (right-click), **redstone** on either block (power starts it, losing the power stops it, only a change is a command), a **panel** (signal and command `on`) or **CC** (`bwr_rft_aux_oil_pump`: `start()`, `stop()`, `setRunning(bool)`, `getStatus()`). It has no ticker: the turbine it feeds steps it, once a tick however many turbines it feeds, so a pump with no turbine on its discharge draws nothing. Recipe: 4 iron, a copper ingot, 2 Lube Oil Pipes, a piston, redstone; **with Mekanism** steel, bronze and a basic circuit (MEKANISM-RECIPES.md).
- **Flows.** The auxiliary pump delivers **100 %** of the flow the bearings need at rated speed (it carries a start alone, and could carry the turbine at speed). The turbine's **own shaft-driven oil pump** delivers `(speed / 90 %)^2`, at most 100 %: nothing at standstill, 11 % at 30 % speed, all of it from 90 % speed. It draws **through the same supply line** (through the idle auxiliary pump's casing), so it needs the line open and oil in the tank, not a running pump. The bearings need `0.4 + 0.6 x speed`; the film is delivered over needed (0 to 1), the header pressure 25 psig at exactly the rated flow, capped at 30 psig (both pumps).
- **The changeover is yours.** The shaft pump alone gives a full film from **86 % speed** up. Start the auxiliary pump before you roll the turbine; once it is up to speed, stop the auxiliary pump and the shaft pump carries the bearings: 15 kW saved. Nothing stops or starts the auxiliary pump for you: slow the turbine below about 86 % with it off and the film thins (0.90 at 80 % speed, 0.58 at 60 %, 0.19 at 30 %).
- **The return.** Oil comes back through the drain connection, which must lead (through open valves) to the **return inlet of a tank the oil came from**. Pipe it into the main turbine's return line **upstream of the filter housings**, and it is filtered with the rest and goes back to the tank (`oilReturnFiltered` says whether a housing is in the way home, in the run or bolted on the tank). Oil with no way back is no oil.
- **Bearings.** The main turbine's laws on the feed pump turbine's speed (`RftLube` calls `TurbineAux`): bearing metal relaxes toward the oil temperature plus 28 K at rated speed (tau 90 s); a missing film multiplies the rise by up to 61. **No oil at rated speed: 115 C in about 7 s from a warm bearing, then damage, 1.2 % a second per 60 K over 115 C; about a minute to 100 %**, where the journals have wiped and **the shaft seizes** (no steam is admitted until the bearings are renewed: use a **Turbine Rebuild Kit** on the stopped turbine). The oil is at the tank's temperature (the console's own cooler takes the bearing heat, about 1 % of the main train's, and none is put into the tank); the turbine's circulation adds no oil loss of its own (the tank's loss law is the main train's).
- **Wail and smoke.** Over 115 C a dry bearing wails while the shaft turns and smokes from the turbine, by the main turbine's laws and sound (`TurbineSounds.bearing`, `BearingSmoke.puff`; TURBINE-MAINTENANCE.md, *A running hall*). Effects only. There is no oil fire on the feed pump turbine.
- **Readings.** The pump control screen has a *Lube oil* row (pressure and which pump: auxiliary, shaft, both, NO PUMP, or *own console*) and a *Bearings* row (temperature, damage, SEIZED). Right-click readout, signals and CC: SIGNALS.md, *Feedwater pump*. Alarms (readings only): oil pressure under 15 psig while turning, bearing over 100 C.

### The auxiliary oil pump set

The pump is modelled at its real size from manufacturers' dimension sheets: one block is one metre, and the set is **2 blocks wide, 1 deep and 1 high**. It replaces the one-block model of the first builds.

**Why a horizontal set.** Real feed pump turbine oil systems come in two layouts. Many US plants hang vertical pumps in the oil reservoir with the motors on its lid (one BWR's feedwater pump turbines: two main oil pumps "in the lube oil reservoir, with the motors mounted on top", a 1,000 gallon reservoir, bearing headers at 12 psig). A pump that stands apart from its tank, as this block does (it is piped to a Main Oil Tank that may be in another room), is the other layout: a horizontal pump and a foot-mounted motor on a common baseplate, joined by a coupling under a guard. Screw pump makers sell exactly that set for turbine lube oil (Allweiler SNA: "aggregate version with baseplate, coupling and motor"; Leistritz L3NG: lube oil pumps for "gas-, steam- and water turbines"). So the block is the horizontal set.

**What was matched.**

| Part | Real | In the model (m) | Source |
| --- | --- | --- | --- |
| Motor | 15 kW, 4-pole, 1,460 rpm, TEFC, **IEC frame 160L**, foot mounted (IM B3) | as real | ABB M2AA 160 L-4 |
| Motor shaft height H | 160 mm | 0.160 above the baseplate deck | ABB dimension table, M2AA 160-200 |
| Motor feet A x B, hole K, foot plate HA | 254 x 254 mm, 15 mm holes, 20 mm thick; 310 across the feet (AB) | 0.254 x 0.254, 0.02, 0.31 | same |
| Motor shaft D x E | 42 x 110 mm | 0.042 x 0.110 | same |
| Motor across the fins AC | 310 mm | 0.31 (frame 0.256, 20 fins) | same |
| Motor overall length L | 602.5 mm, shaft end to fan cowl | 0.6025 | same |
| Motor height HD, terminal box AE | 370 mm from the feet to the top of the box; box 210 mm | 0.37; 0.21 x 0.17 | same |
| Pump | Three-screw pump, inline flanges, with built-in relief valve, to 16 bar, for lube oil | as real | Leistritz L3NG, size 70 |
| Pump overall length L | 516 mm | 0.516 | L3NG dimension table (flange pump) |
| Pump width over the inline flanges b | 270 mm | 0.270 | same |
| Pump nozzles | DN 100 PN 16: flange 220 mm, 8 holes of 18 mm on a 180 mm circle | 0.22, 8 bolts on 0.18 | same |
| Pump mounting flange d4, shaft d | 250 mm, 32 mm | 0.25, 0.032 | same |
| Baseplate | no public sheet for this pair: 100 mm channel, 1.32 x 0.45 m (the 1.16 m train plus about 80 mm at each end, the motor's 310 mm feet plus 70 mm a side) | 1.32 x 0.45 x 0.10 | estimate |
| Plinth | concrete, 0.15 to 0.3 m is usual | 1.46 x 0.60 x 0.24 | estimate |
| Whole set | about 1.46 x 0.60 x 0.71 m with the plinth | 2 x 1 x 1 blocks | |

The motor frame is the IEC one for 15 kW at 4 poles (160L; at 2 poles it would be 160M, and the NEMA equivalent of 20 hp is 256T). The pump size is an estimate from the motor: 15 kW at a pump efficiency of about 0.75 moves about 550 L/min against 10 bar with the usual motor margin, which is 1.2 m/s in a DN 100 suction, so the DN 100 size was taken. The maker's capacity table could not be read (it is a picture in the brochure), so the flow is not a quoted figure.

**What is on it.** From the pump end: the screw pump on its foot, with the relief valve on top and its two inline nozzles; a spool on each nozzle that widens to the Lube Oil Pipe's flange on the block face (the game's pipe is larger than DN 100), with a compound gauge on the suction and a pressure gauge and a wafer check valve on the discharge; the coupling under a yellow guard; the motor with its fins, fan cowl, terminal box, rating plate and two lifting eyes; a conduit from the terminal box to a start/stop station on a post. The model is static: it does not show whether the pump runs (its screen, signals and the turbine's *Lube oil* row do).

**In the game.**

- **Placing.** Aim at the block where the pump end goes. The set faces you; the motor goes in the block on the left as you look at the front (east of a pump facing north). If that block is taken, nothing is placed.
- **Flanges.** Suction on the back face and discharge on the front face of the **pump cell**, both at the centre of the face, where a Lube Oil Pipe joins them. The motor cell has no oil connection.
- **FE.** Any free face of the motor cell (top, bottom, front, back, far side), or the top, bottom and free side of the pump cell, as before. Both feed one bus.
- **One machine.** Right-clicking either block opens the pump's screen; redstone on either block is the pump's; a computer or a panel on either block finds the same pump. Breaking either block removes both and drops one item.
- **Code.** `RftAuxOilPumpBlock` (a `TurbineAuxBlock` with a `cell` property: 0 the pump cell with the block entity, 1 the motor cell). It follows the contract of the full-size machines (`BigMachineBlock`: one controller, every cell answers for it, break one and all go) without extending that class, because the oil network, the screen, the peripheral and the signal layer know the pump as a `TurbineAuxBlock`.
- **Old pumps.** A pump placed by a build from before this model loads as the pump cell alone (`cell=0`, the default) at the same place with the same flanges, and works as it did; it shows the pump end with a bare coupling guard. Right-click it and its motor is set beside it, when that block is free. No save key changed.
- **Files.** `art/models/turbine_aux/build_models.py` (section *feed pump turbine auxiliary oil pump*; headless Blender), `tools-export-turbine-aux.py` (`pump_set`: `body` for the pump cell, `motor` for the motor cell, `whole` for the item), previews `art/models/turbine_aux/rft_aux_oil_pump*.png`, picture `turbine-pump-shots/<label>/rfpt-aux-oil-pump.png` from the turbine pump shots.

**Old builds and saves (how the old behaviour is kept).** A turbine with **no Lube Oil Pipe on either oil connection** runs on "its own built-in console", exactly as before: no oil model, no bearing temperature, no damage, and its save gains no key. The oil system governs a turbine from the moment a Lube Oil Pipe (or valve or housing) stands against its supply or drain connection, and for as long as one does: the choice is the pipework at the two flanges, so a shut valve or a cut line further along **starves** a piped turbine and never puts it back on its console. The older 7 x 3 x 3 footprint (saves from before the remodel) and compact machines have no oil connections and no second steam inlet and stay on their console. New keys, each written only when not its default: `BearingC` (only while piped and not 25 C), `BearingDamage` (above 0), `LpSteamKg` and `ExhaustHoldKg`/`ExhaustHoldKJ` (above 0) on the turbine; `RftOn` and `Powered` on the auxiliary pump. No key was renamed. The auxiliary pump's later two-block model keeps a one-block pump working (above, *Old pumps*).

### Steam sources: dual admission

A real reactor feed pump turbine has two steam chests. **Low-pressure steam from the hot reheat line** (the crossover between the HP and LP turbines, downstream of the moisture separator reheaters: about 145 psia and 205 C at power) is the normal supply at power, because it has already done its work in the HP turbine. **High-pressure main steam** is the start-up and low-load supply: hot reheat pressure follows turbine load and is nothing before the main turbine is loaded.

- **Main steam inlet (top, as always).** A steam line to a vessel steam nozzle, or teed onto the main steam header that leads to one. Unchanged: a turbine with only this inlet piped runs exactly as it did (same numbers, same code path).
- **Low-pressure inlet (north side, new).** **Tee a steam line off the hot reheat line, anywhere between the MSR outlet and the LP turbine inlets, and run it to this inlet.** (The rule the code applies: the branch's line reaches the HP turbine's exhaust flange, through a moisture separator reheater or, in a plant with none, directly: a tee on the crossover.) The turbine draws from that header and **the LP turbines get what is left**: mass is conserved and the main train's LP work drops by what the feed pump turbine takes. The line's conditions are the MSR outlet's: **about 145 psia and 205 C at rated load, the pressure lower in proportion to turbine load** (the HP exhaust pressure times the HP turbine's steam flow over the rated flow, as the heaters' shell pressures go). In a world (GameTest, 85 % load, pump on recirculation): 5.4 kg/s at 123 psia, the LP turbines' steam down 5.2 kg/s (the rest is reheat steam the MSR no longer draws), the train 1,347.4 to 1,344.3 MW. Either inlet takes whatever its line supplies (main steam piped to the second inlet works too), but keep the two networks apart: a steam line that joins the main steam header to the crossover upsets the other machines on both.
- **Low-pressure steam first.** With both piped the turbine takes what the low-pressure line gives and makes up the rest from main steam. A kilogram of steam is worth the work it does expanding to the exhaust: 858 kJ/kg at 1,015 psia, 417 kJ/kg at 145 psia (worth 0.49), so the turbine needs **about twice the mass on reheat steam**: the main steam chest passes 24 kg/s, the low-pressure chest 50 kg/s. At low turbine load the reheat steam is worth little (0.26 at 40 psia) and main steam carries the turbine: that is the real start-up sequence, and here it follows from the pressures, not from a rule.
- **Valves are yours.** A steam valve in either line limits or shuts that supply. Nothing opens one or changes over.
- **Where the low-pressure steam comes from (mass).** The turbine keeps a standing request on the HP turbine's exhaust, as a feedwater heater does (`requestExtraction`, a tap at the HP exhaust), and holds what arrives in its LP chest (at most 0.15 s of full flow, saved as `LpSteamKg`). Steam it takes never reaches the LP turbine, so the main generator loses that steam's LP work; the reheat steam the MSR would have used on it is not drawn, and its 25 K of superheat is not counted in the feed pump turbine's work or exhaust (the turbine law works on pressure). A stopped turbine asks for none.
- **Readings.** `lp_steam`, `hp_steam`, `lp_steam_pressure` (signals), `lpSteam`, `hpSteam`, `lpSteamPsia`, `lpSteamPiped`, `hpSteamPiped` (CC), a *Steam* row on the screen when a low-pressure line is piped.

### Exhaust

- **To the condenser, as before**: the exhaust flange piped to the turbine exhaust receiver it has always used. Unchanged.
- **Or into the feedwater heater cascade**: the exhaust flange piped (steam line) to a heater's `DRAIN_IN`, or straight onto a condenser's shell (a cascade inlet). Mass and enthalpy only, like the rest of the cascade. **A heater takes the exhaust only while it is hotter than the saturation temperature of the heater's shell**: the exhaust is 99 C (saturated at the 14.7 psia exhaust pressure), so at rated load that is LP heater 1 (69 C); LP heater 2 (109 C) and above do not. Not taken, it is flagged on the readout (`NOT TAKEN by ...`, `exhaust_not_taken`) and goes on to the condenser that heater's cascade ends at; if there is none it waits in the line (5 kg at most, saved) and the turbine is held back (`exhaust_blocked`). **No mass is lost.** FEEDWATER-HEATING.md, *The heater cascade*, has the numbers.

### Tests

Core `RftLubeTest` (4): the auxiliary pump carries a start and the shaft pump takes over near speed; no oil heats and damages the bearings and oil does not; dual admission takes low-pressure steam first; the exhaust keeps the energy the shaft did not take. GameTests `RftOilTests` (7, namespace `bwroil`): the oil connections and the second steam inlet are where the model has them and nothing else joins them; a turbine with no oil pipe runs on its own console and saves nothing new; the auxiliary pump carries a start, both pumps deliver at speed, the player's changeover, nothing restarts the pump on a slow-down; lost oil (a shut valve, a cut drain, an empty tank) wipes the bearings and the shaft seizes, saves and renewal; the pump by switch, redstone and signals, and the return through a filter housing; low-pressure steam from the HP exhaust drives the turbine and is accounted for (and `FeedwaterHeatingTests.aFeedPumpTurbineOnATeeFromTheMsrOutletRunsOnReheatSteamAndTheLpTurbinesGetWhatIsLeft`, namespace `bwrfwheat`, on the real turbine hall with an MSR: the turbine runs on the tee alone, the LP turbines' steam drops by what it takes, the train's work drops, a shut valve in the branch gives it back); the exhaust goes into a heater only when it is hotter than the shell, otherwise on to the condenser or held, with no mass lost. The turbine pump shots (`-PbwrTurbinePumpShots`) pipe both steam inlets and the oil loop and fail if a pipe does not join its flange or the oil network does not read the loop; the tenth picture is `rfpt-oil-piping`.

## Rebuilding

```powershell
python art/models/turbine_pumps/make_textures.py
blender --background --factory-startup --python art/models/turbine_pumps/build_models.py
python tools-export-modern.py        # feed pump turbine cells, manifest and the tdp_* textures
python tools-export-terry.py         # RCIC and HPCI cells and manifests
blender --background --factory-startup --python art/models/turbine_pumps/render_icons.py
python tools-export-modern.py --check
python tools-export-terry.py --check
```

`build_models.py` checks the ports, footprint and controller cell against the shipped `data/bwr/pump_models/*.json` before it writes anything (to add or move a process port, change the shipped manifest's `game_ports` first). The feed pump turbine's oil connections are `TFP_OIL_PORTS` there and `oil_ports` in its manifest. It also refuses any geometry outside the footprint. It writes these files:

- `art/models/modern/turbine_feed_pump.json`;
- `art/models/terry/{rcic_twl,hpci_turbine}.json`;
- the editable `art/models/turbine_pumps/turbine_pumps.blend`.

Do not regenerate `turbine_feed_pump` with `art/models/modern/build_models.py`, because that script would restore the old model.

`render_previews.py` makes Blender studio previews of any exported JSON. To make comparable before and after pictures, pass it an old JSON and a new one:

```
blender --background --factory-startup --python art/models/turbine_pumps/render_previews.py -- OUT LABEL a.json ...
```

In-game pictures with all four ports piped:

```powershell
C:\Users\14238\Downloads\bwr-mod-handoff\run-mc.ps1 -Dir <worktree> -Log <log> -GradleArgs ':mod:runTurbineModelCheck','-PbwrTurbinePumpShots=<label>','--offline','--console=plain'
```

This saves ten pictures to `mod/run/turbineModelCheck/turbine-pump-shots/<label>/`: three angles for each machine and the feed pump turbine's oil piping (`rfpt-oil-piping`). The check fails if the first pipe on any port does not join its flange.

## REFERENCES

Images and drawings were viewed online. Nothing was downloaded or redistributed. The models are original game-scale exteriors informed by these sources. They are not vendor CAD.

Feed pump turbine and barrel feed pump:

- Feed pump turbine arrangement (stop valve, control valve chest and lift gear, casing, exhaust hood, baseplate): <https://www.toshiba-tjps.in/images/bftp-turbine.jpg>, from <https://www.toshiba-tjps.in/boiler-feed-pump-turbine.aspx>.
- Barrel feed pump with a bolted end cover, top nozzles and centreline pedestals: <https://www.powermag.com/wp-content/uploads/2020/01/ksb_chtd11-boiler-feed-pump.jpg>, from <https://www.powermag.com/press-releases/the-worlds-most-powerful-boiler-feed-pump-dispatched/>.
- Barrel pump on centreline supports, with its bearing end: <https://www.worldpumps.com/content/news/case-study-two-shaft-turbine-feed-pumps-for-nuclear-power-station-and-thermal-power-station>.
- Turbine, coupling and feed pump train photograph: <https://www.researchgate.net/figure/Internal-structure-of-the-steam-turbine-feed-pump_fig5_314859247>.
- NRC HRTD BWR systems manual, chapter 2.0: main steam supplies the reactor feed pump turbines. <https://www.nrc.gov/docs/ML1127/ML11271A021.pdf>.

Auxiliary oil pump set (motor, pump and layout; the two PDFs were read as text for their dimension tables, nothing from them is redistributed):

- ABB, *General purpose motors* catalogue 09-2003: M2AA 160 L-4 (15 kW, 1,460 rpm) and the dimension table for M2AA 160-200, IM B3 (A 254, B 254, C 108, D 42, E 110, H 160, HA 20, AB 310, AC 310, AE 210, HD 370, K 15, L 602.5). <https://library.e.abb.com/public/ec2d9e1e31e3b766c1257b130056f2a1/General%20Purpose%20Motor%20catalogue%20092003.pdf>.
- Leistritz L3NG three-screw pump brochure (hosted by AxFlow): applications (lube oil pumps for steam turbines), inline flanges to DIN or ANSI with "any flow direction", built-in valve, and the dimension table (size 070: b 270, L 516, DN 100, flange 220 with 8 x 18 on 180, mounting flange 250, shaft 32). <https://www.axflow.com/globalassets/catalog/sb/leistritz-l3ng-pump-en-de.pdf>.
- Allweiler TRILUB TRL data sheet (three-screw lube oil pumps to 16 bar and 880 L/min, horizontal installation, pedestal mounting): <https://www.circor.com/sites/default/files/imported-files/Allweiler-Pumps-Brochures-Allweiler_Trilub_TRL_Series.pdf>.
- Allweiler SNA series (API 676 lube oil screw pump, sold as a set with baseplate, coupling and motor): <https://pumps.circor.com/products/pumps/three-screw-pumps/allweiler-sna-series>. Read through search excerpts; its brochure PDF was too large for the fetch tool.
- A BWR's feedwater pump turbine lube oil system (two main oil pumps in the reservoir with the motors on top, 1,000 gallon reservoir, 12 psig bearing headers, a DC emergency pump for coastdown), from an operator's study cards: <https://www.brainscape.com/flashcards/7114214/packs/11033941>.
- Lube oil pump types in power plants (screw and centrifugal, main and auxiliary pumps of equal rating): <https://pumpsandsystems.com/exploring-power-generation-lube-pump-imperatives>. Search excerpt only.
- A second 160L 15 kW 4-pole motor for comparison (636 x 326 x 390 mm, feet 254 x 254): <https://inverterdrive.com/group/Motors-AC/Universal-UM3A-160L-4-B3>. The page refused a direct fetch (HTTP 403); the figures are from the search excerpt.
- Not reached: the Allweiler SN brochure (<https://www.circorpt.com/admin/modules/page_editor/uploads/file/GS_SN_GB.pdf> redirects to the site's home page; the copy at studylib.net answered HTTP 429) and the Engineering Toolbox IEC frame table (HTTP 404).

Terry turbines, RCIC and HPCI:

- Terry turbine on a test skid, showing the split casing, bolted covers, governor valve and trip and throttle valve with handwheel: <https://turboreliability.engr.tamu.edu/research/terry-turbine/>. The image is <https://turboreliability.engr.tamu.edu/wp-content/uploads/sites/225/2019/02/Joshuas-test-rig.jpg>.
- RCIC Terry turbine training aid, showing oil piping, the governor valve actuator and the exhaust flange: <https://www.genassis.com/rcic2.jpg>, from <https://www.genassis.com/trngaids.htm>.
- RCIC turbine and pump skid photograph (local control box, gauges, casing bolting): <https://brainmindinst.blogspot.com/2011/07/fukushima-failure-by-design.html>.
- HPCI room photograph (insulated turbine and steam lines, green pumps, handrails) and system schematic: <https://simplyinfo.org/hpci-high-pressure-coolant-injection/>.
- RCIC schematic and the role of the trip and throttle valve: <https://blog.ucs.org/dlochbaum/rcic-look-see/>.
- Terry turbine research (LWRS expanded operating band): <https://lwrs.inl.gov/terry-turbine-expanded-operating-band/>.
- NRC Information Notice 86-14 S1, on Terry turbines with Woodward governors, the EG-R actuator, the governor valve and the overspeed trip: <https://www.nrc.gov/reading-rm/doc-collections/gen-comm/info-notices/1986/in86014s1.html>.
- NRC IE Circular 78-14, on the HPCI Terry turbine and its reversing-chamber bolting: <https://www.nrc.gov/documents-reports/generic-communications/circulars/1978/cr78014>.
- NRC RCIC training chapter 2.7, covering the trip and throttle valve, governor valve, EG-R, barometric condenser and oil system: <https://www.nrc.gov/docs/ML1125/ML11258A312.pdf>. The direct fetch was refused (HTTP 403), so it was read through search excerpts only.
- Columbia Generating Station (BWR/5): RCIC with steam-driven feed pumps, and HPCS rather than HPCI. <https://blog.ucs.org/dlochbaum/columbia-generating-station-nrcs-special-inspection-of-self-inflicted-safety-woes/>.

The earlier references in [TERRY-TURBINES.md](TERRY-TURBINES.md#references) still apply.
