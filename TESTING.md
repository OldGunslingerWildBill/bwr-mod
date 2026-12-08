# Testing and release verification

The repository maintainer owns the release checks below. Contributors should
run the checks affected by their changes; the GitHub workflow repeats the
headless checks on every push and pull request, and supports manual dispatch.

## Accident blasts (GameTest namespace `bwrblast`)

The rumble (RUMBLE.md) has its own GameTest namespace `bwrrumble` (`RumbleTests`, 11 tests, batches `rumble` and `rumble_turbine`; `-PbwrGameTestNamespaces=bwrrumble` runs just those; the default run includes them) and a core `RumbleLawTest` (8). The opt-in client check `:mod:runRumbleClientCheck` (`RumbleClientCheck`, no world needed, through `run-mc.ps1`) decodes the two loops (the pool loop is the owner's recording) with the game's decoder, samples the camera shake (bounded, smooth, `screenShake` 0 is nothing) and runs the loops through the real sound engine; its report is `mod/run/rumbleClientCheck/rumble-check/results.json`.

The turbine accident sounds (TURBINE-MAINTENANCE.md, "Sounds") have `TurbineSoundTests` (9, namespace `bwrturbine`): the kilometre-range bang and excursion are checked through the packets `BlastSounds` sends to fake players (gain with distance, the muffled variant behind a wall, a player 2 km away in unloaded chunks told with no chunk loaded), the rest through NeoForge's `PlayLevelSoundEvent`, so they check the sound, place, volume, pitch and range of the real `ServerLevel.playSound`. `:mod:runRumbleClientCheck` also decodes the new files and exercises the client's delay and variants.

The physical accident blasts (`AccidentBlastTests`, fixtures from x = 700,000; see SEVERE-ACCIDENT-UPDATE.md) have their own namespace like `bwrtick`, so `-PbwrOnlyBlast` runs just them (about a minute). The default run includes them. Each test was proved to fail when the behaviour it covers is removed; the mutations and the failing lines are in the commit notes of the accident-blast branch. The client check `-PbwrAccidentBlastCheck` (`:mod:runTurbineModelCheck`) saves 1920 x 1080 pictures, before and after, of a hydrogen detonation breaching a containment room and of a vessel head failure, to `mod/run/turbineModelCheck/accident-blast-client-check/`.

The vessel head as a missile has its own GameTest class, `HeadMissileTests` (same namespace, batch `headmissile`, fixtures from x = 710,000, chunks around a fixture force-loaded for the length of the test so the head entity ticks, released after): the same failure is held by a thick stack of concrete and not by a thin one; a lower failure pressure is held by a thinner stack; a strong plug lodges the head under it; each of the three shield plug concrete tiers holds the same failure that one row fewer (or the next weaker tier) does not, and the tiers rate 5.8 * sqrt(R) and rank above obsidian; a head that gets through flies, lands, digs a bounded crater and rests; a flying and a resting head survive a save and reload; one failure throws one head, a reload throws none and an old save with a failed head throws none; a cancelled break event and bedrock stop the head. The pure arithmetic is `HeadMissileTest` in the core acceptance suite. The client check `-PbwrAccidentBlastCheck` now also saves the head in flight, landed, held under an obsidian plug, and the vessel without its head.

## Server tick cost and chunk boundaries (GameTest namespace `bwrtick`)

Two development tools and their tests live in the `bwrtick` namespace, so `-PbwrOnlyTick` runs just them (about a minute,
instead of the whole suite) while they are being worked on; the normal `:mod:runTurbineGameTest` runs everything.

**Tick cost.** `dev.bwr.mod.TickProbe` times our block entity tickers, our server tick handlers and the scheduled ticks of
the assembly blocks with `System.nanoTime` and reads the allocation counter of the server thread. It is off (and costs a
static boolean test) unless the JVM has `-Dbwr.tickProbe=true`; with Gradle, `-PbwrTickProbe`. `TickBudgetTests` builds a whole
plant in force-loaded chunks (`PlantKit`: a formed, fuelled 15 x 15 reactor with all 185 drives, two recirculation
pumps, two main steam lines with MSIV and turbine outlet, a suppression pool with an RHR loop, feed, HPCS and LPCS pumps with
tanks, a condenser, a cooling tower and circulating pump, a sealed 21-block containment room, two boards of 24 panel gauges
bound to plant devices with the linker, a fake player watching the chunk so that update packets are built), lets it settle
and measures 700 ticks. With the probe on it prints `TICK PROBE` lines (mean and worst microseconds and kilobytes per
server tick, per system, plus `SPIKE` lines for any system that used 8 ms in one tick), `SIGNAL COST`, `CABLE COST` and
`SCAN COST` tables, and with CC present `CC COST` (what one pass of every getter of each peripheral costs the server thread).
What the test **asserts** is work, not time, so it is stable on a loaded machine: over the window no pipe graph may have been
rebuilt more than 40 times, no rod bank re-surveyed more than 5 times, and the sectioned scans may not have read more than
200,000 blocks. `-PbwrJfr=<file.jfr>` records a Java Flight Recorder profile of the run (`jfr print --events jdk.ExecutionSample`).

**Chunk boundaries.** `ChunkLinkTests` lays steam lines and a water line along X across chunk borders and takes chunks away
by dropping their tickets and waiting until the chunk object is gone, then brings them back through the ticket system with the
plant running (`ChunkLab`, `Script`). A forced chunk keeps everything within two chunks loaded, so a chunk only unloads when
every forced chunk is three or more away: a line that must lose a middle chunk is seven chunks long. The cases: the outlet
chunk of a four chunk line unloads and reloads; the middle chunk, holding an isolation valve, of a seven chunk line unloads;
the reactor chunk unloads under an outlet that keeps its ticket; a tube is broken and put back on each side of a chunk border
(and the two tubes at the border must grow arms toward each other); every chunk of the plant is saved and read back; a line
that crosses the world border at the largest block coordinates; a water pipe 97 blocks long to a tank, with water conservation
checked to the millibucket; an old single-block pump whose first scan cannot see its tank's chunk. Every test also fails if
something of ours loaded a chunk by reading a block in it (`ChunkEvent.Load` with one of our frames on the stack), logged a
warning or error (`LogWatch`), or rebuilt the network on every tick. `SyncLoadAudit` does the same watching over the whole
GameTest run and prints `SYNC LOAD AUDIT` lines for any chunk our code loaded synchronously. The one known path is the containment room scan (`ContainmentControllerBlockEntity$Scan.advance`): `Level.isLoaded` follows tickets, so a boundary chunk that has a ticket but is still being read makes the following `getBlockState` wait for it. The acceptance tests that force chunks and scan in the same tick depend on exactly that read (a chunk loaded this tick is not yet visible to `getChunkNow`), so it was left as it is; the wait is for a load already in flight, never a new one. The survey is now spread over ticks (4,000 cells a tick), but those tests (`releasedOverrideAndReloadKeepMediumLeak`, `forcedAirlockIsAMediumReactorLeak`) still drive the whole survey by calling the controller's ticker in a loop inside one game tick, so a survey that skipped a cell whose chunk is still loading and retried it next tick would never finish there; the wait was left for that reason.

**Fixtures that share a level (flaky tests).** The tests of one batch run at the same moment on one level, and the GameTest server ticks in about half a millisecond while the chunk system works in wall-clock time. Two rules follow, and `FixtureChunks` and `FixtureWait` carry them. (1) Never call `ServerLevel.setChunkForced` from a test: it is a flag, so one fixture releasing a chunk it shares with another took the other's ticket away (`FixtureChunks.force(level, owner, cx, cz, on)` keeps the owners; the fixture's own origin or instance is the owner, and a call without one is owned by the test class). A `FIXTURE CHUNKS SHARED` line at the end of a run's output names two fixtures that overlap. (2) A wait for chunks, entities or block entities that polls "at most N ticks" must call `FixtureWait.pace(level)` on every poll that finds it not ready (or use `Script.awaitChunks`), which makes the poll a real 50 ms tick, once per server tick however many tests wait; a bound of N ticks is then N / 20 seconds. Unpaced, an 80 tick wait was 40 ms, and a chunk's entities (without which its block entities do not tick) take longer than that to come back from disk on a busy machine. `FIXTURE WAIT` at the end of the run says how many polls the longest wait needed. To see whether a test is sensitive to the load, run the suite with some busy processes beside it (about 8 on a 16 thread machine).

**The two spikes it found.** The containment survey reads at most `scanCellsPerTick` = 4,000 cells a tick, its completion tick rates faces with what is left of that budget and later ticks rate 1,333 faces each (`Containment.survey`, `Containment.complete`, `Containment.strength` in the probe). The reactor's 1 Hz nodal flux solve is assembled on the server thread (`Reactor.flux start (assemble)`, about 2 ms) and iterated on the `bwr-flux-N` pool; its answer is applied 20 ticks (one refresh interval) later, waiting for the worker only if it is not done (`Reactor.flux wait for worker`). The GameTest server runs the plant unthrottled, about 1 ms a tick, so 20 ticks there are shorter than one solve and the probe shows the wait; at 20 ticks a second there is none (a core stepped at that pace: worst step 23.6 ms immediate, 2.4 ms on the pool). `FluxAsyncTests` (batch `fluxasync`) runs the plant fixture's reactor for 30 s with `DEFERRED_ASYNC_CHECKED`: every solve is iterated on the pool and again on the server thread from the same assembled problem, and the apply counts any difference in any bit; it asserts there were none, on at least 28 solves. Two runs of the whole plant fixture are not comparable for this: with both inline they already differ by about 0.01 % of power after 30 s, which is the fixture, not the solve. In the core, `DeferredNodalRefreshTest` checks that the split solve equals `solve()`, that a pool core and an inline core give identical records after 60 s of burnup, flow and rod motion, and that a refresh in flight survives a save and a discard. `-Dbwr.fluxAsync=false` runs the mod's reactors inline (same results, the solve on the server thread); the core acceptance suite runs `NodalRefresh.IMMEDIATE`, the old behaviour, because it calls `ReactorCore.step` directly.

## 45 degree corners and runs (CONTROL-PANELS-SPEC.md section 14)

