package dev.bwr.mod.radwaste;

import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** The load of a placed drum or HIC. It never ticks: the stored activity is as of its stamp and decays when read. */
public class WasteContainerBlockEntity extends BlockEntity implements WasteSources.Emitter {
    private WastePackage pack = new WastePackage();

    public WasteContainerBlockEntity(BlockPos pos, BlockState state) { super(BwrBlockEntities.WASTE_CONTAINER.get(), pos, state); }

    public WastePackage pack() { return pack; }
    public void setPack(WastePackage p) { pack = p; setChanged(); }

    @Override public Vec3 center() {
        var s = getBlockState();
        if (s.getBlock() instanceof HicBlock b && s.getValue(HicBlock.FORMED)) return b.layoutOf().bounds(worldPosition, s.getValue(HicBlock.FACING)).getCenter();
        return Vec3.atCenterOf(worldPosition);
    }
    @Override public double gammaWattsNow(long t) { return pack.bankAt(t).gammaWatts(); }
    @Override public double transmission() { return getBlockState().getBlock() instanceof HicBlock ? HicBlock.transmission() : ((WasteContainerBlock) getBlockState().getBlock()).transmission(); }

    @Override public void onLoad() { super.onLoad(); WasteSources.add(level, this); }
    @Override public void setLevel(net.minecraft.world.level.Level l) { super.setLevel(l); if (!isRemoved()) WasteSources.add(l, this); }
    @Override public void setRemoved() { WasteSources.remove(level, this); super.setRemoved(); }
    @Override public void onChunkUnloaded() { WasteSources.remove(level, this); super.onChunkUnloaded(); }

    @Override protected void collectImplicitComponents(DataComponentMap.Builder b) {
        super.collectImplicitComponents(b);
        if (!pack.isEmpty()) b.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(pack));
    }

    @Override protected void applyImplicitComponents(DataComponentInput in) {
        super.applyImplicitComponents(in);
        var d = in.get(BwrDataComponents.WASTE_LOAD.get());
        pack = d == null ? new WastePackage() : d.toPackage();
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.saveAdditional(tag, r);
        if (!pack.isEmpty()) WasteLoadData.CODEC.encodeStart(NbtOps.INSTANCE, WasteLoadData.of(pack)).result().ifPresent(t -> tag.put("Waste", t));
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider r) {
        super.loadAdditional(tag, r);
        pack = tag.contains("Waste") ? WasteLoadData.CODEC.parse(NbtOps.INSTANCE, tag.get("Waste")).result().map(WasteLoadData::toPackage).orElseGet(WastePackage::new) : new WastePackage();
    }
}
