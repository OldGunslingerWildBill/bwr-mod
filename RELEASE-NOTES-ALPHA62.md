# Realistic BWR 0.1.0-alpha.62 (final alpha) - release notes

Minecraft 1.21.1, NeoForge 21.1.x. **This is the last alpha: it closes the alpha series (alpha.57 to alpha.62), and the next releases are betas.** Back up your worlds before you update. This is everything since 0.1.0-alpha.61 (about 400 commits). The full technical record, with the numbers and the tests, is [CHANGELOG.md](CHANGELOG.md); this page is the player's version.

Read **Upgrade notes / behaviour changes** (near the end) before you load a world with panels, control switches or redstone converters.

## Re-uploaded jar (2026-12-07)

The first alpha.62 jar did not start: the mod stopped while loading with `NoClassDefFoundError: dev/bwr/mod/devtest/GameTestFilter`. **If you downloaded it, download the jar again.** The jar now on the release page starts, and also fixes nine faults an outside review found:

- An unformed feedwater heater no longer crashes on its first tick; it reports "unformed".
- The moisture separator reheater passes turbine steam through either cold inlet and either hot outlet (the second inlet used to starve the LP turbine).
- Only the reheater's reheat flanges treat steam. A header that touched only a drain or heating-steam flange used to get its steam dried; it no longer does.
- N-16 in the steam travels along the pipes, not in a straight line, so a line that doubles back reads lower and later.
- Dismantling a big off-gas or radwaste machine across a chunk border no longer leaves orphan blocks.
- Placing a Motor-Operated Water Valve at a chunk edge no longer loads the next chunk.
- Pipe monitors that nobody is reading sample every 40 ticks, as intended, not every 10.
- Turning "Requires key" off on a Reactor Mode Switch hands back the key that was inside.
- A key keeps its full name and item data while it is inside a Reactor Mode Switch.

## Control panels and annunciators

- **Annunciator Box.** A new part, a grid of annunciator tiles in a black frame like a real ANN PANEL. Seven sizes from 16x12 (192 tiles) down to 3x6. Every tile is a full window with its own ISA-18.1 sequence (flash, acknowledge, ring-back, reset). Tiles are about 1.5 : 1 rectangles and their engraving is bigger. A blank tile (no wording) stays dark. One horn and one bell per board however many tiles alarm. The control module and CC (`getTile`, `getTiles`, `setTile`, `setTileText`, `setTileMode`) work with tiles.
- **Window modes.** Each window is **Alarm** (the full sequence, as before), **Silent** (flashes and acknowledges but never sounds the horn or bell) or **Indicator** (a plain on/off light, nothing to acknowledge).
- **The panel editor.** Right-click an annunciator panel with the Panel Wrench or the Networking Wrench for a zoomed view of the whole panel: pick a tile by clicking it, edit it in the left column, and pick its signal from a searchable list of every machine on the panel's list. The outline sits on the tile and edits are no longer lost when you leave the screen.
- **Linked control modules.** An annunciator control module, or an ACK / RESET button, can be linked with the Networking Wrench to an annunciator panel it does not touch. TEST flashes every window on every connected board, with a test tone.
- **Better wiring screens.** The Interlock Relay has its own settings screen. The wiring screen stays open and says what a link will do in plain words. Gauge ranges fit on the first link. Selection outlines box the whole machine.
- **The header strip and canopy** are plain painted boards now; mount working annunciator windows on them.
- **Interlock Relay, 60 Hz turbine frequency and the GridSource API** for add-ons (frequency, breaker trip command).
- **Control room GUI makeover.** Machine screens look like part of the plant's control board: gunmetal plates, readout windows, lamps, LED bars, a turbine speed dial, alarm windows that flash until acknowledged.

## Control switches

