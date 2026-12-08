package dev.bwr.mod.radiation;

import dev.bwr.core.ReactorCore;
import dev.bwr.core.radiation.NitrogenSixteen;
import dev.bwr.mod.piping.PipeTopology;
import dev.bwr.mod.power.PowerModuleBlock;
import dev.bwr.mod.reactor.FormedReactorRegistry;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * N-16 and O-19 in the steam: the radiation of the main steam lines and the turbines while the reactor runs.
 *
 * <p>The strength comes from {@link NitrogenSixteen} (one per reactor core): fission power carried by the steam, decaying
 * with the time the steam took to get to a point, so it follows power and falls away within a minute of a trip. This class
 * only places it: one gamma source per few blocks of steam line off each nozzle of a formed reactor, and one per turbine at
 * the end of a line, handed to the same shielded point-source path as every other source ({@link BlockShielding}), so
 * steel, concrete, lead and water between you and the pipe work as they do for anything else. A provider, not a ticker:
 * nothing runs unless an instrument is sampling, and the line survey (the cached {@link PipeTopology} graph of each nozzle)
 * is refreshed at most every {@link #REFRESH_TICKS} ticks.
 *
 * <h2>Magnitudes (RADIATION.md, "N-16 and O-19 in the steam")</h2>
 * {@link #LINE_GAMMA_W_PER_BLOCK} of zero-age gamma per block of line, about 0.5 W at the nozzle at rated power: measured
 * 0.6 Sv/h at a metre from a 21-block unshielded main steam line. A turbine is {@link #TURBINE_GAMMA_W} behind
 * {@link #TURBINE_TRANSMISSION} for its casing, a few mSv/h to a few tens at a few metres. Gone, to under a percent, a
 * minute after a trip.
 */
public final class SteamActivation {
    private SteamActivation() {
    }

    public static final ResourceLocation RADIATION_ID = ResourceLocation.fromNamespaceAndPath("bwr", "steam_activation");

    /** Gamma power of one block of steam line at zero age and concentration 1, watts. */
    public static final double LINE_GAMMA_W_PER_BLOCK = 0.5;
    /** Gamma power of the steam in a turbine at zero age and concentration 1, watts. */
    public static final double TURBINE_GAMMA_W = 40.0;
    /** What gets out through a turbine casing (about 14 cm of steel). */
    public static final double TURBINE_TRANSMISSION = 0.02;
    /** The steam stays this far along the path again inside a turbine, metres of line equivalent. */
    public static final double TURBINE_PATH_M = 5.0;
    /** Line blocks are lumped into cubes of this many blocks on a side, one source each. */
    public static final int LUMP = 4;
    /** Ticks a survey is reused. */
    public static final long REFRESH_TICKS = 40L;

    /** One placed source: where, how far down the steam path, and its zero-age gamma power and transmission. */
    public record Emitter(Vec3 at, double pathMetres, double gammaWatts, double transmission) {
    }

    private record Cached(long expires, List<Emitter> emitters) {
    }

    private static final Map<Level, Map<BlockPos, Cached>> CACHE = new WeakHashMap<>();

    public static void register() {
        RadiationSources.register(RADIATION_ID, SteamActivation::doseRate);
    }

    /** The dose rate of every formed reactor's steam path at {@code at}, mSv/h. */
    static double doseRate(Level level, Vec3 at) {
        double total = 0.0;
        for (ReactorControllerBlockEntity reactor : FormedReactorRegistry.controllers(level)) {
            ReactorCore core = reactor.core();
            if (core == null) {
                continue;
            }
            NitrogenSixteen n16 = core.getNitrogen16();
            for (Emitter e : emitters(level, reactor)) {
                double strength = n16.strengthAtPathMetres(NitrogenSixteen.VESSEL_PATH_M + e.pathMetres());
                if (strength <= 1.0e-6) {
                    continue;
                }
                total += BlockShielding.pointSource(level, e.at(), at, e.gammaWatts() * strength, e.transmission(), false);
            }
        }
        return total;
    }

    /** The sources along the steam path of one reactor, surveyed at most every {@link #REFRESH_TICKS} ticks. */
    public static List<Emitter> emitters(Level level, ReactorControllerBlockEntity reactor) {
        long now = level.getGameTime();
        Map<BlockPos, Cached> perLevel;
        synchronized (CACHE) {
            perLevel = CACHE.computeIfAbsent(level, ignored -> new HashMap<>());
            Cached cached = perLevel.get(reactor.getBlockPos());
            if (cached != null && now < cached.expires() && now >= cached.expires() - REFRESH_TICKS) {
                return cached.emitters();
            }
        }
        List<Emitter> fresh = survey(level, reactor);
        synchronized (CACHE) {
            perLevel.put(reactor.getBlockPos().immutable(), new Cached(now + REFRESH_TICKS, fresh));
        }
        return fresh;
    }

    /** Forgets every survey (tests, and a datapack or structure change a test makes). */
    public static void invalidate() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    /**
     * The number of blocks of line between {@code nozzle} and each cell of {@code graph}, by the shortest connected route (breadth first over
     * the cells the survey found, joined by the same rule the survey used: both neighbours take a steam line on the touching faces). The
     * topology collapses a run of plain pipe into one junction, so the per-block length is worked out here, on the cells.
     */
    public static Map<BlockPos, Integer> routeSteps(Level level, PipeTopology.Graph graph, BlockPos nozzle) {
        Map<BlockPos, Integer> steps = new HashMap<>();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        steps.put(nozzle.immutable(), 0);
        queue.add(nozzle.immutable());
        while (!queue.isEmpty()) {
            BlockPos at = queue.remove();
            int here = steps.get(at);
            var state = level.getBlockState(at);
            for (net.minecraft.core.Direction d : net.minecraft.core.Direction.values()) {
                BlockPos next = at.relative(d);
                if (steps.containsKey(next) || !graph.cells().contains(next) || !level.isLoaded(next)) {
                    continue;
                }
                if (!dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(state, d)
                        || !dev.bwr.mod.steam.SteamLineNetwork.acceptsLineOn(level.getBlockState(next), d.getOpposite())) {
                    continue;
                }
                steps.put(next.immutable(), here + 1);
                queue.add(next.immutable());
            }
        }
        return steps;
    }

    private static List<Emitter> survey(Level level, ReactorControllerBlockEntity reactor) {
        var structure = reactor.structure();
        if (structure == null) {
            return List.of();
        }
        // Cells of line, by position, with the shortest way down the line from a nozzle: the length of the pipe run the steam takes (a line that
        // doubles back is as long as its pipes, not as close as its ends), counted block by block.
        Map<BlockPos, Double> cells = new HashMap<>();
        Map<BlockPos, Double> turbines = new HashMap<>();
        for (BlockPos nozzle : structure.steamOutletPositions()) {
            if (!level.isLoaded(nozzle)) {
                continue;
            }
            PipeTopology.Graph graph = PipeTopology.get(level, nozzle, null, true, false);
            Map<BlockPos, Integer> steps = routeSteps(level, graph, nozzle);
            for (BlockPos cell : graph.cells()) {
                if (cell.equals(nozzle)) {
                    continue;
                }
                // A cell the walk could not reach (it should not happen) keeps the straight-line distance.
                Integer along = steps.get(cell);
                cells.merge(cell.immutable(), along != null ? (double) along : (double) cell.distManhattan(nozzle), Math::min);
            }
            for (PipeTopology.Node node : graph.edges().keySet()) {
                if (node.kind() != PipeTopology.Kind.END || node.state() == null) {
                    continue;
                }
                boolean turbine = node.state().getBlock() instanceof PowerModuleBlock module && !module.generator()
                        || node.state().is(BwrBlocks.TURBINE_STEAM_OUTLET.get());
                if (turbine) {
                    // The end block touches the line cell on its arrival face: one block further than that cell.
                    Integer before = steps.get(node.pos().relative(node.face()));
                    turbines.merge(node.pos().immutable(), before != null ? before + 1.0 : (double) node.pos().distManhattan(nozzle), Math::min);
                }
            }
        }
        List<Emitter> out = new ArrayList<>();
        // Lump the line into cubes: one source at the mean position, the summed power, the mean path.
        Map<Long, double[]> lumps = new HashMap<>();
        for (Map.Entry<BlockPos, Double> entry : cells.entrySet()) {
            BlockPos p = entry.getKey();
            long key = BlockPos.asLong(Math.floorDiv(p.getX(), LUMP), Math.floorDiv(p.getY(), LUMP), Math.floorDiv(p.getZ(), LUMP));
            double[] l = lumps.computeIfAbsent(key, ignored -> new double[5]);
            l[0] += p.getX() + 0.5;
            l[1] += p.getY() + 0.5;
            l[2] += p.getZ() + 0.5;
            l[3] += entry.getValue();
            l[4] += 1.0;
        }
        for (double[] l : lumps.values()) {
            out.add(new Emitter(new Vec3(l[0] / l[4], l[1] / l[4], l[2] / l[4]), l[3] / l[4], LINE_GAMMA_W_PER_BLOCK * l[4], 1.0));
        }
        for (Map.Entry<BlockPos, Double> entry : turbines.entrySet()) {
            out.add(new Emitter(Vec3.atCenterOf(entry.getKey()), entry.getValue() + TURBINE_PATH_M, TURBINE_GAMMA_W,
                    TURBINE_TRANSMISSION));
        }
        return List.copyOf(out);
    }
}
