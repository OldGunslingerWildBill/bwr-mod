package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelMachines;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.EditorModel;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.EditorPayloads;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.networking.NetworkingOps;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.panel.wiring.WiringOps;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The annunciator panel editor, server side: a machine joins a panel's list by Networking Wrench click, never twice, saved only when the
 * list is not empty; a removed machine shows as gone; a bind from the editor equals the normal bind; the editor works at the networking
 * range for annunciator windows only, and refuses what the binding screen refuses. No client types are used here except the pure
 * {@link EditorModel}.
 */
@GameTestHolder("bwreditor")
@PrefixGameTestTemplate(false)
public final class PanelEditorTests {
    private PanelEditorTests() {
    }

    private static final String KEY = "bwr_panel";

    private static PanelComponent window(NetStage s, PanelBlockEntity block, int x, int y) {
        return s.place(block.getBlockPos(), x, y, ComponentTypes.ANNUNCIATOR, Footprint.of(8, 6));
    }

    private static boolean hasMachinesKey(NetStage s, PanelBlockEntity block) {
        CompoundTag tag = block.saveWithoutMetadata(s.level.registryAccess());
        return tag.contains(KEY) && tag.getCompound(KEY).contains(PanelMachines.KEY);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 400)
    public static void aMachineJoinsTheListOnceAndTheListSavesOnlyWhenItHasOne(GameTestHelper helper) {
        NetStage.run(helper, 500, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            window(s, block, 0, 0);
            BlockPos a = s.devices;
            s.msiv(a);
            s.check(!hasMachinesKey(s, block), "a panel with no list saves no list key");
            s.wrench(a);
            s.then(1, () -> {
                s.standAtPanels();
                s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OK, "the machine was added");
                s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.ALREADY, "the same machine is not added twice");
                s.check(block.machineList().machines().equals(List.of(a)), "one entry: " + block.machineList().machines());
                s.check(hasMachinesKey(s, block), "a list that is not empty is saved");
                var registries = s.level.registryAccess();
                PanelBlockEntity copy = new PanelBlockEntity(block.getBlockPos(), block.getBlockState());
                copy.loadWithComponents(block.saveWithoutMetadata(registries), registries);
                s.check(copy.machineList().machines().equals(List.of(a)), "the list survives a save and load");
                s.check(copy.savePanel(false).equals(block.savePanel(false)), "save is a fixed point of load");
                PanelBlockEntity client = new PanelBlockEntity(block.getBlockPos(), block.getBlockState());
                client.applyNetworkState(block.savePanel(true));
                s.check(client.machineList().machines().equals(List.of(a)), "the list is sent to the client");
                // nothing was wired by listing
                s.check(window(s, block, 8, 6).source(0) instanceof PlantSource == false, "listing a machine wires nothing");
                s.check(PanelEditorOps.removeMachine(s.player, block.getBlockPos(), a) == PanelEditorOps.Result.OK, "removed");
                s.check(block.machineList().isEmpty() && !hasMachinesKey(s, block), "an empty list saves no key");
                s.check(PanelEditorOps.removeMachine(s.player, block.getBlockPos(), a) == PanelEditorOps.Result.NOT_LISTED, "removing again says not listed");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 400)
    public static void clicksMeanOneThingEach(GameTestHelper helper) {
        NetStage.run(helper, 501, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent w = s.place(block.getBlockPos(), 13, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(3, 6));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 0, 0);
            s.msiv(s.devices);
            s.then(1, () -> {
                s.standAtPanels();
                var windowClaim = block.claimAt(w.x() + 1, w.y() + 1);
                var gaugeClaim = block.claimAt(gauge.x() + 1, gauge.y() + 1);
                var bare = block.claimAt(15, 15);
                s.check(windowClaim != null && gaugeClaim != null && bare == null, "the cells are where the parts are");
                s.wrench(null);
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.OPEN, "Networking Wrench, nothing selected: a window opens the editor");
                s.check(PanelEditorOps.gesture(s.level, s.player, block, bare) == PanelEditorOps.Gesture.OPEN, "and a bare spot of the panel too");
                s.check(PanelEditorOps.gesture(s.level, s.player, block, gaugeClaim) == PanelEditorOps.Gesture.NONE, "another part keeps its own screen");
                s.wrench(s.devices);
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.ADD, "a machine selected: the click adds it to the list");
                s.check(PanelEditorOps.gesture(s.level, s.player, block, gaugeClaim) == PanelEditorOps.Gesture.NONE, "a machine selected: another part still binds as before");
                s.player.setShiftKeyDown(true);
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.NONE, "a sneak-click is never the editor's (it selects the panel)");
                s.player.setShiftKeyDown(false);
                // a panel selected for a control module: the click opens the editor, it does not link
                s.wrench(block.getBlockPos());
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.OPEN, "a panel selected: a window opens the editor");
                s.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.OPEN, "the Panel Wrench opens the editor");
                s.check(PanelEditorOps.gesture(s.level, s.player, block, gaugeClaim) == PanelEditorOps.Gesture.NONE, "and leaves other parts to their config screen");
                s.linker(s.devices);
                s.check(PanelEditorOps.gesture(s.level, s.player, block, windowClaim) == PanelEditorOps.Gesture.NONE, "the old Panel Linker is untouched");
                // a panel selected on the wrench: a part that is not a module opens the binding screen (no machine selected), it is not a failed link
                s.wrench(block.getBlockPos());
                s.check(WiringOps.screenFor(s.player, block.getBlockPos(), gauge.id()).status() == PanelPayloads.LINK_NONE,
                        "with a panel selected the binding screen of a part says no machine is selected");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 400)
    public static void aRemovedMachineShowsGoneAndTheNetworkingScreenListsThePanel(GameTestHelper helper) {
        NetStage.run(helper, 502, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            window(s, block, 0, 0);
            BlockPos a = s.devices;
            BlockPos b = s.devices.west(6);
            s.msiv(a);
            s.msiv(b);
            s.then(1, () -> {
                s.standAtPanels();
                s.wrench(a);
                s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OK, "A added");
                s.wrench(b);
                s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OK, "B added");
                s.wrench(a);
                s.standBy(a);
                var screen = NetworkingOps.screenFor(s.player, a);
                s.check(screen != null && screen.panels().equals(List.of(block.getBlockPos())), "the Networking screen of A lists the panel");
                s.standAtPanels();
                var machines = PanelEditorOps.machines(s.player, block.getBlockPos());
                s.check(machines.size() == 2 && machines.get(0).status() == EditorPayloads.STATUS_OK && !machines.get(0).signals().isEmpty()
                        && machines.get(1).status() == EditorPayloads.STATUS_OK, "both machines list their signals");
                s.removeMsiv(b);
                machines = PanelEditorOps.machines(s.player, block.getBlockPos());
                s.check(machines.size() == 2 && machines.get(1).status() == EditorPayloads.STATUS_MISSING && machines.get(1).signals().isEmpty(),
                        "the machine that is gone stays listed and shows as gone");
                s.check(PanelEditorOps.removeMachine(s.player, block.getBlockPos(), b) == PanelEditorOps.Result.OK
                        && block.machineList().machines().equals(List.of(a)), "the dead entry can be removed");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 400)
    public static void aBindFromTheEditorEqualsTheNormalBind(GameTestHelper helper) {
        NetStage.run(helper, 503, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent normal = window(s, block, 0, 0);
            PanelComponent viaEditor = window(s, block, 8, 6);
            BlockPos a = s.devices;
            s.msiv(a);
            s.then(1, () -> {
                s.standAtPanels();
                // the normal way: the machine is selected on the wrench
                s.wrench(a);
                PanelPayloads.Bind usual = s.plantIn(block, normal, 0, a, "position", 1.0, 0.0);
                s.check(s.outcome(usual).result() == WiringOps.Result.OK, "the normal bind works");
                // the editor's way: the machine is on the list, the Panel Wrench is in hand, nothing is selected
                s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OK, "listed");
                s.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
                PanelPayloads.Bind editor = EditorModel.bind(block.getBlockPos(), viaEditor.id(), a, "position");
                s.check(editor.equals(s.plantIn(block, viaEditor, 0, a, "position", 1.0, 0.0)), "the editor's request is the binding screen's request");
                s.check(s.outcome(editor).result() != WiringOps.Result.OK, "without the editor open the Panel Wrench binds nothing");
                s.check(PanelEditorOps.open(s.player, block.getBlockPos()), "the editor opens");
                s.check(s.outcome(editor).result() == WiringOps.Result.OK, "the bind from the editor works");
                PlantSource first = (PlantSource) normal.source(0);
                PlantSource second = (PlantSource) viaEditor.source(0);
                s.check(first.device().equals(second.device()) && first.key().equals(second.key()) && first.scale() == second.scale()
                        && first.offset() == second.offset(), "the two bindings are the same");
                // a machine that is not on the list is not bindable that way
                BlockPos other = s.devices.west(6);
                s.msiv(other);
                s.check(s.outcome(EditorModel.bind(block.getBlockPos(), viaEditor.id(), other, "position")).result() != WiringOps.Result.OK,
                        "a machine that is not on the list is refused");
                // and only inputs: nothing is commanded from the list
                PanelPayloads.Bind command = s.plantOut(block, viaEditor, 0, a, "open");
                s.check(s.outcome(command).result() != WiringOps.Result.OK, "a command is never made from the list");
            });
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void theEditorWorksAtTheNetworkingRangeForWindowsOnlyAndRefusesFarMachines(GameTestHelper helper) {
        NetStage.run(helper, 504, s -> {
            s.wall(1, 1);
            PanelBlockEntity block = s.be(s.at(0, 0));
            PanelComponent w = s.place(block.getBlockPos(), 13, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(3, 6));
            PanelComponent gauge = s.gauge(block.getBlockPos(), 0, 0);
            BlockPos a = s.devices;
            s.msiv(a);
            BlockPos far = s.origin.offset(-(PanelConfig.linkRange() + 20), -8, 0);
            int cx = far.getX() >> 4;
            int cz = far.getZ() >> 4;
            FixtureChunks.force(s.level, s, cx, cz, true);
            s.level.getChunk(cx, cz);
            s.awaitLoaded(far);
            s.then(0, () -> s.msiv(far));
            s.then(2, () -> {
                try {
                    s.standAtPanels();
                    s.wrench(a);
                    s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OK, "listed");
                    s.wrench(far);
                    s.check(PanelEditorOps.addMachine(s.player, block.getBlockPos()) == PanelEditorOps.Result.OUT_OF_RANGE,
                            "a machine beyond the networking range is not added");
                    // the editor opens at arm's reach, then works from farther away, up to the networking range
                    s.player.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
                    var edit = new CompoundTag();
                    var config = new CompoundTag();
                    config.putString("Line1", "FEED");
                    edit.put("Config", config);
                    s.player.setPos(s.origin.getX() + 0.5, s.origin.getY() - 1.0, s.origin.getZ() - 20.5);
                    s.check(!PanelOps.configure(s.player, block.getBlockPos(), w.id(), edit), "20 blocks away with no editor open: refused (arm's reach)");
                    s.standAtPanels();
                    s.check(PanelEditorOps.open(s.player, block.getBlockPos()), "opened");
                    s.player.setPos(s.origin.getX() + 0.5, s.origin.getY() - 1.0, s.origin.getZ() - 20.5);
                    s.check(PanelOps.configure(s.player, block.getBlockPos(), w.id(), edit), "20 blocks away with the editor open: the edit is accepted");
                    s.check(((dev.bwr.mod.panel.component.AnnunciatorData) w.data()).line1.equals("FEED"), "and the window changed");
                    s.check(!PanelOps.configure(s.player, block.getBlockPos(), gauge.id(), edit), "another part still needs arm's reach");
                    s.check(s.outcome(EditorModel.bind(block.getBlockPos(), w.id(), a, "position")).result() == WiringOps.Result.OK,
                            "a bind of a listed machine works from there too");
                    // a listed machine that has since come to be too far (the list was edited, not the rules): refused like the binding screen
                    block.machineList().add(far);
                    s.check(s.outcome(EditorModel.bind(block.getBlockPos(), w.id(), far, "position")).result() == WiringOps.Result.OUT_OF_RANGE,
                            "a listed machine beyond the range is refused");
                    s.player.setPos(s.origin.getX() + 0.5, s.origin.getY() - 1.0, s.origin.getZ() - (PanelConfig.linkRange() + 10));
                    s.check(!PanelOps.configure(s.player, block.getBlockPos(), w.id(), edit), "beyond the networking range: refused");
                    s.standAtPanels();
                    PanelEditorOps.close(s.player);
                    s.player.setPos(s.origin.getX() + 0.5, s.origin.getY() - 1.0, s.origin.getZ() - 20.5);
                    s.check(!PanelOps.configure(s.player, block.getBlockPos(), w.id(), edit), "after Esc the range is arm's reach again");
                } finally {
                    FixtureChunks.force(s.level, s, cx, cz, false);
                }
            });
        });
    }
}
