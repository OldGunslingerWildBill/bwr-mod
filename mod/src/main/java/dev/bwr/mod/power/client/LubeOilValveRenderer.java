package dev.bwr.mod.power.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.LubeOilValveBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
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
 * Draws the moving parts of the Lube Oil Valve (TURBINE-AUX.md): the handwheel on the side of the gear operator, the pointer of
 * its 0 / 50 / 100 % scale and the dome indicator on the limit switch box. The body, the gearbox with its scale plate, the switch
 * box and the flanges are the block's own model; these three are standalone models from the same Blender scene
 * (art/models/lube_oil_valve), authored for a north-facing valve at step 0 (shut). The pivots and turns below are the ones in
 * that scene's {@code MOTION} table.
 *
 * <p>Why a renderer and not twelve baked models: the position drawn is {@link LubeOilValveBlockEntity#shownStep}, eased from
 * where it was to the new step, so the handwheel is seen to turn, the pointer to sweep and the dome to come round from SHUT to
 * OPEN instead of jumping (a right-click or redstone runs the whole stroke at once). Per step the handwheel turns
 * {@link #WHEEL_TURN_PER_STEP} degrees about its shaft (across the pipe), and the pointer and the dome an eleventh of
 * a quarter turn each: the pointer about its pivot on the scale, the dome about the valve's stem.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class LubeOilValveRenderer implements BlockEntityRenderer<LubeOilValveBlockEntity> {
    public static final ModelResourceLocation WHEEL = part("wheel");
    public static final ModelResourceLocation POINTER = part("pointer");
    public static final ModelResourceLocation DOME = part("dome");
    /** The handwheel's turn per step, in degrees, about +X (a worm gear takes many turns of the wheel for the stem's quarter turn). */
    public static final float WHEEL_TURN_PER_STEP = 135f;
    /** The pointer's and the dome's turn per step, in degrees: a quarter turn over the stroke. */
    public static final float QUARTER_PER_STEP = 90f / LubeOilValveBlock.MAX_STEP;
    /** The pivots, in blocks, of a north-facing valve: the handwheel's shaft, the pointer's pin on the scale, the stem under the dome. */
    private static final float[] WHEEL_PIVOT = {12.6f / 16, 12.5f / 16, 9.7f / 16}, POINTER_PIVOT = {5.3f / 16, 11.95f / 16, 8f / 16},
            DOME_PIVOT = {8f / 16, 15.5f / 16, 8f / 16};

    private static ModelResourceLocation part(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(BwrMod.MOD_ID, "block/lube_oil_valve/" + name));
    }

    public LubeOilValveRenderer(BlockEntityRendererProvider.Context context) {
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.LUBE_OIL_VALVE.get(), LubeOilValveRenderer::new);
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional event) {
        event.register(WHEEL);
        event.register(POINTER);
        event.register(DOME);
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

    @Override
    public void render(LubeOilValveBlockEntity valve, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var state = valve.getBlockState();
        if (!(state.getBlock() instanceof LubeOilValveBlock)) {
            return;
        }
        float step = valve.shownStep(partial);
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-yaw(state.getValue(LubeOilValveBlock.FACING))));
        pose.translate(-0.5, 0, -0.5);
        turned(WHEEL, WHEEL_PIVOT, Axis.XP, step * WHEEL_TURN_PER_STEP, pose, buffers, light, overlay);
        turned(POINTER, POINTER_PIVOT, Axis.XP, step * QUARTER_PER_STEP, pose, buffers, light, overlay);
        turned(DOME, DOME_PIVOT, Axis.YP, step * QUARTER_PER_STEP, pose, buffers, light, overlay);
        pose.popPose();
    }

    /** One part, turned about its pivot. */
    private static void turned(ModelResourceLocation model, float[] pivot, Axis axis, float degrees, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        pose.pushPose();
        pose.translate(pivot[0], pivot[1], pivot[2]);
        pose.mulPose(axis.rotationDegrees(degrees));
        pose.translate(-pivot[0], -pivot[1], -pivot[2]);
        MachineMeshCache.model(model, pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