- **Clockwise closes, counterclockwise opens** on every control switch (classic, General Power and Westingapartment). Turning right raises `close`, turning left raises `open`. See the upgrade notes.
- **Red is on (closed), green is off (open).** The classic switch's red lamp is on the right and the green on the left. The General Power and Westingapartment pistol grips now turn the way their legends say.
- **Device: Breaker / pump or Valve.** A new first setting. Breaker / pump (the default, and what every old switch is) reads red CLOSE and green OPEN. Valve reads red OPEN and green CLOSED, the way NSSS and water valves are engraved.
- **CLOSE / OPEN engraving** on the lamps (classic) and on the target flag (General Power, Westingapartment), fixed white, uppercase.
- **A switch sound that sounds like a switch.** The turn is a recording and a second, softer sound plays when the handle returns to the middle. Switch sound by Marsh, from OpenLWR, used with the author's permission.
- **Redstone Converter.** A new small block that lets a panel switch or button run redstone machinery (vanilla or other mods). Place it against the machine, link it with the Networking Wrench, then link a switch or button. A switch turned right switches it on and left off; toggles and keys are followed; a pushbutton has a role. It never powers this mod's own blocks. Made at the fabrication desk; CC peripheral `bwr_redstone_converter`.

## Reactor Mode Switch and keys

- **Reactor Mode Switch.** A keyed four-position panel switch with a bronze lever handle: S/D, REFUEL, START & HOT STBY, RUN (legends editable). Outputs `position` (0 to 3) and one on/off output each: `shutdown`, `refuel`, `startup`, `run`. It only reports its position; nothing in the mod acts on the plant because of it, so wire it into your own logic. Three sizes: 8 x 8, 10 x 10 (a new one) and 14 x 14 cells. Right-click air with the item to step through them, or hold Left Alt and click for the size picker. It has its own two sounds: a heavy clunk when turned clockwise toward RUN and a lighter click when turned back toward S/D (both synthesised).
- **The key stays in the switch.** Click with the fitting key to put it in; the switch then turns for anyone. Sneak-click takes it out, only at positions marked key removable (S/D and REFUEL by default, a setting per position; real-plant practice not confirmed). A key left in drops when the switch or its panel block is removed.
- **Key Machine and Key Blanks.** A blank in the Key Machine becomes a Panel Key with a hidden random cut; the tooltip shows a short key number and an optional tag you type. With an original key in the machine the output is a duplicate with the same cut, and the original is kept.
- **Locks.** A Key Switch or Mode Switch keyed with a cut key takes only keys with that cut, so only players holding one can operate it. Example: put SLC behind a Key Switch by wiring its `state` to the SLC pump's `run`. Key a Key Switch by sneak-clicking it with a cut key; re-key with the current key in the other hand; a new wrench box forgets a lock's key (panel edit rights). The first cut key used on a new Mode Switch keys it.
- **What it does not stop:** creative mode, a player with panel edit rights, a key handed over, or a duplicate cut from one.
- **Computers** can read the Mode Switch (`list`, `get`, `getInputs`, `bwr_panel_input`) and cannot turn it.

## Alarm sounds

- **TEST horn.** The annunciator TEST tone is now the alarm horn itself and loops cleanly (it used to be the bell).
- **Plain ACK.** The acknowledge sound is the ordinary button click.
- **Ring-back bell.** A cleared alarm rings back with a continuous, soft bell until acknowledged. The horn was moved nearer a real control-room alarm. New client option `alarmHornVolume`.
- Horn and bell no longer end when the board block that keyed them is broken, and SILENCE stops them everywhere on the connected set.
- The panel buttons click (`panel_button_click`, a recording credited below).

## Reactor vessel level and flooding

- **New level readings** from the same differential-pressure maths: shutdown range (0 to +400 in), upset range (0 to +180 in), fuel zone (-310 to -110 in, compensated and uncompensated), as panel signals, CC calls and Bar Gauge presets.
- **The flange is at its real height** (+225 in) and the vessel floods up through the separator and dryer region into the head. With the head off the shutdown range has no reading, as on the real plant.
- **The vessel is solid, hollow and swimmable.** Blocks go right against the round shell, you can drop into the open vessel and stand on its internals, the flooded vessel, reactor well and suppression pool are swimmable water, and the standpipes and separators are real hollow tubes.
- Lifting the head over water above the flange now moves that water to the well at once, and a cavity drain port refuses while the head is sealed.
- Water beside the vessel no longer makes it rebuild its mesh.

