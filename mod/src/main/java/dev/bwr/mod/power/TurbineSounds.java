package dev.bwr.mod.power;

import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.core.turbine.TurbineBlades;
import dev.bwr.core.turbine.TurbineFire;
import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What a turbine accident sounds like (TURBINE-MAINTENANCE.md, "Sounds"): an effect only, played from the server; nothing reads anything
 * back and the plant never depends on it (no save changes, no state).
 *
 * <h2>How far a sound carries</h2>
 * The bang and the excursion carry for kilometres, to every player of the level in range, which vanilla cannot do: they are
 * played by {@link BlastSounds}, which sends each player a packet with the gain, the variant mix and the delay worked out for them. The rest are vanilla
 * sounds from {@link ServerLevel#playSound}: Minecraft sends one to the players within {@code 16 x volume} blocks (a volume under 1
 * reaches 16) and the client fades it linearly over that distance, at full loudness (the volume is capped at 1) up close, so the volumes
 * below are the ranges in blocks divided by 16. Nothing is loaded to play a sound.
 *
 * <h2>The pseudo-loops</h2>
 * A server cannot start a looping sound, and the client does not know a turbine's speed or whether a section burns (neither is synced).
 * So the whine, the fires, a dry bearing's wail and the roar of a loaded set are one-shots of {@value #LOOP_SECONDS} s that overlap by 0.6 s, played once every {@link #PERIOD_TICKS}
 * ticks by the steps that already run once a second ({@code PowerTrain.tick} and {@link TurbineFires#second}); each fades in and out
 * with equal-power curves (tools-make-turbine-sounds.py), so two copies make a steady level. When the step stops calling (the fire is out,
 * the shaft slowed, the chunk unloaded) the last copy fades away within {@value #LOOP_SECONDS} s.
 */
public final class TurbineSounds {
    private TurbineSounds() {}

    /** The impact is a vanilla sound: its volume, and so its range in blocks, is 16 x volume (see above). */
    public static final float IMPACT_VOLUME = 5f;
    /** The bang of a blade, and of a disc fragment, which is deeper. */
    public static final float BANG_BLADE_PITCH = 1.0f, BANG_DISC_PITCH = BlastSounds.DISC_PITCH;
    /** A piece that stops within this many blocks of where it left is within the bang's own tail: it gets no impact sound of its own. */
    public static final double IMPACT_MIN_BLOCKS = 4.0;

    /** The pseudo-loops are played every second; each sample is a little longer so the copies overlap. */
    public static final int PERIOD_TICKS = 20;
    public static final double LOOP_SECONDS = 1.6;
    /** The whine plays from just under rated speed; its volume is {@link #WHINE_RATED_VOLUME} there, rising to {@link #WHINE_MAX_VOLUME} at 150 % speed. */
    public static final double WHINE_MIN_RPM = 0.98 * ShaftDynamics.RATED_RPM;
    public static final float WHINE_RATED_VOLUME = 0.10f, WHINE_MAX_VOLUME = 2.5f;
    /** The whine's pitch follows the shaft speed (a blade-passing frequency is the speed times the blade count) within the game's limits of 0.5 to 2. */
    public static final float WHINE_MIN_PITCH = 0.5f, WHINE_MAX_PITCH = 2.0f;
    public static final float FIRE_OIL_VOLUME = 2.5f, FIRE_HYDROGEN_VOLUME = 2.0f;

    // ---- the running hall: a bearing run dry, and the roar of a loaded set (pseudo-loops like the whine)

    /** The wail is barely heard as a bearing starts to wear and carries 40 blocks from one that is about to light its oil. */
    public static final float WAIL_MIN_VOLUME = 0.08f, WAIL_MAX_VOLUME = 2.5f;
    /** Its pitch rises a little with the damage. */
    public static final float WAIL_MIN_PITCH = 0.9f, WAIL_MAX_PITCH = 1.15f;
    /** A dry bearing wears fastest, and screams loudest, as it reaches the temperature at which its oil lights. */
    public static final double WAIL_FULL_C = TurbineFire.BEARING_IGNITION_C;
    /** The share of a bearing's distress that its temperature alone gives; the rest comes with the damage the shaft has taken. */
    public static final double WAIL_HEAT_SHARE = 0.55;
    /** The distress rises as this power of the damage rate: under 1, so the first degrees over 115 C are already heard and seen. */
    public static final double WAIL_RATE_POWER = 0.75;
    /** The steps of bearing smoke the clients are told ({@link PowerModuleBlockEntity#bearingSmoke}). */
    public static final int SMOKE_LEVELS = 8;
    /** The roar of a section at full steam flow (32 blocks), and the share of it a set turning at rated speed with no steam makes. */
    public static final float ROAR_MAX_VOLUME = 2.0f;
    public static final double ROAR_IDLE_SHARE = 0.2;
    /** A roar quieter than this is not played. */
    public static final float ROAR_SILENT_VOLUME = 0.02f;
    /** The roar is a little deeper on a slow shaft. */
    public static final float ROAR_MIN_PITCH = 0.85f, ROAR_MAX_PITCH = 1.0f;

    private static double unit(double x) {
        return Double.isFinite(x) ? Mth.clamp(x, 0.0, 1.0) : 0.0;
    }

    /**
     * How badly a bearing is doing, 0 to 1: nothing at or below the temperature at which the babbitt softens and wears
     * ({@link TurbineAux#BEARING_DAMAGE_C}; the damage rate is zero there), rising with the damage rate (its
     * {@link #WAIL_RATE_POWER} power) and with the damage the shaft has already taken. The smoke follows this; so does the wail while
     * the shaft turns.
     */
    public static double bearingDistress(double bearingC, double shaftDamage) {
        if (!(bearingC > TurbineAux.BEARING_DAMAGE_C)) return 0;
        double rate = unit((bearingC - TurbineAux.BEARING_DAMAGE_C) / (WAIL_FULL_C - TurbineAux.BEARING_DAMAGE_C));
        return Math.pow(rate, WAIL_RATE_POWER) * (WAIL_HEAT_SHARE + (1 - WAIL_HEAT_SHARE) * unit(shaftDamage));
    }

    /** The wail's strength, 0 to 1: the bearing's distress, on a shaft that turns (less on a slow one: the square root of the speed). */
    public static double wailIntensity(double bearingC, double shaftDamage, double rpm) {
        if (!(rpm >= TurbineAux.STANDSTILL_RPM)) return 0;
        return bearingDistress(bearingC, shaftDamage) * Math.sqrt(unit(rpm / ShaftDynamics.RATED_RPM));
    }

    public static float wailVolume(double intensity) {
        return (float) (WAIL_MIN_VOLUME + (WAIL_MAX_VOLUME - WAIL_MIN_VOLUME) * unit(intensity));
    }

    public static float wailPitch(double intensity) {
        return (float) (WAIL_MIN_PITCH + (WAIL_MAX_PITCH - WAIL_MIN_PITCH) * unit(intensity));
    }

    /** The step of smoke for a bearing's distress: none for none, the first step as soon as there is any. */
    public static int smokeLevel(double distress) {
        return distress > 0 ? Math.max(1, (int) Math.ceil(unit(distress) * SMOKE_LEVELS)) : 0;
    }

    /**
     * Once a second, for each section the train's step advanced (the generator too: it has bearings): how hard its bearings smoke, and,
     * while its shaft turns, the scream of a bearing run dry. Only on a train with an oil system (the bearing temperature of any other is
     * not modelled), and not for an LP whose shaft has left it.
     */
    static void wail(ServerLevel level, java.util.List<PowerModuleBlockEntity> active) {
        for (PowerModuleBlockEntity m : active) {
            boolean modelled = m.aux().lubeGoverned && !m.sheared();
            m.setBearingSmoke(modelled ? smokeLevel(bearingDistress(m.bearingC, m.shaftDamage())) : 0);
            double intensity = modelled ? wailIntensity(m.bearingC, m.shaftDamage(), m.rpm) : 0;
            if (intensity <= 0) continue;
            play(level, shaft(m), BwrSounds.TURBINE_BEARING_WAIL.get(), wailVolume(intensity), wailPitch(intensity));
        }
    }

    /**
     * The same wail and smoke for a bearing that is not a turbine section's (the feed pump turbine, TURBINE-DRIVEN-PUMPS.md): once a second,
     * the scream while its shaft turns ({@code rpm}: its speed as the main shaft's) and the smoke at {@code at}, sent from the server (a
     * machine with no client ticker). Effects only.
     */
    public static void bearing(ServerLevel level, Vec3 at, double bearingC, double damage, double rpm, long now) {
        int smoke = smokeLevel(bearingDistress(bearingC, damage));
        if (smoke > 0 && now % 4 == 0) BearingSmoke.puff(level, at, smoke, 4);
        if (now % 20 != 0) return;
        double intensity = wailIntensity(bearingC, damage, rpm);
        if (intensity > 0) play(level, at, BwrSounds.TURBINE_BEARING_WAIL.get(), wailVolume(intensity), wailPitch(intensity));
    }

    /**
     * The roar's strength, 0 to 1, for a section passing this fraction of its full-load steam flow at this speed: nothing on a shaft that
     * does not turn, {@link #ROAR_IDLE_SHARE} of the whole for a set turning at rated speed with no steam (windage and the machine itself,
     * as the square of the speed), the rest in proportion to the steam.
     */
    public static double roarIntensity(double flowFraction, double rpm) {
        if (!(rpm >= TurbineAux.STANDSTILL_RPM)) return 0;
        double s = unit(rpm / ShaftDynamics.RATED_RPM);
        return unit(ROAR_IDLE_SHARE * s * s + (1 - ROAR_IDLE_SHARE) * unit(flowFraction));
    }

    public static float roarVolume(double intensity) {
        return (float) (ROAR_MAX_VOLUME * unit(intensity));
    }

    public static float roarPitch(double rpm) {
        return (float) (ROAR_MIN_PITCH + (ROAR_MAX_PITCH - ROAR_MIN_PITCH) * unit(rpm / ShaftDynamics.RATED_RPM));
    }

    /** Once a second, for each turbine section the train's step advanced (not the generator): the roar of its steam and machinery. Public for the tests. */
    public static void roar(ServerLevel level, java.util.List<PowerModuleBlockEntity> active) {
        for (PowerModuleBlockEntity m : active) {
            double rated = m.ratedSteamKgPerS();
            if (!(rated > 0) || m.sheared()) continue;
            float volume = roarVolume(roarIntensity(m.flowKgPerS / rated, m.rpm));
            if (volume < ROAR_SILENT_VOLUME) continue;
            play(level, shaft(m), BwrSounds.TURBINE_HALL_ROAR.get(), volume, roarPitch(m.rpm));
        }
    }

    /** The middle of a section's shaft. */
    static Vec3 shaft(PowerModuleBlockEntity m) {
        var p = m.getBlockPos();
        return new Vec3(p.getX() + 0.5, p.getY() + 2.5, p.getZ() + 0.5);
    }

    private static void play(ServerLevel level, Vec3 at, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.BLOCKS, volume, pitch);
    }

    /**
     * A missile left its rotor: the bang at the wheel it was thrown from, and, if it stopped in something well away from there, a smaller
     * metallic impact where it did. A piece that ran out of range, or reached the edge of the world or of the loaded chunks, lands nowhere
     * we know of and makes no second sound.
     */
    static void missile(ServerLevel level, TurbineBlades.Missile kind, Vec3 origin, Vec3 end, TurbineMissile.Stop stop) {
        boolean disc = kind == TurbineBlades.Missile.DISC;
        BlastSounds.play(level, BlastSounds.Kind.BANG, origin, disc ? BANG_DISC_PITCH : BANG_BLADE_PITCH);
        boolean landed = switch (stop) {
            case STOPPED_IN_BLOCK, UNBREAKABLE, PROTECTED, CASING -> true;
            case UNLOADED, OUT_OF_WORLD, RANGE, REST -> false;
        };
        if (landed && origin.distanceTo(end) > IMPACT_MIN_BLOCKS) {
            play(level, end, BwrSounds.TURBINE_MISSILE_IMPACT.get(), IMPACT_VOLUME, 1.0f);
        }
    }

    /** A rotor half tore out of its casing at {@code seat}: one long sound (the tearing, the boom, the roll, the thud) from there. */
    static void excursion(ServerLevel level, Vec3 seat) {
        BlastSounds.play(level, BlastSounds.Kind.EXCURSION, seat, 1.0f);
    }

    /** The volume of the whine at a shaft speed: {@link #WHINE_RATED_VOLUME} at rated speed, {@link #WHINE_MAX_VOLUME} at 150 % of it. */
    public static float whineVolume(double rpm) {
        double over = Mth.clamp((rpm / ShaftDynamics.RATED_RPM - 1.0) / 0.5, 0.0, 1.0);
        return (float) (WHINE_RATED_VOLUME + (WHINE_MAX_VOLUME - WHINE_RATED_VOLUME) * over);
    }

    /** The pitch of the whine at a shaft speed: 1 at rated speed, in proportion to it. */
    public static float whinePitch(double rpm) {
        return Mth.clamp((float) (rpm / ShaftDynamics.RATED_RPM), WHINE_MIN_PITCH, WHINE_MAX_PITCH);
    }

    /** Once a second, for each LP the train's step advanced: its blade-passing whine, at the pitch and volume of its speed. */
    static void whine(ServerLevel level, java.util.List<PowerModuleBlockEntity> active) {
        for (PowerModuleBlockEntity m : active) {
            if (!m.lp() || m.sheared() || !(m.rpm >= WHINE_MIN_RPM)) continue;
            var p = m.getBlockPos();
            play(level, new Vec3(p.getX() + 0.5, p.getY() + 2.5, p.getZ() + 0.5), BwrSounds.TURBINE_OVERSPEED_WHINE.get(), whineVolume(m.rpm), whinePitch(m.rpm));
        }
    }

    /** A burning section's roar for the next second: the oil fire's deep roar, or the hydrogen fire's hiss. Played where the section is. */
    static void fire(ServerLevel level, PowerModuleBlockEntity m) {
        if (!m.burning()) return;
        boolean hydrogen = m.fire() == TurbineFire.Kind.HYDROGEN;
        var p = m.getBlockPos();
        play(level, new Vec3(p.getX() + 0.5, p.getY() + 1.5, p.getZ() + 0.5),
                (hydrogen ? BwrSounds.TURBINE_FIRE_HYDROGEN : BwrSounds.TURBINE_FIRE_OIL).get(), hydrogen ? FIRE_HYDROGEN_VOLUME : FIRE_OIL_VOLUME, 1.0f);
    }
}
