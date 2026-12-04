package dev.bwr.mod.mixin;

import dev.bwr.mod.reactor.VesselSolid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The water in an open, flooded reactor vessel and its well is drawn from the reactor's inventory; there are no water blocks. This
 * makes those cells answer "water" to the level's fluid lookup, so everything the game does with water there is the game's own:
 * swimming, buoyancy, the underwater view and fog, air and bubbles, drowning, floating items. The chunk's own answer always wins;
 * with no formed vessel loaded the hook is one array-length test.
 */
@Mixin(Level.class)
public abstract class LevelMixin {

    @Inject(method = "getFluidState", at = @At("RETURN"), cancellable = true)
    private void bwr$vesselWater(BlockPos pos, CallbackInfoReturnable<FluidState> cir) {
        if (VesselSolid.none() || !cir.getReturnValue().isEmpty()) return;
        FluidState water = VesselSolid.fluidAt((Level) (Object) this, pos);
        if (water != null) cir.setReturnValue(water);
    }
}
