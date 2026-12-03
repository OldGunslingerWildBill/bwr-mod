package dev.bwr.mod.cask;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;

/**
 * An invisible hard box that is part of the shape of a cask riding a transporter (or of the transporter's own gantry): players and mobs stand on
 * and walk round it, as they do round a boat. A cask on the transporter is an octagon of three of these (the same round shape the placed cask
 * has in blocks). It belongs to one transporter, follows it every tick, and goes with it; it is never saved on its own.
 */
public class CaskCollisionEntity extends Entity {
    public CaskCollisionEntity(EntityType<?> type, Level level) {
        super(type, level);
        this.noPhysics = true;
        this.setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return false;
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return true;
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
    }

    /** Sets the box: its footprint {@code w} x {@code d} and height {@code h}, standing on {@code y} at the centre ({@code x}, {@code z}). */
    public void box(double x, double y, double z, double w, double h, double d) {
        setPos(x, y, z);
        setBoundingBox(new net.minecraft.world.phys.AABB(x - w / 2, y, z - d / 2, x + w / 2, y + h, z + d / 2));
    }
}
