package dev.bwr.mod.radwaste.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.a65.client.A65ModelRenderer;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.radwaste.DrumCompactorBlockEntity;
import dev.bwr.mod.radwaste.HicStationBlockEntity;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

import java.util.function.Function;

/** Draws the radwaste machines' Blender models (the a65 models, bwr:block/radwaste/NAME/body) once from the controller cell, as the vacuum machines are drawn. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class RadwasteRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private static final String[] MODELS = {"radwaste_collector_tank", "radwaste_filter_demineralizer", "radwaste_sample_tank", "spent_resin_tank",
            "hic_dewatering_station_empty", "hic_dewatering_station_loaded", "waste_drum_compactor_empty", "waste_drum_compactor_loaded", "high_integrity_container"};

    private final Function<T, String> modelOf;

    private RadwasteRenderer(Function<T, String> modelOf) { this.modelOf = modelOf; }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        for (String m : MODELS) event.register(A65ModelRenderer.model("radwaste", m));
    }

    private static String path(BlockEntity be) { return BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath(); }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_COLLECTOR.get(), c -> new RadwasteRenderer<>(RadwasteRenderer::path));
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_SKID.get(), c -> new RadwasteRenderer<>(RadwasteRenderer::path));
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_SAMPLE.get(), c -> new RadwasteRenderer<>(RadwasteRenderer::path));
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_RESIN_TANK.get(), c -> new RadwasteRenderer<>(RadwasteRenderer::path));
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_HIC_STATION.get(),
                c -> new RadwasteRenderer<HicStationBlockEntity>(be -> path(be) + (be.present() ? "_loaded" : "_empty")));
        event.registerBlockEntityRenderer(BwrBlockEntities.RW_COMPACTOR.get(),
                c -> new RadwasteRenderer<DrumCompactorBlockEntity>(be -> path(be) + (be.hasDrum() ? "_loaded" : "_empty")));
        event.registerBlockEntityRenderer(BwrBlockEntities.WASTE_CONTAINER.get(), c -> new RadwasteRenderer<>(RadwasteRenderer::path));
    }

    private static boolean formed(BlockEntity be) {
        var s = be.getBlockState();
        return s.getBlock() instanceof BigMachineBlock && s.getValue(BigMachineBlock.FORMED);
    }

    @Override public void render(T be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!formed(be)) return;
        var state = be.getBlockState();
        var block = (BigMachineBlock) state.getBlock();
        var c = block.layoutOf().controller;
        float angle = switch (state.getValue(BigMachineBlock.FACING)) { case EAST -> 90; case SOUTH -> 180; case WEST -> 270; default -> 0; };
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-angle));
        pose.translate(-.5 - c.getX(), -c.getY(), -.5 - c.getZ());
        MachineMeshCache.model(A65ModelRenderer.model("radwaste", modelOf.apply(be)), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override public AABB getRenderBoundingBox(T be) {
        return formed(be) ? ((BigMachineBlock) be.getBlockState().getBlock()).layoutOf().bounds(be.getBlockPos(), be.getBlockState().getValue(BigMachineBlock.FACING)) : new AABB(be.getBlockPos());
    }
    @Override public int getViewDistance() { return 160; }
    @Override public boolean shouldRenderOffScreen(T be) { return formed(be); }
    @Override public boolean shouldRender(T be, Vec3 camera) { return formed(be) && MachineMeshCache.withinDistance(getRenderBoundingBox(be), camera, getViewDistance()); }
}
