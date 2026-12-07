package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.eccs.TurbineAssemblyBlock;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;

/** Loads the real client models and checks every cell and rotation, then closes the test client. */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class TurbineModelCheck {
    private TurbineModelCheck() {}

    @SubscribeEvent
    public static void baked(ModelEvent.BakingCompleted event) {
        if (!Boolean.getBoolean("bwr.turbineModelCheck")) return;
        PumpModelCheck.run(event);
        int checked = 0;
        for (TurbineAssemblyBlock block : new TurbineAssemblyBlock[]{BwrBlocks.RCIC_TWL.get(), BwrBlocks.HPCI_TURBINE.get()}) {
            int faces = 0;
            for(boolean modern:new boolean[]{false,true}) for (Direction facing : Direction.Plane.HORIZONTAL) {
                var root=block.defaultBlockState().setValue(TurbineAssemblyBlock.MODERN,modern);
                for (int cell = 0; cell < block.cellCount(root); cell++) {
                    var state = root.setValue(TurbineAssemblyBlock.CELL, cell).setValue(TurbineAssemblyBlock.FACING, facing);
                    var model = event.getModels().get(BlockModelShaper.stateToModelLocation(state));
                    if (model == null || model == event.getModelManager().getMissingModel()) throw new IllegalStateException("Missing turbine model " + state);
                    var quads = model.getQuads(state, null, RandomSource.create(0), net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null);
                    for (var quad : quads) {
                        if (quad.getSprite().contents().name().getPath().equals("missingno")) throw new IllegalStateException("Missing turbine material " + state);
                        int[] data = quad.getVertices();
                        int stride = data.length / 4;
                        for (int vertex = 0; vertex < 4; vertex++) for (int axis = 0; axis < 3; axis++) {
                            float p = Float.intBitsToFloat(data[vertex * stride + axis]);
                            if (!Float.isFinite(p) || p < -0.001F || p > 1.001F) throw new IllegalStateException("Turbine cell exceeds its block: " + state + " coordinate=" + p);
                        }
                    }
                    faces += quads.size();
                    checked++;
                }
            }
            if (faces < 1000) throw new IllegalStateException("Turbine mesh unexpectedly empty: " + block + " quads=" + faces);
            var id = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block);
            var item = event.getModels().get(ModelResourceLocation.inventory(id));
            if (item == null || item == event.getModelManager().getMissingModel() || item.getQuads(null, null, RandomSource.create(0), net.neoforged.neoforge.client.model.data.ModelData.EMPTY, null).isEmpty())
                throw new IllegalStateException("Missing assembly inventory model " + id);
            LogUtils.getLogger().info("TURBINE MODEL CHECK: {} has {} baked quads across four rotations", id, faces);
        }
        LogUtils.getLogger().info("TURBINE MODEL CHECK PASS: {} cell states and both inventory models", checked);
        if(System.getProperty("bwr.checkBatch")==null && !Boolean.getBoolean("bwr.rvuCheck") && !Boolean.getBoolean("bwr.keybindClientCheck") && !Boolean.getBoolean("bwr.rtgClientCheck") && !Boolean.getBoolean("bwr.largeRtgClientCheck") && !Boolean.getBoolean("bwr.shieldingClientCheck") && !Boolean.getBoolean("bwr.breedingClientCheck") && !Boolean.getBoolean("bwr.thoriumClientCheck") && !Boolean.getBoolean("bwr.turbineAuxCheck") && !Boolean.getBoolean("bwr.turbineHallCheck") && !Boolean.getBoolean("bwr.shellExchangerCheck") && !Boolean.getBoolean("bwr.hxMultiblockCheck") && !Boolean.getBoolean("bwr.rwcuClientCheck") && !Boolean.getBoolean("bwr.motorPumpShots") && !Boolean.getBoolean("bwr.ripModelCheck") && !Boolean.getBoolean("bwr.coreModelCheck") && !Boolean.getBoolean("bwr.spargerCheck") && !Boolean.getBoolean("bwr.machineRenderCheck") && !Boolean.getBoolean("bwr.terryPanelCheck") && !Boolean.getBoolean("bwr.alphaClientCheck") && !Boolean.getBoolean("bwr.gridClientCheck") && !Boolean.getBoolean("bwr.floodlightClientCheck") && !Boolean.getBoolean("bwr.recorderClientCheck") && !Boolean.getBoolean("bwr.pumpPanelCheck") && !Boolean.getBoolean("bwr.powerPanelCheck") && !Boolean.getBoolean("bwr.condenserPanelCheck") && !Boolean.getBoolean("bwr.coolingPanelCheck") && !Boolean.getBoolean("bwr.tankPanelCheck") && !Boolean.getBoolean("bwr.compactCorePanelCheck") && !Boolean.getBoolean("bwr.vesselModelCheck") && !Boolean.getBoolean("bwr.suppressionPanelCheck") && !Boolean.getBoolean("bwr.guiPerformanceCheck") && !Boolean.getBoolean("bwr.creativePerformanceCheck") && !Boolean.getBoolean("bwr.panelClientCheck") && !Boolean.getBoolean("bwr.containmentClientCheck") && !Boolean.getBoolean("bwr.panelPerformanceCheck") && !Boolean.getBoolean("bwr.fcdClientCheck") && !Boolean.getBoolean("bwr.mimicClientCheck") && !Boolean.getBoolean("bwr.networkingClientCheck") && !Boolean.getBoolean("bwr.radiationClientCheck") && !Boolean.getBoolean("bwr.spentFuelPoolCheck") && !Boolean.getBoolean("bwr.uraniumClientCheck") && !Boolean.getBoolean("bwr.furnitureClientCheck") && !Boolean.getBoolean("bwr.lampClientCheck") && !Boolean.getBoolean("bwr.boardClientCheck") && !Boolean.getBoolean("bwr.guiScreenCheck") && !Boolean.getBoolean("bwr.accidentBlastClientCheck") && !Boolean.getBoolean("bwr.refuellingBridgeCheck") && !Boolean.getBoolean("bwr.compatSessionCheck") && !Boolean.getBoolean("bwr.effortlessRepro") && !Boolean.getBoolean("bwr.cavityCheck") && !Boolean.getBoolean("bwr.chuteSlotCheck") && !Boolean.getBoolean("bwr.rpvRemodelCheck") && !Boolean.getBoolean("bwr.buildingCraneCheck") && !Boolean.getBoolean("bwr.coolingTowerShots") && System.getProperty("bwr.turbinePumpShots")==null && System.getProperty("bwr.steamValveShots")==null && System.getProperty("bwr.tankNozzleShots")==null && System.getProperty("bwr.mainTurbineShots")==null && System.getProperty("bwr.pipeShots")==null && System.getProperty("bwr.oilValveShots")==null) Minecraft.getInstance().execute(() -> Minecraft.getInstance().stop());
    }
}
