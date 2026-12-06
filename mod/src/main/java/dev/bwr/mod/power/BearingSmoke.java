package dev.bwr.mod.power;

import dev.bwr.mod.eccs.PumpAssemblyBlock;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;

/**
 * The smoke of a turbine section's bearings as they run dry of oil (TURBINE-MAINTENANCE.md, "Sounds"): wisps from the two bearing
 * housings at the ends of its shaft as the babbitt starts to wear, thickening with the damage. Drawn by the client from one synced
 * number, {@link PowerModuleBlockEntity#bearingSmoke} (0 to {@link TurbineSounds#SMOKE_LEVELS}); an effect only, nothing reads it back.
 * The game's Particles option thins it like any other particle.
 */
final class BearingSmoke {
    private BearingSmoke() {}

    /** Above the section's floor, the top of a bearing housing; and how far inside the section's end it is. */
    static final double HOUSING_Y = 3.1, FROM_END = 0.6;

    /** Wisps a tick from one bearing at the first step and at the last; the thick smoke starts after a quarter of the way, the heavy plume after half. */
    static double wisps(int level) {
        double x = level / (double) TurbineSounds.SMOKE_LEVELS;
        return level <= 0 ? 0 : 0.2 + 2.6 * Math.pow(x, 1.5);
    }

    static double thick(int level) {
        return Math.max(0, level / (double) TurbineSounds.SMOKE_LEVELS - 0.25) * 1.6;
    }

    static double plume(int level) {
        return Math.max(0, level / (double) TurbineSounds.SMOKE_LEVELS - 0.5) * 0.5;
    }

    /** One client tick of a section whose bearings smoke. */
    static void tick(Level level, PowerModuleBlockEntity m) {
        int n = m.bearingSmoke();
        if (n <= 0 || !(m.getBlockState().getBlock() instanceof PowerModuleBlock block)) return;
        Direction f = m.getBlockState().getValue(PumpAssemblyBlock.FACING);
        double along = block.halfLength() + 0.5 - FROM_END;
        var p = m.getBlockPos();
        RandomSource r = level.random;
        for (int end : new int[]{1, -1}) {
            double x = p.getX() + 0.5 + f.getStepX() * end * along, y = p.getY() + HOUSING_Y, z = p.getZ() + 0.5 + f.getStepZ() * end * along;
            emit(level, r, ParticleTypes.SMOKE, wisps(n), x, y, z, 0.35, 0.03, 0.05);
            emit(level, r, ParticleTypes.LARGE_SMOKE, thick(n), x, y, z, 0.45, 0.02, 0.05);
            emit(level, r, ParticleTypes.CAMPFIRE_COSY_SMOKE, plume(n), x, y + 0.2, z, 0.3, 0.04, 0.03);
        }
    }

    /** The same smoke sent from the server for {@code ticks} ticks' worth at one point (a machine with no client ticker of its own). */
    static void puff(net.minecraft.server.level.ServerLevel level, net.minecraft.world.phys.Vec3 at, int smoke, int ticks) {
        RandomSource r = level.random;
        send(level, r, ParticleTypes.SMOKE, wisps(smoke) * ticks, at, 0.35, 0.04);
        send(level, r, ParticleTypes.LARGE_SMOKE, thick(smoke) * ticks, at, 0.45, 0.03);
        send(level, r, ParticleTypes.CAMPFIRE_COSY_SMOKE, plume(smoke) * ticks, at.add(0, 0.2, 0), 0.3, 0.04);
    }

    private static void send(net.minecraft.server.level.ServerLevel level, RandomSource r, ParticleOptions particle, double rate, net.minecraft.world.phys.Vec3 at, double spread, double speed) {
        int count = (int) rate + (r.nextDouble() < rate - (int) rate ? 1 : 0);
        if (count > 0) level.sendParticles(particle, at.x, at.y, at.z, count, spread, 0.1, spread, speed);
    }

    /** {@code rate} particles a tick on average: the whole part, and one more with the chance of the rest. */
    private static void emit(Level level, RandomSource r, ParticleOptions particle, double rate, double x, double y, double z, double spread, double rise, double riseSpread) {
        int count = (int) rate + (r.nextDouble() < rate - (int) rate ? 1 : 0);
        for (int i = 0; i < count; i++) {
            level.addParticle(particle, x + (r.nextDouble() - 0.5) * 2 * spread, y + r.nextDouble() * 0.2, z + (r.nextDouble() - 0.5) * 2 * spread,
                    (r.nextDouble() - 0.5) * 0.02, rise + r.nextDouble() * riseSpread, (r.nextDouble() - 0.5) * 0.02);
        }
    }
}