`DeskCornerTests` (12 tests, the single corner, inside and outside) and `AngledRunTests` (16 tests, the modular desk and tall panel runs, both
hands) are in the namespace `bwrcorner` (own `empty` template, kept out of the jar); `-PbwrGameTestNamespaces=bwrcorner` runs just
those in about two minutes, the normal run includes them. Fixtures at 150,000 / 150,000 and 150,000 / 151,000. They check the plan
(the pieces partition a run of 0 to 3 units, one face core per layer), the frames of every unit face (the angle, the cell shape and the
handedness are the straight panel's, the columns to the operator's right whichever hand), the shapes under every cell of every face, the
block models of every part in both hands under every cell, placing every piece for every facing and hand, refusal of the whole piece,
building a run by clicking (bend A against a straight run, units snapping against the open end, one more unit, bend B), the facing and hand
taken from straight runs, breaking any block (that piece alone, one drop, the finish, the components), aiming through a real block ray cast
and mounting on every face of every unit, operating and wiring through the real packet handlers, groups, finishes, saves, registration and
recipes. The panel client check has the single-corner stages `corner-inside-run-corner-run`, `corner-inside-face`, `corner-outside-*`
(`-PbwrPanelClientStages=corner-inside,corner-outside`) and the run stages `angled-run-desk-inside-3-piece-by-piece`, `angled-run-desk-inside-3-face`,
the same for `desk-outside`, `tall-inside`, `tall-outside`, and `angled-run-room-tall-inside-fills-the-corner` (`-PbwrPanelClientStages=angled-run`):
pictures of the runs with parts mounted, and the client's own aiming finds the dial at the middle of the face.

## Reactor-bred isotopes (BREEDING-TARGETS.md)

- **Core** `BreedingTargetsTest` (in `:core:acceptance`): the cobalt calibration, every new kind completing at its rated time, yields against the hand formula and the starting atoms, one cassette one ingot, the U-233 driver.
- **GameTests** `BreedingTargetTests` live in the namespace `bwrbreeding` (own `empty` template in `data/bwrbreeding/structure`), batch `breeding`; `-PbwrGameTestNamespaces=bwrbreeding` runs just them. Each of the six targets is irradiated in a real controller core and harvested; plus the carried dose, the fuel list against the physics, the RTG, the recipes, the U-233 fabricator route, a save, and bismuth from uranium ore.
- **Client pictures** `:mod:runTurbineModelCheck -PbwrBreedingClientCheck` (`BreedingClientCheck`, into `run/turbineModelCheck/breeding-check`).

## Thorium ore, its byproducts and the thorium fuel route (THORIUM.md)

