# Turbine auxiliaries: lube oil, turning gear, generator cooling

A turbine-generator needs more than steam. Bearings need oil while the shaft turns, a hot rotor must be rolled slowly after a
shutdown or it bows, and a 1,500 MW generator must have its winding cooled. These are the machines that do that. All the
numbers are game calibration, not a manufacturer's curves. The physics is `dev.bwr.core.turbine.TurbineAux` (pure functions,
`TurbineAuxTest`); the train step is `dev.bwr.mod.power.TurbineAuxTrain`.

Since alpha.59 the oil can also be **piped**: a brown Lube Oil Pipe, a Lube Oil Valve (a gear-operated hand valve, 12 positions), and oil ports on the
tank, the shaft-driven pump, the filter housing and every turbine and generator section (see *Lube oil piping* below). Everything
described before that section is still true for a train with no oil pipe on it.

**House rules, as everywhere in the mod.** Nothing acts on its own. A pump runs when you switch it on, the turning gear engages when
you engage it, and nothing trips the turbine or sheds load when an alarm reads: the alarms are readings for your panel, your
annunciators and your computer. Skids have no ticker; the shaft train steps them once a tick, so a skid with no train does nothing.

## What you build

| Block | Where it goes | What it is |
| --- | --- | --- |
| **Turbine Main Oil Tank** (`main_oil_tank`) | Against any section of the train, on any face of the section | 20,000 L of turbine oil, the **AC auxiliary oil pump** (FE on the side and bottom faces), the **emergency DC oil pump** (FE on the top face: wire a battery), the **oil cooler** (cooling water in on the left flange, warmed water out on the right, seen from the front) |
| **Turbine Shaft-Driven Main Oil Pump** (`shaft_oil_pump`) | On the **free shaft end of the generator**, coupling (its back) toward the generator. It turns to face the right way when you place it there | Driven by the shaft: no oil at standstill, full delivery at 90 % of rated speed. It draws its oil from the Main Oil Tank of the same train |
| **Generator Cooling Skid** (`generator_cooling_skid`) | **5 blocks wide, 3 deep, 2 high** (see *The full-size Generator Cooling Skid* below). Its back row against the generator, best across the generator's free end; any of its blocks against a generator block counts | A stator cooling water unit and a hydrogen station on one skid: the **stator water pumps** (FE on any face of any of its blocks but the two flange faces), a **hydrogen** charge for the casing (Hydrogen Cylinders on any of its blocks), and the **coolers** (cooling water in and out on the two flanges of its left end) |
| **Turning gear** | Built into the generator: a switch, no block | See below |
| **Oil Filter Housing** (`oil_filter_housing`) | **3 blocks wide, 3 high, 1 deep** (see *The full-size housing* below; the block you aim at is its bottom middle). **Directly against a Main Oil Tank** (see Oil filtration below): its back on the tank, on any side of the tank; **or in-line in a Lube Oil Pipe run on a tank's return line** (between the sections' bearing drains and the tank's return port; on a supply run it passes the oil and filters nothing) | A **duplex** full-flow lube oil filter: **sides A and B**, one Oil Filter Cartridge each, and a **transfer valve** that picks the side in service so the other can be changed while the plant runs (below). It filters the tank's oil. It is not on the shaft train and needs no power |
| **Lube Oil Pipe** (`lube_oil_pipe`) | Between the oil ports of the equipment (see Lube oil piping below) | A brown, small-bore pipe: a network of its own that never joins a water or steam pipe. Crafted from iron nuggets and brown dye (6 pipes); **with Mekanism** steel nuggets (MEKANISM-RECIPES.md) |
| **Lube Oil Valve** (`lube_oil_valve`) | In-line in a Lube Oil Pipe run | A gear-operated hand valve: a side handwheel and, on top, a **valve limit switch box** whose drum under a clear dome shows SHUT or OPEN; 12 positions, so it throttles. Crafted from 4 iron, a lever, redstone and 2 Lube Oil Pipes; **with Mekanism** steel, a basic circuit in place of the redstone |
| **Lube Oil Conditioner** (`lube_oil_conditioner`) | Bolted against a Main Oil Tank, or piped to its suction outlet and fill connection (see Oil cleanup below) | A side-stream **centrifuge and vacuum dehydrator** on FE. Running, it cuts the oil's degradation to 30 %; with a clean filter cartridge too, a 20,000 L tank lasts about one refuelling cycle (8.5 days). Crafted from iron, glass, 2 Lube Oil Pipes, a hopper and redstone; **with Mekanism** steel and a basic circuit |
| **Feed Pump Turbine Auxiliary Oil Pump** (`rft_aux_oil_pump`) | Piped between a Main Oil Tank's suction outlet and a feed pump turbine's oil supply connection (see *The feed pump turbine on the main oil system* below) | The AC oil pump of a Turbine-Driven Reactor Feed Pump, a real-size pump set two blocks wide (pump cell and motor cell, TURBINE-DRIVEN-PUMPS.md, *The auxiliary oil pump set*): 15 kW of FE on the motor cell or on any face of the pump cell but its two flanges, started and stopped by you. Not on the shaft train |
| **Oil Filter Cartridge** (item) | The housing's slot: by hand, a hopper or a pipe, or in its screen | The filter element. Crafted from four iron ingots, four paper and white wool; **with Mekanism** four steel ingots, four paper and an HDPE sheet |
| **Turbine Oil Drum** (item) | Right-click a Main Oil Tank | 1,000 L of oil. A drum that does not fit is not poured. Crafted from coal and an iron ingot; **with Mekanism** from four Turbine Oil Cans (made in a Pressurized Reaction Chamber) and a steel ingot, see [MEKANISM-RECIPES.md](MEKANISM-RECIPES.md) |
| **Hydrogen Cylinder** (item) | Right-click a Generator Cooling Skid (any of its blocks) | 5 kg of hydrogen (the casing holds 20 kg, 30 psig). A cylinder that does not fit is not emptied. Breaking the skid drops its hydrogen as whole cylinders (a part cylinder is lost); breaking a Main Oil Tank drops its oil as whole 1,000 L Turbine Oil Drums |

A skid joins the train the moment it stands against it (or the section is set down against it); the module keeps the link in its save.
Several tanks or skids on one train add up: more oil, more pumps, more cooling. Cooling water comes through ordinary High-Pressure
Water Pipe; the flanges take it exactly as the condenser's do.

## Lube oil and the bearings

**Oil pressure is the sum of what the running pumps deliver.** Each pump delivers a share of the flow the bearings need at rated speed:

| Pump | Delivers | Runs when |
| --- | --- | --- |
| AC auxiliary pump | 70 % | switched on and the AC bus has 5,598 FE/t (75 kW) |
| Emergency DC pump | 45 % | switched on and the DC bus has 2,239 FE/t (30 kW) |
| Shaft-driven pump | `(speed / 90 % of rated)^2`, at most 100 % | the shaft turns, and the tank has oil |

Header pressure is 25 psig at exactly the flow needed (capped at 120 %). A pump draws from the tank, so it delivers nothing from an
empty one (the suction falls off under 5 % level). The bearings need a flow of `0.4 + 0.6 x speed/rated`, and the **oil film** is the
delivered flow over the need, 0 to 1.

- **Start-up needs the AC pump.** At 30 % speed the shaft pump alone gives a film of 0.19. The AC pump carries the shaft until the
  shaft pump takes over near speed. The AC pump alone cannot carry a shaft at full speed (a film of 0.7), and neither can the DC pump.
- **The DC pump is the emergency pump.** On a coasting shaft (the existing shaft model coasts for hours) it holds the film; at speed
  it does not. It does not start by itself: switch it on from the screen, a panel or a program when the AC bus fails, or leave it on.
- **Bearing temperature** relaxes toward the oil temperature plus a friction rise (28 K at rated speed, growing as `speed^1.2`), time
  constant 90 s. A missing film multiplies the rise by up to 61 and replaces the oil by room air. **No oil pressure while the shaft is
  rolling above about 15 % speed: bearing metal passes 115 C within about 15 s and the shaft takes bearing damage, 1.2 % a second per
  60 K above 115 C.** That damage is the turbine's existing shaft damage (the counter overspeed and wet-steam wear add to); there is no
  second model. Alarm at 100 C. **Past 300 C (about a minute at rated speed) the oil left in the bearing's housing catches fire** (200 L
  out of the tanks), and running pumps then feed the fire: see Turbine fires in [TURBINE-MAINTENANCE.md](TURBINE-MAINTENANCE.md). A train
  whose tanks hold no oil has nothing to burn. **You hear and see it coming:** over 115 C the bearing wails, louder as the damage builds,
  and its housings smoke (TURBINE-MAINTENANCE.md, *A running hall*); sound and smoke only, nothing acts on them.
- **Hot oil.** Oil temperature is bearing heat (3 MW at rated speed) minus the cooler and 15 kW/K to the hall, over the oil's thermal
  mass. The cooler is a 150 kW/K exchanger on 20 kg/s of cooling water: with 13 C water the oil settles near 50 C, with no water it
  keeps climbing (about 0.17 K/s at 10,000 L). Hot oil lifts the bearing temperature one for one, so a failed cooler takes minutes
  to hurt where no oil takes seconds. Alarm at 65 C.
- **Oil is consumed.** A pumped tank loses `0.9 L/s x (pressure / 25 psig)`, doubling with every 15 K above 50 C (it oxidises and
  thins): a 1,000 L drum lasts about 18 minutes at rated speed, a full 20,000 L tank about six hours. **An Oil Filter Housing with a
  cartridge in it makes that ten times longer** (Oil filtration, below). Refill it with Turbine Oil Drums (with Mekanism installed, keeping a train supplied is a production chain: MEKANISM-RECIPES.md). Alarm under 30 % level.

## Oil filtration

Real turbine lube oil is hardly ever "used up". It is **degraded**: water gets in, particles wear off the bearings and the oil's own
oxidation products build up, and a charge that is not conditioned is drained and replaced in months. A **full-flow filter** in the
pump discharge with a **side-stream conditioner** keeps the same charge in service for years. The game's "oil loss" is that degradation
(plus the small leak), so the filter is modelled as what it does to the loss, and the player's cost is the cartridge.

| Quantity | Value | Why |
| --- | --- | --- |
| Loss through a clean cartridge | **0.1 of the unfiltered loss** (`OIL_FILTER_FACTOR`) | "A lot longer", the owner's words: ten times. At rated pressure and 50 C a 1,000 L drum lasts **3.1 hours** instead of 18.5 minutes, and a full 20,000 L tank **62 hours** instead of 6.2 |
| Cartridge life | **30 hours** at rated pressure and 50 C oil, as the first stage on a plain train (`FILTER_LIFE_S`; it was 6 h) | The owner: the standard filter "at least over 24 or more", the coarse about 48 (below). About ten drums of filtered running (9,720 L), roughly half a charge of oil's filtered life (62 h): a change about twice per charge, at the same bench visit as a refill. The unfiltered loss over those thirty hours would have been 97,200 L |
| What loads it | the header pressure (`pressure / 25 psig`) times `2^((oil C - 50) / 15)` for oil above 50 C | the same two terms as the oil's own loss: dirt comes with the flow, and hot oil oxidises faster. Oil at 65 C loads it twice as fast; a tank nobody pumps loads nothing |
| Differential pressure | `3 + 17 x load^2` psid: 3 clean, 12 at 73 % full, **20 when full** | real elements are flat while clean and climb as they fill. A change is due at **12 psid** (a little over a quarter of the life left); the bypass valve opens at 20 |
| Full, or the slot empty | the **bypass opens**: the factor is 1 | the oil goes round the element, so loss and degradation are **today's rate again**. A housing with no cartridge is the same as no housing |

A cartridge is not cleaned. Taking it out gives back **the same item as a used cartridge** (a data component, `bwr:oil_filter_load`,
0 clean to 1 full; a clean one carries none and stacks with new ones), which remembers exactly how full it is and goes back where it
left off. A spent one is just a spent one (its bar and tooltip say so). There is no scrap return. Changing it is the only reset: take
the old one out of the slot and put a new one in.

