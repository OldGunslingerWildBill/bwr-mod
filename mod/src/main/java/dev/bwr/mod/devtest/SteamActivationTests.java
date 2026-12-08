package dev.bwr.mod.devtest;

import dev.bwr.mod.radiation.RadiationField;
import dev.bwr.mod.radiation.SteamActivation;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * N-16 and O-19 in the steam: the main steam line and the turbine read as a radiation area at power, fall with distance, are
 * shielded by blocks like any other source, and are clean a minute after a trip. The strength history is driven directly
 * ({@code NitrogenSixteen.record}) in one server tick, so the reactor's own tick cannot add to it meanwhile.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class SteamActivationTests {
    private SteamActivationTests() {
    }

    private static void revalidate(ReactorControllerBlockEntity be) throws Exception {
        var method = ReactorControllerBlockEntity.class.getDeclaredMethod("revalidate", Level.class);
        method.setAccessible(true);
        method.invoke(be, be.getLevel());
    }

    private static void run(dev.bwr.core.radiation.NitrogenSixteen n, double power, double flow, double seconds) {
        for (int i = 0; i < Math.round(seconds / 0.05); i++) {
            n.record(power, flow, 1050.0, 0.05);
        }
    }

    private static double other(ServerLevel level, BlockPos at) {
        return RadiationField.read(level, Vec3.atCenterOf(at)).other();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theSteamLineAndTheTurbineAreHotAtPowerAndCleanAMinuteAfterATrip(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos min = new BlockPos(66_000, 190, 66_000);
        for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
            for (int z = (min.getZ() - 40) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                FixtureChunks.force(level, min, x, z, true);
                level.getChunk(x, z);
            }
        }
        try {
            var reactor = CompactCoreRegressionTests.build(level, min, 15, 15, false);
            // A nozzle in the shell, a straight steam line north of it, and a turbine outlet at the end of the line.
            BlockPos nozzle = min.offset(4, 5, -1);
            level.setBlock(nozzle, BwrBlocks.RPV_STEAM_OUTLET.get().defaultBlockState(), 3);
            level.setBlock(min.offset(4, 5, -23), BwrBlocks.TURBINE_STEAM_OUTLET.get().defaultBlockState(), 3);
            for (int dz = 2; dz <= 22; dz++) {
                BlockPos p = min.offset(4, 5, -dz);
                level.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(level, p), 3);
            }
            revalidate(reactor);
            helper.assertTrue(reactor.isFormed() && reactor.structure().steamOutletCount() == 1,
                    "the reactor formed with one nozzle: " + reactor.statusLines());
            SteamActivation.invalidate();
            var n16 = reactor.core().getNitrogen16();
            n16.clear();
            run(n16, 1.0, 1.0, 120.0);

            var emitters = SteamActivation.emitters(level, reactor);
            helper.assertTrue(emitters.size() >= 3, "the line is surveyed into several sources: " + emitters.size());
            helper.assertTrue(emitters.stream().anyMatch(e -> e.transmission() == SteamActivation.TURBINE_TRANSMISSION),
                    "and a turbine at the end of it");

            BlockPos beside = min.offset(5, 5, -12);
            double near = other(level, beside);
            double far = other(level, min.offset(15, 5, -12));
            helper.assertTrue(near > 200.0 && near < 5000.0, "a metre from the main steam line at rated power: " + near + " mSv/h");
            helper.assertTrue(far > 1.0 && far < near / 3.0, "ten metres off it reads far less: " + far + " against " + near);
            double nozzleEnd = other(level, min.offset(5, 5, -3));
            helper.assertTrue(nozzleEnd > 0.0, "the nozzle end reads too");

            // Shielding works as for any other source: a lead block between the line and the meter.
            BlockPos behindLead = min.offset(7, 5, -12);
            double bare = other(level, behindLead);
            // A lead wall along the whole line (the line is lumped into several sources, a single block shades only one).
            for (int dz = 3; dz <= 26; dz++) {
                for (int dy = 2; dy <= 8; dy++) {
                    level.setBlock(min.offset(6, dy, -dz), BwrBlocks.LEAD_BLOCK.get().defaultBlockState(), 3);
                }
            }
            double shielded = other(level, behindLead);
            for (int dz = 3; dz <= 26; dz++) {
                for (int dy = 2; dy <= 8; dy++) {
                    level.setBlock(min.offset(6, dy, -dz), Blocks.AIR.defaultBlockState(), 3);
                }
            }
            helper.assertTrue(bare > 100.0 && shielded < bare * 0.02, "lead in the way: " + bare + " -> " + shielded);

            // The turbine: a casing, so far lower than the open line, but still a source at power.
            double turbine = other(level, min.offset(6, 5, -23));
            helper.assertTrue(turbine > 0.5, "the turbine reads at power: " + turbine);

            // A trip: fission power gone to the delayed tail, steam flow to a trickle. A minute on, it is clean.
            run(n16, 0.002, 0.05, 60.0);
            double after = other(level, beside);
            double turbineAfter = other(level, min.offset(6, 5, -23));
            helper.assertTrue(after < near * 0.01, "60 s after a trip the line is under 1 % of its reading at power: " + near + " -> " + after);
            helper.assertTrue(turbineAfter < turbine * 0.01, "and so is the turbine: " + turbine + " -> " + turbineAfter);
            System.out.println("N16 DOSE at 1 m from the line: " + near + " mSv/h at power, " + after + " mSv/h 60 s after a trip; "
                    + "turbine at 1 m from the outlet: " + turbine + " -> " + turbineAfter);
        } finally {
            for (int dz = 1; dz <= 24; dz++) {
                level.removeBlock(min.offset(4, 5, -dz), false);
            }
            for (int x = -1; x <= 15; x++) {
                for (int z = -1; z <= 15; z++) {
                    for (int y = -2; y <= 8; y++) {
                        level.removeBlock(min.offset(x, y, z), false);
                    }
                }
            }
            for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
                for (int z = (min.getZ() - 40) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                    FixtureChunks.force(level, min, x, z, false);
                }
            }
        }
        helper.succeed();
    }

    /**
     * Steam travel is the length of the pipes, not how near the end is. Two lines off the same kind of nozzle, one straight, one that runs
     * north, across and back south to end close to the nozzle again: the turbine's path is the pipe length in both (so the U's N-16 has
     * decayed more by the time it arrives), and the cells of the line carry their own route lengths, not their distance from the nozzle.
     */
    @GameTest(template = "empty", batch = "steamact_route", timeoutTicks = 600)
    public static void steamTravelIsMeasuredAlongThePipesNotInAStraightLine(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos min = new BlockPos(70_200, 190, 70_200);
        for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
            for (int z = (min.getZ() - 40) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                FixtureChunks.force(level, min, x, z, true);
                level.getChunk(x, z);
            }
        }
        try {
            double straightPath = Double.NaN, uPath = Double.NaN, straightMax = Double.NaN, uMax = Double.NaN;
            double straightStrength = Double.NaN, uStrength = Double.NaN, uIfStraight = Double.NaN;
            for (boolean u : new boolean[] {false, true}) {
                var reactor = CompactCoreRegressionTests.build(level, min, 15, 15, false);
                BlockPos nozzle = min.offset(4, 5, -1);
                level.setBlock(nozzle, BwrBlocks.RPV_STEAM_OUTLET.get().defaultBlockState(), 3);
                java.util.List<BlockPos> pipes = new java.util.ArrayList<>();
                BlockPos end;
                if (!u) {
                    // straight: pipes at dz 2..5, the outlet at dz 6: five blocks of line from the nozzle
                    for (int dz = 2; dz <= 5; dz++) pipes.add(min.offset(4, 5, -dz));
                    end = min.offset(4, 5, -6);
                } else {
                    // north along x = 4 (dz 2..30), across at dz 30 (x 5, 6), back south along x = 6 (dz 29..3), the outlet at (6, dz 2):
                    // three blocks from the nozzle as the crow flies, fifty-nine of line (long enough that the N-16 history, which keeps about a second per entry, tells the two apart)
                    for (int dz = 2; dz <= 30; dz++) pipes.add(min.offset(4, 5, -dz));
                    for (int x = 5; x <= 6; x++) pipes.add(min.offset(x, 5, -30));
                    for (int dz = 29; dz >= 3; dz--) pipes.add(min.offset(6, 5, -dz));
                    end = min.offset(6, 5, -2);
                }
                level.setBlock(end, BwrBlocks.TURBINE_STEAM_OUTLET.get().defaultBlockState(), 3);
                for (BlockPos p : pipes) level.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(level, p), 3);
                for (BlockPos p : pipes) level.setBlock(p, BwrBlocks.PRESSURISED_TUBE.get().stateWithConnections(level, p), 3);
                revalidate(reactor);
                helper.assertTrue(reactor.isFormed() && reactor.structure().steamOutletCount() == 1, "the reactor formed with one nozzle: " + reactor.statusLines());
                SteamActivation.invalidate();
                var n16 = reactor.core().getNitrogen16();
                n16.clear();
                run(n16, 1.0, 1.0, 120.0);
                var emitters = SteamActivation.emitters(level, reactor);
                var turbine = emitters.stream().filter(e -> e.transmission() == SteamActivation.TURBINE_TRANSMISSION).toList();
                helper.assertTrue(turbine.size() == 1, (u ? "U" : "straight") + " line: one turbine at the end: " + turbine.size());
                double path = turbine.get(0).pathMetres();
                double strength = n16.strengthAtPathMetres(dev.bwr.core.radiation.NitrogenSixteen.VESSEL_PATH_M + path);
                // the route length of the last pipe of the line, by cell: the line's own length, not its distance from the nozzle
                var steps = SteamActivation.routeSteps(level, dev.bwr.mod.piping.PipeTopology.get(level, nozzle, null, true, false), nozzle);
                double lineMax = steps.get(pipes.get(pipes.size() - 1));
                if (!u) {
                    straightPath = path; straightStrength = strength; straightMax = lineMax;
                } else {
                    uPath = path; uStrength = strength; uMax = lineMax;
                    // what the straight-line distance (3 blocks) would have given
                    uIfStraight = n16.strengthAtPathMetres(dev.bwr.core.radiation.NitrogenSixteen.VESSEL_PATH_M + 3.0 + SteamActivation.TURBINE_PATH_M);
                }
                for (BlockPos p : pipes) level.removeBlock(p, false);
                level.removeBlock(end, false);
                for (int x = -1; x <= 15; x++) for (int z = -1; z <= 15; z++) for (int y = -2; y <= 8; y++) level.removeBlock(min.offset(x, y, z), false);
            }
            helper.assertTrue(straightPath == 5.0 + SteamActivation.TURBINE_PATH_M, "straight line: five blocks of line to the outlet: " + straightPath);
            helper.assertTrue(uPath == 59.0 + SteamActivation.TURBINE_PATH_M, "U line: fifty-nine blocks of line to the outlet, not the three it is from the nozzle: " + uPath);
            helper.assertTrue(uMax == 58.0, "the last pipe of the U is 58 blocks of line from the nozzle, not the 4 it is as the crow flies: " + uMax);
            helper.assertTrue(straightMax == 4.0, "the last pipe of the straight line is 4 blocks from the nozzle: " + straightMax);
            helper.assertTrue(uStrength < uIfStraight, "the U's steam arrives older than the straight-line distance says: " + uStrength + " vs " + uIfStraight);
            helper.assertTrue(uStrength < straightStrength, "the long way round is not weaker than the short way: " + uStrength + " vs " + straightStrength);
        } finally {
            for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
                for (int z = (min.getZ() - 40) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                    FixtureChunks.force(level, min, x, z, false);
                }
            }
        }
        helper.succeed();
    }
}
