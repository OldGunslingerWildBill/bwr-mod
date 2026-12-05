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

/** The client half of the annunciator horns (docs/ALARM-SOUNDS.md): one looping {@link AlarmHornInstance} per horn, ring-back bell or TEST tone the server keeps up. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class AlarmHornClient {
    private AlarmHornClient() { }

    /** The horn, the ring-back bell and the TEST tone of one block are separate loops. */
    private record Id(long key, int kind) { }

    private static final Map<Id, AlarmHornInstance> HORNS = new HashMap<>();

    private static Id id(long key, int kind) {
        return new Id(key, kind);
    }

    /** A packet from the server. */
    public static void accept(AlarmHornPayload payload) {
        Id id = id(payload.key(), payload.kind());
        AlarmHornInstance horn = HORNS.get(id);
        if (horn != null && horn.isStopped()) {
            HORNS.remove(id);
            horn = null;
        }
        if (!payload.on()) {
            if (horn != null) {
                horn.release();
                HORNS.remove(id);
            }
            return;
        }
        if (horn != null) {
            horn.refresh(payload.x(), payload.y(), payload.z());
        } else if (VisualEffectsConfig.alarmHornVolume() > 0 && Minecraft.getInstance().level != null) {
            horn = new AlarmHornInstance(payload.kind(), payload.x(), payload.y(), payload.z());
            HORNS.put(id, horn);
            Minecraft.getInstance().getSoundManager().play(horn);
        }
    }

    /** The horn of a key, or null (tests). */
    public static AlarmHornInstance horn(long key) {
        return HORNS.get(id(key, dev.bwr.mod.alarm.AlarmHorns.HORN));
    }

    /** The loop of a key and kind ({@link dev.bwr.mod.alarm.AlarmHorns#TEST_TONE} and so on), or null (tests). */
    public static AlarmHornInstance loop(long key, int kind) {
        return HORNS.get(id(key, kind));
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
