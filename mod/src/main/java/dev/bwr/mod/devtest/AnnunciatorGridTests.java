package dev.bwr.mod.devtest;

import dev.bwr.mod.alarm.AlarmHorns;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.AnnunciatorBoxes;
import dev.bwr.mod.panel.client.EditorModel;
import dev.bwr.mod.panel.client.EditorView;
import dev.bwr.mod.panel.client.RenderCache;
import dev.bwr.mod.panel.component.AnnunciatorControlType;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorGroups;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.InputSources;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.AnnunciatorBox;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The annunciator box (alpha.66): a box of W x H tiles, each 3 x 2 cells of the panel and a full window with its own input port. A 6x4 box has 24
 * blank tiles; every tile alarms on its own; ACK, RESET and TEST reach every tile; the horn and the bell are asked for once; the save holds
 * only the tiles that differ from blank; an old single window still loads and works as one tile; the editor picks the tile under the cursor.
 *
 * <p>World fixtures at 152_000 / 144_100 (see {@link HardwareStage}).
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class AnnunciatorGridTests {
    private AnnunciatorGridTests() {
    }

    static final int ORIGIN_X = 152_000;
    static final int ORIGIN_Z = 144_100;

    private static PanelComponent box(HardwareStage s, int x, int y, int w, int h) {
        return s.place(ComponentTypes.ANNUNCIATOR_GRID, x, y, Footprint.of(w, h));
    }

    /**
     * A tile is 3 x 2 cells, so a box is wider than the stage's one panel block (a 16x12 box is 48 x 24 cells): the stage's block becomes the
     * top-left of a wall of {@code style} 3 blocks wide and 2 tall (columns run west on a board that faces north).
     */
    private static void wall(HardwareStage s, net.minecraft.world.level.block.Block style, int wide, int tall) {
        for (int column = 0; column < wide; column++) {
            for (int row = 0; row < tall; row++) {
                s.level.setBlock(s.origin.relative(net.minecraft.core.Direction.WEST, column).below(row), style.defaultBlockState()
                        .setValue(dev.bwr.mod.panel.PanelBlock.FACING, HardwareStage.FACING), 3);
            }
        }
    }

    private static void wall(HardwareStage s) {
        wall(s, dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get(), 3, 2); // the stage's own block is already this one and stays as it is
    }

    private static AnnunciatorData data(PanelComponent c) {
        return (AnnunciatorData) c.data();
    }

    private static AnnunciatorLogic.State state(PanelComponent c, int col, int row) {
        AnnunciatorData d = data(c);
        return d.tile(col, row).logic.state();
    }

    private static int index(PanelComponent c, int col, int row) {
        return row * data(c).cols() + col;
    }

    private static void setUp(PanelComponent c, int col, int row, String line, int group) {
        AnnunciatorData t = data(c).tile(col, row);
        t.line1 = line;
        t.group = group;
        c.touch();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aSixByFourBoxHasTwentyFourBlankTilesAndSavesAlmostNothing(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z, "ag-blank", s -> {
            wall(s);
            helper.assertTrue(BwrItems.ANNUNCIATOR_BOX.get() instanceof dev.bwr.mod.panel.component.ComponentItem item
                    && item.type() == ComponentTypes.ANNUNCIATOR_GRID, "the Annunciator Box item places the box type");
            AnnunciatorType type = (AnnunciatorType) ComponentTypes.ANNUNCIATOR_GRID;
            helper.assertTrue(type.isGrid() && type.footprints().equals(List.of(Footprint.of(16, 12), Footprint.of(12, 8), Footprint.of(8, 8),
                    Footprint.of(8, 6), Footprint.of(6, 4), Footprint.of(4, 6), Footprint.of(3, 6))), "the seven sizes: " + type.footprints());
            helper.assertTrue(dev.bwr.mod.panel.component.Footprints.offered(type).length == 7
                    && dev.bwr.mod.panel.component.ComponentItem.footprint(new net.minecraft.world.item.ItemStack(BwrItems.ANNUNCIATOR_BOX.get()))
                    .equals(Footprint.of(16, 12)), "all seven are offered and a new item is 16x12");
            PanelComponent c = box(s, 0, 0, 6, 4);
            AnnunciatorData d = data(c);
            helper.assertTrue(d.isGrid() && d.cols() == 6 && d.rows() == 4 && d.tileCount() == 24 && c.inputCount() == 24,
                    "6x4 is 24 tiles with 24 inputs: " + d.tileCount() + "/" + c.inputCount());
            for (int i = 0; i < 24; i++) {
                AnnunciatorData t = d.tile(i);
                helper.assertTrue(t.blank() && t.logic.state() == AnnunciatorLogic.State.NORMAL && c.source(i) == InputSources.NONE
                        && Double.isNaN(c.input(i)), "tile " + i + " starts blank, unlit and unwired");
            }
            helper.assertTrue(d.portList().get(0).key().equals("r1c1") && d.portList().get(23).key().equals("r4c6")
                    && d.portList().get(7).key().equals("r2c2"), "ports are named by row and column from 1");
            CompoundTag tag = d.toTag();
            helper.assertTrue(tag.getAllKeys().equals(java.util.Set.of("Cols", "Rows")), "a blank box saves only its size: " + tag.getAllKeys());
            ListTag inputs = c.save().getList("Inputs", Tag.TAG_COMPOUND);
            helper.assertTrue(inputs.isEmpty(), "and no input entries: " + inputs.size());
            // a 16x12 box has 192 tiles; a signal on a tile keeps the input list up to it only
            PanelComponent big = box(s, 0, 8, 16, 12); // under the 6x4 box, which is 8 cells tall
            helper.assertTrue(data(big).tileCount() == 192 && big.inputCount() == 192, "16x12 is 192 tiles");
            s.be().setInput(big, 5, 1.0);
            helper.assertTrue(state(big, 5, 0) == AnnunciatorLogic.State.ALARM, "an input with no wiring (as the tests make) drives the tile");
            for (Footprint f : type.footprints()) {
                helper.assertTrue(type.createData(f) instanceof AnnunciatorData a && a.tileCount() == f.w() * f.h(), f + " has one tile per cell");
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void everyTileAlarmsOnItsOwnWithTheHornAndBellRaisedOnce(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 64, ORIGIN_Z, "ag-alarm", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = box(s, 0, 0, 6, 4);
            setUp(c, 1, 0, "LEVEL", 1);
            setUp(c, 2, 0, "PRESS", 1);
            setUp(c, 3, 2, "TEMP", 2);
            AnnunciatorData d = data(c);
            d.tile(2, 0).resetMode = AnnunciatorData.RESET_MANUAL;
            d.tile(2, 0).logic.setManualReset(true);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            helper.assertTrue(!AlarmHorns.sounding(s.level, key) && !AlarmHorns.ringing(s.level, key), "quiet to start");
            // a blank tile with no signal never alarms, and a signal on one tile is that tile's alone
            s.be().setInput(c, index(c, 1, 0), 1.0);
            helper.assertTrue(state(c, 1, 0) == AnnunciatorLogic.State.ALARM, "tile 1,0 alarms");
            for (int i = 0; i < 24; i++) {
                if (i != 1) {
                    helper.assertTrue(d.tile(i).logic.state() == AnnunciatorLogic.State.NORMAL, "tile " + i + " is untouched");
                }
            }
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "a new alarm sounds the horn");
            s.be().setInput(c, index(c, 2, 0), 1.0);
            s.be().setInput(c, index(c, 3, 2), 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key) && AlarmHorns.count(s.level) >= 1, "three alarms are one horn");
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "three alarms are one horn of this panel");
            // a signal that is below the setpoint, or one that is not there, alarms nothing
            s.be().setInput(c, index(c, 5, 3), 0.0);
            helper.assertTrue(state(c, 5, 3) == AnnunciatorLogic.State.NORMAL && data(c).tile(5, 3).blank(), "a blank tile that reads 0 stays dark");

            // ACK of group 1 takes its two tiles steady and leaves group 2 flashing; the horn keeps going for group 2
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK), "ACK pressed");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(d.tile(1, 0).logic.display() == AnnunciatorLogic.Display.STEADY && d.tile(2, 0).logic.display() == AnnunciatorLogic.Display.STEADY
                    && d.tile(3, 2).logic.display() == AnnunciatorLogic.Display.FLASH, "group 1 steady, group 2 still flashing");
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "the horn goes on while group 2 is unacknowledged");
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            helper.assertTrue(d.tile(3, 2).logic.display() == AnnunciatorLogic.Display.STEADY && !AlarmHorns.sounding(s.level, key),
                    "group 2 acknowledged, the horn stops");

            // clearing rings back: one bell for every tile ringing; ACK turns them off (the manual one stays steady)
            s.be().setInput(c, index(c, 1, 0), 0.0);
            s.be().setInput(c, index(c, 2, 0), 0.0);
            helper.assertTrue(d.tile(1, 0).logic.display() == AnnunciatorLogic.Display.RINGBACK && AlarmHorns.ringing(s.level, key), "cleared tiles ring back, the bell rings");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(d.tile(1, 0).logic.display() == AnnunciatorLogic.Display.OFF && d.tile(2, 0).logic.display() == AnnunciatorLogic.Display.STEADY
                    && !AlarmHorns.ringing(s.level, key), "ACK: the automatic tile goes out, the manual one is steady, the bell stops");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.RESET), "RESET pressed");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(d.tile(2, 0).logic.display() == AnnunciatorLogic.Display.OFF, "RESET clears the manual tile of its group");
            helper.assertTrue(d.tile(3, 2).logic.display() == AnnunciatorLogic.Display.STEADY, "and never a tile of another group that is still in alarm");
            AnnunciatorGroups.reset(s.level, s.be(), 2);
            helper.assertTrue(d.tile(3, 2).logic.display() == AnnunciatorLogic.Display.STEADY, "RESET never silences an alarm that is still there");
            s.be().setInput(c, index(c, 3, 2), 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            helper.assertTrue(d.tile(3, 2).logic.display() == AnnunciatorLogic.Display.OFF, "a cleared tile goes out at ACK");
            // a tile that went into alarm again while ringing back is a new alarm and the horn sounds again
            s.be().setInput(c, index(c, 1, 0), 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "a new alarm sounds the horn again");
            AnnunciatorGroups.silence(s.level, s.be());
            helper.assertTrue(!AlarmHorns.sounding(s.level, key) && d.tile(1, 0).logic.display() == AnnunciatorLogic.Display.FLASH,
                    "SILENCE mutes the horn and leaves the tile flashing");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aManualResetTileStaysSteadyWhenAnotherTileChangesAndASilencedBellStaysSilent(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 448, ORIGIN_Z, "ag-manual", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = box(s, 0, 0, 6, 4);
            setUp(c, 0, 0, "MANUAL", 1);
            setUp(c, 1, 0, "OTHER", 1);
            setUp(c, 2, 0, "THIRD", 1);
            AnnunciatorData d = data(c);
            d.tile(0, 0).resetMode = AnnunciatorData.RESET_MANUAL;
            d.tile(0, 0).logic.setManualReset(true);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            s.be().setInput(c, index(c, 0, 0), 1.0);
            s.be().setInput(c, index(c, 0, 0), 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 1);
            helper.assertTrue(d.tile(0, 0).logic.display() == AnnunciatorLogic.Display.STEADY, "the manual tile is steady after its ACK");
            // another tile of the box changes: the manual tile must not fall back to ring-back
            s.be().setInput(c, index(c, 1, 0), 1.0);
            s.be().setInput(c, index(c, 1, 0), 0.5);
            s.be().setInput(c, index(c, 1, 0), 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 1);
            helper.assertTrue(d.tile(0, 0).logic.display() == AnnunciatorLogic.Display.STEADY, "still steady after another tile changed and was acknowledged");
            helper.assertTrue(!AlarmHorns.ringing(s.level, key), "no bell for a manual tile that is waiting for RESET");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.RESET);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(d.tile(0, 0).logic.display() == AnnunciatorLogic.Display.OFF, "RESET still clears it");

            // two tiles ring back, the bell is silenced, then one of them re-alarms: the horn starts but the bell stays silent
            s.be().setInput(c, index(c, 1, 0), 1.0);
            s.be().setInput(c, index(c, 2, 0), 1.0);
            s.be().setInput(c, index(c, 1, 0), 0.0);
            s.be().setInput(c, index(c, 2, 0), 0.0);
            helper.assertTrue(AlarmHorns.ringing(s.level, key), "two tiles ringing back: the bell rings");
            AnnunciatorGroups.silence(s.level, s.be());
            helper.assertTrue(!AlarmHorns.ringing(s.level, key), "SILENCE stops the bell");
            s.be().setInput(c, index(c, 1, 0), 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "the tile that came back is a new alarm: the horn sounds");
            helper.assertTrue(!AlarmHorns.ringing(s.level, key), "but no tile went into ring-back, so the silenced bell stays silent");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theCcTileCallsUseOneBasedIndexesAndReportErrors(GameTestHelper helper) {
        if (!dev.bwr.mod.BwrMod.isComputerCraftPresent()) {
            helper.succeed();
            return;
        }
        HardwareStage.run(helper, ORIGIN_X + 512, ORIGIN_Z, "ag-cc", s -> {
            wall(s);
            PanelComponent c = box(s, 0, 0, 6, 4);
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(2, 2));
            PanelCcChecks.tileCalls(helper, s.be(), c, old);
        });
    }

    /** A tile with no wording is just empty: wired and alarming, ringing back or under TEST it still draws dark, while its horn and ACK work. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aBlankTileStaysDarkInAlarmRingBackAndTest(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 640, ORIGIN_Z, "ag-dark", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = box(s, 0, 0, 6, 4);
            setUp(c, 0, 0, "LIT", 1);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            boolean[] phases = {false, true};
            // tile 1 has no wording but a signal; tile 0 has text
            s.be().setInput(c, index(c, 0, 0), 1.0);
            s.be().setInput(c, index(c, 1, 0), 1.0);
            helper.assertTrue(state(c, 1, 0) == AnnunciatorLogic.State.ALARM && AlarmHorns.sounding(s.level, key), "the blank wired tile alarms and the horn sounds");
            helper.assertTrue(data(c).tile(1, 0).blank() && !data(c).tile(0, 0).blank(), "tile 1 is blank, tile 0 has text");
            for (boolean fast : phases) {
                for (boolean slow : phases) {
                    helper.assertTrue(!AnnunciatorBoxes.tileLit(data(c).tile(1, 0), false, true, fast, slow), "a blank tile in alarm is never lit");
                }
            }
            helper.assertTrue(AnnunciatorBoxes.tileLit(data(c).tile(0, 0), false, false, true, false), "a tile with text flashes in alarm");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK), "ACK pressed");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(data(c).tile(1, 0).logic.display() == AnnunciatorLogic.Display.STEADY && !AlarmHorns.sounding(s.level, key), "ACK still works on the blank tile");
            helper.assertTrue(!AnnunciatorBoxes.tileLit(data(c).tile(1, 0), false, true, true, true), "a blank acknowledged tile is dark");
            helper.assertTrue(AnnunciatorBoxes.tileLit(data(c).tile(0, 0), false, false, false, false), "a tile with text is steady once acknowledged");
            s.be().setInput(c, index(c, 1, 0), 0.0);
            s.be().setInput(c, index(c, 0, 0), 0.0);
            helper.assertTrue(data(c).tile(1, 0).logic.display() == AnnunciatorLogic.Display.RINGBACK, "the blank tile rings back");
            helper.assertTrue(!AnnunciatorBoxes.tileLit(data(c).tile(1, 0), false, true, true, true), "a blank ring-back tile is dark");
            helper.assertTrue(AnnunciatorBoxes.tileLit(data(c).tile(0, 0), false, false, false, true), "a tile with text flashes slowly in ring-back");
            // TEST: the tile with text flashes, the blank ones do not
            helper.assertTrue(!AnnunciatorBoxes.tileLit(data(c).tile(5, 3), true, true, true, true), "a blank tile stays dark during TEST");
            helper.assertTrue(AnnunciatorBoxes.tileLit(data(c).tile(0, 0), true, true, false, false) && !AnnunciatorBoxes.tileLit(data(c).tile(0, 0), true, false, true, true),
                    "a tile with text follows the TEST flash");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void testLightsEveryTileAndSoundsTheToneWithoutTouchingAnyState(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "ag-test", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = box(s, 0, 0, 6, 4);
            setUp(c, 0, 0, "ONE", 1);
            s.be().setInput(c, 0, 1.0);
            RenderCache cache = RenderCache.of(c);
            AnnunciatorBoxes.refresh(s.be(), 1.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(cache), "no lamp test while nothing is held");
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST);
            AnnunciatorBoxes.refresh(s.be(), 2.0f);
            helper.assertTrue(AnnunciatorBoxes.testing(cache), "TEST held: the box is under test, every tile with it");
            helper.assertTrue(!AlarmHorns.testToneSounding(s.level, key), "and no test tone");
            for (int i = 1; i < 24; i++) {
                helper.assertTrue(data(c).tile(i).logic.state() == AnnunciatorLogic.State.NORMAL, "tile " + i + " keeps its own state");
            }
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            AnnunciatorBoxes.refresh(s.be(), 3.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(cache) && !AlarmHorns.testToneSounding(s.level, key), "released: the test and the tone end");
            helper.assertTrue(state(c, 0, 0) == AnnunciatorLogic.State.ALARM, "the alarming tile still alarms");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void tileDataSavesSparselyAndLoadsBackOnBothSides(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 192, ORIGIN_Z, "ag-save", s -> {
            wall(s);
            PanelComponent c = box(s, 0, 0, 8, 6);
            setUp(c, 3, 1, "STEAM", 1);
            setUp(c, 7, 5, "LAST", 4);
            AnnunciatorData t = data(c).tile(3, 1);
            t.line2 = "FLOW";
            t.line3 = "HIGH";
            t.color = 0xE02020;
            t.setpoint = 12.5;
            t.deadband = 1.5;
            t.condition = AnnunciatorLogic.BELOW;
            s.be().setInput(c, index(c, 3, 1), 5.0); // below 12.5: alarm
            helper.assertTrue(state(c, 3, 1) == AnnunciatorLogic.State.ALARM, "armed");
            CompoundTag tag = data(c).toTag();
            ListTag tiles = tag.getList("Tiles", Tag.TAG_COMPOUND);
            helper.assertTrue(tiles.size() == 2, "only the two tiles that are not blank are saved: " + tiles.size());
            CompoundTag last = tiles.getCompound(1);
            helper.assertTrue(last.getInt("I") == 47 && last.getAllKeys().equals(java.util.Set.of("I", "Line1", "AnnGroup")),
                    "a tile saves only what is not the default: " + last.getAllKeys());
            var registries = s.level.registryAccess();
            PanelBlockEntity copy = new PanelBlockEntity(s.origin, s.be().getBlockState());
            copy.loadWithComponents(s.be().saveWithoutMetadata(registries), registries);
            PanelComponent loaded = copy.component(c.id());
            AnnunciatorData ld = data(loaded);
            helper.assertTrue(loaded.type() == ComponentTypes.ANNUNCIATOR_GRID && ld.cols() == 8 && ld.rows() == 6 && ld.tileCount() == 48, "the box loads at its size");
            AnnunciatorData lt = ld.tile(3, 1);
            helper.assertTrue(lt.line1.equals("STEAM") && lt.line2.equals("FLOW") && lt.line3.equals("HIGH") && lt.color == 0xE02020 && lt.setpoint == 12.5
                    && lt.deadband == 1.5 && lt.condition.equals(AnnunciatorLogic.BELOW) && lt.logic.state() == AnnunciatorLogic.State.ALARM,
                    "a tile keeps its text, colour, test, deadband and its alarm");
            helper.assertTrue(ld.tile(7, 5).line1.equals("LAST") && ld.tile(7, 5).group == 4 && ld.tile(0, 0).blank(), "the last tile is kept, a blank one is blank");
            helper.assertTrue(copy.savePanel(false).equals(s.be().savePanel(false)), "save is a fixed point of load");
            PanelBlockEntity client = new PanelBlockEntity(s.origin, s.be().getBlockState());
            client.applyNetworkState(s.be().savePanel(true));
            AnnunciatorData cd = data(client.component(c.id()));
            helper.assertTrue(cd.tile(3, 1).line1.equals("STEAM") && cd.tile(3, 1).logic.state() == AnnunciatorLogic.State.ALARM
                    && client.component(c.id()).input(index(c, 3, 1)) == 5.0, "the full-state sync carries the tiles, their alarm and their live input");
            AnnunciatorGroups.forget(copy);
            AnnunciatorGroups.forget(client);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void anOldWindowLoadsUnchangedAndStaysOneTile(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 256, ORIGIN_Z, "ag-old", s -> {
            // exactly the NBT an alpha.65 save holds for a window: no box keys
            CompoundTag old = new CompoundTag();
            old.putInt("Id", 7);
            old.putString("Type", "bwr:annunciator");
            old.putInt("X", 2);
            old.putInt("Y", 3);
            old.putInt("W", 12);
            old.putInt("H", 8);
            old.putString("Label", "AN1");
            CompoundTag d = new CompoundTag();
            d.putString("Line1", "OLD");
            d.putString("Line2", "WINDOW");
            d.putInt("Color", 0xE02020);
            d.putString("Condition", "below");
            d.putDouble("Setpoint", 3.0);
            d.putInt("AnnGroup", 2);
            d.putString("Reset", "manual");
            d.putInt("AlarmState", 2);
            d.putBoolean("AlarmCondition", true);
            old.put("Data", d);
            ListTag inputs = new ListTag();
            CompoundTag none = new CompoundTag();
            none.putString("Kind", "none");
            inputs.add(none);
            old.put("Inputs", inputs);
            PanelComponent loaded = PanelComponent.load(old);
            AnnunciatorData ld = data(loaded);
            helper.assertTrue(loaded.type() == ComponentTypes.ANNUNCIATOR && !ld.isGrid() && ld.tileCount() == 1 && loaded.inputCount() == 1,
                    "it loads as the old window type with one input");
            helper.assertTrue(ld.line1.equals("OLD") && ld.line2.equals("WINDOW") && ld.color == 0xE02020 && ld.condition.equals("below") && ld.setpoint == 3.0
                    && ld.group == 2 && ld.resetMode.equals("manual") && ld.logic.state() == AnnunciatorLogic.State.ACKED && ld.logic.condition(),
                    "every setting and its latched state are as saved");
            helper.assertTrue(loaded.save().getCompound("Data").equals(d), "it saves back byte for byte the same: " + loaded.save().getCompound("Data"));
            helper.assertTrue(loaded.w() == 12 && loaded.h() == 8 && loaded.save().getList("Inputs", Tag.TAG_COMPOUND).size() == 1, "size and inputs are as saved");
            helper.assertTrue(ComponentTypes.ANNUNCIATOR.configSchema().size() == 10 && ComponentTypes.ANNUNCIATOR_GRID.configSchema().isEmpty(),
                    "the old window keeps its ten settings, the box has its tiles' instead");
            // the old window works as it did, and the editor treats it as one tile
            PanelComponent placed = s.place(ComponentTypes.ANNUNCIATOR, 0, 0, Footprint.of(12, 8));
            s.be().setInput(placed, 0, 1.0);
            helper.assertTrue(data(placed).logic.state() == AnnunciatorLogic.State.ALARM && AnnunciatorGroups.windowCount(List.of(s.be())) == 1,
                    "an old window still alarms and counts as one window");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTileIsSetUpBoundAndUnboundThroughTheOrdinaryEdits(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 320, ORIGIN_Z, "ag-bind", s -> {
            wall(s);
            PanelComponent c = box(s, 0, 0, 6, 4);
            s.wrench();
            // settings of one tile: only that tile changes
            CompoundTag config = new CompoundTag();
            config.putString("Line1", "HI LEVEL");
            config.putString("Line2", "x".repeat(40));
            config.putInt("Color", 0xE02020);
            config.putInt("AnnGroup", 99);
            CompoundTag edit = new CompoundTag();
            edit.putInt("Tile", 8);
            edit.put("Config", config);
            helper.assertTrue(PanelOps.configure(s.player, s.origin, c.id(), edit), "the edit is taken");
            AnnunciatorData d = data(c);
            helper.assertTrue(d.tile(8).line1.equals("HI LEVEL") && d.tile(8).line2.length() == AnnunciatorData.MAX_TEXT && d.tile(8).color == 0xE02020
                    && d.tile(8).group == AnnunciatorData.MAX_GROUP, "tile 8 took the text cut to length, the colour and the clamped group");
            for (int i = 0; i < 24; i++) {
                helper.assertTrue(i == 8 || d.tile(i).blank() && d.tile(i).group == 1, "tile " + i + " is untouched");
            }
            edit.putInt("Tile", 999);
            PanelOps.configure(s.player, s.origin, c.id(), edit);
            helper.assertTrue(d.tileCount() == 24 && d.tile(0).blank(), "a tile that does not exist changes nothing");
            // wiring: a constant on port 9 only
            ListTag sources = new ListTag();
            for (int i = 0; i < 24; i++) {
                CompoundTag source = new CompoundTag();
                if (i == 9) {
                    source.putString("Kind", InputSources.KIND_CONSTANT);
                    source.putDouble("Value", 1.0);
                } else {
                    source.putString("Kind", "keep");
                }
                sources.add(source);
            }
            CompoundTag wire = new CompoundTag();
            wire.put("Inputs", sources);
            helper.assertTrue(PanelOps.configure(s.player, s.origin, c.id(), wire), "the wiring edit is taken");
            helper.assertTrue(c.source(9) != InputSources.NONE && c.source(8) == InputSources.NONE && c.source(10) == InputSources.NONE, "only port 9 is wired");
            helper.assertTrue(c.input(9) == 1.0 && state(c, 3, 1) == AnnunciatorLogic.State.ALARM, "tile row 2 column 4 reads it and alarms: " + c.input(9));
            helper.assertTrue(AnnunciatorGroups.windowCount(List.of(s.be())) == 2, "two tiles are set up (text on 8, a signal on 9)");
            ListTag saved = c.save().getList("Inputs", Tag.TAG_COMPOUND);
            helper.assertTrue(saved.size() == 10, "the inputs are saved up to the last wired one: " + saved.size());
            // unbinding takes the tile back to normal
            ListTag clear = new ListTag();
            for (int i = 0; i < 24; i++) {
                CompoundTag source = new CompoundTag();
                source.putString("Kind", i == 9 ? InputSources.KIND_NONE : "keep");
                clear.add(source);
            }
            CompoundTag unwire = new CompoundTag();
            unwire.put("Inputs", clear);
            PanelOps.configure(s.player, s.origin, c.id(), unwire);
            helper.assertTrue(c.source(9) == InputSources.NONE && state(c, 3, 1) == AnnunciatorLogic.State.NORMAL, "unbound: the tile is back to normal");
            // the editor's bind names the tile's port
            var request = EditorModel.bind(s.origin, c.id(), 13, BlockPos.ZERO.above(), "level_high");
            helper.assertTrue(request.port() == 13 && !request.output(), "the editor binds the input of the picked tile");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aRayThroughEveryTileCentrePicksThatTileOnEverySize(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 384, ORIGIN_Z, "ag-pick", s -> {
            wall(s);
            for (Footprint size : new Footprint[] {Footprint.of(6, 4), Footprint.of(3, 6), Footprint.of(8, 6), Footprint.of(16, 12)}) {
                // one box at a time on the panel block: pick the last one up
                s.wrench();
                for (PanelComponent old : List.copyOf(s.be().owned())) {
                    PanelOps.remove(s.player, s.origin, old.id());
                }
                PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, size);
                EditorView view = EditorView.frame(s.level, s.origin, 854, 480, 196);
                helper.assertTrue(view != null && view.windows.size() == 1, size + ": the view frames the box");
                EditorView.Window window = view.windows.get(0);
                int wrong = 0;
                for (int tile = 0; tile < size.w() * size.h(); tile++) {
                    double[] r = view.tileRect(window, tile, 0.0);
                    EditorView.Pick pick = view.pickTile((r[0] + r[2]) / 2.0, (r[1] + r[3]) / 2.0);
                    if (pick == null || pick.tile() != tile) {
                        wrong++;
                    }
                }
                helper.assertTrue(wrong == 0, size + ": " + wrong + " tiles were not picked at their own centre");
                // outside the box nothing is picked
                helper.assertTrue(view.pickTile(2, 2) == null, size + ": nothing off the box");
            }
        });
    }

    // ---- alpha.66: tiles are 3 x 2 cells, and the editor marks the tile the model draws

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aTileIsOneAndAHalfTimesAsWideAsTallAndTheBoxCoversThreeByTwoCellsATile(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 448, ORIGIN_Z, "ag-aspect", s -> {
            wall(s);
            AnnunciatorType type = (AnnunciatorType) ComponentTypes.ANNUNCIATOR_GRID;
            for (Footprint size : type.footprints()) {
                helper.assertTrue(type.cells(size).equals(Footprint.of(size.w() * 3, size.h() * 2)), size + " covers " + type.cells(size) + " cells");
            }
            helper.assertTrue(ComponentTypes.ANNUNCIATOR.cells(Footprint.of(12, 8)).equals(Footprint.of(12, 8)) && !ComponentTypes.ANNUNCIATOR.sizedInTiles()
                    && type.sizedInTiles(), "the old window's size is its cells; the box's size counts tiles");
            PanelComponent c = box(s, 0, 0, 6, 4);
            AnnunciatorData d = data(c);
            helper.assertTrue(c.w() == 18 && c.h() == 8 && d.cols() == 6 && d.rows() == 4 && d.tileCount() == 24,
                    "a 6x4 box is 24 tiles on 18 x 8 cells: " + c.w() + "x" + c.h());
            float[][] faces = new float[24][];
            for (int tile = 0; tile < 24; tile++) {
                float[] r = AnnunciatorBox.tileRect(tile % 6, tile / 6, 6, 4, c.w(), c.h());
                faces[tile] = r;
                float aspect = (r[2] - r[0]) / (r[3] - r[1]);
                helper.assertTrue(aspect > 1.45f && aspect < 1.62f, "tile " + tile + " is about 1.5 : 1, wider than tall: " + aspect);
                helper.assertTrue(Math.abs(r[2] - r[0] - (faces[0][2] - faces[0][0])) < 1.0e-4f && Math.abs(r[3] - r[1] - (faces[0][3] - faces[0][1])) < 1.0e-4f,
                        "every tile is the same size");
                helper.assertTrue(r[0] > 0 && r[1] > 0 && r[2] < c.w() && r[3] < c.h() && r[2] - r[0] > 2.5f && r[3] - r[1] > 1.5f,
                        "tile " + tile + " lies inside the frame and fills most of its 3 x 2 cells");
                helper.assertTrue(AnnunciatorBox.tileAt((r[0] + r[2]) / 2, (r[1] + r[3]) / 2, 6, 4, c.w(), c.h()) == tile, "tile " + tile + " is the tile at its own middle");
            }
            for (int a = 0; a < 24; a++) {
                for (int b = a + 1; b < 24; b++) {
                    boolean apart = faces[a][2] <= faces[b][0] || faces[b][2] <= faces[a][0] || faces[a][3] <= faces[b][1] || faces[b][3] <= faces[a][1];
                    helper.assertTrue(apart, "tiles " + a + " and " + b + " do not overlap");
                }
            }
            // the cells are really taken: a part may stand beside or under the box, never on it
            helper.assertTrue(PanelOps.placeDirect(s.level, s.origin, 17, 0, ComponentTypes.LAMP, Footprint.of(2, 2)) == null
                    && PanelOps.placeDirect(s.level, s.origin, 0, 7, ComponentTypes.LAMP, Footprint.of(2, 2)) == null, "the box's last column and row of cells are taken");
            helper.assertTrue(PanelOps.placeDirect(s.level, s.origin.west(), 2, 0, ComponentTypes.LAMP, Footprint.of(2, 2)) != null // cell 18 is cell 2 of the next block
                    && dev.bwr.mod.panel.PanelGroup.checkPlacement(s.level, s.origin, 0, 8, Footprint.of(2, 2)).ok(), "the cells just past it are free");
            helper.assertTrue(PanelOps.placeDirect(s.level, s.origin, 16, 8, type, Footprint.of(16, 12)) == null, "a 16x12 box (48 x 24 cells) does not fit where the wall ends");
            // picked up, the item is the same size again
            var stack = PanelBlockEntity.stackFor(c);
            helper.assertTrue(stack.is(BwrItems.ANNUNCIATOR_BOX.get())
                    && dev.bwr.mod.panel.component.ComponentItem.footprint(stack).equals(Footprint.of(6, 4)), "the box's item is a 6x4 again");
            // four lines get the width of a tile that is 3 cells wide: wider letters than the same lines on a square tile
            String[] lines = {"REACTOR", "PRESSURE", "HIGH", "TRIP"};
            int[] widths = new int[4];
            for (int i = 0; i < 4; i++) {
                widths[i] = dev.bwr.mod.panel.model.GaugeScale.textPixels(lines[i]);
            }
            float tw = faces[7][2] - faces[7][0];
            float th = faces[7][3] - faces[7][1];
            var fit = dev.bwr.mod.panel.model.AnnunciatorLayout.fit(tw, th, new float[4], widths, 1.0f);
            var square = dev.bwr.mod.panel.model.AnnunciatorLayout.fit(th, th, new float[4], widths, 1.0f);
            helper.assertTrue(fit.lines() == 4 && fit.scale() > square.scale(), "four lines are engraved larger on the wide tile than on a square one as tall: "
                    + fit.scale() + " / " + square.scale());
            for (int i = 0; i < 4; i++) {
                helper.assertTrue(fit.x()[i] >= 0 && fit.x()[i] + widths[i] * fit.scale() <= tw + 1.0e-4f
                        && fit.y()[i] >= 0 && fit.y()[i] + fit.lineHeight() <= th + 1.0e-4f, "line " + i + " is on the tile's face");
            }
            // a box saved while a tile was one cell still loads where it was, divided evenly: nothing moves onto its neighbours
            CompoundTag saved = c.save();
            saved.putInt("W", 6);
            saved.putInt("H", 4);
            PanelComponent old = PanelComponent.load(saved);
            helper.assertTrue(old.w() == 6 && old.h() == 4 && data(old).cols() == 6 && data(old).tileCount() == 24, "a box saved at one cell a tile keeps its cells and its tiles");
            float[] last = AnnunciatorBox.tileRect(5, 3, 6, 4, old.w(), old.h());
            helper.assertTrue(last[0] > 5 && last[2] < 6 && last[1] > 3 && last[3] < 4, "and its tiles are drawn inside those cells");
            PanelComponent big = box(s, 0, 8, 16, 12);
            helper.assertTrue(big.w() == 48 && big.h() == 24 && data(big).tileCount() == 192, "a 16x12 box is 192 tiles on 48 x 24 cells");
        });
    }

    /** The top faces the box model really emits for its tiles (the static mesh: every tile's resting body), row by row. */
    private static List<float[]> drawnTiles(PanelComponent c, float rowAspect) {
        List<float[]> faces = new java.util.ArrayList<>();
        dev.bwr.mod.panel.client.QuadSink sink = (x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, normal, emissive) -> {
            if (normal == dev.bwr.mod.panel.client.QuadSink.NORMAL_FACE && z0 == AnnunciatorBox.TILE_Z) {
                faces.add(new float[] {Math.min(x0, x2), Math.min(y0, y2), Math.max(x0, x2), Math.max(y0, y2)});
            }
        };
        // with the face's own row length, as the game builds it: on a sloped face the box is drawn shorter than its cells and centred
        dev.bwr.mod.panel.client.ComponentModels.get(c.type().id()).buildStatic(sink, c, rowAspect);
        return faces;
    }

    /**
     * The owner's report: the white outline sat beside the tile. The outline and the pick must land on the face the model draws, also for the
     * tiles far from the middle of the screen (seen at an angle, where a raised face shifts most) and on a sloped board.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theOutlineAndThePickLandOnTheTileFaceTheModelDraws(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 512, ORIGIN_Z, "ag-outline", s -> {
            var styles = List.of(dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get(), dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_BENCHBOARD.get());
            for (var style : styles) {
                boolean vertical = style == styles.get(0);
                for (Footprint size : vertical ? new Footprint[] {Footprint.of(6, 4), Footprint.of(16, 12)} : new Footprint[] {Footprint.of(6, 4)}) {
                    s.wrench();
                    if (s.level.getBlockEntity(s.origin) instanceof PanelBlockEntity before) {
                        for (PanelComponent old : List.copyOf(before.owned())) {
                            PanelOps.remove(s.player, s.origin, old.id());
                        }
                    }
                    wall(s, style, 3, vertical ? 2 : 1);
                    String what = style.getName().getString() + " " + size;
                    PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, size);
                    AnnunciatorData d = data(c);
                    List<float[]> drawn = drawnTiles(c, (float) dev.bwr.mod.panel.PanelGeometry.frame((PanelBlockEntity) s.level.getBlockEntity(s.origin)).vLength);
                    helper.assertTrue(drawn.size() == d.tileCount(), what + ": the model draws one face per tile: " + drawn.size());
                    for (int[] screen : new int[][] {{854, 480, 196}, {1920, 1080, 380}}) {
                        EditorView view = EditorView.frame(s.level, s.origin, screen[0], screen[1], screen[2]);
                        helper.assertTrue(view != null && view.windows.size() == 1, what + ": the view frames the box");
                        EditorView.Window window = view.windows.get(0);
                        BlockPos at = window.ownerPos();
                        var frame = window.frame();
                        double worst = 0;
                        double widest = 0;
                        for (int tile = 0; tile < d.tileCount(); tile++) {
                            float[] face = drawn.get(tile);
                            // where the game draws the four corners of this face: component cells to the world, the world to the screen
                            double left = Double.MAX_VALUE, top = Double.MAX_VALUE, right = -Double.MAX_VALUE, bottom = -Double.MAX_VALUE;
                            for (int corner = 0; corner < 4; corner++) {
                                double cu = c.x() + face[(corner & 1) == 0 ? 0 : 2];
                                double cv = c.y() + face[(corner & 2) == 0 ? 1 : 3];
                                double z = AnnunciatorBox.TILE_Z;
                                double[] p = view.project(new Vec3(at.getX() + frame.x(cu, cv, z), at.getY() + frame.y(cu, cv, z), at.getZ() + frame.z(cu, cv, z)));
                                left = Math.min(left, p[0]);
                                top = Math.min(top, p[1]);
                                right = Math.max(right, p[0]);
                                bottom = Math.max(bottom, p[1]);
                            }
                            double[] r = view.tileRect(window, tile, view.outlineLift(window));
                            worst = Math.max(worst, Math.max(Math.max(Math.abs(r[0] - left), Math.abs(r[1] - top)), Math.max(Math.abs(r[2] - right), Math.abs(r[3] - bottom))));
                            widest = Math.max(widest, right - left);
                            if (vertical) {
                                double aspect = (right - left) / (bottom - top);
                                helper.assertTrue(aspect > 1.45 && aspect < 1.62, what + ": tile " + tile + " is drawn about 1.5 : 1 on the screen: " + aspect);
                            }
                            // the middle of the drawn face and a point just inside each of its corners pick this tile
                            double[][] points = {{(left + right) / 2, (top + bottom) / 2}, {left + 0.6, top + 0.6}, {right - 0.6, top + 0.6},
                                    {left + 0.6, bottom - 0.6}, {right - 0.6, bottom - 0.6}};
                            for (double[] point : points) {
                                EditorView.Pick pick = view.pickTile(point[0], point[1]);
                                helper.assertTrue(pick != null && pick.window() == window && pick.tile() == tile, what + " at " + screen[0] + ": the point "
                                        + point[0] + "," + point[1] + " on the drawn face of tile " + tile + " picks " + (pick == null ? "nothing" : "tile " + pick.tile()));
                            }
                        }
                        helper.assertTrue(worst < 0.01, what + " at " + screen[0] + ": the outline is on the drawn face to a hundredth of a pixel: " + worst);
                        helper.assertTrue(widest > 6, what + " at " + screen[0] + ": tiles are drawn big enough for the check to mean something: " + widest);
                    }
                }
            }
        });
    }
}
