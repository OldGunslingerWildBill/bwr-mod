# A63: fuel wear, condenser vacuum and the off-gas system (design note)

Nothing here acts on the plant by itself. A low vacuum is a readout and an alarm value; the player decides what to do.

## 1. What exists today
- `SurfaceCondenser.backpressurePsia()` = max(saturation at the sink temperature, steam-inventory pressure). `PowerModuleBlockEntity`
  already passes it to `PowerTurbine.expand` as the exhaust pressure, so anything added to it lowers turbine work automatically.
- `CoolantChemistry.claddingWear` already accrues when conductivity is above 0.3 uS/cm. Nothing reads it yet.
- Burnup lives on the fuel item (`FuelAssemblyData`), the core only borrows it (`FuelAssembly`). A leaking flag has to live there too.
- Condensers are a Blender-authored multiblock; pipes are `PaintedPipeBlock` with a cached network scan (`OilLineNetwork` is the template).

## 2. Fuel rod wear (core: `dev.bwr.core.fuel.FuelWear`)
- **Gas made.** About 0.30 noble-gas atoms per fission (Xe 0.25, Kr 0.03 plus the rest): 1 GWd/tU makes about 1.35 mmol per kg U.
  A 180 kg bundle at 50 GWd/tU holds roughly 12 mol, about 0.15 mol per rod over about 80 rods.
- **Gas released into the plenum.** FGR fraction = 0.3 % + 4 % x (B/60 GWd/tU)^2 x exp((T - 1000 C)/400 C), clamped to 0..40 %. Real BWR fuel
  releases under 1 % below 40 GWd/tU and a few % at 60 and above (Massih; IAEA TECDOC-1213; NUREG/CR-7022 style data). Fuel temperature is the core-average.
- **Rod internal pressure.** `P = P_fill + n_released R T_plenum / V_plenum` with fill 0.4 MPa He, plenum 30 cm3, 600 K. At 60 GWd/tU this is
  about 1 MPa, still well below the 7 MPa coolant, so a BWR rod does not balloon in service. The number is reported (tooltip/readout) and is
  used for the burst test when the coolant depressurises hot.
- **Leak chance.** Real BWR failures are mostly PCI, debris fretting and crud-induced corrosion, about 3e-12 per bundle per second
  (1 bundle in 10,000 per year). Hazard = 3e-12 x (1 + 1e4 x (B/60 GWd/tU)^6 + 1e4 x claddingWear), so running past the licensed
  burnup (60 GWd/tU) or on dirty water multiplies it by thousands. The draw per slow-loop step is `1 - exp(-hazard dt)` against a seeded
  `java.util.Random` (seed in the core; the same seed gives the same leakers). A leaking bundle stays leaking: the flag is stored on the item
  (new key `leaking`, written only when true) and shows in its tooltip and the pool/peripheral views.
- **What it releases.** For isotope i, `S_i = F_b y_i ESC (1 + FGR/1%) nu/(nu+lambda_i)` with the bundle fission rate F_b, cumulative yield
  y_i, ESC = 2e-6, nu = 1e-6 /s. Gives about 7e9 Bq/s of Xe-133 for one leaker (2e5 uCi/s), the usual order for one failed bundle
  against a 1e8 Bq/s clean-plant background. Isotopes: Kr-85m, Kr-87, Kr-88, Xe-133, Xe-135, Xe-138, and I-131 (only 2 % of it goes with steam).
- The core keeps a small in-vessel gas inventory per isotope (it decays); the steam drawn by the condenser sweeps it out. It is not saved
  (a reload forgets the gas in flight, not the leaking bundles).

## 3. Condenser vacuum (core: `SurfaceCondenser` + `AirRemoval`)
- **Gases kept.** Air kg, H2 kg, O2 kg, and Bq of each isotope above. Pressure added to the backpressure:
  `p_nc = sum(m_i / M_i) R T / V` with the existing V = 4000 m3 (about 22 Pa per kg of air at 40 C).
