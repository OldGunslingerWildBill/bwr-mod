package dev.bwr.mod.devtest;

import dev.bwr.mod.alarm.AlarmHorns;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.AnnunciatorBoxes;
import dev.bwr.mod.panel.component.AnnunciatorControlType;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorGroups;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The alarm behaviour of an annunciator window (alpha.66, {@link AnnunciatorData#mode}), on a tile of a box and on an old single window:
 * ALARM is the sequence there always was; SILENT flashes and acknowledges the same but never starts, holds or restarts the horn or the
 * bell; INDICATOR is a plain light, steady while its condition holds, that ACK, RESET and SILENCE leave alone and TEST still lights. The
 * mode is saved only when it is not ALARM, goes through the full-state sync, the tile edit and the CC calls, and a save from before the
 * setting loads as ALARM.
 *
 * <p>World fixtures at 152_000 / 144_300 (see {@link HardwareStage}).
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class AnnunciatorModeTests {
    private AnnunciatorModeTests() {
    }

    static final int ORIGIN_X = 152_000;
    static final int ORIGIN_Z = 144_300;

    /** A 6x4 box is 18 x 8 cells: the stage's block becomes the top-left of a wall 3 blocks wide and 2 tall (columns run west on a board that faces north). */
    private static void wall(HardwareStage s) {
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 2; row++) {
                s.level.setBlock(s.origin.relative(net.minecraft.core.Direction.WEST, column).below(row),
                        dev.bwr.mod.registry.BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                                .setValue(dev.bwr.mod.panel.PanelBlock.FACING, HardwareStage.FACING), 3);
            }
        }
    }

    private static AnnunciatorData data(PanelComponent c) {
        return (AnnunciatorData) c.data();
    }

    private static AnnunciatorData setUp(PanelComponent c, int tile, String line, int group, String mode) {
        AnnunciatorData t = data(c).tile(tile);
        t.line1 = line;
        t.group = group;
        t.setMode(mode);
        c.touch();
        return t;
    }

    private static void press(HardwareStage s, PanelComponent module, double button) {
        s.helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, button), "the module's button is pressed");
        PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
    }

    private static CompoundTag tileEdit(int tile, String key, String value) {
        CompoundTag config = new CompoundTag();
        config.putString(key, value);
        CompoundTag edit = new CompoundTag();
        edit.putInt("Tile", tile);
        edit.put("Config", config);
        return edit;
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aSilentWindowFlashesAndAcknowledgesButNeverStartsHoldsOrRestartsTheHornOrTheBell(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z, "am-silent", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            AnnunciatorData quiet = setUp(c, 0, "QUIET", 1, AnnunciatorData.MODE_SILENT);
            AnnunciatorData loud = setUp(c, 1, "LOUD", 2, AnnunciatorData.MODE_ALARM);
            AnnunciatorData manual = setUp(c, 2, "MANUAL", 3, AnnunciatorData.MODE_SILENT);
            manual.resetMode = AnnunciatorData.RESET_MANUAL;
            manual.logic.setManualReset(true);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            int horns = AlarmHorns.count(s.level);
            helper.assertTrue(!quiet.sounds() && loud.sounds() && !quiet.logic.indicator(), "only an ALARM window sounds");

            // in: it flashes fast like any window, with no horn
            s.be().setInput(c, 0, 1.0);
            helper.assertTrue(quiet.logic.state() == AnnunciatorLogic.State.ALARM && quiet.logic.display() == AnnunciatorLogic.Display.FLASH,
                    "a silent window goes into alarm and flashes: " + quiet.logic.state());
            helper.assertTrue(AnnunciatorBoxes.tileLit(quiet, false, false, true, false) && !AnnunciatorBoxes.tileLit(quiet, false, false, false, true),
                    "it is lit in the fast flash's lit half only");
            helper.assertTrue(!AlarmHorns.sounding(s.level, key) && AlarmHorns.count(s.level) == horns, "and starts no horn");
            helper.assertTrue(!AnnunciatorGroups.anyAlarming(s.level, key), "it does not count as unacknowledged for the horn");
            // out, unacknowledged: ring-back, slow flash, no bell
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(quiet.logic.display() == AnnunciatorLogic.Display.RINGBACK && !AlarmHorns.ringing(s.level, key)
                    && !AnnunciatorGroups.anyRingingBack(s.level, key), "cleared it rings back with no bell");
            helper.assertTrue(AnnunciatorBoxes.tileLit(quiet, false, false, false, true) && !AnnunciatorBoxes.tileLit(quiet, false, false, true, false),
                    "in the slow flash");
            // in again while ringing back: a new alarm for the window, still no horn
            s.be().setInput(c, 0, 1.0);
            helper.assertTrue(quiet.logic.state() == AnnunciatorLogic.State.ALARM && !AlarmHorns.sounding(s.level, key) && !AlarmHorns.ringing(s.level, key),
                    "in again: flashing, no horn, no bell");

            // beside an ALARM window: that one's horn starts, and stops at its ACK although the silent window is still unacknowledged
            s.be().setInput(c, 1, 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key) && AlarmHorns.count(s.level) == horns + 1, "an ALARM window sounds the horn");
            helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, s.be(), 2) == 1 && loud.logic.display() == AnnunciatorLogic.Display.STEADY,
                    "the ALARM window is acknowledged");
            helper.assertTrue(quiet.logic.state() == AnnunciatorLogic.State.ALARM && !AlarmHorns.sounding(s.level, key),
                    "the horn stops: a silent window that is still flashing does not hold it");
            AlarmHorns.step();
            helper.assertTrue(!AlarmHorns.sounding(s.level, key), "and the horn's own check does not bring it back");
            // the ALARM window rings back with the bell; SILENCE stops it, and the silent window going in and out does not restart it
            s.be().setInput(c, 1, 0.0);
            helper.assertTrue(AlarmHorns.ringing(s.level, key), "the ALARM window's ring-back rings the bell");
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(quiet.logic.display() == AnnunciatorLogic.Display.RINGBACK, "the silent window rings back too");
            AnnunciatorGroups.silence(s.level, s.be());
            helper.assertTrue(!AlarmHorns.ringing(s.level, key), "SILENCE stops the bell");
            s.be().setInput(c, 0, 1.0);
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(!AlarmHorns.ringing(s.level, key) && !AlarmHorns.sounding(s.level, key),
                    "a silent window going in and out again restarts neither the silenced bell nor the horn");
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            helper.assertTrue(loud.logic.display() == AnnunciatorLogic.Display.OFF && quiet.logic.display() == AnnunciatorLogic.Display.RINGBACK,
                    "ACK of the other group leaves the silent window ringing back");

            // ACK and RESET work on it as on any window (the module's buttons, group 1)
            s.be().setInput(c, 0, 1.0);
            press(s, module, AnnunciatorControlType.ACK);
            helper.assertTrue(quiet.logic.state() == AnnunciatorLogic.State.ACKED && quiet.logic.display() == AnnunciatorLogic.Display.STEADY
                    && AnnunciatorBoxes.tileLit(quiet, false, false, false, false), "ACK makes the silent window steady");
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(quiet.logic.display() == AnnunciatorLogic.Display.RINGBACK && !AlarmHorns.ringing(s.level, key), "cleared: ring-back, no bell");
            press(s, module, AnnunciatorControlType.ACK);
            helper.assertTrue(quiet.logic.display() == AnnunciatorLogic.Display.OFF, "the second ACK puts it out");
            // manual reset on a silent window: steady after the ACK of its ring-back until RESET
            s.be().setInput(c, 2, 1.0);
            s.be().setInput(c, 2, 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 3);
            helper.assertTrue(manual.logic.display() == AnnunciatorLogic.Display.STEADY && !AlarmHorns.sounding(s.level, key) && !AlarmHorns.ringing(s.level, key),
                    "a manual-reset silent window stays steady, silently");
            helper.assertTrue(AnnunciatorGroups.reset(s.level, s.be(), 3) == 1 && manual.logic.display() == AnnunciatorLogic.Display.OFF, "RESET clears it");

            // a sounding window set to SILENT in the editor (the ordinary tile edit) lets go of the horn at once and keeps flashing
            s.be().setInput(c, 1, 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "the ALARM window sounds the horn again");
            s.wrench();
            helper.assertTrue(PanelOps.configure(s.player, s.origin, c.id(), tileEdit(1, "Mode", AnnunciatorData.MODE_SILENT)), "the edit is taken");
            AnnunciatorData edited = data(c).tile(1);
            helper.assertTrue(edited.mode.equals(AnnunciatorData.MODE_SILENT) && edited.logic.state() == AnnunciatorLogic.State.ALARM
                    && !AlarmHorns.sounding(s.level, key), "set to SILENT: still flashing, the horn stops");

            // the old single window takes the mode too
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(8, 6));
            data(old).line1 = "OLD";
            data(old).setMode(AnnunciatorData.MODE_SILENT);
            s.be().setInput(old, 0, 1.0);
            helper.assertTrue(data(old).logic.display() == AnnunciatorLogic.Display.FLASH && !AlarmHorns.sounding(s.level, key), "a silent old window flashes with no horn");
            s.be().setInput(old, 0, 0.0);
            helper.assertTrue(data(old).logic.display() == AnnunciatorLogic.Display.RINGBACK && !AlarmHorns.ringing(s.level, key), "and rings back with no bell");
            helper.assertTrue(AlarmHorns.count(s.level) == horns, "no horn is left: " + horns + " -> " + AlarmHorns.count(s.level));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void anIndicatorIsSteadyWithItsConditionIgnoresAckResetAndSilenceStartsNoSoundAndLightsOnTest(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 64, ORIGIN_Z, "am-indicator", s -> {
            wall(s);
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 14, Footprint.of(4, 2));
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            AnnunciatorData lamp = setUp(c, 0, "PUMP ON", 1, AnnunciatorData.MODE_INDICATOR);
            AnnunciatorData loud = setUp(c, 1, "LOUD", 1, AnnunciatorData.MODE_ALARM);
            AnnunciatorData blank = data(c).tile(2);
            blank.setMode(AnnunciatorData.MODE_INDICATOR); // an indicator with no wording
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            int horns = AlarmHorns.count(s.level);
            helper.assertTrue(lamp.logic.indicator() && !lamp.sounds() && lamp.logic.display() == AnnunciatorLogic.Display.OFF, "an indicator starts dark");

            // true: steady at once, in both halves of both flashes, with no sequence state and no sound
            s.be().setInput(c, 0, 1.0);
            helper.assertTrue(lamp.logic.display() == AnnunciatorLogic.Display.STEADY && lamp.logic.state() == AnnunciatorLogic.State.NORMAL && lamp.logic.condition(),
                    "condition true: steady, nothing latched: " + lamp.logic.display() + " / " + lamp.logic.state());
            helper.assertTrue(AnnunciatorBoxes.tileLit(lamp, false, false, false, false) && AnnunciatorBoxes.tileLit(lamp, false, false, true, true)
                    && AnnunciatorBoxes.tileLit(lamp, false, false, true, false) && AnnunciatorBoxes.tileLit(lamp, false, false, false, true),
                    "lit whatever the flash phases: it never flashes");
            helper.assertTrue(!AlarmHorns.sounding(s.level, key) && !AlarmHorns.ringing(s.level, key) && AlarmHorns.count(s.level) == horns
                    && !AnnunciatorGroups.anyAlarming(s.level, key), "no horn, and nothing unacknowledged");

            // ACK, RESET and SILENCE do nothing to it, from the calls and from the module's buttons
            helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, s.be(), 1) == 0 && AnnunciatorGroups.reset(s.level, s.be(), 1) == 0,
                    "there is nothing to acknowledge or reset");
            press(s, module, AnnunciatorControlType.ACK);
            press(s, module, AnnunciatorControlType.RESET);
            press(s, module, AnnunciatorControlType.SILENCE);
            helper.assertTrue(lamp.logic.display() == AnnunciatorLogic.Display.STEADY && lamp.logic.state() == AnnunciatorLogic.State.NORMAL,
                    "still steady after ACK, RESET and SILENCE");
            helper.assertTrue(!lamp.logic.acknowledge() && !lamp.logic.reset() && !lamp.logic.reset(true), "its logic refuses both");
            // beside a real alarm: the SILENCE and ACK meant for that one leave the indicator as it is
            s.be().setInput(c, 1, 1.0);
            helper.assertTrue(AlarmHorns.sounding(s.level, key), "an ALARM window beside it sounds the horn");
            press(s, module, AnnunciatorControlType.SILENCE);
            helper.assertTrue(!AlarmHorns.sounding(s.level, key) && lamp.logic.display() == AnnunciatorLogic.Display.STEADY, "SILENCE: the horn stops, the indicator stays lit");
            helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, s.be(), 1) == 1 && loud.logic.display() == AnnunciatorLogic.Display.STEADY
                    && lamp.logic.display() == AnnunciatorLogic.Display.STEADY, "ACK changes the alarm window only");
            s.be().setInput(c, 1, 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 1);
            helper.assertTrue(loud.logic.display() == AnnunciatorLogic.Display.OFF && !AlarmHorns.ringing(s.level, key), "the alarm window is cleared and acknowledged");

            // false: dark at once, no ring-back, no bell
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(lamp.logic.display() == AnnunciatorLogic.Display.OFF && lamp.logic.state() == AnnunciatorLogic.State.NORMAL
                    && !AnnunciatorBoxes.tileLit(lamp, false, false, true, true), "condition false: dark, no ring-back");
            helper.assertTrue(!AlarmHorns.ringing(s.level, key) && !AlarmHorns.sounding(s.level, key) && !AnnunciatorGroups.anyRingingBack(s.level, key),
                    "and no bell");
            s.be().setInput(c, 0, 1.0);
            helper.assertTrue(lamp.logic.display() == AnnunciatorLogic.Display.STEADY && !AlarmHorns.sounding(s.level, key), "true again: lit again, silently");

            // TEST lights it like every window with wording, lit or dark; a blank one stays dark
            helper.assertTrue(AnnunciatorBoxes.tileLit(lamp, true, true, false, false) && !AnnunciatorBoxes.tileLit(lamp, true, false, true, true),
                    "a lit indicator follows the TEST flash");
            s.be().setInput(c, 0, 0.0);
            helper.assertTrue(AnnunciatorBoxes.tileLit(lamp, true, true, false, false), "a dark indicator lights on TEST");
            s.be().setInput(c, 2, 1.0);
            helper.assertTrue(blank.logic.display() == AnnunciatorLogic.Display.STEADY && !AnnunciatorBoxes.tileLit(blank, false, false, true, true)
                    && !AnnunciatorBoxes.tileLit(blank, true, true, true, true), "an indicator with no wording stays dark, also under TEST");
            press(s, module, AnnunciatorControlType.TEST);
            helper.assertTrue(lamp.logic.display() == AnnunciatorLogic.Display.OFF && lamp.logic.state() == AnnunciatorLogic.State.NORMAL, "TEST changes nothing of it");

            // an alarm window that is sounding, made an indicator in the editor: the horn stops and it is simply lit
            s.be().setInput(c, 1, 1.0);
            helper.assertTrue(loud.logic.state() == AnnunciatorLogic.State.ALARM && AlarmHorns.sounding(s.level, key), "the alarm window sounds again");
            s.wrench();
            helper.assertTrue(PanelOps.configure(s.player, s.origin, c.id(), tileEdit(1, "Mode", AnnunciatorData.MODE_INDICATOR)), "the edit is taken");
            AnnunciatorData edited = data(c).tile(1);
            helper.assertTrue(edited.logic.indicator() && edited.logic.state() == AnnunciatorLogic.State.NORMAL && edited.logic.display() == AnnunciatorLogic.Display.STEADY
                    && !AlarmHorns.sounding(s.level, key), "made an indicator: steady, its alarm state dropped, the horn stops");

            // the old single window as an indicator
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(8, 6));
            data(old).line1 = "OLD";
            data(old).setMode(AnnunciatorData.MODE_INDICATOR);
            s.be().setInput(old, 0, 1.0);
            helper.assertTrue(data(old).logic.display() == AnnunciatorLogic.Display.STEADY && AnnunciatorBoxes.shown(data(old).logic.display(), false, false)
                    && !AlarmHorns.sounding(s.level, key), "an old window as an indicator is steady and silent");
            helper.assertTrue(AnnunciatorGroups.acknowledge(s.level, s.be(), 1) == 0 && data(old).logic.display() == AnnunciatorLogic.Display.STEADY,
                    "and ACK leaves it");
            s.be().setInput(old, 0, 0.0);
            helper.assertTrue(data(old).logic.display() == AnnunciatorLogic.Display.OFF && !AlarmHorns.ringing(s.level, key), "false: dark, no bell");
            helper.assertTrue(AlarmHorns.count(s.level) == horns, "no horn is left: " + horns + " -> " + AlarmHorns.count(s.level));
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theModeIsSavedOnlyWhenNotAlarmAndRoundTripsThroughSaveSyncAndTheTileEdit(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "am-save", s -> {
            wall(s);
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            setUp(c, 1, "QUIET", 1, AnnunciatorData.MODE_SILENT);
            setUp(c, 2, "PUMP ON", 1, AnnunciatorData.MODE_INDICATOR);
            setUp(c, 3, "LOUD", 1, AnnunciatorData.MODE_ALARM);
            data(c).tile(4).setMode(AnnunciatorData.MODE_SILENT); // nothing but its mode
            s.be().setInput(c, 1, 1.0); // the silent tile is flashing
            s.be().setInput(c, 2, 1.0); // the indicator is lit
            CompoundTag tag = data(c).toTag();
            ListTag tiles = tag.getList("Tiles", Tag.TAG_COMPOUND);
            helper.assertTrue(tiles.size() == 4, "the four tiles that are not blank defaults are saved: " + tiles.size());
            helper.assertTrue(tiles.getCompound(0).getInt("I") == 1 && tiles.getCompound(0).getString("Mode").equals("silent")
                    && tiles.getCompound(1).getInt("I") == 2 && tiles.getCompound(1).getString("Mode").equals("indicator"), "SILENT and INDICATOR are written");
            helper.assertTrue(tiles.getCompound(2).getInt("I") == 3 && !tiles.getCompound(2).contains("Mode"), "ALARM is never written: " + tiles.getCompound(2).getAllKeys());
            helper.assertTrue(tiles.getCompound(3).getAllKeys().equals(java.util.Set.of("I", "Mode")), "a tile with only a mode saves only that: " + tiles.getCompound(3).getAllKeys());
            helper.assertTrue(!tiles.getCompound(1).contains("AlarmState") && tiles.getCompound(1).getBoolean("AlarmCondition"),
                    "a lit indicator saves its condition and no alarm state");

            // the block's save, loaded into another block entity
            var registries = s.level.registryAccess();
            PanelBlockEntity copy = new PanelBlockEntity(s.origin, s.be().getBlockState());
            copy.loadWithComponents(s.be().saveWithoutMetadata(registries), registries);
            AnnunciatorData ld = data(copy.component(c.id()));
            helper.assertTrue(ld.tile(1).mode.equals("silent") && ld.tile(2).mode.equals("indicator") && ld.tile(3).mode.equals("alarm")
                    && ld.tile(4).mode.equals("silent") && ld.tile(0).mode.equals("alarm"), "every tile loads with its mode");
            helper.assertTrue(ld.tile(1).logic.state() == AnnunciatorLogic.State.ALARM && !ld.tile(1).sounds() && ld.tile(2).logic.indicator()
                    && ld.tile(2).logic.display() == AnnunciatorLogic.Display.STEADY && ld.tile(2).logic.state() == AnnunciatorLogic.State.NORMAL,
                    "the silent tile is still flashing and the indicator still lit");
            helper.assertTrue(copy.savePanel(false).equals(s.be().savePanel(false)), "save is a fixed point of load");
            // the full-state sync: the client's copy agrees
            PanelBlockEntity client = new PanelBlockEntity(s.origin, s.be().getBlockState());
            client.applyNetworkState(s.be().savePanel(true));
            AnnunciatorData cd = data(client.component(c.id()));
            helper.assertTrue(cd.tile(1).mode.equals("silent") && cd.tile(2).mode.equals("indicator") && cd.tile(3).mode.equals("alarm")
                    && cd.tile(2).logic.indicator() && cd.tile(2).logic.display() == AnnunciatorLogic.Display.STEADY
                    && cd.tile(1).logic.display() == AnnunciatorLogic.Display.FLASH, "the client gets the modes and shows the same");
            AnnunciatorGroups.forget(copy);
            AnnunciatorGroups.forget(client);

            // the editor's tile edit sets the mode, back to ALARM too, and refuses a value that is not one
            helper.assertTrue(AnnunciatorType.tileSchema().contains(AnnunciatorType.MODE_FIELD) && AnnunciatorType.MODE_FIELD.options().equals(AnnunciatorData.MODES)
                    && AnnunciatorData.MODES.equals(java.util.List.of("alarm", "silent", "indicator")), "Mode is a tile setting with three values, ALARM first");
            s.wrench();
            helper.assertTrue(PanelOps.configure(s.player, s.origin, c.id(), tileEdit(8, "Mode", "indicator")) && data(c).tile(8).mode.equals("indicator")
                    && data(c).tile(8).logic.indicator(), "the tile edit sets INDICATOR");
            PanelOps.configure(s.player, s.origin, c.id(), tileEdit(8, "Mode", "bogus"));
            helper.assertTrue(data(c).tile(8).mode.equals("indicator"), "an unknown mode is ignored");
            PanelOps.configure(s.player, s.origin, c.id(), tileEdit(8, "Line1", "TEXT"));
            helper.assertTrue(data(c).tile(8).mode.equals("indicator") && data(c).tile(8).line1.equals("TEXT"), "an edit of another setting keeps the mode");
            PanelOps.configure(s.player, s.origin, c.id(), tileEdit(8, "Mode", "alarm"));
            helper.assertTrue(data(c).tile(8).mode.equals("alarm") && !data(c).tile(8).logic.indicator() && data(c).tile(8).sounds(), "and ALARM again");
            for (int i = 9; i < 24; i++) {
                helper.assertTrue(data(c).tile(i).mode.equals("alarm"), "tile " + i + " is untouched");
            }
            // the settings column reads it back: what the editor shows for the tile
            var column = new dev.bwr.mod.panel.client.ConfigModel(c, 1);
            var row = column.fields.stream().filter(f -> f.field.key().equals("Mode")).findFirst().orElse(null);
            helper.assertTrue(row != null && row.text.equals("silent") && column.toEdit().getCompound("Config").getString("Mode").equals("silent"),
                    "the editor's column shows the tile's mode and sends it");
            var plain = new dev.bwr.mod.panel.client.ConfigModel(c, 3);
            helper.assertTrue(plain.fields.stream().anyMatch(f -> f.field.key().equals("Mode") && f.text.equals("alarm")), "a tile with no saved mode shows ALARM");

            // the old single window: saved only when not ALARM, loaded back, and edited as its own tile 0
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(8, 6));
            helper.assertTrue(data(old).mode.equals("alarm") && !data(old).toTag().contains("Mode"), "a new old window is ALARM and writes no mode");
            helper.assertTrue(PanelOps.configure(s.player, s.origin, old.id(), tileEdit(0, "Mode", "silent")) && data(old).mode.equals("silent"),
                    "the editor sets an old window's mode as tile 0");
            helper.assertTrue(data(old).toTag().getString("Mode").equals("silent"), "and it is saved");
            PanelComponent reloaded = PanelComponent.load(old.save());
            helper.assertTrue(data(reloaded).mode.equals("silent") && !data(reloaded).sounds() && reloaded.save().equals(old.save()), "an old window's mode loads back");
            data(old).setMode(AnnunciatorData.MODE_INDICATOR);
            helper.assertTrue(data(PanelComponent.load(old.save())).logic.indicator(), "INDICATOR too");
            var oldColumn = new dev.bwr.mod.panel.client.ConfigModel(old, 0);
            helper.assertTrue(oldColumn.fields.stream().anyMatch(f -> f.field.key().equals("Mode") && f.text.equals("indicator")), "the editor shows an old window's mode");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void savesFromBeforeTheSettingLoadAsAlarm(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 192, ORIGIN_Z, "am-old", s -> {
            // an alpha.65 window, exactly as saved: no Mode key
            CompoundTag window = new CompoundTag();
            window.putString("Line1", "OLD");
            window.putString("Line2", "WINDOW");
            window.putInt("Color", 0xE02020);
            window.putString("Condition", "above");
            window.putDouble("Setpoint", 3.0);
            window.putInt("AnnGroup", 2);
            window.putString("Reset", "auto");
            window.putInt("AlarmState", 1);
            window.putBoolean("AlarmCondition", true);
            AnnunciatorData old = new AnnunciatorData();
            old.load(window);
            helper.assertTrue(old.mode.equals(AnnunciatorData.MODE_ALARM) && old.sounds() && !old.logic.indicator(), "an old window loads as ALARM: " + old.mode);
            helper.assertTrue(old.logic.state() == AnnunciatorLogic.State.ALARM && old.logic.display() == AnnunciatorLogic.Display.FLASH,
                    "with its saved alarm, flashing as before");
            helper.assertTrue(old.toTag().equals(window), "and saves back unchanged, with no mode: " + old.toTag());
            // a box saved before the setting: tiles with no Mode key
            CompoundTag box = new CompoundTag();
            box.putInt("Cols", 6);
            box.putInt("Rows", 4);
            ListTag tiles = new ListTag();
            CompoundTag a = new CompoundTag();
            a.putInt("I", 3);
            a.putString("Line1", "LEVEL");
            a.putInt("AlarmState", 1);
            a.putBoolean("AlarmCondition", true);
            tiles.add(a);
            CompoundTag b = new CompoundTag();
            b.putInt("I", 20);
            b.putString("Line1", "FLOW");
            b.putString("Reset", "manual");
            tiles.add(b);
            box.put("Tiles", tiles);
            AnnunciatorData grid = AnnunciatorData.grid(1, 1);
            grid.load(box);
            for (int i = 0; i < grid.tileCount(); i++) {
                helper.assertTrue(grid.tile(i).mode.equals(AnnunciatorData.MODE_ALARM) && grid.tile(i).sounds() && !grid.tile(i).logic.indicator(),
                        "tile " + i + " of an old box is ALARM");
            }
            helper.assertTrue(grid.tileCount() == 24 && grid.tile(3).logic.state() == AnnunciatorLogic.State.ALARM && grid.tile(20).resetMode.equals("manual"),
                    "with what it had");
            helper.assertTrue(grid.toTag().equals(box), "and the box saves back unchanged: " + grid.toTag());
            // a mode nobody knows is ALARM
            CompoundTag odd = window.copy();
            odd.putString("Mode", "bogus");
            AnnunciatorData unknown = new AnnunciatorData();
            unknown.load(odd);
            helper.assertTrue(unknown.mode.equals(AnnunciatorData.MODE_ALARM) && !unknown.toTag().contains("Mode"), "an unknown saved mode is ALARM");
            // and a window loaded from such a save still sounds the horn as it did
            PanelComponent placed = s.place(ComponentTypes.ANNUNCIATOR, 0, 0, Footprint.of(8, 6));
            data(placed).load(window);
            BlockPos key = AnnunciatorGroups.hornKey(s.be());
            s.be().setInput(placed, 0, 0.0);
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            helper.assertTrue(data(placed).logic.state() == AnnunciatorLogic.State.NORMAL, "the loaded window is cleared and acknowledged");
            s.be().setInput(placed, 0, 5.0);
            helper.assertTrue(data(placed).logic.state() == AnnunciatorLogic.State.ALARM && AlarmHorns.sounding(s.level, key), "a new alarm on it sounds the horn");
            AnnunciatorGroups.acknowledge(s.level, s.be(), 2);
            helper.assertTrue(!AlarmHorns.sounding(s.level, key), "and ACK stops it");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theModeIsReadAndSetFromCc(GameTestHelper helper) {
        if (!dev.bwr.mod.BwrMod.isComputerCraftPresent()) {
            helper.succeed();
            return;
        }
        HardwareStage.run(helper, ORIGIN_X + 256, ORIGIN_Z, "am-cc", s -> {
            wall(s);
            PanelComponent c = s.place(ComponentTypes.ANNUNCIATOR_GRID, 0, 0, Footprint.of(6, 4));
            PanelComponent old = s.place(ComponentTypes.ANNUNCIATOR, 0, 8, Footprint.of(8, 6));
            PanelCcChecks.tileModes(helper, s.be(), c, old);
        });
    }
}
