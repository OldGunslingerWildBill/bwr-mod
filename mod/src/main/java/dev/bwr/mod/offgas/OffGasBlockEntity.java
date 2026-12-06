package dev.bwr.mod.offgas;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/** Holds one {@link OffGasSystem}; steps it once a second. What it received since the last step is the activity reading. */
public class OffGasBlockEntity extends BlockEntity {
    private final OffGasSystem system = new OffGasSystem();

    public OffGasBlockEntity(BlockPos p, BlockState s) { super(BwrBlockEntities.OFF_GAS.get(), p, s); }

    public OffGasSystem system() { return system; }

    public void accept(GasMix mix) { system.accept(mix); setChanged(); }

    public Component status() {
        return Component.translatable("status.bwr.off_gas", String.format("%.2e", system.inletBqPerS()),
                String.format("%.0f", system.inletMicroCiPerS()), String.format("%.2e", system.heldBq()), String.format("%.2e", system.stackBqPerS()),
                Component.translatable(system.recombiner() ? "status.bwr.on" : "status.bwr.off"));
    }

    public static void serverTick(Level l, BlockPos p, BlockState s, OffGasBlockEntity be) {
        if (l.getGameTime() % 20 != 0) return;
        // with no tank hook (no Mekanism) the gas is released to the stack and only counted (docs/A63-FUEL-OFFGAS-DESIGN.md section 5)
        if (OffGasOutput.Hook.get() == null) be.system.releaseOutletToStack();
        if (be.system.idle() && be.system.inletBqPerS() == 0 && be.system.stackBqPerS() == 0) { be.system.step(1); return; }
        be.system.step(1);
        var out = OffGasOutput.Hook.get();
        if (out != null) out.push(l, p, s, be.system);
        be.setChanged();
    }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!system.idle() || !system.recombiner() || system.totalInletBq() > 0) {
            ListTag list = new ListTag();
            for (double d : system.toArray()) list.add(DoubleTag.valueOf(d));
            t.put("OffGas", list);
        }
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        if (t.contains("OffGas", Tag.TAG_LIST)) {
            ListTag list = t.getList("OffGas", Tag.TAG_DOUBLE);
            double[] a = new double[list.size()];
            for (int i = 0; i < a.length; i++) a[i] = list.getDouble(i);
            system.fromArray(a);
        }
    }
}
