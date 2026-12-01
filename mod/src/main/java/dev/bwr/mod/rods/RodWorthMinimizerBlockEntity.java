package dev.bwr.mod.rods;

import dev.bwr.core.ReactorCore;
import dev.bwr.core.kinetics.RodSequence;
import dev.bwr.mod.reactor.CoreRodMap;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The state of a rod worth minimizer: switched on or off, the keylock bypass, the low power setpoint, and a short
 * memory of the last withdrawal it refused.
 *
 * <p>It serves the nearest formed reactor within {@link #RANGE_BLOCKS}. Below the low power setpoint (a fraction of rated
 * fission power, 10 % by default) a withdrawal that breaks the programmed sequence ({@link RodSequence}) is refused: the
 * drive network leaves that rod's demand where it was, and the block shows ROD BLOCK. It never moves a rod. Insertion and
 * scram are never refused. Switched off, bypassed or above the setpoint it refuses nothing.
 *
 * <p>Saved only when not at the defaults: {@code Off}, {@code Bypass}, {@code Lpsp}. A world with no minimizer has
 * nothing to load.
 */
public final class RodWorthMinimizerBlockEntity extends BlockEntity {
    public static final double DEFAULT_LPSP = 0.10;
    public static final double MIN_LPSP = 0.01;
    public static final double MAX_LPSP = 0.30;
    public static final double RANGE_BLOCKS = 96.0;
    /** How long the rod block lamp stays lit after a refusal, ticks. */
    public static final long BLOCK_LAMP_TICKS = 100L;

    private boolean enabled = true;
    private boolean bypassed;
    private double lowPowerSetpoint = DEFAULT_LPSP;

    private long blockedUntil = Long.MIN_VALUE;
    private String lastMessage = "";
    private int refusals;

    private CoreRodMap sequenceFor;
    private RodSequence sequence;