## Containment and shield plugs

- **Nitrogen from Mekanism** (as gas) for inerting, **Passive Hydrogen Recombiners**, and a **ring-shaped suppression pool**.
- The nitrogen supply purges to the documented 2 % oxygen. An unloaded containment controller no longer counts as an open wall.
- Break liquid that does not flash, wall condensate and spray water run back to the suppression pool, so a long LOCA on pool suction no longer drains it.
- **Lifting a shield plug section or a canal gate with the building crane now tells the containment**, so a plug in a room's wall opens the room when lifted and reseals it when set down.
- Any block of a formed suppression pool offers the `bwr_suppression_pool` peripheral.
- Dry cask storage: Dry Storage Cask, Cask Pad and Cask Transporter, the cask thermal model, and sealing a loaded cask on a dry pad.

## Feedwater heaters and the steam cascade

- **LP and HP Feedwater Heaters and the Moisture Separator Reheater**, real-size machines, with a realistic heater string (new worlds realistic; old worlds keep the simplified model until you switch it) that gives the real feedwater temperature and costs the turbine its extraction steam.
- **The cascade, as plant operators describe it.** The MSR does not drain to the condenser. Its outlets go to HP heater 1, down the string (HP 2, LP 3, LP 2, LP 1) and from the last heater to the condenser, all on steam line.
- **Condenser inlets anywhere on the shell.** End a steam line on any face of the condenser shell and it joins there with a nozzle, gasket and reinforcing pad.
- **The cascade valve.** A Turbine Steam Control Valve in any cascade line passes its opening of the flow; what it holds back goes straight to the condenser rather than being lost. A new valve starts closed. Readouts in chat, CC and panel signals.
- Loss of feedwater heating now acts towards its real range.
- Also in this release: radwaste (collector tank, filter/demineralizer, resin tank, HIC dewatering, drum compactor), condenser vacuum, the Steam Jet Air Ejector, CAR pump and off-gas holdup bed, fuel wear and fission gas recovery, samarium and per-cell xenon, the rod worth minimizer, N-16 in the steam, and full-size RWCU pumps.

## The reactor feed pump turbine (RFT)

- **Lube oil.** The Turbine-Driven Reactor Feed Pump takes lube oil from a Main Oil Tank through the new **Feed Pump Turbine Auxiliary Oil Pump**, with supply and drain pipes on its console, bearing temperature and damage, and its own shaft-driven pump that takes over near rated speed.
- **Steam sources.** A new low-pressure inlet takes hot reheat steam teed off between the MSR outlet and the LP turbines; the turbine uses that first and main steam for the rest.
- **Exhaust** may go to a feedwater heater's drain in or onto a condenser shell, not only the receiver.
- Turbine-driven pump builds with none of this piped run exactly as before.

## Turbine oil equipment

- **The Oil Filter Housing is a real duplex filter, 3 x 3 x 1:** two vessels, a six-port transfer valve showing which is in service, equalising line, vents, drains and a differential pressure gauge. It works in both placements (back on a Main Oil Tank, or in-line on a Lube Oil Pipe return line).
- **The auxiliary oil pump is a real pump set, two blocks wide:** a three-screw pump coupled to a 15 kW motor on a baseplate. Place it by aiming at the pump end; the motor takes the block on the left.
- **The Lube Oil Valve is a gear-operated hand valve with 12 positions.** A side handwheel on a worm gearbox and, on top, a valve limit switch box: a black housing with a dome over a drum that turns from SHUT (green) to OPEN (red) as the valve moves. There is no percentage scale; part open, the drum stands part turned. Hold the wheel key and scroll to move it one step at a time; the oil it passes follows its opening (the tighter of two valves governs). Right-click still opens or shuts it fully. CC `setPosition(0..11)` and `getStep()`, and a `step` panel signal and command.
- **The Motor-Operated Water Valve is remodelled to match.** A proper motor-operated valve: body and flanges in the water pipe's colours, an electric actuator with its motor and a small declutch handwheel, and the same valve limit switch box on top. The drum now shows the valve's real position and turns smoothly through the 20 s stroke (the valve had no position display before). Its behaviour, connections and saves are unchanged; the outline box is a little wider.

