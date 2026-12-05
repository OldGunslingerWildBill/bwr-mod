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
 * <p>The third loop kept here is the annunciator <b>TEST tone</b> ({@link #startTestTone}): the same soft bell as the ring-back bell, which sounds while a TEST button
 * of a panel is held, one per connected set of panel blocks, started and stopped by the button and checked every second like a horn.
 * It reads no alarm and changes none.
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

    /** The loops one place can have at once, told apart by their kind: the horn, the ring-back bell and the TEST tone. */
    public static final int HORN = 0, RINGBACK = 1, TEST_TONE = 2;

    private record Key(ResourceKey<Level> dimension, long pos, int kind) { }

    private static final class Horn {
        final ServerLevel level;
        final BlockPos pos;
        final Vec3 at;
        final BooleanSupplier stillWanted;
        final int kind;

        Horn(ServerLevel level, BlockPos pos, Vec3 at, BooleanSupplier stillWanted, int kind) {
            this.kind = kind;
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

    private static Key key(ServerLevel level, BlockPos pos, int kind) {
        return new Key(level.dimension(), pos.asLong(), kind);
    }

    private static AlarmHornPayload payload(Horn horn, boolean on) {
        return new AlarmHornPayload(horn.pos.asLong(), on, horn.at.x, horn.at.y, horn.at.z, horn.kind);
    }

    // ---- the horns

    /**
     * A new alarm came in at {@code pos}'s machine or panel group: start its horn, unless it already sounds. {@code stillWanted} is asked
     * once a second and must say whether an unacknowledged alarm is still there. Returns whether a horn started.
     */
    public static boolean start(ServerLevel level, BlockPos pos, BooleanSupplier stillWanted) {
        return begin(level, pos, stillWanted, HORN);
    }

    /**
     * A window of {@code pos}'s machine or panel group has cleared while the world runs and nobody has acknowledged it: start the group's
     * ring-back bell (the repeating clear ding), unless it already rings. {@code stillWanted} says whether a window is still ringing back.
     */
    public static boolean startRingback(ServerLevel level, BlockPos pos, BooleanSupplier stillWanted) {
        return begin(level, pos, stillWanted, RINGBACK);
    }

    /**
     * A TEST button of {@code pos}'s connected set of panel blocks is held: start the set's TEST tone, unless it already sounds (one tone
     * however many buttons are held). {@code stillWanted} is asked once a second and says whether a TEST button is still held there.
     */
    public static boolean startTestTone(ServerLevel level, BlockPos pos, BooleanSupplier stillWanted) {
        return begin(level, pos, stillWanted, TEST_TONE);
    }

    /** Stops the TEST tone of {@code pos}; returns whether it was sounding. */
    public static boolean stopTestTone(ServerLevel level, BlockPos pos) {
        return end(level, pos, TEST_TONE);
    }

    /** Whether the TEST tone of {@code pos} is sounding. */
    public static boolean testToneSounding(ServerLevel level, BlockPos pos) {
        return HORNS.containsKey(key(level, pos, TEST_TONE));
    }

    private static boolean begin(ServerLevel level, BlockPos pos, BooleanSupplier stillWanted, int kind) {
        if (level.isClientSide()) {
            return false;
        }
        Key key = key(level, pos, kind);
        if (HORNS.containsKey(key) || HORNS.size() >= MAX_HORNS) {
            return false;
        }
        Horn horn = new Horn(level, pos.immutable(), Vec3.atCenterOf(pos), stillWanted, kind);
        HORNS.put(key, horn);
        sender.send(level, payload(horn, true), HEAR_BLOCKS);
        return true;
    }

    /** Stops the horn of {@code pos} (acknowledged, cleared, silenced); returns whether one was sounding. */
    public static boolean stop(ServerLevel level, BlockPos pos) {
        return end(level, pos, HORN);
    }

    /** Stops the ring-back bell of {@code pos}; returns whether it was ringing. */
    public static boolean stopRingback(ServerLevel level, BlockPos pos) {
        return end(level, pos, RINGBACK);
    }

    private static boolean end(ServerLevel level, BlockPos pos, int kind) {
        Horn horn = HORNS.remove(key(level, pos, kind));
        if (horn == null) {
            return false;
        }
        sender.send(level, payload(horn, false), 0);
        return true;
    }

    /** Whether the horn of {@code pos} is sounding. */
    public static boolean sounding(ServerLevel level, BlockPos pos) {
        return HORNS.containsKey(key(level, pos, HORN));
    }

    /** Whether the ring-back bell of {@code pos} is ringing. */
    public static boolean ringing(ServerLevel level, BlockPos pos) {
        return HORNS.containsKey(key(level, pos, RINGBACK));
    }

    /** How many horns sound in {@code level}. */
    public static int count(ServerLevel level) {
        int n = 0;
        for (Key key : HORNS.keySet()) {
            if (key.dimension.equals(level.dimension()) && key.kind == HORN) {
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
        windows(level, pos, before, after, stillWanted, null);
    }

    /**
     * {@link #windows(ServerLevel, BlockPos, long, long, BooleanSupplier)} and the ring-back bell: a window that has newly cleared (it is
     * ringing back) starts the bell, and when none is ringing back (all acknowledged, or in again) it stops. {@code ringStillWanted}
     * is asked once a second and says whether a window is still ringing back.
     */
    public static void windows(ServerLevel level, BlockPos pos, long before, long after, BooleanSupplier stillWanted, BooleanSupplier ringStillWanted) {
        if (before == after) {
            return;
        }
        if (ringStillWanted != null) {
            int ring = AlarmSequence.ringbackMask(after);
            if (ring == 0) {
                stopRingback(level, pos);
            } else if ((ring & ~AlarmSequence.ringbackMask(before)) != 0) {
                startRingback(level, pos, ringStillWanted);
            }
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
                end(horn.level, horn.pos, horn.kind);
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
        dev.bwr.mod.panel.component.AnnunciatorGroups.forgetSide(false);
    }
}
