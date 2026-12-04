package dev.bwr.mod.alarm.client;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.alarm.AlarmHornPayload;
import dev.bwr.mod.client.VisualEffectsConfig;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;

import java.util.HashMap;
import java.util.Map;

/** The client half of the annunciator horns (docs/ALARM-SOUNDS.md): one looping {@link AlarmHornInstance} per horn the server keeps up. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class AlarmHornClient {
    private AlarmHornClient() { }

    private static final Map<Long, AlarmHornInstance> HORNS = new HashMap<>();

    /** The horn and the ring-back bell of one block are two loops: the bell's id is the block's with the top bit flipped. */
    private static long id(long key, boolean ringback) {
        return ringback ? key ^ Long.MIN_VALUE : key;
    }

    /** A packet from the server. */
    public static void accept(AlarmHornPayload payload) {
        AlarmHornInstance horn = HORNS.get(id(payload.key(), payload.ringback()));
        if (horn != null && horn.isStopped()) {
            HORNS.remove(id(payload.key(), payload.ringback()));
            horn = null;
        }
        if (!payload.on()) {
            if (horn != null) {
                horn.release();
                HORNS.remove(id(payload.key(), payload.ringback()));
            }
            return;
        }
        if (horn != null) {
            horn.refresh(payload.x(), payload.y(), payload.z());
        } else if (VisualEffectsConfig.alarmHornVolume() > 0 && Minecraft.getInstance().level != null) {
            horn = new AlarmHornInstance(payload.ringback(), payload.x(), payload.y(), payload.z());
            HORNS.put(id(payload.key(), payload.ringback()), horn);
            Minecraft.getInstance().getSoundManager().play(horn);
        }
    }

    /** The horn of a key, or null (tests). */
    public static AlarmHornInstance horn(long key) {
        return HORNS.get(key);
    }

    /** How many horns are up (tests). */
    public static int count() {
        HORNS.values().removeIf(AlarmHornInstance::isStopped);
        return HORNS.size();
    }

    /** Stop every horn (disconnect, tests). */
    public static void reset() {
        HORNS.values().forEach(AlarmHornInstance::release);
        HORNS.clear();
    }

    @SubscribeEvent
    public static void loggedOut(ClientPlayerNetworkEvent.LoggingOut event) {
        reset();
    }
}