## Generator cooling

- **The Generator Cooling Skid at full size, 5 x 3 x 2,** set across the generator's end: a stator cooling water unit (two pumps, two plate heat exchangers, filter, deionizer, local panel) and a hydrogen gas station (H2 and CO2 cylinder rack, gas control board, hydrogen dryer). Cooling water in and out on its left end, FE on any face; the shaft-driven oil pump still fits above it.

## Heat exchangers

- **Heat moved follows the water flowing through them.** The RHR heat exchanger, the spent fuel pool cooler and the RWCU non-regenerative heat exchanger no longer have fixed MW caps: the duty comes from the flow on each side and the temperature difference (sized from real plant data where it is published). At its design flows (10,000 gpm RHR water, 4,000 gpm service water) the RHR exchanger moves about 27.7 MW at 90 C pool and 35 C cooling water; colder cooling water moves more.
- **Flow readouts** in kg/s and gpm on the RHR heat exchanger's screen and in CC (`primaryFlowGpm`, `secondaryFlowGpm`).

## Instruments

- **Pipe Process Monitor.** A water-line spool with a strap-on radiation detector and an instrument box. Drop it into a water line and it reads the water's temperature, flow (kg/s and gpm) and radiation (the reactor water's activity on lines joined to the vessel, plus the local field). High-radiation (water in the line only) and high-temperature alarms with your own setpoints; CC peripheral `bwr_pipe_monitor` and Networking Wrench signals. Alarms are signals only.
- **Lube Oil Pipe Monitor.** The same idea for the turbine oil lines: a lube oil pipe spool with an instrument box, a pressure gauge and a thermowell. It passes oil like plain pipe and reads the oil temperature, pressure (psig) and pump flow of the oil equipment its line reaches; a shut valve cuts the run. High oil temperature (default 65 C) and low oil pressure (default 15 psig) flags with your own setpoints; the low-pressure flag is up while the oil pumps are off. CC peripheral `bwr_oil_pipe_monitor` and Networking Wrench signals. Flags are signals only.

## Performance

