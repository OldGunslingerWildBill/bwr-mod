package dev.bwr.mod.heating.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.a65.client.A65ModelRenderer;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.heating.HeatingEquipmentBlock;
import dev.bwr.mod.heating.HeatingEquipmentBlockEntity;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Draws the feedwater heaters and the moisture separator reheater from their controller cell, out of the models agent's meshes (the a65 models, group fwheat). */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class HeatingRenderer implements BlockEntityRenderer<HeatingEquipmentBlockEntity> {
    private static final String[] IDS = {"lp_feedwater_heater", "hp_feedwater_heater", "moisture_separator_reheater"};

    private static ModelResourceLocation model(HeatingEquipmentBlockEntity be) {
        return A65ModelRenderer.model("fwheat", BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath());
    }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        for (String id : IDS) event.register(A65ModelRenderer.model("fwheat", id));
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.FEEDWATER_HEATER.get(), c -> new HeatingRenderer());
        event.registerBlockEntityRenderer(BwrBlockEntities.MOISTURE_SEPARATOR_REHEATER.get(), c -> new HeatingRenderer());
    }

    private static boolean formed(HeatingEquipmentBlockEntity be) {
        var s = be.getBlockState();
        return s.getBlock() instanceof HeatingEquipmentBlock && s.getValue(BigMachineBlock.FORMED);
    }

    @Override public void render(HeatingEquipmentBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!formed(be)) return;
        var c = ((HeatingEquipmentBlock) be.getBlockState().getBlock()).layoutOf().controller;
        float angle = switch (be.getBlockState().getValue(BigMachineBlock.FACING)) { case EAST -> 90; case SOUTH -> 180; case WEST -> 270; default -> 0; };
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-angle));
        pose.translate(-.5 - c.getX(), -c.getY(), -.5 - c.getZ());
        MachineMeshCache.model(model(be), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override public AABB getRenderBoundingBox(HeatingEquipmentBlockEntity be) {
        return formed(be) ? ((HeatingEquipmentBlock) be.getBlockState().getBlock()).layoutOf().bounds(be.getBlockPos(), be.getBlockState().getValue(BigMachineBlock.FACING))
                : new AABB(be.getBlockPos());
    }
    @Override public int getViewDistance() { return 160; }
    @Override public boolean shouldRenderOffScreen(HeatingEquipmentBlockEntity be) { return formed(be); }
    @Override public boolean shouldRender(HeatingEquipmentBlockEntity be, Vec3 camera) {
        return formed(be) && MachineMeshCache.withinDistance(getRenderBoundingBox(be), camera, getViewDistance());
    }
}
