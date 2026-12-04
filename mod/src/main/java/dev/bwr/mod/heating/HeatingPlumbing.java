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
        List<End> found = new ArrayList<>();
        Set<BlockPos> through = new HashSet<>();
        if (ownRoot != null) through.add(ownRoot);
        walk(level, start, out, steam, 1.0, 0, found, through);
        return found;
    }

    private static void walk(Level level, BlockPos start, Direction out, boolean steam, double opening, int depth, List<End> found, Set<BlockPos> through) {
        var graph = PipeTopology.get(level, start, out, steam, false);
        if (graph.truncated()) return;
        for (var route : PipeTopology.routes(level, graph)) {
            var node = route.node();
            if (node.kind() != PipeTopology.Kind.END || route.opening() <= 0) continue;
            double narrow = Math.min(opening, route.opening());
            var s = node.state();
            found.add(new End(node.pos(), node.face(), s, narrow));
            if (s.getBlock() instanceof HeatingEquipmentBlock machine && depth < MAX_MACHINES_IN_SERIES) {
                var next = machine.passThrough(node.pos(), s, node.face());
                if (next != null && through.add(machine.root(node.pos(), s)))
                    walk(level, next.pos(), next.face(), steam, narrow, depth + 1, found, through);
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
