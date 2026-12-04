package dev.bwr.mod.a65.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.a65.A65Models;
import dev.bwr.mod.a65.ModelMachineBlock;
import dev.bwr.mod.a65.ModelMachineBlockEntity;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.offgas.BigMachineBlock;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * Draws an a65 model once, from its controller cell, out of one cached mesh (the vacuum machines' way, BigMachineRenderer). The model is
 * {@code bwr:block/<group>/<model>/body}; {@link #model} gives the location, so the real blocks' renderers can use the same meshes.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class A65ModelRenderer implements BlockEntityRenderer<ModelMachineBlockEntity> {
    private static final Map<String, ModelResourceLocation> MODELS = new HashMap<>();

    /** The standalone body model of {@code name} in {@code group} ({@code fwheat} or {@code radwaste}). */
    public static ModelResourceLocation model(String group, String name) {
        return MODELS.computeIfAbsent(group + "/" + name, k -> ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("bwr", "block/" + k + "/body")));
    }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        for (var e : A65Models.MACHINES.values()) for (String m : e.models()) event.register(model(e.group(), m));
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(A65Models.MODEL_MACHINE.get(), c -> new A65ModelRenderer());
    }

    private static boolean formed(ModelMachineBlockEntity be) {
        var s = be.getBlockState();
        return s.getBlock() instanceof ModelMachineBlock && s.getValue(BigMachineBlock.FORMED);
    }

    @Override public void render(ModelMachineBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!formed(be)) return;
        var state = be.getBlockState();
        var block = (ModelMachineBlock) state.getBlock();
        var entry = A65Models.MACHINES.get(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath());
        if (entry == null) return;
        String name = entry.models()[block.hasVariants() && state.getValue(ModelMachineBlock.LOADED) ? 1 : 0];
        var c = block.layoutOf().controller;
        float angle = switch (state.getValue(BigMachineBlock.FACING)) { case EAST -> 90; case SOUTH -> 180; case WEST -> 270; default -> 0; };
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-angle));
        pose.translate(-.5 - c.getX(), -c.getY(), -.5 - c.getZ());
        MachineMeshCache.model(model(entry.group(), name), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override public AABB getRenderBoundingBox(ModelMachineBlockEntity be) {
        return formed(be) ? ((ModelMachineBlock) be.getBlockState().getBlock()).layoutOf().bounds(be.getBlockPos(), be.getBlockState().getValue(BigMachineBlock.FACING))
                : new AABB(be.getBlockPos());
    }
    @Override public int getViewDistance() { return 160; }
    @Override public boolean shouldRenderOffScreen(ModelMachineBlockEntity be) { return formed(be); }
    @Override public boolean shouldRender(ModelMachineBlockEntity be, Vec3 camera) {
        return formed(be) && MachineMeshCache.withinDistance(getRenderBoundingBox(be), camera, getViewDistance());
    }
}
