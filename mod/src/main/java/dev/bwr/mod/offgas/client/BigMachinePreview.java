package dev.bwr.mod.offgas.client;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.offgas.BigMachineItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

/** A cheap box outline of the space a full-size machine would fill: green when it fits, red when something is in the way. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class BigMachinePreview {
    private BigMachinePreview() {}

    @SubscribeEvent public static void highlight(RenderHighlightEvent.Block event) {
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        var hand = mc.player.getMainHandItem().getItem() instanceof BigMachineItem ? InteractionHand.MAIN_HAND
                : mc.player.getMainHandItem().isEmpty() && mc.player.getOffhandItem().getItem() instanceof BigMachineItem ? InteractionHand.OFF_HAND : null;
        if (hand == null) return;
        var stack = mc.player.getItemInHand(hand);
        var machine = ((BigMachineItem) stack.getItem()).machine();
        BlockHitResult hit = event.getTarget();
        var ctx = new BlockPlaceContext(mc.player, hand, stack, hit);
        var root = ctx.getClickedPos();
        var facing = ctx.getHorizontalDirection().getOpposite();
        boolean fits = machine.canPlaceAt(mc.level, mc.player, root, facing);
        var layout = machineLayout(machine);
        var pose = event.getPoseStack();
        var camera = event.getCamera().getPosition();
        pose.pushPose();
        pose.translate(-camera.x, -camera.y, -camera.z);
        LevelRenderer.renderLineBox(pose, event.getMultiBufferSource().getBuffer(RenderType.lines()), layout.bounds(root, facing).inflate(.003),
                fits ? .12f : 1f, fits ? 1f : .12f, .18f, 1f);
        pose.popPose();
    }

    private static dev.bwr.mod.offgas.BigLayout machineLayout(BigMachineBlock block) { return block.layoutOf(); }
}
