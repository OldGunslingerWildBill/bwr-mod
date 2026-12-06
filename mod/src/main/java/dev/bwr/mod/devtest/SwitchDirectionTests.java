package dev.bwr.mod.devtest;

import dev.bwr.mod.alarm.AlarmSounds;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.ControlSwitchModel;
import dev.bwr.mod.panel.client.QuadSink;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.ControlSwitchData;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.PanelStyles;
import dev.bwr.mod.panel.model.BakedPanelModel;
import dev.bwr.mod.panel.model.FlagState;
import dev.bwr.mod.panel.model.Legends;
import dev.bwr.mod.panel.model.PartDraw;
import dev.bwr.mod.panel.model.Placement;
import dev.bwr.mod.panel.model.Poses;
import dev.bwr.mod.registry.BwrSounds;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvent;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The owner's rule for every control switch (2026-12-05), US plant practice: turning the handle RIGHT is the on action
 * (start a pump, open a valve, close a breaker) and turning it LEFT the off action; red means on and green off, and the
 * colours are not a setting. Since 2026-12-06 clockwise (right) CLOSES and counterclockwise (left) OPENS: in the mod position
 * +1 = right = on ({@code OpenText}, the "close" output) and position -1 = left = off ({@code CloseText}, the "open" output). These tests hold every drawing of the switch to it:
 * the shipped models of every style, the classic look, the legends, the handle's pointer, the lamps and the target flag;
 * and they hold what a position sends to what it has always sent.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class SwitchDirectionTests {
    private SwitchDirectionTests() {
    }

    private static final int ORIGIN_X = 335_000;
    private static final int ORIGIN_Z = 96_900;

    /** Records the corners and colour of every quad. */
    private static final class Recorder implements QuadSink {
        final List<float[]> quads = new ArrayList<>();
        final List<Integer> colours = new ArrayList<>();

        @Override
        public void quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                         float x3, float y3, float z3, int rgb, int normal, boolean emissive) {
            quads.add(new float[] {x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3});
            colours.add(rgb);
        }

        @Override
        public void quad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                         float x3, float y3, float z3, int rgb, float nx, float ny, float nz, boolean emissive) {
            quad(x0, y0, z0, x1, y1, z1, x2, y2, z2, x3, y3, z3, rgb, QuadSink.NORMAL_FACE, emissive);
        }

        @Override
        public void glassQuad(float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2,
                              float x3, float y3, float z3, int rgb, int alpha, float nx, float ny, float nz) {
        }

        /** The direction (dx, dy) from (px, py) to the mean of the corners in the outer tenth of the reach: the far end of a handle. */
        float[] farEnd(float px, float py) {
            double best = 0;
            for (float[] q : quads) {
                for (int i = 0; i < 12; i += 3) {
                    best = Math.max(best, Math.hypot(q[i] - px, q[i + 1] - py));
                }
            }
            double sx = 0;
            double sy = 0;
            for (float[] q : quads) {
                for (int i = 0; i < 12; i += 3) {
                    if (Math.hypot(q[i] - px, q[i + 1] - py) >= 0.9 * best) {
                        sx += q[i] - px;
                        sy += q[i + 1] - py;
                    }
                }
            }
            return new float[] {(float) sx, (float) sy};
        }

        /** Mean x of the corners of the quads of colour {@code rgb}; NaN when there are none. */
        float meanX(int rgb) {
            double sum = 0;
            int n = 0;
            for (int q = 0; q < quads.size(); q++) {
                if (colours.get(q) == rgb) {
                    for (int i = 0; i < 12; i += 3) {
                        sum += quads.get(q)[i];
                        n++;
                    }
                }
            }
            return n == 0 ? Float.NaN : (float) (sum / n);
        }
    }

    private static PanelComponent pumpSwitch(Footprint size) {
        PanelComponent component = new PanelComponent(1, ComponentTypes.CONTROL_SWITCH, 0, 0, size, "RECIRC A");
        ControlSwitchData data = (ControlSwitchData) component.data();
        data.closeText = "STOP";
        data.normalText = "AUTO";
        data.openText = "START";
        return component;
    }

    private static Legends.Item find(List<Legends.Item> items, String text) {
        for (Legends.Item item : items) {
            if (item.text().equals(text)) {
                return item;
            }
        }
        return null;
    }

    /** Bearing in degrees, clockwise from straight up the face, of the direction (dx, dy) in the y-down frame. */
    private static double bearing(double dx, double dy) {
        return Math.toDegrees(Math.atan2(dx, -dy));
    }

    private static List<PanelStyles.Entry> switchRows() {
        List<PanelStyles.Entry> rows = new ArrayList<>();
        for (PanelStyles.Entry entry : PanelStyles.TABLE) {
            if (entry.type().equals(ControlSwitchData.TYPE)) {
                rows.add(entry);
            }
        }
        return rows;
    }

    @GameTest(template = "empty")
    public static void theOnLegendIsOnTheRightAndTheOffLegendOnTheLeftInEveryStyle(GameTestHelper helper) {
        List<PanelStyles.Entry> rows = switchRows();
        helper.assertTrue(rows.size() >= 3, "the GE pistol and both Westinghouse pistols are in the style table: " + rows.size());
        for (PanelStyles.Entry row : rows) {
            String id = row.models().get(0);
            BakedPanelModel model = HardwareStage.shipped(id);
            BakedPanelModel.Part handle = model.part("handle");
            helper.assertTrue(handle != null && handle.hasPivot, id + " has a turning handle");
            for (Footprint size : ComponentTypes.CONTROL_SWITCH.footprints()) {
                Placement place = Placement.fit(model, size.w(), size.h());
                float px = place.x(handle.pivotX);
                float py = place.y(handle.pivotY);
                String where = id + " at " + size.w() + "x" + size.h();
                // The owner's pump switch: STOP / AUTO / START.
                List<Legends.Item> items = Legends.items(model, place, ControlSwitchData.TYPE, pumpSwitch(size));
                Legends.Item start = find(items, "START");
                Legends.Item stop = find(items, "STOP");
                helper.assertTrue(start != null && stop != null, where + " draws both legends: " + items);
                helper.assertTrue(start.x() > px && stop.x() < px, where + ": START (the on legend, OpenText) is right of the shaft and STOP left of it");
                helper.assertTrue(start.y() < py && stop.y() < py, where + ": both legends are above the shaft, where the grip's top points");
                // A new switch (the owner's rule, 2026-12-06): CLOSE on the right, the turn that lights the red CLOSE lamp; OPEN on the left.
                PanelComponent fresh = new PanelComponent(2, ComponentTypes.CONTROL_SWITCH, 0, 0, size, "MO-1");
                List<Legends.Item> defaults = Legends.items(model, place, ControlSwitchData.TYPE, fresh);
                helper.assertTrue(find(defaults, "OPEN") != null && find(defaults, "CLOSE") != null
                        && find(defaults, "CLOSE").x() > px && find(defaults, "OPEN").x() < px, where + ": a new switch reads OPEN left, CLOSE right");
            }
        }
        // The model-independent rule the drawing code uses.
        PanelComponent sw = pumpSwitch(Footprint.of(8, 12));
        helper.assertTrue("START".equals(Legends.text(ControlSwitchData.TYPE, "right", sw)) && "STOP".equals(Legends.text(ControlSwitchData.TYPE, "left", sw))
                && "AUTO".equals(Legends.text(ControlSwitchData.TYPE, "center", sw)), "right = OpenText, left = CloseText, centre = NormalText");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theMiddleLegendIsDrawnBetweenTheOffAndOnLegendsInEveryStyle(GameTestHelper helper) {
        for (PanelStyles.Entry row : switchRows()) {
            String id = row.models().get(0);
            BakedPanelModel model = HardwareStage.shipped(id);
            BakedPanelModel.Part handle = model.part("handle");
            for (Footprint size : ComponentTypes.CONTROL_SWITCH.footprints()) {
                Placement place = Placement.fit(model, size.w(), size.h());
                float px = place.x(handle.pivotX);
                float py = place.y(handle.pivotY);
                String where = id + " at " + size.w() + "x" + size.h();
                List<Legends.Item> items = Legends.items(model, place, ControlSwitchData.TYPE, pumpSwitch(size));
                Legends.Item auto = find(items, "AUTO");
                Legends.Item start = find(items, "START");
                Legends.Item stop = find(items, "STOP");
                helper.assertTrue(auto != null && start != null && stop != null, where + " draws the middle legend too: " + items);
                helper.assertTrue(auto.x() > stop.x() && auto.x() < start.x() && auto.y() < py, where + ": AUTO is between STOP and START, above the shaft");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theGripsPointerPointsAtTheLegendOfThePositionInEveryStyle(GameTestHelper helper) {
        helper.assertTrue(Poses.controlSwitchAngle(ControlSwitchData.RIGHT) > 0 && Poses.controlSwitchAngle(ControlSwitchData.LEFT) < 0
                && Poses.controlSwitchAngle(ControlSwitchData.NORMAL) == 0, "the right (on) position is a clockwise turn, the left a counter-clockwise one");
        for (PanelStyles.Entry row : switchRows()) {
            String id = row.models().get(0);
            BakedPanelModel model = HardwareStage.shipped(id);
            BakedPanelModel.Part handle = model.part("handle");
            Placement place = Placement.fit(model, 8, 12);
            float px = place.x(handle.pivotX);
            float py = place.y(handle.pivotY);
            List<Legends.Item> items = Legends.items(model, place, ControlSwitchData.TYPE, pumpSwitch(Footprint.of(8, 12)));
            for (int position = -1; position <= 1; position++) {
                Recorder drawn = new Recorder();
                PartDraw.emit(drawn, handle, place, Poses.controlSwitchAngle(position), 0, -1, 1.0f, false, new float[PartDraw.SCRATCH]);
                // The long end of a pistol grip is the grip itself, the tail; its other end, the top, is the pointer.
                float[] tail = drawn.farEnd(px, py);
                double pointer = bearing(-tail[0], -tail[1]);
                String where = id + " at position " + position;
                helper.assertTrue(Math.abs(pointer - 45.0 * position) < 1.0, where + ": the pointer bears " + pointer + " degrees, wanted " + 45.0 * position);
                if (position == 0) {
                    helper.assertTrue(tail[1] > 0 && Math.abs(tail[0]) < 0.05 * tail[1], where + ": the grip hangs straight down at the middle position");
                    continue;
                }
                Legends.Item current = find(items, position > 0 ? "START" : "STOP");
                Legends.Item other = find(items, position > 0 ? "STOP" : "START");
                double toCurrent = bearing(current.x() - px, current.y() - py);
                double toOther = bearing(other.x() - px, other.y() - py);
                helper.assertTrue(Math.signum(toCurrent) == position && Math.abs(pointer - toCurrent) < Math.abs(pointer - toOther),
                        where + ": the pointer (" + pointer + ") is turned to its own legend (" + toCurrent + "), away from the other (" + toOther + ")");
                helper.assertTrue(Math.signum(tail[0]) == -position, where + ": the grip's tail swings to the other side");
            }
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void redIsTheOnLampAndGreenTheOffLampOnTheClassicSwitch(GameTestHelper helper) {
        var inputs = ComponentTypes.CONTROL_SWITCH.inputPorts(new ControlSwitchData());
        var outputs = ComponentTypes.CONTROL_SWITCH.outputPorts(new ControlSwitchData());
        helper.assertTrue(inputs.size() == 2 && inputs.get(0).key().equals("red") && inputs.get(1).key().equals("green"),
                "the lamp inputs are red then green, and nothing else");
        helper.assertTrue(outputs.size() == 3 && outputs.get(0).key().equals("position") && outputs.get(1).key().equals("open")
                && outputs.get(2).key().equals("close"), "the outputs are position, open, close");
        helper.assertTrue(ComponentTypes.CONTROL_SWITCH.configSchema().stream().noneMatch(field -> {
            String key = field.key().toLowerCase(java.util.Locale.ROOT);
            return key.contains("flag") || key.contains("colour") || key.contains("color") || key.contains("swap");
        }), "no setting changes or swaps the red and green of a control switch");
        ControlSwitchData fresh = new ControlSwitchData();
        helper.assertTrue(fresh.redText.equals("CLOSE") && fresh.greenText.equals("OPEN") && fresh.openText.equals("CLOSE")
                && fresh.closeText.equals("OPEN"), "a new switch: red lamp CLOSE, green lamp OPEN, right CLOSE, left OPEN (the owner's rule)");

        // The classic drawing: the green (off) lamp over the left, off side and the red (on) lamp over the right, on side.
        for (Footprint size : ComponentTypes.CONTROL_SWITCH.footprints()) {
            PanelComponent component = new PanelComponent(1, ComponentTypes.CONTROL_SWITCH, 0, 0, size, "CS-1");
            Recorder body = new Recorder();
            new ControlSwitchModel().buildStatic(body, component);
            float red = body.meanX(QuadSink.shade(FlagState.RED, 0.22f));
            float green = body.meanX(QuadSink.shade(FlagState.GREEN, 0.22f));
            helper.assertTrue(red > component.w() / 2.0f && green < component.w() / 2.0f,
                    size.w() + "x" + size.h() + ": red lamp at " + red + " (right half), green lamp at " + green + " (left half)");
        }
        // Its handle is a bar from the shaft: at +1 it points up and to the right, at -1 up and to the left.
        helper.assertTrue(Math.sin(Math.toRadians(Poses.controlSwitchAngle(1))) > 0.5 && Math.sin(Math.toRadians(Poses.controlSwitchAngle(-1))) < -0.5,
                "the classic handle turns right for +1 and left for -1");
        // The target flag of the baked styles: red after the right (on) turn, green after the left, and a lit lamp input wins.
        helper.assertTrue(FlagState.colour(false, false, ControlSwitchData.RIGHT) == FlagState.RED
                && FlagState.colour(false, false, ControlSwitchData.LEFT) == FlagState.GREEN
                && FlagState.colour(true, false, ControlSwitchData.LEFT) == FlagState.RED
                && FlagState.colour(false, true, ControlSwitchData.RIGHT) == FlagState.GREEN, "red is on, green is off");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theRightSideIsTheOnActionAndAnOldSavedSwitchKeepsItsPosition(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z, "switch-direction", s -> {
            PanelComponent sw = s.place(ComponentTypes.CONTROL_SWITCH, 0, 0, Footprint.of(8, 12));
            ControlSwitchData data = (ControlSwitchData) sw.data();
            // A click on the right third is +1 and on the left third -1, as it has always been.
            helper.assertTrue(sw.type().clickValue(sw, sw.w() * 0.85, sw.h() * 0.5) == 1.0 && sw.type().clickValue(sw, sw.w() * 0.15, sw.h() * 0.5) == -1.0
                    && sw.type().clickValue(sw, sw.w() * 0.5, sw.h() * 0.5) == 0.0, "right third +1, left third -1, the middle 0");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, 1.0, 0), "PRESS right refused");
            helper.assertTrue(sw.output(0) == 1.0 && sw.output(1) == 0.0 && sw.output(2) == 1.0 && data.lastOperated == 1,
                    "the right position raises the close output (clockwise closes: the on command)");
            helper.assertTrue(FlagState.colour(false, false, data.lastOperated) == FlagState.RED, "and leaves the target red");
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
            helper.assertTrue(PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, -1.0, 0), "PRESS left refused");
            helper.assertTrue(sw.output(0) == -1.0 && sw.output(1) == 1.0 && sw.output(2) == 0.0 && data.lastOperated == -1,
                    "the left position raises the open output (counterclockwise opens: the off command)");
            helper.assertTrue(FlagState.colour(false, false, data.lastOperated) == FlagState.GREEN, "and leaves the target green");
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);

            // A switch saved before the rule: the same keys, a held position and the retired flag setting. It loads as it was
            // saved and sends what it sent; only where it is drawn changed.
            CompoundTag old = new CompoundTag();
            old.putBoolean("Spring", false);
            old.putString("CloseText", "STOP");
            old.putString("NormalText", "AUTO");
            old.putString("OpenText", "START");
            old.putString("RedText", "RUNNING");
            old.putString("GreenText", "STOPPED");
            old.putInt("Position", 1);
            old.putInt("LastOperated", 1);
            old.putString("FlagRed", "close");
            ControlSwitchData loaded = new ControlSwitchData();
            loaded.load(old);
            helper.assertTrue(!loaded.spring && loaded.position == 1 && loaded.lastOperated == 1 && loaded.closeText.equals("STOP")
                    && loaded.openText.equals("START") && loaded.redText.equals("RUNNING") && loaded.greenText.equals("STOPPED"),
                    "an old save keeps its position, latch and texts: " + loaded.toTag());
            PanelComponent held = new PanelComponent(7, ComponentTypes.CONTROL_SWITCH, 0, 0, Footprint.of(8, 12), "P-1");
            held.data().load(old);
            held.type().onLoaded(held);
            helper.assertTrue(held.output(0) == 1.0 && held.output(1) == 0.0 && held.output(2) == 1.0,
                    "a switch saved at +1 (START) holds the close output after loading (the right turn closes)");
            helper.assertTrue(FlagState.colour(false, false, loaded.lastOperated) == FlagState.RED, "and its target is red, whatever FlagRed it had saved");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aTurnIntoAPositionPlaysTheTurnSoundAndTheWayBackTheReturnSound(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z + 64, "switch-sounds", s -> {
            PanelComponent sw = s.place(ComponentTypes.CONTROL_SWITCH, 0, 0, Footprint.of(8, 12));
            ControlSwitchData data = (ControlSwitchData) sw.data();
            SoundEvent turn = BwrSounds.CONTROL_SWITCH_DETENT.get();
            SoundEvent back = BwrSounds.CONTROL_SWITCH_RETURN.get();
            List<SoundEvent> heard = new ArrayList<>();
            AlarmSounds.setObserver((sound, pos) -> {
                if (pos.equals(s.origin)) {
                    heard.add(sound);
                }
            });
            try {
                // Spring return: the turn, then the handle springing back.
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, 1.0, 0);
                helper.assertTrue(heard.equals(List.of(turn)), "turned to the right: the turn sound, once: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, 1.0, 0);
                helper.assertTrue(heard.equals(List.of(turn)), "a repeat of the same hold is silent: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
                helper.assertTrue(heard.equals(List.of(turn, back)), "let go: the return sound: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
                helper.assertTrue(heard.size() == 2, "a release at the middle is silent: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, -1.0, 0);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
                helper.assertTrue(heard.equals(List.of(turn, back, turn, back)), "the left turn and its return sound the same: " + heard);

                // No spring: the handle is turned back by hand, and from one side straight to the other.
                heard.clear();
                data.spring = false;
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.TURN, 1.0, 0);
                helper.assertTrue(sw.output(0) == 1.0 && heard.equals(List.of(turn)), "turned by hand to the right: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.TURN, -1.0, 0);
                helper.assertTrue(sw.output(0) == 0.0 && heard.equals(List.of(turn, back)), "turned back to the middle by hand: the return sound: " + heard);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.SET, -1.0, 0);
                PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.SET, 1.0, 0);
                helper.assertTrue(sw.output(0) == 1.0 && heard.equals(List.of(turn, back, turn, turn)), "left, then straight across to the right: two turn sounds: " + heard);
            } finally {
                AlarmSounds.setObserver(null);
            }
        });
    }

    /** Whether the point lies on the face of {@code flag} as placed (any of its triangles, edges included). */
    private static boolean onFlag(BakedPanelModel.Part flag, Placement place, float px, float py) {
        for (int f = 0; f < flag.faceCount; f++) {
            float[] x = new float[4];
            float[] y = new float[4];
            for (int c = 0; c < 4; c++) {
                x[c] = place.x(flag.corner(f, c, 0));
                y[c] = place.y(flag.corner(f, c, 1));
            }
            for (int[] t : new int[][] {{0, 1, 2}, {0, 2, 3}}) {
                double area = (x[t[1]] - x[t[0]]) * (y[t[2]] - y[t[0]]) - (x[t[2]] - x[t[0]]) * (y[t[1]] - y[t[0]]);
                if (Math.abs(area) < 1.0e-9) {
                    continue;
                }
                double u = ((x[t[1]] - px) * (y[t[2]] - py) - (x[t[2]] - px) * (y[t[1]] - py)) / area;
                double v = ((x[t[2]] - px) * (y[t[0]] - py) - (x[t[0]] - px) * (y[t[2]] - py)) / area;
                double w = 1.0 - u - v;
                if (u >= -1.0e-4 && v >= -1.0e-4 && w >= -1.0e-4) {
                    return true;
                }
            }
        }
        return false;
    }

    /**
     * The owner's rule for the GE and Westinghouse switches (2026-12-06), which have one target flag and no lamps: the flag
     * carries white CLOSE while it is red and white OPEN while it is green (nothing while it is the neutral dark), fixed, fitted
     * inside the flag's face at every size of every model of the style table.
     */
    @GameTest(template = "empty")
    public static void theTargetFlagReadsCloseWhenRedAndOpenWhenGreenInsideTheFlagInEveryStyle(GameTestHelper helper) {
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.text(FlagState.RED).equals("CLOSE")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.GREEN).equals("OPEN")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.NEUTRAL) == null, "red CLOSE, green OPEN, the neutral flag blank");
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.INK == 0xFFFFFF, "white");
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.CLOSE.equals(ControlSwitchModel.RED_LENS_TEXT)
                && dev.bwr.mod.panel.model.FlagLegend.OPEN.equals(ControlSwitchModel.GREEN_LENS_TEXT), "the same words as the classic lamp lenses");
        // what the flag shows: a red lamp input, or the last turn to the right, is red (CLOSE); green the other way
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.text(FlagState.colour(true, false, 0)).equals("CLOSE")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.colour(false, true, 0)).equals("OPEN")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.colour(false, false, ControlSwitchData.RIGHT)).equals("CLOSE")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.colour(false, false, ControlSwitchData.LEFT)).equals("OPEN")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.colour(false, false, 0)) == null, "the word follows the flag's colour");
        List<PanelStyles.Entry> rows = switchRows();
        helper.assertTrue(rows.stream().anyMatch(r -> r.style().equals(PanelStyles.GE)) && rows.stream().anyMatch(r -> r.style().equals(PanelStyles.WESTINGHOUSE)),
                "both styles are in the table");
        for (PanelStyles.Entry row : rows) {
            String id = row.models().get(0);
            BakedPanelModel model = HardwareStage.shipped(id);
            BakedPanelModel.Part flag = model.part("target");
            helper.assertTrue(flag != null && flag.role == BakedPanelModel.Role.FLAG && !flag.moving(), id + " has a fixed target flag");
            for (Footprint size : ComponentTypes.CONTROL_SWITCH.footprints()) {
                for (float aspect : new float[] {1.0f, 1.41f}) {
                    Placement place = Placement.fit(model, size.w(), size.h(), aspect);
                    String where = id + " at " + size.w() + "x" + size.h() + " row aspect " + aspect;
                    float[] box = dev.bwr.mod.panel.model.FlagLegend.box(flag, place, aspect);
                    helper.assertTrue(box != null, where + ": the engraving fits the flag");
                    float minX = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, top = -Float.MAX_VALUE;
                    for (int f = 0; f < flag.faceCount; f++) {
                        for (int c = 0; c < 4; c++) {
                            minX = Math.min(minX, place.x(flag.corner(f, c, 0)));
                            maxX = Math.max(maxX, place.x(flag.corner(f, c, 0)));
                            top = Math.max(top, flag.corner(f, c, 2) * place.scale);
                        }
                    }
                    for (int i = 0; i <= 4; i++) {
                        for (int j = 0; j <= 2; j++) {
                            float px = box[0] + box[2] * i / 4.0f;
                            float py = box[1] + box[3] * j / 2.0f;
                            helper.assertTrue(onFlag(flag, place, px, py), where + ": the engraving's point " + px + "," + py + " is on the flag");
                        }
                    }
                    helper.assertTrue(Math.abs(box[0] + box[2] / 2 - (minX + maxX) / 2) < 1.0e-3f, where + ": centred across the flag");
                    helper.assertTrue(box[2] >= 0.5f * (maxX - minX), where + ": using most of the flag's width: " + box[2] + " of " + (maxX - minX));
                    helper.assertTrue(Math.abs(box[2] / box[3] - dev.bwr.mod.panel.model.FlagLegend.TEXT_W / (dev.bwr.mod.panel.model.FlagLegend.TEXT_H * aspect)) < 1.0e-3f,
                            where + ": the box has the text's shape");
                    helper.assertTrue(box[4] >= top - 1.0e-5f, where + ": on top of the flag's face");
                }
            }
        }
        helper.succeed();
    }

    /**
     * The owner's rule for the Device (2026-12-06): a BREAKER switch (the default) reads CLOSE on red and OPEN on green, a VALVE
     * switch OPEN on red and CLOSED on green, on the classic lamps and on the target flag of every style; the words fit every
     * model's flag; the outputs are the same for both (clockwise raises "close").
     */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void aValveSwitchReadsOpenOnRedAndClosedOnGreenAndABreakerCloseAndOpenInEveryStyle(GameTestHelper helper) {
        String breaker = ControlSwitchData.DEVICE_BREAKER;
        String valve = ControlSwitchData.DEVICE_VALVE;
        helper.assertTrue(new ControlSwitchData().device.equals(breaker), "a new switch is a breaker switch");
        helper.assertTrue(ControlSwitchData.redEngraving(breaker).equals("CLOSE") && ControlSwitchData.greenEngraving(breaker).equals("OPEN"),
                "breaker lamps: red CLOSE, green OPEN");
        helper.assertTrue(ControlSwitchData.redEngraving(valve).equals("OPEN") && ControlSwitchData.greenEngraving(valve).equals("CLOSED"),
                "valve lamps: red OPEN, green CLOSED");
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.text(FlagState.RED, false).equals("CLOSE")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.GREEN, false).equals("OPEN")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.RED, true).equals("OPEN")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.GREEN, true).equals("CLOSED")
                && dev.bwr.mod.panel.model.FlagLegend.text(FlagState.NEUTRAL, true) == null, "the flag: the same words by device, blank when neutral");
        helper.assertTrue(java.util.Arrays.equals(ControlSwitchData.defaultTexts(breaker), new String[] {"CLOSE", "OPEN", "CLOSE", "OPEN"})
                && java.util.Arrays.equals(ControlSwitchData.defaultTexts(valve), new String[] {"CLOSE", "OPEN", "OPEN", "CLOSED"}),
                "default legends and captions: right CLOSE, left OPEN for both; captions red CLOSE / green OPEN on a breaker, red OPEN / green CLOSED on a valve");
        // The flag's last-operation colour follows the valve's meaning: the left turn opens it (red, OPEN), the right turn closes it.
        helper.assertTrue(FlagState.colour(false, false, ControlSwitchData.LEFT, true) == FlagState.RED
                && FlagState.colour(false, false, ControlSwitchData.RIGHT, true) == FlagState.GREEN
                && FlagState.colour(false, false, ControlSwitchData.RIGHT, false) == FlagState.RED
                && FlagState.colour(true, false, ControlSwitchData.RIGHT, true) == FlagState.RED, "a valve's flag: red after opening, green after closing; a lit lamp wins");
        // The flag's box is shaped for the longest word, CLOSED: every word fits it in every model.
        helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.TEXT_W >= 35.0f, "the box is made for CLOSED (35 font pixels)");
        for (PanelStyles.Entry row : switchRows()) {
            BakedPanelModel model = HardwareStage.shipped(row.models().get(0));
            helper.assertTrue(dev.bwr.mod.panel.model.FlagLegend.box(model.part("target"), Placement.fit(model, 8, 12), 1.0f) != null,
                    row.models().get(0) + ": the flag has room for the words");
        }
        // The outputs do not depend on the device.
        HardwareStage.run(helper, ORIGIN_X + 64, ORIGIN_Z, "switch-device", s -> {
            PanelComponent sw = s.place(ComponentTypes.CONTROL_SWITCH, 0, 0, Footprint.of(8, 12));
            ((ControlSwitchData) sw.data()).device = valve;
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, 1.0, 0);
            helper.assertTrue(sw.output(1) == 0.0 && sw.output(2) == 1.0, "a valve switch turned right raises close");
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.PRESS, -1.0, 0);
            helper.assertTrue(sw.output(1) == 1.0 && sw.output(2) == 0.0, "and turned left raises open");
            PanelOps.operate(s.player, s.origin, sw.id(), OperateAction.RELEASE, 0.0, 0);
        });
    }

    /** The Device is saved only for a valve, round-trips, an old save is a breaker, and the wrench edit moves only default captions. */
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void theDeviceRoundTripsThroughSaveAndAnOldSaveIsABreaker(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "switch-device-save", s -> {
            ControlSwitchData fresh = new ControlSwitchData();
            helper.assertTrue(!fresh.toTag().contains("Device"), "a breaker writes no Device key");
            ControlSwitchData valve = new ControlSwitchData();
            valve.device = ControlSwitchData.DEVICE_VALVE;
            CompoundTag tag = valve.toTag();
            helper.assertTrue(tag.getString("Device").equals("valve"), "a valve writes Device = valve");
            ControlSwitchData loaded = new ControlSwitchData();
            loaded.load(tag);
            helper.assertTrue(loaded.device.equals(ControlSwitchData.DEVICE_VALVE) && loaded.toTag().equals(tag), "and loads back the same");
            CompoundTag old = fresh.toTag();
            old.remove("Device");
            old.putString("RedText", "RUN");
            ControlSwitchData oldLoaded = new ControlSwitchData();
            oldLoaded.load(old);
            helper.assertTrue(oldLoaded.device.equals(ControlSwitchData.DEVICE_BREAKER) && oldLoaded.redText.equals("RUN"), "a save with no Device is a breaker, its captions kept");
            CompoundTag odd = old.copy();
            odd.putString("Device", "pump");
            ControlSwitchData unknown = new ControlSwitchData();
            unknown.load(odd);
            helper.assertTrue(unknown.device.equals(ControlSwitchData.DEVICE_BREAKER), "an unknown device is a breaker");
            // The wrench screen: Device is a setting; made a valve, a new switch's captions follow, a player's own caption stays.
            helper.assertTrue(ComponentTypes.CONTROL_SWITCH.configSchema().stream().anyMatch(f -> f.key().equals("Device")
                    && f.options().equals(ControlSwitchData.DEVICES)), "Device is in the switch's settings, breaker and valve");
            PanelComponent sw = s.place(ComponentTypes.CONTROL_SWITCH, 0, 0, Footprint.of(8, 12));
            s.wrench();
            CompoundTag config = new CompoundTag();
            config.putString("Device", "valve");
            CompoundTag edit = new CompoundTag();
            edit.put("Config", config);
            helper.assertTrue(PanelOps.configure(s.player, s.origin, sw.id(), edit), "the edit is taken");
            ControlSwitchData data = (ControlSwitchData) sw.data();
            helper.assertTrue(data.device.equals("valve") && data.redText.equals("OPEN") && data.greenText.equals("CLOSED")
                    && data.openText.equals("CLOSE") && data.closeText.equals("OPEN"), "made a valve: red OPEN, green CLOSED: " + data.toTag());
            config = new CompoundTag();
            config.putString("Device", "breaker");
            config.putString("GreenText", "SHUT");
            edit = new CompoundTag();
            edit.put("Config", config);
            PanelOps.configure(s.player, s.origin, sw.id(), edit);
            helper.assertTrue(data.device.equals("breaker") && data.redText.equals("CLOSE") && data.greenText.equals("SHUT"),
                    "back to a breaker: the default red caption follows, the caption the player typed stays: " + data.toTag());
        });
    }

    /** The corners of the quads of colour {@code rgb}: {minX, minY, maxX, maxY}, or null when there are none. */
    private static float[] bounds(Recorder recorder, int rgb) {
        float[] b = null;
        for (int q = 0; q < recorder.quads.size(); q++) {
            if (recorder.colours.get(q) != rgb) {
                continue;
            }
            float[] c = recorder.quads.get(q);
            for (int i = 0; i < 12; i += 3) {
                if (b == null) {
                    b = new float[] {c[i], c[i + 1], c[i], c[i + 1]};
                }
                b[0] = Math.min(b[0], c[i]);
                b[1] = Math.min(b[1], c[i + 1]);
                b[2] = Math.max(b[2], c[i]);
                b[3] = Math.max(b[3], c[i + 1]);
            }
        }
        return b;
    }

    /**
     * The owner's rule for the lamps of the switch itself (2026-12-06): the red lamp's lens is engraved CLOSE and the green one's OPEN, in
     * white, uppercase, fixed (no setting can change it), and the engraving is fitted inside its own lens at every size of the switch.
     */
    @GameTest(template = "empty")
    public static void theRedLampLensReadsCloseAndTheGreenOneOpenInWhiteInsideTheLensAtEverySize(GameTestHelper helper) {
        helper.assertTrue(ControlSwitchModel.RED_LENS_TEXT.equals("CLOSE") && ControlSwitchModel.GREEN_LENS_TEXT.equals("OPEN"),
                "red reads CLOSE and green OPEN: " + ControlSwitchModel.RED_LENS_TEXT + " / " + ControlSwitchModel.GREEN_LENS_TEXT);
        helper.assertTrue(ControlSwitchModel.RED_LENS_TEXT.equals(ControlSwitchModel.RED_LENS_TEXT.toUpperCase(java.util.Locale.ROOT))
                && ControlSwitchModel.GREEN_LENS_TEXT.equals(ControlSwitchModel.GREEN_LENS_TEXT.toUpperCase(java.util.Locale.ROOT)), "uppercase");
        helper.assertTrue(ControlSwitchModel.LENS_INK == 0xFFFFFF, "white: " + Integer.toHexString(ControlSwitchModel.LENS_INK));
        helper.assertTrue(ComponentTypes.CONTROL_SWITCH.configSchema().stream().noneMatch(field -> {
            String key = field.key().toLowerCase(java.util.Locale.ROOT);
            return key.contains("lens") || key.contains("engrav");
        }), "no setting changes the lens engraving");
        for (Footprint size : ComponentTypes.CONTROL_SWITCH.footprints()) {
            PanelComponent component = new PanelComponent(1, ComponentTypes.CONTROL_SWITCH, 0, 0, size, "CS-1");
            Recorder body = new Recorder();
            new ControlSwitchModel().buildStatic(body, component);
            float[] red = bounds(body, QuadSink.shade(FlagState.RED, 0.22f));
            float[] green = bounds(body, QuadSink.shade(FlagState.GREEN, 0.22f));
            helper.assertTrue(red != null && green != null, size.w() + "x" + size.h() + ": both lenses are drawn");
            float lamp = red[2] - red[0];
            float[][] lenses = {red, green};
            float[] centres = {component.w() * ControlSwitchModel.RED_X, component.w() * ControlSwitchModel.GREEN_X};
            for (int i = 0; i < 2; i++) {
                float[] lens = lenses[i];
                float[] box = ControlSwitchModel.lensTextBox(centres[i], lens[1], lamp);
                float eps = 1.0e-4f;
                helper.assertTrue(box[0] >= lens[0] - eps && box[1] >= lens[1] - eps && box[0] + box[2] <= lens[2] + eps
                                && box[1] + box[3] <= lens[3] + eps,
                        size.w() + "x" + size.h() + ": the " + (i == 0 ? "red" : "green") + " lens's engraving is inside its lens");
                helper.assertTrue(Math.abs(box[0] + box[2] / 2 - (lens[0] + lens[2]) / 2) < 1.0e-3f
                                && box[2] >= 0.6f * lamp && box[3] >= 0.6f * lamp,
                        size.w() + "x" + size.h() + ": centred on the lens and using most of it: " + box[2] + " of " + lamp);
            }
        }
        helper.succeed();
    }
}