- **Sources.** Air in-leakage 5.5 g/s (about 10 scfm, the HEI order for a large condenser) falling to zero as total pressure nears
  atmospheric. Radiolysis H2 9e-8 kg and O2 6.8e-7 kg per kg of steam (about 0.17 g/s and 1.3 g/s at 1900 kg/s, a few scfm of off-gas).
  Fission gas arrives with the steam. All of these exist only once the condenser is "vacuum-modelled" (below).
- **Removal.** First order: fraction `1 - exp(-S dt / V)` of every gas leaves.
  - **SJAE**: S = 3 m3/s, only while it gets motive steam (0.5 kg/s at >= 150 psig, scaled down to 0 at 50 psig). Real two-stage SJAE use is
    about 0.5 kg/s per large unit. It can not pull a condenser near atmospheric pressure: its speed fades from full at 4 psia total to nothing at 9 psia.
    Motive steam is condensed in its coolers and drains to the hotwell (mass is kept). No steam, no ejection.
  - **CAR pump** (liquid-ring/mechanical): S = 12 m3/s (game-scaled hogging set), FE-powered, works at any pressure. A big
    pump is the way to start up: atmospheric to under 10 kPa in about 15 minutes.
  - Both discharge to the **off-gas system** if their discharge line reaches one. The CAR also vents to atmosphere if not piped, as hogging
    gas is mostly air; an unpiped SJAE discharge also vents (an "unmonitored release", counted on the machine). The released-Bq tally is
    shown on each machine.
- **Alarm.** Vacuum below 20 inHg (about 4.7 psia) reads "LOW VACUUM" on the screen/peripheral; vacuum below 25 inHg is "HIGH" as before. The mod never trips.
- **Migration.** A condenser is vacuum-modelled only once a **Vacuum Port** block has been fixed against it (stored `AirModel` key on the controller,
  written only when true, never switched off). Every existing and every newly placed condenser behaves exactly as before (adequate air removal assumed)
  until the player builds that port. On the switch the condenser starts with 2 kg of air (a healthy running plant), so nothing breaks on the update
  or on placing the port; only the tests start it flooded (`restoreGas`). Say this in the guide.

## 4. New blocks (mod)
- **Vacuum Port**: a flanged block with a `FACING` that is placed against any part of a condenser (the block behind it must be a condenser
  part) and presents an air-line flange. Placing it turns the vacuum model on for that condenser.
- **Air Line**: a pipe block (`PaintedPipeBlock`) rated for 500 psi and full vacuum, joining only air-line ports (own `AirLineNetwork` scan,
  cached and invalidated on neighbour change like `OilLineNetwork`, no ticker).
- **SJAE**, **CAR Pump**, **Off-Gas Holdup Bed**: machines with block entities (the SJAE and pump tick like other plant machines; pipes never
  tick). Roles on flanges: VACUUM_PORT, SUCTION, DISCHARGE, OFFGAS_INLET; the SJAE also has a steam inlet (`SteamLinePort`).
- ComputerCraft peripherals follow `CondenserPeripheral`.

## 5. Off-gas system (core: `dev.bwr.core.offgas.OffGasSystem`)
- A recombiner stage (H2 + 1/2 O2 -> water, 99 %) then dry charcoal delay beds. Game-scaled holdup (real: Kr about 1.7 d, Xe about 40 d): Kr 20 min, Xe 2 h, other
  gases pass the bed. The residence is first-order; the stock decays with the isotope half life (short-lived Kr-87, Kr-88, Xe-138 vanish, Xe-133 does not).
  Bed outlet to the stack is measured: `inletBqPerS`, `stackBqPerS`, `heldBq` are the readouts and the early warning of a leaking bundle.
- With Mekanism loaded the outlet krypton and xenon (as mol, tracked by the decayed inventory) go into Mekanism chemical tanks as `bwr:krypton`,
  `bwr:xenon`; unrecombined hydrogen and oxygen go as `mekanism:hydrogen`/`mekanism:oxygen` when the recombiner is switched off. Without Mekanism the gas
  is released to the stack and only counted. All Mekanism code stays behind `ModList.isLoaded("mekanism")`.

