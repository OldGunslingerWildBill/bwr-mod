package dev.bwr.mod.water.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.registry.BwrBlockEntities;
import dev.bwr.mod.water.MotorOperatedWaterValveBlock;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/**
 * Draws the one moving part of the Motor-Operated Water Valve (WATER-PLUMBING.md): the indicator drum of the valve limit switch box
 * on top of its actuator, a drum of four quarters, two reading SHUT (white on green) and two OPEN (white on red), that turns with
 * the stem under a clear dome with two windows. The valve body, the actuator, the switch box and the clear dome are the block's own
 * model; the drum is a standalone model from the same Blender scene (art/models/water_valves), authored for a north-facing valve,
 * shut. The pivot and the turn below are the ones in that scene's {@code MOTION} table. The drum is the valve's only position
 * display: there is no scale and no pointer.
 *
 * <p>The position drawn is {@link MotorOperatedWaterValveBlockEntity#shownPosition}: the valve's real position as the server
 * tells it (every 2.5 % of the stroke, and exactly where it stops), run evenly from one value to the next, so the drum comes
 * round from SHUT to OPEN over the twenty seconds the valve takes and stands part turned on a throttled valve (a window then
 * shows some of each word, as the real one does).
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class MotorOperatedWaterValveRenderer implements BlockEntityRenderer<MotorOperatedWaterValveBlockEntity> {
    public static final ModelResourceLocation DRUM = ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(BwrMod.MOD_ID, "block/water_valves/motor_operated_water_valve/drum"));
    /** The drum's turn from shut to wide open, in degrees, about the stem (+Y: east goes to north). */
    public static final float QUARTER_TURN = 90f;
    /** The stem under the dome, in blocks, of a north-facing valve. */
    private static final float[] PIVOT = {8f / 16, 15f / 16, 8f / 16};

    public MotorOperatedWaterValveRenderer(BlockEntityRendererProvider.Context context) {
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.MOTOR_OPERATED_WATER_VALVE.get(), MotorOperatedWaterValveRenderer::new);
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional event) {
        event.register(DRUM);
    }

    /** The turn about the vertical that the blockstate gives the body for a facing (north 0, east 90, south 180, west 270, clockwise from above). */
    public static float yaw(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    /** The drum's turn, in degrees, at a position (0 shut to 1 wide open). */
    public static float drumTurn(float position) {
        return Math.clamp(position, 0f, 1f) * QUARTER_TURN;
    }

    @Override
    public void render(MotorOperatedWaterValveBlockEntity valve, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var state = valve.getBlockState();
        if (!(state.getBlock() instanceof MotorOperatedWaterValveBlock)) {
            return;
        }
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw(state.getValue(MotorOperatedWaterValveBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        pose.translate(PIVOT[0], PIVOT[1], PIVOT[2]);
        pose.mulPose(Axis.YP.rotationDegrees(drumTurn(valve.shownPosition(partial))));
        pose.translate(-PIVOT[0], -PIVOT[1], -PIVOT[2]);
        MachineMeshCache.model(DRUM, pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