- **GameTests** `ThoriumOreTests` live in the namespace `bwrthorium` (with its own `empty` template in `data/bwrthorium/structure`); `-PbwrOnlyThorium` runs just them. They cover the
  blocks and tools, tags, recipes, the drops (raw thorium with and without Silk Touch and Fortune, and the byproducts' chances), the radium capsule as a carried gamma source, the
  fabricator's thorium costs, a real fabricator making all three grades, its slot, its save and an old save, the biome table read back from the datapack and the server option.
  Core `ThoriumMassBalanceTest` works the three grades by hand.
- **`:mod:runWorldgenCheck`** runs the thorium half after the uranium half, on the same server: the same 64 x 64 chunks in one flat dimension per thorium group
  (`bwr_check:flat_th_highland`, `_placer`, `_lowland`, `_ocean`), then the old-chunk proof with `thoriumOreGeneration` off and on again.
- **`:mod:runTurbineModelCheck -PbwrThoriumClientCheck`**: 1920 x 1080 pictures of a thorium vein cut, the ore in the wall of a gallery, the blocks and the items
  (`run/turbineModelCheck/thorium-check/`); the fabricator's thorium screen is the GUI check's `fabricator-thorium` scenario.

## Uranium ore and its world generation (URANIUM-ORE.md)

- **GameTests** `UraniumOreTests` live in the namespace `bwruranium` (with its own `empty` template in `data/bwruranium/structure`); `-PbwrOnlyUranium` runs just
  them in about a minute, the default run includes them. They need no world generation: the vein geometry is pure (`UraniumVeins`), the biome table is read back from the
  loaded datapack, and the server option is tried on the real biome modifier with a copy of a biome's generation settings.
- **`:mod:runWorldgenCheck`** boots a dedicated server on a fresh normal world (seed 20261022) with the datapack `mod/src/devtest-pack/bwr_check` (one flat dimension per biome group:
  `bwr_check:flat_arid`, `_highland`, `_semi_arid`, `_lowland`, `_aquatic`), then, a step per tick: generates the same 64 x 64 chunks in each flat dimension and counts uranium blocks
  (the only difference between them is the biome); generates the chunks round one vein of the real overworld; and generates a block of chunks with the option off, then the ring round it
  with the option on, comparing every block state of the first block before and after. It prints `BWR WORLDGEN CHECK:` lines (the table, the largest connected vein bodies, the cost)
  and ends with `PASS` or `FAIL: ...`; the Gradle task fails the build without PASS or on an ERROR from the mod or a `Detected setBlock in a far chunk` line. It takes about 13 minutes (the
  chunk generation of the flat dimensions is most of it). Log: `mod/run/worldgenCheck/logs/latest.log`. `-PbwrNoCC` and `-PbwrNoMekanism` work as for the other run tasks.
- **Pictures:** `:mod:runTurbineModelCheck -PbwrUraniumClientCheck` (class `UraniumClientCheck`) generates a normal world, finds an arid vein from the seed, digs an open cut down to its
  mid-plane and saves four 1920 x 1080 pictures to `run/turbineModelCheck/uranium-check/`: the cut from the air, the ore close up, the blocks beside iron's, and the items.

## Automated checks

The full core display adds GameTest classes `FcdRodTests` (rod selection, steps, continuous stepping; fixture
75,900), `FcdIndicationTests` (indications, LPRM strings, coordinates; 77,900), `FcdDisplayTests` (layout, mirroring,
span and refusals, unbound, unformed and old saves, matrix presses; 79,900), `FcdSnapshotTests` (the codec and one
patch per change; 81,900) and `FcdModelTests` (style table and model file contracts). They run in their own batch
`fcd` on a real formed 15 x 15 reactor and a panel wall, and need CC for nothing. `:mod:runTurbineModelCheck
-PbwrFcdClientCheck` (stages with `-PbwrFcdClientStages`, comparisons with `-PbwrPanelImmediate`,
`-PbwrFcdLegendsPerFrame` and `-PbwrFcdProcedural`) measures frame cost and writes screenshots to
`run/turbineModelCheck/fcd-check/`; it fails if the legend cache is not used.

The audit fixes of 2026-10-21 add the GameTest class `AuditFixTests` (fixtures at 230,000 / 230,000 and east, 232,000 and 234,000): game modes
(spectator and adventure against every panel, mimic, wiring and networking packet), the per-player rate limits and their cleanup on logout,
Spring on a latched joystick and control switch reaching the sinks, the 2 m desk against the group size cap, the mimic draft codec, the client
panel index, and (CC:Tweaked present) the CC port machine cache after an empty answer (`AuditCcChecks`).

The multiplayer check (`:mod:runMultiplayerCheck`, a dedicated server and two real clients) and the GameTest `PanelHeldControlTests` (a held rod control
is released when its panel chunk unloads; fixture 85,900) are described under "Dedicated server and two real clients (C3)" below. The
GameTest run prints its own total of required tests at the end; that printed total is the count, so it is not repeated here.

APRM calibration (heat balance, per-channel gain and error, the bounded manual `aprm_<n>_gain` command) is covered by
the core test `AprmCalibrationTest` (6 checks: heat balance closes on the model power at a steady rated core and reads
zero with no steam, a miscalibrated channel is recalibrated by hand to within 0.5 points, all six channels calibrate
independently and the gains survive a state round trip, the bounds refuse and change nothing, nothing recalibrates by
itself) and the GameTest `AprmCalibrationTests` (fixture origin 175,840; real formed 15 x 15 reactor and signal command
path, plus the CC peripheral when CC is present; a save and reload). The GameTest fixture has no recirculation pumps, so
it stages the core at power and runs it on the core with a stand-in turbine and feedwater pump until it is steady before
anything is compared; the logged `APRM CALIBRATION GAMETEST` lines show the heat balance agreeing with the core.

`:mod:runTurbineModelCheck -PbwrGridClientCheck` (class `GridClientCheck`) places the Grid Tie and four FE Meters facing north,
east, south and west in a disposable creative world and writes `grid-tie-and-meters.png` and `meters-arrows-close.png` to
`run/turbineModelCheck/grid-check/`; the arrow on each meter's top face points toward its output.

The control-room furniture (ROOM-FURNITURE.md) adds the GameTest class `RoomFurnitureTests` (11 tests, fixtures around 110,000 /
110,000, each run once the fixture chunks answer entity lookups so drop counts are real): registration with item, recipe, loot
table, lang name and creative tab entry; every piece placed through the real item for all four facings with the footprint
checked; every block of every multi-block piece broken through the real player game mode (survival: the whole piece goes and
exactly one item drops; creative: nothing drops) and removed by command or neighbour update; nothing placed when any block of
the footprint is blocked or the top is above the build limit; the desk monitor cycle and the round desk flip; shapes for every
facing (desk height 0.75 m, free kick space); and every state surviving a save. `:mod:runTurbineModelCheck -PbwrFurnitureClientCheck`
(class `FurnitureClientCheck`) builds a small control room in a disposable world, checks that every furniture state bakes to quads
with no missing texture, and writes eight pictures (seven of the furnished room and one of the inventory icons) to `run/turbineModelCheck/furniture-check/`.

Flashing-lamp cost (C2) is measured by `-PbwrPanelPerformanceCheck -PbwrPanelPerformanceStages=annunciators-off,annunciators-flash`
(the 16 x 8 wall with 50 annunciator windows, normal then all flashing) and by `-PbwrFcdClientCheck
-PbwrFcdClientStages=columbia-scram-perf` (a 185-rod full core display, frames before and for 8 s after a scram). Flashing is drawn
per frame from game time, so it never rebuilds a block buffer: the annunciator walls rebuilt exactly 128 buffers per stage, the same
as the plain wall. Local results (one machine, frame times drift 2x between the first and later stages of one run, so compare
pairs): flashing minus normal came out between -1.0 and +1.1 ms, about +0.3 ms on average over six pairs; the display during a
scram averaged 0.50-0.60 ms (p95 0.7-1.0 ms) against 0.53-0.63 ms steady, with about 25 single-block rebuilds of about 2.4 ms in
the 8 s, one frame over 16 ms. Neither is near the 2 ms limit, so no renderer change was made.

Alpha.30 adds `CoreMeltProgressionTest` (9), `ContainmentHydrogenTest` (11),
`SevereAccidentIntegrationTest` (4) and `NaturalCirculationTest` (6). They cover
burst and gap release, latent-heat melting, relocation, flooded versus dry lower
heads, pressure dependence of head creep, ablation with and without water,
basemat melt-through, snapshot round trips without event replay, hostile input,
hydrogen ignition and standing flames, inerting and de-inerting, oxygen
starvation, venting, overpressure and air ingress, contamination decay, the
vessel bottom breach, debris heat to water, and natural circulation versus power
and level. No mod GameTest covers the new save key yet.

Alpha.7 extends `FuelVarietyRegressionTests` to six checks. A completed tritium
rod must yield exactly 1,250 samples and one casing, once only. The added
overflow regression starts with a nearly full inventory and a partial sample
stack, checks inventory-plus-drop conservation, and rejects oversized stacks.
The actual Chemical Oxidizer check also pins the total to 12,500,000 mB per rod.

Alpha.6 extends `FuelVarietyTest` to six checks and
`FuelVarietyRegressionTests` to five. New coverage checks multi-day exposure,
retention of old exposure seconds, a 64-sample single-use harvest, and actual
powered Chemical Oxidizer processing/extraction. Default dev runs now include
Mekanism Generators, which owns the tritium chemical; it is runtime-only and
never bundled. `-PbwrNoMekanismGenerators` tests base Mekanism without Generators;
`-PbwrNoMekanism -PbwrNoCC` removes all three optional integrations. The recipe
must be absent whenever either Mekanism or Generators is absent.

Use `:mod:runPeripheralCheck -PbwrNoMekanism -PbwrNoCC` for the no-integration
configuration; it explicitly checks recipe gating. The full GameTest harness
still has an older fixture with an unconditional CC:Tweaked `LuaException`
reference and cannot start with CC:Tweaked absent. This is a test-only
limitation; these fixtures are excluded from the release JAR.

Alpha.5 adds `FuelVarietyTest` (five physics checks) and
`FuelVarietyRegressionTests` (four real Minecraft tests): family constants,
non-fuel absorption, source addition, exposure limits, component/core save
recovery, shuffling, snapshots and single-use harvesting. The previously
five-entry `FuelTypeSpecTest` now checks all 19 entries. `FuelCatalogueClientCheck`
runs as the fourth stage of `:mod:runTurbineModelCheck -PbwrCreativePerformanceCheck`
and validates all 19 fuel and eight specialty-rod textures and names.
Release results and the focused rerun after the catalogue-test correction are
recorded at the top of `BUILD-STATUS.md`.

The condenser/MSIV patch adds `CondenserValveRegressionTests`: underside
placement in every facing, entity/block rejection without consuming items,
LP-menu pass-through, v2/v3 save compatibility, FE conservation and spring closure,
all exposed CC faces, and recognition by a Mekanism Universal Cable. Optional
API checks are guarded when those mods are absent. The dedicated permission
harness also rejects a snap whose remote footprint crosses spawn protection.

The condenser client harness (`:mod:runTurbineModelCheck
-PbwrCondenserPanelCheck`) captures eleven views, including green/red attachment
outlines, then places a condenser through the normal client interaction path. Additional
views show the round makeup nozzles and two adjacent LP/condenser modules.
`CondenserMakeupRegressionTests` covers adjacent units in four rotations, all
port clearances, shared hotwell reservation, a real powered makeup pump feeding
BWR pipes, water/heat conservation, save/reload and stale capability rejection.
The dedicated runtime harness transfers real water through Mekanism Mechanical
Pipes into both cooling and hotwell inlets.

`.github/workflows/verify.yml` has three jobs:

1. **Physics, build and resources:** JDK 21; `gradlew check build`; the
   registration negative test; JSON/resource and JAR audits.
2. **Server with integrations:** Minecraft GameTests, followed by the dedicated
   server peripheral and spawn-protection checks with CC:Tweaked and Mekanism.
3. **Server without integrations:** dedicated-server startup, common hardware
   and spawn-protection checks with both optional mods absent.

Failures propagate through the Gradle exit status. Bash runs with `pipefail`, so
capturing logs through `tee` cannot turn a failed check into a successful job.
Logs are uploaded even on failure. CI uses disposable test worlds and read-only
repository permissions; it does not publish a mod release.

The workflow becomes active when its commit reaches GitHub. A locally validated
workflow is not evidence that a hosted GitHub run has completed.

## Quick runs (`gates\quick.ps1`): one class, a few classes, one namespace, one check

For development, run only the piece you touched. `gates\quick.ps1` runs the filtered GameTests (only `:mod:runTurbineGameTest`, no `:mod:build`, none of the gate variants) and then the given client checks, through `run-mc.ps1` (so it takes a Minecraft slot), and prints PASS or FAIL per part. Its logs and `summary-quick.txt` go to `-OutDir` (default `gate-results-quick` beside the worktrees).

```
gates\quick.ps1 -Dir <worktree> -Tests FeedwaterHeatingTests                       # one test class (any namespace)
gates\quick.ps1 -Dir <worktree> -Tests FeedwaterHeatingTests,SwitchDirectionTests  # a few classes
gates\quick.ps1 -Dir <worktree> -Tests heaterDrainsCascade                         # one test method, or a prefix of a name
gates\quick.ps1 -Dir <worktree> -Checks condenser                                  # one client check (ids as gates
un-check.ps1)
gates\quick.ps1 -Dir <worktree> -Tests FeedwaterHeatingTests -Checks rtg,hall       # both: GameTests first, then the checks
```

- `-Tests` becomes `-PbwrGameTests=<list>`: each entry is a test class simple name, a test method name, or a prefix of either (case ignored; `Class.method` also works). Only matching `@GameTest` functions are registered as required, in whatever namespace they live (`dev.bwr.mod.devtest.GameTestFilter`). The game logs `BWR GAMETEST FILTER ...: selected N of M tests` and one `selected <test>` line per test; if N is 0 the run stops with exit code 3, so a typo cannot pass.
- One whole namespace: `gradlew :mod:runTurbineGameTest -PbwrGameTestNamespaces=bwrfwheat` (through `run-mc.ps1`, as ever; see the comments in `mod/build.gradle`). `-PbwrGameTestNamespaces` and `-PbwrGameTests` can be combined; both must match.
- One client check: `gates
un-check.ps1 -Dir <worktree> -Ids rtg`, or `quick.ps1 -Checks rtg`.
- The Lube Oil Valve on a client (`OilValveShots`: the handwheel scrolled with the wheel key through the real mouse handler, the animation of its handwheel and indicator drum, pictures and frames in `mod/run/turbineModelCheck/oil-valve-shots/`): `run-mc.ps1 -Dir <worktree> -Log <log> -GradleArgs ':mod:runTurbineModelCheck','-PbwrOilValveShots','--offline','--console=plain'`; its verdict line is `OIL VALVE CLIENT CHECK PASS`. `BatchCheck` knows it as `oilvalve`, so `quick.ps1 -Checks oilvalve` runs it too.
- `quick.ps1` does not replace the gates: they still run the full suite and every variant (no CC, no Mekanism, CEE, save and boot checks).

## Release gates (four lanes, parallel)

The scripts live next to `run-mc.ps1`, in `C:\Users\14238\Downloads\bwr-mod-handoff\gates\`. What they run is what the gates
always ran (same Gradle tasks, tests, checks and assertions); only how it is launched changed.

```powershell
# the whole set: lanes a, b, c (game, each holds one Minecraft slot at a time) and d (:core:acceptance, no slot) at once
gates\run-all.ps1 -Dir <worktree>            # <worktree> must be clean; writes <handoff>\gate-results-<branch>-<time>\summary-all.txt
# one lane (the worktree must not be used by another run at the same time)
gates\lane-a.ps1 -Dir <worktree> -OutDir <dir>   # also lane-b, lane-c, lane-d
# one client check, or several in one launch
gates\run-check.ps1 -Dir <worktree> -Ids rtg
```

`run-all.ps1` runs lane a in `-Dir` and lanes b, c, d in worktrees it creates beside it (`<Dir>-gate-b`, `-gate-c`, `-gate-d`,
detached at `-Dir`'s HEAD, moved to it every run), because two Gradle runs in one worktree share a run directory.

| Lane | Contents |
| --- | --- |
| a | `gt` (`runTurbineGameTest :mod:build :mod:checkNoProtectionLogic`), `gt2` (`runTurbineGameTest`), `nocc`, `nomek`, `save` (`runSaveCompatCheck`), `boot` (`runServerBootCheck`), `cee`, then the client batch `gui, blast, cavity, rvu, bridge, crane, rpv, vessel, machine` |
| b | `worldgen` (`runWorldgenCheck`), the panel check's switch-input stages, then the client batch `power, rtg, largertg, breeding, alpha, tank, shielding, radiation, keybind` |
| c | the panel check's other stages (with the breaker spring stage), then the client batch `pipes, cooling, aux, shellhx, rwcu, suppression, pumppanel, recirc, hxmb, floodlight, lamps, thorium, uranium, pool, networking, hall` |
| d | `:core:acceptance` |

The summaries have a `STEP name exit N Ts` line per Gradle step and a `VERDICT id PASS : <the check's own verdict line>` (or
`FAIL (why)`) per client check. `VERDICT bake` lines are the baked-model checks (`PumpModelCheck`, `TurbineModelCheck`, ...), which
run once per game launch before any client check; the old plain `runTurbineModelCheck` step ("turbine") is exactly those.

