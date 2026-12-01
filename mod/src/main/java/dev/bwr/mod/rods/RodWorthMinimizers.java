package dev.bwr.mod.rods;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.reactor.FormedReactorRegistry;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * The loaded rod worth minimizers of each level, the veto they put on rod withdrawals, and the once-a-second job that
 * keeps their lamps right. No block ticker: with none loaded the tick handler is one integer test, and a reactor with
 * none near it installs a guard that finds nothing and refuses nothing.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class RodWorthMinimizers {
    /** Ticks between lamp refreshes: 1 Hz. */
    public static final int REFRESH_TICKS = 20;

    private RodWorthMinimizers() {
    }

    private static final Map<Level, Set<RodWorthMinimizerBlockEntity>> LOADED = new WeakHashMap<>();

    static synchronized void add(RodWorthMinimizerBlockEntity rwm) {
        Level level = rwm.getLevel();
        if (level != null && !level.isClientSide()) {
            LOADED.computeIfAbsent(level, ignored -> Collections.newSetFromMap(new IdentityHashMap<>())).add(rwm);
        }
    }

    static synchronized void remove(RodWorthMinimizerBlockEntity rwm) {
        Set<RodWorthMinimizerBlockEntity> set = LOADED.get(rwm.getLevel());
        if (set != null) {
            set.remove(rwm);
        }
    }

    /** The loaded minimizers of a level, as a copy. */
    public static synchronized List<RodWorthMinimizerBlockEntity> in(Level level) {
        Set<RodWorthMinimizerBlockEntity> set = LOADED.get(level);
        return set == null ? List.of() : new ArrayList<>(set);
    }

    /** The guard a reactor puts on its drive network: asks every minimizer that serves the reactor. */
    public static ControlRodDriveNetwork.WithdrawalGuard guardFor(ReactorControllerBlockEntity reactor) {
        return (rod, notches, target) -> {
            Level level = reactor.getLevel();
            if (level == null || level.isClientSide()) {
                return false;
            }
            List<RodWorthMinimizerBlockEntity> list = in(level);
            if (list.isEmpty()) {
                return false;
            }
            boolean refused = false;
            for (RodWorthMinimizerBlockEntity rwm : list) {
                if (!rwm.isRemoved() && rwm.serves(reactor) && rwm.refusesWithdrawal(reactor, rod, notches, target)) {
                    refused = true;
                }
            }
            return refused;
        };
    }

    /** Refreshes the lamps of every loaded minimizer in {@code level} now. */
    public static void refreshAll(Level level) {
        for (RodWorthMinimizerBlockEntity rwm : in(level)) {
            if (rwm.isRemoved() || !level.isLoaded(rwm.getBlockPos())) {
                remove(rwm);
                continue;
            }
            rwm.refresh();
        }
    }

    /** The formed reactor nearest to a position within {@code range} blocks, or null. */
    static ReactorControllerBlockEntity nearestReactor(Level level, net.minecraft.core.BlockPos pos, double range) {
        ReactorControllerBlockEntity best = null;
        double bestDistance = range * range;
        for (ReactorControllerBlockEntity controller : FormedReactorRegistry.controllers(level)) {
            double d = controller.getBlockPos().distSqr(pos);
            if (d <= bestDistance) {
                bestDistance = d;
                best = controller;
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        if (event.getServer().getTickCount() % REFRESH_TICKS != 0) {
            return;
        }
        for (var level : event.getServer().getAllLevels()) {
            refreshAll(level);
        }
    }
}
