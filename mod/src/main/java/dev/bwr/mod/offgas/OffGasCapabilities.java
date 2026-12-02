package dev.bwr.mod.offgas;

import dev.bwr.mod.registry.BwrBlockEntities;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Plain NeoForge capabilities only (the Mekanism chemical outputs live in dev.bwr.mod.mekanism). */
public final class OffGasCapabilities {
    private OffGasCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.EnergyStorage.BLOCK, BwrBlockEntities.CAR_PUMP.get(), (be, side) -> be.power());
    }
}