### Client check batches (`BatchCheck`)

`-PbwrCheckBatch=id1,id2,...` on `:mod:runTurbineModelCheck` runs the client checks one after another in one launch. Every check
runs as it does alone: from the title screen, in its own flat world, with its own assertions, pictures (in the same
`mod/run/turbineModelCheck/<name>-check/` folders) and verdict line. A batch switches a check on by setting its system property
(the one its own `-Pbwr...Check` Gradle property sets; the table is `BatchCheck.CHECKS`), and where a check used to call `mc.stop()`
it calls `BatchCheck.stop(mc)`, which stops the game when there is no batch and ends that check of the batch otherwise. Between two
checks the game leaves the world and `options.txt` is put back as the launch found it, so no check inherits another's field of view,
GUI scale or hidden HUD. The log has `BATCH CHECK START id` and `BATCH CHECK END id after N s`; a check that has not ended after 40 minutes
(`-Dbwr.checkBatchTimeoutMin`) gets `BATCH CHECK TIMEOUT id` and the batch goes on. A check that crashes the whole game leaves no END line:
`gates\gate-common.ps1` (`Invoke-ClientBatch`) records a `CRASH id` for it and relaunches with the checks after it, so one failure never hides
the others. A check fails when its own verdict line (the regex table in `gate-common.ps1`) is missing from the logs.
The single-check Gradle properties (`-PbwrRtgClientCheck` and the rest) still work exactly as before.

The panel check is run in two launches over its existing stage filter: `-PbwrPanelClientStages=~switch-input` (every other stage;
a word with a leading `~` excludes) and `-PbwrPanelClientStages=switch-input` (the 800-sequence switch input check). Each launch prints its own
`PANEL CLIENT CHECK PASS: N component types, M captures`; the two together are the old line's totals.

### `:core:acceptance` in parallel JVMs

`:core:acceptance` now runs `AcceptanceTests --jobs 4`: one child JVM per registered test method (a class with mutable static
state runs whole in one child, in order), the parent printing the same transcript in registration order and the same
`N tests, P passed, F failed` line. Every registered method runs exactly once; a method with no result counts as failed.
`-PacceptanceJobs=1` gives the old single-JVM run, and `--args=<class filter>` still runs a filtered serial run. The longest single
test takes about 290 s, so about 6 minutes is the floor.

### Worldgen check (unchanged, 22 minutes)

`runWorldgenCheck` was looked at for idle waiting and left alone. It uses under one core (a thread dump shows the server thread parked in
`ServerChunkCache.getChunkFuture` while a single `worldgen` thread works): vanilla runs the chunk generation of one dimension one chunk
at a time (33 ms a chunk), asking for 8 rows at once instead of 1 made no difference (133 s for the first 4096 chunks both ways), and the groups cannot
be generated side by side in one server, because the per-group assertions read the vein features' global counters and probe
(`UraniumVeinFeature.ORE/RAW/BODY/SLICES`, `probe`), which would mix. It runs alone in lane b.

### Breaker spring stage under load

The stage's waits used to be counted in client ticks only. On a loaded machine the client runs its ticks back to back to catch up while the
integrated server (its own thread) is still working through the earlier ones, so a "14 ticks after the key was let go" assertion could be
reached after only a few server ticks and read a spring that had not yet had its time (handle expected at 0, client and server output -1.0). A step now also waits
until the server has run as many ticks as the step lasts, and two client ticks more when it had to wait. The assertions are unchanged.

## Local commands

Use JDK 21 and Python 3.11 or newer. On Windows use `gradlew.bat` as below; on
Linux/macOS use `bash ./gradlew` with the same arguments.

```powershell
.\gradlew.bat check build
python tools-check-test-registration.py
.\gradlew.bat :mod:runTurbineGameTest
.\gradlew.bat :mod:runPeripheralCheck
.\gradlew.bat :mod:runPeripheralCheck -PbwrNoCC -PbwrNoMekanism
python tools-audit-assets.py
python tools-check-jar.py
```

