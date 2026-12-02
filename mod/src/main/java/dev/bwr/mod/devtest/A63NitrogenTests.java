package dev.bwr.mod.devtest;

import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Alpha.63: nitrogen gas for the containment inerting supply (the Mekanism input and the buffer). */
@GameTestHolder("bwra63")
@PrefixGameTestTemplate(false)
public final class A63NitrogenTests {
    private A63NitrogenTests() {}
    // The test server keeps its world between runs; fresh positions each run keep old block entities out of the way.
    private static final int RUN_SHIFT = Math.floorMod(java.util.UUID.randomUUID().hashCode(), 100_000) * 64;

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void nitrogenGasBufferRunsTheSupplyBeforeCanisters(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = new BlockPos(47012 + RUN_SHIFT, 190, 47012);
        level.setBlock(pos, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get().defaultBlockState(), 3);
        var supply = (ContainmentEquipmentBlockEntity) level.getBlockEntity(pos);
        supply.energy().receiveEnergy(20_000, false);
        helper.assertTrue(!supply.supplied() && supply.gasMb() == 0, "a fresh supply holds gas or reports supply");
        helper.assertTrue(supply.acceptGasMb(10, true) == 10 && supply.gasMb() == 0, "simulated gas changed the buffer");
        helper.assertTrue(supply.acceptGasMb(10, false) == 10 && supply.gasMb() == 10 && supply.supplied(),
                "10 mB of gas did not supply the unit");
        helper.assertTrue(supply.acceptGasMb(ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB, false)
                        == ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB - 10
                        && supply.gasMb() == ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB,
                "the buffer took more than its capacity");
        helper.assertTrue(supply.acceptGasMb(1, false) == 0, "a full buffer accepted more gas");
        // Canister and gas together: gas runs down first, the canister is untouched until it is gone.
        supply.refill();
        int canister = supply.nitrogenTicks();
        for (int i = 0; i < 8; i++) supply.spendTick();
        helper.assertTrue(supply.nitrogenTicks() == canister
                        && supply.gasMb() == ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB - 2,
                "4 ticks per mB: 8 ticks should use 2 mB and no canister; gas=" + supply.gasMb());
        // Persistence: gas is saved, and is absent from the tag when there is none.
        var tag = supply.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(tag.getInt("GasMb") == supply.gasMb(), "gas not saved");
        var reloaded = new ContainmentEquipmentBlockEntity(pos, level.getBlockState(pos));
        reloaded.loadWithComponents(tag, level.registryAccess());
        helper.assertTrue(reloaded.gasMb() == supply.gasMb() && reloaded.nitrogenTicks() == supply.nitrogenTicks(),
                "gas did not survive a reload");
        BlockPos empty = pos.east(2);
        level.setBlock(empty, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get().defaultBlockState(), 3);
        var none = (ContainmentEquipmentBlockEntity) level.getBlockEntity(empty);
        var emptyTag = none.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(!emptyTag.contains("GasMb") && !emptyTag.contains("GasTickCredit"),
                "an empty gas buffer wrote NBT keys");
        // An old save (no gas keys) loads with an empty buffer.
        none.loadWithComponents(emptyTag, level.registryAccess());
        helper.assertTrue(none.gasMb() == 0, "old save loaded with gas");
        // Gas alone runs the supply to nothing, then it stops supplying.
        none.energy().receiveEnergy(20_000, false);
        none.acceptGasMb(2, false);
        for (int i = 0; i < 8; i++) none.spendTick();
        helper.assertTrue(none.gasMb() == 0 && none.gasTicks() == 0 && !none.supplied(),
                "2 mB did not run exactly 8 ticks: gas=" + none.gasMb() + " ticks=" + none.gasTicks());
        // The vent valve shares the block entity but takes no gas.
        BlockPos ventPos = pos.east(4);
        level.setBlock(ventPos, BwrBlocks.CONTAINMENT_VENT_VALVE.get().defaultBlockState(), 3);
        var vent = (ContainmentEquipmentBlockEntity) level.getBlockEntity(ventPos);
        helper.assertTrue(vent.acceptGasMb(100, false) == 0 && vent.gasMb() == 0, "the vent valve took nitrogen");
        // The Elements gas recipe loads only with both mods; without Elements it must not be parsed (or break loading).
        var recipeId = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("bwr", "nitrogen_canister_from_elements_gas");
        boolean both = net.neoforged.fml.ModList.get().isLoaded("mekanism") && net.neoforged.fml.ModList.get().isLoaded("mekanismelements");
        helper.assertTrue(level.getServer().getRecipeManager().byKey(recipeId).isPresent() == both,
                "the Elements nitrogen canister recipe is " + (both ? "missing" : "loaded without both mods"));
        if (net.neoforged.fml.ModList.get().isLoaded("mekanism")) {
            String problem = dev.bwr.mod.mekanism.NitrogenGasCheck.run(level, empty, ventPos);
            helper.assertTrue(problem == null, "Mekanism nitrogen input: " + problem);
        } else System.out.println("MEKANISM-ABSENT: gas buffer checked without the chemical capability");
        helper.succeed();
    }
}