    public RodWorthMinimizerBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.ROD_WORTH_MINIMIZER.get(), pos, state);
    }

    // ---- switches

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean on) {
        if (on != enabled) {
            enabled = on;
            setChanged();
            refresh();
        }
    }

    public boolean isBypassed() {
        return bypassed;
    }

    public void setBypassed(boolean on) {
        if (on != bypassed) {
            bypassed = on;
            setChanged();
            refresh();
        }
    }

    /** Low power setpoint as a fraction of rated fission power. */
    public double lowPowerSetpoint() {
        return lowPowerSetpoint;
    }

    /** Sets the low power setpoint (fraction of rated, 0.01 to 0.30); refused (false) outside that or for a non-number. */
    public boolean setLowPowerSetpoint(double fraction) {
        if (!(fraction >= MIN_LPSP) || fraction > MAX_LPSP) {
            return false;
        }
        if (fraction != lowPowerSetpoint) {
            lowPowerSetpoint = fraction;
            setChanged();
            refresh();
        }
        return true;
    }

    // ---- what it serves and whether it is enforcing

    public ReactorControllerBlockEntity reactor() {
        if (level == null || level.isClientSide()) {
            return null;
        }
        return RodWorthMinimizers.nearestReactor(level, worldPosition, RANGE_BLOCKS);
    }

    boolean serves(ReactorControllerBlockEntity reactor) {
        return reactor == reactor();
    }

    /** Fission power the minimizer sees, fraction of rated; zero with no reactor. */
    public double power() {
        ReactorControllerBlockEntity reactor = reactor();
        ReactorCore core = reactor == null ? null : reactor.core();
        return core == null ? 0.0 : core.getNeutronPowerFraction();
    }

    /** Whether it would refuse an out-of-sequence withdrawal right now: on, not bypassed, below the setpoint, a reactor to serve. */
    public boolean isEnforcing() {
        if (!enabled || bypassed) {
            return false;
        }
        ReactorControllerBlockEntity reactor = reactor();
        ReactorCore core = reactor == null ? null : reactor.core();
        return core != null && reactor.rods() != null && core.getNeutronPowerFraction() < lowPowerSetpoint;
    }

    /** Whether the rod block lamp is lit: a withdrawal was refused within the last few seconds. */
    public boolean isRodBlock() {
        return level != null && level.getGameTime() < blockedUntil;
    }

    public String message() {
        return isRodBlock() ? lastMessage : "";
    }

    public int refusalCount() {
        return refusals;
    }

    // ---- the veto

    /**
     * Whether this minimizer refuses to withdraw {@code rod} to {@code target}, given where every rod is demanded. Records the
     * refusal (lamp, message) when it does.
     */
    boolean refusesWithdrawal(ReactorControllerBlockEntity reactor, int rod, int[] notches, int target) {
        if (!enabled || bypassed || level == null) {
            return false;
        }
        ReactorCore core = reactor.core();
        CoreRodMap map = reactor.coreMap();
        if (core == null || map == null || map.rodCount() != notches.length
                || core.getNeutronPowerFraction() >= lowPowerSetpoint) {
            return false;
        }
        if (sequenceFor != map) {
            int n = map.rodCount();
            int[] col = new int[n];
            int[] row = new int[n];
            for (int r = 0; r < n; r++) {
                col[r] = map.col(r);
                row[r] = map.row(r);
            }
            sequence = new RodSequence(col, row);
            sequenceFor = map;
        }
        RodSequence.Verdict verdict = sequence.checkWithdrawal(rod, notches, target);
        if (verdict.allowed()) {
            return false;
        }
        refusals++;
        lastMessage = describe(verdict, map);
        blockedUntil = level.getGameTime() + BLOCK_LAMP_TICKS;
        refresh();
        return true;
    }

    /** Lights ROD BLOCK with this message for {@code ticks} as a refusal would, without any reactor (tests and client checks). */
    public void lightRodBlock(String message, long ticks) {
        if (level == null) {
            return;
        }
        refusals++;
        lastMessage = message;
        blockedUntil = level.getGameTime() + ticks;
        refresh();
    }

    /** The reason, in words: which rod, its group, and which rod in which group stands in the way. */
    static String describe(RodSequence.Verdict v, CoreRodMap map) {
        String rod = map.label(v.rod());
        String blocking = map.label(v.blockingRod());
        return switch (v.refusal()) {
            case EARLIER_GROUP_NOT_OUT -> "ROD BLOCK: rod " + rod + " (group " + v.group() + ") is out of sequence, rod "
                    + blocking + " of group " + v.blockingGroup() + " is not fully withdrawn";
            case LATER_GROUP_NOT_IN -> "ROD BLOCK: rod " + rod + " (group " + v.group() + ") is out of sequence, rod "
                    + blocking + " of group " + v.blockingGroup() + " is withdrawn";
        };
    }

    /** The lamp now: 0 off, 1 on, 2 rod block, 3 bypassed. */
    public int desiredLamp() {
        if (!enabled) {
            return 0;
        }
        if (bypassed) {
            return 3;
        }
        return isRodBlock() ? 2 : 1;
    }

    /** Updates the lamp of the block to match; cheap when it already does. */
    public void refresh() {
        if (level == null || level.isClientSide() || isRemoved()) {
            return;
        }
        BlockState state = getBlockState();
        if (!(state.getBlock() instanceof RodWorthMinimizerBlock)) {
            return;
        }
        int next = desiredLamp();
        if (state.getValue(RodWorthMinimizerBlock.LAMP) != next) {
            level.setBlock(worldPosition, state.setValue(RodWorthMinimizerBlock.LAMP, next), 3);
        }
    }

    // ---- registry and saving

    @Override
    public void setLevel(net.minecraft.world.level.Level level) {
        super.setLevel(level);
        RodWorthMinimizers.add(this);
    }

    @Override
    public void onLoad() {
        super.onLoad();
        RodWorthMinimizers.add(this);
    }

    @Override
    public void setRemoved() {
        RodWorthMinimizers.remove(this);
        super.setRemoved();
    }

    @Override
    public void onChunkUnloaded() {
        RodWorthMinimizers.remove(this);
        super.onChunkUnloaded();
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (!enabled) {
            tag.putBoolean("Off", true);
        }
        if (bypassed) {
            tag.putBoolean("Bypass", true);
        }
        if (lowPowerSetpoint != DEFAULT_LPSP) {
            tag.putDouble("Lpsp", lowPowerSetpoint);
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        enabled = !tag.getBoolean("Off");
        bypassed = tag.getBoolean("Bypass");
        lowPowerSetpoint = DEFAULT_LPSP;
        if (tag.contains("Lpsp", Tag.TAG_ANY_NUMERIC)) {
            double v = tag.getDouble("Lpsp");
            if (v >= MIN_LPSP && v <= MAX_LPSP) {
                lowPowerSetpoint = v;
            }
        }
        blockedUntil = Long.MIN_VALUE;
        lastMessage = "";
    }
}