The dedicated dev server needs `eula=true` in
`mod/run/peripheralCheck/eula.txt`. Keep `spawn-protection=16` and
`online-mode=false` in its `server.properties`; it must be a disposable test
world. Use separate fresh run directories when switching optional-mod sets to
avoid old-world missing-registry warnings. The CI jobs already have separate
workspaces. GameTests use `mod/run/turbineGameTest`; its blocks persist between runs, but `:mod:runTurbineGameTest`
deletes the stored entities (`world/entities`) first. Fixtures that clear a loaded reactor drop its fuel assemblies as
items, the chunk saves them, and thirty runs later tens of thousands of them made the `fcd` batch take seven minutes
instead of eleven seconds (every item's collision check scans its whole chunk section).

The full physics acceptance suite includes long transients and currently takes
about 15 minutes on the development machine. Filtered runs are available via
`:core:acceptance --args=RecirculationSizing`, for example. Final release
verification must include the complete suite.

### Core registration and counts

The plain Java runner retains an explicit ordered `TEST_CLASSES` array. Before
any run, including a filtered run, it scans the compiled test classes and
rejects public static zero-argument `void test*()` methods in unregistered
classes. Duplicate registrations and registered classes without test methods
also fail. Errors name the offending classes.

`:core:verifyTestRegistration` runs only that check and prints actual class and
method counts. The acceptance transcript reports how many tests really ran.
`tools-check-test-registration.py` copies compiled tests to an isolated temporary
directory, compiles an unregistered canary there, and proves both verification
and filtered runs reject it. It does not edit project sources or build output.

The earlier published snapshot had **171 methods in 26 classes**. Local
condenser/cooling additions and LP condensate migration brought that to
**183 methods in 28 classes**. The compact-core update brings the current total
to **186 methods in 29 classes**. Suppression-basin and RHR exchanger tests bring
that total to **191 methods in 30 classes**. Dry-basin and spray tests bring it
to **193 methods in 30 classes**; passive cooling brings it to **195 methods in
30 classes**. Segmented heat transport and the recirculation inverse regression
bring the total to **202 methods in 31 classes**. Finite SLC solution tests bring
the first alpha total to **204 methods in 32 classes**. Two hotwell makeup
conservation tests bring alpha.4 to **206 methods in 32 classes**. New tests may change those counts;
the runner's output is authoritative.

### Alpha hardware and creative inventory

The alpha has **46 required Minecraft GameTests**. Four alpha hardware tests cover:

- Finite SLC water/borate mass, FE dependence, actual boron readouts, feedwater
  cross-ties, broken lines and live tank capability ownership after reload.
- Outfall orientation, simulated/actual shared rate budgets, water-only filling,
  blocked mouths and removed-block capabilities.
- Independent ADS divisions, reassignment, persistence and real CC calls.
- Physical ADS steam source, nozzle closure/broken lines, shared steam claims
  and prevention of a second vessel debit for nozzle-supplied steam.

The CC face regression covers **44 machine block types × six directions**.
The original F01–F13, GitHub #14–#18 and R01–R05 regressions remain in the gate.

Five tank/CRD regressions cover actual player mining in survival and creative,
unsuitable tools, root and flange breaking, deferred cross-chunk casing
restoration and its saved ledger, a 289-drive grid fed through two bottom faces,
water/FE conservation, shared pipe reservation, independent wear, disconnected
groups, vertical connections, block-entity replacement and chunk unload/reload.
The grid test also asserts that passing time does not rebuild its connection map.

Opt-in real-client checks:

```powershell
.\gradlew.bat :mod:runTurbineModelCheck -PbwrCreativePerformanceCheck
.\gradlew.bat :mod:runTurbineModelCheck -PbwrAlphaClientCheck
python tools-export-alpha.py --check
python tools-export-gcb.py --check     # the Grid Tie's generator breaker cells
```

The first measures vanilla and BWR creative tabs in a disposable world. Local
BWR results were 18.84 → 560.83 FPS and 51.17 → 1.14 ms screen CPU time. Keep
resolution, GUI scale, FPS cap and scene identical when comparing runs.
(2026-12-08, 95 icons and four tabs: 99.10 → 648.44 FPS and 9.24 → 0.90 ms on
the main tab at 1920x1080; see PLANT-TRANSPORT.md. `python
tools-count-inventory-quads.py` counts every item's slot quads with no game.)
The second saves six hardware/panel screenshots under
`mod/run/turbineModelCheck/alpha-check/`; all were visually inspected. It also
checks 33 two-quad inventory icons and the original world/held model resources.
The Blender export check verifies all 144 new hardware output files are current.

Current artifacts and transcripts are recorded in BUILD-STATUS.md. Benchmarks
measure the local test scene and do not guarantee FPS in every modpack.

### Client check screenshots: 1920 x 1080, supersampled

Every picture the client checks of `:mod:runTurbineModelCheck` save (panel incl. its trim, duplex, realscale and owner stages,
furniture, networking, mimic, and the other checks of that run config) is a **1920 x 1080 PNG, anti-aliased by 2 x 2
supersampling**, written by the one helper `dev.bwr.mod.devtest.CheckShots` (`save`, or `saveKeeping` when the check also reads
pixels). The run config opens a 1920 x 1080 *windowed* client (`--width 1920 --height 1080`); a decorated window cannot be 1080
high on a 1080p monitor (Windows caps the client area, 1061 high here), so the saved picture does not depend on the window:
`CheckShots` renders the same frame once more into a 3840 x 2160 main render target (the window is never made larger; the `Window`
temporarily reports the doubled framebuffer size and GUI scale, so the GUI, scissor boxes and line widths stay consistent),
reads it back and averages every 2 x 2 block (area filter) down to 1920 x 1080. The extra frame costs about 60 ms and the
1080p PNG write another 125 ms or so (188 ms a shot in all, against 125 ms for a plain 1920 x 1061 capture).

* `-PbwrNoShotAA` saves the plain framebuffer at window size instead (debugging; 1920 x 1061 on a 1080p monitor).
  `-PbwrShotPlainCopy` also writes `<name>-plain.png` next to each picture for comparisons. With Iris loaded the plain
  framebuffer is saved (Iris replaces the pipeline).
* The checks' **pixel assertions read the plain live framebuffer capture** (taken first, at window size), never the saved
  supersampled file, so they measure what the game draws. Where a number was tuned at 1280 x 720 it is scaled, never lowered:
  the round-meter numeral boxes of `PanelClientCheck` are mapped by `s = height / 720` about the picture centre with the
  dark-pixel gate `60 * s * s`; `CoolingClientCheck.brightVaporPixels` scales its region and sampling step by `width / 1280`
  (the constant 1000 is unchanged because the sampling density is). Both are the old values at 1280 x 720.
* Other run configs (`refuellingCheck`, `reactorFitCheck`, `advancementClientCheck`, the multiplayer clients) keep their own
  window sizes and their own plain screenshot calls.
* **Legend orthogonality guard** (`PanelRpsLegendShowcase`, in `-PbwrPanelClientCheck`): before the first stage the check
  asserts, for every `PanelType` x facing x mount angle x tilt, that the text basis the renderer builds
  (`PanelRenderContext.textBasis` + `orientLegend`) has three axes of one length, pairwise orthogonal, not mirrored and (untilted)
  in the face plane; every legend really drawn in the run is audited the same way from the matrix it was drawn with
  (`PanelRenderContext.debugBasisAudit`). The stages `rps-legends-<face>-front|oblique` (`-PbwrPanelClientStages=rps-legends`) put
  the RPS scram plate and legends on ten faces, assert the plate corners lie on the model's face of the block, and log the
  on-screen lean of the glyph vertical. A glyph vertical leaning on a sloped face seen from the side is perspective, not a fault.

### Minecraft-facing coverage

The concrete suppression update had **24 required GameTests**, including six
new tests for concrete-basin lifecycle, physical RHR circulation/cooling,
rotated exchanger capabilities/persistence, pumped filling/spray and older pump
compatibility, plus unpowered natural cooling and its reload/ambient bounds.
The opt-in visual check
`gradlew.bat :mod:runTurbineModelCheck -PbwrSuppressionPanelCheck` creates a
disposable world and captures the basin, exchanger flanges and live panels in
`mod/run/turbineModelCheck/suppression-check`. It is excluded from the release JAR.

The mod uses NeoForge's headless GameTest server and dedicated-server harnesses
instead of a JUnit test source set. Their assertions are automated and exit
nonzero on failure. They are explicitly executed by CI, not implicitly by
`:mod:check`, which enforces the source-level hardware/control design rule.
Development test classes and fixtures are excluded from the release JAR.

The server suite includes assembly placement, ports, resource conservation,
save/restore, teardown, pump/valve accounting, and the regressions below.

The release candidate has **32 required GameTests**. `ReleaseRegressionTests`
adds shared-fluid-inventory accounting, event-driven topology, branch-specific
MSIV isolation, thermal packets and reload, live computer replacement, real
chunk-frontier reconnection, all-six-face coverage for 41 machine block types,
and oversized-network refusal. `partialChunkLifecycle` also retains a computer
connection across real controller chunk unload/reload. The dedicated-server
CC check invokes the dynamic Lua entry point on and off the server thread;
it checks scheduling and results, not just Java reflection signatures.

CC-specific test implementations live behind the optional-mod guard, so even
GameTest discovery succeeds when CC:Tweaked is absent. Development classes are
excluded from the player JAR.

| Original finding | Permanent regression coverage |
| --- | --- |
| F01 fuel recovery | `reactorOwnershipAndResize`: loaded/pending fuel, exposure and exactly-once drops |
| F02 basin ownership | `poolOwnership`: duplicate controllers, replacement and saved basin inventory |
| F03 vessel ownership | `reactorOwnershipAndResize`: duplicate rejection and recovery |
| F04 live remote capabilities | `remotePortReplacement`, `remoteWaterReconnect`, `partialChunkLifecycle` |
| F05 footprint permissions | `AssemblyPermissionRuntimeCheck`: seven dedicated-server spawn-boundary scenarios, including automatic tank formation |
| F06 shrinking with fuel | `reactorOwnershipAndResize`: rejected shrink retains outer fuel |
| F07 physical recirculation | `stoppedRecirculationOverride`: commanded/unpowered hardware delivers zero |
| F08 basin discharge ownership | `poolOwnership`: neighboring basin's quencher excluded |
| F09 valve route/budget | `unusedSteamBranch` and `PumpValveLedgerCheck` for RCIC, HPCI and turbine feedwater |
| F10 loaded-only validation | `unloadedScans`: reactor and pool, extended to ECCS/ADS/feedwater bindings |
| F11 incomplete assemblies | `incompleteAssemblyRecovery`, `partialChunkLifecycle` |
| F12 idle FE persistence | `fabricatorEnergyPersistence` |
| F13 fuel definitions | `liveFuelReload`: actual loader apply and preserved exposure |

`PhaseTwoRegressionTests` adds cache invalidation, live inventory resolution,
production pump use of caching, allocation/timing measurements, and internal
pump registration across formation, unload, NBT restore and structural failure.

## Pipe-cache contract and measurement

Neither BWR pipe block has a block entity or ticker. `PipeTopology` caches
geometry per level and collapses contiguous ordinary pipes into junctions.
Inventories, controller objects, valve positions and shared steam allowances
are resolved during transfer, not frozen into the topology.

- Block/port edits and capability invalidation dirty affected entries. The
  survey watches empty frontiers as well as existing pipes.
- Chunk accessibility changes invalidate routes without force-loading chunks.
  The regression includes a LIGHT-retained chunk becoming FULL again, which
  need not generate another physical chunk-load event.
- Time passing and valve travel do **not** rebuild topology. The previous
  five-tick rebuild interval is removed. A 1,000-tick stationary route keeps
  the same graph; a valve moves without rebuilding that graph.
- Each level keeps at most 512 entries. Surveys stop at 256 line positions;
  a truncated network refuses transfer rather than using a partial route.

The GameTest log prints `F16 PLUMBING` timing/allocation measurements for HPCS,
electric feedwater and turbine feedwater fixtures. Repeated endpoint tracing,
cached line lookups and advancing-time lookups are compared, with an assertion that
time alone creates no new topology. Timing is reported rather than used as a
hardware-dependent pass/fail limit. These measurements cover plumbing work,
not whole-plant or multiplayer TPS.

## Sodium, Iris and shader packs (C1)

Sodium, Iris and a shader pack are optional, run-only test dependencies. They are never bundled in the jar, never declared in
`neoforge.mods.toml` and never referenced at compile time (the checks ask the mod list and, by reflection, Iris's public API
whether a pack is in use; see `RenderEnvironment`). The player note is `docs/shader-packs.md`.

Properties of the client runs (`:mod:runTurbineModelCheck`, `runClient`, the multiplayer clients and the other client runs):

| Property | Meaning |
| --- | --- |
| `-PbwrRenderMods=stable` | Sodium 0.6.13 and Iris 1.8.12 into the run's `mods/` |
| `-PbwrRenderMods=newest` | Sodium 0.8.13 and Iris 1.8.14-beta.1 |
| `-PbwrShaderPack=ComplementaryReimagined_r5.9.3.zip` | the pack (from `shaderpacks/`) is copied to the run's `shaderpacks/` and enabled in `config/iris.properties` |
| `-PbwrShaderPack=none`, or no property | Iris on with shaders off (with a pair), or nothing |
| `-PbwrRenderModsDir=<path>` | the folder with `stable/`, `newest/` and `shaderpacks/` (default `../optional-client-mods` next to the repo) |
| `-PbwrSodiumDisable=a.b,c.d` | diagnostics: switches those Sodium mixin groups off (`config/sodium-mixins.properties`) |
| `-PbwrRenderProfile` | diagnostics: samples the render thread every 2 ms and logs the busiest frames per FCD stage |

Without `-PbwrRenderMods` every client run first deletes `sodium*` and `iris*` jars from its `mods/`, `iris.properties`,
`iris-excluded.json`, `sodium-options.json`, `sodium-mixins.properties` and the `.zip` packs in `shaderpacks/`, so a plain run never
keeps Sodium; the line `render mods: ...` at the top of the run says what was set up. Each check logs
`RENDER ENV check=... sodium=<version|none> iris=<version|none> shaderPackInUse=<bool>` once the world is up.

The release jars load in the dev environment as they are (FML reads `<gameDir>/mods` in dev, and NeoForge 1.21.1 runs with
Mojang names), so nothing had to be remapped. The `Reference map 'iris.refmap.json' ... could not be read` warnings are
Iris's own and harmless in a dev run.

Commands (one JVM each, a real window opens; the panel check takes about 3 minutes, the FCD check 7, the performance pair 1):

```powershell
$g = '.\gradlew.bat'; $c = '--offline', '--console=plain'
& $g :mod:runTurbineModelCheck -PbwrPanelClientCheck @c                                  # vanilla
& $g :mod:runTurbineModelCheck -PbwrPanelClientCheck -PbwrRenderMods=stable @c           # stable pair, no pack
& $g :mod:runTurbineModelCheck -PbwrPanelClientCheck -PbwrRenderMods=stable -PbwrShaderPack=ComplementaryReimagined_r5.9.3.zip @c
& $g :mod:runTurbineModelCheck -PbwrPanelClientCheck -PbwrRenderMods=newest -PbwrShaderPack=ComplementaryReimagined_r5.9.3.zip @c
# the same four with -PbwrFcdClientCheck, and with
#   -PbwrPanelPerformanceCheck -PbwrPanelPerformanceStages=annunciators-off,annunciators-flash
# frame times of the full core display during a scram: -PbwrFcdClientCheck -PbwrFcdClientStages=columbia-scram-perf
```

The default panel stages stop at `board-night-close` on vanilla (see the limitations), so the runs below pass
`-PbwrPanelClientStages=board-day-wide,board-controls-close,board-annunciators,board-lod-28m,board-night-lamps,wrench-config,linker-binding,baked,slope`
(every stage but `board-night-close`, plus `linker-outline` where no pack is on).

Results on the development machine (Ryzen 7 5800X3D, RTX 5080, 1280 x 720; the machine was also running another long Java
job, so only numbers within one table are comparable, and the stable + Complementary performance pair ran with an unfocused
window, `active=false`). The screenshots of the four configurations were compared with their vanilla twins: the panel stages
(board day, close, annunciators, 28 m level of detail, night lamps, wrench and linker screens, 18 baked boards and close-ups,
7 sloped bench and console boards) and the FCD stages (Columbia and Browns Ferry displays, the rod select matrix, the far and
close views, scram, legends at reading distance and the nameplates):

| Configuration | wall, 50 annunciators normal / flashing (mean ms) | full core display, 8 s around a scram (mean / p95 ms) | verdict |
| --- | --- | --- | --- |
| vanilla | 3.62 / 4.23 | 0.53 / 0.79 | reference |
| Sodium 0.6.13 + Iris 1.8.12, no pack | 2.51 / 2.47 | 0.50 / 0.73 | same pictures |
| the same with Complementary Reimagined r5.9.3 | 6.32 / 7.60 | 1.32 / 1.80 | pictures match, in the pack's look |
| Sodium 0.8.13 + Iris 1.8.14-beta.1 with Complementary | 6.18 / 5.68 | 1.18 / 1.50 | same as the stable pair |

What the pictures show. Without a pack Sodium and Iris change nothing visible except the surface of sloped boards (benchboard
and console), which is a little darker and greyer: that is the board's own block face, meshed by Sodium with its own shading;
the components on it are identical. With Complementary every element is relit by the pack: lamps, annunciator windows, LCD
and segment displays and the lit tiles of the core displays keep their glow (they are drawn full bright, and stand out against
the pack's dark night), meters keep needles, dials, numerals and units, engraved text, the FCD cell legends and the rod select
labels stay crisp down to the 1.6 block reading distance, glass windows are clear, and the wrench and linker screens are the
same. No z-fighting, no black or missing face and no text through a wall was seen. Colour grading, shadows (a panel casts one
in the pack) and fog differ, which is the pack.

Real defects the work found, all fixed in the mod, each with a check:

1. **Meter numerals vanished under Sodium and Iris, with or without a pack.** The meter window was drawn with the vanilla
   `entity_translucent` render type, which writes depth, and the printed scale sits just behind it; Sodium and Iris draw the
   translucent type before the text, so every numeral, unit and tag behind a window disappeared. `PanelRenderContext.GLASS`
   is now the same type without the depth write. Check: stage `baked-closeup-round-meter` of the panel client check counts
   dark pixels where the first dial's `40` and `60` are (142 and 149 on vanilla and with Sodium, 117 to 122 under a pack, 0
   before the fix; the assertion needs 60).
2. **A shader pack switched the panel block buffers off,** so a fully populated baked wall was rebuilt vertex by vertex every
   frame: 36 to 39 ms a frame instead of 6 ms. The buffers go through the same render type as the per frame path, which Iris
   re-routes, so they stay on under a pack. Check: `PanelPerformanceCheck` fails if a wall stage ends with no block buffers.
3. **The machine mesh cache missed under a pack** (the vessel, the drives and other machines): the pack's shadow pass hands
   block entity renderers an Iris wrapper that is not a `BufferSource`, and the cache then rebuilt every quad on the CPU every
   frame (a 15 x 15 reactor with its 185 drives: 127 ms a frame, and the FCD stage could not reach 100 frames). Those draws
   now go through a cached buffer with the light baked in, drawn with the render type's own program (the pack's). Check: the
   existing FCD frame count assertion (it failed with 66 frames before; the stage now runs 6,000).

Known limitations (test environment, not defects; no assertion was edited):

* **`board-night-close` fails on vanilla as well** (`red=0 amber=5306`): the check wants lamp pixels of at least 215 in the red
  channel, and the full bright lamp quads come out at `0xBC1B1B` because the entity shader still applies the face's directional
  shade. It fails without any optional mod, so the runs above leave that one stage out. The picture is saved before the
  assertion now, so it can be looked at (looked at in all four configurations: the lit tiles, LCDs and segments glow at night in
  each, with bloom under the pack). The reviewer should decide whether the assertion (written for earlier lamp
  models) should be re-based.
* **`linker-outline` under a pack:** it looks for pixels of exactly `0xFF9933` (the orange of the bound-device outline), which a
  pack's tone mapping never leaves exact. The outline is drawn (about 10,450 orange-ish pixels around the device with and
  without a pack, and `LinkerHighlight.debugDraws()` counts it); the stage is left out of the pack runs.
