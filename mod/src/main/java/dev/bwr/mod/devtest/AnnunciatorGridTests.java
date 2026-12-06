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
 * The annunciator box (alpha.66): a box of W x H tiles, one per grid cell, each a full window with its own input port. A 6x4 box has 24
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
            PanelComponent big = box(s, 0, 4, 16, 12);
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
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = box(s, 0, 0, 6, 4);
            setUp(c, 1, 0, "LEVEL", 1);
            setUp(c, 2, 0, "PRESS", 1);
            setUp(c, 3, 2, "TEMP", 2);
            AnnunciatorData d = data(c);
            d.tile(2, 0).resetMode = AnnunciatorData.RESET_MANUAL;
            d.tile(2, 0).logic.setManualReset(true);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            int hornsBefore = AlarmHorns.count(s.level);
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
            helper.assertTrue(AlarmHorns.count(s.level) == hornsBefore + 1, "three alarms add exactly one horn: " + hornsBefore + " -> " + AlarmHorns.count(s.level));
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
            PanelComponent c = box(s, 0, 0, 6, 4);
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(2, 2));
            PanelCcChecks.tileCalls(helper, s.be(), c, old);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void testLightsEveryTileAndSoundsTheToneWithoutTouchingAnyState(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "ag-test", s -> {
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
            helper.assertTrue(AlarmHorns.testToneSounding(s.level, key), "with the test tone");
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
}
