package dev.bwr.mod.heating;

import dev.bwr.mod.eccs.AssemblyPort;
import dev.bwr.mod.eccs.PumpAssemblyBlock;
import dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity;
import dev.bwr.mod.piping.PipeTopology;
import dev.bwr.mod.power.PowerModuleBlock;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.reactor.RpvWaterInjectionPortBlockEntity;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Where the feedwater heating machines are plumbed to. The pipe walk is {@link PipeTopology}'s; what this adds is the machines
 * that a stream passes <i>through</i>: a feedwater heater takes its water in at one flange and gives it out at the other, and
 * the moisture separator reheater takes the HP exhaust in at one steam flange and gives it out at the other, so a walk that
 * reaches one flange continues from the other. Everything else ends a walk, as everywhere else in the mod. A machine reached
 * is still reported as an end so a caller can see its neighbours.
 */
public final class HeatingPlumbing {
    private HeatingPlumbing() {}

    public static final int MAX_MACHINES_IN_SERIES = 8;

    /** One thing a walk ended at: its position and the face the line arrived on, its state, and the narrowest opening on the way. */
    public record End(BlockPos pos, Direction face, BlockState state, double opening) {}

    /** The ends reached from the flange at {@code start} facing {@code out}, passing through heaters (water) or the MSR (steam). */
    public static List<End> ends(Level level, BlockPos start, Direction out, boolean steam, BlockPos ownRoot) {
        return ends(level, start, out, steam, ownRoot, false);
    }

    /** As {@link #ends}; with {@code shutToo} the ends behind a shut valve are reported as well, with an opening of 0. */
    public static List<End> ends(Level level, BlockPos start, Direction out, boolean steam, BlockPos ownRoot, boolean shutToo) {
        List<End> found = new ArrayList<>();
        Set<BlockPos> through = new HashSet<>();
        if (ownRoot != null) through.add(ownRoot);
        walk(level, start, out, steam, 1.0, 0, found, through, shutToo);
        return found;
    }

    private static void walk(Level level, BlockPos start, Direction out, boolean steam, double opening, int depth, List<End> found, Set<BlockPos> through, boolean shutToo) {
        var graph = PipeTopology.get(level, start, out, steam, false);
        if (graph.truncated()) return;
        for (var route : PipeTopology.routes(level, graph)) {
            var node = route.node();
            if (node.kind() != PipeTopology.Kind.END || route.opening() <= 0 && !shutToo) continue;
            double narrow = Math.max(0.0, Math.min(opening, route.opening()));
            var s = node.state();
            found.add(new End(node.pos(), node.face(), s, narrow));
            if (s.getBlock() instanceof HeatingEquipmentBlock machine && depth < MAX_MACHINES_IN_SERIES) {
                // A machine may leave by more than one flange (the MSR's twin nozzles): all of them are walked, once.
                var nexts = machine.passThroughs(node.pos(), s, node.face());
                if (!nexts.isEmpty() && through.add(machine.root(node.pos(), s)))
                    for (var next : nexts) walk(level, next.pos(), next.face(), steam, narrow, depth + 1, found, through, shutToo);
            }
        }
    }

    /** The reactor a stream of feedwater reaches or comes from: an RPV injection port, or a feed pump's flange. Null if none or two. */
    public static ReactorControllerBlockEntity reactor(Level level, List<End> ends) {
        ReactorControllerBlockEntity found = null;
        for (var e : ends) {
            ReactorControllerBlockEntity next = null;
            var be = LoadedWorld.blockEntity(level, e.pos());
            if (be instanceof RpvWaterInjectionPortBlockEntity port && !(e.state().getBlock() instanceof dev.bwr.mod.reactor.RecirculationPortBlock)) {
                next = port.controller();
            } else if (e.state().getBlock() instanceof PumpAssemblyBlock pump && pump.controller(level, e.pos(), e.state()) instanceof FeedwaterPumpBlockEntity feed) {
                var pos = feed.getReactorPos();
                if (pos != null && LoadedWorld.blockEntity(level, pos) instanceof ReactorControllerBlockEntity r) next = r;
            }
            if (next == null || !next.isFormed()) continue;
            if (found != null && found != next) return null;
            found = next;
        }
        return found;
    }

    /** Where a cascade line leads. */
    public enum DrainKind { NONE, HEATER, CONDENSER_MAKEUP, CONDENSER_INLET }

    /**
     * Where the cascade line leaving a flange leads: the controller of the heater whose DRAIN_IN it reaches, or of the condenser whose
     * shell it ends on (a cascade inlet). A heater is preferred to a condenser (the cascade is what the line is for). {@code opening} is
     * the narrowest steam valve opening on the line (0..1; 1 with no valve): the line passes that share of what it carries, and what a
     * valve holds back goes to the condenser (0, a closed valve, passes nothing). NONE: the flange is not piped to anything that takes
     * the cascade. CONDENSER_MAKEUP is the old way (before a66 the drains were water pipe to a condenser make-up flange): a water pipe
     * still standing on the flange is followed to it.
     */
    public record DrainRoute(DrainKind kind, BlockPos target, double opening) {
        public static final DrainRoute UNPIPED = new DrainRoute(DrainKind.NONE, null, 1.0);
        public DrainRoute(DrainKind kind, BlockPos target) { this(kind, target, 1.0); }
        public boolean heater() { return kind == DrainKind.HEATER; }
        public boolean condenser() { return kind == DrainKind.CONDENSER_MAKEUP || kind == DrainKind.CONDENSER_INLET; }
        public boolean piped() { return kind != DrainKind.NONE; }
        /** The share of the flow this line passes on to {@link #target}: the valve opening on a line to a heater; a line to a condenser loses nothing by a valve. */
        public double passFraction() { return heater() ? Math.max(0.0, Math.min(1.0, opening)) : 1.0; }
    }

