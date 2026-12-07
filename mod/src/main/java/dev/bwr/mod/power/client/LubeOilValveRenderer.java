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
 * Draws the moving parts of the Lube Oil Valve (TURBINE-AUX.md): the rising stem with its handwheel, and the target of the post
 * indicator behind the post's windows. The body, bonnet, yoke, flanges and the post are the block's own model; these two are
 * standalone models from the same Blender scene (art/models/lube_oil_valve), authored for a north-facing valve at step 0 (shut).
 *
 * <p>Why a renderer and not twelve baked models: the stem's position is {@link LubeOilValveBlockEntity#shownStep}, eased from where
 * it was to the new step, so the wheel is seen to turn and the target to slide from SHUT to OPEN instead of jumping (a right-click or
 * redstone runs the whole stroke at once). Per step the stem rises {@link #LIFT_PER_STEP}, the handwheel turns {@link #TURN_PER_STEP}
 * degrees (counter-clockwise from above to open, like any valve) and the target, hung on the stem, rises {@link #TARGET_PER_STEP}.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class LubeOilValveRenderer implements BlockEntityRenderer<LubeOilValveBlockEntity> {
    public static final ModelResourceLocation STEM = part("stem");
    public static final ModelResourceLocation TARGET = part("target");
    /** The stem's (and the handwheel's) rise per step, in blocks: 0.45 sixteenths over the stroke. */
    public static final float LIFT_PER_STEP = 0.45f / 16f / LubeOilValveBlock.MAX_STEP;
    /** The target's rise per step, in blocks: 1.3 sixteenths over the stroke, the height of one legend (the target carrier runs on its own thread, as in an indicator post). */
    public static final float TARGET_PER_STEP = 1.3f / 16f / LubeOilValveBlock.MAX_STEP;
    /** The handwheel's turn per step, in degrees. */
    public static final float TURN_PER_STEP = 135f;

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
        event.register(STEM);
        event.register(TARGET);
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
        // The target slides straight up behind the windows (the models are authored about the block's centre line).
        pose.pushPose();
        pose.translate(-0.5, step * TARGET_PER_STEP, -0.5);
        MachineMeshCache.model(TARGET, pose, buffers, light, overlay);
        pose.popPose();
        // The stem rises and the handwheel on it turns, about the stem's own axis (the block's centre line).
        pose.translate(0, step * LIFT_PER_STEP, 0);
        pose.mulPose(Axis.YP.rotationDegrees(step * TURN_PER_STEP));
        pose.translate(-0.5, 0, -0.5);
        MachineMeshCache.model(STEM, pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public int getViewDistance() {
        return 96;
    }
}
