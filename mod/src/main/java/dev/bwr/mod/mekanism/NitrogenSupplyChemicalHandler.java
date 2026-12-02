package dev.bwr.mod.mekanism;

import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;

/**
 * Optional Mekanism input for the containment nitrogen supply. Insert only: a pipe can fill the supply's small gas
 * buffer but never drain it. Never loaded without Mekanism ({@link BwrMekanismSupport} is the guard).
 *
 * <p>Base Mekanism 10.7 has no nitrogen gas; several addons add one, each in its own namespace. So the test is
 * the chemical's registry path, {@code nitrogen}, in any namespace, or membership of the {@code c:nitrogen} chemical tag
 * for an addon that tags instead of naming it that way.
 */
final class NitrogenSupplyChemicalHandler implements IChemicalHandler {
    static final TagKey<Chemical> NITROGEN_TAG =
            TagKey.create(MekanismAPI.CHEMICAL_REGISTRY_NAME, ResourceLocation.fromNamespaceAndPath("c", "nitrogen"));

    private final ContainmentEquipmentBlockEntity supply;
    private final java.util.function.Predicate<ChemicalStack> accepts;

    NitrogenSupplyChemicalHandler(ContainmentEquipmentBlockEntity supply) { this(supply, NitrogenSupplyChemicalHandler::isNitrogen); }
    /** The predicate is a seam for tests: base Mekanism has no nitrogen to offer. */
    NitrogenSupplyChemicalHandler(ContainmentEquipmentBlockEntity supply, java.util.function.Predicate<ChemicalStack> accepts) {
        this.supply = supply; this.accepts = accepts;
    }

    /** Any namespace: several Mekanism addons each register their own {@code nitrogen}. */
    static boolean isNitrogenId(ResourceLocation id) { return "nitrogen".equals(id.getPath()); }

    static boolean isNitrogen(ChemicalStack stack) {
        if (stack.isEmpty()) return false;
        return isNitrogenId(MekanismAPI.CHEMICAL_REGISTRY.getKey(stack.getChemical())) || stack.is(NITROGEN_TAG);
    }

    /** The first nitrogen the registry knows, for showing the buffer; null when no addon supplies one. */
    private static ChemicalStack display(long amount) {
        return MekanismAPI.CHEMICAL_REGISTRY.holders().map(holder -> new ChemicalStack(holder, amount))
                .filter(NitrogenSupplyChemicalHandler::isNitrogen).findFirst().orElse(ChemicalStack.EMPTY);
    }

    @Override public int getChemicalTanks() { return 1; }
    @Override public ChemicalStack getChemicalInTank(int tank) {
        return tank == 0 && supply.gasMb() > 0 ? display(supply.gasMb()) : ChemicalStack.EMPTY;
    }
    @Override public void setChemicalInTank(int tank, ChemicalStack stack) {}
    @Override public long getChemicalTankCapacity(int tank) {
        return tank == 0 ? ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB : 0;
    }
    @Override public boolean isValid(int tank, ChemicalStack stack) { return tank == 0 && accepts.test(stack); }
    @Override public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) {
        if (!isValid(tank, stack)) return stack;
        int offered = (int) Math.min(Integer.MAX_VALUE, stack.getAmount());
        int taken = supply.acceptGasMb(offered, action.simulate());
        if (taken <= 0) return stack;
        return taken >= stack.getAmount() ? ChemicalStack.EMPTY : stack.copyWithAmount(stack.getAmount() - taken);
    }
    @Override public ChemicalStack extractChemical(int tank, long amount, Action action) { return ChemicalStack.EMPTY; }
}