## 6. Stages
A core physics + tests; B blocks, recipes, lang, loot, tab, peripherals; C Mekanism chemicals; D condenser screen readouts (3 rows only);
E GameTests. Each stage is committed on its own.

## 7. Damage leaks, valved bundles and the fission gas recovery station (second round)
- **Damage leaks.** `ReactorCore` marks bundles `leaking` from the severe accident model too: the larger of the failed-cladding fraction and the
  melted fraction is applied each slow-loop step (`CoreLoading.markFailedCladding`), hottest (highest power) bundles first, until at least that share of
  the loaded bundles leaks. The wear hazard is unchanged and the two add up.
- **What is on the item.** `FuelAssemblyData` gained `valved`, `degassed` and `gas_released` (the largest FGR fraction the bundle has seen, which
  only grows with burnup and fuel temperature; recorded each slow-loop step). All three keys are written only when set.
- **Valved bundle (my choice).** A **Plenum Valve Kit** item: hold it in one hand and any fuel assembly in the other, right-click, and one assembly gets
  the `valved` flag (a stack is split). It shows on the tooltip; the valve changes nothing in the physics. (There is no 3D model for the fitting:
  fuel assemblies are flat icons here, so the tooltip is the mark.)
- **Station.** One slot (right-click with a bundle, or a hopper), 50 kW, 600 ticks. Only a valved, irradiated, not yet degassed bundle is accepted.
  At the end it adds krypton and xenon to two 20 bucket buffers (88 % xenon, 12 % krypton, the fission yield ratio; the gas is mostly stable
  isotopes) and sets `degassed`. A hopper may take the bundle out when it is not mid-draw. Mekanism tanks and pipes beside it take the gas (output only, any
  face). Without Mekanism it does nothing and says so.
- **Yield.** Plenum gas = gas produced (0.30 atoms per fission, 1.35 mmol per kg U per GWd/t) x `gas_released`. A leaking bundle keeps 5 % of it.
- **One scale.** `OffGasSystem.MB_PER_MOL_NOBLE = 2.0e4` mB per mole for krypton and xenon, in the bed and in the station. A 60 GWd/tU bundle at
  800 C gives about 0.39 mol, **7.9 buckets**; its leaking twin 0.4 bucket; a 15 GWd/tU bundle under 1 bucket. One leaker's off-gas at the bed is about
  **1 mB per hour** (it was 53 buckets per hour at 1e9 mB/mol). Hydrogen and oxygen stay at 1000 mB per mole.

