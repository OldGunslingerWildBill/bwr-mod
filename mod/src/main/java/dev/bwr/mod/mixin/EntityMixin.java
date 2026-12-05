package dev.bwr.mod.mixin;

import dev.bwr.mod.reactor.VesselSolid;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

/**
 * The inside of a formed reactor vessel is air cells, but the drawn wall and internals are solid. Their boxes join the list of
 * "other things in the way" (where boats and shulkers already are) for every entity's movement, steps included. Nothing is
 * written to the world.
 */
@Mixin(Entity.class)
public abstract class EntityMixin {

    @ModifyVariable(method = "collide", at = @At("STORE"), ordinal = 0)
    private List<VoxelShape> bwr$vesselInternals(List<VoxelShape> others, Vec3 movement) {
        if (VesselSolid.none()) return others;
        Entity self = (Entity) (Object) this;
        // a block taller than the move itself, so a step up onto an internal finds it
        return VesselSolid.withCollisions(self.level(), self.getBoundingBox().expandTowards(movement).inflate(.01, 1.3, .01), others);
    }
}
