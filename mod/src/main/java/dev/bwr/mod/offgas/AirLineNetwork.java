package dev.bwr.mod.offgas;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The air lines: which flanges a run of Air Line pipe joins. A breadth-first scan from one flange, made when a machine asks
 * (the machines ask about once a second and keep the answer); pipes never tick and the scan never reads an unloaded chunk.
 * A run of more than {@value #MAX_LINE_BLOCKS} pipes counts as not connected. Air Line pipe joins only air flanges.
 */
public final class AirLineNetwork {
    private AirLineNetwork() {}

    public static final int MAX_LINE_BLOCKS = 256;

    public enum Role { VACUUM_PORT, SJAE_SUCTION, SJAE_DISCHARGE, CAR_SUCTION, CAR_DISCHARGE, OFFGAS_INLET, HEATER_VENT }

    public record End(BlockPos pos, Direction face, Role role) {}

    public static Role roleAt(BlockState s, Direction face) {
        return face != null && s.getBlock() instanceof AirPort p ? p.airPortAt(s, face) : null;
    }

    /** The one connection rule: a pipe takes a pipe, or a flange on the face it meets. */
    public static boolean acceptsLineOn(BlockState s, Direction face) {
        return s.getBlock() instanceof AirLineBlock || roleAt(s, face) != null;
    }

    /** Every flange reached from the flange on {@code face} of the block at {@code from} (not that flange itself). */
    public static List<End> survey(Level level, BlockPos from, Direction face) {
        List<End> out = new ArrayList<>();
        BlockPos first = from.relative(face);
        if (!level.isLoaded(first)) return out;
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        Set<BlockPos> seen = new HashSet<>();
        visit(level, first, face, from, queue, seen, out);
        while (!queue.isEmpty() && seen.size() <= MAX_LINE_BLOCKS) {
            BlockPos at = queue.poll();
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                if (next.equals(from) || !level.isLoaded(next)) continue;
                visit(level, next, d, from, queue, seen, out);
            }
        }
        return out;
    }

    private static void visit(Level level, BlockPos pos, Direction travel, BlockPos from, ArrayDeque<BlockPos> queue, Set<BlockPos> seen, List<End> out) {
        BlockState s = level.getBlockState(pos);
        if (s.getBlock() instanceof AirLineBlock) {
            if (seen.add(pos)) queue.add(pos);
            return;
        }
        Role role = roleAt(s, travel.getOpposite());
        if (role != null && !pos.equals(from)) out.add(new End(pos.immutable(), travel.getOpposite(), role));
    }
}
