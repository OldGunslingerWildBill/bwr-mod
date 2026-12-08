# Buildable containment — alpha.31

The containment controller surveys a closed room, measures its gas volume,
rates the weakest wall column, and links formed reactors and suppression pools
inside it. A leak leaves the reactor uncontained until the boundary is repaired.
The vessel's severe-accident atmosphere remains saved on the reactor.

## Worked example

1. Build a room around one formed 17×17 reactor and one suppression pool. Leave
   ample space around the 28-block-high vessel; an interior around 40×32×34
   blocks is a practical starting point. Make floor, walls and roof from full,
   solid cubes. Multiple continuous layers of strong material increase the
   weakest-spot pressure rating. A pipe or vanilla door in the boundary leaks.
2. Put a **Containment Controller** inside the room. Read its status to confirm
   *sealed*, free volume, weakest spot, openings, and links to the reactor and
   pool. If it reports a leak, fix the named coordinate and let it resurvey.
   Keep the boundary chunks loaded during operation; the controller never
   force-loads them.
3. Use **containment steam/water penetrations** wherever a line crosses the
   wall. Their service is fixed when crafted; orient the straight-through axis
   along the pipe. Power their isolation actuators with FE. The valve fails
   closed when power runs out. Use power/data penetrations for cables and a
   general pass-through for compatible foreign services. A downstream MSIV is
   still a separate steam-line stop valve.
4. Install a 3×3 (or 4×4) **vault door** and a **personnel airlock** at access
   points. Each replaces the full wall opening. Power the vault for its fast
   swing, or use its slower handwheel. A redstone pulse cycles the airlock's
   leaves: inner open, inner close, outer open, outer close. CC `setOverride`
   alone forces both leaves open, which makes a medium leak.
5. Place a **Containment Nitrogen Supply** on an interior wall, connect FE,
   and right-click it with a **Nitrogen Canister**. One canister supplies up to
   72,000 running ticks; purging consumes 4 FE/t. Use CC on the reactor to call
   `setContainmentInerting(true)`, or `setActive(true)` on the supply. Without
   charged, powered equipment the reactor command returns `false`.
   Right-click the supply with an empty hand for its screen: power, canister,
   piped nitrogen, whether it is inerting, and the Stop / Start switch.
6. Build either a **concrete basin** or **enclosed suppression tank** and form
   it before mounting the **Wetwell Vent Valve** beside its shell. Point the
   valve's front toward exterior open air, or through a straight run of up to
   32 high-pressure steam-pipe blocks ending in exterior open air. Cross the
   containment wall with a powered, open steam penetration; a bare pipe would
   leak. Supply FE;
   use redstone, `setActive(true)` on the valve, or reactor CC
   `setContainmentVent(true)`. The reactor command returns `false` without a
   powered, connected valve and a clear discharge. Do not route the outlet
   back into the containment room. Right-click the valve for its screen:
   demand, power, whether it is ready and venting, and the Close / Open switch.
   A **Passive Hydrogen Recombiner** has a screen too (right-click): whether
   the unit counts (in a formed room, the cell above clear) and the room's
   hydrogen, oxygen and recombiner work. It has nothing to switch.

## The doors

**Vault door.** Right-click the leaf for the hand-wheel, or power it (8,000 FE a
stroke) and give it a redstone signal. A stroke first turns the hand-wheel and
slides the latch dogs out of their keepers in the frame, then swings the leaf
into the room about its hinge pin; closing runs the same steps backwards. The
lamp column on the frame's side shows red open, amber moving, green shut and
latched. The seal breaks the moment an opening stroke starts, as before, but you
cannot walk through a leaf you can see across the opening: the opening stays
solid until the leaf is half open, and a closing leaf makes it solid again when
it is half shut.

**Personnel airlock.** Two D-shaped hatches in bulkhead plates with a chamber
between them. Each hatch turns its wheel (3 ticks), then swings into the chamber
(9 ticks); its lamp columns, on both faces of its plate, show red open, amber
moving, green shut and latched. The interlock is decided at once, as before,
so the second hatch can be told to open the instant the first is told to shut;
what you see and where you can walk follow the motion: a hatch is walkable from
8 ticks after it is told to open, and the second hatch starts to move when the
first has finished shutting, so the two are never drawn open together. The
equalising line and its valve wheel in the chamber ceiling are decoration (the
airlock has no pressure); the wheel turns while either hatch moves.

## Computer control and readouts

The controller exposes a `bwr_containment` CC:Tweaked peripheral. Methods:
`isSealed`, `getLeak`, `getFreeVolume`, `getFailurePressure`,
`getWeakestSpot`, `getOpenings`, `getLinkedReactors`,
`setIsolation(x,y,z,closed)`, `isIsolated`, `getBypassFlow`,
`getContainment`, `getHydrogenPercent`, `getOxygenPercent`, and
`getPressurePsig`. `getOpenings` includes each penetration's service,
nameplate, containment rating and isolation state. `getContainment` mirrors
the reactor atmosphere table. The controller status readout covers seal/leak,
volume, weakest spot, openings, and hydrogen/oxygen/pressure. A dedicated
controller GUI is coming in a later GUI overhaul.

Example CC program after attaching a wired modem to the controller:

```lua
local room = peripheral.find("bwr_containment")
assert(room, "Connect the containment controller")
print("sealed", room.isSealed(), "volume m3", room.getFreeVolume())
local spot = room.getWeakestSpot()
if spot then print("weakest psig", spot.ratingPsig) end
for _, opening in ipairs(room.getOpenings()) do
  if opening.service == "steam" then
    room.setIsolation(opening.pos.x, opening.pos.y, opening.pos.z, true)
  end
end
print("hydrogen %", room.getHydrogenPercent())
```

## Known limits

- The room solver uses cubic gas-cell volume and a single atmosphere; it does
  not simulate local gas eddies, stratification, or detailed radiation transport.
- Drywell and wetwell have separate gas inventories, temperatures and
  pressures. Submerged downcomers carry steam to the pool and noncondensables
  to wetwell airspace; vacuum breakers admit reverse flow. Condensation at
  walls and the pool surface is rate limited. CC `getContainment()` reports
  `pressureModel = "drywell_wetwell"`, `pressureNodeCount = 2`, and both
  pressures separately. Each volume remains internally lumped.
- A hydrogen detonation or an overpressure failure opens the weakest spot with a hole sized by the excess pressure and the blast energy, through the standard explosion and block-break events, and the room then surveys unsealed. A hydrogen burn breaks weak fixtures inside the room but not its walls. See [SEVERE-ACCIDENT-UPDATE.md](SEVERE-ACCIDENT-UPDATE.md#accident-blasts).
- Corium heats and ablates the basemat through the alpha.30 lumped accident
  model. It can fail containment, but has no free-flowing fluid mesh.
- Valve and wall ratings are gameplay approximations inspired by engineering
  standards, not safety certifications.
- The vent stack is straight and at most 32 blocks from the valve. Branched
  or bent stacks are not supported in alpha.31.
- The controller GUI is deferred. Use its in-world readout or CC methods.