- **Lighter server ticks.** Big machines check that they are whole once per tick instead of on every ask (pump gauges and cables about 10x cheaper), the turbine train is cached between ticks (about half the turbine hall's cost), the reactor's periodic structure check and flux-solve setup allocate far less, and panel end-of-cycle / burnup signals are cached. Server memory churn per tick is roughly halved. Several renderer fixes on the client.

## Turbine sounds and bearing smoke

- A running turbine hall **roars**, louder with load.
- A bearing run dry of oil **wails** (a grinding, high, unsteady sound, nothing like the overspeed whine) and **smokes**, from thin wisps to a heavy plume as the damage builds. A stopped shaft with hot bearings still smokes. Sound and smoke only; nothing new trips.

## Fixes from the bug hunt

- Annunciators: a manually reset tile that was acknowledged now stays steady until RESET; only the tile whose input changed is judged; a panel that unloads no longer sends neighbour updates.
- Redstone Converter is no longer a full opaque cube, and a broken powered converter lets go of what it powered.
- Dry cask and fuel: nothing is lost when a machine is broken (waste, drums, resin, oil drums, hydrogen cylinders drop), leaking assemblies leak, carried casks give dose.
- CC:Tweaked: desk-corner peripherals attach properly, truthful errors, no duplicated refreshes.
- Physics: core spray that boils on the clad becomes steam; fuel out of the water no longer boils the vessel with full power; hydrogen burns heat the containment; the zirconium-steam reaction runs at the real Baker-Just rate (5.4 times faster); steam tanks mix pressures by mass; signed generator output while motoring; a closed breaker no longer motors a sagging shaft for free.
- Refuelling bridge, menus, lamps, vault doors, RWCU reject and ADS valve fixes (see the changelog for each).
- A melted core ruins the reactor, and breaking a ruined vessel leaves corium.

## Testing tools

Test harness only, no change to the mod: the core acceptance suite and the client checks run in parallel, `-PbwrGameTests=<names>` and `gates\quick.ps1` run a few GameTests without the whole gate, and the `gates\` scripts run the release gates (TESTING.md).

## Upgrade notes / behaviour changes

- **Control switches: clockwise now CLOSES and counterclockwise OPENS.** The right turn raises the `close` output (the on action, with the red lamp) and the left turn raises `open` (the off action, green lamp). It used to be the other way round. Wiring is by port, so **a build wired to `open` now acts on the left turn** and one wired to `close` on the right turn. The `position` output is unchanged (-1 left, 0 NORMAL, +1 right). Saved switches keep their legends and captions; new ones read CLOSE on the right and OPEN on the left.
- **Redstone Converter links made before this release need relinking.** A converter linked to a control switch now listens on `close` for on and `open` for off, so an old link acts the other way round until you link it again (right-click it with the Networking Wrench).
- **Old annunciators are kept as legacy.** The old single-window annunciator loads from old saves unchanged and still works, is no longer in the creative tab, and the desk recipe now makes the Annunciator Box. A box placed by a test build with one cell per tile keeps its old shape; pick it up and place it again for the new one.
- **Old oil filter housings are kept as legacy.** A single-block Oil Filter Housing in an old world works exactly as before with its cartridges, but can no longer be placed. Right-click it with a housing item to rebuild it at full size (when there is room).
- **Old single-block auxiliary oil pumps** keep working; right-click one to set its motor beside it.
- **Old Lube Oil Valves** load as fully open (position 11) or shut (position 0).
- **Old single-block Generator Cooling Skids** keep working; right-click one with a skid item to rebuild it at full size (remove its old side water pipes first).
- **Heat exchanger duty changed.** The RHR, spent fuel pool and RWCU coolers now move heat according to flow and temperature, not a fixed cap; with the game's cold 13 C water they can move more than before. The RHR exchanger's cooling-water side now takes at most 10,000 gpm (it used to take far more), so a build that relied on huge cooling-water flow moves heat according to the real design.
- **Cask sealing now happens out of the pool.** A loaded cask is lifted out of the pool onto a dry pad and sealed there (lift, drain, dry, weld); unsealing still happens in the pool, and only a sealed cask goes onto a transporter.
- **Heater and MSR drains take steam lines.** The `DRAIN_OUT`, `DRAIN_IN` and MSR drain ports of the feedwater heaters now take steam line (pressurised tube), not water pipe. A drain that was water-piped to a condenser make-up flange keeps working.
- **Feedwater heating:** new worlds use the realistic string; existing worlds keep the simplified model unless you switch it.
- **The turbine is a 60 Hz machine** (rated 1,800 rpm, was 1,500). Old saves are scaled on load so a unit at synchronous speed stays there.
- **Tile shape:** annunciator box tiles are 3 x 2 panel cells (about 1.5 : 1), not square.
- **Zirconium-steam reaction is faster** (real rate), so an uncovered core makes hydrogen and heat sooner.
- **Vessel flange moved to +225 in.** Old saves load with their water kept in kilograms; nothing is made or lost.
- **Control switch target flag** is no longer a setting; the old "Target red after" value in a save is ignored.
- **Key Switches and old keys are unchanged.** A Key Switch with a text key code still takes its anvil-named Panel Key exactly as before. Only locks keyed with a cut key from the Key Machine are restricted to that cut.

## Credits

- Switch sound by Marsh, from OpenLWR, used with the author's permission.
- `panel_button_click.ogg` (alpha.66) is a recording, not synthesised. It is "button-press-3" by Dragon Studio on Pixabay (`dragon-studio-button-press-3-386171.mp3`, Pixabay id 386171), supplied by the project owner and used under the [Pixabay Content License](https://pixabay.com/service/license-summary/): use inside a game or mod is allowed and no attribution is required; the sound may not be sold or redistributed by itself as a sound file, and it is **not** under the repository's `LICENSE`. `alarm_acknowledge.ogg` is this same click alone.
- Every other sound is synthesised from code. Full list: SOUND-CREDITS.md and THIRD-PARTY-NOTICES.md.
