# The formed vessel as a solid thing

Code: `mod/src/main/java/dev/bwr/mod/reactor/VesselSolid.java`, `VesselPlacement.java`, `ReactorVesselBlock.java`,
the four classes in `mod/src/main/java/dev/bwr/mod/mixin/`. Tests: `VesselSolidTests` (GameTest namespace `bwrsolid`).

## What the player sees

- **The outside follows the round vessel.** A formed vessel is built as a rectangular box of Reactor Pressure Vessel blocks,
  but what is drawn is a cylinder (radius 0.46 of the box width) with dished heads. Every shell cell used to collide as a full
  cube, so the corners of the box, and the cells round the heads, were invisible walls: a block could not come closer than the
  box, up to several blocks from the steel at the corners of a large vessel. Now each shell cell collides, and is outlined,
  only where the vessel is drawn through it (quarter-block columns, heights to an eighth).
- **Blocks go right against the vessel.** A shell cell the closed vessel never touches is *clear*: empty, and a block can be
  placed straight into it, like into tall grass. The vessel block that was there pops out as an item (not in creative). The
  reactor stays formed for as long as the cell holds a block; an empty clear cell is a hole, as before. Clear cells are the box corners and the cells round the heads; a 3-wide vessel has none.
- **The internals are solid when the head is off.** Steam dryer (rings, vane banks, hoods), steam separators and standpipes,
  shroud head, the top of the core (top guide and fuel tops, one flat floor), shroud, shroud support plate, jet pumps, the
  lower plenum. A player who drops in lands on the dryer; with the dryer out, on the separators; with both out, on the top
  guide. Nobody drops to the bottom head any more. The annulus beside the shroud ends at the shroud support plate.
- **The flooded open vessel and reactor well are water.** With the head off and water in the vessel (and in the well over the
  flange, when the cavity seal holds it), the player swims, sinks, floats, sees the underwater fog, makes bubbles and runs out
  of air exactly as in vanilla water, up to the drawn surface. A closed vessel, a drained one, and everything above the
  surface are as before.
- **The suppression pool is water too.** A formed concrete suppression pool, enclosed tank or ring pool: the cells under the
  drawn surface of its metered water are water to the game (swim, fog, bubbles). An empty pool is air; a ring pool's inner wall
  and dry pit stay dry. The inventory is only read, and a water source the player puts inside still adds nothing to it.
- **The cavity seal plate is the well's floor.** It collides wherever it is drawn, including over the one-block gap and
  through the box corners.

## How it works

`VesselSolid` keeps one `Body` per formed reactor and level (server and client each build their own from the same synced
facts: the envelope, head on or off, which internals are out, internal jet pumps, the cavity seal). A body is a list of
revolved rings and boxes in vessel coordinates, taken from `VesselProfile` (the same numbers the renderer uses).

- Shell cells are real blocks: `ReactorVesselBlock.getShape` asks the body for the cell's shape (cached per cell).
- Inside the box there are no blocks. `EntityMixin` adds the body's boxes to the list `Entity.collide` already gathers, so
  every entity (players, items, mobs) meets them through vanilla movement code. Nothing is written to the world.
- Water: `LevelMixin` answers `Level.getFluidState` with still water for an air cell (or one of the vessel's own cells)
  under the drawn surface of an open vessel or its well. Vanilla does the rest. No water blocks exist, so nothing flows out,
  nothing renders twice, and the reactor's own water inventory is untouched: the hook only reads the level the core reports.
- Small guards: the server's "floating too long" kick ignores a player inside a body's reach (`ServerGamePacketListenerImplMixin`);
  swimming upward out of the surface reads the same fluid (`PlayerMixin`); a block placed under the vessel's water is not
  waterlogged and breaking a vessel block under it leaves air (`VesselPlacement`, `ReactorVesselBlock.onDestroyedByPlayer`).

Why not real water blocks: thousands of block writes on every head lift and level change, square water showing outside the
round wall, a second water surface next to the drawn one, and leaks the moment a shell block is broken. Why not a
player-only movement mixin: bubbles, camera fog, breathing, item and mob behaviour all read the level's fluid, so each would
need its own patch.

The pool: its controller tells `VesselSolid.pool` its box and drawn surface in its own tick (server and client), and the same
hook answers for its air cells. The pool's survey, the relief valves' open-water search and `LoadedWorld.fluid` read the block's
own fluid, so the drawn water is never mistaken for water blocks.

## Cost

One flag (`VesselSolid.none()`) is read first by every hook: with no formed vessel and no formed pool anywhere a call returns
at once. Otherwise each vessel costs one box test and each pool a few integer compares before anything else is looked at. The
fluid hook makes no object per call. `VesselSolidBench` (`-PbwrGameTestNamespaces=bwrsolidbench`) logs nanoseconds per call.

## Forming and old saves

The classic rule (every face cell of the box is a vessel block or a port) is unchanged and is tried first, so every old
vessel forms as before and saves nothing new. Only when a clear cell has been given to another block does the second path
apply: the controller remembers the box (`ShellHint`, a long array, written only in that case) and the clear cells are
excused. A new vessel must still be built whole. If the controller of a vessel with released cells is replaced, put the
vessel blocks back once to form it again.

## Limits

- A block placed in a box cell is only let in where no steel passes, so against the round wall a stepped edge of under one
  block remains (see `closeups/4-blocks-against-the-vessel.png`). The air cells inside the box's corners, outside the round
  wall, take ordinary blocks.
- Thin parts have no collision: core spray rings, feedwater spargers, head studs, lifting rods. Nozzle and port blocks keep
  their full cube.
- The refuelling bridge, mast, grapple and the crane are not entities and are not affected.
- Mods that replace entity collision or fluid lookups wholesale (Lithium-style) are not tested with this.
