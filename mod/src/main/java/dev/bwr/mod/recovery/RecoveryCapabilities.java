package dev.bwr.mod.recovery;

import dev.bwr.mod.registry.BwrBlockEntities;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Plain NeoForge capabilities of the recovery station: energy on every face, items for hoppers and pipes. */
public final class RecoveryCapabilities {
    private RecoveryCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BwrBlockEntities.FISSION_GAS_STATION.get(), (be, side) -> be.power());
        event.registerBlockEntity(Capabilities.ItemHandler.BLOCK, BwrBlockEntities.FISSION_GAS_STATION.get(), (be, side) -> be.items());
    }
}
