package dev.bwr.core.accident;

import dev.bwr.core.Check;

/** Melted fuel mass to corium blocks, and the ruined-core threshold. */
public final class CoriumInventoryTest {

    private CoriumInventoryTest() {
    }

    public static void testNothingMeltedMakesNoBlocks() {
        Check.exactly(0, CoriumInventory.blocks(0.0, 100), "no melt");
        Check.exactly(0, CoriumInventory.blocks(CoriumInventory.meltedMassKg(150000.0, 0.0), 100), "zero fraction");
        Check.exactly(0, CoriumInventory.blocks(8000.0, 0), "no room");
    }

    public static void testBlocksFromMassAtEightTonnesPerCubicMetre() {
        Check.exactly(1, CoriumInventory.blocks(1.0, 100), "a gram of melt is still one block");
        Check.exactly(1, CoriumInventory.blocks(8000.0, 100), "exactly 8 t is one block");
        Check.exactly(2, CoriumInventory.blocks(8000.1, 100), "just over 8 t rounds up");
        Check.exactly(10, CoriumInventory.blocks(80000.0, 100), "80 t is ten blocks");
        double full = CoriumInventory.meltedMassKg(CoriumInventory.fuelMassKg(180.0 * 4), 1.0);
        Check.relative(720.0 * 270.03 / 238.03, full, 1e-9, "UO2 mass of 720 kg HM");
        Check.exactly(1, CoriumInventory.blocks(full, 100), "four small bundles melted is one block");
    }

    public static void testHalfMeltGivesRoughlyHalfTheBlocks() {
        double fuel = CoriumInventory.fuelMassKg(137000.0); // a big core, heavy metal
        int whole = CoriumInventory.blocks(CoriumInventory.meltedMassKg(fuel, 1.0), 10000);
        int half = CoriumInventory.blocks(CoriumInventory.meltedMassKg(fuel, 0.5), 10000);
        Check.isTrue(whole > 0 && half < whole && Math.abs(half * 2 - whole) <= 1,
                "whole " + whole + " half " + half);
        Check.note("137 t HM core: whole melt %d blocks, half %d blocks", whole, half);
    }

    public static void testCappedToTheInterior() {
        Check.exactly(7, CoriumInventory.blocks(1.0e9, 7), "capped to capacity");
    }

    public static void testRuinedThreshold() {
        SevereAccident sa = new SevereAccident();
        Check.isFalse(sa.isCoreRuined(), "pristine core is not ruined");
        double[] a = sa.toArray();
        a[2] = SevereAccident.RUINED_MELT_FRACTION * 0.5;
        sa.fromArray(a);
        Check.isFalse(sa.isCoreRuined(), "below the melt event is not ruined");
        a[2] = 0.01;
        sa.fromArray(a);
        Check.isTrue(sa.isCoreRuined(), "1% melted is ruined");
        Check.relative(0.01, sa.getInVesselMeltedFraction(), 1e-12, "in-vessel melt");
        a[2] = 0.0;
        a[4] = 0.5;
        sa.fromArray(a);
        Check.isTrue(sa.isCoreRuined(), "melt that left the vessel still ruins it");
        Check.exactly(0.0, sa.getInVesselMeltedFraction(), "ex-vessel melt is not in the vessel");
    }

    public static void testMoltenCoriumCoolingTime() {
        Check.exactly(0L, CoriumInventory.coolingTicks(0), "no corium, nothing to cool");
        Check.exactly(1440L, CoriumInventory.coolingTicks(1), "one block: 72 s");
        Check.isTrue(CoriumInventory.coolingTicks(3) > CoriumInventory.coolingTicks(2)
                && CoriumInventory.coolingTicks(2) > CoriumInventory.coolingTicks(1), "bigger piles cool slower");
        Check.relative(72.0 * Math.pow(3, 5.0 / 3.0), CoriumInventory.coolingSeconds(3), 1e-9, "n^(5/3) law");
        Check.exactly(36000L, CoriumInventory.coolingTicks(500), "capped at 30 minutes");
        Check.note("cooling: 1 block %.0f s, 3 blocks %.0f s, 6 blocks %.0f s", CoriumInventory.coolingSeconds(1),
                CoriumInventory.coolingSeconds(3), CoriumInventory.coolingSeconds(6));
    }
}
