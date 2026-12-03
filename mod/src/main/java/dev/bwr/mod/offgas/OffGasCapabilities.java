package dev.bwr.mod.offgas;

import dev.bwr.mod.registry.BwrBlocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Plain NeoForge capabilities only (the Mekanism chemical outputs live in dev.bwr.mod.mekanism). Any block of a full-size pump answers for the controller. */
public final class OffGasCapabilities {
    private OffGasCapabilities() {}

    public static void register(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> BigMachineBlock.controllerOf(level, pos, state) instanceof CarPumpBlockEntity pump ? pump.power() : null,
                BwrBlocks.CAR_PUMP.get());
    }
}