* **`-PbwrMachineRenderCheck` with Sodium** fails at its `offscreen` stage (`Offscreen models still submitted`) with Sodium
  alone, no pack: Sodium culls block entities by section, not one by one, so a renderer is called for every machine in a visible
  section even while it is behind the camera (`SodiumWorldRenderer.renderBlockEntity` has no per block entity frustum test).
  The vanilla run passes all seven stages, and the `gpu-day` stage passes under both mod sets.
* Under Complementary a good part of the cost is the pack's shadow pass drawing every panel and machine a second time.
* Two runs hit a transient before the pass that is reported: a start-up `ExceptionInInitializerError` in FML's early window
  (`FileSystemNotFoundException`, once, in the stable pair no-pack panel run) and one `Baked showcase block missing on the
  client` (newest pair, the showcase blocks had not arrived yet). Both passed on rerun without any change.

### Compatibility pass, alpha.50 (C2)

The client checks that put the hardware added after C1 on screen, run under the four set-ups above (each is one client JVM, about 2 to
4 minutes, through run-mc.ps1):

| Feature | Command (`:mod:runTurbineModelCheck`) | Pictures |
| --- | --- | --- |
| spent fuel pool, water, glow, ports, panel | `-PbwrSpentFuelPoolCheck` | `spent-fuel-pool-check/` (6) |
| refuelling bridge, canal water, mast, control screen, survey meter HUD | `-PbwrRefuellingBridgeCheck` | `refuelling-bridge-check/` (10) |
| vessel head entity (in flight, landed, held), shield plug tiers | `-PbwrAccidentBlastCheck` (stage `10-shield-plug-tiers`: vanilla concrete and the three tiers side by side) | `accident-blast-client-check/` (10) |
| plant computer screens | `-PbwrPanelClientCheck -PbwrPanelClientStages=plant-` | `panel-client-check/` (8) |
| area radiation monitor, survey meter HUD | `-PbwrRadiationClientCheck` | `radiation-client-check/` (3) |
| mod keys (Options > Controls): registered, defaults, size picker and tape mode follow the mapping, options.txt | `-PbwrKeybindCheck` | log only (`KEYBIND CLIENT CHECK PASS`) |
| containment vault doors and airlock | `-PbwrContainmentClientCheck` | `containment-client-check/` (8) |
| uranium ore | `-PbwrUraniumClientCheck` | `uranium-check/` (4) |

Each of them now logs `RENDER ENV check=... sodium=... iris=... shaderPackInUse=...` once the world is up. Add
`-PbwrRenderMods=stable|newest` and `-PbwrShaderPack=ComplementaryReimagined_r5.9.3.zip` as above.

`-PbwrCompatSessionCheck` (class `CompatSessionCheck`) is one session for running next to OTHER mods: it builds the refuelling floor, uses
the bridge console and the pool controller through their real `useWithoutItem` (the real menus open and are checked on the client),
places an area radiation monitor and drives it into alarm, builds the plant computer showcase, saves a picture of each
(`compat-session-check/`) and logs `COMPAT SESSION CHECK PASS`. The pass copied Essential and Effortless Structure from the owner's pack
into the run's `mods/` for it (and removed them again); read the log for errors from `bwr` and for mixin or shader warnings that appear
only with the extra mods. Essential asks for consent to update itself and waits for the answer: delete the run's `essential/` folder
before a run if it hangs at "Starting Essential Loader". Proof the check can fail: pointing the console use at an empty position logs
`COMPAT SESSION CHECK FAILED at stage 1-bridge-console-menu ... using Block{minecraft:air} ... did nothing` and no PASS line.

Findings and the known differences are in `docs/shader-packs.md`. A run is nondeterministic only where the picture waits on the game
itself (the carried assembly in the bridge check was one step earlier in one of seven runs); none of the differences between set-ups
is of that kind.

## Paperless recorder (DX1000 / DX2000)

