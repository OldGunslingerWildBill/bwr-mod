package dev.bwr.mod.mekanism;

import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.ChemicalStack;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

/** GameTest support for the Mekanism nitrogen input. Only loaded by tests that first checked Mekanism is present. */
public final class NitrogenGasCheck {
    private NitrogenGasCheck() {}

    /** Returns null when everything holds, otherwise the first thing that does not. */
    public static String run(Level level, BlockPos supplyPos, BlockPos ventPos) {
        var supply = (ContainmentEquipmentBlockEntity) level.getBlockEntity(supplyPos);
        if (!NitrogenSupplyChemicalHandler.isNitrogenId(ResourceLocation.fromNamespaceAndPath("mekanism_elements", "nitrogen"))
                || !NitrogenSupplyChemicalHandler.isNitrogenId(ResourceLocation.fromNamespaceAndPath("somemod", "nitrogen"))
                || NitrogenSupplyChemicalHandler.isNitrogenId(ResourceLocation.fromNamespaceAndPath("mekanism", "oxygen"))
                || NitrogenSupplyChemicalHandler.isNitrogenId(ResourceLocation.fromNamespaceAndPath("x", "nitrogen_dioxide")))
            return "the nitrogen id test is wrong";
        var handler = level.getCapability(MekanismSteam.CHEMICAL_HANDLER, supplyPos, null);
        if (handler == null) return "nitrogen supply exposes no chemical handler";
        if (level.getCapability(MekanismSteam.CHEMICAL_HANDLER, ventPos, null) != null)
            return "the wetwell vent valve exposes a chemical handler";
        var steam = MekanismSteam.steam();
        if (steam == null) return "no steam in this Mekanism";
        var hydrogen = MekanismAPI.CHEMICAL_REGISTRY.getHolder(ResourceLocation.fromNamespaceAndPath("mekanism", "hydrogen"));
        var other = new ChemicalStack(steam, 500);
        if (handler.isValid(0, other) || !handler.insertChemical(0, other, Action.EXECUTE).equals(other)
                || supply.gasMb() != 0) return "a non-nitrogen chemical was accepted";
        if (hydrogen.isPresent() && handler.isValid(0, new ChemicalStack(hydrogen.get(), 10)))
            return "hydrogen was accepted as nitrogen";
        if (handler.getChemicalTanks() != 1 || handler.getChemicalTankCapacity(0) != ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB)
            return "tank layout";
        // Stand steam in for nitrogen to drive the insert path: the predicate seam is the only difference.
        var stub = new NitrogenSupplyChemicalHandler(supply, stack -> stack.is(steam));
        var offer = new ChemicalStack(steam, 300);
        if (!stub.insertChemical(0, offer, Action.SIMULATE).isEmpty() || supply.gasMb() != 0) return "simulation changed the buffer";
        if (!stub.insertChemical(0, offer, Action.EXECUTE).isEmpty() || supply.gasMb() != 300) return "insert did not fill the buffer";
        var rest = stub.insertChemical(0, new ChemicalStack(steam, 20_000), Action.EXECUTE);
        if (supply.gasMb() != ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB
                || rest.getAmount() != 20_000 - (ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB - 300))
            return "a full buffer took more than its capacity: " + supply.gasMb() + " rest " + rest.getAmount();
        if (!stub.extractChemical(0, 100, Action.EXECUTE).isEmpty() || supply.gasMb() != ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB)
            return "a pipe drained the buffer";
        return null;
    }
}
