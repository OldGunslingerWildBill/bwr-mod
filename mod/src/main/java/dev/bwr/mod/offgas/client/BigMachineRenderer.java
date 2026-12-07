package dev.bwr.mod.offgas.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.offgas.*;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;

/** The whole machine is drawn once, by its controller block entity, from one cached mesh (the condenser's way); the other cells draw nothing. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class BigMachineRenderer<T extends BlockEntity> implements BlockEntityRenderer<T> {
    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("bwr", "block/vacuum/" + name + "/body"));
    }
    public static final ModelResourceLocation SJAE = model("sjae"), CAR_OFF = model("car_pump_off"), CAR_ON = model("car_pump_on"),
            BED = model("off_gas_bed"), STATION = model("fission_gas_station");
    private static ModelResourceLocation rwcu(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("bwr", "block/rwcu/pump_big/" + name + "/body"));
    }
    public static final ModelResourceLocation RWCU_PUMP_OFF = rwcu("rwcu_pump_off"), RWCU_PUMP_ON = rwcu("rwcu_pump_on");
    /** The full-size Oil Filter Housing (TURBINE-AUX.md): side A or B in service, the off-service cover closed or open. Index: side_b * 2 + off_open. */
    public static final ModelResourceLocation[] OIL_FILTER = java.util.stream.Stream.of("a_closed", "a_open", "b_closed", "b_open")
            .map(n -> ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("bwr", "block/turbine_aux/oil_filter_housing_big/body_" + n))).toArray(ModelResourceLocation[]::new);

    /** The full-size Generator Cooling Skid (TURBINE-AUX.md): one body. */
    public static final ModelResourceLocation COOLING_SKID = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath("bwr", "block/turbine_aux/generator_cooling_skid_big/body"));

    private final BigLayout layout;
    private final java.util.function.Function<T, ModelResourceLocation> pick;

    private BigMachineRenderer(BigLayout layout, java.util.function.Function<T, ModelResourceLocation> pick) {
        this.layout = layout;
        this.pick = pick;
    }

    @SubscribeEvent public static void models(ModelEvent.RegisterAdditional event) {
        for (var m : new ModelResourceLocation[] {SJAE, CAR_OFF, CAR_ON, BED, STATION, RWCU_PUMP_OFF, RWCU_PUMP_ON}) event.register(m);
        for (var m : OIL_FILTER) event.register(m);
        event.register(COOLING_SKID);
    }

    @SubscribeEvent public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(BwrBlockEntities.SJAE.get(), (BlockEntityRendererProvider.Context c) -> new BigMachineRenderer<SjaeBlockEntity>(BigLayout.SJAE, b -> SJAE));
        event.registerBlockEntityRenderer(BwrBlockEntities.CAR_PUMP.get(), (BlockEntityRendererProvider.Context c) -> new BigMachineRenderer<CarPumpBlockEntity>(BigLayout.CAR,
                b -> b.getBlockState().getValue(CarPumpBlock.RUNNING) ? CAR_ON : CAR_OFF));
        event.registerBlockEntityRenderer(BwrBlockEntities.OFF_GAS.get(), (BlockEntityRendererProvider.Context c) -> new BigMachineRenderer<OffGasBlockEntity>(BigLayout.BED, b -> BED));
        event.registerBlockEntityRenderer(BwrBlockEntities.FISSION_GAS_STATION.get(),
                (BlockEntityRendererProvider.Context c) -> new BigMachineRenderer<dev.bwr.mod.recovery.FissionGasStationBlockEntity>(BigLayout.STATION, b -> STATION));
        event.registerBlockEntityRenderer(BwrBlockEntities.RWCU_PUMP.get(), (BlockEntityRendererProvider.Context c) -> new BigMachineRenderer<dev.bwr.mod.rwcu.RwcuPumpBlockEntity>(BigLayout.RWCU_PUMP,
                b -> b.getBlockState().getValue(dev.bwr.mod.rwcu.RwcuPumpBlock.RUNNING) ? RWCU_PUMP_ON : RWCU_PUMP_OFF));
        // The turbine auxiliaries share one block entity type: a formed Oil Filter Housing and a formed Generator Cooling Skid are drawn here,
        // each by its own layout (the one-block skids are block models).
        event.registerBlockEntityRenderer(BwrBlockEntities.TURBINE_AUX.get(), (BlockEntityRendererProvider.Context c) -> {
            var housing = new BigMachineRenderer<dev.bwr.mod.power.TurbineAuxBlockEntity>(
                    dev.bwr.mod.power.OilFilterHousingBlock.LAYOUT, b -> OIL_FILTER[(b.getBlockState().getValue(dev.bwr.mod.power.TurbineAuxBlock.SIDE_B) ? 2 : 0)
                            + (b.getBlockState().getValue(dev.bwr.mod.power.TurbineAuxBlock.OFF_OPEN) ? 1 : 0)]);
            var skid = new BigMachineRenderer<dev.bwr.mod.power.TurbineAuxBlockEntity>(dev.bwr.mod.power.GeneratorCoolingSkidBlock.LAYOUT, b -> COOLING_SKID);
            return new BlockEntityRenderer<dev.bwr.mod.power.TurbineAuxBlockEntity>() {
                private BigMachineRenderer<dev.bwr.mod.power.TurbineAuxBlockEntity> of(dev.bwr.mod.power.TurbineAuxBlockEntity be) {
                    return be.getBlockState().getBlock() instanceof dev.bwr.mod.power.GeneratorCoolingSkidBlock ? skid : housing;
                }
                @Override public void render(dev.bwr.mod.power.TurbineAuxBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
                    of(be).render(be, partial, pose, buffers, light, overlay);
                }
                @Override public AABB getRenderBoundingBox(dev.bwr.mod.power.TurbineAuxBlockEntity be) { return of(be).getRenderBoundingBox(be); }
                @Override public int getViewDistance() { return housing.getViewDistance(); }
                @Override public boolean shouldRenderOffScreen(dev.bwr.mod.power.TurbineAuxBlockEntity be) { return of(be).shouldRenderOffScreen(be); }
                @Override public boolean shouldRender(dev.bwr.mod.power.TurbineAuxBlockEntity be, Vec3 camera) { return of(be).shouldRender(be, camera); }
            };
        });
    }

    private static boolean formed(BlockEntity be) {
        var s = be.getBlockState();
        return s.hasProperty(BigMachineBlock.FORMED) && s.getValue(BigMachineBlock.FORMED);
    }

    @Override public void render(T be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!formed(be)) return;
        var c = layout.controller;
        float angle = switch (be.getBlockState().getValue(BigMachineBlock.FACING)) { case EAST -> 90; case SOUTH -> 180; case WEST -> 270; default -> 0; };
        pose.pushPose();
        pose.translate(.5, 0, .5);
        pose.mulPose(Axis.YP.rotationDegrees(-angle));
        pose.translate(-.5 - c.getX(), -c.getY(), -.5 - c.getZ());
        MachineMeshCache.model(pick.apply(be), pose, buffers, light, overlay);
        pose.popPose();
    }

    @Override public AABB getRenderBoundingBox(T be) {
        return formed(be) ? layout.bounds(be.getBlockPos(), be.getBlockState().getValue(BigMachineBlock.FACING)) : new AABB(be.getBlockPos());
    }
    @Override public int getViewDistance() { return 160; }
    @Override public boolean shouldRenderOffScreen(T be) { return formed(be); }
    @Override public boolean shouldRender(T be, Vec3 camera) {
        return formed(be) && MachineMeshCache.withinDistance(getRenderBoundingBox(be), camera, getViewDistance());
    }
}
