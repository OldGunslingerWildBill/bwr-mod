package dev.bwr.mod.alarm;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.gui.AlarmSequence;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.function.BooleanSupplier;

/**
 * The annunciator horns of the plant (docs/ALARM-SOUNDS.md). A horn is a looping positional sound at a machine or a panel with an
 * alarm that nobody has acknowledged: it starts when a <i>new</i> alarm comes in, and stops when the last unacknowledged alarm there is
 * acknowledged (or, for a machine's windows, clears), or when someone presses SILENCE on a panel.
 *
 * <p>There is one horn per <i>key</i>: the position of the machine (the reactor controller; the first section of a turbine train) or the
 * first block of the panel group that owns the alarms, so a hundred windows on one board are one horn, and a second alarm while it
 * sounds does not start another. It is an effect only: it reads the alarm memory ({@link AlarmSequence}, {@code AnnunciatorLogic}) and
 * writes nothing, and the plant never depends on it.
 *
 * <p>Nothing starts a horn but a new alarm seen while the world runs, so loading a world, loading a chunk or re-reading a panel never
 * does, even when the saved state has an alarm in it; a horn is not saved.
 *
 * <p>The sound is looped by each client ({@link AlarmHornPayload}): the server sends an "on" to the players within {@value #HEAR_BLOCKS}
 * blocks when the horn starts and again every {@value #PERIOD_TICKS} ticks while it sounds, an "off" to every player of the level when it
 * stops, and each client lets a horn lapse when the repeats stop. At every repeat the horn asks its owner whether an unacknowledged alarm is
 * still there ({@link BooleanSupplier}), so a block that was broken or unloaded stops its horn within a second. Does nothing at all
 * while no horn exists.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class AlarmHorns {
    private AlarmHorns() { }

    /** How often a sounding horn repeats its "on" (and checks it is still wanted). */
    public static final int PERIOD_TICKS = 20;
    /** Players this close (blocks) are sent the horn; the client plays it with an attenuation distance of {@link #RANGE_BLOCKS}. */
    public static final double HEAR_BLOCKS = 48.0, RANGE_BLOCKS = 24.0;
    /** Most horns that sound at once in all levels; a further one is refused (a runaway of alarms must not become a runaway of sounds). */
    public static final int MAX_HORNS = 256;

    private record Key(ResourceKey<Level> dimension, long pos) { }

    private static final class Horn {
        final ServerLevel level;
        final BlockPos pos;
        final Vec3 at;
        final BooleanSupplier stillWanted;

        Horn(ServerLevel level, BlockPos pos, Vec3 at, BooleanSupplier stillWanted) {
            this.level = level;
            this.pos = pos;
            this.at = at;
            this.stillWanted = stillWanted;
        }
    }

    /** Where a horn's packets go. {@code range <= 0} means every player of the level. Replaced by tests. */
    public interface Sender {
        void send(ServerLevel level, AlarmHornPayload payload, double range);
    }

    private static final Map<Key, Horn> HORNS = new HashMap<>();
    private static volatile Sender sender = AlarmHorns::sendToPlayers;

    private static void sendToPlayers(ServerLevel level, AlarmHornPayload payload, double range) {
        double limit = range * range;
        for (ServerPlayer player : level.players()) {
            if (player.isRemoved()) {
                continue;
            }
            if (range <= 0 || player.distanceToSqr(payload.x(), payload.y(), payload.z()) <= limit) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }
    }

    /** Tests: replace the packet sender. Returns the previous one. */
    public static Sender setSender(Sender next) {
        Sender old = sender;
        sender = next;
        return old;
    }

    private static Key key(ServerLevel level, BlockPos pos) {
        return new Key(level.dimension(), pos.asLong());
    }

    private static AlarmHornPayload payload(Horn horn, boolean on) {
        return new AlarmHornPayload(horn.pos.asLong(), on, horn.at.x, horn.at.y, horn.at.z);
    }

    // ---- the horns

    /**
     * A new alarm came in at {@code pos}'s machine or panel group: start its horn, unless it already sounds. {@code stillWanted} is asked
     * once a second and must say whether an unacknowledged alarm is still there. Returns whether a horn started.
     */
    public static boolean start(ServerLevel level, BlockPos pos, BooleanSupplier stillWanted) {
        if (level.isClientSide()) {
            return false;
        }
        Key key = key(level, pos);
        if (HORNS.containsKey(key) || HORNS.size() >= MAX_HORNS) {
            return false;
        }
        Horn horn = new Horn(level, pos.immutable(), Vec3.atCenterOf(pos), stillWanted);
        HORNS.put(key, horn);
        sender.send(level, payload(horn, true), HEAR_BLOCKS);
        return true;
    }

    /** Stops the horn of {@code pos} (acknowledged, cleared, silenced); returns whether one was sounding. */
    public static boolean stop(ServerLevel level, BlockPos pos) {
        Horn horn = HORNS.remove(key(level, pos));
        if (horn == null) {
            return false;
        }
        sender.send(level, payload(horn, false), 0);
        return true;
    }

    /** Whether the horn of {@code pos} is sounding. */
    public static boolean sounding(ServerLevel level, BlockPos pos) {
        return HORNS.containsKey(key(level, pos));
    }

    /** How many horns sound in {@code level}. */
    public static int count(ServerLevel level) {
        int n = 0;
        for (Key key : HORNS.keySet()) {
            if (key.dimension.equals(level.dimension())) {
                n++;
            }
        }
        return n;
    }

    /** Forgets every horn without telling anyone (server stop, tests). */
    public static void clearAll() {
        HORNS.clear();
    }

    /**
     * A machine's alarm windows went from {@code before} to {@code after} ({@link AlarmSequence} states): a window that came in and is not
     * acknowledged starts the horn at {@code pos}; when none is left unacknowledged it stops. A state that did not change does nothing,
     * so a saved alarm is silent until a new one comes in.
     */
    public static void windows(ServerLevel level, BlockPos pos, long before, long after, BooleanSupplier stillWanted) {
        if (before == after) {
            return;
        }
        int now = AlarmSequence.unacknowledgedMask(after);
        if (now == 0) {
            stop(level, pos);
        } else if ((now & ~AlarmSequence.unacknowledgedMask(before)) != 0) {
            start(level, pos, stillWanted);
        }
    }

    // ---- the repeat

    /** One pass: every horn is checked and repeated. Public so tests can drive it. */
    public static void step() {
        if (HORNS.isEmpty()) {
            return;
        }
        for (Horn horn : new ArrayList<>(HORNS.values())) {
            boolean wanted = !horn.level.getServer().isStopped() && horn.level.isLoaded(horn.pos) && horn.stillWanted.getAsBoolean();
            if (!wanted) {
                stop(horn.level, horn.pos);
            } else {
                sender.send(horn.level, payload(horn, true), HEAR_BLOCKS);
            }
        }
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        if (!HORNS.isEmpty() && event.getServer().getTickCount() % PERIOD_TICKS == 0) {
            step();
        }
    }

    @SubscribeEvent
    public static void stopped(ServerStoppedEvent event) {
        clearAll();
    }
}
