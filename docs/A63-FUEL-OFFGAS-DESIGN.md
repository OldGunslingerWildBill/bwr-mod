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
