package dev.bwr.mod.cask.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskLayout;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Draws the dry storage cask from its Blender-authored model ({@code art/models/cask}), standing on the middle of its footprint. The cells are invisible. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class CaskRenderer implements BlockEntityRenderer<CaskBlockEntity> {
    private record Part(String name) {
    }

    public static ModelResourceLocation model() {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(BwrMod.MOD_ID, "block/cask/body"));
    }

    public CaskRenderer(BlockEntityRendererProvider.Context context) {
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional event) {
        event.register(model());
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.CASK.get(), CaskRenderer::new);
    }

    /** Draws the cask model with its axis at (0.5, 0, 0.5) of the current pose; used by the block entity renderer and by the carried-cask entity. */
    public static void draw(PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ModelResourceLocation m = model();
        pose.pushPose();
        pose.translate(0.5, 0.0, 0.5);
        MachineMeshCache.draw(new Part("cask"), b -> b.part(m, 0, 0, 0, 1, 1, 1), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override
    public void render(CaskBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var level = be.getLevel();
        if (level == null) {
            return;
        }
        int lit = LevelRenderer.getLightColor(level, be.getBlockPos().above(2));
        draw(pose, buffers, lit, overlay);
    }

    @Override
    public AABB getRenderBoundingBox(CaskBlockEntity be) {
        return be.bounds().inflate(0.5);
    }

    @Override
    public boolean shouldRenderOffScreen(CaskBlockEntity be) {
        return true;
    }
}
