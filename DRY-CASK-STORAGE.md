# Dry cask storage

Spent fuel that has cooled for years leaves the pool in a **dry storage cask**: a welded canister of 68 assemblies sealed inside a ventilated concrete overpack,
loaded under water, lifted out by the reactor building crane, carried by a tracked transporter and set on a storage pad where it cools by the air going up between
the canister and the overpack, with no power and no pump. Design notes with the real figures and what is simplified: [docs/A64-DRY-CASK-DESIGN.md](docs/A64-DRY-CASK-DESIGN.md).
Nothing here acts by itself; every step is something the player (or a program) orders. Temperatures are a readout and trip nothing.

## What you build

| Thing | Size | How |
|---|---|---|
| **Cask Pad** (`bwr:cask_pad`) | 3 x 3 m slab, 1 m thick | One item lays the whole slab: click a floor, the clicked face's block is the middle. Needs 3 x 3 m clear with firm floor. In the spent fuel pool it marks where the crane may set a cask; on dry ground it is the storage pad. Breaking one block takes the slab and gives the item back; a pad with a cask on it cannot be broken by hand. |
| **Dry Storage Cask** (`bwr:cask`) | 3.0 m across, 5.6 m tall | Used on a pad it stands there (the crane does the same). 54 blocks with a round collision shape (radius 1.5 m body, 1.3 m lid), harder than obsidian (hardness 150, blast resistance 3.6 million): explosions and the mod's accident blasts do not touch it. Breaking any block takes the whole cask down and drops it as one item with its fuel. |
| **Cask Transporter** (`bwr:cask_transporter`) | 4 m wide, 7 m long, a 1.4 m deck, a gantry round the middle | Used on the ground it stands there facing you. |

A spent fuel pool for casks needs more water than the racks do: the assemblies' handles in a cask stand 4.8 m over the pad and the bridge needs 1.5 m of water
over them, so the pool wants **about 10 m of interior** (11 high outside) with the pad on the floor. The pool accepts pads and casks in its interior.

## The steps

1. **Pad in the pool.** Lay a Cask Pad on the pool floor; set a cask on it (the item, or the crane).
2. **Load, underwater only.** The refuelling bridge's moves now include casks: a cask cell (1 to 68) is a place like a rack cell (`Loc` kind CASK; the computer
   `queueMove` and the crane-style buttons name it by the pad's middle block and the cell). The cask must stand in the pool with 1.5 m of water over the fuel and
   its canister **open**; fuel moves rack to cask (or back) one assembly at a time under water, and nowhere else.
3. **Seal.** On the cask's screen, SEAL / UNSEAL (or the computer's `seal()`). Sealing needs fuel in the canister and the cask **out of the water** (it is drained, dried
   and welded dry; not modelled step by step); unsealing is done in the pool. As in a real plant (lift, drain, dry, weld) the crane may lift a loaded cask
   that is **not yet sealed** out of the pool onto a dry pad, and you seal it there; only a sealed (or empty) cask goes onto a transporter.
4. **Lift.** The crane pendant's **CASK** button (the computer's `queueCask`) takes a loaded cask from its pad (open: to a dry pad to be sealed; sealed: to a free transporter), or from a transporter to a free pad,
   or sets a cask on the hook down on a pad. The hook carries 38 t + 0.3 t an assembly (the canister), under the crane's 125 t rating.
5. **The shaft.** The crane lowers a cask onto a transporter only down an **open vertical shaft**: the transporter parked (no driver, not moving), empty and under the crane's reach, the
   cask's whole 3 x 3 m column clear of any block from the deck up to the height the hook carries it at, and the runway high enough (the cask hangs 7.8 m under the hook).
   Otherwise it refuses and names the block in the way. A girder beside the 3 x 3 m column does not matter; one across it does.
6. **Drive.** Right-click the transporter to climb in; forward and back, left and right for a quarter turn. At most 1.4 m/s. Get out (sneak) to park it.
7. **Set down.** Park the cask over the middle of a cask pad (within 0.5 m) and sneak-right-click with an empty hand: the cask is set on the pad (if its 3 x 3 x 6 m place is clear). The
   same click over a pad with a cask on it takes the cask up; anywhere else with nothing on it, it gives you the transporter back as an item.

## The screen and the numbers

Right-click a cask. The big windows are the peak cladding temperature (with the 400 C licence limit marked on the meter and a time-to-limit estimate), the heat load in kW and
the assemblies loaded; under them the canister shell, the outer surface, the four low inlet and four high outlet vents (a block placed against one shuts it), the air in and out,
the air flow and the water over the fuel. The model (`core/.../cask/CaskThermal`): three lumped masses (fuel and basket 2.0e7 J/K, shell 1.2e7, overpack 1.0e8) and chimney air,
tuned to a HI-STORM 100 MPC-68 at 36.9 kW, 25 C: cladding about 350 C, shell 190 C, air out 95 C, surface 70 C. With every vent blocked the limit is reached in about 22 hours.
Heat is the sum of the loaded assemblies' decay power (the pool's own curve), so 68 assemblies of 45 GWd/t reach the design load after about 9 years. Under water the cask sits
near the pool temperature. No ticker: the temperatures are kept with the game time they were true at and caught up when something looks at the cask or changes its surroundings.
A loaded cask is a radiation source (a sealed one passes 0.4 % of the gamma: about 0.5 m of concrete and steel).
At the design load (68 assemblies, 36.9 kW) that 0.4 % still leaves **about 65 Sv/h at 1 m from the cask's middle** (roughly 10 Sv/h at the side, 0.65 Sv/h at 10 m and tens
of mSv/h at 50 m) in the game's dose model, far more than a real HI-STORM reads; the number is the game's scale, not a licensing figure. A storage pad is a lethal area:
put a wall of concrete or water round it. The same source is read wherever the cask goes: as an item in a pocket or on the ground, hanging from the building crane's hook, and on a
transporter (the gamma is the loaded assemblies' decay heat, times 0.004 when the canister is sealed).

## Computers

`bwr_dry_cask` (on the cask): `getStatus()`, `getAssemblies()`, `seal()`, `unseal()`. The building crane peripheral gains `queueCask([x, y, z])` and `getCaskTransporters()`.