GameTests: `RecorderAlarmLogicTests` (the alarm state machine, no world), `PaperlessRecorderTests` (dots and their minimum and
maximum, stop and start, the alarm log, ACK from the FUNC soft key and from a bound acknowledge pushbutton, patches that keep a client
copy equal, saves and old saves, validation, the makes' limits, ports, keys, free messages; fixture origin 88,900, 64 blocks apart)
and `PaperlessRecorderScreenTests` (every screen of both makes painted headless in white and black and written to
`run/turbineGameTest/recorder-screens/`, the blink, the paint cost, the key layout). The run's printed total is the required GameTest count.

`:mod:runTurbineModelCheck -PbwrRecorderClientCheck` (class `RecorderClientCheck`, stage groups `-PbwrRecorderClientStages=shots,keys,performance`)
places a DX1000 and a DX2000 with the valves' signals bound and a recorded history, photographs every screen in white and black,
both bezels (the DX2000's cover closed and open), the menu, the FUNC strip, an alarm before and after ACK and each screen from
reading distance, into `run/turbineModelCheck/recorder-check/`; clicks every face key through the real click handler and checks
what the client and the server did; opens the setup screen from MENU and the wrench, edits and sends it, and pages the bind
screen's 48 ports; and measures four DX1000s at 12 channels and a DX2000 at 48, 5 s per division, against the same wall with no
recorders. Result on the development machine: the recorders' render path 0.13 ms and screen painting 0.011 ms per frame (a repaint
is 0.39 ms, 8 a second for each recorder: a new dot every 3.3 ticks and the one second refresh), frame time 0.72 ms against 0.45 ms
without them (delta 0.27 ms); the gate is under 1 ms.

## Dedicated server boot and old saves

Both checks are Gradle run tasks (start them through `run-mc.ps1` like every game run; `-PbwrNoCC` works for both) and fail the
build with a list of problems.

`:mod:runPackagedBootCheck` builds the distributable jar, puts it alone in `mod/run/packagedBootCheck/mods` and boots a dedicated server that loads no development class folder, so the mod comes from the jar exactly as on a player's server (port 25597). The task types `stop` on the console 10 s after "Done". It fails on a missing class, a failed mod load, any `devtest` class loaded, or the mod not having come from that jar. `-PbwrPackagedJar=<file>` checks a given file instead, for example the jar about to be uploaded. Run it before every release: the development boot check below cannot see a shipped class that names something stripped from the jar (the first alpha.62 jar did, and did not start). `tools-check-jar.py` checks the same thing statically (check 5). Lane a of the gate runs it as `packaged`.

`:mod:runServerBootCheck` boots a real dedicated server on a fresh flat world (offline, port 25598), waits for "Done", links
every common class of the mod (`Class.forName` without initialising, then `getDeclaredMethods`, so the JVM verifies it and
resolves its signature types; the server's Minecraft jar has no client classes, and NeoForge refuses to load them) and lets 200
ticks run (`dev.bwr.mod.devtest.ServerBootCheck`). Then Gradle fails the build on: no "Done", an ERROR line from the mod or
about a missing class or registry, a class that failed to link, or a client class in the JVM's class-load log (net.minecraft.client,
blaze3d, neoforge.client, any `dev.bwr...client` package) other than the few vanilla/NeoForge/pure-data ones listed in
`mod/build.gradle`. Logs: `mod/run/serverBootCheck/logs/latest.log`, `mod/run/serverBootCheck-classload.log`. Client-only calls in
common code are deliberate in five places (the `playToClient` handlers that call `PanelClientHooks`, `NetworkingScreen`,
`NetworkShareClient`, and `CoolingBlockEntity.clientTick`); none runs on a server.

`:mod:runSaveCompatCheck [-PbwrSaveWorld=<world folder>]` loads a world written by an older build on a dedicated server and
compares it with the raw region files (`dev.bwr.mod.devtest.SaveCompatCheck`): block ids and states (a missing id or property
silently becomes air or a default), every block entity (panel components and bindings, wrench bindings and machine names,
reactor and pump state: all saved values must still be there), the player files' item stacks, `data/bwr_*.dat`, and again after 100
ticks (nothing of the mod's may disappear on its first ticks). The default world is the committed alpha.40 fixture
`mod/src/test-worlds/alpha40` (see its README.txt for how it was made and how to regenerate it); any other world folder can be
given. The world is copied to `mod/run/saveCompatCheck/world` first and never written back; the task refuses a path inside
the Modrinth profile, so copy the owner's world to a scratch folder first. Detail: `mod/run/saveCompatCheck/save-compat-report.txt`.
A zero that the mod fills with a default (`CoriumPool.Radius`) is reported, not failed; physics values are compared exactly at load
(before the first tick) and only listed after 100 ticks.

## Dedicated server and two real clients (C3)

`:mod:runMultiplayerCheck` proves the control panels, the full core display binding and the rod select matrix on a real
dedicated server with two real game clients at the same time. One Gradle invocation does all of it (about four and a half minutes on the development
machine; two windows of 960 x 540 open, and the machine needs a few GB of free memory for three JVMs):

```powershell
.\gradlew.bat :mod:runMultiplayerCheck --offline --console=plain
# the same with both clients under Sodium, Iris and a shader pack:
.\gradlew.bat :mod:runMultiplayerCheck -PbwrRenderMods=stable -PbwrShaderPack=ComplementaryReimagined_r5.9.3.zip --offline --console=plain
```

The driver task (in `mod/build.gradle`) writes a fresh `run/mpServer` (`eula=true`; `server.properties` with `online-mode=false`,
`server-ip=127.0.0.1`, `server-port=25599`, `spawn-protection=0`, a flat world with a single bedrock layer, survival, peaceful),
starts the `mpServer` run (type server, `--nogui`), waits for `Done (`, starts `mpClientA` and `mpClientB` (`--username
BwrTesterA` / `BwrTesterB`, their own game directories `run/mpClientA` and `run/mpClientB`, `--quickPlayMultiplayer
127.0.0.1:25599`) and waits for the verdict. Everything is on 127.0.0.1: nothing listens on another interface, nothing goes to the
internet (the client talks to the address as an IP because `localhost` resolves to IPv6 first under the dev JVM's settings and
the server does not listen there). The build fails on `MP CHECK FAIL <reason>`, on a process that dies, and after 25 minutes.
Logs are `run/mp-check/server-1.log`, `server-2.log`, `clientA.log`, `clientB.log`; screenshots are in
`run/mpClientA/mp-check/` and `run/mpClientB/mp-check/`.

The server conducts (`MpServerCheck`). When the first player joins it builds the fixture: a formed 15 x 15 reactor with its drives
supplied and every rod at notch 12, an MSIV, and a panel wall of 10 x 6 blocks with a full core display, a rod select matrix, a
control switch (to the MSIV), three meters (MSIV position, selected rod, one to bind), four pushbuttons wired to
`selected_rod_withdraw`, `_insert` and the two continuous commands, lamps and a spare pushbutton. Each player is given a
wrench, a linker (already holding the reactor), two lamps and two pushbuttons, and stands in front of the controls in survival. It
writes one step file at a time into `run/mp-check/` (what each player should do), waits until the rods are at rest and for a sync
interval, reads back what each client saw, compares it with its own state, and writes `MP CHECK PASS` or `MP CHECK FAIL`.
The clients (`MpClientCheck`) act only through what a real player sends: the mod's own payloads (`PanelPayloads.Operate`, `Place`,
`Remove`, `Configure`, `LinkerOpen`, `Bind`), inventory and hotbar clicks, the movement keys, and the Disconnect and Join a player
does; they never touch a server object. After every step they write what their own client level holds (the FCD and matrix
snapshots, the switch, the meters, the binding, every label, their inventory) and take the step's screenshot. The server never
trusts them: it compares every number with the reactor and the panel it holds.

| Scenario | What is asserted |
| --- | --- |
| S0 | both clients show the same fixture (labels, FCD, matrix, switch, meters) as the server |
| S1 | A selects a rod on the matrix and steps it twice while B turns the switch, with the two packets in the same tick, A first and B first, and again the other way round (B selects and steps, A turns the switch): nothing lost or doubled, and both FCDs, both matrices and both switches equal the reactor and each other |
| S2 | both bind the same meter to different signals with the linker at once, same tick, A first and B first: the later packet wins deterministically, the clients and the server agree, no sink appeared |
| S3 | both remove the same component at once (exactly one item comes out), each removes a different one, both place on the same spot (one lamp stands, the loser keeps the item), each places and renames through `Configure`: the ledger of every bwr item (both inventories, item entities, every component on the panel) is the same before and after every step and the clients agree on every label |
| S4 | A selects rod 100, holds the continuous withdraw button, repeating the press as the client does, and drops off the network while holding: the hold is gone within a second and a half, the rod stops, nothing continues, the selection stays (it is reactor state), B sees the stopped rod, A rejoins and its FCD equals the reactor in every cell |
| S5 | B leaves and rejoins while A keeps stepping: no step lost, B resyncs |
| S6, S7 | the server stops (the driver then starts it again on the same world) with both players on, both clients rejoin on their own: panel, bindings, labels, switch, selection, matrix, rod demands and the item ledger are exactly what they were, and both can operate again |

Result on the development machine: `MP CHECK PASS` in 246 seconds on vanilla and in 251 seconds with both clients under Sodium 0.8.13, Iris
1.8.14-beta.1 and Complementary Reimagined, after the last change (earlier passes before the Disconnect fix below took 268 and 269 seconds; the runs
before those stopped on defects of the check itself, which were fixed). What the screenshots show (all looked at, side by side for
the two clients): both players see the same wall, in the same state, at every step. The selected rod's button on the matrix and the
highlighted rod on the FCD move together; the meters and the switch agree; dropped items lie in the same places on both screens;
the other player's body is visible beside the camera; after A leaves, B's screen shows the message and the unchanged wall; after
the restart the wall, the dropped items and the selection are as before.

### A real bug it led to

A held rod motion control is let go by `PanelTimers` a second and a half after the last press (the fail-safe that covers a client
that stops repeating its press), and the dedicated server run confirmed that a player who drops off the network stops the rod. The
timer, however, drops the entry of a panel whose chunk is no longer loaded, while the "held" flag lives in the reactor controller,
which may be in a chunk that stays loaded. A player who held the control and left with nobody else near the panel therefore left
the rod withdrawing for good: the release never reached the reactor. `PanelHeldControlTests` (GameTest, fixture 85,900) shows it:
it fails without the fix (`the rod's continuous withdraw is still held after the panel that held it unloaded`, five ticks after the
last press, with the chunk already gone). A panel now lets go of its held controls when its chunk unloads or the block is removed
(`PanelBlockEntity.releaseHeldControls`), exactly as the timer would have, and the release reaches the plant. The multiplayer check
keeps the panel chunks loaded (the other player stands next to them), so it covers the timer case and the GameTest the unload case.

### Limits

* The clients send the payloads a click, the wrench and the linker screens send; they do not aim a camera and click (the server
  still re-checks reach, permission and the item in hand for every one). The binding screen is opened by the server's real
  `LinkerScreen` payload and closed by the client.
* The player's Disconnect button closes the connection and the server sees it at once (`lost connection: Disconnected`). A client that
  vanishes without closing it (a crash, a cable) is noticed only after the server's keep-alive timeout, 15 to 30 seconds. The first
  versions of this check disconnected without closing the connection by mistake and so waited for that timeout, which is slower
  than the step's limit under Sodium and Iris. The held control's fail-safe does not depend on either.
* The server and the clients exchange step files and acknowledgements through the run directory (`run/mp-check/`), on the same
  machine; nothing of that goes through the game.
* The check does not run with CC:Tweaked absent for any reason of its own (it names no CC type); a `-PbwrNoCC` run of the client and
  server works the same way.
* Concurrency is as fine as one server tick: two packets that arrive in the same tick are handled one after the other on the
  server thread, in arrival order; the deterministic winner of the bind race is the later one.
* One early attempt ended with client B's JVM gone without a trace before it joined (no crash report, no log line; the machine was
  loaded by another long job); the next runs passed. It was seen once.

