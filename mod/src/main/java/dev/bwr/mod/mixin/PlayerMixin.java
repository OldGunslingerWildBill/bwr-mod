package dev.bwr.mod.mixin;

import dev.bwr.mod.reactor.VesselSolid;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * A swimming player who looks up only rises while there is water just above; the game reads that from the block, not the level,
 * so the vessel's water (LevelMixin) has to be asked here too.
 */
@Mixin(Player.class)
public abstract class PlayerMixin {

    @Redirect(method = "travel", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState bwr$vesselWaterAbove(BlockState state) {
        FluidState own = state.getFluidState();
        if (!own.isEmpty() || VesselSolid.none()) return own;
        Player self = (Player) (Object) this;
        return self.level().getFluidState(BlockPos.containing(self.getX(), self.getY() + 1.0 - 0.1, self.getZ()));
    }
}
