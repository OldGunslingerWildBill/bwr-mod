package dev.bwr.mod.power;

import dev.bwr.mod.piping.OilLineNetwork;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

/**
 * What a Lube Oil Valve keeps besides its position (which is the block state, {@link LubeOilValveBlock#step}): whether its last redstone
 * reading was powered, so that only a change of the power is a command. No ticker. It is the valve's handle for computers and panels,
 * and on the client it remembers where the stem was when the state last changed, so the renderer can run the handwheel, the pointer and the dome
 * indicator from there to the new position instead of jumping.
 */
public final class LubeOilValveBlockEntity extends BlockEntity {
    /** How long the drawn stem takes over one step, in ticks; a longer stroke takes proportionally longer, up to {@link #STROKE_TICKS_MAX}. */
    public static final float TICKS_PER_STEP = 4, STROKE_TICKS_MAX = 24;

    private boolean powered;
    /** Client: the drawn position (in steps) when the state last changed, and the game time of that change (-1: at rest). */
    private float shownFrom;
    private long movedAt = -1;

    public LubeOilValveBlockEntity(BlockPos pos, BlockState state) {
        super(BwrBlockEntities.LUBE_OIL_VALVE.get(), pos, state);
        shownFrom = LubeOilValveBlock.step(state);
    }

    /** The stem position in steps: 0 shut to {@link LubeOilValveBlock#MAX_STEP} wide open. */
    public int step() { return LubeOilValveBlock.step(getBlockState()); }
    /** Whether oil passes at all (step 1 or more). */
    public boolean isOpen() { return step() > 0; }
    /** The open limit switch (ZSO): made with the valve wide open (the last step). */
    public boolean limitOpen() { return step() == LubeOilValveBlock.MAX_STEP; }
    /** The closed limit switch (ZSC): made with the valve shut (step 0). Between the two ends neither is made. */
    public boolean limitClosed() { return step() == 0; }
    /** The stem position as a fraction open, 0 shut, 1 wide open: the step over {@link LubeOilValveBlock#MAX_STEP}, and the share of the flow it passes. */
    public double position() { return step() / (double) LubeOilValveBlock.MAX_STEP; }

    /** Runs the valve wide open or shut. Returns whether anything moved. */
    public boolean setOpen(boolean open) { return setStep(open ? LubeOilValveBlock.MAX_STEP : 0); }

    /** Sets the stem to a step (clamped to 0..{@link LubeOilValveBlock#MAX_STEP}); the survey of every run through it is redone. Returns whether anything moved. */
    public boolean setStep(int step) {
        var level = this.level;
        if (level == null || level.isClientSide()) return false;
        var now = getBlockState();
        var next = LubeOilValveBlock.withStep(now, step);
        if (next == now) return false;
        boolean moved = LubeOilValveBlock.step(next) != LubeOilValveBlock.step(now);
        level.setBlock(worldPosition, next, Block.UPDATE_ALL);
        if (moved) OilLineNetwork.changed(level, worldPosition);
        return moved;
    }

    /**
     * A valve saved before the twelve positions comes back with {@code open} and no {@code position} (which loads as the default, 11).
     * Open, that is right; shut, {@link LubeOilValveBlock#step} already reads it as 0, and the position is written down as 0 once the
     * chunk is in the world (a task for the server's next turn: a block is not set while its chunk is still being loaded). Nothing moves:
     * no neighbour is told.
     */
    @Override public void onLoad() {
        super.onLoad();
        if (!(level instanceof net.minecraft.server.level.ServerLevel server)) return;
        var state = getBlockState();
        if (!(state.getBlock() instanceof LubeOilValveBlock) || LubeOilValveBlock.withStep(state, LubeOilValveBlock.step(state)) == state) return;
        server.getServer().tell(new net.minecraft.server.TickTask(server.getServer().getTickCount(), () -> {
            if (isRemoved() || server.getChunkSource().getChunkNow(worldPosition.getX() >> 4, worldPosition.getZ() >> 4) == null
                    || server.getBlockEntity(worldPosition) != this) return;
            var now = getBlockState();
            var tidy = LubeOilValveBlock.withStep(now, LubeOilValveBlock.step(now));
            if (tidy != now) server.setBlock(worldPosition, tidy, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        }));
    }

    // ---- the client's picture

    /** The block state changed under the block entity (the client got the new position): the drawn stem starts from where it is now. */
    @SuppressWarnings("deprecation")
    @Override public void setBlockState(BlockState state) {
        var level = this.level;
        if (level != null && level.isClientSide() && state.getBlock() instanceof LubeOilValveBlock
                && LubeOilValveBlock.step(state) != LubeOilValveBlock.step(getBlockState())) {
            shownFrom = shownStep(0);
            movedAt = level.getGameTime();
        }
        super.setBlockState(state);
    }

    /**
     * The stem position to draw, in steps (a fraction while it moves): eased from where it was when the state last changed to the
     * state's step, {@link #TICKS_PER_STEP} ticks a step and at most {@link #STROKE_TICKS_MAX} for a whole stroke.
     */
    public float shownStep(float partialTick) {
        int target = step();
        var level = this.level;
        if (movedAt < 0 || level == null) return target;
        float span = Math.min(STROKE_TICKS_MAX, Math.max(TICKS_PER_STEP, Math.abs(target - shownFrom) * TICKS_PER_STEP));
        float t = (level.getGameTime() - movedAt + partialTick) / span;
        if (t >= 1) { movedAt = -1; shownFrom = target; return target; }
        if (t <= 0) return shownFrom;
        float eased = t * t * (3 - 2 * t);
        return shownFrom + (target - shownFrom) * eased;
    }

    /** Whether the drawn stem is still on its way (client). */
    public boolean moving() { return movedAt >= 0; }

    /** Redstone: power opens, losing it shuts; no change of the power is no command. */
    void redstone(boolean nowPowered) {
        if (nowPowered == powered) return;
        powered = nowPowered;
        setChanged();
        setOpen(nowPowered);
    }

    @Override protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        if (powered) tag.putBoolean("Powered", true);
    }

    @Override protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        powered = tag.getBoolean("Powered");
    }
}
