package dev.bwr.mod.cask.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.cask.CaskTransporterEntity;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.registry.BwrEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Draws the cask transporter (Blender model, front towards +X in the model, turned to its heading) and the cask standing in its bay. Collision entities draw nothing. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class CaskTransporterRenderer extends EntityRenderer<CaskTransporterEntity> {
    private record Part(String name) {
    }

    static ModelResourceLocation model() {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(BwrMod.MOD_ID, "block/cask/transporter/body"));
    }

    public CaskTransporterRenderer(EntityRendererProvider.Context context) {
        super(context);
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional event) {
        event.register(model());
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(BwrEntities.CASK_TRANSPORTER.get(), CaskTransporterRenderer::new);
        event.registerEntityRenderer(BwrEntities.CASK_COLLISION.get(), NoRender::new);
    }

    /** The collision boxes are invisible. */
    private static final class NoRender extends EntityRenderer<dev.bwr.mod.cask.CaskCollisionEntity> {
        NoRender(EntityRendererProvider.Context context) {
            super(context);
        }

        @Override
        public boolean shouldRender(dev.bwr.mod.cask.CaskCollisionEntity e, net.minecraft.client.renderer.culling.Frustum f, double x, double y, double z) {
            return false;
        }

        @Override
        public ResourceLocation getTextureLocation(dev.bwr.mod.cask.CaskCollisionEntity e) {
            return ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
        }
    }

    @Override
    public boolean shouldRender(CaskTransporterEntity e, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
        return frustum.isVisible(e.getBoundingBox().inflate(1.0, 6.0, 1.0));
    }

    @Override
    public void render(CaskTransporterEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        float angle = switch (e.heading()) {
            case NORTH -> 90.0f;
            case WEST -> 180.0f;
            case SOUTH -> 270.0f;
            default -> 0.0f;
        };
        int lit = net.minecraft.client.renderer.LightTexture.pack(Math.max(net.minecraft.client.renderer.LightTexture.block(light), 3), net.minecraft.client.renderer.LightTexture.sky(light));
        pose.pushPose();
        pose.pushPose();
        pose.mulPose(Axis.YP.rotationDegrees(angle));
        ModelResourceLocation m = model();
        MachineMeshCache.draw(new Part("transporter"), b -> b.part(m, 0, 0, 0, 1, 1, 1), pose, buffers, lit, OverlayTexture.NO_OVERLAY);
        pose.popPose();
        if (e.loadedForRender()) {
            pose.translate(-0.5, CaskTransporterEntity.DECK, -0.5);
            CaskRenderer.draw(pose, buffers, lit, OverlayTexture.NO_OVERLAY);
        }
        pose.popPose();
    }

    @Override
    public ResourceLocation getTextureLocation(CaskTransporterEntity e) {
        return ResourceLocation.withDefaultNamespace("textures/block/iron_block.png");
    }
}
