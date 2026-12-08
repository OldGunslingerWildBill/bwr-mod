package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelGroup;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.AnnunciatorBoxes;
import dev.bwr.mod.panel.client.ComponentModel;
import dev.bwr.mod.panel.client.ComponentModels;
import dev.bwr.mod.panel.client.RenderCache;
import dev.bwr.mod.panel.component.AnnunciatorControlData;
import dev.bwr.mod.panel.component.AnnunciatorControlType;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.ComponentItem;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.ConfigSchema;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.OperateAction;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.AnnunciatorBox;
import dev.bwr.mod.panel.model.AnnunciatorLayout;
import dev.bwr.mod.panel.model.TextFade;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;

/**
 * The annunciator box restyle and the distance fade of panel text: the edge detection that makes touching windows one
 * grouped box ({@link AnnunciatorBox}, a pure function), how it is read from a panel group, the four line legend layout
 * ({@link AnnunciatorLayout}), the window colours, the annunciator control module's momentary outputs and what they do,
 * and the fade function ({@link TextFade}) with its no-flicker blend.
 *
 * <p>World fixtures at 142_300 / 143_700 (see {@link HardwareStage}).
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class AnnunciatorBoxTests {
    private AnnunciatorBoxTests() {
    }

    static final int ORIGIN_X = 142_300;
    static final int ORIGIN_Z = 143_700;

    private static AnnunciatorBox.Rect r(int x, int y, int w, int h) {
        return new AnnunciatorBox.Rect(x, y, w, h);
    }

    private static boolean has(int word, int bits) {
        return (word & bits) == bits;
    }

    // ---- edge detection (pure)

    @GameTest(template = "empty")
    public static void aLoneWindowHasNoJoinedSides(GameTestHelper helper) {
        int[] edges = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(5, 5, 12, 8)});
        helper.assertTrue(edges.length == 1 && edges[0] == 0, "a lone window keeps its whole frame: " + edges[0]);
        helper.assertTrue(AnnunciatorBox.edges(new AnnunciatorBox.Rect[0]).length == 0, "no windows, no edges");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aBlockOfRealSizeWindowsIsOneBoxWithAFrameOnlyOnTheOutside(GameTestHelper helper) {
        // 4 x 3 windows of 1 x 1 cell, touching, at an offset that straddles a block boundary (columns 14..17).
        AnnunciatorBox.Rect[] rects = new AnnunciatorBox.Rect[12];
        for (int i = 0; i < 12; i++) {
            rects[i] = r(14 + i % 4, 3 + i / 4, 1, 1);
        }
        int[] edges = AnnunciatorBox.edges(rects);
        for (int i = 0; i < 12; i++) {
            int column = i % 4;
            int row = i / 4;
            int expect = (column > 0 ? AnnunciatorBox.LEFT : 0) | (column < 3 ? AnnunciatorBox.RIGHT : 0)
                    | (row > 0 ? AnnunciatorBox.TOP : 0) | (row < 2 ? AnnunciatorBox.BOTTOM : 0);
            helper.assertTrue(edges[i] == expect, "window " + column + "," + row + " joins " + Integer.toBinaryString(expect)
                    + " but reads " + Integer.toBinaryString(edges[i]));
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aGapOrAnotherPartBreaksTheBoxAndAnLShapeHasAnInsideCorner(GameTestHelper helper) {
        // Two windows with a one cell gap are two boxes.
        int[] apart = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(0, 0, 2, 2), r(3, 0, 2, 2)});
        helper.assertTrue(apart[0] == 0 && apart[1] == 0, "a gap of one cell is not a box: " + apart[0] + "," + apart[1]);
        // An L: the corner window touches the one on its right and the one below, and no window is diagonal to it.
        int[] l = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(0, 0, 1, 1), r(1, 0, 1, 1), r(0, 1, 1, 1)});
        helper.assertTrue(l[0] == (AnnunciatorBox.RIGHT | AnnunciatorBox.BOTTOM | AnnunciatorBox.NOTCH_BOTTOM_RIGHT),
                "the corner of the L has an inside corner: " + l[0]);
        helper.assertTrue(l[1] == AnnunciatorBox.LEFT && l[2] == AnnunciatorBox.TOP, "the arms of the L join the corner only");
        // Fill the diagonal and the inside corner is gone.
        int[] square = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(0, 0, 1, 1), r(1, 0, 1, 1), r(0, 1, 1, 1), r(1, 1, 1, 1)});
        helper.assertTrue(square[0] == (AnnunciatorBox.RIGHT | AnnunciatorBox.BOTTOM), "a filled square has no inside corner: " + square[0]);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void aSideIsJoinedOnlyWhereTheWholeSideIsCoveredAndSizesMix(GameTestHelper helper) {
        // A big window with two small ones along its right side: half covered is not joined, fully covered is.
        int[] half = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(0, 0, 4, 4), r(4, 0, 2, 2)});
        helper.assertTrue(!has(half[0], AnnunciatorBox.RIGHT) && has(half[1], AnnunciatorBox.LEFT) && !has(half[1], AnnunciatorBox.BOTTOM),
                "a window half covered along its side keeps its frame there: " + half[0] + "," + half[1]);
        int[] full = AnnunciatorBox.edges(new AnnunciatorBox.Rect[] {r(0, 0, 4, 4), r(4, 0, 2, 2), r(4, 2, 2, 2)});
        helper.assertTrue(has(full[0], AnnunciatorBox.RIGHT) && has(full[1], AnnunciatorBox.LEFT | AnnunciatorBox.BOTTOM)
                && has(full[2], AnnunciatorBox.LEFT | AnnunciatorBox.TOP), "two small windows cover the big one's side: " + full[0]);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void insetsLeaveAHairGapBetweenWindowsAndTheFrameOnTheOutside(GameTestHelper helper) {
        for (float[] size : new float[][] {{1, 1}, {2, 2}, {12, 8}, {16, 12}}) {
            float w = size[0];
            float h = size[1];
            float[] lone = AnnunciatorBox.insets(0, w, h);
            float[] joined = AnnunciatorBox.insets(AnnunciatorBox.SIDES, w, h);
            for (int side = 0; side < 4; side++) {
                helper.assertTrue(lone[side] > joined[side], w + "x" + h + ": the frame is wider than half the gap on side " + side);
                helper.assertTrue(Math.abs(lone[side] - AnnunciatorBox.frame(w, h)) < 1.0e-6f
                        && Math.abs(joined[side] * 2.0f - AnnunciatorBox.gap(w, h)) < 1.0e-6f, "frame and half gap as defined");
            }
            helper.assertTrue(AnnunciatorBox.gap(w, h) <= 0.5f && AnnunciatorBox.gap(w, h) >= 0.06f, w + "x" + h + ": the gap is thin");
            // The tile never closes up, however small the window.
            helper.assertTrue(w - lone[0] - lone[2] > 0.5f * w && h - lone[1] - lone[3] > 0.5f * h, w + "x" + h + ": a lone tile fills most of the window");
        }
        helper.succeed();
    }

    // ---- reading the box off a panel group

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void windowsInTwoBlocksOfOneGroupAreOneBoxAndTheMeshFollowsIt(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X, ORIGIN_Z, "ab-group", s -> {
            BlockPos other = s.origin.east();
            s.level.setBlock(other, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                    .setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            PanelGroup group = s.be().group();
            helper.assertTrue(group != null && group.members().size() == 2, "the two blocks are one group");
            boolean originIsLeft = group.columnOf(s.origin) < group.columnOf(other);
            BlockPos left = originIsLeft ? s.origin : other;
            BlockPos right = originIsLeft ? other : s.origin;
            PanelComponent a = PanelOps.placeDirect(s.level, left, 15, 4, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
            PanelComponent b = PanelOps.placeDirect(s.level, right, 0, 4, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
            PanelComponent below = PanelOps.placeDirect(s.level, left, 15, 5, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
            helper.assertTrue(a != null && b != null && below != null, "windows placed");
            ComponentModel model = ComponentModels.get(ComponentTypes.ANNUNCIATOR.id());
            PanelBlockEntity leftBe = (PanelBlockEntity) s.level.getBlockEntity(left);
            AnnunciatorBoxes.refresh(leftBe, 1.0f);
            RenderCache ca = RenderCache.of(a);
            RenderCache cb = RenderCache.of(b);
            RenderCache cBelow = RenderCache.of(below);
            helper.assertTrue(has(ca.boxEdges, AnnunciatorBox.RIGHT | AnnunciatorBox.BOTTOM) && !has(ca.boxEdges, AnnunciatorBox.LEFT),
                    "a window at the right edge of a block joins the one in the next block: " + ca.boxEdges);
            helper.assertTrue(cb.boxEdges == AnnunciatorBox.LEFT, "and it joins back: " + cb.boxEdges);
            helper.assertTrue(cBelow.boxEdges == AnnunciatorBox.TOP, "the window below joins upwards only: " + cBelow.boxEdges);
            long before = model.staticKey(a);
            // Remove the neighbour: the next scan of the group drops the joined side, and the mesh key follows.
            s.wrench();
            helper.assertTrue(PanelOps.remove(s.player, right, b.id()), "the neighbour is removed");
            AnnunciatorBoxes.refresh(leftBe, 2.0f);
            helper.assertTrue(!has(ca.boxEdges, AnnunciatorBox.RIGHT) && model.staticKey(a) != before,
                    "with the neighbour gone the side is open again and the mesh is rebuilt: " + ca.boxEdges);
        });
    }

    // ---- the legend sits on its window

    /**
     * The owner's report: legends hovered in front of the tiles. The legend's elevation must be a hair above the face it is
     * printed on, at every window size (the small ones scale their elevation, the text must scale with it) and on every
     * panel frame (vertical, sloped, the duplex header): measured as the world distance between the point of the legend and
     * the point of the lit face above the same cell, through the real model layout and the real frames.
     */
    @GameTest(template = "empty")
    public static void legendsSitAHairAboveTheirWindowAtEverySizeAndOnEveryPanelFrame(GameTestHelper helper) {
        List<String> failures = new ArrayList<>();
        double epsilonBlocks = AnnunciatorBox.TEXT_EPSILON / 16.0 + 1.0e-9;
        ComponentModel model = ComponentModels.get(ComponentTypes.ANNUNCIATOR.id());
        int checked = 0;
        for (dev.bwr.mod.panel.PanelType type : dev.bwr.mod.panel.PanelType.values()) {
            var frame = dev.bwr.mod.panel.PanelGeometry.frame(type, net.minecraft.core.Direction.NORTH);
            for (Footprint size : ComponentTypes.ANNUNCIATOR.footprints()) {
                PanelComponent window = new PanelComponent(1, ComponentTypes.ANNUNCIATOR, 0, 0, size, "");
                AnnunciatorData data = (AnnunciatorData) window.data();
                data.line1 = "RPV";
                data.line2 = "LEVEL";
                data.line3 = "LOW";
                float factor = dev.bwr.mod.panel.model.Placement.elevationFactor(size.w(), size.h());
                float faceZ = dev.bwr.mod.panel.model.Placement.fit(size.w(), size.h(), size.w(), size.h(), (float) frame.vLength)
                        .withElevation(factor).z(AnnunciatorBox.LIT_Z);
                for (var item : model.textLayout(window, (float) frame.vLength)) {
                    double u = item.x();
                    double v = item.y();
                    double dx = frame.x(u, v, item.z()) - frame.x(u, v, faceZ);
                    double dy = frame.y(u, v, item.z()) - frame.y(u, v, faceZ);
                    double dz = frame.z(u, v, item.z()) - frame.z(u, v, faceZ);
                    double distance = Math.sqrt(dx * dx + dy * dy + dz * dz);
                    boolean above = item.z() > faceZ;
                    checked++;
                    if (!above || distance > epsilonBlocks * factor) {
                        failures.add(type + " " + size + ": legend " + item.text() + " stands " + (above ? "" : "BELOW and ")
                                + distance + " blocks from the face (at most " + epsilonBlocks * factor + ")");
                    }
                }
            }
        }
        helper.assertTrue(checked >= 7 * 4 * 3, "the loop looked at every size and frame: " + checked);
        helper.assertTrue(failures.isEmpty(), failures.size() + " legends float: " + failures.subList(0, Math.min(5, failures.size())));
        // The legend also clears the flag and the face under it, and lies under the bezel pieces.
        helper.assertTrue(AnnunciatorBox.TEXT_Z > AnnunciatorBox.LIT_Z && AnnunciatorBox.TEXT_Z > AnnunciatorBox.FLAG_Z
                && AnnunciatorBox.TEXT_Z < AnnunciatorBox.LIP_Z, "the legend is on top of the face and flag, under the bezel lip");
        helper.succeed();
    }

    // ---- legend layout (pure)

    private static final int[][] LINE_WIDTHS = {{30}, {30, 22}, {66, 40, 12}, {66, 66, 66, 66}, {6, 6, 6, 6}, {1}, {72, 5, 61, 44}};

    @GameTest(template = "empty")
    public static void legendsOfOneToFourLinesFitCentredInTheTileAtEverySize(GameTestHelper helper) {
        List<String> failures = new ArrayList<>();
        int[][] sizes = {{1, 1}, {2, 2}, {12, 8}, {16, 12}, {4, 3}, {1, 2}, {3, 1}};
        for (int[] size : sizes) {
            for (int edges : new int[] {0, AnnunciatorBox.SIDES, AnnunciatorBox.LEFT | AnnunciatorBox.TOP}) {
                for (float aspect : new float[] {1.0f, 1.41f}) {
                    float[] in = AnnunciatorBox.insets(edges, size[0], size[1]);
                    for (int[] widths : LINE_WIDTHS) {
                        AnnunciatorLayout.Fit fit = AnnunciatorLayout.fit(size[0], size[1], in, widths, aspect);
                        String at = size[0] + "x" + size[1] + " edges " + edges + " aspect " + aspect + " lines " + widths.length;
                        if (fit.lines() != widths.length || !(fit.scale() > 0.0f)) {
                            failures.add(at + ": " + fit.lines() + " lines at scale " + fit.scale());
                            continue;
                        }
                        float tileL = in[0];
                        float tileR = size[0] - in[2];
                        float tileT = in[1];
                        float tileB = size[1] - in[3];
                        float eps = 1.0e-4f;
                        for (int i = 0; i < fit.lines(); i++) {
                            float left = fit.x()[i];
                            float right = left + widths[i] * fit.scale();
                            float top = fit.y()[i];
                            float bottom = top + AnnunciatorLayout.LINE_PIXELS * fit.scale() * aspect;
                            if (left < tileL - eps || right > tileR + eps || top < tileT - eps || bottom > tileB + eps) {
                                failures.add(at + ": line " + i + " [" + left + ".." + right + ", " + top + ".." + bottom
                                        + "] leaves the tile [" + tileL + ".." + tileR + ", " + tileT + ".." + tileB + "]");
                            }
                            if (Math.abs((left + right) / 2.0f - (tileL + tileR) / 2.0f) > eps) {
                                failures.add(at + ": line " + i + " is not centred");
                            }
                            if (i > 0 && fit.y()[i] < fit.y()[i - 1] + fit.lineHeight() * 0.999f) {
                                failures.add(at + ": line " + i + " overlaps the line above");
                            }
                        }
                        float used = fit.y()[fit.lines() - 1] + fit.lineHeight() - fit.y()[0];
                        float freeAbove = fit.y()[0] - tileT;
                        float freeBelow = tileB - (fit.y()[0] + used);
                        if (Math.abs(freeAbove - freeBelow) > eps) {
                            failures.add(at + ": the legend is not centred down the tile");
                        }
                    }
                }
            }
        }
        helper.assertTrue(failures.isEmpty(), failures.size() + " layouts do not fit: " + failures.subList(0, Math.min(6, failures.size())));
        // More than four lines are not placed.
        helper.assertTrue(AnnunciatorLayout.fit(12, 8, AnnunciatorBox.insets(0, 12, 8), new int[] {10, 10, 10, 10, 10, 10}, 1.0f).lines()
                == AnnunciatorLayout.MAX_LINES, "at most four lines");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void windowColoursAreDarkOffAndBrightLitWithLettersThatContrast(GameTestHelper helper) {
        int white = 0xFFF6D8;
        int amber = 0xFFB000;
        int red = 0xFF4A32;
        for (int color : new int[] {white, amber, red}) {
            int off = AnnunciatorLayout.offBody(color);
            helper.assertTrue(AnnunciatorLayout.luma(off) < AnnunciatorLayout.luma(color), Integer.toHexString(color) + ": dim when off");
            float bodyLit = AnnunciatorLayout.luma(color);
            float bodyOff = AnnunciatorLayout.luma(off);
            float inkLit = AnnunciatorLayout.luma(AnnunciatorLayout.ink(color, true));
            float inkOff = AnnunciatorLayout.luma(AnnunciatorLayout.ink(color, false));
            helper.assertTrue(Math.abs(inkLit - bodyLit) > 0.3f, Integer.toHexString(color) + ": lit lettering contrasts with the lit tile");
            helper.assertTrue(Math.abs(inkOff - bodyOff) > 0.15f, Integer.toHexString(color) + ": off lettering still reads on the dim tile");
        }
        helper.assertTrue(AnnunciatorLayout.lightBody(white) && AnnunciatorLayout.lightBody(amber) && !AnnunciatorLayout.lightBody(red),
                "white and amber take dark lettering, red takes light");
        helper.assertTrue(AnnunciatorLayout.luma(AnnunciatorLayout.ink(red, true)) > AnnunciatorLayout.luma(AnnunciatorLayout.ink(red, false)),
                "red lettering is brighter lit than off");
        helper.succeed();
    }

    // ---- data

    @GameTest(template = "empty")
    public static void fourLegendLinesAreSavedOnlyWhenUsedAndOldSavesLoad(GameTestHelper helper) {
        AnnunciatorData plain = new AnnunciatorData();
        plain.line1 = "RPV LEVEL";
        plain.line2 = "LOW";
        CompoundTag tag = new CompoundTag();
        plain.save(tag);
        helper.assertTrue(!tag.contains("Line3") && !tag.contains("Line4"), "two lines save exactly what they always did: " + tag);
        AnnunciatorData four = new AnnunciatorData();
        four.line1 = "A";
        four.line3 = "C";
        four.line4 = "D";
        CompoundTag fourTag = new CompoundTag();
        four.save(fourTag);
        AnnunciatorData loaded = new AnnunciatorData();
        loaded.load(fourTag);
        helper.assertTrue(loaded.line3.equals("C") && loaded.line4.equals("D") && loaded.line2.isEmpty(), "lines 3 and 4 round trip");
        helper.assertTrue(java.util.Arrays.equals(loaded.legend(), new String[] {"A", "C", "D"}), "the legend is the non-empty lines in order");
        AnnunciatorData old = new AnnunciatorData();
        old.load(tag);
        helper.assertTrue(old.line3.isEmpty() && old.line4.isEmpty() && old.line1.equals("RPV LEVEL"), "an old save loads with empty lines 3 and 4");
        // The wrench schema takes the new lines like the others.
        CompoundTag edit = new CompoundTag();
        edit.putString("Line3", "THIRD");
        edit.putString("Line4", "x".repeat(40));
        CompoundTag merged = ConfigSchema.merge(ComponentTypes.ANNUNCIATOR.configSchema(), new CompoundTag(), edit);
        helper.assertTrue(merged.getString("Line3").equals("THIRD") && merged.getString("Line4").length() == AnnunciatorData.MAX_TEXT,
                "lines 3 and 4 are config fields, cut to the same length as the others");
        helper.succeed();
    }

    // ---- the control module

    private static PanelComponent window(HardwareStage s, int x, int y, int group) {
        PanelComponent w = s.place(ComponentTypes.ANNUNCIATOR, x, y, Footprint.of(1, 1));
        AnnunciatorData data = (AnnunciatorData) w.data();
        data.group = group;
        s.be().setInput(w, 0, 0.0);
        return w;
    }

    private static AnnunciatorLogic.Display display(PanelComponent w) {
        return ((AnnunciatorData) w.data()).logic.display();
    }

    @GameTest(template = "empty")
    public static void controlModuleIsRegisteredWithFourMomentaryOutputs(GameTestHelper helper) {
        var type = ComponentTypes.ANNUNCIATOR_CONTROL;
        helper.assertTrue(ComponentTypes.get(type.id()) == type && type.id().getPath().equals("annunciator_control"), "registered");
        helper.assertTrue(BwrItems.ANNUNCIATOR_CONTROL.get() instanceof ComponentItem item && item.type() == type, "its item places it");
        var outputs = type.outputPorts(type.createData());
        helper.assertTrue(outputs.size() == 4 && outputs.get(0).key().equals("ack") && outputs.get(1).key().equals("reset")
                && outputs.get(2).key().equals("silence") && outputs.get(3).key().equals("test"), "outputs: ack, reset, silence, test");
        helper.assertTrue(type.inputPorts(type.createData()).isEmpty() && type.isInteractive() && type.holdable(), "held like a pushbutton, no inputs");
        helper.assertTrue(type.footprints().get(type.realDefaultIndex()).equals(Footprint.of(32, 8)) && type.footprints().contains(Footprint.of(2, 1)),
                "a new item is 32 x 8 cells (alpha.60 size table; the real size 2 x 1 stays on the list, retired)");
        // A click picks the quarter of the face it lands on.
        for (double width : new double[] {2, 4, 24}) {
            helper.assertTrue(AnnunciatorControlType.buttonAt(width, 0.01) == 0 && AnnunciatorControlType.buttonAt(width, width * 0.3) == 1
                    && AnnunciatorControlType.buttonAt(width, width * 0.6) == 2 && AnnunciatorControlType.buttonAt(width, width * 0.99) == 3
                    && AnnunciatorControlType.buttonAt(width, -3) == 0 && AnnunciatorControlType.buttonAt(width, width + 5) == 3,
                    "button under a click at width " + width);
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void controlModuleAcksAndResetsItsGroupAndNothingElseHappensByItself(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 64, ORIGIN_Z, "ab-module", s -> {
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 8, Footprint.of(2, 1));
            PanelComponent g1 = window(s, 0, 0, 1);
            PanelComponent g1manual = window(s, 1, 0, 1);
            ((AnnunciatorData) g1manual.data()).resetMode = AnnunciatorData.RESET_MANUAL;
            ((AnnunciatorData) g1manual.data()).logic.setManualReset(true);
            PanelComponent g2 = window(s, 2, 0, 2);
            for (PanelComponent w : List.of(g1, g1manual, g2)) {
                s.be().setInput(w, 0, 1.0); // above the 0.5 setpoint: alarm
            }
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.FLASH && display(g2) == AnnunciatorLogic.Display.FLASH, "all flash");

            // Pressing with the module on its default group acknowledges group 1 only, on the press.
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK), "ACK pressed");
            helper.assertTrue(module.output(AnnunciatorControlType.ACK) == 1.0 && module.output(1) == 0.0 && module.output(2) == 0.0
                    && module.output(3) == 0.0, "only the ACK output is high");
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.STEADY && display(g1manual) == AnnunciatorLogic.Display.STEADY
                    && display(g2) == AnnunciatorLogic.Display.FLASH, "group 1 acknowledged, group 2 untouched");
            // Holding it (the client repeats PRESS) is not another acknowledge: a window that alarms now stays flashing.
            s.be().setInput(g1, 0, 0.0);
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.RINGBACK, "cleared and acknowledged rings back");
            s.be().setInput(g1, 0, 1.0);
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.FLASH, "a new alarm flashes");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK);
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.FLASH, "a repeat of the held press is not a new acknowledge");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0) && module.output(0) == 0.0,
                    "released: the output drops");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.STEADY, "pressed again, acknowledged");

            // RESET: the manual window, acknowledged and cleared, stays steady until RESET.
            s.be().setInput(g1manual, 0, 0.0);
            helper.assertTrue(display(g1manual) == AnnunciatorLogic.Display.RINGBACK, "a manual reset window rings back when cleared");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(display(g1manual) == AnnunciatorLogic.Display.STEADY, "acknowledged, it stays steady until RESET");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.RESET)
                    && module.output(AnnunciatorControlType.RESET) == 1.0, "RESET pressed");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(display(g1manual) == AnnunciatorLogic.Display.OFF, "RESET clears it");
            helper.assertTrue(display(g1) == AnnunciatorLogic.Display.STEADY, "RESET never silences an alarm that is still there");
            helper.assertTrue(display(g2) == AnnunciatorLogic.Display.FLASH, "group 2 still alarming and unacknowledged");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void silenceAndTestDoNothingToTheAlarmSequenceAndTheModuleHoldsOneButtonAtATime(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 128, ORIGIN_Z, "ab-silence", s -> {
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 8, Footprint.of(4, 2));
            PanelComponent flashing = window(s, 0, 0, 1);
            PanelComponent dark = window(s, 1, 0, 1);
            s.be().setInput(flashing, 0, 1.0);
            for (int button : new int[] {AnnunciatorControlType.SILENCE, AnnunciatorControlType.TEST}) {
                helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, button)
                        && module.output(button) == 1.0, "button " + button + " held");
                helper.assertTrue(display(flashing) == AnnunciatorLogic.Display.FLASH
                        && display(dark) == (button == AnnunciatorControlType.TEST ? AnnunciatorLogic.Display.FLASH : AnnunciatorLogic.Display.OFF)
                        && ((AnnunciatorData) flashing.data()).logic.stateId() == AnnunciatorLogic.State.ALARM.ordinal(),
                        "button " + button + " changes no alarm state except that TEST trips the dark window");
                helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0) && module.output(button) == 0.0,
                        "released");
            }
            // Sliding from one button to another lets the first go.
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.SILENCE);
            helper.assertTrue(module.output(AnnunciatorControlType.TEST) == 0.0 && module.output(AnnunciatorControlType.SILENCE) == 1.0,
                    "only one button is held at a time");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            // A value that is not a button is clamped to a real one, a NaN is refused.
            helper.assertTrue(!PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, Double.NaN)
                    && module.output(0) == 0.0 && module.output(1) == 0.0 && module.output(2) == 0.0 && module.output(3) == 0.0,
                    "a press with no button is refused and nothing is held");
            // TEST lights the lamps of its group on the client: the scan reads the held output.
            RenderCache cache = RenderCache.of(dark);
            AnnunciatorBoxes.refresh(s.be(), 1.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(cache, 1), "no lamp test while nothing is held");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST);
            AnnunciatorBoxes.refresh(s.be(), 2.0f);
            helper.assertTrue(AnnunciatorBoxes.testing(cache, 1) && AnnunciatorBoxes.testing(cache, 2), "TEST held: every group is under test, whatever the module's group");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            AnnunciatorBoxes.refresh(s.be(), 3.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(cache, 1), "released: the lamp test ends");
            helper.assertTrue(display(dark) == AnnunciatorLogic.Display.FLASH, "and the window stays in the alarm TEST put it in");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 300)
    public static void controlModuleGroupIsConfigurableAndSavedOnlyWhenNotTheDefault(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 192, ORIGIN_Z, "ab-save", s -> {
            PanelComponent module = s.place(ComponentTypes.ANNUNCIATOR_CONTROL, 0, 8, Footprint.of(2, 1));
            AnnunciatorControlData data = (AnnunciatorControlData) module.data();
            helper.assertTrue(data.toTag().isEmpty(), "a module at the defaults saves nothing: " + data.toTag());
            PanelComponent g2 = window(s, 0, 0, 2);
            s.be().setInput(g2, 0, 1.0);
            s.wrench();
            CompoundTag config = new CompoundTag();
            config.putInt("AnnGroup", 2);
            CompoundTag edit = new CompoundTag();
            edit.put("Config", config);
            helper.assertTrue(PanelOps.configure(s.player, s.origin, module.id(), edit) && data.group == 2, "group 2 configured");
            helper.assertTrue(data.toTag().getInt("AnnGroup") == 2, "saved when not 1");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.ACK);
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            helper.assertTrue(display(g2) == AnnunciatorLogic.Display.STEADY, "it acknowledges the group it is set to");
            AnnunciatorControlData loaded = new AnnunciatorControlData();
            loaded.load(new CompoundTag());
            helper.assertTrue(loaded.group == 1, "an old tag with nothing loads as group 1");
        });
    }

    // ---- the distance fade (pure)

    @GameTest(template = "empty")
    public static void textFadesFromFullToNothingAndAStripTakesOver(GameTestHelper helper) {
        helper.assertTrue(TextFade.textAlpha(TextFade.FULL_PX) == 1.0f && TextFade.textAlpha(40.0f) == 1.0f, "full size text is untouched");
        helper.assertTrue(TextFade.textAlpha(TextFade.GONE_PX) == 0.0f && TextFade.textAlpha(0.0f) == 0.0f, "tiny text is gone");
        helper.assertTrue(TextFade.stripAlpha(TextFade.FULL_PX) == 0.0f && TextFade.stripAlpha(40.0f) == 0.0f, "no strip over readable text");
        helper.assertTrue(TextFade.stripAlpha(TextFade.GONE_PX) > 0.3f, "the strip is nearly full where the text has gone: " + TextFade.stripAlpha(TextFade.GONE_PX));
        helper.assertTrue(TextFade.stripAlpha(0.0f) == 0.0f && TextFade.stripAlpha(0.1f) < 0.05f, "and ink under a fraction of a pixel is not drawn");
        float peak = 0.0f;
        for (float px = 0.0f; px <= 6.0f; px += 0.01f) {
            peak = Math.max(peak, TextFade.stripAlpha(px));
        }
        helper.assertTrue(peak <= TextFade.STRIP_ALPHA + 1.0e-6f && peak > 0.4f, "the strip is a soft grey, never solid: " + peak);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theFadeHasNoFlickerBandBecauseItIsContinuousAndMonotonic(GameTestHelper helper) {
        // Walk away from a real size legend (a 7 pixel cap of 0.16 cells) in steps of a centimetre: no step may jump.
        float capCells = 0.16f;
        float focal = 540.0f * 1.43f; // 1080p, field of view 70
        float prevText = 2.0f;
        float prevStrip = 2.0f;
        float maxStep = 0.0f;
        float lastCap = Float.MAX_VALUE;
        for (float d = 0.3f; d <= 60.0f; d += 0.01f) {
            float cap = TextFade.capPixels(capCells, focal, d);
            helper.assertTrue(cap <= lastCap, "the glyph shrinks with distance");
            lastCap = cap;
            float text = TextFade.textAlpha(cap);
            float strip = TextFade.stripAlpha(cap);
            if (prevText <= 1.0f) {
                helper.assertTrue(text <= prevText + 1.0e-6f, "text only fades as you walk away, at " + d);
                maxStep = Math.max(maxStep, Math.max(Math.abs(text - prevText), Math.abs(strip - prevStrip)));
            }
            prevText = text;
            prevStrip = strip;
        }
        helper.assertTrue(maxStep < 0.03f, "the largest change of either opacity between two steps of 1 cm is " + maxStep);
        // The same walk the other way gives the same values: nothing remembers which way you came (no hysteresis to stick).
        for (float cap = 0.0f; cap <= 8.0f; cap += 0.05f) {
            helper.assertTrue(TextFade.textAlpha(cap) == TextFade.textAlpha(cap) && TextFade.textAlpha(cap + 0.05f) >= TextFade.textAlpha(cap),
                    "monotonic at " + cap);
        }
        // Halving the distance doubles the size on the screen.
        helper.assertTrue(Math.abs(TextFade.capPixels(1.0f, focal, 4.0f) - 2.0f * TextFade.capPixels(1.0f, focal, 8.0f)) < 1.0e-3f,
                "size falls as one over the distance");
        // A real size legend (7 pixel cap of a 4 line window, 0.16 cells) is readable at arm's length and a strip from across the room.
        helper.assertTrue(TextFade.textAlpha(TextFade.capPixels(capCells, focal, 1.0f)) == 1.0f
                && TextFade.textAlpha(TextFade.capPixels(capCells, focal, 12.0f)) == 0.0f, "readable near, a strip far");
        helper.succeed();
    }

    /** alpha.66: TEST held on a desk module flashes the windows of every group on a connected header strip, on the client's view, and changes none. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void testHeldOnTheDeskPutsEveryGroupOfAConnectedHeaderStripUnderTest(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 320, ORIGIN_Z, "ab-test-all", s -> {
            BlockPos strip = s.origin.above();
            BlockPos apart = s.origin.east(3);
            s.level.setBlock(s.origin, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(strip, BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(apart, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            PanelBlockEntity deskBe = (PanelBlockEntity) s.level.getBlockEntity(s.origin);
            PanelBlockEntity stripBe = (PanelBlockEntity) s.level.getBlockEntity(strip);
            PanelBlockEntity apartBe = (PanelBlockEntity) s.level.getBlockEntity(apart);
            helper.assertTrue(deskBe.group() != stripBe.group(), "the desk and the strip are different panel groups");
            PanelComponent module = PanelOps.placeDirect(s.level, s.origin, 0, 0, ComponentTypes.ANNUNCIATOR_CONTROL, Footprint.of(16, 4));
            PanelComponent[] windows = new PanelComponent[3];
            for (int i = 0; i < windows.length; i++) {
                windows[i] = PanelOps.placeDirect(s.level, strip, i * 2, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
                helper.assertTrue(windows[i] != null, "window " + i + " placed on the strip");
                ((AnnunciatorData) windows[i].data()).group = new int[] {1, 2, 8}[i];
                stripBe.setInput(windows[i], 0, 0.0);
            }
            PanelComponent far = PanelOps.placeDirect(s.level, apart, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(1, 1));
            helper.assertTrue(module != null && far != null && ((AnnunciatorControlData) module.data()).group == 1, "a group 1 module on the desk, a window on a board that does not touch");
            stripBe.setInput(windows[1], 0, 1.0); // the group 2 window is in alarm
            float time = 1000.0f; // each scan a new frame, and far enough on that the connected set is walked again
            AnnunciatorBoxes.refresh(stripBe, time += 20.0f);
            AnnunciatorBoxes.refresh(apartBe, time);
            for (PanelComponent w : windows) {
                helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(w)), "nothing held: no window is under test");
            }
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST), "TEST held on the desk");
            AnnunciatorBoxes.refresh(stripBe, time += 20.0f);
            AnnunciatorBoxes.refresh(apartBe, time);
            for (int i = 0; i < windows.length; i++) {
                helper.assertTrue(AnnunciatorBoxes.testing(RenderCache.of(windows[i])),
                        "TEST held: the strip window of group " + ((AnnunciatorData) windows[i].data()).group + " is under test");
            }
            helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(far)), "a board that does not touch is not tested");
            helper.assertTrue(display(windows[0]) == AnnunciatorLogic.Display.FLASH && display(windows[1]) == AnnunciatorLogic.Display.FLASH
                    && display(windows[2]) == AnnunciatorLogic.Display.FLASH
                    && ((AnnunciatorData) windows[1].data()).logic.stateId() == AnnunciatorLogic.State.ALARM.ordinal(),
                    "TEST pressed: every window of every group is in alarm");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            AnnunciatorBoxes.refresh(stripBe, time += 20.0f);
            for (PanelComponent w : windows) {
                helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(w)), "released: the lamp test ends on every window");
            }
            helper.assertTrue(display(windows[0]) == AnnunciatorLogic.Display.FLASH && display(windows[1]) == AnnunciatorLogic.Display.FLASH
                    && display(windows[2]) == AnnunciatorLogic.Display.FLASH, "and afterwards every window is still in alarm");
        });
    }

    /** alpha.66: TEST held on a module linked to an annunciator panel that does not touch flashes that panel's windows too, and no other board's. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void testHeldOnAModuleFlashesTheAnnunciatorPanelItIsLinkedTo(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 384, ORIGIN_Z, "ab-test-link", s -> {
            BlockPos linked = s.origin.east(3);
            BlockPos apart = s.origin.west(3);
            s.level.setBlock(s.origin, BwrBlocks.CONTROL_PANEL_DESK.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(linked, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            s.level.setBlock(apart, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, HardwareStage.FACING), 3);
            PanelBlockEntity deskBe = (PanelBlockEntity) s.level.getBlockEntity(s.origin);
            PanelBlockEntity linkedBe = (PanelBlockEntity) s.level.getBlockEntity(linked);
            PanelBlockEntity apartBe = (PanelBlockEntity) s.level.getBlockEntity(apart);
            PanelComponent module = PanelOps.placeDirect(s.level, s.origin, 0, 0, ComponentTypes.ANNUNCIATOR_CONTROL, Footprint.of(16, 4));
            PanelComponent big = PanelOps.placeDirect(s.level, linked, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(8, 6));
            PanelComponent small = PanelOps.placeDirect(s.level, linked, 8, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(2, 2));
            PanelComponent far = PanelOps.placeDirect(s.level, apart, 0, 0, ComponentTypes.ANNUNCIATOR, Footprint.of(8, 6));
            helper.assertTrue(module != null && big != null && small != null && far != null, "a module, a linked panel with two windows, another panel");
            ((AnnunciatorData) small.data()).group = 5;
            linkedBe.setInput(big, 0, 1.0);
            linkedBe.setInput(small, 0, 0.0);
            apartBe.setInput(far, 0, 0.0);
            float time = 1000.0f;
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST), "TEST held, not linked yet");
            AnnunciatorBoxes.refresh(linkedBe, time += 20.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(big)), "an unlinked panel that does not touch is not tested");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);

            helper.assertTrue(((AnnunciatorControlData) module.data()).boardLinks().add(linked), "the module is linked to the panel");
            dev.bwr.mod.panel.component.AnnunciatorGroups.linksChanged(deskBe);
            AnnunciatorBoxes.refresh(linkedBe, time += 20.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(big)), "linked, nothing held: not under test");
            helper.assertTrue(PanelOps.operate(s.player, s.origin, module.id(), OperateAction.PRESS, AnnunciatorControlType.TEST), "TEST held");
            AnnunciatorBoxes.refresh(linkedBe, time += 20.0f);
            AnnunciatorBoxes.refresh(apartBe, time);
            helper.assertTrue(AnnunciatorBoxes.testing(RenderCache.of(big)) && AnnunciatorBoxes.testing(RenderCache.of(small)),
                    "TEST held: both windows of the linked panel are under test, whatever their size and group number");
            helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(far)), "a panel that is not linked is not tested");
            helper.assertTrue(display(big) == AnnunciatorLogic.Display.FLASH && display(small) == AnnunciatorLogic.Display.FLASH,
                    "TEST pressed: the linked panel's windows are in alarm");
            PanelOps.operate(s.player, s.origin, module.id(), OperateAction.RELEASE, 0.0);
            AnnunciatorBoxes.refresh(linkedBe, time += 20.0f);
            helper.assertTrue(!AnnunciatorBoxes.testing(RenderCache.of(big)) && !AnnunciatorBoxes.testing(RenderCache.of(small)), "released: the test ends on the linked panel");
        });
    }

    /**
     * alpha.66: the three new window sizes (6x4, 3x6, 4x6) are at the end of the list, are offered, place, save and load at
     * their size, and a four line legend of the longest lines is shrunk to fit inside the lit tile; a new item starts at 16x12.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void theSmallWindowSizesPlaceSaveLoadAndKeepAFourLineLegendInsideTheTile(GameTestHelper helper) {
        HardwareStage.run(helper, ORIGIN_X + 448, ORIGIN_Z, "ab-sizes", s -> {
            List<Footprint> sizes = ComponentTypes.ANNUNCIATOR.footprints();
            List<Footprint> added = List.of(Footprint.of(6, 4), Footprint.of(3, 6), Footprint.of(4, 6));
            helper.assertTrue(sizes.size() == 9 && sizes.subList(6, 9).equals(added), "the new sizes are appended after the six there were: " + sizes);
            helper.assertTrue(sizes.subList(0, 6).equals(List.of(Footprint.of(12, 8), Footprint.of(16, 12), Footprint.of(1, 1), Footprint.of(2, 2),
                    Footprint.of(8, 6), Footprint.of(8, 8))), "no existing index moved: " + sizes);
            List<Footprint> offered = new ArrayList<>();
            for (int index : dev.bwr.mod.panel.component.Footprints.offered(ComponentTypes.ANNUNCIATOR)) {
                offered.add(sizes.get(index));
            }
            helper.assertTrue(offered.size() == 7 && offered.containsAll(added) && offered.containsAll(List.of(Footprint.of(8, 6), Footprint.of(8, 8),
                    Footprint.of(12, 8), Footprint.of(16, 12))), "seven sizes are offered, the 1x1 and 2x2 stay retired: " + offered);
            helper.assertTrue(ComponentItem.footprint(new net.minecraft.world.item.ItemStack(BwrItems.ANNUNCIATOR.get())).equals(Footprint.of(16, 12)),
                    "a new Annunciator Window item starts at 16x12");
            // a bare stack, placed the way a player places it, comes out 16x12; it is picked up again with the wrench
            var hand = net.minecraft.world.InteractionHand.MAIN_HAND;
            s.player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(BwrItems.ANNUNCIATOR.get()));
            helper.assertTrue(PanelOps.place(s.player, hand, s.origin, 0, 0) == PanelGroup.Result.OK, "placing a bare Annunciator Window");
            PanelComponent bare = s.be().component(s.be().claimAt(0, 0).id());
            helper.assertTrue(bare.type() == ComponentTypes.ANNUNCIATOR && bare.w() == 16 && bare.h() == 12,
                    "a bare Annunciator Window places 16x12, not " + bare.w() + "x" + bare.h());
            s.player.setItemInHand(hand, new net.minecraft.world.item.ItemStack(BwrItems.PANEL_WRENCH.get()));
            helper.assertTrue(PanelOps.remove(s.player, s.origin, bare.id()) && s.be().owned().isEmpty(), "the 16x12 window is picked up again");
            int x = 0;
            List<PanelComponent> placed = new ArrayList<>();
            for (int i = 0; i < added.size(); i++) {
                Footprint size = added.get(i);
                var stack = new net.minecraft.world.item.ItemStack(BwrItems.ANNUNCIATOR.get());
                stack.set(dev.bwr.mod.fuel.BwrDataComponents.COMPONENT_VARIANT.get(), 6 + i);
                helper.assertTrue(ComponentItem.footprint(stack).equals(size), "an item set to index " + (6 + i) + " places " + size);
                PanelComponent w = s.place(ComponentTypes.ANNUNCIATOR, x, 0, size);
                helper.assertTrue(w != null && w.w() == size.w() && w.h() == size.h(), size + " places");
                AnnunciatorData data = (AnnunciatorData) w.data();
                data.line1 = "WWWWWWWWWWWW";
                data.line2 = "LEVEL";
                data.line3 = "LOW";
                data.line4 = "L3";
                s.be().setInput(w, 0, 1.0);
                placed.add(w);
                x += size.w() + 1;

                // the legend: four lines, one scale, all inside the lit tile whatever the neighbours
                for (int edges : new int[] {0, AnnunciatorBox.LEFT | AnnunciatorBox.RIGHT | AnnunciatorBox.TOP | AnnunciatorBox.BOTTOM}) {
                    float[] in = AnnunciatorBox.insets(edges, size.w(), size.h());
                    int[] widths = {12 * 6, 30, 18, 12};
                    AnnunciatorLayout.Fit fit = AnnunciatorLayout.fit(size.w(), size.h(), in, widths, 1.0f);
                    helper.assertTrue(fit.lines() == 4 && fit.scale() > 0.0f, size + ": four lines are placed");
                    for (int line = 0; line < 4; line++) {
                        helper.assertTrue(fit.x()[line] >= in[0] && fit.x()[line] + widths[line] * fit.scale() <= size.w() - in[2] + 1.0e-4f,
                                size + ": line " + (line + 1) + " runs outside the tile across");
                        helper.assertTrue(fit.y()[line] >= in[1] && fit.y()[line] + fit.lineHeight() <= size.h() - in[3] + 1.0e-4f,
                                size + ": line " + (line + 1) + " runs outside the tile down");
                    }
                    float tileW = size.w() - in[0] - in[2];
                    float tileH = size.h() - in[1] - in[3];
                    helper.assertTrue(tileW > 0.75f * size.w() && tileH > 0.75f * size.h(), size + ": the lit tile fills the window (" + tileW + " x " + tileH + ")");
                }
            }
            var registries = s.level.registryAccess();
            PanelBlockEntity copy = new PanelBlockEntity(s.origin, s.be().getBlockState());
            copy.loadWithComponents(s.be().saveWithoutMetadata(registries), registries);
            for (PanelComponent w : placed) {
                PanelComponent loaded = copy.component(w.id());
                helper.assertTrue(loaded != null && loaded.type() == ComponentTypes.ANNUNCIATOR && loaded.w() == w.w() && loaded.h() == w.h()
                        && loaded.x() == w.x() && loaded.y() == w.y(), w.w() + "x" + w.h() + " loads at its size and place");
                helper.assertTrue(((AnnunciatorData) loaded.data()).line1.equals("WWWWWWWWWWWW")
                        && display(loaded) == AnnunciatorLogic.Display.FLASH, w.w() + "x" + w.h() + " keeps its legend and its alarm");
            }
            dev.bwr.mod.panel.component.AnnunciatorGroups.forget(copy);
        });
    }
}
