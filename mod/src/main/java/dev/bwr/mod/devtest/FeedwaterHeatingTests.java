package dev.bwr.mod.devtest;

import dev.bwr.core.CoreConfig;
import dev.bwr.core.PhysicalConstants;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.feedwater.FeedwaterDesign;
import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.core.feedwater.FeedwaterHeating;
import dev.bwr.core.harness.TransientHarness;
import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.config.FeedwaterWorldSetting;
import dev.bwr.mod.config.GameplayConfig;
import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.EccsNetwork;
import dev.bwr.mod.eccs.ReactorEccsBus;
import dev.bwr.mod.heating.FeedwaterHeaterBlock;
import dev.bwr.mod.heating.FeedwaterHeaterBlockEntity;
import dev.bwr.mod.heating.HeatingEquipmentBlock;
import dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.power.PowerSteamNetwork;
import dev.bwr.mod.power.PowerTrain;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.ServerLevelData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * Real feedwater heaters and the moisture separator reheater in a world (namespace {@code bwrfwheat}; no client types here). Each test builds
 * an HP turbine, an LP with its condenser and a generator on one shaft, the cold reheat header between the HP exhaust and the LP inlet, and
 * (where it wants them) a column of heaters or an MSR teed onto that header, with their feedwater flanges piped in a straight chain to the
 * formed test vessel's injection port. Steam is seeded into the HP inlet every tick (a fixed flow) and the machines are stepped by hand, a game
 * tick at a time, so a run is exact. The tests that use the vessel are in their own batches because it stands at a fixed place.
 */
@GameTestHolder("bwrfwheat")
@PrefixGameTestTemplate(false)
public final class FeedwaterHeatingTests {
    private FeedwaterHeatingTests() {}

    private static void note(String format, Object... args) {
        com.mojang.logging.LogUtils.getLogger().info("FWHEAT " + String.format(java.util.Locale.ROOT, format, args));
    }

    /** The model the next plant runs under: these tests are REALISTIC unless one says otherwise (the rest of the suite runs SIMPLIFIED). */
    private static GameplayConfig.FeedwaterHeatingModel mode = GameplayConfig.FeedwaterHeatingModel.REALISTIC;

    private static final int HX = 130, HY = 245, HZ = 132;
    /** Steam seeded into the HP inlet each tick, kg: 82 kg a tick is 1640 kg/s, 85 % of rated flow. */
    private static final double STEAM_PER_TICK = 82.0;
    private static final BlockPos RPV_PORT_OUTSIDE = new BlockPos(171, 199, 133);

    /** A turbine hall, optionally a column of heaters or an MSR, and the real tick loop. */
    private static final class Plant {
        final ServerLevel l;
        final PowerModuleBlockEntity hp, lp, gen;
        final List<PowerModuleBlockEntity> lps = new ArrayList<>();
        final List<CondenserBlockEntity> condensers = new ArrayList<>();
        final ReactorControllerBlockEntity reactor;
        final List<FeedwaterHeaterBlockEntity> heaters = new ArrayList<>();
        MoistureSeparatorReheaterBlockEntity msr;
        final long startTime;
        long t;
        double steamPerTick = STEAM_PER_TICK;
        double feedwaterKgPerS = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
        final BlockPos pump = new BlockPos(1, 1, 1);
        ReactorCore core = new ReactorCore(new CoreConfig());
        BlockPos headerFrom, headerTo;
        int headerX, tapX;

        Plant(ServerLevel l, boolean withVessel, String... heaterKinds) {
            this(l, withVessel, true, heaterKinds);
        }

        /** {@code header} false leaves the cold reheat header unbuilt: the test pipes the HP exhaust and the LP inlets itself (an MSR in series). */
        Plant(ServerLevel l, boolean withVessel, boolean header, String... heaterKinds) {
            this.l = l;
            GameplayConfig.overrideFeedwaterHeatingModel(mode);
            startTime = l.getGameTime();
            t = startTime;
            for (int cx = 6; cx <= 12; cx++) for (int cz = 3; cz <= 9; cz++) { l.setChunkForced(cx, cz, true); l.getChunk(cx, cz); }
            for (var p : BlockPos.betweenClosed(new BlockPos(121, 237, 84), new BlockPos(181, 256, 150))) if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            for (var p : BlockPos.betweenClosed(new BlockPos(172, 199, 84), new BlockPos(172, 256, 140))) if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            reactor = withVessel ? PumpAssemblyRuntimeCheck.vessel(l) : null;
            if (reactor != null) reactor.core().initialiseHotShutdown();
            hp = PowerModuleRuntimeCheck.place(l, BwrBlocks.HP_TURBINE.get(), new BlockPos(HX, HY, HZ), Direction.EAST);
            // One HP feeds three LPs, as a real plant's does: an LP passes 750 kg/s, the rated flow is 1940.
            for (int i = 0; i < 3; i++) {
                var lpi = PowerModuleRuntimeCheck.place(l, BwrBlocks.LP_TURBINE.get(), new BlockPos(HX + 8 + 7 * i, HY, HZ), Direction.EAST);
                lps.add(lpi);
                condensers.add(PowerModuleRuntimeCheck.attachCondenser(lpi));
            }
            lp = lps.get(0);
            gen = PowerModuleRuntimeCheck.place(l, BwrBlocks.NUCLEAR_GENERATOR.get(), new BlockPos(HX + 30, HY, HZ), Direction.EAST);
            var all = new ArrayList<>(lps);
            all.add(hp);
            all.add(gen);
            for (var m : all) edit(m, tag -> { tag.putDouble("RPM", ShaftDynamics.RATED_RPM); tag.putBoolean("Running", true); });
            // The cold reheat header: HP exhaust out, every LP inlet in, one run at y + 5 on the north side.
            int z = HZ - 6;
            List<BlockPos> ends = new ArrayList<>();
            ends.add(outside(hp, AssemblyPort.STEAM_EXHAUST));
            for (var m : lps) ends.add(outside(m, AssemblyPort.STEAM_INLET));
            int lo = Integer.MAX_VALUE, hi = Integer.MIN_VALUE;
            for (BlockPos e : ends) {
                if (header) {
                    PowerModuleRuntimeCheck.pipe(l, e, new BlockPos(e.getX(), e.getY(), z));
                    PowerModuleRuntimeCheck.pipe(l, new BlockPos(e.getX(), e.getY(), z), new BlockPos(e.getX(), HY + 5, z));
                }
                lo = Math.min(lo, e.getX());
                hi = Math.max(hi, e.getX());
            }
            headerX = hi + 3;
            tapX = lo;
            if (header) PowerModuleRuntimeCheck.pipe(l, new BlockPos(lo, HY + 5, z), new BlockPos(headerX, HY + 5, z));
            if (heaterKinds.length > 0) column(heaterKinds);
        }

        BlockPos outside(PowerModuleBlockEntity m, AssemblyPort role) {
            return m.block().portPosition(m.getBlockPos(), m.getBlockState(), role).relative(m.block().portFace(m.getBlockState(), role));
        }

        void edit(PowerModuleBlockEntity m, java.util.function.Consumer<CompoundTag> change) {
            var tag = m.saveWithoutMetadata(l.registryAccess());
            change.accept(tag);
            m.loadWithComponents(tag, l.registryAccess());
        }

        BlockPos place(BigMachineBlock b, BlockPos root, Direction facing) {
            var s = b.controllerState(facing);
            l.setBlock(root, s, 3);
            b.setPlacedBy(l, root, s, null, new ItemStack(b));
            return root;
        }

        private static void waterPipe(ServerLevel l, BlockPos a, BlockPos b) {
            for (var p : BlockPos.betweenClosed(a, b)) l.setBlock(p, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, p), 3);
        }

        /**
         * Heaters from cold (west) to hot (east) side by side facing north, one pipe block between each pair (the hot end of one lines up with the
         * cold end of the next), the extraction steam flanges teed onto a branch of the header that runs over them, and the last feedwater flange
         * piped round to the vessel's injection port.
         */
        void column(String... kinds) {
            int xw = tapX, y0 = HY, zr = HZ - 21, zs = zr + 1; // zr: every heater's feedwater flanges are on this row; zs: the branch
            // a branch from the main header north to the heaters' row, then east over them
            PowerModuleRuntimeCheck.pipe(l, new BlockPos(xw, HY + 5, HZ - 6), new BlockPos(xw, HY + 5, zs));
            PowerModuleRuntimeCheck.pipe(l, new BlockPos(xw, HY + 5, zs), new BlockPos(xw + 4 * kinds.length, HY + 5, zs));
            BlockPos hotOut = null;
            for (int i = 0; i < kinds.length; i++) {
                var block = kinds[i].equals("HP") ? BwrBlocks.HP_FEEDWATER_HEATER.get() : BwrBlocks.LP_FEEDWATER_HEATER.get();
                var lay = block.layoutOf();
                BlockPos root = new BlockPos(xw + 1 + 4 * i, y0, zr);
                place(block, root, Direction.NORTH);
                var s = l.getBlockState(root);
                var spot = block.spot(root, s, HeatingEquipmentBlock.STEAM);
                // one pipe block from the flange up to the branch
                for (BlockPos p = spot.pos().above(); p.getY() <= HY + 5; p = p.above()) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
                // the HP's flange is a row off the branch: a short run at the branch level joins it
                if (spot.pos().getZ() != zs) PowerModuleRuntimeCheck.pipe(l, new BlockPos(spot.pos().getX(), HY + 5, Math.min(spot.pos().getZ(), zs)), new BlockPos(spot.pos().getX(), HY + 5, Math.max(spot.pos().getZ(), zs)));
                var in = block.spot(root, s, HeatingEquipmentBlock.FW_IN);
                var out = block.spot(root, s, HeatingEquipmentBlock.FW_OUT);
                if (i > 0) waterPipe(l, in.pos().relative(in.face()), in.pos().relative(in.face()));
                hotOut = out.pos().relative(out.face());
                heaters.add((FeedwaterHeaterBlockEntity) l.getBlockEntity(root));
            }
            // east over the vessel's side, down to the injection port
            waterPipe(l, hotOut, new BlockPos(172, hotOut.getY(), hotOut.getZ()));
            waterPipe(l, new BlockPos(172, hotOut.getY(), hotOut.getZ()), new BlockPos(172, RPV_PORT_OUTSIDE.getY(), hotOut.getZ()));
            waterPipe(l, new BlockPos(172, RPV_PORT_OUTSIDE.getY(), hotOut.getZ()), new BlockPos(172, RPV_PORT_OUTSIDE.getY(), RPV_PORT_OUTSIDE.getZ()));
            waterPipe(l, new BlockPos(172, RPV_PORT_OUTSIDE.getY(), RPV_PORT_OUTSIDE.getZ()), RPV_PORT_OUTSIDE);
        }