    public static DrainRoute drainRoute(Level level, BlockPos flange, Direction out, BlockPos ownRoot) {
        BlockPos heater = null, inlet = null;
        double heaterOpening = -1, inletOpening = -1;
        // The ends behind a closed valve are reported too (opening 0): a closed valve is a route that passes nothing, not no route.
        for (var e : ends(level, flange, out, true, ownRoot, true)) {
            var s = e.state();
            BlockPos h = null, i = null;
            if (s.getBlock() instanceof FeedwaterHeaterBlock b && HeatingEquipmentBlock.DRAIN_IN.equals(b.roleAt(s, e.face()))) {
                BlockPos root = b.root(e.pos(), s);
                if (!root.equals(ownRoot) && b.controller(level, e.pos(), s) instanceof FeedwaterHeaterBlockEntity) h = root;
            } else if (dev.bwr.mod.condenser.CondenserBlock.drainInlet(s, e.face())
                    && LoadedWorld.blockEntity(level, e.pos()) instanceof dev.bwr.mod.condenser.CondenserBlockEntity part && part.owner() != null && part.owner().ready()) {
                i = part.owner().getBlockPos();
            }
            // The most open way to a heater (or inlet) is the one the cascade takes.
            if (h != null && e.opening() > heaterOpening) { heater = h; heaterOpening = e.opening(); }
            if (i != null && e.opening() > inletOpening) { inlet = i; inletOpening = e.opening(); }
        }
        if (heater != null) return new DrainRoute(DrainKind.HEATER, heater, heaterOpening);
        if (inlet != null) return new DrainRoute(DrainKind.CONDENSER_INLET, inlet, inletOpening);
        // An older build: the drain was a water pipe to a condenser make-up flange. The flange no longer takes water pipe, but a
        // water pipe that still stands on it is followed, so that plant keeps returning its drains.
        BlockPos beside = flange.relative(out);
        if (level.isLoaded(beside) && level.getBlockState(beside).is(dev.bwr.mod.registry.BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get())) {
            var c = condenser(level, ends(level, beside, null, false, ownRoot));
            if (c != null) return new DrainRoute(DrainKind.CONDENSER_MAKEUP, c.getBlockPos());
        }
        return DrainRoute.UNPIPED;
    }

    /** The condenser whose make-up flange a drain run reaches, or null. */
    public static dev.bwr.mod.condenser.CondenserBlockEntity condenser(Level level, List<End> ends) {
        for (var e : ends) {
            var s = e.state();
            if (s.getBlock() instanceof dev.bwr.mod.condenser.CondenserBlock && s.getValue(dev.bwr.mod.condenser.CondenserBlock.PORT) == dev.bwr.mod.condenser.CondenserBlock.Port.MAKEUP
                    && dev.bwr.mod.condenser.CondenserBlock.portFace(s) == e.face()
                    && LoadedWorld.blockEntity(level, e.pos()) instanceof dev.bwr.mod.condenser.CondenserBlockEntity part && part.owner() != null && part.owner().ready())
                return part.owner();
        }
        return null;
    }

    /** The ready HP turbine whose exhaust flange a steam run reaches, or null. */
    public static PowerModuleBlockEntity hpTurbine(Level level, List<End> ends) {
        for (var e : ends) {
            if (e.state().getBlock() instanceof PowerModuleBlock b && b.highPressure() && b.portAt(e.state(), e.face()) == AssemblyPort.STEAM_EXHAUST
                    && b.controller(level, e.pos(), e.state()) instanceof PowerModuleBlockEntity hp && b.complete(level, hp.getBlockPos(), e.state()))
                return hp;
        }
        return null;
    }

    /** The first formed reactor's steam nozzle a steam run reaches (live steam), or null. */
    public static RpvSteamOutletBlockEntity nozzle(Level level, List<End> ends) {
        for (var e : ends) {
            if (LoadedWorld.blockEntity(level, e.pos()) instanceof RpvSteamOutletBlockEntity n && n.isPartOfFormedReactor() && n.getPosition() > 0) return n;
        }
        return null;
    }

    /** The first machine of a kind among the ends (a heater, or the MSR): its controller block entity. */
    public static <T extends HeatingEquipmentBlockEntity> T machine(Level level, List<End> ends, Class<T> type) {
        for (var e : ends) {
            if (e.state().getBlock() instanceof HeatingEquipmentBlock b && b.controller(level, e.pos(), e.state()) instanceof HeatingEquipmentBlockEntity be && type.isInstance(be))
                return type.cast(be);
        }
        return null;
    }
}
