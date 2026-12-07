package dev.bwr.mod.power;

import dev.bwr.mod.registry.BwrBlockEntities;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** The skids' FE faces (AC bus, DC bus) and their two cooling-water flanges, and the filter housing's cartridge slot. */
@EventBusSubscriber(modid = "bwr")
public final class TurbineAuxCapabilities {
    private TurbineAuxCapabilities() {}

    @SubscribeEvent
    public static void register(RegisterCapabilitiesEvent event) {
        // The LP Blade Storage Stand stocks blade sections from hoppers and pipes on any face (TURBINE-MAINTENANCE.md); the casing cradle does not.
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BwrBlockEntities.TURBINE_STAND.get(),
                (be, side) -> be.kind() == TurbineStandBlock.Kind.BLADES ? be.items() : null);
        // The Oil Filter Housing takes a cartridge into an empty slot from hoppers and pipes on any face and gives none back (TURBINE-AUX.md).
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BwrBlockEntities.TURBINE_AUX.get(), (be, side) -> be.cartridgeAutomation());
        // A full-size housing takes it on any of its cells (only the controller cell has the block entity).
        event.registerBlock(Capabilities.ItemHandler.BLOCK, (level, pos, state, be, side) -> {
            var housing = be == null ? TurbineAuxBlock.housingAt(level, pos) : null;
            return housing == null ? null : housing.cartridgeAutomation();
        }, dev.bwr.mod.registry.BwrBlocks.OIL_FILTER_HOUSING.get());
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BwrBlockEntities.TURBINE_AUX.get(), (be, side) -> {
            if (side == null) return null;
            var state = be.getBlockState();
            var block = (TurbineAuxBlock) state.getBlock();
            return block.dcFace(state, side) ? be.dcEnergy : block.acFace(state, side) ? be.acEnergy : null;
        });
        // The auxiliary oil pump set's motor cell has no block entity: FE on its free faces goes to the pump cell's bus (TURBINE-DRIVEN-PUMPS.md).
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) ->
                state.getBlock() instanceof RftAuxOilPumpBlock set ? set.motorEnergy(level, pos, state, side) : null,
                dev.bwr.mod.registry.BwrBlocks.RFT_AUX_OIL_PUMP.get());
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BwrBlockEntities.TURBINE_AUX.get(), (be, side) -> {
            if (side == null) return null;
            var state = be.getBlockState();
            var block = (TurbineAuxBlock) state.getBlock();
            int port = block.waterPort(state, side);
            return port == 1 ? be.coldInlet() : port == 2 ? be.hotOutlet() : null;
        });
        // A full-size Generator Cooling Skid (only its controller cell has the block entity): FE on any face of any cell but the two flange
        // faces, cooling water on the flange of its inlet cell and of its outlet cell.
        event.registerBlock(Capabilities.EnergyStorage.BLOCK, (level, pos, state, be, side) -> {
            if (be != null || side == null || !(state.getBlock() instanceof TurbineAuxBlock block) || !block.acFace(state, side)) return null;
            var skid = TurbineAuxBlock.skidAt(level, pos);
            return skid == null ? null : skid.acEnergy;
        }, dev.bwr.mod.registry.BwrBlocks.GENERATOR_COOLING_SKID.get());
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            if (be != null || side == null || !(state.getBlock() instanceof TurbineAuxBlock block)) return null;
            int port = block.waterPort(state, side);
            if (port == 0) return null;
            var skid = TurbineAuxBlock.skidAt(level, pos);
            return skid == null ? null : port == 1 ? skid.coldInlet() : skid.hotOutlet();
        }, dev.bwr.mod.registry.BwrBlocks.GENERATOR_COOLING_SKID.get());
    }
}
