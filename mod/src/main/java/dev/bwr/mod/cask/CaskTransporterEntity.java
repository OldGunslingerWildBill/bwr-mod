package dev.bwr.mod.cask;

import dev.bwr.mod.registry.BwrEntities;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The cask transporter: a tracked vertical transporter, 4 m wide, 7 m long, 1.4 m high over the ground (a crawler with a deck), with a gantry round the
 * middle where one dry storage cask stands. A player drives it (right-click to climb in; forward and back, and left and right to turn a quarter
 * turn), at most 1.4 m/s (a real crawler does about 1 m/s). It is one entity: its own box is the chassis (it is kept square to the grid, facing one of
 * the four compass points, so a plain box is its true shape); the cask on it is {@link CaskCollisionEntity} boxes. The load is saved with the transporter.
 *
 * <p>The crane lowers a cask onto it down an open shaft ({@link dev.bwr.mod.refuelling.CaskLifts}). Sneak-right-click with an empty hand over a cask pad
 * sets the cask down on the pad under the bay, and over a cask standing on a pad takes it up; sneak-right-click anywhere else takes the transporter itself
 * back as an item (when it carries nothing).
 */
public class CaskTransporterEntity extends Entity implements IEntityWithComplexSpawn {
    public static final double WIDTH = 4.0, LENGTH = 7.0, DECK = 1.4;
    public static final double MAX_SPEED = 1.4 / 20.0;
    private static final EntityDataAccessor<Integer> HEADING = SynchedEntityData.defineId(CaskTransporterEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LOADED = SynchedEntityData.defineId(CaskTransporterEntity.class, EntityDataSerializers.BOOLEAN);

    @Nullable
    private CaskPayload load;
    private final List<UUID> parts = new ArrayList<>();
    private int turnCooldown;
    /** The controls as a test (or a program with no seat) sets them: forward (+1) or back (-1), and a quarter turn left (+1) or right (-1); a seated player's own controls win. */
    private float testForward, testTurn;

    public CaskTransporterEntity(EntityType<? extends CaskTransporterEntity> type, Level level) {
        super(type, level);
        this.noPhysics = false;
        this.blocksBuilding = true;
    }

    /** For tests: sets the controls a driver would (see {@link #testForward}); {@code 0, 0} lets go. */
    public void driveForTest(float forward, float turn) {
        testForward = forward;
        testTurn = turn;
    }

    public static CaskTransporterEntity spawn(Level level, Vec3 at, Direction heading) {
        CaskTransporterEntity e = new CaskTransporterEntity(BwrEntities.CASK_TRANSPORTER.get(), level);
        e.setPos(at.x, at.y, at.z);
        e.setHeading(heading);
        level.addFreshEntity(e);
        return e;
    }

    // ------------------------------------------------------------------ geometry

    public Direction heading() {
        return Direction.from2DDataValue(Math.floorMod(entityData.get(HEADING), 4));
    }

    public void setHeading(Direction d) {
        entityData.set(HEADING, d.get2DDataValue());
        setBoundingBox(makeBoundingBox());
    }

    @Override
    protected AABB makeBoundingBox() {
        boolean alongX = entityData == null || heading().getAxis() == Direction.Axis.X;
        double w = alongX ? LENGTH : WIDTH, d = alongX ? WIDTH : LENGTH;
        return new AABB(getX() - w / 2, getY(), getZ() - d / 2, getX() + w / 2, getY() + DECK, getZ() + d / 2);
    }

    /** Y of the deck, where a cask stands. */
    public double bedTopY() {
        return getY() + DECK;
    }

    /** The middle of the cask bay (x, z) is the middle of the transporter. */
    public Vec3 bay() {
        return new Vec3(getX(), bedTopY(), getZ());
    }

    public boolean hasCask() {
        return load != null;
    }

    @Nullable
    public CaskPayload cask() {
        return load;
    }

    /** True when nobody drives it and it is not moving: the crane may work with it. */
    public boolean parked() {
        return getPassengers().isEmpty() && getDeltaMovement().horizontalDistanceSqr() < 1e-6;
    }

    /** Puts a cask on the bay. Returns false if there is one already. */
    public boolean loadCask(CaskPayload payload) {
        if (load != null) {
            return false;
        }
        load = payload;
        entityData.set(LOADED, true);
        refreshParts();
        return true;
    }

    @Nullable
    public CaskPayload takeCask() {
        CaskPayload p = load;
        load = null;
        entityData.set(LOADED, false);
        discardParts();
        return p;
    }

    /** Every transporter within {@code range} of a point (server or client). */
    public static List<CaskTransporterEntity> near(Level level, double x, double y, double z, double range) {
        return level.getEntitiesOfClass(CaskTransporterEntity.class, new AABB(x - range, y - range, z - range, x + range, y + range, z + range));
    }

    // ------------------------------------------------------------------ the collision parts

    /** The octagon of the cask: three boxes whose union is the round shape to within a few centimetres. */
    private static final double[][] OCTAGON = {{3.0, 1.1}, {1.1, 3.0}, {2.2, 2.2}};

    private void refreshParts() {
        if (level().isClientSide()) {
            return;
        }
        discardParts();
        if (load == null) {
            return;
        }
        for (double[] b : OCTAGON) {
            CaskCollisionEntity part = new CaskCollisionEntity(BwrEntities.CASK_COLLISION.get(), level());
            part.box(getX(), bedTopY(), getZ(), b[0], CaskLayout.HEIGHT, b[1]);
            level().addFreshEntity(part);
            parts.add(part.getUUID());
        }
    }

    private void discardParts() {
        if (level() instanceof net.minecraft.server.level.ServerLevel server) {
            for (UUID id : parts) {
                Entity e = server.getEntity(id);
                if (e != null) {
                    e.discard();
                }
            }
        }
        parts.clear();
    }

    private void followParts() {
        if (!(level() instanceof net.minecraft.server.level.ServerLevel server) || load == null) {
            return;
        }
        boolean missing = parts.size() != OCTAGON.length;
        for (int i = 0; i < parts.size() && !missing; i++) {
            if (!(server.getEntity(parts.get(i)) instanceof CaskCollisionEntity part) || !part.isAlive()) {
                missing = true;
                break;
            }
            double[] b = OCTAGON[i];
            part.box(getX(), bedTopY(), getZ(), b[0], CaskLayout.HEIGHT, b[1]);
        }
        if (missing) {
            refreshParts();
        }
    }

    // ------------------------------------------------------------------ driving

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            return;
        }
        if (turnCooldown > 0) {
            turnCooldown--;
        }
        LivingEntity driver = getControllingPassenger();
        Vec3 move = Vec3.ZERO;
        float forward = driver instanceof Player p ? p.zza : testForward;
        float turning = driver instanceof Player p ? p.xxa : testTurn;
        if (turning != 0 && turnCooldown == 0) {
            turn(turning < 0 ? 1 : -1);
        }
        if (forward != 0) {
            Direction h = heading();
            double v = Math.signum(forward) * MAX_SPEED;
            move = new Vec3(h.getStepX() * v, 0, h.getStepZ() * v);
        }
        // gravity and the ground: it follows the floor up and down, at most one step
        double dy = -0.08;
        Vec3 want = new Vec3(move.x, dy, move.z);
        AABB box = getBoundingBox();
        Vec3 ok = Entity.collideBoundingBox(this, want, box, level(), List.of());
        // a step of up to half a metre up is climbed (a threshold); anything more stops it
        if (ok.horizontalDistanceSqr() + 1e-9 < move.horizontalDistanceSqr()) {
            Vec3 up = Entity.collideBoundingBox(this, new Vec3(move.x, 0.5, move.z), box, level(), List.of());
            if (up.horizontalDistanceSqr() > ok.horizontalDistanceSqr() + 1e-9) {
                ok = up;
            }
        }
        setDeltaMovement(ok.x, 0, ok.z);
        setPos(getX() + ok.x, getY() + ok.y, getZ() + ok.z);
        setBoundingBox(makeBoundingBox());
        followParts();
    }

    private void turn(int quarter) {
        Direction d = quarter > 0 ? heading().getClockWise() : heading().getCounterClockWise();
        Direction was = heading();
        entityData.set(HEADING, d.get2DDataValue());
        AABB next = makeBoundingBox();
        if (!level().noCollision(this, next.inflate(-0.01))) {
            entityData.set(HEADING, was.get2DDataValue());
            return;
        }
        setBoundingBox(next);
        turnCooldown = 12;
    }

    @Nullable
    @Override
    public LivingEntity getControllingPassenger() {
        return getFirstPassenger() instanceof LivingEntity l ? l : null;
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        return getPassengers().isEmpty();
    }

    @Override
    protected Vec3 getPassengerAttachmentPoint(Entity passenger, net.minecraft.world.entity.EntityDimensions dimensions, float partial) {
        // the cab: at the front, on the deck
        Direction h = heading();
        return new Vec3(h.getStepX() * (LENGTH / 2 - 1.2), DECK + 0.05, h.getStepZ() * (LENGTH / 2 - 1.2));
    }

    // ------------------------------------------------------------------ interaction

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }
        if (!player.isSecondaryUseActive()) {
            return player.startRiding(this) ? InteractionResult.CONSUME : InteractionResult.PASS;
        }
        if (!getPassengers().isEmpty()) {
            return InteractionResult.PASS;
        }
        // sneaking: over a pad, set the cask down / take one up; anywhere else, take the transporter itself back
        BlockPos pad = BlockPos.containing(getX(), bedTopY() - 1.5, getZ());
        BlockPos centre = padUnder();
        if (load != null) {
            if (centre == null) {
                player.displayClientMessage(BwrText.tr("status.bwr.cask_transporter.no_pad", "Drive the cask over the middle of a cask pad (within half a metre) to set it down."), true);
                return InteractionResult.CONSUME;
            }
            var why = Casks.siteProblem(level(), centre);
            if (why != null) {
                player.displayClientMessage(why, true);
                return InteractionResult.CONSUME;
            }
            CaskPayload p = takeCask();
            Casks.place(level(), centre, p);
            return InteractionResult.CONSUME;
        }
        if (centre != null && level().getBlockEntity(centre.above()) instanceof CaskBlockEntity cask) {
            if (cask.count() > 0 && !cask.sealed()) {
                player.displayClientMessage(BwrText.tr("status.bwr.cask_transporter.unsealed", "That canister is not sealed: only an empty or a sealed cask is moved."), true);
                return InteractionResult.CONSUME;
            }
            ItemStack item = Casks.removeWhole(level(), centre.above(), false, null);
            loadCask(item == null ? CaskPayload.EMPTY : item.getOrDefault(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get(), CaskPayload.EMPTY));
            return InteractionResult.CONSUME;
        }
        player.getInventory().placeItemBackInInventory(new ItemStack(BwrItems.CASK_TRANSPORTER.get()));
        discard();
        return InteractionResult.CONSUME;
    }

    /** The cask pad whose middle is within half a metre of the bay's axis and under it, or null. */
    @Nullable
    public BlockPos padUnder() {
        BlockPos at = BlockPos.containing(getX(), bedTopY() - 0.5, getZ());
        for (int dy = 0; dy >= -1; dy--) {
            BlockPos p = at.offset(0, dy, 0);
            var s = level().getBlockState(p);
            if (s.is(dev.bwr.mod.registry.BwrBlocks.CASK_PAD.get())) {
                BlockPos c = CaskPadBlock.centreOf(s, p);
                if (Math.hypot(getX() - (c.getX() + 0.5), getZ() - (c.getZ() + 0.5)) <= 0.5) {
                    return c;
                }
            }
        }
        return null;
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false; // extremely tough
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    // ------------------------------------------------------------------ saving

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(HEADING, 0);
        builder.define(LOADED, false);
    }

    public boolean loadedForRender() {
        return entityData.get(LOADED);
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putByte("Heading", (byte) heading().get2DDataValue());
        if (load != null) {
            tag.put("Cask", load.toTag(level().registryAccess()));
        }
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(HEADING, (int) tag.getByte("Heading"));
        load = tag.contains("Cask") ? CaskPayload.fromTag(tag.getCompound("Cask"), level().registryAccess()) : null;
        entityData.set(LOADED, load != null);
        setBoundingBox(makeBoundingBox());
        parts.clear();
    }

    @Override
    public void remove(RemovalReason reason) {
        if (!level().isClientSide() && reason.shouldDestroy() && load != null) {
            // a command, a void: the cask is never lost, it drops as its item
            ItemStack item = new ItemStack(BwrItems.CASK.get());
            item.set(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get(), load);
            spawnAtLocation(item);
            load = null;
        }
        if (reason.shouldDestroy()) {
            discardParts();
        }
        super.remove(reason);
    }

    @Override
    public void writeSpawnData(RegistryFriendlyByteBuf buf) {
    }

    @Override
    public void readSpawnData(RegistryFriendlyByteBuf buf) {
        setBoundingBox(makeBoundingBox());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (HEADING.equals(key)) {
            setBoundingBox(makeBoundingBox());
        }
    }
}