        /** An MSR teed onto the header by one cold reheat flange and the second heating steam flange. */
        void addMsr() {
            addMsr(0);
        }

        /** The same, {@code north} blocks further north: clear of the heater column, for a plant that has both. */
        void addMsr(int north) {
            var block = BwrBlocks.MOISTURE_SEPARATOR_REHEATER.get();
            var lay = block.layoutOf();
            int xw = tapX, zN = HZ - 30 - north;
            // branch from the main header north past the MSR's north end
            PowerModuleRuntimeCheck.pipe(l, new BlockPos(xw, HY + 5, HZ - 6), new BlockPos(xw, HY + 5, zN - 1));
            // root: the west face of the cold reheat cell outside is x = xw; its floor-level pipe rises to the branch
            var cold = lay.port(HeatingEquipmentBlock.STEAM_IN);
            BlockPos offset = lay.portPos(BlockPos.ZERO, Direction.NORTH, cold);
            BlockPos root = new BlockPos(xw + 1, HY, HZ - 25 - north).subtract(new BlockPos(offset.getX(), 0, offset.getZ()));
            place(block, root, Direction.NORTH);
            var s = l.getBlockState(root);
            var in = block.spot(root, s, HeatingEquipmentBlock.STEAM_IN);
            for (BlockPos p = in.pos().relative(in.face()); p.getY() <= HY + 5; p = p.above()) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
            var heating = block.spot(root, s, HeatingEquipmentBlock.HEATING_STEAM_2);
            BlockPos stub = heating.pos().relative(heating.face());
            // from the heating flange (north face) up to the branch level, then west to the branch
            for (BlockPos p = stub; p.getY() <= HY + 5; p = p.above()) l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3);
            for (int x = stub.getX() - 1; x >= xw; x--) { var p = new BlockPos(x, HY + 5, stub.getZ()); l.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, p), 3); }
            msr = (MoistureSeparatorReheaterBlockEntity) l.getBlockEntity(root);
        }

        /** The MSR placed where {@link #addMsr} puts it, with nothing piped to it yet. */
        BlockPos placeMsr() {
            var block = BwrBlocks.MOISTURE_SEPARATOR_REHEATER.get();
            var lay = block.layoutOf();
            var cold = lay.port(HeatingEquipmentBlock.STEAM_IN);
            BlockPos offset = lay.portPos(BlockPos.ZERO, Direction.NORTH, cold);
            BlockPos root = new BlockPos(tapX + 1, HY, HZ - 25).subtract(new BlockPos(offset.getX(), 0, offset.getZ()));
            place(block, root, Direction.NORTH);
            msr = (MoistureSeparatorReheaterBlockEntity) l.getBlockEntity(root);
            return root;
        }

        /** The block outside the flange {@code role} of the MSR. */
        BlockPos outsideMsr(String role) {
            var sp = spot(msr, role);
            return sp.pos().relative(sp.face());
        }

        /**
         * An MSR teed onto the header by the flange {@code role} alone (a header branch runs north to its row; the tee leaves the flange, climbs
         * to y + 8, goes over the machine to the branch and comes down onto it). Nothing else of the machine is piped.
         */
        void teeMsrBy(String role) {
            placeMsr();
            BlockPos p = outsideMsr(role);
            int xw = tapX;
            PowerModuleRuntimeCheck.pipe(l, new BlockPos(xw, HY + 5, HZ - 6), new BlockPos(xw, HY + 5, Math.min(p.getZ(), HZ - 6)));
            run(true, p, new BlockPos(p.getX(), HY + 8, p.getZ()), new BlockPos(xw, HY + 8, p.getZ()), new BlockPos(xw, HY + 5, p.getZ()));
        }

        /**
         * An MSR in series between the HP and the LP turbines: the HP exhaust piped to the cold reheat inlets numbered in {@code cold} (1 and/or 2;
         * none leaves the HP unpiped), and the LP inlets (one header) piped to the hot reheat outlet {@code hot}.
         */
        void seriesMsr(int[] cold, int hot) {
            placeMsr();
            int xw = tapX, zA = HZ - 6, zB = HZ - 8;
            var exhaust = outside(hp, AssemblyPort.STEAM_EXHAUST);
            if (cold.length > 0) {
                int far = HZ;
                for (int c : cold) far = Math.min(far, outsideMsr(c == 1 ? HeatingEquipmentBlock.STEAM_IN : HeatingEquipmentBlock.STEAM_IN_2).getZ());
                run(true, exhaust, new BlockPos(exhaust.getX(), exhaust.getY(), zA), new BlockPos(exhaust.getX(), HY + 5, zA), new BlockPos(xw, HY + 5, zA), new BlockPos(xw, HY + 5, far));
                for (int c : cold) {
                    BlockPos in = outsideMsr(c == 1 ? HeatingEquipmentBlock.STEAM_IN : HeatingEquipmentBlock.STEAM_IN_2);
                    run(true, in, new BlockPos(in.getX(), HY + 5, in.getZ()));
                }
            }
            BlockPos out = outsideMsr(hot == 1 ? HeatingEquipmentBlock.STEAM_OUT : HeatingEquipmentBlock.STEAM_OUT_2);
            int lo = out.getX(), hi = out.getX();
            for (var m : lps) {
                var e = outside(m, AssemblyPort.STEAM_INLET);
                run(true, e, new BlockPos(e.getX(), e.getY(), zB), new BlockPos(e.getX(), HY + 8, zB));
                lo = Math.min(lo, e.getX());
                hi = Math.max(hi, e.getX());
            }
            run(true, new BlockPos(lo, HY + 8, zB), new BlockPos(hi + 1, HY + 8, zB));
            run(true, out, new BlockPos(out.getX(), HY + 8, out.getZ()), new BlockPos(out.getX(), HY + 8, zB));
        }

        /** What the three LPs together pass, kg/s. */
        double lpFlow() {
            double sum = 0;
            for (var m : lps) sum += m.flowKgPerS;
            return sum;
        }

        /** A pipe run through the corners given, each leg along one axis: water pipe, or steam line. */
        void run(boolean steam, BlockPos... corners) {
            for (int i = 1; i < corners.length; i++) {
                if (steam) PowerModuleRuntimeCheck.pipe(l, corners[i - 1], corners[i]);
                else waterPipe(l, corners[i - 1], corners[i]);
            }
            // a corner block placed before its neighbours has to look again
            for (BlockPos c : corners) {
                var block = steam ? BwrBlocks.PRESSURISED_TUBE.get() : null;
                if (steam) l.setBlock(c, block.stateWithConnections(l, c), 3); else l.setBlock(c, BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get().stateWithConnections(l, c), 3);
            }
        }

        HeatingEquipmentBlock.PortSpot spot(dev.bwr.mod.heating.HeatingEquipmentBlockEntity be, String role) {
            return ((HeatingEquipmentBlock) be.getBlockState().getBlock()).spot(be.getBlockPos(), be.getBlockState(), role);
        }

        /** Each heater's DRAIN_OUT piped to the DRAIN_IN of the next colder one, in the gap between the two. */
        void pipeCascade() {
            for (int i = heaters.size() - 1; i >= 1; i--) {
                var out = spot(heaters.get(i), HeatingEquipmentBlock.DRAIN_OUT);
                var in = spot(heaters.get(i - 1), HeatingEquipmentBlock.DRAIN_IN);
                BlockPos a = out.pos().relative(out.face()), b = in.pos().relative(in.face());
                run(true, a, new BlockPos(a.getX(), a.getY(), b.getZ()), b);
            }
        }

        /**
         * A steam control valve in the cascade line from heater {@code i} down to heater {@code i - 1} (after {@link #pipeCascade}): it takes the place
         * of the first pipe block of a straight leg, facing along the leg. New valves are closed.
         */
        dev.bwr.mod.steam.TurbineValveBlockEntity valveInCascadeLine(int i) {
            var out = spot(heaters.get(i), HeatingEquipmentBlock.DRAIN_OUT);
            var in = spot(heaters.get(i - 1), HeatingEquipmentBlock.DRAIN_IN);
            BlockPos a = out.pos().relative(out.face()), b = in.pos().relative(in.face());
            BlockPos[] corners = {a, new BlockPos(a.getX(), a.getY(), b.getZ()), b};
            for (int leg = 1; leg < corners.length; leg++) {
                BlockPos from = corners[leg - 1], to = corners[leg];
                int len = from.distManhattan(to);
                if (len < 2) continue;
                Direction dir = Direction.getNearest(to.getX() - from.getX(), to.getY() - from.getY(), to.getZ() - from.getZ());
                BlockPos at = from.relative(dir);
                l.setBlock(at, BwrBlocks.TURBINE_CONTROL_VALVE.get().defaultBlockState().setValue(dev.bwr.mod.steam.TurbineValveBlock.FACING, dir), 3);
                return (dev.bwr.mod.steam.TurbineValveBlockEntity) l.getBlockEntity(at);
            }
            throw new IllegalStateException("no straight leg for a valve in the line from " + a + " to " + b);
        }

        /** The coldest heater's DRAIN_OUT piped down and across to the north side of the first condenser's shell, onto a plain shell cell: returns that cell. */
        BlockPos pipeLastDrainToCondenserShell() {
            var c = condensers.get(0);
            var layout = c.layout();
            var facing = c.getBlockState().getValue(dev.bwr.mod.condenser.CondenserBlock.FACING);
            var cell = layout.cells.stream().filter(x -> x.local().equals(new BlockPos(5, 2, 8))).findFirst().orElseThrow();
            BlockPos shell = layout.world(c.getBlockPos(), facing, cell);
            BlockPos end = shell.north();
            var out = spot(heaters.get(0), HeatingEquipmentBlock.DRAIN_OUT);
            BlockPos a = out.pos().relative(out.face());
            // The last leg comes straight at the shell: a drain inlet is where a pipe ends on the shell, not where one passes it.
            run(true, a, new BlockPos(a.getX(), end.getY(), a.getZ()), new BlockPos(a.getX(), end.getY(), end.getZ() - 2), new BlockPos(end.getX(), end.getY(), end.getZ() - 2), end);
            return shell;
        }

        /** The MSR's separator outlet and reheater outlet, joined in one steam line, to the hottest heater's DRAIN_IN. */
        void pipeMsrDrainsToTopHeater() {
            var top = heaters.get(heaters.size() - 1);
            var sep = spot(msr, HeatingEquipmentBlock.SEPARATOR_DRAIN);
            var in = spot(top, HeatingEquipmentBlock.DRAIN_IN);
            BlockPos a = sep.pos().relative(sep.face()), b = in.pos().relative(in.face());
            run(true, a, new BlockPos(a.getX(), HY - 2, a.getZ()), new BlockPos(b.getX(), HY - 2, a.getZ()), new BlockPos(b.getX(), HY - 2, b.getZ()), b);
            var outlet = spot(msr, HeatingEquipmentBlock.REHEATER_DRAIN);
            BlockPos r = outlet.pos().relative(outlet.face());
            run(true, r, new BlockPos(r.getX(), HY - 2, r.getZ()), new BlockPos(a.getX(), HY - 2, a.getZ()));
        }

        ReactorEccsBus bus() {
            return EccsNetwork.busFor(l, reactor.getBlockPos());
        }

        void tick(int n) {
            for (int i = 0; i < n; i++) {
                ((ServerLevelData) l.getLevelData()).setGameTime(++t);
                edit(hp, tag -> {
                    var steam = new CompoundTag();
                    steam.putDouble("Mass", steamPerTick);
                    steam.putDouble("Enthalpy", 2770);
                    steam.putDouble("Pressure", 1015);
                    tag.put("Inlet", steam);
                });
                for (var c : condensers) c.plant().steam.take(c.plant().steam.mass());
                if (reactor != null) bus().reportFeedwater(pump, t, feedwaterKgPerS, 32.0, 0, false);
                for (var h : heaters) h.serverTick(l, h.getBlockPos(), h.getBlockState());
                if (msr != null) msr.serverTick(l, msr.getBlockPos(), msr.getBlockState());
                long probe = dev.bwr.mod.TickProbe.ENABLED ? System.nanoTime() : 0L;
                long probeBytes = dev.bwr.mod.TickProbe.ENABLED ? threadBytes() : 0L;
                PowerTrain.tick(gen);
                if (dev.bwr.mod.TickProbe.ENABLED) { perfNanos += System.nanoTime() - probe; perfBytes += threadBytes() - probeBytes; perfTicks++; }
                gen.energy.extractEnergy(Integer.MAX_VALUE, false);
                if (reactor != null) bus().applyTo(core, t);
            }
        }

        /** Under -PbwrTickProbe only: what PowerTrain.tick cost per tick over this plant's ticks (the plant ticks itself, outside the server tick). */
        private long perfNanos, perfBytes, perfTicks;
        private static long threadBytes() {
            return ((com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean()).getThreadAllocatedBytes(Thread.currentThread().getId());
        }
        void perfReport(String what) {
            if (dev.bwr.mod.TickProbe.ENABLED && perfTicks > 0) {
                System.out.printf(java.util.Locale.ROOT, "PERF FWHEAT %s n=%d modules=%d: PowerTrain.tick %.1f us %.1f KB per tick%n",
                        what, perfTicks, 5, perfNanos / perfTicks / 1000.0, perfBytes / (double) perfTicks / 1024.0);
            }
        }

        /** The steam work on the shaft, MW. */
        double work() { return gen.trainMW; }

        double feedwaterC() { return bus().getTotalFeedwaterTemperatureC(); }

        void finish() {
            GameplayConfig.overrideFeedwaterHeatingModel(null);
            ((ServerLevelData) l.getLevelData()).setGameTime(startTime);
            if (reactor != null) { EccsNetwork.withdraw(l, reactor.getBlockPos(), pump); for (var h : heaters) EccsNetwork.withdraw(l, reactor.getBlockPos(), h.getBlockPos()); }
            for (int cx = 6; cx <= 12; cx++) for (int cz = 3; cz <= 9; cz++) l.setChunkForced(cx, cz, false);
        }
    }

    @FunctionalInterface
    private interface Body { void run(GameTestHelper h) throws Exception; }

    private static void guarded(GameTestHelper h, Plant[] holder, Body body) {
        try {
            body.run(h);
            h.succeed();
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (holder[0] != null) holder[0].finish();
        }
    }

    // --------------------------------------------------------------------------------------------------------------------------------------

    /** SIMPLIFIED (the old rules): with no heater and no MSR the bus gives the same temperature as today's interpolation, the turbine does exactly the arithmetic it did, and nothing is requested of it. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_none", timeoutTicks = 600)
    public static void aPlantWithNoHeatersOrMsrBehavesAsBefore(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            mode = GameplayConfig.FeedwaterHeatingModel.SIMPLIFIED;
            GameplayConfig.overrideFeedwaterHeatingModel(mode);
            var bus = new ReactorEccsBus();
            var core = new ReactorCore(new CoreConfig());
            BlockPos pump = new BlockPos(5, 5, 5);
            long now = 100;
            for (double fraction : new double[] {0.0, 0.1, 0.4, 0.75, 1.0, 1.3}) {
                double flow = fraction * FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
                bus.reportFeedwater(pump, now, flow, 32.0, 0, false);
                bus.applyTo(core, now);
                double expected = FeedwaterHeating.finalTemperatureC(32.0, flow / FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S);
                h.assertTrue(bus.getTotalFeedwaterTemperatureC() == expected, "feedwater temperature with no heater moved at " + fraction + ": " + bus.getTotalFeedwaterTemperatureC() + " vs " + expected);
                h.assertTrue(!bus.realHeating() && bus.heaterCount() == 0, "the real heater string is on with no heater");
                now++;
            }
            bus.reportFeedwater(pump, now, FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S, 32.0, 0, false);
            bus.applyTo(core, now);
            h.assertTrue(bus.getTotalFeedwaterTemperatureC() == PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C, "rated flow must still give rated feedwater temperature");

            p[0] = new Plant(h.getLevel(), false);
            p[0].tick(120);
            p[0].perfReport("no heaters");
            double expectedMw = STEAM_PER_TICK * 850.0 * 20 / 1000;
            h.assertTrue(Math.abs(p[0].work() - expectedMw) < 0.005 * expectedMw, "turbine work with no heaters is not the old arithmetic: " + p[0].work() + " vs " + expectedMw);
            h.assertTrue(p[0].hp.extractionRequests() == 0, "something asked the HP turbine for extraction steam");
            h.assertTrue(PowerSteamNetwork.msr(p[0].lp) == null, "an MSR was found in a plant with none");
            h.assertTrue(p[0].lp.inletMoisturePercent < 0.01, "the LP steam is wet in a plant with no MSR: " + p[0].lp.inletMoisturePercent);
        });
        mode = GameplayConfig.FeedwaterHeatingModel.REALISTIC;
        GameplayConfig.overrideFeedwaterHeatingModel(null);
    }

    /** The option defaults to WORLD, and a world's own setting is decided by its age on first load, kept, and never flips by itself. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_config", timeoutTicks = 200)
    public static void aWorldGetsItsFeedwaterModelFromItsAgeOnFirstLoad(GameTestHelper h) {
        try {
            h.assertTrue(GameplayConfig.FEEDWATER_HEATING_MODEL.getDefault() == GameplayConfig.FeedwaterHeatingModel.WORLD, "the option does not default to the world's own setting");
            GameplayConfig.overrideFeedwaterHeatingModel(GameplayConfig.FeedwaterHeatingModel.REALISTIC);
            h.assertTrue(GameplayConfig.realisticFeedwaterHeating(), "REALISTIC override ignored");
            GameplayConfig.overrideFeedwaterHeatingModel(GameplayConfig.FeedwaterHeatingModel.SIMPLIFIED);
            h.assertTrue(!GameplayConfig.realisticFeedwaterHeating(), "SIMPLIFIED override ignored");
            GameplayConfig.overrideFeedwaterHeatingModel(null);
            h.assertTrue(FeedwaterWorldSetting.initialChoice(0) && !FeedwaterWorldSetting.initialChoice(1) && !FeedwaterWorldSetting.initialChoice(24000), "a level with no ticks played is new, any other is old");
            var access = h.getLevel().registryAccess();
            var fixer = net.minecraft.util.datafix.DataFixers.getDataFixer();
            java.nio.file.Path newWorld = java.nio.file.Files.createTempDirectory("bwr-new-world"), oldWorld = java.nio.file.Files.createTempDirectory("bwr-old-world");
            // a new world: no entry, no ticks: REALISTIC, kept; a hundred days later (same storage) it is still REALISTIC
            var s1 = new net.minecraft.world.level.storage.DimensionDataStorage(newWorld.toFile(), fixer, access);
            h.assertTrue(FeedwaterWorldSetting.decide(s1, 0), "a new world did not start REALISTIC");
            h.assertTrue(FeedwaterWorldSetting.decide(s1, 2_400_000), "a new world flipped when it was loaded again");
            // an old world: no entry, ticks played: SIMPLIFIED, kept; seen again with a game time of zero it is still SIMPLIFIED
            var s2 = new net.minecraft.world.level.storage.DimensionDataStorage(oldWorld.toFile(), fixer, access);
            h.assertTrue(!FeedwaterWorldSetting.decide(s2, 72_000), "an existing world did not start SIMPLIFIED");
            h.assertTrue(!FeedwaterWorldSetting.decide(s2, 0), "an existing world flipped when it was loaded again");
            // and the entry survives the save format
            h.assertTrue(FeedwaterWorldSetting.throughTag(true, access) && !FeedwaterWorldSetting.throughTag(false, access), "the saved flag did not round-trip");
            h.succeed();
        } catch (java.io.IOException e) {
            throw new RuntimeException(e);
        } finally {
            GameplayConfig.overrideFeedwaterHeatingModel(null);
        }
    }

    /** REALISTIC with no heater: the feedwater arrives at the condensate temperature at every flow, and a reactor fed that water cannot be held at rated power (unprotected excursion). */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_cold", timeoutTicks = 600)
    public static void aPlantWithNoHeatersHasColdFeedwaterAndCannotHoldRatedPower(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            GameplayConfig.overrideFeedwaterHeatingModel(GameplayConfig.FeedwaterHeatingModel.REALISTIC);
            var bus = new ReactorEccsBus();
            var core = new ReactorCore(new CoreConfig());
            BlockPos pump = new BlockPos(5, 5, 5);
            long now = 100;
            for (double fraction : new double[] {0.1, 0.5, 1.0, 1.3}) {
                bus.reportFeedwater(pump, now, fraction * FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S, 32.0, 0, false);
                bus.applyTo(core, now);
                h.assertTrue(bus.getTotalFeedwaterTemperatureC() == 32.0 && !bus.realHeating(), "feedwater with no heater is not at the condensate temperature at " + fraction + ": " + bus.getTotalFeedwaterTemperatureC());
                now++;
            }
            h.assertTrue(core.getFeedwaterTemperatureC() == 32.0, "the core was not given the cold water: " + core.getFeedwaterTemperatureC());
            ReactorCore rated = TransientHarness.ratedCore();
            var operator = new TransientHarness.PlantOperator(rated);
            TransientHarness.runSeconds(rated, operator, 20.0, null);
            TransientHarness.runSeconds(rated, operator, 60.0, () -> rated.setFeedwaterTemperatureC(32.0));
            double power = rated.getTotalPowerFractionOfRated();
            note("no heaters, REALISTIC: feedwater 32 C; 183 K of lost heating drives the unprotected core (nothing scrams in the fixture) to an overpower: power after 60 s %.2f of rated (steam %.0f kg/s, %.0f psig held by the fixture's sink)", power, rated.getSteamGenerationKgPerS(), rated.getPressurePsig());
            h.assertTrue(Math.abs(power - 1.0) > 0.2, "cold feedwater at rated flow left the unprotected core at rated power: " + power);
        });
    }

    /** REALISTIC with no MSR the LP gets the HP exhaust wet and makes less; with an MSR in service the plant gains it back. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_wet", timeoutTicks = 1200)
    public static void withoutAnMsrTheLpSteamIsWetAndAnMsrIsANetGain(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            mode = GameplayConfig.FeedwaterHeatingModel.SIMPLIFIED;
            var dry = new Plant(h.getLevel(), false);
            dry.tick(150);
            double dryMw = dry.work();
            dry.finish();
            mode = GameplayConfig.FeedwaterHeatingModel.REALISTIC;
            var wet = p[0] = new Plant(h.getLevel(), false);
            wet.tick(150);
            double wetMw = wet.work(), wetPercent = wet.lp.inletMoisturePercent;
            h.assertTrue(PowerSteamNetwork.msr(wet.lp) == null, "an MSR in a plant with none");
            h.assertTrue(wetPercent > 8 && wetPercent < 18, "no MSR: the LP steam should be about 13 % wet: " + wetPercent);
            h.assertTrue(wetMw < dryMw * 0.97, "wet LP steam did not cost output: dry model " + dryMw + " MW, no MSR " + wetMw + " MW");
            wet.addMsr();
            wet.tick(150);
            double msrMw = wet.work();
            note("LP steam: SIMPLIFIED %.1f MW dry; REALISTIC no MSR %.1f MW (%.1f %% wet, %.1f %% less); with the MSR %.1f MW (+%.1f %%)", dryMw, wetMw, wetPercent, 100 * (1 - wetMw / dryMw), msrMw, 100 * (msrMw / wetMw - 1));
            h.assertTrue(wet.lp.inletMoisturePercent < 1.0, "the MSR left the LP steam wet: " + wet.lp.inletMoisturePercent);
            h.assertTrue(msrMw > wetMw * 1.03, "the MSR was not a gain: " + wetMw + " -> " + msrMw);
        });
    }

    /** A full string: out of service it passes the water and takes no steam; in service the feedwater is rated and the generator loses what the extraction no longer does. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_string", timeoutTicks = 1200)
    public static void aHeaterStringRaisesFeedwaterTemperatureAndCostsTheGeneratorTheExtraction(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP", "LP", "HP", "HP");
            plant.steamPerTick = 97.0; // rated flow: the shell pressures are the design ones
            for (var heater : plant.heaters) heater.setInService(false);
            plant.tick(150);
            double isolatedC = plant.feedwaterC(), isolatedMw = plant.work();
            h.assertTrue(plant.bus().realHeating() && plant.bus().heaterCount() == 5, "the five heaters are not on the bus: " + plant.bus().heaterCount()
                    + " problems " + plant.heaters.stream().map(FeedwaterHeaterBlockEntity::problem).toList());
            h.assertTrue(Math.abs(isolatedC - 32.0) < 1.0, "isolated heaters changed the water: " + isolatedC);
            h.assertTrue(plant.hp.extractionRequests() == 0, "an isolated heater still asked for steam");
            for (var heater : plant.heaters) heater.setInService(true);
            plant.tick(250);
            double c = plant.feedwaterC(), mw = plant.work();
            h.assertTrue(Math.abs(c - PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C) < 4.0,
                    "a full string at rated flow did not give rated feedwater: " + c + " (heaters " + plant.heaters.stream().map(x -> x.inletC() + ">" + x.outletC() + " sup " + x.steamSupply() + " " + x.problem()).toList() + ")");
            double loss = 1 - mw / isolatedMw;
            note("string: feedwater %.2f C (isolated %.2f), work %.1f MW vs %.1f MW isolated (loss %.1f %%), extraction %s kg/s", c, isolatedC, mw, isolatedMw, 100 * loss,
                    plant.heaters.stream().map(x -> String.format("%.0f", x.extractionKgPerS())).toList());
            h.assertTrue(loss > 0.15 && loss < 0.205, "extraction should cost the generator a good part of its work: isolated " + isolatedMw + " MW, in service " + mw + " MW (" + loss + ")");
            double extracted = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum();
            h.assertTrue(extracted > 0.15 * 97.0 * 20 && extracted < 0.40 * 97.0 * 20, "string extraction " + extracted + " kg/s");
            for (var heater : plant.heaters) {
                h.assertTrue(heater.steamSupply() > 0.9, "a heater is starved of steam: " + heater.steamSupply() + " " + heater.problem());
                h.assertTrue(heater.ttdC() > 1.5 && heater.ttdC() < 4.5, "terminal temperature difference " + heater.ttdC());
            }
        });
    }

    /** The top HP heater taken out of service: feedwater is colder by about a stage, and a reactor given that water runs hotter. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_loss", timeoutTicks = 2400)
    public static void aHeaterOutOfServiceLowersFeedwaterTemperatureAndRaisesReactorPower(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP", "LP", "HP", "HP");
            plant.steamPerTick = 97.0;
            plant.tick(250);
            plant.perfReport("5 heaters");
            double full = plant.feedwaterC();
            var top = plant.heaters.get(4);
            top.setInService(false);
            plant.tick(60);
            double lost = plant.feedwaterC();
            note("loss of heating: feedwater %.2f -> %.2f C", full, lost);
            h.assertTrue(full - lost > 25 && full - lost < 45, "losing the top heater should cost about one stage of rise: " + full + " -> " + lost);
            h.assertTrue(top.extractionKgPerS() == 0 && top.problem().equals("out_of_service"), "an out-of-service heater drew steam or hid why: " + top.extractionKgPerS() + " " + top.problem());
            double[] power = new double[2];
            for (int run = 0; run < 2; run++) {
                ReactorCore core = TransientHarness.ratedCore();
                var operator = new TransientHarness.PlantOperator(core);
                TransientHarness.runSeconds(core, operator, 20.0, null);
                double temperature = run == 0 ? full : lost;
                TransientHarness.runSeconds(core, operator, 90.0, () -> core.setFeedwaterTemperatureC(temperature));
                power[run] = core.getTotalPowerFractionOfRated();
            }
            note("reactor power %.4f -> %.4f of rated", power[0], power[1]);
            h.assertTrue(power[1] > power[0] + 0.05, "colder feedwater did not raise reactor power: " + power[0] + " -> " + power[1]);
            // And the plant itself is told: the bus hands the colder water to a pump-fed core.
            plant.bus().applyTo(plant.core, plant.t);
            h.assertTrue(Math.abs(plant.core.getFeedwaterTemperatureC() - lost) < 1e-9, "the core was not given the string's temperature: " + plant.core.getFeedwaterTemperatureC());
        });
    }

    /** An MSR in service dries and reheats the HP exhaust; out of service the LP gets it wet and does less work. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_msr", timeoutTicks = 1200)
    public static void anMsrImprovesLpTurbineOutputOverWetSteam(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), false);
            plant.addMsr();
            plant.msr.setInService(false);
            plant.tick(150);
            double wetMw = plant.work(), wetPercent = plant.lp.inletMoisturePercent;
            h.assertTrue(PowerSteamNetwork.msr(plant.lp) == plant.msr, "the LP did not find the MSR on its header");
            h.assertTrue(wetPercent > 8 && wetPercent < 18, "HP exhaust should reach the LP about 13 % wet with the MSR out: " + wetPercent);
            plant.msr.setInService(true);
            plant.tick(150);
            double dryMw = plant.work(), dryPercent = plant.lp.inletMoisturePercent;
            h.assertTrue(dryPercent < 1.0, "the MSR left the LP steam wet: " + dryPercent);
            note("MSR: LP steam %.1f %% wet -> %.2f %%, train %.1f MW -> %.1f MW, water removed %.0f kg/s, reheat steam %.1f kg/s", wetPercent, dryPercent, wetMw, dryMw, plant.msr.separatedKgPerS(), plant.msr.reheatSteamKgPerS());
            h.assertTrue(dryMw > wetMw * 1.03 && dryMw < wetMw * 1.12, "the MSR did not raise the turbine output: wet " + wetMw + " MW, dried " + dryMw + " MW");
            h.assertTrue(plant.msr.separatedKgPerS() > 100 && plant.msr.reheatSteamKgPerS() > 20, "MSR flows: water " + plant.msr.separatedKgPerS() + " reheat steam " + plant.msr.reheatSteamKgPerS());
            h.assertTrue(plant.msr.outletQuality() > 0.995 && plant.msr.outletC() > plant.msr.inletC(), "the MSR did not leave the steam dry and superheated: " + plant.msr.outletQuality() + " " + plant.msr.inletC() + "->" + plant.msr.outletC());
        });
    }

    /**
     * A feed pump turbine on a branch teed off the hot reheat line (the header that runs from the MSR to the LP turbines): it runs on that
     * steam alone, the LP turbines get what is left (their steam drops by what it takes, no more and no less), the train's work drops, and
     * a valve shut in the branch gives the steam back (TURBINE-DRIVEN-PUMPS.md, Steam sources).
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_rft", timeoutTicks = 1200)
    public static void aFeedPumpTurbineOnATeeFromTheMsrOutletRunsOnReheatSteamAndTheLpTurbinesGetWhatIsLeft(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), false);
            var l = plant.l;
            plant.addMsr();
            // The feed pump turbine south of the train; its low-pressure inlet (north side) piped up and over to a tee on the header.
            var tfp = (dev.bwr.mod.eccs.ModernPumpAssemblyBlock) BwrBlocks.TURBINE_FEED_PUMP.get();
            BlockPos root = new BlockPos(150, HY, HZ + 10);
            var ts = tfp.placementState();
            l.setBlock(root, ts, 2);
            tfp.setPlacedBy(l, root, ts, null, new ItemStack(tfp));
            h.assertTrue(tfp.complete(l, root, ts), "the feed pump turbine did not assemble");
            var rft = (dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity) l.getBlockEntity(root);
            BlockPos in = tfp.portPosition(root, ts, AssemblyPort.STEAM_INLET_LP).relative(tfp.portFace(ts, AssemblyPort.STEAM_INLET_LP));
            int over = HY + 9, hz = HZ - 6;
            h.assertTrue(l.getBlockState(new BlockPos(in.getX(), HY + 5, hz)).is(BwrBlocks.PRESSURISED_TUBE.get()), "fixture: the header does not run under the tee");
            plant.run(true, in, new BlockPos(in.getX(), over, in.getZ()), new BlockPos(in.getX(), over, hz), new BlockPos(in.getX(), HY + 6, hz));
            BlockPos ex = tfp.portPosition(root, ts, AssemblyPort.STEAM_EXHAUST).relative(tfp.portFace(ts, AssemblyPort.STEAM_EXHAUST));
            plant.run(true, ex, ex.south(2));
            l.setBlock(ex.south(3), BwrBlocks.TURBINE_STEAM_OUTLET.get().defaultBlockState(), 3);
            var outlet = (dev.bwr.mod.steam.TurbineSteamOutletBlockEntity) l.getBlockEntity(ex.south(3));
            outlet.setCommandedFlowKgPerS(500);
            rft.setComputerControlled(true);
            // {mean steam toward the LP turbines (what they take, and the water the separator took out of it), mean RFT low-pressure steam, kg/s; train MW}
            java.util.function.IntFunction<double[]> measure = n -> {
                double lpSum = 0, rftSum = 0;
                for (int i = 0; i < n; i++) {
                    plant.tick(1);
                    outlet.drainMilliBuckets(Long.MAX_VALUE, false);
                    dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity.serverTick(l, root, ts, rft);
                    for (var m : plant.lps) lpSum += m.flowKgPerS;
                    lpSum += plant.msr.separatedKgPerS();
                    rftSum += rft.getLpSteamKgPerS();
                }
                return new double[] {lpSum / n, rftSum / n, plant.work()};
            };
            measure.apply(300);
            double[] before = measure.apply(200);
            h.assertTrue(rft.isLpSteamPiped() && !rft.isHpSteamPiped(), "the branch reaches the HP exhaust through the header (hot reheat line) and no main steam: " + rft.statusLines());
            h.assertTrue(before[1] == 0 && plant.hp.extractionRequests() == 0, "a stopped feed pump turbine takes no steam and asks for none");
            rft.setRunning(true);
            measure.apply(400);
            double[] with = measure.apply(200);
            double took = with[1], drop = before[0] - with[0];
            note("RFT on the hot reheat tee: takes %.2f kg/s at %.0f psia, speed %.0f %%; steam to the LP turbines %.2f -> %.2f kg/s (drop %.2f); train %.1f -> %.1f MW",
                    took, rft.getLpSteamPsia(), 100 * rft.pump().getSpeedFraction(), before[0], with[0], drop, before[2], with[2]);
            h.assertTrue(took > 0.5 && rft.getHpSteamKgPerS() == 0 && rft.pump().getSpeedFraction() > 0.3, "the turbine runs on reheat steam alone: " + took + " kg/s, speed " + rft.pump().getSpeedFraction());
            double load = plant.hp.flowKgPerS / FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
            h.assertTrue(load > 0.8 && load < 0.9 && Math.abs(rft.getLpSteamPsia() - plant.hp.outletPsia * load) < 1e-6 && rft.getLpSteamPsia() < 0.9 * plant.hp.outletPsia,
                    "at the hot reheat line's pressure, the HP exhaust pressure in proportion to turbine load (85 % here): " + rft.getLpSteamPsia() + " of " + plant.hp.outletPsia);
            h.assertTrue(Math.abs(drop - took) < 0.05 * took + 0.02, "the LP turbines' steam drops by what the feed pump turbine takes: " + drop + " against " + took);
            h.assertTrue(with[2] < before[2], "and the train's work with it: " + before[2] + " -> " + with[2]);
            // A valve in the branch is the player's: shut (a new valve is), the branch gives nothing and the LP turbines have their steam back.
            BlockPos at = new BlockPos(in.getX(), over, hz + 4);
            l.setBlock(at, BwrBlocks.TURBINE_CONTROL_VALVE.get().defaultBlockState().setValue(dev.bwr.mod.steam.TurbineValveBlock.FACING, Direction.NORTH), 3);
            measure.apply(400);
            double[] shut = measure.apply(200);
            h.assertTrue(shut[1] == 0 && rft.isRunning(), "a shut valve in the branch: no steam, and the run command is where the player left it: " + shut[1]);
            h.assertTrue(Math.abs(shut[0] - before[0]) < 0.02, "the LP turbines have their steam back: " + shut[0] + " against " + before[0]);
            l.removeBlock(root, false);
        });
    }

    /** Two LP heaters: the upper one's drain cascades down to the lower one, and the lower one sends it on. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_drain", timeoutTicks = 1200)
    public static void heaterDrainsCascadeToTheNextLowerHeater(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP");
            plant.steamPerTick = 97.0;
            plant.tick(250);
            var lower = plant.heaters.get(0);
            var upper = plant.heaters.get(1);
            var result = plant.bus().heaterResult(lower.getBlockPos());
            var resultUpper = plant.bus().heaterResult(upper.getBlockPos());
            h.assertTrue(result != null && resultUpper != null, "both heaters should have a stage: " + plant.heaters.stream().map(FeedwaterHeaterBlockEntity::problem).toList());
            h.assertTrue(resultUpper.drainInKgPerS() == 0 && !resultUpper.drainToCondenser(), "the upper heater should cascade, bringing nothing in");
            h.assertTrue(result.drainInKgPerS() > 10 && result.drainInKgPerS() == resultUpper.drainOutKgPerS(), "the lower heater's drain in is not the upper's drain out: " + result.drainInKgPerS() + " vs " + resultUpper.drainOutKgPerS());
            h.assertTrue(plant.bus().lowerHeaterOf(upper.getBlockPos()) != null && plant.bus().lowerHeaterOf(upper.getBlockPos()).equals(lower.getBlockPos()), "the string does not send the upper drain to the lower heater");
            // The water really moved: the upper heater lost none (it cascaded) and the lower one's drain flow is its own steam plus the cascade.
            h.assertTrue(upper.lostDrainKg() == 0, "the upper heater lost drain water instead of cascading it: " + upper.lostDrainKg());
            h.assertTrue(lower.drainKgPerS() > upper.drainKgPerS() * 1.5, "the lower heater did not pass on the cascade: " + lower.drainKgPerS() + " vs " + upper.drainKgPerS());
            h.assertTrue(lower.lostDrainKg() > 0 && !lower.drainConnected(), "the terminal drain (no condenser piped) should read as lost, not vanish silently");
            note("drains: upper %.0f kg/s out, lower %.0f kg/s in %.0f out, lower lost %.2f kg", upper.drainKgPerS(), lower.drainKgPerS(), result.drainInKgPerS(), lower.lostDrainKg());
            double granted = plant.heaters.stream().mapToDouble(x -> x.extractionKgPerS()).sum();
            h.assertTrue(lower.drainKgPerS() > 0.6 * granted, "the drain out of the string should carry the extraction steam: " + lower.drainKgPerS() + " vs " + granted);
        });
    }

    /**
     * The whole cascade, piped: MSR to HP heater 1, then HP 2, LP 3, LP 2, LP 1, and from there into a drain inlet on the condenser shell.
     * No water is lost on the way, the drain is colder at each step, and the string draws less extraction steam than it did before the
     * MSR's drains were piped into it.
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_cascade", timeoutTicks = 2400)
    public static void theMsrDrainsCascadeThroughTheHeatersToTheCondenserAndSaveExtraction(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP", "LP", "HP", "HP");
            plant.steamPerTick = 97.0;
            plant.addMsr(16);
            plant.pipeCascade();
            BlockPos shell = plant.pipeLastDrainToCondenserShell();
            var l = plant.l;
            var condenser = plant.condensers.get(0);
            // The steam line ended on the shell made that face a cascade inlet, and joined it.
            h.assertTrue(dev.bwr.mod.condenser.CondenserBlock.drainInlet(l.getBlockState(shell), Direction.NORTH), "a steam line ended on the shell did not make a cascade inlet");
            h.assertTrue(l.getBlockState(shell.north()).getValue(net.minecraft.world.level.block.PipeBlock.SOUTH), "the pipe did not join the drain inlet");
            h.assertTrue(l.getBlockState(shell).getValue(dev.bwr.mod.condenser.CondenserBlock.PORT) == dev.bwr.mod.condenser.CondenserBlock.Port.NONE, "the test's shell cell is a modelled port");
            h.assertTrue(condenser.drainInletCount() >= 1 && condenser.ready(), "the condenser does not count its drain inlet, or stopped being whole: " + condenser.drainInletCount());
            h.assertTrue(l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.FluidHandler.BLOCK, shell, Direction.NORTH) == null, "a cascade inlet is a fluid handler");
            // A pipe that passes the shell, or turns beside it, is not a drain line: only one that ends on it, coming straight at the face.
            BlockPos passing = shell.north(2).east(), beside = shell.north().east();
            h.assertTrue(l.getBlockState(passing).is(Blocks.AIR) && l.getBlockState(beside).is(Blocks.AIR), "the test's spare cells are taken");
            l.setBlock(beside, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(l, beside), 3);
            h.assertTrue(!dev.bwr.mod.condenser.CondenserBlock.drainInlet(l.getBlockState(shell), Direction.NORTH) && !l.getBlockState(shell.north()).getValue(net.minecraft.world.level.block.PipeBlock.SOUTH),
                    "a pipe teed off beside the shell still counts as a drain inlet");
            l.setBlock(beside, Blocks.AIR.defaultBlockState(), 3);
            h.assertTrue(dev.bwr.mod.condenser.CondenserBlock.drainInlet(l.getBlockState(shell), Direction.NORTH) && l.getBlockState(shell.north()).getValue(net.minecraft.world.level.block.PipeBlock.SOUTH),
                    "the drain inlet did not come back when the tee was taken away");

            // Before: the heaters cascade to the condenser; the MSR is in service but its drains are piped nowhere.
            plant.tick(300);
            double beforeC = plant.feedwaterC(), beforeMw = plant.work();
            double before = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum();
            h.assertTrue(plant.bus().heaterCount() == 5 && PowerSteamNetwork.msr(plant.lp) == plant.msr, "the plant is not whole: heaters " + plant.bus().heaterCount()
                    + " " + plant.heaters.stream().map(FeedwaterHeaterBlockEntity::problem).toList());
            h.assertTrue(plant.msr.lostDrainKg() > 0 && !plant.msr.drainConnected() && !plant.msr.reheaterOutletConnected(), "an unpiped MSR should lose its drains and say so");
            for (int i = 0; i < 5; i++) {
                var heater = plant.heaters.get(i);
                h.assertTrue(heater.stage() == i && heater.lostDrainKg() == 0, "heater " + i + " has stage " + heater.stage() + " and lost " + heater.lostDrainKg() + " kg");
                h.assertTrue(heater.drainRoute().kind() == (i == 0 ? dev.bwr.mod.heating.HeatingPlumbing.DrainKind.CONDENSER_INLET : dev.bwr.mod.heating.HeatingPlumbing.DrainKind.HEATER),
                        "heater " + i + " drain route " + heater.drainRoute());
                if (i > 0) h.assertTrue(heater.drainRoute().target().equals(plant.heaters.get(i - 1).getBlockPos()), "heater " + i + " is not piped to the next colder one");
            }
            h.assertTrue(plant.heaters.get(4).outsideDrainKgPerS() == 0, "the top heater reports MSR water before any is piped to it");

            // After: separator drain and reheater outlet into HP heater 1.
            plant.pipeMsrDrainsToTopHeater();
            plant.tick(200);
            h.assertTrue(plant.msr.drainConnected() && plant.msr.drainRoute().target().equals(plant.heaters.get(4).getBlockPos()), "the separator drain did not find HP heater 1: " + plant.msr.drainRoute());
            h.assertTrue(plant.msr.reheaterOutletConnected() && plant.msr.reheaterRoute().target().equals(plant.heaters.get(4).getBlockPos()), "the reheater outlet did not find HP heater 1: " + plant.msr.reheaterRoute());
            double lostBefore = plant.msr.lostDrainKg() + plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::lostDrainKg).sum();
            double hotwell = condenser.plant().condensate(), fed = 0;
            int window = 200;
            for (int i = 0; i < window; i++) {
                plant.tick(1);
                fed += (plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum() + plant.msr.separatorDrainKgPerS() + plant.msr.reheaterOutletKgPerS()) / 20;
            }
            double lost = plant.msr.lostDrainKg() + plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::lostDrainKg).sum() - lostBefore;
            double arrived = condenser.plant().condensate() - hotwell;
            double afterC = plant.feedwaterC(), afterMw = plant.work();
            double after = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum();
            var top = plant.heaters.get(4);
            note("cascade: MSR separator outlet %.0f kg/s at %.0f kJ/kg, reheater outlet %.1f kg/s at %.0f kJ/kg (heating steam at %.0f psia) into HP heater 1; cascade in there %.0f kg/s at %.0f kJ/kg",
                    plant.msr.separatorDrainKgPerS(), plant.msr.separatorKJPerKg(), plant.msr.reheaterOutletKgPerS(), plant.msr.reheaterOutletKJPerKg(), plant.msr.reheaterOutletPsia(),
                    top.drainInKgPerS(), top.drainInKJPerKg());
            note("cascade: out of each heater, hottest first: %s kg/s at %s kJ/kg (%s C); into the hotwell %.0f kg in %d ticks of %.0f kg sent (lost %.3f kg)",
                    plant.heaters.reversed().stream().map(x -> String.format("%.0f", x.drainKgPerS())).toList(),
                    plant.heaters.reversed().stream().map(x -> String.format("%.0f", x.drainOutKJPerKg())).toList(),
                    plant.heaters.reversed().stream().map(x -> String.format("%.1f", x.drainOutC())).toList(), arrived, window, fed, lost);
            note("cascade: extraction %s = %.0f kg/s with the MSR drains, %.0f kg/s without (saved %.0f kg/s, %.1f %%); train %.1f MW against %.1f MW; feedwater %.2f C against %.2f C",
                    plant.heaters.stream().map(x -> String.format("%.0f", x.extractionKgPerS())).toList(), after, before, before - after, 100 * (1 - after / before), afterMw, beforeMw, afterC, beforeC);
            note("cascade: %s", plant.msr.drainStatus().getString());
            for (var heater : plant.heaters.reversed()) note("cascade: %s", heater.drainStatus().getString());
            // No water lost: nothing counted as lost, and what the heaters condensed and the MSR sent is what the hotwell got.
            h.assertTrue(lost == 0, "drain water was lost with the whole cascade piped: " + lost + " kg");
            h.assertTrue(Math.abs(arrived - fed) < 0.01 * fed, "the hotwell did not get the water the cascade carried: " + arrived + " kg of " + fed + " kg");
            // Less extraction for the same feedwater.
            h.assertTrue(after < before - 20, "the MSR drains did not save extraction steam: " + before + " -> " + after + " kg/s");
            h.assertTrue(Math.abs(afterC - beforeC) < 0.5, "the drains changed the feedwater temperature: " + beforeC + " -> " + afterC);
            h.assertTrue(afterMw > beforeMw, "the steam saved did not reach the turbine: " + beforeMw + " -> " + afterMw + " MW");
            // The MSR's two streams: mass and enthalpy, each at the saturated-water enthalpy of the pressure it left at.
            double tubePsia = plant.msr.reheaterOutletPsia();
            h.assertTrue(plant.msr.separatorDrainKgPerS() > 100 && plant.msr.reheaterOutletKgPerS() > 20, "MSR outlets " + plant.msr.separatorDrainKgPerS() + " and " + plant.msr.reheaterOutletKgPerS() + " kg/s");
            h.assertTrue(tubePsia == MoistureSeparatorReheaterBlockEntity.EXTRACTION_TAP_PSIA, "the reheater outlet is not at the heating steam's pressure: " + tubePsia);
            h.assertTrue(plant.msr.reheaterOutletKJPerKg() == dev.bwr.core.thermal.Saturation.liquidEnthalpyKJPerKg(tubePsia), "reheater outlet enthalpy " + plant.msr.reheaterOutletKJPerKg());
            h.assertTrue(plant.msr.separatorKJPerKg() > 600 && plant.msr.separatorKJPerKg() < plant.msr.reheaterOutletKJPerKg(), "separator outlet enthalpy " + plant.msr.separatorKJPerKg());
            h.assertTrue(Math.abs(top.outsideDrainKgPerS() - plant.msr.separatorDrainKgPerS() - plant.msr.reheaterOutletKgPerS()) < 0.02 * top.outsideDrainKgPerS(),
                    "HP heater 1 is not receiving the MSR's two streams: " + top.outsideDrainKgPerS());
            // Hottest to coldest: less energy and more mass at each step.
            for (int i = 4; i >= 1; i--) {
                var hot = plant.heaters.get(i);
                var cold = plant.heaters.get(i - 1);
                h.assertTrue(hot.drainOutC() > cold.drainOutC() + 20, "the drain is not colder leaving heater " + (i - 1) + ": " + hot.drainOutC() + " -> " + cold.drainOutC());
                h.assertTrue(cold.drainKgPerS() > hot.drainKgPerS(), "the drain did not grow at heater " + (i - 1));
                h.assertTrue(Math.abs(cold.drainInKgPerS() - hot.drainKgPerS()) < 0.02 * hot.drainKgPerS(), "heater " + (i - 1) + " drain in " + cold.drainInKgPerS() + " is not the drain out above " + hot.drainKgPerS());
                h.assertTrue(Math.abs(cold.drainInKJPerKg() - hot.drainOutKJPerKg()) < 2.0, "heater " + (i - 1) + " cascade in enthalpy " + cold.drainInKJPerKg() + " vs " + hot.drainOutKJPerKg());
                h.assertTrue(hot.drainOutKJPerKg() > cold.drainOutKJPerKg() + 80, "the cascade did not give up energy at heater " + (i - 1));
            }
            h.assertTrue(plant.heaters.get(0).drainOutC() < 50, "the drain reaching the condenser is not cold: " + plant.heaters.get(0).drainOutC());
        });
    }

    /**
     * A steam valve in the HP heater 2 to LP heater 3 line (a66): closed, half open, open. The line passes the valve's opening of HP 2's drain and
     * the rest goes straight to the condenser the cascade ends at, so the heaters below get only what passes, nothing is lost (every kg the
     * heaters condensed and the MSR sent reaches the hotwell), and the heaters below draw more extraction steam the less heat comes down to them.
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_valve", timeoutTicks = 4800)
    public static void aSteamValveInTheCascadeLineThrottlesItAndTheRestGoesToTheCondenser(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP", "LP", "HP", "HP");
            plant.steamPerTick = 97.0;
            plant.addMsr(16);
            plant.pipeCascade();
            plant.pipeLastDrainToCondenserShell();
            plant.pipeMsrDrainsToTopHeater();
            var valve = plant.valveInCascadeLine(3);
            var condenser = plant.condensers.get(0);
            var hp2 = plant.heaters.get(3);
            var lp3 = plant.heaters.get(2);
            double previousExtraction = -1;
            for (double opening : new double[]{1.0, 0.5, 0.0}) {
                valve.setTarget(opening);
                valve.stroke(3);
                h.assertTrue(Math.abs(valve.position() - opening) < 1e-9, "the valve did not reach " + opening + ": " + valve.position());
                plant.tick(300);
                double lostBefore = plant.msr.lostDrainKg() + plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::lostDrainKg).sum();
                double bypassLostBefore = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::bypassLostKg).sum() + plant.msr.bypassLostKg();
                double hotwell = condenser.plant().condensate(), fed = 0, passed = 0, held = 0;
                int window = 200;
                for (int i = 0; i < window; i++) {
                    plant.tick(1);
                    fed += (plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum() + plant.msr.separatorDrainKgPerS() + plant.msr.reheaterOutletKgPerS()) / 20;
                    passed += hp2.passedKgPerS() / 20;
                    held += hp2.bypassKgPerS() / 20;
                }
                double lost = plant.msr.lostDrainKg() + plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::lostDrainKg).sum() - lostBefore;
                double bypassLost = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::bypassLostKg).sum() + plant.msr.bypassLostKg() - bypassLostBefore;
                double arrived = condenser.plant().condensate() - hotwell;
                double extraction = plant.heaters.stream().mapToDouble(FeedwaterHeaterBlockEntity::extractionKgPerS).sum();
                String what = "valve " + opening;
                note("valve: %s: HP 2 drain %.1f kg/s, passed %.1f, to the condenser %.1f; LP 3 in %.1f kg/s; extraction %.1f kg/s; hotwell got %.1f kg of %.1f kg sent, lost %.3f kg",
                        what, hp2.drainKgPerS(), hp2.passedKgPerS(), hp2.bypassKgPerS(), lp3.drainInKgPerS(), extraction, arrived, fed, lost);
                note("valve: %s", hp2.drainStatus().getString());
                h.assertTrue(Math.abs(hp2.valveOpening() - opening) < 1e-6, what + ": the readout says the valve is " + hp2.valveOpening());
                h.assertTrue(hp2.drainKgPerS() > 50, what + ": HP 2 has no drain to throttle: " + hp2.drainKgPerS());
                h.assertTrue(Math.abs(hp2.passedKgPerS() - opening * hp2.drainKgPerS()) < 0.01 * hp2.drainKgPerS() + 1e-9, what + ": passed " + hp2.passedKgPerS() + " of " + hp2.drainKgPerS());
                h.assertTrue(Math.abs(hp2.bypassKgPerS() - (1 - opening) * hp2.drainKgPerS()) < 0.01 * hp2.drainKgPerS() + 1e-9, what + ": to the condenser " + hp2.bypassKgPerS() + " of " + hp2.drainKgPerS());
                h.assertTrue(Math.abs(lp3.drainInKgPerS() - hp2.passedKgPerS()) < 0.03 * hp2.drainKgPerS() + 1e-9, what + ": LP 3 receives " + lp3.drainInKgPerS() + ", the valve passed " + hp2.passedKgPerS());
                if (opening == 0.0) h.assertTrue(lp3.drainInKgPerS() < 0.5, what + ": a closed valve still lets drain through: " + lp3.drainInKgPerS());
                // no mass lost: nothing counted lost, and everything the heaters condensed and the MSR sent reached the hotwell
                h.assertTrue(lost == 0 && bypassLost == 0, what + ": drain water was lost: " + lost + " kg, of the valve's " + bypassLost + " kg");
                h.assertTrue(Math.abs(arrived - fed) < 0.01 * fed, what + ": the hotwell got " + arrived + " kg of " + fed + " kg sent");
                h.assertTrue(Math.abs(held / (passed + held) - (1 - opening)) < 0.01, what + ": the share held back was " + held / (passed + held));
                h.assertTrue(extraction > previousExtraction - 0.5, what + ": less heat down the cascade drew less steam: " + previousExtraction + " -> " + extraction);
                previousExtraction = extraction;
            }
            // Nothing is automatic: opening the valve again restores the cascade
            valve.setTarget(1);
            valve.stroke(3);
            plant.tick(300);
            h.assertTrue(Math.abs(lp3.drainInKgPerS() - hp2.drainKgPerS()) < 0.03 * hp2.drainKgPerS(), "the cascade did not come back with the valve: " + lp3.drainInKgPerS() + " vs " + hp2.drainKgPerS());
        });
    }

    /** The out-of-service switch and everything else a save has to carry. A default heater writes nothing new; an isolated one comes back isolated. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_save", timeoutTicks = 400)
    public static void heaterAndMsrServiceStateSurvivesASave(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), false);
            plant.addMsr();
            // a heater of its own, away from the MSR and unpiped: a save does not need pipes
            plant.place(BwrBlocks.LP_FEEDWATER_HEATER.get(), new BlockPos(plant.headerX + 10, HY, HZ - 12), Direction.NORTH);
            var heater = (FeedwaterHeaterBlockEntity) plant.l.getBlockEntity(new BlockPos(plant.headerX + 10, HY, HZ - 12));
            var msr = plant.msr;
            var l = plant.l;
            h.assertTrue(!heater.saveWithoutMetadata(l.registryAccess()).contains("OutOfService"), "a heater in service wrote a new key");
            h.assertTrue(!msr.saveWithoutMetadata(l.registryAccess()).contains("OutOfService"), "an MSR in service wrote a new key");
            heater.setInService(false);
            msr.setInService(false);
            var heaterTag = heater.saveWithoutMetadata(l.registryAccess());
            var msrTag = msr.saveWithoutMetadata(l.registryAccess());
            h.assertTrue(heaterTag.getBoolean("OutOfService") && msrTag.getBoolean("OutOfService"), "out of service was not saved");
            heater.setInService(true);
            msr.setInService(true);
            heater.loadWithComponents(heaterTag, l.registryAccess());
            msr.loadWithComponents(msrTag, l.registryAccess());
            h.assertTrue(!heater.inService() && !msr.inService(), "out of service did not survive a load");
            heater.loadWithComponents(new CompoundTag(), l.registryAccess());
            h.assertTrue(heater.inService(), "an old save (no key) did not load in service");
            // The block entity types, and any cell answers for the controller.
            var block = (FeedwaterHeaterBlock) l.getBlockState(heater.getBlockPos()).getBlock();
            for (var cell : block.layoutOf().cells) {
                var at = block.layoutOf().world(heater.getBlockPos(), Direction.NORTH, cell);
                h.assertTrue(block.controller(l, at, l.getBlockState(at)) == heater, "a cell does not answer for its controller");
            }
        });
    }

    /** A startup ramp with the real string built: the heaters' own feedwater temperature at each load, then a reactor raised from 5 % to rated on it. No excursion. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_ramp", timeoutTicks = 2400)
    public static void aStartupRampWithTheStringBuiltHasNoExcursion(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP", "LP", "LP", "HP", "HP");
            double rated = FeedwaterDesign.RATED_FEEDWATER_FLOW_KG_PER_S;
            double[] loads = {0.05, 0.1, 0.2, 0.3, 0.45, 0.6, 0.8, 1.0};
            double[] temps = new double[loads.length];
            for (int i = 0; i < loads.length; i++) {
                plant.steamPerTick = 97.0 * loads[i];
                plant.feedwaterKgPerS = rated * loads[i];
                plant.tick(i == 0 ? 250 : 150);
                temps[i] = plant.feedwaterC();
            }
            note("string feedwater temperature by load %s: %s C", java.util.Arrays.toString(loads), java.util.Arrays.stream(temps).mapToObj(x -> String.format("%.0f", x)).toList());
            for (int i = 1; i < loads.length; i++) h.assertTrue(temps[i] > temps[i - 1], "feedwater temperature does not rise with load at " + loads[i]);
            h.assertTrue(temps[0] < 120 && Math.abs(temps[temps.length - 1] - PhysicalConstants.RATED_FEEDWATER_TEMPERATURE_C) < 4, "the string at low and at rated load: " + temps[0] + ", " + temps[temps.length - 1]);
            ReactorCore core = new ReactorCore(new CoreConfig());
            core.setNeutronSourceStrengthPerSecond(TransientHarness.CALIBRATED_SOURCE_PER_SECOND);
            core.initialiseAtTotalPowerFraction(0.05);
            var operator = new TransientHarness.PlantOperator(core);
            operator.setRodControlEnabled(true);
            operator.setFlowControlEnabled(true);
            operator.setTargetTotalPowerFraction(1.0);
            double lag = temps[0], peak = 0, peakPsig = 0;
            while (core.getElapsedSeconds() < 3000.0) {
                operator.tick();
                double load = Math.min(1.0, core.getSteamGenerationKgPerS() / rated);
                double target = temps[temps.length - 1];
                for (int i = 1; i < loads.length; i++) if (load <= loads[i]) { target = temps[i - 1] + (temps[i] - temps[i - 1]) * Math.max(0, (load - loads[i - 1]) / (loads[i] - loads[i - 1])); break; }
                if (load <= loads[0]) target = temps[0];
                lag += (target - lag) * (0.05 / 10.0);
                core.setFeedwaterTemperatureC(lag);
                core.step();
                peak = Math.max(peak, core.getTotalPowerFractionOfRated());
                peakPsig = Math.max(peakPsig, core.getPressurePsig());
                if (core.getTotalPowerFractionOfRated() > 0.995 && operator.isPowerSettled()) break;
            }
            note("startup ramp with the built string: peak power %.3f of rated, peak %.0f psig, feedwater %.1f C at rated after %.0f s", peak, peakPsig, lag, core.getElapsedSeconds());
            h.assertTrue(peak < 1.03, "the ramp overshot: " + peak);
            h.assertTrue(peakPsig < 1060, "pressure rose during the ramp: " + peakPsig);
            h.assertTrue(core.getTotalPowerFractionOfRated() > 0.99, "the ramp did not reach rated power: " + core.getTotalPowerFractionOfRated());
        });
    }

    /** The command, through the server's own dispatcher: report, set both ways, refuse anyone under permission level 2, refuse nonsense. */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_command", timeoutTicks = 200)
    public static void theFeedwaterHeatingCommandSetsReportsAndChecksPermission(GameTestHelper h) {
        var server = h.getLevel().getServer();
        var overworld = server.overworld();
        boolean stored = FeedwaterWorldSetting.decide(overworld.getDataStorage(), overworld.getGameTime());
        var said = new java.util.ArrayList<net.minecraft.network.chat.Component>();
        var source = new net.minecraft.commands.CommandSource() {
            @Override public void sendSystemMessage(net.minecraft.network.chat.Component c) { said.add(c); }
            @Override public boolean acceptsSuccess() { return true; }
            @Override public boolean acceptsFailure() { return true; }
            @Override public boolean shouldInformAdmins() { return false; }
        };
        java.util.function.IntFunction<net.minecraft.commands.CommandSourceStack> as = level -> new net.minecraft.commands.CommandSourceStack(source, net.minecraft.world.phys.Vec3.ZERO,
                net.minecraft.world.phys.Vec2.ZERO, overworld, level, "test", net.minecraft.network.chat.Component.literal("test"), server, null);
        var dispatcher = server.getCommands().getDispatcher();
        try {
            for (int level : new int[] {0, 1}) {
                boolean refused = false;
                try { dispatcher.execute("bwr feedwaterheating realistic", as.apply(level)); } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) { refused = true; }
                h.assertTrue(refused, "permission level " + level + " was allowed to change the model");
            }
            h.assertTrue(dispatcher.execute("bwr feedwaterheating realistic", as.apply(2)) == 1, "set realistic did not succeed at level 2");
            h.assertTrue(FeedwaterWorldSetting.realisticWorld() && FeedwaterWorldSetting.decide(overworld.getDataStorage(), 0), "the world did not become REALISTIC in memory and in its saved data");
            h.assertTrue(dispatcher.execute("bwr feedwaterheating simplified", as.apply(2)) == 1, "set simplified did not succeed");
            h.assertTrue(!FeedwaterWorldSetting.realisticWorld() && !FeedwaterWorldSetting.decide(overworld.getDataStorage(), 99999), "the world did not become SIMPLIFIED in memory and in its saved data");
            said.clear();
            h.assertTrue(dispatcher.execute("bwr feedwaterheating", as.apply(2)) == 1, "report failed");
            var report = (net.minecraft.network.chat.contents.TranslatableContents) said.get(0).getContents();
            h.assertTrue(report.getKey().equals("command.bwr.feedwaterheating.is") && report.getArgs()[1].equals("SIMPLIFIED"), "the report did not say the world is SIMPLIFIED: " + report.getKey() + " " + java.util.Arrays.toString(report.getArgs()));
            h.assertTrue(dispatcher.execute("bwr feedwaterheating nonsense", as.apply(2)) == 0, "a nonsense model was accepted");
            h.assertTrue(!FeedwaterWorldSetting.realisticWorld(), "a refused command changed the model");
            note("command: levels 0 and 1 refused, level 2 set REALISTIC then SIMPLIFIED, reported SIMPLIFIED, refused 'nonsense'");
            h.succeed();
        } catch (com.mojang.brigadier.exceptions.CommandSyntaxException e) {
            throw new RuntimeException(e);
        } finally {
            FeedwaterWorldSetting.set(overworld, stored);
        }
    }

    // ---- review findings of 2026-12-07 --------------------------------------------------------------------------------------------------------

    /**
     * An unformed (compact) heater has no flanges: its spot() answers null. Its controller used to dereference the first one on its first tick,
     * and again after every reload of the chunk. It ticks, saves and reloads as a heater that reports "unformed" and is connected to nothing, a
     * formed heater beside it still finds its flanges, and the unformed one rebuilt at full size in place goes back to surveying.
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_unformed", timeoutTicks = 800)
    public static void anUnformedHeaterTicksSavesAndReloadsAndAFormedOneStillFindsItsFlanges(GameTestHelper h) {
        Plant[] p = {null};
        guarded(h, p, hh -> {
            var plant = p[0] = new Plant(h.getLevel(), true, "LP");
            var l = plant.l;
            var formed = plant.heaters.get(0);
            var lowPressure = BwrBlocks.LP_FEEDWATER_HEATER.get();
            var highPressure = BwrBlocks.HP_FEEDWATER_HEATER.get();
            BlockPos lpAt = new BlockPos(plant.headerX + 10, HY, HZ - 12), hpAt = new BlockPos(plant.headerX + 20, HY, HZ - 12);
            l.setBlock(lpAt, lowPressure.defaultBlockState(), 3);
            l.setBlock(hpAt, highPressure.defaultBlockState(), 3);
            var unformed = new ArrayList<FeedwaterHeaterBlockEntity>();
            unformed.add((FeedwaterHeaterBlockEntity) l.getBlockEntity(lpAt));
            unformed.add((FeedwaterHeaterBlockEntity) l.getBlockEntity(hpAt));
            for (int i = 0; i < 45; i++) {
                plant.tick(1); // also ticks the formed heater: past a survey (20 ticks) and a second one
                for (var u : unformed) u.serverTick(l, u.getBlockPos(), u.getBlockState());
            }
            for (var u : unformed) {
                h.assertTrue("unformed".equals(u.problem()) && u.stage() == -1 && !u.feedwaterConnected() && !u.steamConnected() && u.reactor() == null,
                        "an unformed heater reported a connection: " + u.problem() + " stage " + u.stage());
                h.assertTrue(u.status() != null && u.drainStatus() != null, "an unformed heater has no readout");
                // a save and a reload (the chunk coming back), then the next tick
                var tag = u.saveWithoutMetadata(l.registryAccess());
                u.loadWithComponents(tag, l.registryAccess());
                u.serverTick(l, u.getBlockPos(), u.getBlockState());
                h.assertTrue("unformed".equals(u.problem()) && u.inService(), "an unformed heater changed across a save: " + u.problem());
            }
            h.assertTrue(formed.feedwaterConnected() && formed.steamConnected() && formed.reactor() != null && formed.stage() >= 0,
                    "the formed heater lost its flanges: fw " + formed.feedwaterConnected() + " steam " + formed.steamConnected() + " " + formed.problem());
            // rebuilt at full size in place (what right-clicking a compact unit with the item does): it surveys at once, not "unformed"
            var rebuilt = unformed.get(0);
            plant.place(lowPressure, lpAt, Direction.NORTH);
            rebuilt.serverTick(l, rebuilt.getBlockPos(), l.getBlockState(lpAt));
            h.assertTrue(!"unformed".equals(rebuilt.problem()), "a heater formed in place stayed unformed: " + rebuilt.problem());
            plant.heaters.add(rebuilt); // finish() withdraws it from the bus
        });
    }

    /** One tick-by-tick plant with the MSR in series (nothing but the MSR joins the HP exhaust to the LP header); the LPs' flow and the MSR's treatment of it. */
    private record Delivered(double flowKgPerS, double moisturePercent, double treatedKgPerS, int sources, boolean found) {}

    private static Delivered series(ServerLevel l, int[] cold, int hot) {
        var plant = new Plant(l, false, false);
        try {
            plant.seriesMsr(cold, hot);
            plant.tick(160);
            return new Delivered(plant.lpFlow(), plant.lp.inletMoisturePercent, plant.msr.separatedKgPerS(), PowerSteamNetwork.sources(plant.lp).size(), PowerSteamNetwork.msr(plant.lp) == plant.msr);
        } finally {
            plant.finish();
        }
    }

    /**
     * FEEDWATER-HEATING.md: either or both flanges of the MSR may be piped. With the MSR the only way from the HP exhaust to the LP header, the
     * LP is supplied whichever cold reheat inlet the exhaust is piped to and whichever hot reheat outlet the LP is piped to (all four pairs),
     * a second inlet piped to the same exhaust does not count its steam twice, and with the exhaust piped to neither nothing arrives.
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_series", timeoutTicks = 2400)
    public static void anMsrInSeriesPassesTheExhaustFromEitherColdInletToEitherHotOutlet(GameTestHelper h) {
        var l = h.getLevel();
        try {
            var none = series(l, new int[0], 1);
            h.assertTrue(none.flowKgPerS() < 1.0, "steam reached the LP with the exhaust piped to nothing: " + none);
            var reference = series(l, new int[] {1}, 1);
            note("series reference cold1/hot1: LP flow %.0f kg/s, %.2f %% wet, MSR water %.0f kg/s, sources %d", reference.flowKgPerS(), reference.moisturePercent(), reference.treatedKgPerS(), reference.sources());
            h.assertTrue(reference.flowKgPerS() > 0.8 * STEAM_PER_TICK * 20 && reference.found() && reference.sources() == 1,
                    "cold inlet 1 to hot outlet 1 did not deliver the exhaust: " + reference);
            for (int cold = 1; cold <= 2; cold++) {
                for (int hot = 1; hot <= 2; hot++) {
                    var d = series(l, new int[] {cold}, hot);
                    String pair = "cold inlet " + cold + " to hot outlet " + hot + ": ";
                    h.assertTrue(d.found() && d.sources() == 1, pair + "the LP did not find the HP through the MSR " + d);
                    h.assertTrue(Math.abs(d.flowKgPerS() - reference.flowKgPerS()) < 0.03 * reference.flowKgPerS(), pair + "LP flow " + d.flowKgPerS() + " against " + reference.flowKgPerS());
                    h.assertTrue(d.moisturePercent() < 1.0 && d.treatedKgPerS() > 100, pair + "the MSR did not treat it: " + d);
                }
            }
            var both = series(l, new int[] {1, 2}, 2);
            h.assertTrue(both.sources() == 1, "two inlets on one exhaust made " + both.sources() + " sources");
            h.assertTrue(Math.abs(both.flowKgPerS() - reference.flowKgPerS()) < 0.03 * reference.flowKgPerS(),
                    "the exhaust counted twice (or not at all) with both cold inlets piped: " + both.flowKgPerS() + " against " + reference.flowKgPerS());
            h.assertTrue(both.moisturePercent() < 1.0, "treatment lost with both inlets piped: " + both);
            h.succeed();
        } finally {
            GameplayConfig.overrideFeedwaterHeatingModel(null);
        }
    }

    /**
     * Only the cold reheat inlets and the hot reheat outlets treat steam. A working HP-to-LP header with the MSR teed on by a drain flange, or a
     * heating steam flange, gives the LP the untreated (wet) exhaust and the MSR is not the LP's machine; teed by a reheat flange it treats it.
     */
    @GameTest(template = "empty", templateNamespace = "bwrfwheat", batch = "fwheat_tee", timeoutTicks = 2400)
    public static void aHeaderTouchingOnlyAnMsrDrainOrHeatingFlangeIsNotTreated(GameTestHelper h) {
        var l = h.getLevel();
        try {
            for (String role : new String[] {HeatingEquipmentBlock.SEPARATOR_DRAIN, HeatingEquipmentBlock.REHEATER_DRAIN, HeatingEquipmentBlock.HEATING_STEAM_1,
                    HeatingEquipmentBlock.HEATING_STEAM_2, HeatingEquipmentBlock.STEAM_IN, HeatingEquipmentBlock.STEAM_IN_2, HeatingEquipmentBlock.STEAM_OUT, HeatingEquipmentBlock.STEAM_OUT_2}) {
                boolean treats = role.startsWith("COLD_REHEAT") || role.startsWith("HOT_REHEAT");
                var plant = new Plant(l, false);
                try {
                    plant.teeMsrBy(role);
                    plant.tick(160);
                    boolean found = PowerSteamNetwork.msr(plant.lp) == plant.msr;
                    h.assertTrue(plant.lpFlow() > 0.8 * STEAM_PER_TICK * 20, role + ": the header stopped working: " + plant.lpFlow());
                    if (treats) {
                        h.assertTrue(found && plant.lp.inletMoisturePercent < 1.0, role + ": the reheat flange teed onto the header did not treat the exhaust: found " + found + " " + plant.lp.inletMoisturePercent + " % wet");
                    } else {
                        h.assertTrue(!found && plant.lp.inletMoisturePercent > 8 && plant.msr.separatedKgPerS() == 0,
                                role + ": the MSR treated steam through a flange that is not a reheat flange: found " + found + " " + plant.lp.inletMoisturePercent + " % wet, water " + plant.msr.separatedKgPerS());
                    }
                } finally {
                    plant.finish();
                }
            }
            h.succeed();
        } finally {
            GameplayConfig.overrideFeedwaterHeatingModel(null);
        }
    }
}
