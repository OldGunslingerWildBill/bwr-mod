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
 * when the machine is out of service, so an old or default save carries nothing new), the cascade line (steam line to the next
 * heater's DRAIN_IN, or to a cascade inlet on a condenser's shell), and the shared readout helpers. The cascade is followed as mass
 * and enthalpy only. Nothing here decides anything for the plant: the machine is in service because the player
 * left it so, and runs on the water, steam and drains the player piped to it.
 */
public abstract class HeatingEquipmentBlockEntity extends BlockEntity {
    protected boolean inService = true;
    /** Condensed steam and separated water waiting to leave through the drain flange this tick, kg; water that had nowhere to go, kg. */
    protected double drainHoldKg, lostKg;
    /** Heat content of {@link #drainHoldKg}, kJ: the water carries its heat to wherever it goes. */
    protected double drainHoldKJ;
    /** Where the drain flange is piped to, by the last survey. */
    protected HeatingPlumbing.DrainRoute drainRoute = HeatingPlumbing.DrainRoute.UNPIPED;
    protected long surveyAt = Long.MIN_VALUE;
    /** Water of unknown history (an older save, steam condensed in a machine that is not working) is taken to be this warm, degC. */
    protected static final double DEFAULT_DRAIN_C = 40.0;

    protected HeatingEquipmentBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) { super(type, pos, state); }

    public final boolean inService() { return inService; }

    public void setInService(boolean on) {
        if (inService == on) return;
        inService = on;
        setChanged();
        if (level != null && !level.isClientSide()) level.sendBlockUpdated(getBlockPos(), getBlockState(), getBlockState(), 3);
    }

    /** The drain flange is piped to something that takes the water: a heater's DRAIN_IN or a condenser. */
    public final boolean drainConnected() { return drainConnectedAny(); }
    protected boolean drainConnectedAny() { return drainRoute.heater() || drainRoute.condenser(); }
    public final HeatingPlumbing.DrainRoute drainRoute() { return drainRoute; }
    public final double lostDrainKg() { return lostKg; }
    /** A second readout line: the drains, in and out, how hot, and where they go. */
    public abstract Component drainStatus();

    public abstract Component status();
    public abstract void serverTick(Level level, BlockPos pos, BlockState state);

    protected final boolean dueForSurvey(long t) { return surveyAt == Long.MIN_VALUE || t - surveyAt >= 20 || t < surveyAt; }

    protected final HeatingEquipmentBlock machine() { return (HeatingEquipmentBlock) getBlockState().getBlock(); }

    /** Where the drain flange {@code role} of this machine is piped to. */
    protected final HeatingPlumbing.DrainRoute surveyDrain(Level l, BlockPos root, BlockState rs, String role) {
        var drain = machine().spot(root, rs, role);
        return drain == null ? HeatingPlumbing.DrainRoute.UNPIPED : HeatingPlumbing.drainRoute(l, drain.pos(), drain.face(), root);
    }

    /**
     * Send {@code kg} of drain water holding {@code kJ} of heat down {@code route}: into the heater it is piped to, or into the hotwell of
     * the condenser (the heater drain inlet and the make-up flange both end there), with the heat it has. Returns what was taken; the
     * caller counts the rest as lost.
     */
    protected final double deliver(Level l, HeatingPlumbing.DrainRoute route, double kg, double kJ) {
        if (!(kg > 0) || route.target() == null) return 0;
        if (route.heater()) {
            if (LoadedWorld.blockEntity(l, route.target()) instanceof FeedwaterHeaterBlockEntity next && next != this) { next.acceptDrain(kg, kJ, this); return kg; }
            return 0;
        }
        if (route.condenser() && LoadedWorld.blockEntity(l, route.target()) instanceof CondenserBlockEntity c && c.ready()) {
            double taken = c.plant().fillMakeup(kg, kJ / kg, false);
            c.noteHeaterDrain(taken, kJ / kg);
            c.setChanged();
            return taken;
        }
        return 0;
    }

    /** The name a string stage goes by in the plant: HP heater 1 is the hottest, LP heater 1 the coldest. */
    public static String stageName(int stage) {
        return stage >= dev.bwr.core.feedwater.FeedwaterHeaterString.LP_STAGES
                ? "HP heater " + (dev.bwr.core.feedwater.FeedwaterHeaterString.STAGES - stage) : "LP heater " + (stage + 1);
    }

    /** Where a drain that follows {@code route} ends, for a readout. */
    protected final Component destination(Level l, HeatingPlumbing.DrainRoute route) {
        return switch (route.kind()) {
            case HEATER -> l != null && LoadedWorld.blockEntity(l, route.target()) instanceof FeedwaterHeaterBlockEntity h ? h.nameForDrain() : Component.translatable("status.bwr.heating.drain.to.heater");
            case CONDENSER_INLET -> Component.translatable("status.bwr.heating.drain.to.condenser_inlet");
            case CONDENSER_MAKEUP -> Component.translatable("status.bwr.heating.drain.to.condenser_makeup");
            case SHUT -> Component.translatable("status.bwr.heating.drain.to.shut");
            default -> Component.translatable("status.bwr.heating.drain.to.lost");
        };
    }

    protected static String f(double v, int digits) { return String.format(java.util.Locale.ROOT, "%." + digits + "f", v); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!inService) t.putBoolean("OutOfService", true);
        // Absent (and so 0) in every older save.
        if (drainHoldKg > 0) { t.putDouble("DrainHoldKg", drainHoldKg); t.putDouble("DrainHoldKJ", drainHoldKJ); }
        if (lostKg > 0) t.putDouble("LostDrainKg", lostKg);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        inService = !t.getBoolean("OutOfService");
        drainHoldKg = t.contains("DrainHoldKg") ? Math.max(0.0, t.getDouble("DrainHoldKg")) : 0.0;
        // A save from before the heat was kept with the water: taken at the default temperature.
        drainHoldKJ = t.contains("DrainHoldKJ") ? Math.max(0.0, t.getDouble("DrainHoldKJ")) : drainHoldKg * Saturation.subcooledLiquidEnthalpyKJPerKg(DEFAULT_DRAIN_C);
        lostKg = t.contains("LostDrainKg") ? Math.max(0.0, t.getDouble("LostDrainKg")) : 0.0;
    }
}