## GUI performance check

`gradlew.bat :mod:runTurbineModelCheck -PbwrGuiPerformanceCheck` creates a
disposable client world and measures paired world/menu frames for a pump,
764-assembly reactor and maximum reactor. It logs screen CPU time and FPS,
and captures screens in `mod/run/turbineModelCheck/gui-performance/`.

The fuel-grid and screen readout batching fix reduced local reactor screen
CPU time from 4.80/8.13 ms to about 0.80 ms. Exact hardware/settings and paired
FPS results are in [PLANT-TRANSPORT.md](PLANT-TRANSPORT.md). The user's exact
216-to-20 FPS result was not reproduced, so these measurements do not establish
modpack/shader performance. This harness is not part of headless CI.

## Machine screen check and style tokens

`gradlew.bat :mod:runTurbineModelCheck -PbwrGuiScreenCheck` (class `GuiScreenCheck`) opens every machine screen (14 menu types,
49 states: formed and unformed, computer-held, alarm values, a long title, every cooling design, the four service panels, both
refuelling overlays, the Terry PORTS tab, the INFO tab scrolled) with fabricated client-side menu data (no machine or server round trip:
a screen's layout is a function of its menu's public fields) at GUI scale 2 and GUI scale 4 in a 1920 x 1080 window, and saves a
supersampled 1920 x 1080 picture of each to `gui-check/scale2/` and `gui-check/scale4/` of the run directory
(`mod/run/turbineModelCheck`); the pointer is a fake one (the screen is drawn with a pointer the check places, off the screen unless a
state is about hover), and eight screens are also photographed laid out for 320 x 240 and 427 x 240 (`gui-check/floor/`). It then lays every screen out again at 320 x 240 and 427 x 240, the smallest GUI sizes the game gives a
screen (the game picks the largest scale that leaves at least 320 x 240). It asserts, per screen and size:

* no visible widget, panel or slot lies outside the window, no widget lies outside its panel, no two widgets overlap, no widget
  covers an inventory slot, and the body does not need scrolling at either real scale or at 427 x 240 (it may at 320 x 240);
* every string the style draws lies inside the panel (across always, down unless it is scrolled content, which is clipped by
  design): text is cut with an ellipsis and a tooltip, never left to run over;
* once per screen: every enabled control can be reached with Tab, has a tooltip and a narration title, and a focused tab is selected
  by Space; Escape closes a pump panel with its speed field focused or not.

`-PbwrGuiScreenOnly=pump,fabricator` runs only the scenarios whose name contains one of the words (for looking at a few screens while
working on them; the pictures keep the numbers of the whole list, and the gates never set it).
`-PbwrGuiCheckLenient` only logs violations (that is how `GUI-AUDIT.md` measured the old screens: 39). The check needs no CC:Tweaked
or Mekanism and runs the same with `-PbwrNoCC`.

`GuiStyleTokenTests` (a GameTest class, pure: `BwrStyle` imports nothing from Minecraft) checks the design tokens as numbers: every
text-on-background pair the screens draw (`BwrStyle.textPairs()`, 60 of them) reaches 4.5:1, every graphic part 3:1, the spacing scale
is a 4 px scale, each status colour has its own shape and word, the type scale uses whole-number sizes, and the contrast function
matches the WCAG definition. `theOldPaletteWouldFailTheSameRule` runs the colours of the old screens through the same rule and expects
them to fail, so the rule is known to be able to.

## Manual release checks

The maintainer should run the relevant client model/GUI harness after visual or
screen changes (`:mod:runTurbineModelCheck` with the matching panel option).
Inspect the resulting screenshots, port alignment and GUI controls. Repeat the
asset exporter's `--check` when generated models change. These graphical checks
are separate from headless CI.

Record the final JAR hash, executed checks and known limitations in
`BUILD-STATUS.md`. Passing tests do not close unrelated findings automatically;
`PHASE-ONE-REAUDIT.md` records the original R01–R05 reproductions and their
current repairs. All five now have passing regression coverage.

## Compact core layout verification

`CompactCoreLayoutTest` checks all 289 supported rectangular footprints,
reflection symmetry, four local fuel positions per blade, stable IDs, and
764/185 reference / 1,476/357 maximum capacities. It also exercises physics
restore with the larger logical loading.

`CompactCoreRegressionTests` runs through actual Minecraft formation, physical
CRD ownership, GUI wire decoding, missing-drive repair, legacy saves across a
broken-vessel reload, peripheral fuel exposure recovery, continuous motion
persistence and adjacent-drive supply sharing. It is included in
`:mod:runTurbineGameTest`; existing audit regressions remain registered.

```powershell
.\gradlew.bat :core:acceptance --args=CompactCoreLayout
.\gradlew.bat :mod:runTurbineModelCheck -PbwrCompactCorePanelCheck
```

The client check creates a disposable world, renders both reference and maximum
core maps, opens refuelling, sends an actual GUI command to the final blade and
closes itself. Images are written under
`mod/run/turbineModelCheck/compact-core-check/`.

## Pressure vessel visual checks

Run `:mod:runTurbineModelCheck -PbwrVesselModelCheck` after changes to the vessel
renderer, client appearance synchronization or Blender components. Inspect all
screenshots under `mod/run/turbineModelCheck/vessel-check/`, especially the
broken/repaired shell and the port-to-barrel transitions. Verify reproducible
exports with `python tools-export-reactor-vessel.py --check`.

### Dry suppression basins, spray and detailed pumps (2026-09-23)

The subsequent natural-cooling patch passed **195/195 core tests** and **24/24
required GameTests**. It adds heat/water accounting, exposed-area and inventory
scaling, timestep subdivision, invalid inputs and ambient bounds in the core;
the Minecraft test verifies a genuinely unpowered basin, level-dependent heat
loss and reload continuity. The existing client fixture also asserts the new
Natural cooling readout arrives in its menu snapshot.

Core acceptance: **193/193**, including empty inventory, finite spray heat/mass,
no-flow and hot-supply cases, mode switching and spray-buffer persistence.
The 23 required GameTests include actual pipe-capability fills, source-block
rejection as metered inventory, dynamic quencher submersion, empty saved
controllers, repairs and old pump layout/port/teardown compatibility. Basin tests
use fresh coordinates because saved metered inventory deliberately survives
across repeated GameTestServer runs.

The suppression client fixture now checks seven views: assembled water, exchanger
orientations, exchanger panel, fill panel, a real GUI spray-mode packet, spray
headers/particles, and both detailed pump models. It also checks standalone model
textures, including the preserved old pump models. Test steam is explicitly
injected by the development fixture; production steam still comes from plant
reports. The release JAR excludes all development fixture code.

## Premade control boards (the board blueprint)

The GameTest class `PremadeBoardTests` (fixtures around 163,700 / 163,700, 64 blocks apart) covers CONTROL-PANELS.md section 2e:
every shipped `panel_board` file parses and validates and is the board the data pack loader registered; the eight shipped shapes
(vertical board, back panel, benchboard, console, back panel with benchboard, duplex board, control desk 1 m and 2 m) are the expected ids in order, blank (no
components, reserved spaces, mimic tape or notes), named by form, made of valid panel blocks, and a blueprint with a retired id
places the first shape; the parser refuses each kind of bad template with a reason (unknown type, off the surface, overlap,
a size the type does not have, a missing size, an unknown config field, a value out of range, a label too long or used twice,
frames sharing a block, a span of too many blocks, a crowded block, a mimic path of one spot, a reserved space over a
component); `repeat` and `names` expand; every shape placed through `BoardPlacer` in a fresh world has exactly its panel blocks (and,
for a data pack board, its components with type, place, size, label, caption and every setting, empty reserved spaces and mimic
paths, **unwired**); a board faces all four ways; a blocked, out of world or forbidden (permission hook) site is refused
with nothing placed; survival refuses with the missing items listed, consumes exactly the bill (panels, parts, tape) and leaves
spare items alone; the blueprint item cycles and places through `useOn`; the sync packet round trips.

The client check `-PbwrBoardClientCheck` (`BoardClientCheck`, run through `:mod:runTurbineModelCheck`) places the eight shapes with
the real placer, checks every component reached the client, and writes 1920 x 1080 pictures of each (front, three-quarter and
bench) and of the blueprint ghost (fits, and with a block in the way) to `run/turbineModelCheck/board-client-check/`.
`-PbwrBoardClientStages=duplex_board-front` filters by picture name.

`python tools-generate-boards.py --check` fails when the shipped JSON differs from the generator.

## Plant computer (`bwr:plant_computer`, PLANT-COMPUTER.md)

The GameTest class `PlantComputerTests` is in the namespace `bwrplant` (template `bwrplant:empty`): `-PbwrOnlyPlant` runs just its 16 tests in
under a minute; the normal run includes it (`neoforge.enabledGameTestNamespaces` is `bwr,bwrtick,bwrplant`). Fixtures at 400,000 / 400,000 and
408,000. `PlantComputerCcChecks` (CC types, only reached when CC is loaded) runs the peripheral calls against the real CC classes. The real
`docs/lua/spds.lua` runs on a real CC computer in six scenarios of `:mod:runLuaExamplesCheck` (`spds-two-frames`, `spds-unformed`, `spds-touch`,
`spds-builtin-display`, `spds-missing-label`, `spds-small-display`).

Client: `-PbwrPanelClientCheck -PbwrPanelClientStages=plant` takes the eight plant computer pictures (1920 x 1080) into
`run/turbineModelCheck/panel-client-check/` (`plant-default-overview`, `-trends`, `-flows`, `plant-spds-safety`, `-trends`, `-values`,
`plant-no-program`, `plant-spds-fine-text`); the built-in pages read a real formed reactor, the SPDS pages are defined with the same `PlantApi`
calls the peripheral makes. Performance: `-PbwrPanelPerformanceCheck -PbwrPanelPerformanceStages=empty,plant-idle,plant-updating` (eight
displays on a 16 x 6 block wall, idle and with values changing once a second).

