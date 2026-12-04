package dev.bwr.mod.devtest;

import dev.bwr.mod.cask.CaskBlock;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.Measures;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.radwaste.HicStationBlockEntity;
import dev.bwr.mod.radwaste.SampleTankBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.signal.DeviceResolver;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Quantity;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;

/**
 * Linking round: every machine that only had a computer face now lists signals for the Panel Linker and the Networking Wrench, a
 * gauge bound to one of them reads it, a click on any cell of a big machine reaches the controller, and the older gaps (units, the
 * Grid Tie's labels, the radwaste ledger, split schemas) are as the round promised.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class MachineLinkingTests {
    private MachineLinkingTests() {
    }

    // ---- the fixture

    private static BiFunction<NetStage, BlockPos, List<BlockPos>> big(java.util.function.Supplier<? extends BigMachineBlock> block) {
        return (s, root) -> {
            BigMachineBlock b = block.get();
            var state = b.controllerState(Direction.SOUTH);
            s.level.setBlock(root, state, 3);
            b.setPlacedBy(s.level, root, state, null, new ItemStack(b));
            List<BlockPos> cells = new ArrayList<>();
            var lay = b.layoutOf();
            for (var c : lay.cells) {
                cells.add(lay.world(root, Direction.SOUTH, c));
            }
            return cells;
        };
    }

    private static BiFunction<NetStage, BlockPos, List<BlockPos>> single(java.util.function.Supplier<? extends net.minecraft.world.level.block.Block> block) {
        return (s, pos) -> {
            s.level.setBlock(pos, block.get().defaultBlockState(), 3);
            return List.of(pos);
        };
    }

    private static boolean has(SignalProvider p, String key) {
        return p.signals().stream().anyMatch(sp -> sp.key().equals(key));
    }

    private static boolean hasCommand(SignalProvider p, String key) {
        return p.commands().stream().anyMatch(c -> c.key().equals(key));
    }

    /** Places the machine, lists its signals and commands from every cell, binds a gauge to {@code gaugeKey} and reads it. */
    private static void link(GameTestHelper h, int slot, BiFunction<NetStage, BlockPos, List<BlockPos>> place, String[] signals,
                             String[] commands, String gaugeKey) {
        NetStage.run(h, slot, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 1, 1);
            BlockPos pos = s.devices;
            List<BlockPos> cells = place.apply(s, pos);
            BlockEntity owner = DeviceResolver.resolve(s.level, cells.get(0));
            s.check(owner != null, "the machine has an owner at its first cell");
            for (BlockPos cell : cells) {
                SignalProvider p = SignalProviders.at(s.level, cell);
                s.check(p != null, "a click on cell " + cell.subtract(pos) + " finds the machine");
                s.check(DeviceResolver.resolve(s.level, cell) == owner, "cell " + cell.subtract(pos) + " resolves to the same controller");
                for (String key : signals) {
                    s.check(has(p, key), "cell " + cell.subtract(pos) + " lists the signal " + key);
                }
                for (String key : commands) {
                    s.check(hasCommand(p, key), "cell " + cell.subtract(pos) + " lists the command " + key);
                }
            }
            BlockPos far = cells.get(cells.size() - 1);
            s.wrench(far);
            s.wire(s.plantIn(block, gauge, 0, far, gaugeKey, 1, 0));
            s.check(gauge.source(0) instanceof PlantSource src && src.key().equals(gaugeKey), "the gauge took " + gaugeKey + ": " + gauge.source(0));
            block.resample(gauge, true);
            s.check(!Double.isNaN(gauge.input(0)), "the bound gauge reads " + gaugeKey + ": " + gauge.input(0));
            for (BlockPos cell : cells) {
                s.level.removeBlock(cell, false);
            }
        });
    }

    // ---- the eight machines and the older gaps

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void sjaeListsItsSignalsAndAGaugeReadsThem(GameTestHelper h) {
        link(h, 400, big(BwrBlocks.STEAM_JET_AIR_EJECTOR::get), new String[] {"connected", "motive_pressure", "motive_flow", "ejected_air",
                "to_off_gas", "vented_bq"}, new String[0], "motive_pressure");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void carPumpListsItsSignalsAndSwitch(GameTestHelper h) {
        link(h, 401, big(BwrBlocks.CAR_PUMP::get), new String[] {"running", "connected", "speed", "pulled_air", "energy_fe", "vented_bq"},
                new String[] {"run"}, "speed");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void carPumpSwitchStartsAndStopsItFromAnyCell(GameTestHelper h) {
        NetStage.run(h, 411, s -> {
            var pos = s.devices;
            var cells = big(BwrBlocks.CAR_PUMP::get).apply(s, pos);
            var p = SignalProviders.at(s.level, cells.get(cells.size() - 1));
            s.check(p.command("run", 1) && p.read("running").orElse(0) == 1, "the switch starts the pump from any cell");
            s.check(p.command("run", 0) && p.read("running").orElse(1) == 0, "and stops it");
            for (BlockPos cell : cells) s.level.removeBlock(cell, false);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void offGasBedListsItsSignalsAndRecombinerSwitch(GameTestHelper h) {
        link(h, 402, big(BwrBlocks.OFF_GAS_HOLDUP_BED::get), new String[] {"inlet_rate", "held", "stack_rate", "stack_total", "recombiner",
                "hydrogen", "oxygen", "krypton", "xenon"}, new String[] {"recombiner"}, "stack_total");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void fissionGasStationListsItsSignals(GameTestHelper h) {
        link(h, 403, big(BwrBlocks.FISSION_GAS_STATION::get), new String[] {"bundle_present", "working", "progress", "energy_fe", "krypton", "xenon"},
                new String[0], "progress");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rwcuPumpListsItsSignalsAndTheSwitchTakesItFromRedstone(GameTestHelper h) {
        link(h, 404, big(BwrBlocks.RWCU_PUMP::get), new String[] {"running", "circuit_complete", "speed", "speed_demand", "flow", "filter_flow",
                "return_temperature", "cooler_duty", "regen_duty", "filter_pressure_drop", "energy_fe"}, new String[] {"run", "speed"}, "flow");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rwcuPumpOrdersFromAnyCellReachTheController(GameTestHelper h) {
        NetStage.run(h, 412, s -> {
            var cells = big(BwrBlocks.RWCU_PUMP::get).apply(s, s.devices);
            var be = (dev.bwr.mod.rwcu.RwcuPumpBlockEntity) s.level.getBlockEntity(s.devices);
            var p = SignalProviders.at(s.level, cells.get(cells.size() - 1));
            s.check(p.command("speed", 0.6) && Math.abs(be.pump().getSpeedDemandFraction() - 0.6) < 1e-9 && be.isPanelControlled(),
                    "the speed order from the far cell reaches the controller and takes the pump from redstone");
            s.check(!p.command("speed", 1.5), "a speed above 1 is refused");
            s.check(p.command("run", 1) && be.isRunning() && p.read("running").orElse(0) == 1, "the switch starts the pump");
            s.check(p.command("run", 0) && !be.isRunning(), "and stops it");
            for (BlockPos cell : cells) s.level.removeBlock(cell, false);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rwcuRegenerativeExchangerListsItsSignals(GameTestHelper h) {
        link(h, 405, single(BwrBlocks.RWCU_REGENERATIVE_HEAT_EXCHANGER::get), new String[] {"active", "hot_in", "hot_out", "cold_in",
                "return_temperature", "duty"}, new String[0], "duty");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rwcuNonRegenerativeExchangerListsItsSignals(GameTestHelper h) {
        link(h, 406, single(BwrBlocks.RWCU_NONREGENERATIVE_HEAT_EXCHANGER::get), new String[] {"active", "no_cooling_water", "duty", "cold_water",
                "hot_water", "cooling_in", "cooling_out", "cooling_flow"}, new String[0], "duty");
    }

    @GameTest(template = "empty", timeoutTicks = 500)
    public static void aDryCaskResolvesFromEveryCellAndSealsFromAPanel(GameTestHelper h) {
        NetStage.run(h, 407, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 1, 1);
            BlockPos origin = s.devices;
            for (int x = -2; x <= 4; x++) for (int z = -2; z <= 4; z++) {
                s.level.setBlock(origin.offset(x, -1, z), Blocks.STONE.defaultBlockState(), 2);
                for (int y = 0; y < 9; y++) s.level.setBlock(origin.offset(x, y, z), Blocks.AIR.defaultBlockState(), 2);
            }
            BlockPos pad = origin.offset(1, 0, 1);
            CaskPadBlock.lay(s.level, pad);
            CaskBlockEntity cask = Casks.place(s.level, pad, CaskPayload.EMPTY);
            s.check(cask != null, "fixture: the cask stands");
            BlockPos ctrl = pad.above();
            int checked = 0;
            for (int py = 0; py < 6; py++) for (int pz = 0; pz < 3; pz++) for (int px = 0; px < 3; px++) {
                BlockPos at = ctrl.offset(px - 1, py, pz - 1);
                s.check(s.level.getBlockState(at).getBlock() instanceof CaskBlock, "fixture: a cask cell at " + at);
                s.check(DeviceResolver.resolve(s.level, at) == cask, "cell " + px + "," + pz + "," + py + " resolves to the cask controller");
                SignalProvider p = SignalProviders.at(s.level, at);
                s.check(p != null && has(p, "cladding_temperature") && has(p, "sealed") && hasCommand(p, "sealed"), "cell " + px + "," + pz + "," + py + " lists the cask signals");
                checked++;
            }
            s.check(checked == 54, "all 54 cells were checked");
            SignalProvider top = SignalProviders.at(s.level, ctrl.offset(1, 5, 1));
            s.check(!top.command("sealed", 1) && !cask.sealed(), "sealing an empty cask is refused, as the screen's button is");
            BlockPos corner = ctrl.offset(-1, 3, -1);
            s.wrench(corner);
            s.wire(s.plantIn(block, gauge, 0, corner, "cladding_limit", 1, 0));
            block.resample(gauge, true);
            s.check(gauge.input(0) > 100, "a gauge on the corner cell reads the cladding limit: " + gauge.input(0));
            Casks.removeWhole(s.level, ctrl, false, null);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void spentFuelPoolListsItsSignals(GameTestHelper h) {
        link(h, 408, single(BwrBlocks.SPENT_FUEL_POOL_CONTROLLER::get), new String[] {"formed", "level", "temperature", "decay_heat", "cooling_switched_on",
                "cooling_running", "seconds_to_boil"}, new String[] {"cooling"}, "formed");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void slcTankListsItsSignals(GameTestHelper h) {
        link(h, 409, (s, pos) -> {
            AlphaRegressionTests.place(s.level, BwrBlocks.SLC_BORON_TANK.get(), pos, Direction.NORTH);
            return List.of(pos);
        }, new String[] {"solution_kg", "level", "borate", "boron", "temperature", "ready"}, new String[0], "solution_kg");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void waterDischargeListsItsSignalsAndSwitch(GameTestHelper h) {
        link(h, 410, single(BwrBlocks.WATER_DISCHARGE_PORT::get), new String[] {"enabled", "mouth_clear", "flow", "temperature", "discharged"},
                new String[] {"enabled"}, "flow");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void cavityDrainPortListsItsSignals(GameTestHelper h) {
        link(h, 413, single(BwrBlocks.CAVITY_DRAIN_PORT::get), new String[] {"draining", "state", "flow", "depth", "head", "valve_opening", "drained"},
                new String[0], "flow");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void cavityFillPortListsItsSignals(GameTestHelper h) {
        link(h, 414, single(BwrBlocks.CAVITY_FILL_PORT::get), new String[] {"filling", "state", "flow", "head", "valve_opening", "filled"},
                new String[0], "flow");
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void hydrogenRecombinerListsItsSignals(GameTestHelper h) {
        link(h, 415, single(BwrBlocks.HYDROGEN_RECOMBINER::get), new String[] {"working", "in_formed_room", "chimney_clear", "drywell_hydrogen"},
                new String[0], "working");
    }

    // ---- splits, labels and units

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theGeneratorAndTheTurbinesListOnlyWhatTheyHave(GameTestHelper h) {
        var gen = SignalProviders.of(BwrBlocks.NUCLEAR_GENERATOR.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.NUCLEAR_GENERATOR.get().defaultBlockState()));
        var lp = SignalProviders.of(BwrBlocks.LP_TURBINE.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.LP_TURBINE.get().defaultBlockState()));
        h.assertTrue(has(gen, "winding_temp") && has(gen, "turning_gear") && hasCommand(gen, "turning_gear") && has(gen, "delivered_mw_1s"), "the generator keeps its winding, gear and output");
        h.assertTrue(!has(gen, "rotor_temp") && !has(gen, "rotor_bow") && !has(gen, "wreck"), "the generator lists no rotor or wreck signals");
        h.assertTrue(has(lp, "rotor_temp") && has(lp, "rotor_bow") && has(lp, "wreck") && has(lp, "vibration"), "a turbine section keeps its rotor");
        h.assertTrue(!has(lp, "winding_temp") && !has(lp, "h2_pressure") && !has(lp, "turning_gear") && !hasCommand(lp, "turning_gear")
                && !has(lp, "delivered_mw_1s"), "a turbine section lists no winding, hydrogen, gear or grid output");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theVentValveListsNoNitrogenAndTheNitrogenSupplyDoes(GameTestHelper h) {
        var vent = SignalProviders.of(BwrBlocks.CONTAINMENT_VENT_VALVE.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.CONTAINMENT_VENT_VALVE.get().defaultBlockState()));
        var n2 = SignalProviders.of(BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get().defaultBlockState()));
        h.assertTrue(!has(vent, "nitrogen_ticks") && !has(vent, "nitrogen_gas_mb") && has(vent, "demand"), "the vent lists no nitrogen");
        h.assertTrue(vent.commands().size() == 1 && vent.commands().get(0).label().equals("Open / close"), "its one switch opens and closes");
        h.assertTrue(has(n2, "nitrogen_ticks") && has(n2, "nitrogen_gas_mb") && has(n2, "nitrogen_canister") && hasCommand(n2, "active"), "the nitrogen supply lists its canister and gas");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void hertzKilogramsBecquerelsAndLitresHaveTheirOwnQuantities(GameTestHelper h) {
        h.assertTrue(Quantity.of("frequency_hz", "Hz", Kind.NUMBER) == Quantity.FREQUENCY, "Hz is FREQUENCY");
        h.assertTrue(Quantity.of("activity", "Bq", Kind.NUMBER) == Quantity.ACTIVITY && Quantity.of("concentration", "Bq/kg", Kind.NUMBER) == Quantity.ACTIVITY, "Bq is ACTIVITY");
        h.assertTrue(Quantity.of("released_kg", "kg", Kind.NUMBER) == Quantity.MASS && Quantity.of("crud", "g", Kind.NUMBER) == Quantity.MASS, "a total in kg is MASS");
        h.assertTrue(Quantity.of("water", "kg", Kind.NUMBER) == Quantity.LEVEL && Quantity.of("condensate", "kg", Kind.NUMBER) == Quantity.LEVEL
                && Quantity.of("resin", "L", Kind.NUMBER) == Quantity.LEVEL, "what a tank holds is LEVEL, so a Level gauge takes it");
        h.assertTrue(Quantity.of("free_water", "L", Kind.NUMBER) == Quantity.VOLUME, "other litres are VOLUME");
        h.assertTrue(Quantity.of("conductivity", "uS/cm", Kind.NUMBER) == Quantity.CHEMISTRY && Quantity.of("x", "% of rated equilibrium", Kind.NUMBER) == Quantity.PERCENT, "conductivity and % of rated");
        h.assertTrue(Quantity.of("n", "rods", Kind.NUMBER) == Quantity.COUNT, "a count is still a count");
        h.assertTrue(Quantity.DOSE_RATE.ordinal() == 14 && Quantity.VIBRATION.ordinal() == 15 && Quantity.MASS.ordinal() == 16, "the new quantities were appended");
        for (String option : new String[] {"MASS", "FREQUENCY", "ACTIVITY", "VOLUME"}) {
            h.assertTrue(Measures.options().contains(option) && Measures.parse(option) != null, "Measures offers " + option);
        }
        var tag = new net.minecraft.nbt.CompoundTag();
        tag.putString("Measures", "LEVEL");
        h.assertTrue(Measures.load(tag) == Quantity.LEVEL, "an old saved LEVEL still loads");
        h.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theGridTieReadsInPlainWordsWithUsefulRangesAndTheBreakerFirst(GameTestHelper h) {
        var tie = SignalProviders.of(BwrBlocks.GRID_TIE.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.GRID_TIE.get().defaultBlockState()));
        var meter = SignalProviders.of(BwrBlocks.FE_METER.get().newBlockEntity(BlockPos.ZERO, BwrBlocks.FE_METER.get().defaultBlockState()));
        var freq = tie.signals().stream().filter(sp -> sp.key().equals("frequency_hz")).findFirst().orElseThrow();
        h.assertTrue(freq.label().equals("Grid frequency") && freq.max() == 70 && Quantity.of(freq) == Quantity.FREQUENCY, "the frequency has a label, a 70 Hz top and a quantity");
        var mode = tie.signals().stream().filter(sp -> sp.key().equals("demand_mode")).findFirst().orElseThrow();
        h.assertTrue(mode.label().contains("0 fixed") && mode.kind() == Kind.LEVEL, "the mode numbers are explained in the label");
        h.assertTrue(tie.signals().stream().noneMatch(sp -> sp.kind() == Kind.NUMBER && sp.max() > 1e8 && !sp.unit().equals("FE/t")), "no Grid Tie reading has a huge range");
        h.assertTrue(tie.commands().get(0).key().equals("close_breaker") && tie.commands().get(0).kind() == Kind.PULSE, "the first Grid Tie command is the breaker, so a pushbutton starts on it");
        var first = tie.signals().stream().filter(sp -> sp.kind() == Kind.NUMBER || sp.kind() == Kind.LEVEL).findFirst().orElseThrow();
        h.assertTrue(first.key().equals("delivered_mw_1s"), "a gauge starts on the delivered power: " + first.key());
        var dir = meter.commands().stream().filter(c -> c.key().equals("direction")).findFirst().orElseThrow();
        h.assertTrue(dir.label().contains("0 down") && dir.kind() == Kind.LEVEL, "the meter direction numbers are explained");
        h.assertTrue(meter.signals().stream().filter(sp -> sp.kind() == Kind.NUMBER && !sp.key().equals("mw_now")).allMatch(sp -> sp.label().length() > 0 && Character.isUpperCase(sp.label().charAt(0))), "the meter labels are capitalised words");
        h.succeed();
    }

    // ---- radwaste

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void readingTheReleasedActivityFromAPanelDoesNotChangeTheLedger(GameTestHelper h) {
        NetStage.run(h, 416, s -> {
            var cells = big(BwrBlocks.RADWASTE_SAMPLE_TANK::get).apply(s, s.devices);
            var tank = (SampleTankBlockEntity) s.level.getBlockEntity(s.devices);
            try {
                var kg = SampleTankBlockEntity.class.getDeclaredField("pendingKg");
                kg.setAccessible(true);
                kg.setDouble(tank, 50.0);
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            var p = SignalProviders.at(s.level, s.devices);
            int batches = tank.ledger().batches();
            double bq = tank.ledger().totalBq();
            double kgBefore = tank.ledger().totalKg();
            for (int i = 0; i < 3; i++) {
                p.read("released_bq");
                p.read("released_kg");
                p.read("over_limit_batches");
            }
            s.check(tank.ledger().batches() == batches && tank.ledger().totalBq() == bq && tank.ledger().totalKg() == kgBefore,
                    "reading the released signals closed no batch: " + tank.ledger().batches());
            s.check(Math.abs(p.read("released_kg").orElse(0) - (kgBefore + 50.0)) < 1e-6, "the reading still includes the water on its way out");
            s.check(p.commands().stream().filter(c -> c.key().equals("sample")).allMatch(c -> c.kind() == Kind.PULSE), "taking a sample is a pulse");
            for (BlockPos cell : cells) s.level.removeBlock(cell, false);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void sluiceIsAPulse(GameTestHelper h) {
        NetStage.run(h, 417, s -> {
            var skid = big(BwrBlocks.RADWASTE_FILTER_DEMINERALIZER::get).apply(s, s.devices);
            var sp = SignalProviders.at(s.level, s.devices);
            s.check(sp.commands().stream().filter(c -> c.key().equals("sluice")).allMatch(c -> c.kind() == Kind.PULSE), "sluice is a pulse");
            for (BlockPos cell : skid) s.level.removeBlock(cell, false);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theHicSwitchesOnlyStopTheirOwnJob(GameTestHelper h) {
        NetStage.run(h, 418, s -> {
            BlockPos hicPos = s.devices;
            var hicCells = big(BwrBlocks.HIC_DEWATERING_STATION::get).apply(s, hicPos);
            var hic = (HicStationBlockEntity) s.level.getBlockEntity(hicPos);
            var p = SignalProviders.at(s.level, hicPos);
            s.check(p.commands().stream().filter(c -> c.key().equals("fill") || c.key().equals("dewater")).allMatch(c -> c.label().contains("stops")),
                    "each HIC switch says what its off position stops");
            try {
                var job = HicStationBlockEntity.class.getDeclaredField("job");
                job.setAccessible(true);
                job.set(hic, HicStationBlockEntity.Job.DEWATER);
                s.check(p.command("fill", 0) && hic.job() == HicStationBlockEntity.Job.DEWATER, "fill off does not stop a dewater in progress");
                s.check(p.command("dewater", 0) && hic.job() == HicStationBlockEntity.Job.IDLE, "dewater off stops it");
                job.set(hic, HicStationBlockEntity.Job.FILL);
                s.check(p.command("dewater", 0) && hic.job() == HicStationBlockEntity.Job.FILL, "dewater off does not stop a fill in progress");
                s.check(p.command("fill", 0) && hic.job() == HicStationBlockEntity.Job.IDLE, "fill off stops it");
            } catch (ReflectiveOperationException e) {
                throw new AssertionError(e);
            }
            for (BlockPos cell : hicCells) s.level.removeBlock(cell, false);
        });
    }
}
