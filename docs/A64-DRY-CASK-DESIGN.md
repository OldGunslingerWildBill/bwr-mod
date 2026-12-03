# A64: dry cask storage (design note)

Nothing here acts on the plant by itself. Loading, lidding, lifting, lowering and driving are all things the player orders.
The thermal model is a readout; it never trips, vents or fails anything.

## 1. What exists today (read before designing)
- **Fuel in the pool**: `SpentFuelPoolBlockEntity` keeps assemblies in `Rack`s (4 cells, one stack of one each). The refuelling bridge
  (`RefuellingBridgeBlockEntity`, `Loc` kinds CORE/RACK/HELD/INTERNAL/PAD) moves one assembly at a time under water; it validates a move
  (`validate`), flies to the cell (`stopFor`), then takes and places the stack (`extractCell` / `insertAt`).
- **Decay heat**: `SpentFuelHeat.decayWatts(stack, gameTime)` = core `AssemblyDecayHeat.powerWatts(burnup, heavyMetalKg, coolingSeconds)`,
  from the `bwr:discharge_time` stamp on the item. A cask uses the same call, so a cask and the pool agree about one assembly.
- **Crane**: `BuildingCraneBlockEntity` is a phase machine (travel, lower, latch, lift, carry, set down, release, raise) with loads that
  are entities while they hang (`PlugSectionEntity`: saved with its chunk, crane keeps only the id) and self-contained lift kinds
  (`CanalGateLift`) with a `Loc` kind each, a plan record, a laydown book and a save/load. `EquipmentPadBlock` is the pad a pad-load is set on.
- **Models**: big machines are Blender headless scripts in `art/models/...`, exported with `tools-export-*.py`, drawn by a block-entity renderer.

## 2. Real references (proportions)
| Thing | Real | Source |
|---|---|---|
| Welded canister for 68 BWR assemblies (MPC-68) | about 1.7 m OD, 4.8 m tall, 68 assemblies | Holtec HI-STORM 100 FSAR (NRC docket 72-1014), ch. 1 |
| Transfer cask (HI-TRAC) | about 2.3 m OD, 4.8 to 5 m tall, up to about 125 t loaded | same |
| Ventilated concrete storage overpack | about 3.4 m OD, 5.9 m tall, about 160 to 180 t loaded, 4 low air inlets, 4 high outlets | same; NAC-UMS and VSC-24 are the same shape |
| Design heat load of an MPC-68 | 36.9 kW | HI-STORM 100 FSAR table 2.1 |
| Cladding temperature limit | 400 C normal storage (570 C short-term) | NRC ISG-11 rev. 3, NUREG-2215 |
| Typical peak cladding at full load, vents open | about 330 to 380 C; outlet air about 90 to 110 C; overpack surface about 60 to 80 C | HI-STORM 100 FSAR ch. 4 |
| Vertical cask transporter | tracked gantry, about 4 m wide, 7 m long, 6 to 7 m tall, 200 t class | NAC and Holtec crawler data sheets |

## 3. The flow, and what is simplified
The real chain is: transfer cask holds an empty canister, is lowered into the pool, loaded, lidded, lifted, drained, dried, welded, set on a
transporter, driven out, the canister is moved into a ventilated overpack. **One object does all of it here: the Dry Storage Cask**, a
canister sealed in a ventilated concrete overpack, sized as the overpack.

1. **Cask pad** (`bwr:cask_pad`, a 3 x 3 m slab, 1 m thick, nine blocks laid by one item): the player lays it on the floor of the spent fuel pool.
   The pad's middle block is the cask's position. The crane sets a cask down only on a whole pad whose 3 x 3 x 6 column above it is clear of every block
   that is not air or water (racks, walls, other casks), so a cask can never clip into stored assemblies. (As built: the pool survey accepts pads and casks in
   its interior; a cask pool wants about 10 m of interior, because the fuel handles stand 4.8 m over the pad and the bridge needs 1.5 m of water over them.)
2. **The cask** is a 3 x 3 x 6 multiblock (one controller cell with the contents, 53 shell cells), round collision. The first one is put on the
   pad by the crane (or placed by the item, same rule, so test worlds and creative work). Unlidded in the pool it is an open canister.
3. **Loading** uses the bridge: new bridge buttons **TO CASK** and **FROM CASK** take the assembly in the selected rack cell into the
   first free cask cell (or the last loaded back to the selected free cell). Bridge move kind `CASK` with the pad's position and a cell number
   0 to 67. The cask must stand in water (at least 1.5 m over its top, the rule the bridge already has for racks). **Fuel moves rack to cask
   underwater only**; nothing else puts fuel in.
4. **Lid** (button on the cask GUI, **SEAL**): needs the cask out of the pool surface (the crane carries it dry), at least one assembly, and
   marks the canister sealed. Unsealing is the same button. A loaded cask that is not sealed cannot be lifted by the crane (so open water
   fuel never leaves the pool). Dry-out, helium backfill and welding are not modelled; SEAL stands for all of it.
5. **Crane**: new lift kind `CaskLift`, pendant buttons **CASK UP / CASK DOWN** (plus computer calls). CASK UP takes the sealed cask from a
   pad or storage pad (nearest to the middle of the pool, or the one named). CASK DOWN sets the cask carried at a named place: a transporter
   (shaft case below) or a **storage pad** (same block as the cask pad; any pad on dry ground works).
