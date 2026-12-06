package dev.bwr.mod.refuelling;

import dev.bwr.core.refuelling.BridgeMotion;
import dev.bwr.core.refuelling.BridgeMotion.Point;
import dev.bwr.core.refuelling.CraneMotion;
import dev.bwr.core.refuelling.PlugLift;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskLayout;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.CaskTransporterEntity;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity.Kind;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity.Loc;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity.Move;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * The building crane's dry storage cask lifts (CASK UP / CASK DOWN): a cask from a cask pad (an open, loaded one too, so it can be sealed out of the water), or from the cask transporter, onto a
 * cask pad or onto a transporter. The cask hangs from the hook on two slings to its lifting lugs ({@link #HANG_M} under the hook), as the item
 * the crane holds (the same slot as a turbine hall load; the item carries the whole load: fuel, seal, temperatures).
 *
 * <h2>The shaft rule</h2>
 * The reactor building's equipment hatch is the open vertical column a cask goes down to reach a transporter. The crane lowers a cask onto a transporter
 * only when
 * <ol>
 *   <li>the transporter is parked (nobody driving it, not moving) and empty, and under the crane's reach;</li>
 *   <li>the whole column the cask sweeps, its 3 x 3 m footprint round the transporter's bay axis from the deck up to the height the hook carries it at, is
 *   clear: no block with a shape in it (air and water pass); the first block found is named;</li>
 *   <li>the runway is high enough for the hook to carry it clear of the deck.</li>
 * </ol>
 * The same sweep is made when a cask is taken from a pad or from a transporter. Nothing moves otherwise, and the message says what is wrong.
 * A cask weighs, for the hook, its canister: {@value #CANISTER_T} t and 0.3 t for each assembly, far under the crane's rating; the overpack's own
 * weight only matters to the transporter.
 */
public final class CaskLifts {
    private CaskLifts() {
    }

    /** From the hook down to the foot of the cask on its slings (the lid is 5.6 m, the slings 2.2 m). */
    public static final double HANG_M = CaskLayout.HEIGHT + 2.2;
    public static final double CANISTER_T = 38.0;
    public static final double PER_ASSEMBLY_T = 0.3;
    private static final double FOOTPRINT_HALF = 1.5;

    public static boolean isCaskLoc(Loc l) {
        return l.kind() == Kind.CASK_PAD || l.kind() == Kind.CASK_TRANSPORTER;
    }

    public static boolean isCaskItem(ItemStack s) {
        return !s.isEmpty() && s.is(BwrItems.CASK.get());
    }

    public static boolean isCaskMove(BuildingCraneBlockEntity c, Move m) {
        return isCaskLoc(m.from()) || isCaskLoc(m.to()) || (m.from().kind() == Kind.HELD && isCaskItem(c.carriedTurbine()));
    }

    private static Component tr(String key, String english, Object... args) {
        return BwrText.tr("status.bwr.cask_crane." + key, english, args);
    }

    public static double massT(CaskPayload p) {
        return CANISTER_T + PER_ASSEMBLY_T * p.count();
    }

    public static String summary(ItemStack load) {
        CaskPayload p = load.getOrDefault(BwrDataComponents.CASK_PAYLOAD.get(), CaskPayload.EMPTY);
        return String.format(Locale.ROOT, "a dry storage cask (%d assemblies, %s, %.0f t)", p.count(), p.sealed() ? "sealed" : "open", massT(p));
    }

    // ------------------------------------------------------------------------------------------------ places

    /** The transporter whose middle is within 1.5 m of the place {@code at}, or null. */
    @Nullable
    public static CaskTransporterEntity transporterAt(Level level, BlockPos at) {
        return CaskTransporterEntity.near(level, at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 4.0).stream()
                .filter(t -> Math.hypot(t.getX() - (at.getX() + 0.5), t.getZ() - (at.getZ() + 0.5)) <= 1.5)
                .min(Comparator.comparingDouble(t -> Math.hypot(t.getX() - (at.getX() + 0.5), t.getZ() - (at.getZ() + 0.5)))).orElse(null);
    }

    public static Loc transporterLoc(CaskTransporterEntity t) {
        return new Loc(Kind.CASK_TRANSPORTER, BlockPos.containing(t.getX(), t.getY(), t.getZ()), 0);
    }

    static Point column(BuildingCraneBlockEntity c, Loc loc) {
        if (loc.kind() == Kind.CASK_TRANSPORTER) {
            CaskTransporterEntity t = transporterAt(c.getLevel(), loc.at());
            return t == null ? new Point(loc.at().getX() + 0.5, 0, loc.at().getZ() + 0.5) : new Point(t.getX(), 0, t.getZ());
        }
        return new Point(loc.at().getX() + 0.5, 0, loc.at().getZ() + 0.5);
    }

    static BridgeMotion.Stop stop(BuildingCraneBlockEntity c, Loc loc) {
        Point col = column(c, loc);
        double base;
        if (loc.kind() == Kind.CASK_TRANSPORTER) {
            CaskTransporterEntity t = transporterAt(c.getLevel(), loc.at());
            base = t == null ? loc.at().getY() + CaskTransporterEntity.DECK : t.bedTopY();
        } else {
            base = loc.at().getY() + 1.0;
        }
        return new BridgeMotion.Stop(col.x(), col.z(), base + HANG_M, Double.NaN);
    }

    // ------------------------------------------------------------------------------------------------ the shaft

    /** The first block with a shape in the column of the cask's footprint from {@code yFrom} to {@code yTo} (world Y), ignoring the cask's own cells; null if clear. */
    @Nullable
    public static Component sweepProblem(Level level, double cx, double cz, double yFrom, double yTo, @Nullable BlockPos ownCtrl) {
        int x0 = (int) Math.floor(cx - FOOTPRINT_HALF + 1e-6), x1 = (int) Math.floor(cx + FOOTPRINT_HALF - 1e-6);
        int z0 = (int) Math.floor(cz - FOOTPRINT_HALF + 1e-6), z1 = (int) Math.floor(cz + FOOTPRINT_HALF - 1e-6);
        int y0 = (int) Math.floor(yFrom + 1e-6), y1 = (int) Math.floor(yTo - 1e-6);
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                for (int z = z0; z <= z1; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (!level.hasChunkAt(p)) {
                        return tr("unloaded", "Part of the shaft is in an unloaded chunk (at %s).", p.toShortString());
                    }
                    BlockState s = level.getBlockState(p);
                    if (s.isAir() || s.getCollisionShape(level, p).isEmpty()) {
                        continue;
                    }
                    if (s.is(BwrBlocks.CASK.get()) && ownCtrl != null && inCask(ownCtrl, p)) {
                        continue;
                    }
                    return tr("shaft_blocked", "The shaft is blocked: %s at %s is in the way of the cask (its 3 x 3 m column must be clear from the deck up to the height the hook carries it at).",
                            s.getBlock().getName(), p.toShortString());
                }
            }
        }
        return null;
    }

    private static boolean inCask(BlockPos ctrl, BlockPos p) {
        return Math.abs(p.getX() - ctrl.getX()) <= 1 && Math.abs(p.getZ() - ctrl.getZ()) <= 1 && p.getY() >= ctrl.getY() && p.getY() < ctrl.getY() + CaskLayout.CELLS_HIGH;
    }

    /** The height the foot of the cask is carried at: the hook at its rest height. */
    static double carryBaseY(BuildingCraneBlockEntity c) {
        return c.site().homeY() - HANG_M;
    }

    // ------------------------------------------------------------------------------------------------ refusals

    @Nullable
    static Component refuse(BuildingCraneBlockEntity c, Move m) {
        Level level = c.getLevel();
        Loc from = m.from(), to = m.to();
        boolean held = from.kind() == Kind.HELD;
        ItemStack carried = c.carriedTurbine();
        if (held && !isCaskItem(carried)) {
            return BwrText.tr("status.bwr.building_crane.nothing_held", "The hook is not holding anything.");
        }
        if ((!held && !isCaskLoc(from)) || !isCaskLoc(to)) {
            return tr("bad_move", "A cask goes between a cask pad and a cask transporter.");
        }
        if (!held && from.kind() == to.kind() && from.at().equals(to.at())) {
            return BwrText.tr("status.bwr.refuelling_bridge.same_place", "That move starts and ends in the same place.");
        }
        CaskPayload load;
        CaskTransporterEntity source = null;
        if (held) {
            load = carried.getOrDefault(BwrDataComponents.CASK_PAYLOAD.get(), CaskPayload.EMPTY);
        } else if (from.kind() == Kind.CASK_PAD) {
            if (!(level.getBlockEntity(from.at().above()) instanceof CaskBlockEntity cask)) {
                return tr("no_cask_on_pad", "There is no cask on the pad at %s.", from.at().toShortString());
            }
            load = cask.payload();
            // An open (unsealed) loaded cask may be lifted off its pad, out of the pool: it is drained, dried and welded out of the water.
            if (carryBaseY(c) < from.at().getY() + 1) {
                return railsLow(from.at().getY() + 1);
            }
            Component why = sweepProblem(level, from.at().getX() + 0.5, from.at().getZ() + 0.5, from.at().getY() + 1, carryBaseY(c) + CaskLayout.HEIGHT, from.at().above());
            if (why != null) {
                return why;
            }
        } else {
            source = transporterAt(level, from.at());
            if (source == null || !source.hasCask()) {
                return tr("no_cask_on_transporter", "There is no loaded cask transporter at %s.", from.at().toShortString());
            }
            if (!source.parked()) {
                return tr("not_parked", "The transporter is not parked: stop it and get out first.");
            }
            load = source.cask();
            Component why = sealedProblem(load);
            if (why != null) {
                return why;
            }
            why = sweepProblem(level, source.getX(), source.getZ(), source.bedTopY(), carryBaseY(c) + CaskLayout.HEIGHT, null);
            if (why != null) {
                return why;
            }
        }
        double mass = massT(load);
        if (mass > PlugLift.RATED_CAPACITY_T) {
            return tr("overweight", "The cask is %s t: over the crane's rating of %s t.", String.format(Locale.ROOT, "%.0f", mass), String.format(Locale.ROOT, "%.0f", PlugLift.RATED_CAPACITY_T));
        }
        if (to.kind() == Kind.CASK_PAD) {
            boolean back = from.kind() == Kind.CASK_PAD && to.at().equals(from.at());
            Component why = back ? null : Casks.siteProblem(level, to.at());
            if (why != null) {
                return why;
            }
            Component reach = reach(c, to.at().getX() + 0.5, to.at().getZ() + 0.5);
            if (reach != null) {
                return reach;
            }
            if (carryBaseY(c) < to.at().getY() + 1) {
                return railsLow(to.at().getY() + 1);
            }
        } else {
            Component open = sealedProblem(load);
            if (open != null) {
                return open;
            }
            CaskTransporterEntity t = transporterAt(level, to.at());
            if (t == null) {
                return tr("no_transporter", "There is no cask transporter at %s for the cask to go down to: park one under the shaft.", to.at().toShortString());
            }
            if (!t.parked()) {
                return tr("not_parked", "The transporter is not parked: stop it and get out first.");
            }
            if (t.hasCask() && t != source) {
                return tr("transporter_full", "That transporter already carries a cask.");
            }
            if (carryBaseY(c) < t.bedTopY()) {
                return railsLow(t.bedTopY());
            }
            Component reach = reach(c, t.getX(), t.getZ());
            if (reach != null) {
                return reach;
            }
            Component why = sweepProblem(level, t.getX(), t.getZ(), t.bedTopY(), carryBaseY(c) + CaskLayout.HEIGHT, null);
            if (why != null) {
                return why;
            }
        }
        return null;
    }

    @Nullable
    private static Component sealedProblem(CaskPayload p) {
        if (p.count() > 0 && !p.sealed()) {
            return tr("not_sealed", "The canister is not sealed: only a sealed (or empty) cask goes onto a transporter. Lift it out of the pool onto a dry pad, seal it there (on the cask's screen), then lift it again.");
        }
        return null;
    }

    private static Component railsLow(double floorY) {
        return tr("rails_too_low", "The runway is too low: the cask hangs %s m under the hook. Raise the rails to y %s or higher.",
                String.format(Locale.ROOT, "%.1f", HANG_M), (int) Math.ceil(floorY + HANG_M - CraneMotion.HOOK_HOME_ABOVE_RAIL_M));
    }

    @Nullable
    private static Component reach(BuildingCraneBlockEntity c, double x, double z) {
        BridgeSite site = c.site();
        for (int i = 0; i < 4; i++) {
            double px = x + ((i & 1) == 0 ? -FOOTPRINT_HALF : FOOTPRINT_HALF) * 0.98;
            double pz = z + ((i & 2) == 0 ? -FOOTPRINT_HALF : FOOTPRINT_HALF) * 0.98;
            if (!site.reaches(px, pz)) {
                return tr("out_of_reach", "That is not under the crane: the cask (3 m across) would hang over the edge of its reach at %s, %s.", (int) Math.floor(x), (int) Math.floor(z));
            }
        }
        return null;
    }

    // ------------------------------------------------------------------------------------------------ taking and putting

    @Nullable
    static Component take(BuildingCraneBlockEntity c, Loc from) {
        Level level = c.getLevel();
        ItemStack load = ItemStack.EMPTY;
        if (from.kind() == Kind.CASK_PAD) {
            if (level.getBlockEntity(from.at().above()) instanceof CaskBlockEntity cask) {
                ItemStack item = Casks.removeWhole(level, from.at().above(), false, null);
                load = item == null ? ItemStack.EMPTY : item;
            }
        } else {
            CaskTransporterEntity t = transporterAt(level, from.at());
            if (t != null && t.hasCask() && t.parked()) {
                CaskPayload p = t.takeCask();
                load = new ItemStack(BwrItems.CASK.get());
                if (p != null && (p.count() > 0 || p.sealed() || p.hasTemperatures())) {
                    load.set(BwrDataComponents.CASK_PAYLOAD.get(), p);
                }
            }
        }
        if (load.isEmpty()) {
            return BwrText.tr("status.bwr.building_crane.nothing_to_latch", "Stopped: the hook closed on nothing; the load is no longer there.");
        }
        c.setCarriedTurbine(load);
        return null;
    }

    @Nullable
    static Component put(BuildingCraneBlockEntity c, Loc to) {
        Level level = c.getLevel();
        ItemStack load = c.carriedTurbine();
        CaskPayload p = load.getOrDefault(BwrDataComponents.CASK_PAYLOAD.get(), CaskPayload.EMPTY);
        boolean placed;
        if (to.kind() == Kind.CASK_PAD) {
            placed = Casks.place(level, to.at(), p) != null;
        } else {
            CaskTransporterEntity t = transporterAt(level, to.at());
            placed = t != null && t.parked() && t.loadCask(p);
        }
        if (!placed) {
            return BwrText.tr("status.bwr.building_crane.cannot_release",
                    "Stopped: the load cannot be set down at %s (occupied, or the reactor is no longer ready). It stays on the hook.", to.describe());
        }
        c.setCarriedTurbine(ItemStack.EMPTY);
        return null;
    }

    /** The console is broken under a hanging cask: back where it came from if that place can take it, else dropped as the cask item under the hook. */
    static void release(BuildingCraneBlockEntity c, ServerLevel server, @Nullable Move move) {
        ItemStack load = c.carriedTurbine();
        if (load.isEmpty()) {
            return;
        }
        if (move != null && move.from().kind() != Kind.HELD && isCaskLoc(move.from()) && put(c, move.from()) == null) {
            return;
        }
        Point tip = c.tip();
        double x = tip == null ? c.getBlockPos().getX() + 0.5 : tip.x(), y = tip == null ? c.getBlockPos().getY() : tip.y() - HANG_M, z = tip == null ? c.getBlockPos().getZ() + 0.5 : tip.z();
        Containers.dropItemStack(server, x, y, z, load.copy());
        c.setCarriedTurbine(ItemStack.EMPTY);
    }

    // ------------------------------------------------------------------------------------------------ queueing

    /** Every cask pad (its middle) under the crane's reach, nearest the hook first (a scan on demand). */
    static List<BlockPos> pads(BuildingCraneBlockEntity c) {
        Level level = c.getLevel();
        BridgeSite site = c.site();
        List<BlockPos> out = new ArrayList<>();
        int x0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z0 = Integer.MAX_VALUE, z1 = Integer.MIN_VALUE;
        for (int a : new int[]{site.aLo, site.aHi}) {
            for (int cc : new int[]{site.cLow, site.cHigh}) {
                int x = site.axis == Direction.Axis.X ? a : cc;
                int z = site.axis == Direction.Axis.X ? cc : a;
                x0 = Math.min(x0, x);
                x1 = Math.max(x1, x);
                z0 = Math.min(z0, z);
                z1 = Math.max(z1, z);
            }
        }
        int top = (int) Math.floor(site.homeY());
        for (int x = x0; x <= x1; x++) {
            for (int z = z0; z <= z1; z++) {
                if (!site.reaches(x + 0.5, z + 0.5) || !level.hasChunkAt(new BlockPos(x, top, z))) {
                    continue;
                }
                for (int y = top; y >= top - 60; y--) {
                    BlockState s = level.getBlockState(new BlockPos(x, y, z));
                    if (s.is(BwrBlocks.CASK_PAD.get()) && s.getValue(CaskPadBlock.PX) == 1 && s.getValue(CaskPadBlock.PZ) == 1) {
                        out.add(new BlockPos(x, y, z));
                    }
                }
            }
        }
        Point tip = c.tip();
        double tx = tip == null ? c.getBlockPos().getX() : tip.x(), tz = tip == null ? c.getBlockPos().getZ() : tip.z();
        out.sort(Comparator.comparingDouble(p -> Math.hypot(p.getX() + 0.5 - tx, p.getZ() + 0.5 - tz)));
        return out;
    }

    /**
     * CASK UP / CASK DOWN. {@code from} and {@code to} are positions (a cask pad block, or a place on a transporter); null picks: the cask nearest the hook on a
     * pad, taken to the nearest free transporter; with the cask already on the hook, to the nearest free pad (or the one named).
     */
    @Nullable
    static Component queue(BuildingCraneBlockEntity c, @Nullable BlockPos from, @Nullable BlockPos to) {
        if (c.site() == null || !c.site().ok()) {
            return c.site() == null ? BwrText.tr("status.bwr.building_crane.not_surveyed", "The crane has not surveyed its rails yet.") : c.site().problem;
        }
        Level level = c.getLevel();
        ItemStack carried = c.carriedTurbine();
        if (!carried.isEmpty() && !isCaskItem(carried)) {
            return BwrText.tr("status.bwr.building_crane.holding", "The hook still holds a load: set it down first.");
        }
        boolean held = isCaskItem(carried) && c.currentMove() == null;
        Point tip = c.tip();
        double tx = tip == null ? c.getBlockPos().getX() : tip.x(), tz = tip == null ? c.getBlockPos().getZ() : tip.z();
        Loc source;
        if (held) {
            source = Loc.HELD;
        } else if (from != null) {
            source = placeAt(level, from);
        } else {
            BlockPos best = null;
            for (BlockPos p : pads(c)) {
                if (level.getBlockEntity(p.above()) instanceof CaskBlockEntity) {
                    best = p;
                    break;
                }
            }
            if (best != null) {
                source = new Loc(Kind.CASK_PAD, best, 0);
            } else {
                CaskTransporterEntity loaded = null;
                for (CaskTransporterEntity t : CaskTransporterEntity.near(level, tx, tip == null ? c.getBlockPos().getY() : tip.y(), tz, 100)) {
                    if (t.hasCask() && c.site().reaches(t.getX(), t.getZ()) && (loaded == null || Math.hypot(t.getX() - tx, t.getZ() - tz) < Math.hypot(loaded.getX() - tx, loaded.getZ() - tz))) {
                        loaded = t;
                    }
                }
                if (loaded == null) {
                    return tr("no_cask_in_reach", "No dry storage cask stands on a cask pad or a transporter under the crane.");
                }
                source = transporterLoc(loaded);
            }
        }
        Loc dest;
        if (to != null) {
            dest = placeAt(level, to);
        } else if (source.kind() == Kind.CASK_PAD) {
            CaskTransporterEntity best = null;
            for (CaskTransporterEntity t : CaskTransporterEntity.near(level, tx, tip == null ? c.getBlockPos().getY() : tip.y(), tz, 100)) {
                if (!t.hasCask() && c.site().reaches(t.getX(), t.getZ())
                        && (best == null || Math.hypot(t.getX() - tx, t.getZ() - tz) < Math.hypot(best.getX() - tx, best.getZ() - tz))) {
                    best = t;
                }
            }
            if (best == null) {
                return tr("no_transporter", "There is no cask transporter at %s for the cask to go down to: park one under the shaft.", "the crane's reach");
            }
            dest = transporterLoc(best);
        } else {
            BlockPos free = null;
            for (BlockPos p : pads(c)) {
                if (Casks.siteProblem(level, p) == null) {
                    free = p;
                    break;
                }
            }
            if (free == null) {
                return tr("no_free_pad", "No cask pad with a clear place lies under the crane.");
            }
            dest = new Loc(Kind.CASK_PAD, free, 0);
        }
        return c.queue(new Move(source, dest));
    }

    /** A named position: a cask pad block (its middle is found), or else a transporter standing there. */
    private static Loc placeAt(Level level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        if (s.is(BwrBlocks.CASK_PAD.get())) {
            return new Loc(Kind.CASK_PAD, CaskPadBlock.centreOf(s, at), 0);
        }
        CaskTransporterEntity t = transporterAt(level, at);
        return t != null ? transporterLoc(t) : new Loc(Kind.CASK_PAD, at, 0);
    }
}
