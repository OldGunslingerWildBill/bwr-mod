package dev.bwr.mod.mixin;

import dev.bwr.mod.reactor.VesselSolid;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * A server without flight kicks a player who hangs in mid-air with only air blocks round them. Someone standing on the top
 * guide or swimming in the well of a formed vessel is in exactly such cells, so there the check is told there is something.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerImplMixin {

    @Inject(method = "noBlocksAround", at = @At("HEAD"), cancellable = true)
    private void bwr$vesselIsSomething(Entity entity, CallbackInfoReturnable<Boolean> cir) {
        if (VesselSolid.around(entity)) cir.setReturnValue(false);
    }
}
