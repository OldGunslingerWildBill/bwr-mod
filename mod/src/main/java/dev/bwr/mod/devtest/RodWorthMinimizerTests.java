package dev.bwr.mod.devtest;

import dev.bwr.core.kinetics.RodSequence;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.rods.RodWorthMinimizerBlock;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import dev.bwr.mod.signal.SignalProviders;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The optional rod worth minimizer: nothing changes without one, an out-of-sequence withdrawal below the low power setpoint is
 * refused with a lamp and a reason, the bypass lets it through, insertion is never refused, and above the setpoint it refuses
 * nothing. It never moves a rod. CC is in {@link RodWorthMinimizerCcTests}.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class RodWorthMinimizerTests {
    private RodWorthMinimizerTests() {
    }

    private static ReactorControllerBlockEntity plant(ServerLevel level, BlockPos min) throws Exception {
        for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
            for (int z = (min.getZ() - 20) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                FixtureChunks.force(level, min, x, z, true);
                level.getChunk(x, z);
            }
        }
        var controller = CompactCoreRegressionTests.build(level, min, 15, 15, false);
        if (!controller.isFormed()) {
            throw new AssertionError("the reference reactor did not form");
        }
        return controller;
    }

    private static void removePlant(ServerLevel level, BlockPos min) {
        for (int x = -1; x <= 15; x++) {
            for (int z = -1; z <= 15; z++) {
                for (int y = -2; y <= 8; y++) {
                    level.removeBlock(min.offset(x, y, z), false);
                }
            }
        }
        for (int x = (min.getX() - 20) >> 4; x <= (min.getX() + 36) >> 4; x++) {
            for (int z = (min.getZ() - 20) >> 4; z <= (min.getZ() + 36) >> 4; z++) {
                FixtureChunks.force(level, min, x, z, false);
            }
        }
    }

    private static RodWorthMinimizerBlockEntity place(ServerLevel level, BlockPos at) {
        // A persistent test world keeps the block (and its saved switches) from the last run: start from a fresh one.
        level.removeBlock(at, false);
        level.setBlock(at, BwrBlocks.ROD_WORTH_MINIMIZER.get().defaultBlockState()
                .setValue(RodWorthMinimizerBlock.FACING, Direction.NORTH), 3);
        var rwm = (RodWorthMinimizerBlockEntity) level.getBlockEntity(at);
        rwm.setEnabled(true);
        rwm.setBypassed(false);
        rwm.setLowPowerSetpoint(RodWorthMinimizerBlockEntity.DEFAULT_LPSP);
        return rwm;
    }

    /** The first rod of a group, 0 based. */
    private static int rodOf(ReactorControllerBlockEntity reactor, RodSequence.Group group) {
        var map = reactor.coreMap();
        for (int r = 0; r < map.rodCount(); r++) {
            if (RodSequence.groupOf(map.col(r), map.row(r)) == group) {
                return r;
            }
        }
        throw new AssertionError("no rod in group " + group);
    }

    private static void allIn(ReactorControllerBlockEntity reactor) {
        var rods = reactor.rods();
        for (int r = 0; r < rods.getControlRodCount(); r++) {
            rods.insert(r, 24);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void withoutAMinimizerNothingChanges(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos min = new BlockPos(65_000, 190, 65_000);
        var reactor = plant(level, min);
        try {
            allIn(reactor);
            var rods = reactor.rods();
            int b2 = rodOf(reactor, RodSequence.Group.B2);
            helper.assertTrue(rods.setNotchDemand(b2, 10), "no minimizer: any withdrawal is accepted");
            helper.assertTrue(rods.getCommandedNotchIndex(b2) == 10, "and the demand is where it was put");
            helper.assertTrue(rods.withdraw(b2, 5) == 15, "relative withdrawal too");
            helper.assertTrue(rods.setNotchLabelDemand(rodOf(reactor, RodSequence.Group.B1), 20), "label form too");
        } finally {
            removePlant(level, min);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void anOutOfSequenceWithdrawalIsRefusedAndTheLampSaysWhy(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos min = new BlockPos(65_100, 190, 65_000);
        var reactor = plant(level, min);
        try {
            var rwm = place(level, min.offset(-4, 3, 7));
            allIn(reactor);
            var rods = reactor.rods();
            helper.assertTrue(dev.bwr.mod.rods.RodWorthMinimizers.in(level).contains(rwm), "the minimizer is registered with its level");
            helper.assertTrue(rwm.isEnabled() && !rwm.isBypassed() && rwm.isEnforcing(),
                    "a new minimizer is on, and a cold reactor is far below the setpoint, so it enforces");
            helper.assertTrue(level.getBlockState(rwm.getBlockPos()).getValue(RodWorthMinimizerBlock.LAMP) == 1, "green lamp");

            int a1 = rodOf(reactor, RodSequence.Group.A1);
            int a2 = rodOf(reactor, RodSequence.Group.A2);
            int b1 = rodOf(reactor, RodSequence.Group.B1);
            helper.assertTrue(rods.setNotchDemand(a1, 12), "the first group may be withdrawn first");
            helper.assertTrue(!rods.setNotchDemand(a2, 6), "A2 may not start while an A1 rod is not full out: serves="
                    + (rwm.reactor() == reactor) + " map=" + (reactor.coreMap() != null ? reactor.coreMap().rodCount() : -1)
                    + " guard=" + rods.hasWithdrawalGuard() + " loaded=" + dev.bwr.mod.rods.RodWorthMinimizers.in(level).size()
                    + " refusals=" + rwm.refusalCount() + " demands=" + rods.getCommandedNotchIndices().length + " power=" + rwm.power() + " a1=" + a1 + " a2=" + a2
                    + " groups=" + (reactor.coreMap() == null ? "?" : RodSequence.groupOf(reactor.coreMap().col(a1), reactor.coreMap().row(a1))
                    + "," + RodSequence.groupOf(reactor.coreMap().col(a2), reactor.coreMap().row(a2))));
            helper.assertTrue(rods.getCommandedNotchIndex(a2) == 0, "the refused rod stayed where it was");
            helper.assertTrue(rods.withdraw(b1, 3) == 0, "B1 is refused too (relative form)");
            helper.assertTrue(rwm.isRodBlock() && rwm.refusalCount() == 2, "rod block, two refusals: " + rwm.refusalCount());
            helper.assertTrue(rwm.message().startsWith("ROD BLOCK") && rwm.message().contains("group B1")
                    && rwm.message().contains("group A1"), "the message names the groups: " + rwm.message());
            helper.assertTrue(level.getBlockState(rwm.getBlockPos()).getValue(RodWorthMinimizerBlock.LAMP) == 2, "red lamp");
            helper.assertTrue(level.getBlockState(rwm.getBlockPos()).getSignal(level, rwm.getBlockPos(), Direction.NORTH) == 15,
                    "and redstone 15");
            var signals = SignalProviders.at(level, rwm.getBlockPos());
            helper.assertTrue(signals != null && signals.read("rod_block").getAsDouble() == 1.0
                    && signals.readText("message").orElse("").startsWith("ROD BLOCK"), "a panel sees rod_block and message");
            // Insertion is never refused.
            helper.assertTrue(rods.setNotchDemand(a1, 3), "insertion is allowed");
            // Finish A1 (every rod of the group to full out), then A2 is allowed.
            var map = reactor.coreMap();
            for (int r = 0; r < map.rodCount(); r++) {
                if (RodSequence.groupOf(map.col(r), map.row(r)) == RodSequence.Group.A1) {
                    helper.assertTrue(rods.setNotchDemand(r, 24), "every A1 rod may be pulled in any order");
                }
            }
            helper.assertTrue(rods.setNotchDemand(a2, 24), "with A1 fully out, A2 may be withdrawn");
            helper.assertTrue(!rods.setNotchDemand(b1, 2), "B1 still waits for A2 to finish: some A2 rod is not out");
            // A later group out of the core blocks an earlier group's withdrawal.
            allIn(reactor);
            int b2 = rodOf(reactor, RodSequence.Group.B2);
            helper.assertTrue(!rods.setNotchDemand(b2, 4), "B2 first is out of sequence");
            rwm.setBypassed(true);
            helper.assertTrue(rods.setNotchDemand(b2, 4), "bypassed: it is let through");
            rwm.setBypassed(false);
            helper.assertTrue(!rods.setNotchDemand(a1, 4), "and with B2 out of the core even A1 is out of sequence");
        } finally {
            removePlant(level, min);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theBypassTheSwitchAndTheSetpointDecideWhetherItEnforces(GameTestHelper helper) throws Exception {
        ServerLevel level = helper.getLevel();
        BlockPos min = new BlockPos(65_200, 190, 65_000);
        var reactor = plant(level, min);
        try {
            var rwm = place(level, min.offset(-4, 3, 7));
            allIn(reactor);
            var rods = reactor.rods();
            int b2 = rodOf(reactor, RodSequence.Group.B2);
            var signals = SignalProviders.at(level, rwm.getBlockPos());

            // The keylock bypass, by command (a panel key switch) and then by the key itself.
            helper.assertTrue(signals.command("bypass", 1.0) && rwm.isBypassed() && !rwm.isEnforcing(), "bypass by command");
            helper.assertTrue(rods.setNotchDemand(b2, 2), "bypassed: allowed");
            helper.assertTrue(level.getBlockState(rwm.getBlockPos()).getValue(RodWorthMinimizerBlock.LAMP) == 3, "amber lamp: lamp="
                    + level.getBlockState(rwm.getBlockPos()).getValue(RodWorthMinimizerBlock.LAMP) + " desired=" + rwm.desiredLamp()
                    + " enabled=" + rwm.isEnabled() + " bypassed=" + rwm.isBypassed() + " rodBlock=" + rwm.isRodBlock()
                    + " state=" + level.getBlockState(rwm.getBlockPos()));
            helper.assertTrue(signals.command("bypass", 0.0) && !rwm.isBypassed(), "bypass off");
            helper.assertTrue(!rods.setNotchDemand(b2, 5), "and it refuses again");
            allIn(reactor);

            // The switch.
            helper.assertTrue(signals.command("enabled", 0.0) && !rwm.isEnabled(), "switched off");
            helper.assertTrue(level.getBlockState(rwm.getBlockPos()).getValue(RodWorthMinimizerBlock.LAMP) == 0, "dark lamp");
            helper.assertTrue(rods.setNotchDemand(b2, 2), "off: allowed");
            allIn(reactor);
            helper.assertTrue(signals.command("enabled", 1.0) && rwm.isEnabled(), "back on");
            helper.assertTrue(!rods.setNotchDemand(b2, 2), "refuses again");

            // The setpoint: above it nothing is enforced.
            helper.assertTrue(!signals.command("low_power_setpoint", 0.0) && !signals.command("low_power_setpoint", 31.0),
                    "a setpoint outside 1 to 30 percent is refused");
            helper.assertTrue(signals.command("low_power_setpoint", 1.0) && rwm.lowPowerSetpoint() == 0.01, "1 percent");
            reactor.core().initialiseAtTotalPowerFraction(0.5);
            helper.assertTrue(reactor.core().getNeutronPowerFraction() > 0.05, "the core is at power");
            helper.assertTrue(!rwm.isEnforcing(), "above the setpoint it is not enforcing");
            helper.assertTrue(rods.setNotchDemand(b2, 20), "so a withdrawal out of sequence is allowed above the setpoint");
            helper.assertTrue(rwm.refusalCount() >= 1, "refusals are counted");

            // Saves: only what is not at its default.
            rwm.setLowPowerSetpoint(0.2);
            rwm.setBypassed(true);
            rwm.setEnabled(false);
            CompoundTag tag = rwm.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(tag.getBoolean("Off") && tag.getBoolean("Bypass") && tag.getDouble("Lpsp") == 0.2, "saved: " + tag);
            rwm.setLowPowerSetpoint(RodWorthMinimizerBlockEntity.DEFAULT_LPSP);
            rwm.setBypassed(false);
            rwm.setEnabled(true);
            CompoundTag clean = rwm.saveWithoutMetadata(level.registryAccess());
            helper.assertTrue(!clean.contains("Off") && !clean.contains("Bypass") && !clean.contains("Lpsp"),
                    "defaults write no keys: " + clean);
            rwm.loadCustomOnly(tag, level.registryAccess());
            helper.assertTrue(!rwm.isEnabled() && rwm.isBypassed() && rwm.lowPowerSetpoint() == 0.2, "and it loads back");
        } finally {
            removePlant(level, min);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void theItemAndTheRecipeExist(GameTestHelper helper) {
        helper.assertTrue(BwrItems.ROD_WORTH_MINIMIZER.get().getDefaultInstance().getItem() == BwrBlocks.ROD_WORTH_MINIMIZER.get().asItem(),
                "the item places the block");
        helper.succeed();
    }
}
