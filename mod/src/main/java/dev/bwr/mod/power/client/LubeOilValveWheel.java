package dev.bwr.mod.power.client;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.BwrKeys;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.power.LubeOilValveBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The Lube Oil Valve's handwheel under the mouse wheel, the way a panel knob is turned ({@code PanelClientOperate}): with the wheel
 * key ({@link BwrKeys#WHEEL_TURN}, the middle mouse button by default) held and the crosshair on the valve, one notch of the wheel
 * sends one {@link PanelPayloads.HandwheelTurn}; up opens a step, down shuts a step. Without the key the wheel is the hotbar's, so a
 * stray scroll cannot move the valve. The press of the wheel key on the valve is not a Pick Block. The server decides everything
 * ({@link LubeOilValveBlock#wheel}); this only works out what the player meant.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class LubeOilValveWheel {
    private LubeOilValveWheel() {
    }

    /** The Lube Oil Valve under the crosshair, or null (a screen open, a panel tool in hand, anything else aimed at). */
    private static BlockPos aimed(Minecraft minecraft) {
        if (minecraft.level == null || minecraft.player == null || minecraft.screen != null || PanelOps.holdsTool(minecraft.player)
                || !(minecraft.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK
                || !(minecraft.level.getBlockState(hit.getBlockPos()).getBlock() instanceof LubeOilValveBlock)) {
            return null;
        }
        return hit.getBlockPos();
    }

    @SubscribeEvent
    public static void onScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (event.getScrollDeltaY() == 0.0 || !BwrKeys.WHEEL_TURN.isDown()) {
            return; // (no key held: the wheel is the hotbar's)
        }
        BlockPos valve = aimed(minecraft);
        if (valve == null) {
            return;
        }
        PacketDistributor.sendToServer(new PanelPayloads.HandwheelTurn(valve, event.getScrollDeltaY() > 0 ? 1 : -1));
        event.setCanceled(true);
    }

    /** Holding the wheel key (the middle button, which is also Pick Block) on the valve never picks the block, as on a panel knob. */
    @SubscribeEvent
    public static void onPickBlock(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isPickBlock() || !BwrKeys.WHEEL_TURN.getKey().equals(event.getKeyMapping().getKey()) || aimed(Minecraft.getInstance()) == null) {
            return;
        }
        event.setCanceled(true);
        event.setSwingHand(false);
    }
}
