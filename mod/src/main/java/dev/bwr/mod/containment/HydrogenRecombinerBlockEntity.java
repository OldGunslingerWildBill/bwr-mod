package dev.bwr.mod.containment;

import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.world.BlockScan;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Holds no state and has no ticker: it exists so the containment equipment scan can find the recombiner. */
public final class HydrogenRecombinerBlockEntity extends BlockEntity {
    public HydrogenRecombinerBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.HYDROGEN_RECOMBINER.get(), pos, state);
    }

    /** Standing in the formed room, with the cell above clear for the chimney. */
    public boolean working(ContainmentControllerBlockEntity room) {
        return level != null && room != null && !isRemoved() && room.encloses(worldPosition)
                && BlockScan.clear(level.getBlockState(worldPosition.above()));
    }

    /** What a computer reads: whether this unit counts, and the room's hydrogen and the recombiners' total work. */
    public java.util.Map<String, Object> status() {
        var out = new java.util.LinkedHashMap<String, Object>();
        var room = level == null ? null : ContainmentControllerRegistry.roomAt(level, worldPosition);
        boolean chimney = level != null && BlockScan.clear(level.getBlockState(worldPosition.above()));
        out.put("inFormedRoom", room != null);
        out.put("chimneyClear", chimney);
        out.put("working", room != null && working(room));
        out.put("startsAtHydrogenPercent", 100.0 * dev.bwr.core.accident.ContainmentAtmosphere.RECOMBINER_START_FRACTION);
        if (room != null && level != null) for (BlockPos reactorPos : room.linkedReactors()) {
            if (!level.isLoaded(reactorPos) || !(level.getBlockEntity(reactorPos)
                    instanceof dev.bwr.mod.reactor.ReactorControllerBlockEntity reactor) || reactor.core() == null) continue;
            var atmosphere = reactor.core().getContainment();
            out.put("recombinersInRoom", atmosphere.getRecombinerCount());
            out.put("roomRemovalKgPerHour", atmosphere.getRecombinerRateKgPerH());
            out.put("drywellHydrogenPercent", atmosphere.getDrywellHydrogenPercent());
            out.put("drywellOxygenPercent", atmosphere.getDrywellOxygenPercent());
            break;
        }
        return out;
    }

    @Override public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        if (level instanceof ServerLevel) ContainmentEquipmentRegistry.registerRecombiner(this);
    }
    @Override public void onLoad() { super.onLoad(); if (level instanceof ServerLevel) ContainmentEquipmentRegistry.registerRecombiner(this); }
    @Override public void setRemoved() { ContainmentEquipmentRegistry.unregisterRecombiner(this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { ContainmentEquipmentRegistry.unregisterRecombiner(this); super.onChunkUnloaded(); }
}