**No extra harm from an unfiltered or bypassed oil.** The bearing laws are made of film, temperature and speed, and oil with no cartridge,
a spent one or the bypass open is the plant as it has always run (the oil's default cleanliness), so it costs the oil and nothing else.
What does cost the bearings is oil that is *dirtier than that*, which only a coarse cartridge on its own (and nothing else) brings:
see *Cartridge grades* below, where that is a small, slow, visible cost.

**What it does not do.** A loaded cartridge does **not** lower the header pressure (a real discharge has a relief and a regulator that
hold it), and it does not change the oil film, the bearing temperature or the fires. The oil fire laws (`TurbineFire`) are unchanged.

### The housing: how it attaches and how it is changed

- **Mounting.** The housing is bolted **straight against a Main Oil Tank**; it needs no power, no water and no train. It faces away
  from the tank (placing it turns its back to an adjacent tank). Its tank is the one on its **inlet face** (the back), else any tank it
  stands against. A tank uses the first housing against it that has it as its tank, so a second housing on one tank does nothing, and a
  housing next to no tank filters nothing (its screen says so). Nothing is stored for this: the tank finds its housing by looking at
  its six neighbours in its oil step, never loading a chunk, so it survives any rebuilding.
- **Flow axis.** The housing has an **inlet face** (the back, `TurbineAuxBlock.oilInFace`) and an **outlet face** (the front,
  `oilOutFace`), with a round flange on each in the model. The rule that decides which tank a housing serves is in **one place**
  (`TurbineAuxBlockEntity.tank()`, with `oilFilter()` the tank's side of it). Bolted on a tank it is as described here; **in-line on a
  tank's return line** (see *Filters belong on the return line* below) the tank is the one whose **return** port the run from the housing's
  outlet leads to, and the tank's filter is the housing nearest the tank, entered by its outlet face. Direct contact comes first. A housing on
  a supply run (its pipes lead to a pump's discharge or a bearing supply), or put in backwards, serves no tank: its screen says "not on a return
  line", `on_supply_line` is a signal and `onSupplyLine` a computer field.
- **The slots.** Right-click the housing with a cartridge to put one in the side **out of service** when that is empty (the canister in service
  is under pressure and is never opened, even empty: with the side out of service full, open the screen). Right-click with nothing on a side face to open its screen (two slots, A and B, a transfer button and the player's inventory;
  shift-click works); the transfer valve is the **A/B selector switch on that screen**. **Hoppers and pipes may put a cartridge into the empty slot of the side
  out of service, on any face, and can take nothing out**: nothing is pulled out for you. Breaking the housing drops both cartridges with
  their loads. Everything about the two sides is in *The duplex filter* below.
- **No ticker.** The housing has none. The Main Oil Tank's own oil step, which the train calls once a tick, loads the cartridge by the
  oil that flowed.

### The duplex filter: sides A and B and the transfer valve

Plants change a filter **with the plant running**: a duplex filter has two canisters and a **transfer (changeover) valve** that
puts one in service while the other is isolated and opened. The Oil Filter Housing is one.

- **Two slots, A and B**, one Oil Filter Cartridge each, and a **transfer valve** (a lever on the changeover valve, between the
  canisters) that picks the side in service, worked from the screen's switch. Side A is the one on the left seen from the front (the outlet side). The model shows it:
  a red lever leaning at the canister in service, a **green band and lamp on the canister in service and an amber one on the other**,
  a big A and B, and the **lid of the canister out of service standing open when its slot is empty** (open for a change). The lever is
  a position indicator: the block is not clicked to throw it.
- **Only the side in service filters and loads.** The side out of service is not in the flow: its cartridge does not load, and it
  can be opened and its cartridge changed while the turbine runs, with the oil never going round the filter.
- **A cartridge cannot be taken out of the side in service.** The realistic rule is the one chosen: the canister is under
  pressure, so the screen's slot for the side in service gives nothing up (and shift-click leaves it), and the game never opens the
  bypass for you by letting one out; **throw the transfer valve first**, then change the other side. An *empty* side in service
  can be filled (it was running on its bypass), and putting a cartridge in the other side is always allowed.
- **Throwing the valve.** By hand: right-click the housing on **any face** and the screen opens (or, with a cartridge in hand, it goes into
  the side in service if that is empty); the transfer valve is the **two-position A/B selector switch** on the screen (a recessed plate with
  an A and a B at its ends and a knob with a pointer at the side selected; click the other end or the knob, or Enter or Space on it when
  it is focused). Nothing on the block itself is clicked: the lever on the model only shows the position. By **redstone**: power selects side B,
  losing it selects side A, and only a change of the power counts (the same convention as the Lube Oil Valve). By **signals** and
  **CC** (`selected_side`, `setSide("A"|"B")`, `transfer()`). Transferring to an empty side is allowed and runs the oil on the bypass.
- **The side in service is locked completely.** Opening an in-service canister would spray oil everywhere, so by hand, from the screen
  (the slot takes nothing, shift-click moves nothing into it) and from a hopper or pipe **even an empty side in service takes no cartridge** (it
  is running on its bypass, which is the realistic reason to change over). **Right-click with a cartridge** fills the side out of service when it
  is empty, otherwise the housing says so; the way to put the first cartridge into a new housing is to fill the other side and **throw the
  selector** to it. Takes nothing out of either side by automation.
- **Hoppers and pipes** see the two slots, A and B, and may put a cartridge into the **empty slot of the side out of service** and **take
  nothing out of either**.
- **Readings.** Everything the housing, the tank and the train read (`filter_life`, `filter_dp`, `filter_bypass`, the alarm, the
  screen's meter) is the side in service; the housing's signals and CC also give each side's cartridge, life, pressure drop and
  change-due, and the selected side.
- **Old saves.** A housing saved with one cartridge loads it into **side A with A in service**. `Cartridge` is side A's key as it
  always was; `CartridgeB` is written only when B holds one, `SideB` only while B is in service, `Powered` only while the redstone
  reading is powered. The block state (`side_b`, `off_open`, drawn by the model) is brought up to date by the tank's next step or when
  the screen opens. Breaking the housing drops both cartridges with their loads.

### The full-size housing: 3 wide, 3 high, 1 deep

The Oil Filter Housing is a real-size duplex filter skid: **three blocks wide, three high and one deep** (nine cells), like the
mod's other full-size machines (`BigMachineBlock`'s way: the block state has `formed` and `cell`, one controller cell holds the block entity,
the model is drawn once from the controller, every cell answers for the housing, and breaking any cell removes all of it). The block is
`power.OilFilterHousingBlock`: still a `TurbineAuxBlock` of kind `OIL_FILTER` with the same id, block entity, screen, signals and computer
face, so nothing else about the housing changed.

- **Why upright and one deep.** A duplex filter is two vertical vessels side by side with the transfer valve between them, so it is wide
  and tall and thin: 3 wide (two 0.76 m vessels 1.70 m apart, 2.69 m over all), 3 high (the covers are 2.14 m up and stand open to 2.75 m; the vent
  crossover is at 2.45 m) and 1 deep (a 0.76 m vessel and its two flanges). It stands flat against a wall or against the tank and takes one
  block of floor depth in an oil room.
- **The controller is the bottom middle cell**, and it carries **both oil flanges** at its pipe centre: the **inlet on its back**, the
  **outlet on its front**. So the piping rules above are word for word those of the one-block housing, applied to that cell: a Lube Oil
  Pipe joins the housing on those two faces only (no other cell takes a pipe), in-line the run goes straight through the bottom middle
  cell, and `OilLineNetwork` sees one conduit where it always did.
- **Back on the tank.** Bolted on, the **inlet flange (the back of the bottom middle cell) stands on the tank**: aim at the block behind
  the tank and the housing turns its back to it. Its tank is, in order: the tank on the inlet flange; the tank whose return port its
  outlet run leads to; else **any tank that touches any cell of the housing** (a tank beside it or behind another cell). The tank finds a
  housing through whichever cell it touches (`TurbineAuxBlock.housingAt`). One rule, in the same two places as before
  (`TurbineAuxBlockEntity.tank()` and `oilFilter()`).
- **Placing it.** The item shows a **green outline** of the nine cells around the block you aim at (red when something is in the way), and
  a placement that does not fit is **refused with a message** ("Not enough room: the Oil Filter Housing is 3 wide, 3 high and 1 deep,
  around the block you aim at (its bottom middle)"). Nothing is placed and no block is replaced.
- **Any cell is the housing.** Right-click any cell for the screen or to put a cartridge in; a hopper or a pipe on any cell reaches the two
  slots (same rules); redstone on any cell throws the transfer valve; a panel link or a computer on any cell finds the housing.
- **Breaking any cell** removes the whole housing and drops **one Oil Filter Housing and both cartridges with their loads**.
- **What the model shows** (the block state of the controller cell, as on the one-block housing): the **transfer valve's red lever
  points at the vessel in service** (A on the left seen from the front, B on the right; an A and a B on the valve's position plate), the vessel in
  service has a **green band and lamp** and the other an **amber** one, a big **A** and **B** on the vessels, and the **cover of the vessel
  out of service stands open on its hinge, swing bolts dropped, when its slot is empty**.

**Old saves: the one-block housing is kept as it is.** A housing placed before this is the block state `formed=false`, which is the
block's default state, so a saved world loads it with no conversion: it keeps its place, its facing, **both cartridges with their
loads, the side in service and the redstone reading**, draws its old one-block model, and filters exactly as it did (bolted or in-line;
every earlier test still runs against it). It **cannot be placed any more** (the item places the full-size housing). **Right-click it
with an Oil Filter Housing item to rebuild it at full size in place**: the old block becomes the bottom middle cell, so its block
entity is the same object (cartridges, loads, transfer valve untouched), its tank and its pipes stay connected, and the item is not
used up. It needs the block on each side and the two rows above free; if they are not, it says so and **stays the working one-block
housing**. Nothing is ever converted by itself, and no block or cartridge of a player's is deleted. (Migrating by itself on load was
rejected: the eight cells around an old housing are usually pipes, walls or the tank's own neighbours.)

### Cartridge grades, and housings in series and in parallel

Plants do not use one kind of element. A **coarse** element passes a lot of oil and catches only the big debris; a **fine** one catches
nearly everything but passes less, so it goes **behind** a coarse one (the coarse stage takes the load that would fill the fine one) and
a big train needs **four fine housings side by side** (a fine element passes only 0.3 of a train's rated oil flow). The mod has three grades of the **Oil Filter Cartridge**, one item each:

| Grade | Item | Band on the item | Captures (large / fine particles) | Passes at most (a train's rated flow = 1) | Clean pressure drop | Life against a standard one |
| --- | --- | --- | --- | --- | --- | --- |
| **Coarse** | `oil_filter_cartridge_coarse` | green | 90 % / 10 % | 3.0 (more than every pump together) | 1 psid | **48 h** (1.6 times) |
| **Standard** | `oil_filter_cartridge` | none (as it always was) | 99 % / 65 % | no limit | 3 psid | **30 h** |
| **Fine** | `oil_filter_cartridge_fine` | blue | 99.9 % / 98 % | **0.3** clean, falling to 0.075 as it fills | 8 psid | 0.7 of the standard's: about 20 h |

**Cartridge lives** (the owner's: "the coarse filter should last about 48 hours and the standard filter at least over 24 or more"), at rated
pressure and 50 C oil as the **first stage on a plain train**: standard **30 h** (`FILTER_LIFE_S` = 108,000 s), coarse **48 h**, fine **19.8 h**
(0.7 of the standard's, the ratio kept: a fine element is a tight medium that fills faster than a standard one, and it still makes sense at
30 h; it also catches slightly more of what reaches it, so it loads 6 percent faster, hence 19.8 and not 21). The coarse element catches
less of what reaches it than the standard one (it holds 0.83 of its load), so its life factor is 1.6 x 0.83 = 1.33 and the 48 hours come out
of the loading law (`TurbineAux.LIFE_FACTOR`, `COARSE_LIFE_RATIO`). Everything else is as it was: what each captures, the flow it passes, the
loss factors, the loading with heat and pressure, and the protection of a fine element behind a coarse one (it still loads about 0.22 times as fast).

Each grade also leaves its **own share of the oil's loss** (`OIL_FILTER_FACTORS`, the clean cartridge in service): **coarse 0.2**, **standard
0.1** (the cartridge as it always was, unchanged), **fine 0.03**. The owner's words: fine filters stretch the oil life a lot further, but cannot
handle much flow, so it takes a lot of them to be effective. 0.03 is chosen so that a fine element alone is worth what a standard cartridge
**and** a conditioner together are (a 20,000 L tank lasts 206 h, 8.6 days, of running: a fine element takes out the oxidation products and the
particles that make the oil need replacing; the conditioner takes the water): with a conditioner too the fine arrangement lasts 680 h, **28
days**, well beyond a fuel cycle. Coarse is 0.2 (five-fold), weaker than the standard. A full cartridge, an empty slot, or none leaves all of
the loss (the bypass).

**The standard cartridge, the default cleanliness and no cartridge are the plant exactly as it was**: its pressure drop, load rate, life,
oil factor and (not) limiting the flow are the old laws to the bit, the oil sits at its default cleanliness and nothing below changes
a number. Only the new grades, a conditioner or bearing debris move anything; a test pins the standard path.

**The rating, and why this is a beta rating.** Filter elements are rated by the **beta ratio** of a multipass test,
`beta_x(c) = upstream particle count / downstream count` at particle size x micrometres, and its efficiency `1 - 1/beta`. The grades are
given the usual ratings: coarse `beta10(c) = 10` (90 %) and `beta5(c) = 1.1` (10 %), standard `beta10(c) = 100` (99 %) and
`beta5(c) = 2.9` (65 %: a 10 micrometre absolute element), fine `beta10(c) = 1,000` (99.9 %) and `beta5(c) = 50` (98 %: a 3 micrometre
absolute element). Two particle classes stand for the oil's contamination: the **large** ones (over 10 micrometres: the metal debris of
bearings and gears, which are most of what loads an element) and the **fine** ones (3 to 10: early oxidation products and silt, which
are many by count). `TurbineAux.CAPTURE_LARGE` and `CAPTURE_FINE` are those two columns; `passLarge` and `passFine` are what is left.
In a real plant the cleanliness is reported as an ISO 4406 code (a count of particles over 4, 6 and 14 micrometres per millilitre);
the game keeps a single **cleanliness index**, 0 clean to 1 filthy, that maps onto it roughly as 0.2 = 17/15/12, 0.4 = 19/17/14,
0.6 = 21/19/16, 0.8 = 23/21/18 and 1.0 = 25/23/20.

**Cleanliness.** A Main Oil Tank's oil has a cleanliness. Its **default is 0.2** (ISO 17/15/12, what a standard 10 micrometre element
keeps a plant's oil at), and it sits there for ever in any plant that has only standard cartridges, none, or a bypassed one. The oil
**follows what the filter stages leave** with a two-hour time constant (`CLEANLINESS_TAU_S`): the target is `0.2 x (0.6 x large +
0.4 x fine) / 0.146`, where *large* and *fine* are the shares of the particles that get past every stage (the product along a series
of housings, the flow-weighted mean over branches in parallel) and 0.146 is what the standard grade leaves. A **running conditioner**
takes a further 20 % of the large and 80 % of the fine ones (`CONDITIONER_PASS_LARGE`, `CONDITIONER_PASS_FINE`: a centrifuge and a
vacuum dehydrator are good at fines and water and poor at big debris). It is saved (`OilDirt`) **only when it is not the default**.

**Dirty oil costs.** Only the **excess** over the default counts, so cleaner than the default earns nothing (a fine cartridge keeps the
bearings no healthier than a standard one, it keeps the oil clean for a coarse one's worth less). Per unit of excess:

- the oil **degrades faster**: the tank's loss is multiplied by `1 + 1.5 x excess` (a coarse-only train is at x1.56 on top of its weaker 0.2: about 20 hours for a
  20,000 L tank, against 62 with a standard cartridge);
- the bearings **wear**: `0.2 percent of shaft damage per hour at rated speed` per unit (`dirtyOilDamage`), none at standstill;
- the shaft **vibrates** more: `2 mm/s` per unit at rated speed (`dirtyOilVibration`), on the turbine sections (the generator reads the
  worst of them).

The three numbers are small on purpose (a coarse-only train wears 0.075 percent an hour and shakes 0.75 mm/s more, against an alarm at
7.1): a slow cost that a screen shows and a tank or a program can watch (`oil_cleanliness`), not a surprise. Bearing wear does not put
debris back in the oil (a feedback was considered and left out: it is a runaway the brief did not ask for; `cleanliness_step` has the
term and a test pins it).

**Filters belong on the return line.** The owner's loop is *pump (shaft-driven, AC or DC) -> bearings -> bearing drains -> **filters** -> oil
tank -> back to the pump*: every pump's oil passes the bearings and drains back, so the filters are between the sections' drain ports and the
tank's return port, and **all** the oil is filtered there, the shaft pump's included. A housing on a **supply** run (the discharge, or a header to
a bearing supply) is a pipe: it passes the oil and filters nothing. A housing **bolted on the tank** counts as on the tank's return inlet
(the last stage before the tank), so bolted setups and old saves behave exactly as they did. Nothing about the oil system on a train with no
housing changes.

**Staged filtration on the return line.** The housings in the run from a tank's return port are read as a small graph (cached with the
run's survey, `OilLineNetwork.filterGraph`, rebuilt only when the run changes): the pipes and open valves join into junctions, each housing
entered by its outlet face from the tank's side is an edge from the junction at its inlet (the sections' side) to the one at its outlet (the
tank's side), the junctions that touch a bearing drain are the sources and the junction at the tank is the sink. Housings in a row are
**in series**; branches that leave a junction and rejoin are **in parallel**; a shut valve in a branch takes that branch out; a housing
entered by its inlet from the tank's side is backwards and a plain conduit. What each housing holds is read live every tick
(`OilLineNetwork.evaluate`):

- **flow**: the most that can go from the drains to the tank (a max-flow over the edges): the sum over parallel branches, limited by the
  tightest housing in each branch in series. A housing with no cartridge, a full one (its bypass is open) or a standard one is a pipe.
  **A return line that cannot pass the circulating flow backs up**, which is modelled as limiting it: the bearing oil flow is
  `min(pump delivery, supply-run capacity, return-line capacity)`, the supply run never limiting (housings there are pipes), so it is the
  smaller of what the pumps deliver and what the tanks' return lines pass (several tanks add; each section takes what the tanks its oil comes from
  pass); the pressure, the film and the flow alarms follow. Nothing limiting reads as unlimited, so a plant with no fine cartridge on its
  return line delivers what it did;
- **particles**: the share of large and fine particles that gets past, and for each housing the share that **reaches** it (a fine one
  behind a coarse one sees a tenth of the large ones) and the **share of the flow** that goes through it (two equal branches carry half
  each), which together set how fast its cartridge loads: `loading = pressure x heat x (grade life) x (what it captures of what reaches
  it) x (how dirty the oil is) x (flow share)`, one for the first standard cartridge on its own in oil at the default;
- a housing **bolted on the tank** is the last stage of the run, nearest the tank; the housings piped before it are its earlier stages. A run
  with no bearing drain on it, or a lone housing, is that housing (the old rule: the tank's first filter).

**What the tank's oil loss does.** The share of the loss that remains is the grade's own (coarse 0.2, standard 0.1, fine 0.03): the **lowest on
each way through the run** (the best stage counts; a coarse stage in front of a fine one is 0.03, not the product), and the flow-weighted
**mean over branches in parallel** (a fine one next to an empty branch is the mean of 0.03 and 1). The oil life follows it.

**An arrangement table** (a 20,000 L tank at rated speed, AC and DC pumps both delivering 1.15 of a train's rated flow, oil at 50 C and
rated 25 psig; the cartridge lives are for a train that is not held back and are approximate; "+ conditioner" is the running conditioner
(x 3.3, the 204 hour figure of the conditioner section for a standard cartridge); the housings are on the tank's return line):

| Arrangement | Oil settles at | Loss factor | Oil life, filter only / + conditioner | Extra wear, vibration | Return line passes | Flow to the bearings | Cartridge lives |
| --- | --- | --- | --- | --- | --- | --- | --- |
| No housing, or every cartridge out | 0.20 (default) | 1 | **6.2 h** / 20 h | none | no limit | 115 % good | none |
| One standard | 0.20 | 0.1 | 62 h / 204 h (8.5 d) | none | no limit | 115 % good | standard 30 h |
| One coarse | 0.575 | 0.2 | 20 h / 102 h | 0.075 %/h, +0.75 mm/s | 3.0 | 115 % good | coarse 48 h |
| One fine | 0.012 | 0.03 | 206 h (8.6 d) / 680 h (28 d) | none | 0.3 | **30 %** very low, held back | fine 20 h |
| 2 fine in parallel | 0.012 | 0.03 | 206 h / 680 h | none | 0.6 | **60 %** very low, held back | each fine 40 h |
| 3 fine in parallel | 0.012 | 0.03 | 206 h / 680 h | none | 0.9 | **90 %**, on the edge of the low-flow alarm | each fine 60 h |
| **4 fine in parallel** | 0.012 | 0.03 | **206 h (8.6 d) / 680 h (28 d)** | none | 1.2 | **115 %** good | each fine 79 h |
| Coarse then one fine | 0.010 | 0.03 | 206 h / 680 h | none | 0.3 | **30 %** very low, held back | coarse 48 h, fine 91 h |
| **Coarse then 4 fine in parallel** | 0.010 | 0.03 | **206 h / 680 h** | none | 1.2 | **115 %** good | coarse 48 h, each fine 363 h |
| Standard then 4 fine in parallel | 0.004 | 0.03 | 206 h / 680 h | none | 1.2 | 115 % good | standard 30 h, each fine 1,316 h |

A coarse cartridge alone is the arrangement that costs something (the oil is dirty, so it wears, shakes and degrades 1.56 times as fast on top of
its weaker 0.2), and a running conditioner makes the dirt cost nothing (coarse then conditioner settles at 0.164, under the default): the
conditioner takes the fines a coarse element lets by. **One fine housing on a whole train starves it** (a film of 0.3 puts a bearing at the
600 C ceiling and wears it at 3.6 percent of the shaft's life a second once it is hot): that is what the low-flow alarm is for, and the cure is
more fine housings in parallel (four) or a coarse or standard cartridge in service. **The cost of the long life is housings and pipework**:
four fine housings, each with its own valves, and a coarse stage in front so that they last.

### Old saves and what is unchanged

A tank saved before the filter existed has no housing and **loses oil exactly as it always did** (`oilLossLitres(psig, oilC, dt)` is
unchanged, and a test checks the tank against it tick by tick). The housing, cartridge and menu are new ids; the tank, the train and
the power modules save no new key. A housing saves `Cartridge` (the item with its load) **only while it holds one**. Trains with no oil
tank are unaffected, and the `-PbwrNoCC` and `-PbwrNoMekanism` runs play the same game.

## Oil cleanup: the Lube Oil Conditioner

Filters only get so much (a clean cartridge makes the oil last ten times as long, 62 hours for a 20,000 L tank). A plant keeps its
oil in service far longer with a **side-stream oil cleanup plant** (a lube oil conditioner): a **centrifuge** (a disc stack that takes
out the particles and the free water) and a **vacuum dehydrator** (a heated column under vacuum that takes out the dissolved water and
gas), taking a small stream out of the tank and returning it cleaned. The **Lube Oil Conditioner** (`lube_oil_conditioner`) is that skid.

- **Connections.** Oil in on its **back** flange from the Main Oil Tank's **suction outlet** (below the tank), cleaned oil out on its
  **front** flange to the tank's **fill connection** (on top): two runs of Lube Oil Pipe, which may carry valves (a shut valve in
  either run cuts the stream). It may also be **bolted directly on the tank**, on any face, as the housing is, and then needs no pipe.
  The rule that decides which tank it serves is in one place (`TurbineAuxBlockEntity.conditionerTank`): the tank on its back, else the
  tank whose suction outlet its inlet run reaches *and* whose fill connection its outlet run reaches (it draws from the tank and returns
  to the same tank), else the first tank against any other face. A tank is fitted with one conditioner. It is not on the train.
- **Power.** It runs on **FE on any face but its two oil flanges** and draws **11 kW** (821 FE/t, `TurbineAux.CONDITIONER_W`) while it
  runs: a centrifuge, a vacuum pump and a heater for a 20,000 L system. You **start and stop it** from its screen, a program or a
  panel; nothing starts it for you. It has no ticker: the tank's oil step, which the train calls once a tick, steps it, so a skid with
  no train ticking does nothing.
- **What it does.** Running (switched on, with the FE for the tick, the tank holding oil and oil able to pass: bolted on, or both runs
  open) it leaves **30 %** of the oil's degradation (`CONDITIONER_FACTOR` = 0.3026). The filter's own factor (a tenth with a clean
  standard cartridge in service; 0.2 coarse, 0.03 fine) is separate and **the two multiply**: the filter protects the bearings, the conditioner keeps the oil itself healthy.
  It does not change the header pressure, the film, the bearing temperature or the fires, and it does not slow the cartridge's loading
  (the cartridge keeps its modest factor and its thirty hours).
- **Losing power or flow** (stopped, no FE, an empty tank, a shut valve or a cut run) **puts the oil back on the filter-only rate**,
  bit for bit: the tank's loss is the old law's times 1.0.
- **No consumable.** A real coalescer element lasts about a year and is cheap, but a change every few hundred hours of play would be a
  chore the owner did not ask for, so the conditioner has **none**: its cost is the skid, its FE and your attention to the switch.

### How long the oil lasts: the rule, and what "a refuelling cycle" means here

**The rule: with the cleanup plant running and a clean cartridge in service, a full 20,000 L tank at rated turbine speed lasts about one
refuelling cycle, 8.5 real days (204 h) of running, so you top the oil up at the refuelling outage.** The owner's words: the reactor
usually gets refuelled every 7 to 10 days, so the oil would last that long; 8.5 days is the middle.

- **Time scale.** The mod has no constant for a fuel cycle's length. What it has is a convention for long laws: they run in **real
  running hours at 20 TPS** (game time, one game second a second), not Minecraft days: FUELS-AND-RODS.md says so for the breeding
  targets ("real running hours at 20 TPS, not Minecraft day/night cycles"), whose 72 to 240 hours are "matched to long fuel cycles";
  SPENT-FUEL-POOL.md does the same for decay heat ("the clock is the server's game time"), and RTG.md for isotope decay. The oil law
  already ran on it (62 h with a filter). So **8.5 days is 204 h of running at 20 TPS**, which sits inside that 72 to 240 h span.
- **The numbers** (`TurbineAux`, core `TurbineAuxTest` 15 and 16). `OIL_LIFE_CONDITIONED_S` = 204 h, and the conditioner's factor is
  *derived*, not chosen: `CONDITIONER_FACTOR = OIL_TANK_L / (OIL_LEAK_L_PER_S x OIL_FILTER_FACTOR x OIL_LIFE_CONDITIONED_S)` =
  20,000 / (0.9 x 0.1 x 734,400) = **0.3026**. At the rated header pressure (25 psig, the shaft pump alone at speed) and 50 C oil:

| Tank of 20,000 L | Lasts |
| --- | --- |
| no filter, no conditioner | 6.2 h |
| a clean cartridge in service | 62 h |
| the conditioner running, filter bypassed | 20.4 h |
| **a clean cartridge and the conditioner running** | **204 h (8.5 days)** |

  Hot oil degrades faster and a header held at more than rated pressure loses more, as the law has always said: with the AC pump also
  on the header is at 30 psig and the same tank lasts 170 h (7.1 days), still inside a cycle. **The header pressure is not regulated**: the
  pumps' pressures add (AC plus DC is 28.75 psig), the owner's decision ("that's just kind of logical"), so the conditioner is **tuned at 25
  psig, 8.5 days**, and **with the AC pump also running it is about 7 days**. Nothing caps or regulates the pressure.
- **Why 30 %.** A conditioner takes out what makes oil need replacing, but not the leak or the oil burned in the bearings, and it
  cannot make the oil last for ever; 30 % of the degradation with a filter's tenth is the 3 % that makes eight and a half days where a
  filter alone makes two and a half.

### The conditioner's screen, signals and computers

- **Screen** (the aux skid screen, kind 4): state (running, no power, no oil flow, stopped), the FE it holds, the share of the oil's
  degradation that remains, the tank's oil, a **Start/Stop** button. The **Main Oil Tank's screen** carries an *Oil conditioner* row.
- **Signals** on the conditioner: `attached`, `on`, `running`, `fe`, `degradation_factor`, command `on` (start/stop). On the tank:
  `conditioner`, `conditioner_running`. On every power module: `oil_conditioner_running` ("no signal" without a conditioner on the tank).
- **ComputerCraft: `bwr_lube_oil_conditioner`** on all six sides: `getStatus()` (`attached`, `on`, `running`, `supplyFE`,
  `degradationFactor`) and `start()`, `stop()`, `setRunning(bool)`; nothing else is writable. The tank's `getStatus()` carries `conditioner`,
  `conditionerOn`, `conditionerRunning`; the power modules' `oilConditionerRunning`.
- **Recipes** (both installs): 5 iron ingots (steel with Mekanism), a glass (the sight glass), 2 Lube Oil Pipes, a hopper (the
  strainer) and a redstone (a basic circuit with Mekanism, the skid's control). The blockstate is `facing` only; FE terminal and conduit are modelled.
- **Save keys.** `CondOn` only while switched on, `AcFe` only while it holds FE (the key the AC bus has always used).
- **Running lamp.** A small **green lamp** on the control box is lit while the conditioner **runs** (switched on, fed, oil passing) and dark
  otherwise, so a walk through the oil room tells at a glance. It is the block state `lit`, set by the same step that decides whether it
  runs; the lens is a separate part of the model drawn **full bright** (`emissive_ambient`) with a labPBR emission map, like the industrial
  lamps (LIGHTING.md), and the dark glass beside it has none. Pictures: the Blender previews `art/models/turbine_aux/lube_oil_conditioner_lit.png`, `lube_oil_conditioner_lit_close.png` and the dark `lube_oil_conditioner_close.png`; the pipe shots check on the client that the lit and dark states draw differently and that only the lit one has full-bright quads.
  The conditioner also cleans the oil of fines and water: with a running conditioner the oil's cleanliness target is 80 % less fines and
  20 % less large particles (see *Cartridge grades*), which is why a coarse cartridge and a conditioner together keep it clean.

## Bearing oil flow and its alarms

The **bearing oil flow** is the oil the pumps get to the bearings over what the speed needs: `delivered / (0.4 + 0.6 x speed / rated)`
(`TurbineAux.flowRatio`; `film` is the same ratio capped at 1, the oil film the bearing laws use). 100 % is just enough; the AC pump alone
at rated speed is **70 %**, the AC and DC pumps together **115 %**, the shaft-driven pump at rated speed **100 %**. It is a reading of
the train, per section (a piped train's sections differ), and it is **not capped**: more than 100 % is a margin.

What it depends on, all of it already in the model:

- the **pumps** that reach the section (the AC and DC pumps switched on and fed, the shaft pump by its speed law) and their **suction**:
  a tank below 5 % of its volume delivers less and less (`suction`), nothing from an empty one;
- the **valves** in the supply (a shut valve cuts the pump off from the section);
- the **filter housings on the tank's return line**: the cartridge in service passes only so much (a fine one 0.3, less as it loads),
  housings in series are limited by the tightest, housings in parallel add, a coarse or standard cartridge, an empty slot and a full
  cartridge's open bypass do not limit (see *Cartridge grades*), and a return line that cannot pass the circulating flow backs it up:
  the flow is the smaller of what the pumps deliver and what the return line passes (housings on a supply run are pipes and do not limit).
  The transfer valve picks which side is the stage.

| Reading | Meaning |
| --- | --- |
| `oil_flow` | the ratio (1.0 is just enough); no signal on a train with no oil system |
| `oil_flow_good` | 100 % or more |
| `oil_flow_low_alarm` | **under 90 %** while the shaft turns |
| `oil_flow_very_low_alarm` | **70 % or under** while the shaft turns |
| `oil_flow_restricted` | the filter housings are holding the pumps back (their limit is under what the pumps would deliver) |

**Why 90 % and 70 %.** The two are the film: a flow of 90 % is a film of 0.9, which puts a bearing at about 87 C at rated speed (the
bearing alarm is at 100 C), so the low-flow alarm is the warning *before* anything is hot; a flow of 70 % is a film of 0.7, which puts
it near 217 C, past the 115 C at which the babbitt softens and **wears at 2 percent of the shaft's life a second**, so *very low* means
damage is being done. 70 % is also exactly where the AC pump alone sits at rated speed, which is the point: running a train on the AC
pump alone is an emergency. The alarms, like the pressure alarm, are readings only while the shaft turns (a standing train asks for
less); nothing trips. `oil_flow_good` is not gated, so a panel can show a green lamp at standstill with a pump running.

**Where it shows.** The oil card of the turbine section screen, the Main Oil Tank screen and the Oil Filter Housing screen each have
the reading (and *held back* when the housings are the reason); the tank and the housing have it as signals for the train their tank is bolted on
(a tank in another room is on no train, so it reads "no signal" there: read the sections), the section as `oil_flow`, `oil_flow_good`, `oil_flow_low_alarm`, `oil_flow_very_low_alarm` and `oil_flow_restricted`, built
like `oil_pressure_alarm` so an annunciator takes them as they are. Computers read `oilFlow`, `oilFlowGood`, `oilFlowLowAlarm`,
`oilFlowVeryLowAlarm`, `oilFlowRestricted` and `oilCleanliness` from the section and the tank; the housing and the tank add `filterGrade`,
`filterFlowCapacity` and `filterFlowLimit` (see Readouts). The core law is numbers only (`flowRatio`, `filterFlowCapacity`); the
thresholds are the mod's, like the other alarms.

## Lube oil piping

Oil does not have to be bolted on. A **Lube Oil Pipe** run carries it between the oil equipment, so the tank can stand in a basement
lube oil room and be piped up through the floor to every bearing, the way a real plant is built. Everything below is *added to* the
old rule (a tank bolted against a section feeds the whole train); a plant with no oil pipe in it behaves exactly as it always did.

### The pieces

| Block | What it is |
| --- | --- |
| **Lube Oil Pipe** (`lube_oil_pipe`) | A small-bore (5 px), flanged, **brown** line. It is a network of its own: it joins other lube oil pipes, lube oil valves, filter housings and the oil ports below, and **nothing else**, so it can never join a water or steam pipe (the water and steam rules do not accept it either). Dye repaints its paint like the other pipes. Up to 256 blocks of pipe in one run |
| **Lube Oil Valve** (`lube_oil_valve`) | In-line, two flanges. See below |
| **Oil Filter Housing** | In-line in a run, inlet face (its back) to outlet face (its front), as well as bolted on a tank |

### Oil ports of the equipment

Every connection is a flange on one face of the block; a pipe laid against it takes a bolted flange, and the machine's own face needs no
model change (`PipeJointModels` draws the flange on the pipe side).

| Equipment | Port | Face | What it is |
| --- | --- | --- | --- |
| **Main Oil Tank** | discharge | front (the way it faces) | what the **AC pump and the emergency DC pump** on the skid deliver, to the bearing header |
| | return | back | the bearing drains come back here |
| | suction | down | the outlet to a shaft-driven pump's suction |
| | fill | up | for a filling line (and, later, a placeable drum); it takes a pipe today and nothing flows through it yet |
| | (cooling water flanges) | left and right | unchanged, and never an oil port |
| **Shaft-Driven Main Oil Pump** | suction | down | needs a pipe to a tank's suction outlet (or, as before, a tank on its own train) |
| | discharge | up | to the bearing header |
| **Each turbine and generator section** (HP, LP, generator) | bearing **supply** | the west flank, floor row, middle of the casing: a **cobalt blue** flanged nozzle | the header ends here |
| | bearing **drain** | the east flank, floor row, middle of the casing: a **brown** flanged nozzle | the return line starts here |
| **Oil Filter Housing** | inlet / outlet | back / front **of its bottom middle cell** (the one-block housing of old saves: of the block) | in-line on a **return line**, the oil enters by the inlet and leaves toward the tank (the outlet faces the tank); on a supply run it is a pipe |
| **Lube Oil Valve** | two flanges | on the flow axis | in-line |
| **Feed Pump Turbine Auxiliary Oil Pump** | suction / discharge | back / front of its pump cell (the motor cell beside it has no oil port) | from a tank's suction outlet, to a feed pump turbine's supply connection |
| **Turbine-Driven Reactor Feed Pump** (current model) | supply / drain | south face of its lube console: the blue flange / the brown flange, two cells apart | oil in from the auxiliary oil pump; oil out to the main return line |

"West" and "east" are the section's own, turned with it: the flanks are the two long sides of the casing. Each port is drawn on the
casing as a short stub and a blanked flange the size of the Lube Oil Pipe's machine flange: **cobalt blue (`#0047AB`) for a supply
(oil in), brown (`#6F4A2E`, the pipe's own colour) for a drain (oil out)**. A pipe run to it draws its own steel flange against it, so
the joint reads as one flange pair. The client adds these to exactly the cells and faces `PowerModuleBlock.oilPortAt` names, so the
picture and the plumbing cannot disagree (`piping/client/TurbineOilPortModels`; the meshes are the `turbine_ports` set in
`art/models/pipes/build_pipes.py`, PIPES.md). They are the flanks and not the
underside because an LP turbine has its condenser right under it. Pipe goes down from them through the floor to the basement.

### The flow model

```
                   fill (up)
                       |
 supply run <---- discharge  [ MAIN OIL TANK ]  return <---- drain run
 (header)        (front)     [ AC 70 %, DC 45% ]  (back)      (header)
    |   ^                    [   20,000 L      ]    ^            |
    |   | filter, valve      [  suction (down) ]    |            |
    v   |                         |                 |            v
 section SUPPLY  ---- bearings ---+-> section DRAIN ------------>+
 (west flank)                  shaft-driven pump     (east flank)
                               suction (down) <- tank suction
                               discharge (up) -> header
```

Oil goes **out by the supply and back by the drain**. For a section the model asks, once a tick:

1. **Which pumps does its supply run reach?** A pump's discharge (the tank's, or a shaft pump's) joined to the section's supply port by
   pipes and open valves. A **shut valve cuts the run**: the oil does not pass.
2. **Does its drain run lead back to the tank that pump draws from?** (the tank's return inlet; for a shaft pump the tank it draws
   from). If not, the oil has no way home and the section is **not fed**: its bearing housings flood, in the game's terms.
3. **Its oil is the sum of those pumps' delivery**, each counted once, and its header pressure and **film** follow from that sum exactly
   as before (`oilPsig(flow)`, `film(flow, rpm)`). **A section that nothing reaches has no oil**: film 0, pressure 0, the bearing laws act as for
   no oil pressure (heating by the existing law, damage above 115 C, fire above 300 C when a tank has oil to burn).
4. The bearing heat of each fed section goes to the tanks its oil comes from, split evenly; each tank takes the highest header pressure
   it supplies (that sets its oil loss, with the filter) and the lowest film.

A pump's delivery is its rated share of the whole train's need, as it has always been, and a pump delivers it to every section it reaches
in full (it is not shared out by section).

**The shaft-driven pump's suction.** Piped to a tank's suction outlet it draws from the tanks that run reaches, through open valves
(a shut valve, a cut line: it delivers nothing). Not piped, it draws from the Main Oil Tanks bolted on its own train, as it always did.
With neither it **delivers nothing**.

### The feed pump turbine on the main oil system

A Turbine-Driven Reactor Feed Pump takes its lube oil from the same tanks (TURBINE-DRIVEN-PUMPS.md, *Lube oil from the main turbine oil system*, has the whole of it):

- **Supply.** Tank **suction outlet** (below) to the **Feed Pump Turbine Auxiliary Oil Pump**'s back; the pump's front to the turbine's **supply** connection (blue). The pump delivers the whole flow the turbine's bearings need (15 kW); the turbine's own shaft-driven pump draws through the same line from 0 at standstill to all of it at 90 % speed, and carries the bearings alone from 86 % speed. Starting and stopping the AC pump is yours.
- **Return.** The turbine's **drain** connection (brown) into the main return line **upstream of the filter housings**, so its oil is filtered with the rest and goes back to the tank. The drain run must reach the return inlet of a tank the supply came from; otherwise the turbine gets no oil.
- **What it does to the tank and the train: nothing.** The feed pump turbine's flow is small beside the train's: it does not count against the housings' flow capacity, is not a source in the filter graph (the particle shares and cartridge loading of the train are as they were), puts no heat in the tank and adds no oil loss. It needs the tank to hold oil (the same suction law: full above 5 % of a tank, nothing from an empty one) and reads the tank's oil temperature. A tank that only feeds a feed pump turbine and stands on no train is not stepped (no AC or DC pump, cooler or loss), as before.
- **New oil roles** in `OilLineNetwork.Role`: `RFT_PUMP_SUCTION`, `RFT_PUMP_DISCHARGE`, `RFT_SUPPLY`, `RFT_DRAIN`. The train's own rules look for their own roles and ignore these.

### Direct contact against piped: the precedence rule

| Pump | Its discharge is... | It feeds |
| --- | --- | --- |
| a tank or shaft pump **bolted on the train** | not piped (no pipe run from its discharge port reaches a section's supply port) | **every section of the train**, through the machine's own header: no pipe, nothing to cut, exactly the old rule (every old save) |
| any tank or shaft pump, bolted on or **not** | **piped** (a run from its discharge reaches the supply port of at least one section) | **only the sections its header reaches** through open valves, and loops (drain back to its tank) |

- "Piped" is decided by the pipework alone, with valves taken as open. So **closing a valve starves what is behind it and never puts the
  pump back on the integral header**, and a pump with a pipe on it never feeds the whole train as well.
- It is a **cliff by design**: a tank bolted on the train that you then pipe to the generator's supply feeds the generator and not the HP or
  LP (they get no oil until their own supply and drain are on the header). That is what a real header does.
- A section's oil is the union of all this: the pumps bolted on its train and not piped, and the pumps its pipes reach. A tank can serve
  several trains and a train can have several tanks; one tank shared between two trains takes the bearing heat of the train that steps it.
- A train that has **no pump bolted on it, but is piped to one**, is governed by the oil system too (the bearing laws apply and the
  readings are live), the same as a train with a tank against it.
- Direct contact also covers the **filter housing**: a housing bolted on a tank (any face) is that tank's filter first (and counts as on its
  return inlet); failing that, the housing nearest the tank in the run leaving its **return** port, entered by its outlet face, is.
- A housing in the run installed **backwards** (its outlet away from the tank), or on a supply run, is a plain conduit: it passes the oil and
  filters nothing.

### The Lube Oil Valve

A **gear-operated hand valve**: a quarter-turn valve body with a **worm gear operator** bolted on it, a large red **handwheel on the
side** of the gearbox (its shaft lies across the pipe) and, on top, on a bracket, a **valve limit switch box**: a black cast housing
with a screwed cover and a conduit entry, and on it a **clear dome** with a drum inside that turns with the stem and reads **SHUT** or
**OPEN**. The drum is the valve's only position display (the 0 / 50 / 100 % scale and pointer the gearbox first had are gone:
a real switch box shows open and shut, and the action bar gives the step). Until alpha.62 this block was a bare quarter-turn
ball valve with a limit switch box, open or shut; it is the same block (`bwr:lube_oil_valve`) with its two flanges where they were, so
every pipe run still connects. The whole model stays inside its one block: nothing overhangs.

- **Why a gear operator.** The valve both isolates and **throttles**. A worm gear is self-locking: the valve stays at whatever
  part-open position the wheel leaves it in, where the flow would push a lever-operated quarter-turn valve round, and many turns of
  the wheel make the stem's one quarter turn, which is the fine movement throttling needs. It is how a hand valve of any size is
  made to hold a position in a plant, and the indicator on its limit switch box is what an operator reads. The valve's trim is taken as linear, and the mod charges no pressure drop wide open.
- **Twelve positions.** Step **0 is shut, step 11 is wide open**, and the valve passes **step / 11** of the flow (below).
- **The handwheel is turned with the mouse wheel**, the way a panel knob is: **hold the wheel key** (Options > Controls > Realistic
  BWR, the middle mouse button by default), look at the valve and **scroll: up opens one step, down shuts one step**. Without the key
  the wheel is the hotbar's, so a stray scroll cannot move the valve. It stops at 0 and at 11. The action bar says where it is, for
  example `Lube oil valve: 7/11 (64 % open)`. The server checks the player as it does for a panel control (not a spectator, in reach,
  allowed at the block, no panel tool in hand) and moves at most one step a packet.
- **A right-click runs the wheel right round**: shut from any open position, wide open from shut (what the click always did), and
  says the position the same way. Use the wheel for anything between.
- **A sneak-right-click with empty hands opens its screen** (the click itself turns the valve, so the screen has the other gesture):
  the position, the two limit switches, and Shut, Close a step, Open a step and Wide open, which send the same step orders as a panel.
- **The indicator: the valve limit switch box.** It stands on a bracket on the gearbox, on the valve's stem (the coupling shows
  between the bracket's legs): a black housing with rounded corners, a cover held by four corner screws, a conduit boss on one side
  with a cable gland and a plugged spare entry, and on top a collar and the **clear dome**. Inside the dome a **drum** turns with the
  stem. It has four quarters: two opposite ones read **SHUT, white on green**, the other two **OPEN, white on red** (the mod's valve
  colours: red is open, green is shut), and the top of each quarter is its colour. The dome has **two windows**, towards the two
  sides of the pipe; its other two quarters are masked black, as on the real thing, so a window never shows the wrong word and the
  state reads the same from either side and from above. Shut, both windows read SHUT; wide open, OPEN; between, the drum stands
  part turned (it is on the stem, a quarter turn over the stroke) and a window shows some of each. There is no percentage scale:
  the step is in the action bar when the valve is moved, and on a panel or a computer.
- **It is animated.** The handwheel and the drum are drawn by a block entity renderer (`LubeOilValveRenderer`), eased
  from where they were to the new step (4 ticks a step, at most 24 ticks for a whole stroke): the wheel turns 135 degrees a step
  about its shaft, the drum a quarter turn over the stroke. Twelve baked models would have snapped from one picture
  to the next; the price of the renderer is that the moving parts are drawn out to 96 blocks only (the body, the gearbox, the
  switch box with its dome and the flanges are the block's own model and are drawn as far as any block).
- **Redstone** is as it was: power **opens it fully**, losing the power **shuts it fully**, and only a *change* of the power is a
  command, so a valve placed new is open and a valve set by hand stays where it was put until the power changes. (Signal strength is
  not a position: every world that holds a valve open with a redstone block or a lever keeps working, and a panel or a computer sets
  the steps.)
- **A computer or a panel** (below) sets any step. Nothing else ever moves the valve: no alarm or trip closes it, and a fire does not.
- **Stroke.** The position changes at once (the animation is the client's picture of it); the open limit switch is made at step 11
  only and the closed limit switch at step 0 only, so between the ends neither is made.
- **Throttling.** What a pump delivers to a section is multiplied by the **opening of its loop**: the tightest valve on the supply
  run from the pump and on the drain run back to its tank (valves in a row do not multiply; of two ways round, the wider counts).
  A shaft-driven pump's suction run counts the same way, and so do the three runs of a feed pump turbine's oil (auxiliary pump
  suction, supply, drain). The section's header pressure, film and bearing temperature then follow from the smaller flow by the
  existing laws: at 6/11 a train at speed is short of oil and its low-flow alarm reads. Nothing is made up and nothing is stored: a
  throttled valve only ever delivers less, and wide open it changes nothing.
- **A shut valve stops the oil on that run**, exactly as before: a section or a shaft pump behind it is starved by the rules above,
  and is still *piped* (shutting a valve never puts a section back on the integral header).
- Signals `open` (open limit switch, made at step 11), `closed` (closed limit switch, made at step 0), `position` (the fraction
  open, step / 11) and `step` (0 to 11), and the commands `open` and `step` (see [SIGNALS.md](SIGNALS.md#lube-oil-valve)); CC
  `bwr_lube_oil_valve` on all six sides: `open()`, `close()`, `setOpen(bool)`, `setPosition(n)` with n 0 to 11 (anything else is an
  error), `getStep()`, `getPosition()` (0 to 1), `isOpen()` (wide open), `isClosed()` (shut) and `getStatus()` (`open`, `closed`,
  `limitOpen`, `limitClosed`, `position`, `step`, `steps`, `passing`).
- **Old saves.** The block state keeps the old `open` property (now: oil passes) and gains `position` (0 to 11). A valve saved open
  loads as step 11 and one saved shut as step 0; the block entity saves what it did (`Powered`, only while powered) and nothing new.
  A saved state has no `position`, which loads as 11: open, that is right; shut, it reads as step 0 at once and the state is rewritten
  as `position=0` a moment after the chunk loads. Setting `open` alone (a command, a structure) still opens or shuts the valve fully.
- **References** (looked at for the type, the shapes and the way the parts work; no model, drawing or texture is copied, and the
  legends are drawn for the mod; the model carries no maker's name, mark or type number):
  - quarter-turn worm gear operators with a handwheel and a mechanical pointer: AUMA GS part-turn gearboxes
    (<https://www.auma.com/en_GB/product/gearboxes/part-turn-gearboxes>, the GS 50.3 to 250.3 manual at
    <https://manualmachine.com/auma/gs5032503/1456327-user-manual>: "pointer cover" for continuous position indication), the Rotork
    ABLX gearbox with indicator and limit switches (<https://directindustry.com/prod/rotork/product-31135-1867488.html>), and the
    worm gear actuator with an exterior position indicator of US patent 4,084,447
    (<https://patentimages.storage.googleapis.com/ec/2c/90/0a396d19cbbe3b/US4084447.pdf>);
  - limit switch boxes with a rotating dome ("beacon") indicator: the TopWorx valve monitors
    (<https://d1-auth.emerson.com/documents/automation/brochure-discrete-valve-controllers-topworx-en-82560.pdf>, 90 degree dome
    display), the Bray Series 5A switch box (<https://www.bray.com/valves-actuators-controls/control-accessories/switch-boxes/series-5a-switch-box>)
    and US patents 5,957,158 *Visual position indicator* (<https://patents.google.com/patent/US5957158>) and 9,927,259 *Rotary
    position indicator for actuator* (<https://patents.google.com/patent/US9927259>); the second model's switch box (bracket,
    housing, cover screws, conduit boss, windowed dome) also follows the owner's photograph of one on a ball valve, for its shape;
  - why a hand valve that throttles needs more than an on/off valve: <https://www.powermag.com/proper-valve-selection-reduces-downtime-increases-process-efficiency>,
    <https://blog.projectmaterials.com/quick-answers/valves/globe-vs-gate-valve/>; lube oil service:
    <https://d1-live.emerson.com/documents/automation/white-papers-controlling-pressures-in-lubrication-oil-service-white-paper-fisher-en-en-5993096.pdf>.
  The owner's reference pictures (a gear-operated valve in a Roblox game) set the type only; nothing of that model is used.

### How it is kept cheap and safe

- **No ticker.** The train's own step reads the oil system once a tick. The Lube Oil Pipe, the valve and the ports have none.
- **Surveys are cached.** Each oil port's run is surveyed when it is first asked for and kept (`OilLineNetwork`); it is thrown away
  only when a block at or beside the run is placed, removed or toggled, or a chunk of it becomes available or unavailable. A plant that
  does not change builds no survey. A port with no pipe on it is answered by reading one block and keeps nothing.
- **Loaded chunks only.** A run that crosses a chunk that is not loaded is **not connected past it** (the pump behind it is starved
  until the chunk is back, and the survey is redone when it arrives). Nothing is ever loaded for it: a survey reads only chunks that are
  completely available, and takes no chunk ticket.
- **No new save key** except the valve's `Powered` (only while powered). The tank, the pumps and the sections save what they always did;
  old saves load, and a piped plant saved and loaded again finds its runs again from the blocks.

### Back-compat, in one line

A Main Oil Tank placed against a section keeps feeding that train as today; a Shaft-Driven Pump on the generator's end with its tank on the
same train keeps working with no suction pipe; piping is the extra and the proper way.

## Turning gear and the rotor bow

The turning gear is a motor-and-gear on the generator: **a switch** on the generator's screen (button **Turning gear**), the signal
and command `turning_gear` (a panel switch through the Networking Wrench, or `setTurningGear` over CC). It draws 1,119 FE/t (15 kW)
while it rolls the shaft. The motor is on the **AC bus of the Main Oil Tank** (the same FE input as the AC oil pump, side and bottom
faces), so the generator keeps its one FE face, the copper terminal. With nothing on the bus the gear does not turn.

- It **rolls the shaft at 3 rpm** and never lets a shaft at or under its overrun speed stop. **It cannot be engaged above 10 rpm** (the
  switch refuses and says why). Above 10 rpm, with steam on, the clutch overruns: it neither turns the shaft nor draws power, and the
  switch stays where you left it. Nothing engages it for you.
- The rotor metal of each turbine section soaks up steam heat (300 s) and cools slowly (4 h). A rotor above 120 C **at standstill**
  (under 1 rpm) bows: full bow in about 15 minutes at 285 C. A rotor on the gear straightens over 30 minutes. A bow does not heal at rest.
- **A bowed rotor shakes.** Vibration is `1.5 mm/s x speed/rated` for a healthy rotor and adds up to 14 mm/s x bow through the critical
  speed band around 35 % of rated. Above 7.1 mm/s the section takes damage (0.6 % a second per 7 mm/s over), again in the shaft damage
  counter. A bowed rotor rolled up through the band is hurt; one that is straight is not.
- The existing shaft coasts for hours. The gear can be engaged when the shaft is under 10 rpm, and a hot rotor bows once it is under
  1 rpm; engage the gear in between and leave it on until the rotor is cold.

## Generator cooling

The winding is cooled by stator water and a hydrogen casing, both given up to cooling water. It needs power: the stator pumps draw
6,717 FE/t (90 kW) while they run.

| Quantity | Value |
| --- | --- |
| Loss into the cooling | `22 MW x load^2 + 1.5 MW x (speed/rated)^2` (load is output over the 1,500 MW rating) |
| Cooling fraction | `0.45 x stator flow + 0.55 x (0.25 + 0.75 x hydrogen pressure / 30 psig)` (hydrogen at full pressure; air in the casing is a quarter of it) |
| Winding to coolant | `340 kW/K x cooling fraction`, plus 40 kW/K to the hall; winding heat capacity 33 MJ/K |
| Coolant | 80 MJ/K, cooled by a 800 kW/K exchanger on 500 kg/s of cooling water |
| Rated load, fully cooled | winding about 102 C |
| Alarm / limit | 120 C / 130 C; above the limit insulation damage accrues, 1 % a second per 40 K over |

Stator pumps with no FE, no cooling water, no hydrogen or no skid at all: the winding heats with load. **The generator is held under its
limit by you reducing the load.** With the stator water stopped the winding settles near 139 C at rated load and about 68 C at 60 % load.
Damage goes into the generator's shaft damage, so a destroyed winding fails the generator like a destroyed shaft. Hydrogen leaks slowly
(0.1 kg a minute at full pressure); a low charge cools worse. Hydrogen purity and an air-in-hydrogen explosion are not modelled.

### The full-size Generator Cooling Skid: 5 wide, 3 deep, 2 high

After alpha.62 the skid is a full-size machine (`GeneratorCoolingSkidBlock`, a `TurbineAuxBlock` built the way the Oil Filter Housing is: the
block state properties `formed` and `cell`, the cell layout `data/bwr/offgas/generator_cooling_skid.json`, one controller cell with the block
entity, the model drawn once by the controller). What it does and every number above are unchanged: it is the same block id, the same block
entity and the same save.

**What is on it** (what it is modelled on, with the references, is under *Models and sources*). Seen from the front, left to right:

- **the stator cooling water unit** (three blocks wide): two 100 % pump sets side by side under a horizontal stator water tank, two 100 % plate
  heat exchangers behind them, the mixed-bed deionizer and the duplex filter, and the local panel at the front (gauges, a conductivity and a
  flow meter, a lamp and a switch per pump: red is running, green is standby);
- **the gas station** (two blocks wide): a rack of four hydrogen cylinders and two carbon dioxide (purge) cylinders on their manifolds, the gas
  control board with the purity analyser, and a twin-tower hydrogen dryer in its cage.

A one-block machine that had "stator water pumps, a hydrogen charge and coolers" is, in a real plant, exactly these two units, and they stand
together near the generator. The **seal oil unit** a real hydrogen-cooled generator also has is left out: the mod has no seal oil (the
hydrogen leaks by a fixed law). The hydrogen coolers themselves are inside a real generator's casing; the coolers on the skid are the stator
water coolers, and they stand for both.

**Footprint.** Five wide, three deep, two high, less the two blocks at the middle of the back: 28 blocks, U-shaped in plan. The gap is the
**pipe chase under the shaft end**: across the free end of a generator the skid's back row is against the generator's end face, the
Shaft-Driven Main Oil Pump bolts on the shaft end one block above the skid, and its suction pipe comes up through the gap. Nothing of the skid
is higher than two blocks, so the shaft end (the third row) stays free.

```
     generator (5 wide), its end face
   [K][B][ ][C][B]     back row    C = the block you aim at (the controller cell)
   [.][.][.][.][.]                 [ ] = the pipe chase, free (the shaft end is two blocks above it)
   [W][.][.][.][.]     front row   K = cold water in, W = warmed water out: the two flanges, on the left end
  left          right
        (you)
```

**Placing it.** Hold the item and aim at the block that is to be the controller cell: a block of the back row, the second from the right as
you look at the skid's front. The skid builds out **toward you**: one block to the right of it, three to the left, and two more rows toward
you. A green outline shows the space; if it does not fit (a block or a player in the way, a claim, the build limit) the outline is red and the
placement is refused with a message. If the block you aim at stands against a generator, the skid turns its back to that generator; otherwise
it faces you. To set it across a generator's free end, centred, aim at the floor block against the end face one block to the right of the
shaft line. A skid placed with none of its blocks against a generator says so: it does nothing until one is.

**Against the generator.** The rule is the one-block skid's, for every cell: the skid belongs to the generator when **any of its blocks stands
against a generator block** (the six neighbours of each of its 28 blocks; those of the controller cell are looked at first). A generator set
down against any of its blocks picks it up the same way. Two skids on one generator add up as before.

**Every block is the skid.** Right-click any block for the screen, or with a Hydrogen Cylinder to empty it into the casing. FE goes in on any
face of any block except the two flange faces. Panel links (the Networking Wrench), signals and computers (`bwr_generator_cooling_skid`,
`setStatorPumps`, `getStatus`) work on any block. Breaking any block removes the whole skid and drops one skid item and the hydrogen as whole
cylinders (a part cylinder is lost), as the one-block skid did.

**Cooling water.** Two flanges on the **left end** (seen from the front), both on the floor row, at the pipe centre of their block, so a
High-Pressure Water Pipe meets them exactly: **cold in on the back block**, **warmed out on the front block**, one block apart so that the two
pipe runs do not touch. Only those two faces take a pipe. On the model the cold water goes through the lower header into both plate
exchangers and the warmed water comes back along the upper header and down to the front flange.

**Old saves.** `formed=false`, the default state, is the **one-block skid** every world saved before this has. It loads as it was saved (an old
block state has no `formed` and no `cell`), draws its old model, keeps its hydrogen, its pump switch, its FE, its coolant and its water, takes
water on its two side flanges and FE on any face but the top and the flanges, takes cylinders and cools its generator exactly as before. It can
no longer be placed. **Right-click it with a Generator Cooling Skid item** to rebuild it at full size in place: the old block becomes the
controller cell, its back turns to the generator it stands against, the block entity (and so everything it holds, and its link to the
generator) stays, and the item is not used up. If the other 27 blocks are not free (the old cooling water pipes on its two sides are in the
way: take them off first) it says so and stays as it is. Nothing converts by itself. No NBT key was added or renamed.

## Readouts, signals and computers

- **Oil Filter Housing screen**: the two cartridge slots, A and B (the one in service marked, its slot locked while it holds a
  cartridge), the **A/B transfer switch**, the life of the cartridge in service (a meter), the pressure drop across it, the bypass
  state, the share of the unfiltered oil loss that is getting through, the time left at today's pressure and oil temperature, the side
  out of service and the tank's oil. The **Main Oil Tank's screen** carries an *Oil filter* row (life and pressure drop of the side in
  service, or "bypass open", or "none fitted") and an *Oil conditioner* row.
- **Power module screen** (any section): a *Turbine auxiliaries* card with the oil pressure, temperature, level, film and oil filter, bearing
  temperature, shaft vibration, rotor temperature and bow, turning gear state and its supply, winding temperature, stator flow and
  hydrogen pressure, and the **Turning gear** button on the generator.
- **Grades, cleanliness and flow** (see *Cartridge grades* and *Bearing oil flow*): the housing screen adds *Element* (grade and what it
  passes), *Bearing flow* and the oil's cleanliness; the tank screen *Bearing oil flow*, *Oil cleanliness* and the grade in its *Oil filter*
  row; the section's card *Oil flow* and *Oil cleanliness*. Signals: sections `oil_flow`, `oil_flow_good`, `oil_flow_low_alarm`,
  `oil_flow_very_low_alarm`, `oil_flow_restricted`, `oil_cleanliness`; tank the same flow readings plus `oil_cleanliness`, `flow_limited`
  and `filter_flow_limit`; housing `grade`, `a_grade`, `b_grade`, `flow_capacity` and the train's flow alarms. Computers: `oilFlow*`,
  `oilCleanliness` on the section and the tank, `filterGrade` and `filterFlowCapacity` (and per side `grade`, `flowCapacity`) on the housing.
- **Skid screens** show their own pumps, buses, inventories and cooling water, with the pump switches.
- **Signals** (panels, gauges, annunciators, through the Networking Wrench; see [SIGNALS.md](SIGNALS.md)): on every power module
  `oil_pressure`, `oil_temp`, `oil_level`, `oil_film`, `bearing_temp`, `vibration`, `rotor_temp`, `rotor_bow`, `turning_gear`,
  `turning_gear_rolling`, `winding_temp`, `stator_flow`, `h2_pressure`, `coolant_temp` and the alarms
  `oil_pressure_alarm`, `oil_level_alarm`, `oil_temp_alarm`, `bearing_alarm`, `vibration_alarm`, `winding_alarm`, `h2_alarm`
  `oil_fed` (oil reaches this section's bearings), `oil_supply_piped` and `oil_drain_piped` (on a piped train: its supply run joins a pump
  discharge, its drain run joins a tank return; "no signal" where nothing is piped),
  `oil_filter_life` (fraction left), `oil_filter_dp` (psi across the cartridge), `oil_filter_bypass` and `oil_filter_alarm` (a change is
  due: the pressure drop is at 12 psid, or the oil is going round the filter), which read "no signal" on a train whose tank has no
  housing (a system the train does not have reads "no signal"); the command `turning_gear`. On the skids their switches (`ac_pump`,
  `dc_pump`, `stator_pumps`) and readings. A new quantity, **VIBRATION** (mm/s), is appended for gauges; the rest use PRESSURE,
  TEMPERATURE, LEVEL, PERCENT and BOOLEAN.
- **ComputerCraft:** `bwr_generator`, `bwr_hp_turbine` and `bwr_lp_turbine` `getStatus()` carry the same readings as `oilPressurePsig`,
  `bearingTempC`, `rotorBow`, `windingTempC`, `turningGearPowered` ... and `setTurningGear(bool)` / `getTurningGear()` (the generator; engaging above 10 rpm
  raises an error). The skids are `bwr_main_oil_tank` (`setAcPump`, `setDcPump`), `bwr_shaft_oil_pump` and
  `bwr_generator_cooling_skid` (`setStatorPumps`), each with `getStatus()`, and **`bwr_lube_oil_valve`** (see the valve above). The power modules' `getStatus()` also carries `oilFed` (and, on a piped train, `oilSupplyPiped` and `oilDrainPiped`); the tank's `dischargePiped`; the shaft pump's `suctionPiped` and `dischargePiped`. The Main Oil Tank's carries `filterHousing` and, with a housing
  against it, `filterCartridge`, `filterLife`, `filterDpPsi` and `filterBypass`; the power modules' `getStatus()` carries `oilFilterLife`,
  `oilFilterDpPsi`, `oilFilterBypass` and `oilFilterAlarm` (with a housing on the train's tank). **`bwr_oil_filter`** is the housing's
  own read-only face (on all six sides, `getStatus()` only): `attached`, `filterCartridge`, `filterLife` (1 new to 0 spent),
  `filterDpPsi`, `filterBypass` (true with the slot empty or the cartridge full), `filterChangeDue` and, while oil is flowing,
  `filterHoursLeft`.

## Trains that were there before

The rule is per system, and the simplest fair one: **a train runs as it always did until it has chosen the system.**

- Oil and bearings govern a train when it has a Main Oil Tank or Shaft-Driven Pump attached. Rotor bow and vibration govern a train
  when a generator's turning gear is on. Winding temperature governs a train when it has a Generator Cooling Skid.
- **A turbine section a player places new** from a fresh item (the server option `turbineAuxRequired`, default **true**) marks its
  train as needing all three, from the first tick. Sections that exist in a world, and sections picked up and set down again
  (they carry the status of the section they were), are not marked. `turbineAuxRequired = false` makes new sections like old ones.
- An old train with no auxiliaries has no alarms, no bearing or winding temperature, no vibration, and its save gains no new key.
  Rotor temperature is tracked either way (and saved only above ambient), but without a governed system nothing bows.
- One new auxiliary opts in that system only: an oil tank on an old train brings in oil and bearings, and not winding cooling.
- Mixed trains: any section marked new marks the whole train.

## Saves

Every new key is written only when it is not its default: `AuxLinks`, `AuxRequired`, `TurningGear`, `Bow`, `BearingC`,
`RotorC`, `WindingC` on a power module; `Host`, `AcOn`, `DcOn`, `StatorOn`, `AcFe`, `DcFe`, `OilL`, `OilC`, `H2Kg`, `CoolantC`,
`StatorFlow` and the two cooling-water tanks on a skid. An Oil Filter Housing saves `Cartridge` (the cartridge item, with its load)
only while it holds one. A skid or link in an unloaded chunk is kept, never loaded to look at. The Lube Oil Valve saves `Powered` only while its last redstone
reading was powered; its position is the block state. Nothing about piping is saved anywhere else: the runs are found again from the blocks.
The full-size Generator Cooling Skid saves the keys the one-block skid saved and no other; its block state gained `formed` and `cell`
(`formed=false`, the default, is the one-block skid).

## Pictures

1920 x 1080, from `-PbwrTurbineAuxCheck` (`TurbineAuxClientCheck`) and the GUI check, in `art/models/turbine_aux/screens/`: `aux-overview`, `aux-oil-tank`,
`aux-shaft-pump`, `aux-cooling-skid` (the world), `gui-generator-aux`, `gui-hp-aux`, `gui-oil-tank`, `gui-cooling-skid`, `gui-shaft-pump`,
`gui-generator-turning-gear` (the screens, the last with the turning gear on and rolling the shaft), and `oil-filter-3x3-front` (the full-size
housing in a pipe run, A in service) and `oil-filter-3x3-on-tank` (its inlet flange on a tank, B in service and A open for a change); copies of the
last two are in `media/` beside the worktrees. The same check asserts on the client that the full-size housing is nine formed cells with a
renderer, that its four bodies are baked and that the state shows the transfer valve and the cover.
Two more, also copied to `media/`: `gen-cooling-skid` (the full-size Generator Cooling Skid on its own, from the front) and
`gen-cooling-skid-on-generator` (across the free end of a second train's generator: the cooling water piped to its two flanges, the
Shaft-Driven Main Oil Pump on the shaft end above it and its oil riser in the pipe chase). The check asserts on the client that the skid is
28 formed cells with a renderer, that its body is baked, and that the one-block skid beside the first train is still drawn as a block model.

The oil piping pictures are saved by the pipe shots check (`:mod:runTurbineModelCheck -PbwrPipeShots=<label>`, `PipeShots`), in
`run/turbineModelCheck/pipe-shots/<label>/` and copied to `art/oil-piping/`: `oil-room` and `oil-room-tank-and-filter` (the basement lube
oil room), `oil-filter-in-return-line`, `oil-risers-south-flank` and `oil-risers-close` (the risers through the hall floor to the train),
`oil-valves-open-and-shut`, `oil-valve-open-close-up` and `oil-valve-shut-close-up` (the limit switch box), `oil-water-steam-straights`,
`oil-filter-train-coarse-and-four-fine` (a coarse housing and four
fine ones in parallel on the tank's return line, piped in the oil room).

## Models and sources

Four Blender models (headless): the oil tank (3,892 triangles), the one-block generator cooling skid of old saves (5,628; the full-size one is described below), the shaft-driven pump (2,056)
and the one-block oil filter housing of old saves (the full-size one is described below) (4,828: two canisters; inlet and outlet nozzles as wide as the Lube Oil Pipe, each reducing onto a valve
chest that runs between the canisters and is collared to both; the changeover valve's red bonnet standing on the chest with its
bolted bonnet flange, quadrant and lever; a pressure-drop gauge beside the outlet; and on each of the inlet and outlet faces a
flange the size of the pipe's own joint flanges, its four studs lined up with the pipe's machine flange, a gasket ring and a brown
band. Until the alpha.59 review the pipework was thin, 2 px stubs and a 1.5 px cross connection, and the flanges smaller than the pipe), in `art/models/turbine_aux/` (`build_models.py`, `turbine_aux.blend`, the previews). The **Lube Oil Valve** (1100 polygons for the body, which is the block's model: valve body, worm gearbox, bracket, valve limit switch box with its clear dome, flanges at both ends; 225 for the handwheel and 47 for the indicator drum, the model called `dome`, the two parts the renderer turns; the drum's SHUT and OPEN legends and the dome's glass, a cutout, are two small textures drawn by the same script) is `art/models/lube_oil_valve/build_models.py`
(headless Blender; the `.blend` holds one scene whose handwheel and drum are keyed from frame 0, shut, to frame 11, wide open; `lube_oil_valve_v1.blend` is the first model, with the scale) and `python tools-export-lube-oil-valve.py` (`--check` verifies); the **Lube Oil Pipe** models are the `oil` set of
`art/models/pipes/build_pipes.py` (PIPES.md). `python tools-export-turbine-aux.py`
bakes them (`--check` verifies); `python tools-make-turbine-aux-assets.py` makes the item textures (the cartridge's too).

### The full-size Generator Cooling Skid: what it is modelled on

Built from nothing but primitives in `build_models.py` (`big_cooling_skid`, 24,220 triangles; previews `generator_cooling_skid_big.png`,
`_big_right`, `_big_back`, `_big_top`); no model, drawing or texture was copied, and no maker's name or logo is on it.
`tools-export-turbine-aux.py` writes the body (`models/block/turbine_aux/generator_cooling_skid_big/`), a one-block copy for the item and the
cell layout `data/bwr/offgas/generator_cooling_skid.json` (28 cells with their collision boxes, the two water ports), and checks that the two
flanges end exactly on their blocks' faces at the pipe centre. The one-block model of old saves is unchanged.

**The overall size is built up from the parts, not taken from a drawing.** No maker's general arrangement of a stator cooling water skid with
its outside dimensions could be found online (several searches, in English and Chinese; see the list of what was refused below). What the
sources do give is what is on such a skid and how big the main parts are, and the footprint is those parts set out with the space to walk
between them: 5.0 m by 3.0 m, 2.0 m high.

| Part | Real | Model |
| --- | --- | --- |
| Plate heat exchanger (two, each 100 %) | 1,941 mm high, 610 mm wide: Alfa Laval M15-FM frame (the leaflet's H and W) | frame plate 0.61 m wide, its top at 1.90 m (the carrying bar at 1.97 m), a 0.74 m plate pack between frame and pressure plate, eight tie bolts |
| Hydrogen dryer | 43 x 36 x 78 in (1.10 x 0.92 x 1.99 m), 816 kg: Lectrodryer BAC-50, twin tower, blower, 4-way valves, a protective cage | cage 1.10 m x 0.92 m, top at 1.94 m; two towers, a four-way valve with its actuator at top and bottom, a blower, the control enclosure |
| Gas cylinder | 9 in (229 mm) diameter, 51 in (1,295 mm) long: a size 200 high-pressure steel cylinder | 0.23 m diameter, 1.295 m to the top of the neck ring, the valve above it |
| Stator water pumps | two 100 % AC pumps, one in service and one on standby (CANTEACH; the mod's pumps draw 90 kW) | two end-suction pump sets 1.25 m long on baseplates: motor, coupling guard, bearing frame, casing, a discharge valve each |
| Stator water coolers | two 100 % heat exchangers in parallel on service water, vented at their high points (CANTEACH) | the two plate exchangers; cooling water on the frame plates, stator water on the pressure plates |
| Filter and deionizer | a strainer and a filter with differential pressure indication; an ion exchange column holding the conductivity near 0.5 uS/cm (CANTEACH); filtration to 1 um (3M) | a duplex filter with a changeover lever and a differential pressure gauge; a mixed-bed vessel with a body flange, a resin fill nozzle and a sight glass; a conductivity cell and meter |
| Stator water tank | a head tank that keeps the system full, with the make-up and the hydrogen vent (CANTEACH) | a 0.8 m by 1.3 m horizontal tank over the pumps with a level gauge and a vent |
| The whole unit | "comes as a skid" with 2 x 100 % pumps, 2 x 100 % coolers, filters and the primary water tanks; only pipes and cables are connected on site (500 MW sets and larger) | one skid |
| Gas station | a carbon dioxide manifold and a hydrogen manifold, a gas dryer, hydrogen pressure control and purity analysers (ABB) | the rack with its two manifolds, the control board with regulator, valves, gauges and the analyser, the dryer |

References (viewed online; nothing is bundled):

- CANTEACH, *Generator Auxiliary Systems* (course PI 30.23-2: the stator cooling system's pumps, coolers, strainer and filter, ion exchange
  column, header tank, vents and gas detraining chamber; the hydrogen and seal oil systems): https://canteach.candu.org/Content%20Library/20050712.pdf
- *ABC of thermal power plant: generator auxiliaries (primary water system)* (a 500 MW set's primary water system "comes as a skid": 2 x 100 %
  pumps, 2 x 100 % coolers, filters, primary water tanks): http://dguha1952.blogspot.com/2014/09/generator-auxiliaries-primary-water.html
- Lectrodryer, *BAC-50 Automatic Continuous Hydrogen Dryer* (dimensions, weight, twin towers, integral blowers, 4-way valves, cage): https://thermalproducts.com/PDF/Lectrodryer/BAC50Brochure4pages.pdf
- Alfa Laval M15 product leaflet (M15-FM: H 1,941 mm, W 610 mm; from the search listing of the leaflet's table): https://www.alfalaval.co.uk/globalassets/documents/products/heat-transfer/plate-heat-exchangers/gasketed-plate-and-frame-heat-exchangers/industrial/productleaflet_m15_fr.pdf
- Airgas, hydrogen in a size 200 cylinder (9 in by 51 in; from the search listing): https://www.airgas.com/Gases/Hydrogen/p/HY%20200
- ABB, *Hydrogen purity and purge gas monitoring* application guide (CO2 manifold, H2 manifold, gas dryer, analyser panels, the purge with
  carbon dioxide before hydrogen is let in; from the search listing): https://library.e.abb.com/public/1b575b8284f90746c125695800547625/AG_HPPGM.pdf
- 3M, *Stator Cooling Water in Power Generation Plants* (demineralised water under 0.5 uS/cm, filtration to 1 um; from the search listing): https://multimedia.3m.com/mws/media/499622O/stator-cooling-water-in-power-generation-plants.pdf
- Wabtec, stator water coolers (the stator water gives its heat up outside the generator in a stator water cooler; from the search listing): https://www.wabteccorp.com/heat-transfer-and-energy-solutions/generator-motor-transformer-coolers/generator-coolers/stator-water-coolers
- Refused or missing, so not used: a power plant equipment maker's cooling water system page (national-power-equipment.com) and a turbine
  generator training presentation on slideplayer.com (both: the host name did not resolve); the Scribd documents the searches listed were not
  opened. A search listing of that presentation puts the stator cooling water skid "beneath generator"; of a set of plant flash cards, the
  pumps at 300 gpm and 3,500 rpm. Neither could be read at the source, and neither is used for a dimension.

### The full-size Oil Filter Housing: what it is modelled on

Built from nothing but primitives in `build_models.py` (`big_filter_housing`, four states, 12,720 to 12,980 triangles; previews
`oil_filter_housing_big*.png`); no model, drawing or texture was copied, and no maker's name or logo is on it. `tools-export-turbine-aux.py`
writes the four bodies (`models/block/turbine_aux/oil_filter_housing_big/`), a one-block copy for the item, and the cell layout
`data/bwr/offgas/oil_filter_housing.json` (nine cells with their collision boxes, the two ports), the format of the other full-size machines.

| Dimension | Real | Model |
| --- | --- | --- |
| Vessel diameter | 30 in (0.762 m): Rosedale duplex Model 30 (the model number is the vessel diameter), nominal 1,600 gpm | 0.762 m |
| Vessel centre to centre | 67.0 in (1.70 m): Model 30 with 8 inch pipe (dimension E, as read) | 1.70 m |
| Over all, across both vessels | 106.0 in (2.69 m) (dimension F, as read) | 2.69 m over the vessels, flanges and swing bolts (2.80 m with the skid) |
| Height to the top of the cover | 76.8 in (1.95 m) for 30 inch baskets (dimension B, as read) | 2.14 m: the same vessel 10 inches longer, for 40 inch elements |
| Element length | 40 in (1.02 m): Pall Ultipleat SRT turbine lube duplex, 1,500 L/min at 10 bar | a 1.48 m shell over a dished bottom head |
| Pipework | 8 inch (219 mm outside diameter) on the 30 inch model | 0.22 m branches; the two face flanges are the Lube Oil Pipe's own machine flange (0.5 m) so that a pipe mates |
| Transfer valve | one six-port valve between the vessels, sizes 1 to 10 inch, pressure equalisation ports as standard (Hilco) | a vertical 0.34 m body with two tiers (outlet below, inlet above), lever and position plate on top |

The letters of the Rosedale table are as read from the text of the data sheet (the drawing itself did not extract): 106.0 minus 67.0 is a
30 inch vessel plus its flanges, which is why F is taken as the overall width and E as the vessel spacing; B as the height is the least
certain. What each part is after:

- **Two vertical vessels on legs with hinged covers held by swing bolts**, a **vent** on each vessel and a **drain** under each (Rosedale: "vents in
  filter covers and drain ports in filter housing"; Filtrec: vent and clean and dirty drains).
- **Transfer (changeover) valve** between the vessels, inlet and outlet "facing opposite directions" (Rosedale), mechanical stops, one lever;
  continuous flow while it is thrown (Hilco, Boll & Kirch: API 614).
- **Pressure-equalising (fill) line with a small valve** across the front, to fill the vessel just serviced before the transfer (Rosedale's
  "pressure balancing" valve, Filtrec's "pressure equalization system", Hilco's equalisation ports).
- **Differential pressure gauge** across the inlet and outlet tiers (Parker: differential pressure connection with shut-off valve).
- **Vent return line with a sight flow glass**, a **skid with a drip pan**, and name plates: usual on a lube oil console; not from a data sheet.

References (viewed online; nothing is bundled):

- Rosedale Products, *Duplex Bag Filters and Basket Strainers* (catalogue pages 78 to 83; the multi-basket Models 16 to 48 table and the
  description of the valve, the pressure balance valve, vents and drains): https://www.rosedaleproducts.com/documents/2014-pdfs/rosedale-housing-duplex-2014.pdf
- Pall Corporation, *Ultipleat SRT filters protect steam turbine lubrication circuit* (IMABSRT619_1EN: a steam turbine main lube duplex,
  1,500 L/min, 10 bar, 40 inch element, ISO 4406 17/15/12): https://www.pall.com/content/dam/pall/industrial-manufacturing/literature-library/non-gated/IMABSRT619_1EN.pdf
- Filtrec, *DOX series duplex filter assemblies for lube oil* (API 614, changeover valve, pressure equalisation, vent and drains, 16 bar;
  steam turbines among its uses): https://www.flowfitonline.com/uploads/PDFproducts/dox-series-spec.pdf
- Hilco transfer valves (three-way and six-port, 1 to 10 inch, equalisation ports standard): https://hmft.com/pages/hilco-transfer-valves
- Boll & Kirch, lube oil filtration to API 614 (duplex filter with a full-bore changeover ball valve, continuous flow): https://www.bollfilter.com/applications/compressors-turbines/filtration-for-lube-oil-bollfilter
- Parker DF2145 duplex filter (change-over valve, vent valves, differential pressure connection; from the search listing only): https://ph.parker.com/us/en/low-pressure-in-line-duplex-filter-df2145-series
- Refused or missing, so not used: Hilliard's TurboFlo duplex catalogue on pdf.directindustry.com (HTTP 403) and two hilliardcorp.com PDF
  links (HTTP 404). That the TurboFlo duplex has its transfer valve welded between the housings is from a search listing of that catalogue.

## Tests

`GeneratorCoolingSkidTests` (3 in `bwraux`) is the full-size Generator Cooling Skid: across the free end of the generator it is 28 formed
cells with one block entity inside the 5 x 3 x 2 footprint, the pipe chase and the shaft end stay free and the shaft pump still bolts on, it
is the generator's, four Hydrogen Cylinders on four different cells fill it and a fifth is kept, every cell resolves to it for panels and
computers, FE goes in on every face of every cell but the two flange faces (166 faces) and water only on those two, a pipe joins each flange
and none joins the cell between them, the warmed water leaves the front flange through a pipe, and it holds the winding under the alarm at
rated load while with its pumps off the winding passes the limit; breaking any of six different cells removes all 28 and drops one skid and
17 kg of hydrogen as three cylinders, and with a block in the way nothing is placed; an old save's block state loads as the one-block skid,
which keeps its hydrogen, switch, FE, coolant and water, takes a cylinder, cools at rated load, stays as it is when there is no room and is
rebuilt in place by the item (same block entity, back to the generator, nothing dropped, no new save key) and still cools. No existing
assertion changed.

`OilFilterTests` has three more for the full-size housing (`bwraux`): bolted on a tank it filters to a tenth, is nine cells with one
block entity, every cell answers for it (hopper, redstone), the state shows side B, a housing with any cell against the tank is that
tank's, and with a block in the way nothing is placed; an old save's block state loads as the one-block housing, which keeps both
cartridges, their loads and side B, still filters, stays as it is when there is no room and is rebuilt in place by the item with the
same block entity and nothing dropped; breaking any of five different cells removes all nine and drops one housing and both cartridges
with their loads. `OilPipingTests` has one more (`bwroil`): the full-size housing in-line on the return line filters to a tenth, only
its bottom middle cell takes a pipe and only on its back and front, and put in backwards it is a conduit. No existing assertion changed.

Core `TurbineAuxTest` (19 tests; 13 and 14 are the filter, 15 and 16 the conditioner: 204 h with both, the factors multiply, back to the filter-only rate without power; 17 the three grades and that the standard one is the old law to the bit, 18 the oil's cleanliness and what dirty oil does, 19 the bearing flow ratio). GameTests `bwraux` (18 tests) (`TurbineAuxTests`, `TurbineAuxCcChecks`): the shaft pump makes oil only with
speed; start-up needs the AC pump; no oil while rolling wrecks the bearings, and oil does not; the DC pump holds the oil on loss of
AC power; the cooler and the oil's leak and the drums; a hot shaft bows without the gear and the gear recovers it; a bowed
roll-up shakes and damages; the gear switch engages only at low speed (screen, signal, CC); an unpowered cooling skid lets the
winding rise with load; hydrogen; the readouts and signals; the old-train rule; saves; nothing ticks while idle. Since alpha.59
`TurbineBearingFireTests` (2 more): a bearing run dry lights its oil and a running pump feeds the fire; a train with no oil burns nothing.
`OilFilterTests` (6 more in `bwraux`, 1 in `bwrmektier`): a filtered tank loses a tenth of the oil an unfiltered one does over the same
run; the cartridge loads up, its pressure drop rises and a full one is bypassed (and hot oil loads it faster); changing it restores
filtration, an empty slot is the same as no filter, a used cartridge keeps its load, hoppers insert only; a tank with no housing loses
oil exactly as the old law says and saves no filter key; the housing saves its cartridge only when it has one and drops it when broken;
the signals and the computer faces (`bwr_oil_filter`, the tank's summary); and the cartridge and the housing have a recipe in both installs.
Since alpha.59 `OilPipingTests` (16 in namespace `bwroil`, plus one in `bwrmektier` for the recipes; `OilPipingCcChecks` is the computer face): every
oil port is where it should be and no face is both a water flange and an oil port; a piped tank in another room feeds a train; a
section whose drain is not piped back is not fed; a shut valve starves the bearings and they heat by the existing laws, opened again
the oil is back; the valve by hand, redstone, signals and computers; the filter in-line on the return line (and backwards, and on the supply run where it filters nothing); a housing bolted on a tank as
before; the shaft pump with no suction line delivers nothing, with one it delivers, a cut or shut line starves it, and with its tank on its
train it needs no pipe; a tank bolted on the train and not piped feeds every section with the old law's exact numbers; a bolted tank
that is then piped feeds only the sections its header reaches; a header reaching every section feeds every bearing; a train never
piped runs to the bit as before and saves no new key; oil pipes never join water or steam pipes (arms, rules and surveys); a survey is
kept while nothing changes and redone when a block on its run does; a run across an unloaded chunk is not connected and nothing is loaded.
`OilConditioningTests` (11 more in `bwroil`, plus a recipe test in `bwrmektier`; `OilConditioningCcChecks` is the computer faces): only the side in
service filters and loads; the side out of service is changed while the plant runs with the oil never going round, and the cartridge in service
cannot be taken out (menu slots and shift-click); the transfer valve by hand, redstone, signals and CC; an old housing's cartridge loads into
side A and keys are written only when set; hoppers fill an empty slot of either side and take nothing out; the block state shows the lever and
the open lid; a running conditioner bolted on leaves 30 % (the conditioned law to the bit each tick, with the filter too 3 %, back to the
filter-only rate with no FE or stopped, drawing its FE); piped to the tank's suction and fill it does the same and a shut valve in its suction run
cuts it off; a 20,000 L tank with both lasts 190 to 220 h at 25 psig; signals, the six computer faces and the saves; the ports and recipes.
`OilGradeTests` (9 in `bwroil`, plus a recipe test in `bwrmektier`): the standard cartridge and no cartridge leave the oil at its default cleanliness exactly, never hold the pumps back, read 100 % flow and save no new key; one fine housing on the return line holds a full train to 30 % (low and very low alarms, held back, the signals), two pass 60 %, three 90 %, four clear it and each carries a quarter of the load, loaded cartridges bring the alarm back and standard ones in the same housings do not limit; a fine cartridge bolted on the tank holds even the shaft pump's oil back and the transfer valve to a coarse one clears it; each grade leaves its own share of the loss (0.2, 0.1, 0.03) and a full cartridge all of it; a low tank level lowers the flow; a coarse housing in front of a fine one makes the fine cartridge load under a third as fast, the run passes the tightest housing and an unchanged run is not walked again; coarse alone raises the cleanliness, fine lowers it, a conditioner takes it under the default; dirty oil shakes the shaft, wears the bearings and degrades the oil faster; the three grades are cartridges that keep their grade and load in slots, saves, hoppers and a broken housing; the recipes of both grades in both installs; the conditioner's lamp is lit only while it runs.
The pipe shots (`-PbwrPipeShots`) check the oil fixtures on the client: a flange at each turbine port and none between pipes,
brown paint, that the valve's open and shut states reach the client and draw differently, that the duplex housing's four states (lever at A or B, lid shut or open) all draw differently and show what the server set, that the conditioner's pipes join it to the tank, that its lit and dark states draw differently with only the lit one full bright, and that the oil room's filter train, on the tank's return line, is a coarse housing and four fine ones in parallel passing 1.2.
`RftOilTests` (7 more in `bwroil`): the feed pump turbine on the main oil system, its steam inlets and its exhaust (TURBINE-DRIVEN-PUMPS.md, *Tests*).
`OilConditioningTests` also pins the lock: by hand, from the screen and from a hopper the side in service takes nothing even when empty.