## 8. Real-size machines (third round: models, sizes, formation, migration)
1 block = 1 m. The four machines were one-block toy models. They are now Blender-authored (headless, `art/models/vacuum/`, baked by `tools-export-vacuum.py`)
multiblocks at plant size, drawn once by the controller from one cached mesh (the condenser's way) with the collision of the real shape.

**What the references give, and what is estimated.** No vendor publishes an overall drawing of a nuclear-size twin-element SJAE, so the footprints below are
engineering estimates from the published arrangement and the owner's brief (8 to 12 m long, 3 to 4 m high skid, 1 to 1.5 m shells), not copies of a drawing.
- *SJAE.* Arrangement: two-stage, twin-element (each first stage with its own ejector element on a common inter-condenser; both second stages on a common
  after-condenser), shell-and-tube inter- and after-condensers, all on one skid (Schutte and Koerting bulletin 5EH, Croll Reynolds "Designing steam-jet vacuum
  systems", HEI standards for steam jet vacuum systems). The waste-to-energy example Croll Reynolds publishes has 12 in (0.3 m) inter and 8 in after condensers
  for a small plant; a 1 GWe condenser needs far more (condenser air in-leakage 10 scfm, section 3), so the shells scale up to the 1.4 m and 0.9 m used here.
  **Skid 4 m wide x 10 m long x 4 m high**: inter-condenser 1.4 m diameter x 6.2 m long (2:1 dished heads, water box 0.9 m, saddles); after-condenser 0.9 m x 4.5 m; first-stage
  ejectors 3.5 m long (0.36 m steam chest and a 0.24 m maximum diameter converging-diverging diffuser), second stage 2.5 m (0.17 m); suction manifold 0.44 m
  with isolation valves; motive steam header 0.41 m on columns with branch drops and block valves; relief valve, gauges, service platform with caged ladder
  (yellow trim), control cabinet. Flanges: air 0.5 m bore (the Air Line's own), steam 0.41 m bore (the MSIV and bypass valve flange).
- *CAR pump.* A condenser exhauster is a two-stage liquid-ring vacuum pump with motor, liquid-gas separator and seal-water heat exchanger on one baseplate
  (Nash condenser exhauster packages, Kenflo 2BW4; the AREVA EPR DCD 10.4.2 describes two electric-motor-driven two-stage liquid-ring exhausters with seal-water
  coolers on the closed cooling water). Manufacturer complete sets run from 0.8 x 0.4 x 0.4 m (small) to 5.5 x 3.6 x 3.4 m (large 2BE sets). **Package 3 m wide x 5 m long x 3 m high**:
  motor 0.9 m diameter x 1.8 m, coupling guard, pump drum 1.1 m x 1.35 m, horizontal separator 0.86 m x 3.4 m, seal-water cooler 0.44 m x 2 m, suction 0.5 m air line.
- *Off-gas holdup bed.* Real charcoal adsorbers: ABWR tier 2 DCD (NRC ML110040284) 15.0 m tall x 2.5 m outside diameter (27,200 kg charcoal), guard bed 5.0 m x 2.2 m;
  GE BWR/4 course text (NRC ML11258a351) 26 ft (7.9 m) tall tanks in two trains of five; a patent describes 6 ft x 20 ft delay beds (US5596613). **Plant 8 m wide x 6 m deep x 9 m high**:
  four adsorbers 1.8 m x 6 m shell (7.7 m overall) on skirts with manways, pipe rack, catwalk and caged ladder, behind them the recombiner, preheater, cooler,
  separator, dryer (with refrigeration unit) and guard bed skid (vessels 0.5 to 1.1 m).
- *Fission gas recovery station.* No standard product (it is a game machine). Modelled after a shielded hot cell with a fuel transfer sleeve and a gas processing skid
  (cold trap, dry vacuum pump, compressor, three krypton/xenon cylinders). **7 m wide x 5 m deep x 4 m high**: shielded cell 3.4 x 3 x 2.75 m with a viewing window, manipulator sleeves, roof rail,
  control cabinet.

**How the player builds each one.** One item each, same ids as before. Aim at the floor and place: the item fills the machine's space around the clicked block, facing the
player (front = discharge / outlet side), when the whole space is free and permitted (a green outline of the space shows while it is held, red when blocked); otherwise
nothing is placed. The clicked block is the controller (SJAE: under the inter-condenser; CAR: under the pump). Flanges: SJAE suction on the back at 2.5 m, discharge on the front at 1.5 m, steam on top at 4 m; CAR suction on the back at 2.5 m, discharge on the front at 1.5 m;
bed inlet on the back at 1.5 m. A pipe run meets a flange exactly: the flange cell's collision reaches the face and the sealing face is on the cell edge (checked by a GameTest). The
station and the CAR take power, items and (Mekanism) gas on any block of the machine; right-click any block opens the machine's screen on the controller (CAR: readings and the Stop / Start switch; SJAE: readings only; bed: activity, gases held and the recombiner switch; station: progress, gas held and a button that takes the assembly out), and a sneak-right-click does what a click did before the screens (CAR: start or stop; SJAE: the one-line readout; bed: switch the recombiner; station: take the assembly out). Breaking any block removes the whole machine and drops one item.

**Migration (my choice).** The old block ids are the controllers. A block gained two properties, `formed` (default false) and `cell`. A saved old block loads with `formed=false`: it is the old compact
one-block unit, with its old model, ports and behaviour, nothing vanishes. Right-clicking a compact unit with its own item rebuilds it in place at full size (same facing, same block entity and contents, the item is not used up
because the compact block is the one given up), when the space is free; otherwise it says so and changes nothing. New block entity keys: none.

**Cost of cells.** Cells carry no block entity (the cell number is in the block state, so a cell finds its controller from its own position and facing). The bed is the biggest (320 cells).
