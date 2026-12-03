package dev.bwr.mod.recovery;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.registry.BwrBlocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Plain NeoForge capabilities of the recovery station: energy on every face, items for hoppers and pipes, from any block of the full-size station. */
public final class RecoveryCapabilities {
    private RecoveryCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> BigMachineBlock.controllerOf(level, pos, state) instanceof FissionGasStationBlockEntity b ? b.power() : null,
                BwrBlocks.FISSION_GAS_STATION.get());
        event.registerBlock(Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> BigMachineBlock.controllerOf(level, pos, state) instanceof FissionGasStationBlockEntity b ? b.items() : null,
                BwrBlocks.FISSION_GAS_STATION.get());
    }
}
