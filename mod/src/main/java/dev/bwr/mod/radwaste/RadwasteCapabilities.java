package dev.bwr.mod.radwaste;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.registry.BwrBlocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** FE into any block of a machine that has a motor; water into the collector tank's inlet flange only; hopper input into the compactor. */
public final class RadwasteCapabilities {
    private RadwasteCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> BigMachineBlock.controllerOf(level, pos, state) instanceof RadwasteBlockEntity r ? r.energy() : null,
                BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get(), BwrBlocks.RADWASTE_SAMPLE_TANK.get(), BwrBlocks.HIC_DEWATERING_STATION.get(), BwrBlocks.WASTE_DRUM_COMPACTOR.get());
        event.registerBlock(Capabilities.FluidHandler.BLOCK, (level, pos, state, be, side) -> {
            if (side == null || !(state.getBlock() instanceof RadwasteBlock b) || !b.hasPort(state, side, "DRAIN_IN")) return null;
            return BigMachineBlock.controllerOf(level, pos, state) instanceof CollectorTankBlockEntity c ? c.inlet() : null;
        }, BwrBlocks.RADWASTE_COLLECTOR_TANK.get());
        event.registerBlock(Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> BigMachineBlock.controllerOf(level, pos, state) instanceof DrumCompactorBlockEntity c ? c.inputs() : null,
                BwrBlocks.WASTE_DRUM_COMPACTOR.get());
    }
}
