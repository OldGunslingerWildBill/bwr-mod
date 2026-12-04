package dev.bwr.mod.radwaste;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.piping.PipeTopology;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** Finds the machine at the far end of a water line, by the pipe survey the plant already uses (loaded chunks only). */
public final class RadwasteLines {
    private RadwasteLines() {}

    /** The first machine of {@code type} reached from the flange cell {@code from} through its face {@code out}, whose flange of {@code role} the line ends on; or null. */
    public static <T extends RadwasteBlockEntity> T reach(Level level, BlockPos from, Direction out, Class<T> type, String role) {
        if (level == null || from == null || out == null || !LoadedWorld.available(level, from)) return null;
        var graph = PipeTopology.get(level, from, out, false, false);
        if (graph.truncated()) return null;
        for (var route : PipeTopology.routes(level, graph)) {
            var node = route.node();
            if (node.kind() != PipeTopology.Kind.END || node.state() == null || route.opening() <= 0) continue;
            if (!(node.state().getBlock() instanceof RadwasteBlock block) || !block.hasPort(node.state(), node.face(), role)) continue;
            if (!LoadedWorld.available(level, node.pos())) continue;
            var be = BigMachineBlock.controllerOf(level, node.pos(), node.state());
            if (type.isInstance(be)) return type.cast(be);
        }
        return null;
    }

    /** As {@link #reach} for the flange named {@code fromRole} of the machine whose controller is {@code be}. */
    public static <T extends RadwasteBlockEntity> T reach(RadwasteBlockEntity be, String fromRole, Class<T> type, String role) {
        var level = be.getLevel();
        var state = be.getBlockState();
        if (level == null || !(state.getBlock() instanceof RadwasteBlock block)) return null;
        BlockPos at = block.portPos(be.getBlockPos(), state, fromRole);
        Direction face = block.portFace(state, fromRole);
        return at == null ? null : reach(level, at, face, type, role);
    }

    public static List<RadwasteBlockEntity> none() { return new ArrayList<>(); }
}
