package dev.bwr.mod.radwaste;

import dev.bwr.core.radiation.DoseModel;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.radiation.BlockShielding;
import dev.bwr.mod.radiation.RadiationSources;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Every radwaste block that holds activity (drums, HICs, tanks, the skid) is a gamma source whose power is worked out from its decay stamp
 * when someone measures, not stored: nothing ticks to keep it current. One provider for all of them, plus the packages players carry.
 */
public final class WasteSources {
    private WasteSources() {}

    public interface Emitter {
        Vec3 center();
        /** Gamma power now, W. */
        double gammaWattsNow(long gameTime);
        /** What the vessel and its contents let through. */
        double transmission();
    }

    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("bwr", "radwaste");
    private static final Map<Level, Set<Emitter>> EMITTERS = new WeakHashMap<>();

    public static void register() { RadiationSources.register(ID, WasteSources::doseRate); }

    public static synchronized void add(Level level, Emitter e) {
        if (level == null || level.isClientSide()) return;
        EMITTERS.computeIfAbsent(level, l -> Collections.newSetFromMap(new IdentityHashMap<>())).add(e);
    }

    public static synchronized void remove(Level level, Emitter e) {
        var set = level == null ? null : EMITTERS.get(level);
        if (set != null) set.remove(e);
    }

    public static synchronized int count(Level level) {
        var set = EMITTERS.get(level);
        return set == null ? 0 : set.size();
    }

    /** Gamma watts of the packages in a stack, per the item. */
    public static double stackWatts(ItemStack stack, long now) {
        var data = stack.get(BwrDataComponents.WASTE_LOAD.get());
        return data == null ? 0 : data.toPackage().bankAt(now).gammaWatts() * stack.getCount();
    }

    static double itemTransmission(ItemStack stack) {
        return stack.getItem() instanceof WasteContainerItem c ? c.transmission() : stack.getItem() instanceof HicItem ? dev.bwr.core.radwaste.WastePackage.HIC_TRANSMISSION : 0.5;
    }

    static synchronized double doseRate(Level level, Vec3 at) {
        if (!(level instanceof ServerLevel server)) return 0;
        long now = level.getGameTime();
        double total = 0, range2 = DoseModel.MAX_RANGE_M * DoseModel.MAX_RANGE_M;
        var set = EMITTERS.get(level);
        if (set != null) {
            for (Emitter e : set) {
                Vec3 c = e.center();
                if (c.distanceToSqr(at) > range2) continue;
                double w = e.gammaWattsNow(now);
                if (w > 1e-12) total += BlockShielding.pointSource(level, c, at, w, e.transmission(), false);
            }
        }
        for (ServerPlayer player : server.players()) {
            if (player.distanceToSqr(at) > range2) continue;
            for (var list : java.util.List.of(player.getInventory().items, player.getInventory().offhand)) {
                for (ItemStack stack : list) {
                    double w = stackWatts(stack, now);
                    if (w > 1e-12) total += BlockShielding.pointSource(level, player.position().add(0, 1, 0), at, w, itemTransmission(stack), false);
                }
            }
        }
        return total;
    }
}
