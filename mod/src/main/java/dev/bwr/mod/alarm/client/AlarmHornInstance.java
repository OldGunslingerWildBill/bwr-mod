package dev.bwr.mod.alarm.client;

import dev.bwr.mod.client.VisualEffectsConfig;
import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * One annunciator horn (or, with kind TEST_TONE, the annunciator TEST tone: the looped {@code bwr:annunciator_test_tone}, the same soft bell as the ring-back bell while a TEST button is held; or, with ringback, the ring-back bell: the looped {@code bwr:alarm_clear}, a continuous ring, a ding every 0.9 s with overlapping tails) playing in the world: the looped {@code bwr:annunciator_horn} at the position the server gave, linear
 * attenuation over its sound file's attenuation distance (24 blocks, sounds.json), in the Blocks category (so the player's Blocks slider
 * scales it) times the client option {@code alarmHornVolume}. It ends when released, when the player changes level, or when the server's
 * repeats stop coming for {@value #STALE_TICKS} ticks.
 */
public final class AlarmHornInstance extends AbstractTickableSoundInstance {
    /** The server repeats an "on" every 20 ticks; a horn that has heard nothing for this long is over. */
    public static final int STALE_TICKS = 70;

    private final net.minecraft.client.multiplayer.ClientLevel level;
    private int silentTicks;
    private boolean released;

    /** {@code kind}: {@link dev.bwr.mod.alarm.AlarmHorns#HORN}, {@code RINGBACK} or {@code TEST_TONE}. */
    public AlarmHornInstance(int kind, double x, double y, double z) {
        super((kind == dev.bwr.mod.alarm.AlarmHorns.RINGBACK ? BwrSounds.ALARM_CLEAR
                : kind == dev.bwr.mod.alarm.AlarmHorns.TEST_TONE ? BwrSounds.ANNUNCIATOR_TEST_TONE : BwrSounds.ANNUNCIATOR_HORN).get(), SoundSource.BLOCKS, RandomSource.create());
        this.level = Minecraft.getInstance().level;
        this.looping = true;
        this.delay = 0;
        this.attenuation = Attenuation.LINEAR;
        this.volume = (float) VisualEffectsConfig.alarmHornVolume();
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** The server said "on" again. */
    public void refresh(double x, double y, double z) {
        this.silentTicks = 0;
        this.x = x;
        this.y = y;
        this.z = z;
    }

    /** End the loop on the next tick. */
    public void release() {
        released = true;
    }

    /** The volume the loop is played at before the player's sliders. */
    public float currentVolume() {
        return volume;
    }

    @Override
    public boolean canStartSilent() {
        return true;
    }

    @Override
    public void tick() {
        if (released || ++silentTicks > STALE_TICKS || Minecraft.getInstance().level != level) {
            stop();
            return;
        }
        this.volume = (float) VisualEffectsConfig.alarmHornVolume();
    }
}
