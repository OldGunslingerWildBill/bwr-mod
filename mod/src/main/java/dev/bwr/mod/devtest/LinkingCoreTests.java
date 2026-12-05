package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.BwrTools;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.MachineNames;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.networking.NetworkingNet;
import dev.bwr.mod.panel.networking.NetworkingPayloads;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The linking fix round, server side: no duplicate commands, removal by what a command is, unlink from the Networking
 * screen's range, "Use machine name" with the Panel Wrench, Configure with any wiring tool.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class LinkingCoreTests {
    private LinkingCoreTests() {
    }

    static final int ORIGIN = 93_900;

    private static PanelPayloads.Bind remove(PanelBlockEntity block, PanelComponent c, BlockPosHolder d) {
        return new PanelPayloads.Bind(block.getBlockPos(), c.id(), true, 0, WiringOps.BindKind.REMOVE_SINK.ordinal(),
                d.pos(), "open", BlockPos.ZERO, 0, 0, 1.0, 0, 0.0);
    }

    private record BlockPosHolder(BlockPos pos) {
    }

    /** A pushbutton bound twice to the same rod command moves the rod one notch, not two. */
    @GameTest(template = "empty", batch = "fcd", timeoutTicks = 600)
    public static void aPushbuttonBoundTwiceMovesTheRodOneNotch(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos min = FcdTestSupport.slot(ORIGIN, 0);
        FcdTestSupport.hold(level, min, 9, 9, true);
        h.runAfterDelay(2, () -> {
            try {
                ReactorControllerBlockEntity reactor = FcdTestSupport.formed(h, min, 9, 9);
                BlockPos panelAt = FcdTestSupport.wallOrigin(min);
                FcdTestSupport.clearWall(level, min);
                level.setBlock(panelAt, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                        .setValue(PanelBlock.FACING, Direction.NORTH), 3);
                PanelComponent button = PanelOps.placeDirect(level, panelAt, 1, 1, ComponentTypes.PUSHBUTTON, Footprint.of(6, 6));
                h.assertTrue(button != null, "the pushbutton did not fit");
                FakePlayer player = FakePlayerFactory.get(level, new GameProfile(
                        UUID.nameUUIDFromBytes("linking-core-rod".getBytes(StandardCharsets.UTF_8)), "linking-core"));
                player.setGameMode(GameType.SURVIVAL);
                player.getInventory().clearContent();
                player.setPos(panelAt.getX() + 0.5, panelAt.getY() - 1.0, panelAt.getZ() - 1.5);
                ItemStack linker = new ItemStack(BwrItems.PANEL_LINKER.get());
                linker.set(dev.bwr.mod.fuel.BwrDataComponents.LINKED_DEVICE.get(),
                        net.minecraft.core.GlobalPos.of(level.dimension(), reactor.getBlockPos()));
                player.setItemInHand(InteractionHand.MAIN_HAND, linker);
                var bind = new PanelPayloads.Bind(panelAt, button.id(), true, 0, WiringOps.BindKind.PLANT.ordinal(),
                        reactor.getBlockPos(), "selected_rod_withdraw", BlockPos.ZERO, 0, 0, 1.0);
                h.assertTrue(WiringOps.bind(player, bind) == WiringOps.Result.OK, "first bind refused");
                h.assertTrue(WiringOps.bind(player, bind) == WiringOps.Result.OK, "second identical bind refused");
                h.assertTrue(button.sinks(0).size() == 1, "two identical binds left " + button.sinks(0).size() + " commands");
                SignalProvider rp = SignalProviders.of(reactor);
                h.assertTrue(rp != null && rp.command("select_rod", 3), "select_rod failed");
                int before = reactor.rods().getCommandedNotchIndex(2);
                PanelBlockEntity panel = (PanelBlockEntity) level.getBlockEntity(panelAt);
                var context = new dev.bwr.mod.panel.component.ComponentType.OperateContext(level, null, panel, button);
                button.type().operate(context, OperateAction.PRESS, 1.0);
                button.type().operate(context, OperateAction.RELEASE, 0.0);
                int after = reactor.rods().getCommandedNotchIndex(2);
                h.assertTrue(after == before + 1, "one press moved the rod " + (after - before) + " notches");
            } finally {
                FcdTestSupport.clearWall(level, min);
                FcdTestSupport.release(level, min, 9, 9);
            }
            h.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void rebindingTheSameCommandReplacesItAndRemovalWorksByContents(GameTestHelper helper) {
        NetStage.run(helper, 12, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent button = s.control(block.getBlockPos(), 1, 1);
            BlockPos a = s.devices;
            BlockPos b = s.devices.west(6);
            s.msiv(a);
            s.msiv(b);
            s.wrench(a);
            s.wire(s.plantOut(block, button, 0, a, "open"));
            s.wire(s.plantOut(block, button, 0, a, "open"));
            s.check(button.sinks(0).size() == 1, "the same command twice is one command, got " + button.sinks(0).size());
            // Same device and key, new value: replaces in place.
            s.wire(new PanelPayloads.Bind(block.getBlockPos(), button.id(), true, 0, WiringOps.BindKind.PLANT.ordinal(), a,
                    "open", BlockPos.ZERO, 0, 0, 2.0));
            s.check(button.sinks(0).size() == 1 && ((PlantSink) button.sinks(0).get(0)).scale() == 2.0,
                    "a changed value replaces the command");
            s.wrench(b);
            s.wire(s.plantOut(block, button, 0, b, "open"));
            s.check(button.sinks(0).size() == 2, "another machine is another command");

            // Remove by contents: a stale request for a command that is gone must not remove the one that moved up.
            s.wire(remove(block, button, new BlockPosHolder(a)));
            s.check(button.sinks(0).size() == 1 && ((PlantSink) button.sinks(0).get(0)).device().equals(b),
                    "removing machine A's command left B's");
            s.wire(remove(block, button, new BlockPosHolder(a)));
            s.check(button.sinks(0).size() == 1 && ((PlantSink) button.sinks(0).get(0)).device().equals(b),
                    "a second, stale remove of A removed nothing else");
            s.check(s.outcome(remove(block, button, new BlockPosHolder(a))).result() == WiringOps.Result.LINK_CHANGED,
                    "and it says the link changed");
            s.wire(remove(block, button, new BlockPosHolder(b)));
            s.check(button.sinks(0).isEmpty(), "removing B's command empties the output");
            s.removeMsiv(a);
            s.removeMsiv(b);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void unlinkWorksFromTheNetworkingScreenRangeButNotBeyondIt(GameTestHelper helper) {
        NetStage.run(helper, 13, s -> {
            s.wall(2, 1);
            PanelBlockEntity other = s.be(s.at(1, 0));
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 1, 1);
            PanelComponent button = s.control(other.getBlockPos(), 1, 1);
            var valve = s.msiv(s.devices);
            s.wrench(s.devices);
            s.wire(s.plantIn(block, gauge, 0, s.devices, "position", 1, 0));
            s.wire(s.plantOut(other, button, 0, s.devices, "open"));
            s.standBy(s.devices);
            s.check(!PanelOps.inReach(s.player, block.getBlockPos()) && !PanelOps.inReach(s.player, other.getBlockPos()), "fixture: the panels are out of arm's reach");
            s.wire(new PanelPayloads.Bind(block.getBlockPos(), gauge.id(), false, 0, WiringOps.BindKind.NONE.ordinal(),
                    BlockPos.ZERO, "", BlockPos.ZERO, 0, 0, 1.0));
            s.check(!(gauge.source(0) instanceof PlantSource), "the input was unlinked from across the room");
            s.wire(remove(other, button, new BlockPosHolder(s.devices)));
            s.check(button.sinks(0).isEmpty(), "the command was unlinked from across the room");
            // Binding is still arm's reach only.
            s.wire(s.plantOut(other, button, 0, s.devices, "open"));
            s.check(button.sinks(0).isEmpty(), "a new link still needs reach");
            // A player past the range cannot unlink.
            s.standAtPanels();
            s.wire(s.plantOut(other, button, 0, s.devices, "open"));
            s.check(button.sinks(0).size() == 1, "fixture: relinked at the panel");
            s.player.setPos(s.origin.getX() + 500, s.origin.getY(), s.origin.getZ());
            s.wire(remove(other, button, new BlockPosHolder(s.devices)));
            s.check(button.sinks(0).size() == 1, "a player 500 blocks away cannot unlink");
            s.standAtPanels();
            s.removeMsiv(s.devices);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void useMachineNameAcceptsThePanelWrench(GameTestHelper helper) {
        NetStage.run(helper, 14, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 1, 1);
            var valve = s.msiv(s.devices);
            MachineNames.setName(valve, "RHR-1");
            s.wrench(s.devices);
            s.wire(s.plantIn(block, gauge, 0, s.devices, "position", 100, 0));
            s.standAtPanels();
            s.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            s.wire(NetworkingPayloads.UseMachineName.STREAM_CODEC,
                    new NetworkingPayloads.UseMachineName(block.getBlockPos(), gauge.id()), NetworkingNet::handleUseMachineName);
            s.check(gauge.caption().equals("RHR-1"), "the Panel Wrench names it, got '" + gauge.caption() + "'");
            s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            gauge.setCaption("KEEP");
            s.wire(NetworkingPayloads.UseMachineName.STREAM_CODEC,
                    new NetworkingPayloads.UseMachineName(block.getBlockPos(), gauge.id()), NetworkingNet::handleUseMachineName);
            s.check(gauge.caption().equals("KEEP"), "with no wrench it still refuses");
            s.removeMsiv(s.devices);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void configureAcceptsAFitRangeEditFromTheNetworkingWrench(GameTestHelper helper) {
        NetStage.run(helper, 15, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 1, 1);
            s.meter(s.devices);
            s.wrench(s.devices);
            s.wire(s.plantIn(block, gauge, 0, s.devices, "fe_per_tick_now", 1, 0));
            CompoundTag edit = new CompoundTag();
            edit.putBoolean("FitRange", true);
            s.wrench(s.devices);
            s.check(PanelOps.configure(s.player, block.getBlockPos(), gauge.id(), edit),
                    "a FitRange-only edit from the Networking Wrench is accepted");
            s.linker(s.devices);
            s.check(PanelOps.configure(s.player, block.getBlockPos(), gauge.id(), edit), "and from the Panel Linker");
            s.player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            s.check(!PanelOps.configure(s.player, block.getBlockPos(), gauge.id(), edit), "with no tool it is refused");
            s.check(BwrTools.isBwrTool(new ItemStack(BwrItems.PANEL_LINKER.get())),
                    "the Panel Linker never operates the block it clicks");
            s.level.removeBlock(s.devices, false);
        });
    }
}
