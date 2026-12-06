package dev.bwr.mod.heating;

import dev.bwr.core.thermal.Saturation;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.world.LoadedWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The controller block entity of a feedwater heater or the moisture separator reheater: the service switch (written to the save only
 * when the machine is out of service, so an old or default save carries nothing new), the drain return to a condenser's make-up
 * flange, and the shared readout helpers. Nothing here decides anything for the plant: the machine is in service because the player
 * left it so, and runs on the water, steam and drains the player piped to it.
 */
public abstract class HeatingEquipmentBlockEntity extends BlockEntity {
    protected boolean inService = true;
    /** Condensed steam and separated water waiting to leave through the drain flange this tick, kg; water that had nowhere to go, kg. */
    protected double drainHoldKg, lostKg;
    protected BlockPos condenserPos;
    protected long surveyAt = Long.MIN_VALUE;

    protected HeatingEquipmentBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    public final boolean inService() { return inService; }

    public void setInService(boolean on) {
        if (inService == on) return;
        inService = on;
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
    }

    public final boolean drainConnected() { return condenserPos != null; }
    public final double lostDrainKg() { return lostKg; }

    public abstract Component status();
    public abstract void serverTick(Level level, BlockPos pos, BlockState state);

    protected final boolean dueForSurvey(long t) { return surveyAt == Long.MIN_VALUE || t - surveyAt >= 20 || t < surveyAt; }

    protected final HeatingEquipmentBlock machine() { return (HeatingEquipmentBlock) getBlockState().getBlock(); }

    /** Which condenser a drain flange of this machine reaches: the first of {@code roles} whose run ends at a condenser make-up flange. */
    protected final void surveyDrain(Level l, BlockPos root, BlockState rs, String... roles) {
        condenserPos = null;
        for (String role : roles) {
            var drain = machine().spot(root, rs, role);
            if (drain == null) continue;
            var c = HeatingPlumbing.condenser(l, HeatingPlumbing.ends(l, drain.pos(), drain.face(), false, root));
            if (c != null) { condenserPos = c.getBlockPos(); return; }
        }
    }

    /** Return {@code kg} of drain water at {@code tempC} to the condenser hotwell through the make-up flange; what does not arrive is lost. */
    protected final double returnToCondenser(Level l, double kg, double tempC) {
        if (!(kg > 0)) return 0;
        double taken = 0;
        if (condenserPos != null && LoadedWorld.blockEntity(l, condenserPos) instanceof CondenserBlockEntity c && c.ready()) {
            taken = c.plant().fillMakeup(kg, Saturation.subcooledLiquidEnthalpyKJPerKg(tempC), false);
            c.setChanged();
        }
        lostKg += kg - taken;
        return taken;
    }

    protected static String f(double v, int digits) { return String.format(java.util.Locale.ROOT, "%." + digits + "f", v); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!inService) t.putBoolean("OutOfService", true);
        // Absent (and so 0) in every older save.
        if (drainHoldKg > 0) t.putDouble("DrainHoldKg", drainHoldKg);
        if (lostKg > 0) t.putDouble("LostDrainKg", lostKg);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        inService = !t.getBoolean("OutOfService");
        drainHoldKg = t.contains("DrainHoldKg") ? Math.max(0.0, t.getDouble("DrainHoldKg")) : 0.0;
        lostKg = t.contains("LostDrainKg") ? Math.max(0.0, t.getDouble("LostDrainKg")) : 0.0;
    }
}
