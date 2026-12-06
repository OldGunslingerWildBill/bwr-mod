package dev.bwr.mod.containment;

import dev.bwr.core.accident.ContainmentAtmosphere;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/** Loaded equipment only. Room and pool ownership are checked live before use. */
public final class ContainmentEquipmentRegistry {
    private static final Map<Level, Set<BlockPos>> ACTIVE = new WeakHashMap<>();
    private static final Map<Level, Set<BlockPos>> RECOMBINERS = new WeakHashMap<>();
    private ContainmentEquipmentRegistry() {}

    static void registerRecombiner(HydrogenRecombinerBlockEntity par) {
        Level level = par.getLevel();
        if (level != null && !level.isClientSide()) RECOMBINERS.computeIfAbsent(level, ignored -> new HashSet<>())
                .add(par.getBlockPos().immutable());
    }
    static void unregisterRecombiner(HydrogenRecombinerBlockEntity par) {
        Set<BlockPos> positions = RECOMBINERS.get(par.getLevel());
        if (positions != null) positions.remove(par.getBlockPos());
    }
    /** Recombiners known to the scan in this level, working or not (diagnostics and tests). */
    public static int registeredRecombiners(Level level) {
        Set<BlockPos> positions = RECOMBINERS.get(level);
        return positions == null ? 0 : positions.size();
    }
    /** Recombiners standing in this room that can work right now (loaded, enclosed, chimney clear). */
    public static int recombinerCount(ContainmentControllerBlockEntity room) {
        if (room == null || room.getLevel() == null) return 0;
        Level level = room.getLevel();
        Set<BlockPos> positions = RECOMBINERS.get(level);
        if (positions == null) return 0;
        int count = 0;
        for (BlockPos pos : positions) {
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof HydrogenRecombinerBlockEntity par && par.working(room)) count++;
        }
        return count;
    }

    static void register(ContainmentEquipmentBlockEntity equipment) {
        Level level = equipment.getLevel();
        if (level != null && !level.isClientSide()) ACTIVE.computeIfAbsent(level, ignored -> new HashSet<>())
                .add(equipment.getBlockPos().immutable());
    }
    static void unregister(ContainmentEquipmentBlockEntity equipment) {
        Set<BlockPos> positions = ACTIVE.get(equipment.getLevel());
        if (positions != null) positions.remove(equipment.getBlockPos());
    }
    public static ContainmentEquipmentBlockEntity find(ContainmentControllerBlockEntity room, boolean vent) {
        var all = findAll(room, vent);
        return all.isEmpty() ? null : all.get(0);
    }
    /** Every ready vent (or nitrogen supply) of the room, in a fixed order (position), so a second unit counts too. */
    public static java.util.List<ContainmentEquipmentBlockEntity> findAll(ContainmentControllerBlockEntity room, boolean vent) {
        var found = new java.util.ArrayList<ContainmentEquipmentBlockEntity>();
        if (room == null || room.getLevel() == null) return found;
        Level level = room.getLevel();
        Set<BlockPos> positions = ACTIVE.get(level);
        if (positions == null) return found;
        for (BlockPos pos : positions) {
            if (!level.isLoaded(pos)) continue;
            if (level.getBlockEntity(pos) instanceof ContainmentEquipmentBlockEntity equipment
                    && !equipment.isRemoved() && equipment.isVent() == vent && equipment.ready(room)) found.add(equipment);
        }
        found.sort(java.util.Comparator.comparingLong(e -> e.getBlockPos().asLong()));
        return found;
    }
    /** The first ready unit that is switched on, or null when none is. */
    private static ContainmentEquipmentBlockEntity firstActive(ContainmentControllerBlockEntity room, boolean vent) {
        for (var equipment : findAll(room, vent)) if (equipment.active(room)) return equipment;
        return null;
    }
    public static boolean command(ReactorControllerBlockEntity reactor, boolean vent, boolean demand) {
        if (reactor.getLevel() == null || reactor.core() == null) return false;
        var room = ContainmentControllerRegistry.linkedReactor(reactor.getLevel(), reactor.getBlockPos());
        var units = findAll(room, vent);
        if (units.isEmpty()) return false;
        for (var equipment : units) equipment.setDemand(demand);
        if (vent) reactor.core().getContainment().setVentOpen(demand);
        else if (demand) reactor.core().getContainment().setInertingCommanded(true);
        else reactor.core().getContainment().stopPurge();
        return true;
    }
    public static void apply(ReactorControllerBlockEntity reactor, ContainmentControllerBlockEntity room) {
        ContainmentAtmosphere atmosphere = reactor.core().getContainment();
        // Passive and uncommanded: whatever stands in the formed room works, nothing else does.
        atmosphere.setRecombinerCount(recombinerCount(room));
        var nitrogen = firstActive(room, false);
        // Keep purging until the target (2% oxygen) is reached, not just the combustion limit (5%).
        if (nitrogen != null && !atmosphere.isPurgedToTarget()) {
            atmosphere.setInertingCommanded(true);
            nitrogen.spendTick();
        } else if (atmosphere.isInertingCommanded()) atmosphere.stopPurge();
        var vent = firstActive(room, true);
        boolean open = vent != null;
        atmosphere.setVentOpen(open);
        if (open) vent.spendTick();
    }
}
