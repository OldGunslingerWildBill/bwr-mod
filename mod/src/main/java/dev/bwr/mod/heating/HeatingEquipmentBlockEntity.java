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
    /**
     * A steam valve in a cascade line throttles it. Last tick's flow passed down the line and flow the valve held back that went straight to the
     * condenser, kg/s (readouts, not saved); and, total since the world was made, the held-back mass that could not be sent to any condenser
     * (it is in {@link #lostKg} too), kg.
     */
    protected double passedKgPerS, bypassKgPerS, bypassLostKg;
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
    /** Steam valve in the cascade line: its opening (0..1; 1 with no valve), what passed down the line and what it held back and sent to the condenser, kg/s; the held-back mass that had no condenser to go to, kg. */
    public double valveOpening() { return drainRoute.piped() ? drainRoute.opening() : 1.0; }
    public final double passedKgPerS() { return passedKgPerS; }
    public final double bypassKgPerS() { return bypassKgPerS; }
    public final double bypassLostKg() { return bypassLostKg; }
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
        if (route.condenser() && LoadedWorld.blockEntity(l, route.target()) instanceof CondenserBlockEntity c && c.ready()) return intoCondenser(c, kg, kJ);
        return 0;
    }

    private static double intoCondenser(CondenserBlockEntity c, double kg, double kJ) {
        double taken = c.plant().fillMakeup(kg, kJ / kg, false);
        c.noteHeaterDrain(taken, kJ / kg);
        c.setChanged();
        return taken;
    }

    /** Start of a tick's flow readouts ({@link #passedKgPerS}, {@link #bypassKgPerS}). */
    protected final void resetFlowReadout() { passedKgPerS = bypassKgPerS = 0; }

    /**
     * As {@link #deliver}, through the steam valve (if any) in the line: only the line's opening of the drain passes down it; the rest is not
     * lost, it goes straight to the condenser the cascade ends at ({@link #cascadeCondenser}), with its enthalpy. With no condenser to be
     * had it is lost as before, and counted in {@link #bypassLostKg}. Returns the mass taken; the caller counts the rest as lost.
     */
    protected final double deliverThrottled(Level l, HeatingPlumbing.DrainRoute route, double kg, double kJ) {
        if (!(kg > 0)) return 0;
        double a = route.passFraction();
        double passKg = kg * a;
        double passed = passKg > 0 ? deliver(l, route, passKg, kJ * a) : 0;
        passedKgPerS += passed * 20;
        double heldKg = kg - passKg;
        if (!(heldKg > 1e-12)) return passed;
        return passed + bypass(l, route, heldKg, kJ * (heldKg / kg));
    }

    /** Send what a valve in the line to {@code route} held back to the condenser that line ends at. Returns what was taken; the rest is lost, and counted. */
    protected final double bypass(Level l, HeatingPlumbing.DrainRoute route, double heldKg, double heldKJ) {
        var c = condenserOf(l, route, 0);
        double bypassed = c == null ? 0 : intoCondenser(c, heldKg, heldKJ);
        bypassKgPerS += bypassed * 20;
        bypassLostKg += heldKg - bypassed;
        return bypassed;
    }

    /** The condenser a line ends at: the one it is piped to, or the one the heater it is piped to cascades to (and so on down). Null if none is reachable. */
    protected final CondenserBlockEntity condenserOf(Level l, HeatingPlumbing.DrainRoute route, int depth) {
        if (depth > 8 || route.target() == null) return null;
        if (route.condenser()) return LoadedWorld.blockEntity(l, route.target()) instanceof CondenserBlockEntity c && c.ready() ? c : null;
        if (route.heater() && LoadedWorld.blockEntity(l, route.target()) instanceof FeedwaterHeaterBlockEntity h && h != this) return h.cascadeCondenser(l, depth + 1);
        return null;
    }

    /** The condenser this machine's own cascade line ends at, or null. */
    protected CondenserBlockEntity cascadeCondenser(Level l, int depth) { return condenserOf(l, drainRoute, depth); }

    /**
     * The condenser at the end of this machine's cascade line, for a stream piped to this machine that it does not take (a feed pump
     * turbine's exhaust that is too cool for the shell, TURBINE-DRIVEN-PUMPS.md): it goes on to the condenser so that no mass is lost.
     */
    public final CondenserBlockEntity cascadeEnd(Level l) { return cascadeCondenser(l, 0); }

    /** Puts {@code kg} holding {@code kJ} into a condenser's hotwell, as a cascade line that ends on its shell does. Returns what was taken. */
    public static double sendToCondenser(CondenserBlockEntity c, double kg, double kJ) { return kg > 0 && c != null && c.ready() ? intoCondenser(c, kg, kJ) : 0; }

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
            default -> Component.translatable("status.bwr.heating.drain.to.lost");
        };
    }

    /** The valve part of a readout: its opening, what passed and what it sent to the condenser. Empty when no valve throttles the line and nothing was bypassed. */
    protected final Component valveStatus() {
        if (!drainRoute.piped() || (drainRoute.opening() >= 1.0 && !(bypassKgPerS > 0))) return Component.empty();
        return Component.translatable("status.bwr.heating.valve", f(100 * drainRoute.opening(), 0), f(passedKgPerS, 1), f(bypassKgPerS, 1));
    }

    protected static String f(double v, int digits) { return String.format(java.util.Locale.ROOT, "%." + digits + "f", v); }

    @Override protected void saveAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.saveAdditional(t, r);
        if (!inService) t.putBoolean("OutOfService", true);
        // Absent (and so 0) in every older save.
        if (drainHoldKg > 0) { t.putDouble("DrainHoldKg", drainHoldKg); t.putDouble("DrainHoldKJ", drainHoldKJ); }
        if (lostKg > 0) t.putDouble("LostDrainKg", lostKg);
        if (bypassLostKg > 0) t.putDouble("BypassLostKg", bypassLostKg);
    }

    @Override protected void loadAdditional(CompoundTag t, HolderLookup.Provider r) {
        super.loadAdditional(t, r);
        inService = !t.getBoolean("OutOfService");
        drainHoldKg = t.contains("DrainHoldKg") ? Math.max(0.0, t.getDouble("DrainHoldKg")) : 0.0;
        // A save from before the heat was kept with the water: taken at the default temperature.
        drainHoldKJ = t.contains("DrainHoldKJ") ? Math.max(0.0, t.getDouble("DrainHoldKJ")) : drainHoldKg * Saturation.subcooledLiquidEnthalpyKJPerKg(DEFAULT_DRAIN_C);
        lostKg = t.contains("LostDrainKg") ? Math.max(0.0, t.getDouble("LostDrainKg")) : 0.0;
        bypassLostKg = t.contains("BypassLostKg") ? Math.max(0.0, t.getDouble("BypassLostKg")) : 0.0;
    }
}