6. **Shaft**: the reactor building's equipment hatch is the open vertical column the cask is lowered down. The crane lowers a cask to a
   transporter only if **(a)** the transporter's cask bay centre lies within 0.5 m of the cask's axis at the crane's stop, **(b)** every cell
   of the cask's 3 x 3 footprint from the cask's bottom down to the bay is air (the shaft is clear, no block in the way), **(c)** the
   transporter is parked, upright and empty. Any of those false: the lift is refused with the reason and nothing moves. The crane's own
   range (its rails) bounds the horizontal reach, as for every lift.
7. **Transporter** (`bwr:cask_transporter`, an entity, item "Cask Transporter" spawns it): a tracked vertical transporter, 4 m wide, 7 m long,
   6 m tall, a bay in the middle holding one cask. The player rides it (seat at the cab, WASD, slow: 1.4 m/s top speed, a real crawler
   does about 1 m/s). Saved with its chunk; the cask rides in its save. Driven onto a storage pad, **SET DOWN** (jump-sneak key / the GUI
   button) places the cask as blocks if the footprint is clear; **PICK UP** takes a cask standing under its bay.
8. **Collision**: placed cask = per-cell voxel shapes cut from a circle of radius 1.5 m (6 m tall steps: 5 m body, a 0.6 m lid). The
   transporter and the cask on it get a ring of invisible hard collision entities (3 boxes forming an octagon for the cask, boxes for the
   chassis), so players and mobs stand on and walk round them.

Simplifications, said plainly: one cask object instead of canister plus two casks; no drying/welding steps (SEAL); the 68-assembly capacity
is kept; the 3.4 m overpack is drawn 3.0 m (it must fit 3 blocks), so proportions are 3.0 : 5.6 (0.54) against 3.4 : 5.9 (0.58); the
crane's rating (125 t) is raised for casks only by a flat "cask rating" of 200 t, a game value (a real cask crane is rated for ~125 t + a
redundant yoke, and a loaded overpack is moved by the transporter, not hung, so the crane carries the **canister mass only**, about 45 t
loaded: 68 x 0.3 t of fuel plus basket and shell, below the 125 t rating, and the overpack mass only matters to the transporter).

## 4. Contents and saving
The cask controller block entity keeps `List<ItemStack>` (68 slots, empty = free), the full item with every component
(`FuelAssemblyData`: burnup, valved, degassed, leaking; `discharge_time`), so a unloaded assembly is the same assembly. The same list is
written to a new data component `bwr:cask_contents` on the dropped item, so the cask picked up by hand/transporter/crane keeps its fuel.
New keys are written only when non-default.

## 5. Thermal model (core: `dev.bwr.core.cask.CaskThermal`, pure Java, unit-tested)
Three lumped nodes: **F** (fuel and basket, the hot spot: cladding peak), **S** (canister shell), **O** (overpack outer surface), plus the
chimney air. Heat in `Q` = sum of the assemblies' decay watts. Numbers are tuned to the FSAR figures above at 36.9 kW, 25 C ambient.
- Heat capacities: F 2.0e7 J/K (68 x 0.3 t of UO2/Zr/steel basket), S 1.2e7 J/K, O 8.0e7 J/K.
- F to S: 230 W/K sealed (3000 W/K flooded, an open canister in the pool). Shell to the annulus air: hA 270 W/K. Shell to overpack 22 W/K; overpack surface to ambient 58 W/K. Backward-Euler steps (stable at any step).
- **Air chimney**: flow `m = 0.5 kg/s x sqrt(dT_out / 70 K) x (open fraction)` per cask at full vents,
  `Q_air = m cp (T_out - T_in)`; `open fraction` = unblocked inlets and outlets (min of the two rows) over 4. Zero open: no flow, the shell
  loses heat only by conduction through the concrete (O node), and the cask heats up for hours.
- **Under water** (cask in the pool): all three nodes coupled to the water at 3000 W/K, so the cask sits near water temperature; its
  heat is added to the pool's balance while it stands in the pool and is removed when it leaves (as the racks' is).
- Result: 350 / 189 / 94 / 70 C at 36.9 kW; one of four inlets blocked 358 C, two 373 C, three 413 C; all blocked reaches 400 C in about 22 h.
- **No ticker.** The block entity keeps `(T_F, T_S, T_O, lastGameTime)` and catches up lazily when a player or program reads it, when a
  vent block changes, when the cask enters or leaves water, and when it is lifted. A `simulateSeconds` hook, like the pool's, lets the tests
  fast-forward. Radiation: a loaded cask is a gamma source through its shield: a point source at its middle, `gammaWatts` of the assemblies
  x 0.004 when sealed (concrete and steel, about 0.5 m, 8 half-value layers), registered like the equipment pads.

## 6. Stages
1 cask, pad, loading; 2 thermal model in core + tests; 3 GUI (temperatures, heat load, assemblies, state; gunmetal style; `gui` check state);
4 crane lift, shaft rule, transporter entity, save/reload; 5 Blender models and screenshots (BatchCheck `drycask`); 6 recipes, lang,
loot, tab, CC peripherals, guide, changelog. Stages are committed whole and in order.

## 7. As built (deviations from the plan above)
- The crane integration reuses the turbine hall's load slot (the cask is the item the hook holds) and its dispatch (`CaskLifts`), with the pendant button CASK (up or down
  by what is where). The shaft rule is a swept-column check from the deck up to the carry height; there is no separate hatch block.
- The transporter keeps to the four compass headings (quarter turns) so that its true shape is an axis-aligned box; the cask on it is an octagon of three collision entities.
- Drive: right-click to climb in, forward/back, left/right for a quarter turn. Set down / take up is sneak-right-click over a pad. There is no key binding.
- Heat of a cask in the pool is not yet added to the pool's own heat balance (the cask is held near the pool temperature); this is the one coupling left out.
