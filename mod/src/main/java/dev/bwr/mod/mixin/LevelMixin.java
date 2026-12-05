package dev.bwr.mod.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.bwr.mod.reactor.VesselSolid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The water in an open, flooded reactor vessel and its well is drawn from the reactor's inventory; there are no water blocks. This
 * makes those cells answer "water" to the level's fluid lookup, so everything the game does with water there is the game's own:
 * swimming, buoyancy, the underwater view and fog, air and bubbles, drowning, floating items. The chunk's own answer always wins;
 * with no formed vessel loaded the hook is one array-length test.
 */
@Mixin(Level.class)
public abstract class LevelMixin {

    // ModifyReturnValue, not Inject: no callback object is made per call. With no vessel anywhere this is one array-length
    // test; with vessels, one box test per vessel before anything else is looked at.
    @ModifyReturnValue(method = "getFluidState", at = @At("RETURN"))
    private FluidState bwr$vesselWater(FluidState own, BlockPos pos) {
        if (VesselSolid.none() || !own.isEmpty()) return own;
        FluidState water = VesselSolid.fluidAt((Level) (Object) this, pos);
        return water != null ? water : own;
    }
}
