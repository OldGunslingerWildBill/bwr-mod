package dev.bwr.mod.gui.client.style;

import dev.bwr.mod.gui.client.style.BwrStyle.Shape;
import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.locale.Language;
import net.minecraft.util.FormattedCharSequence;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * The drawing primitives of the style: the bevelled panel plate, recessed sub-panels, readout windows, wells, lamps,
 * LED bars, annunciator windows, hazard stripes and typed text, all built from the {@link BwrStyle} tokens. Everything
 * here is plain fills, so it is crisp at every GUI scale and needs no texture.
 */
public final class Ui {
    private Ui() {
    }

    public static Font font() {
        return Minecraft.getInstance().font;
    }

    // ---------------------------------------------------------------
    // Text probe (test harness only): records where every string of the style is drawn
    // ---------------------------------------------------------------

    /** One drawn string: where, how large, whether a scissor clipped it (scrolled content), and the text. */
    public record DrawnText(int x, int y, int width, int height, boolean clipped, String text) {
    }

    private static boolean probing;
    private static int clipDepth;
    private static final List<DrawnText> PROBE = new ArrayList<>();

    /** Starts recording drawn text (the GUI check turns this on; nothing else does). */
    public static void startProbe() {
        PROBE.clear();
        probing = true;
    }

    /** Stops recording and returns what was drawn since {@link #startProbe}. */
    public static List<DrawnText> endProbe() {
        probing = false;
        return new ArrayList<>(PROBE);
    }

    /** Marks the start (true) or end (false) of drawing inside a scissor, so the probe knows the text may be clipped. */
    public static void clipped(boolean on) {
        clipDepth += on ? 1 : -1;
    }

    // ---------------------------------------------------------------
    // Batching
    // ---------------------------------------------------------------

    private static int batchDepth;
    private static boolean legacy;

    /**
     * Draws the way the style did before drawing was batched and its text cached: one draw call per fill and per string,
     * every string shaped and measured afresh. The pictures are the same; the GUI check turns this on to prove it by
     * drawing the reactor panel both ways and comparing the pixels.
     */
    public static void setLegacyDrawing(boolean on) {
        legacy = on;
        clearTextCache();
    }

    /** True while {@link #setLegacyDrawing} is on. */
    public static boolean legacyDrawing() {
        return legacy;
    }
    private static FormattedCharSequence[] queuedText = new FormattedCharSequence[128];
    private static Matrix4f[] queuedPose = new Matrix4f[128];
    private static int[] queuedX = new int[128];
    private static int[] queuedY = new int[128];
    private static int[] queuedColour = new int[128];
    private static int[] queuedScale = new int[128];
    private static int queued;
    private static final Matrix4f SCRATCH = new Matrix4f();

    /**
     * Runs {@code drawing} with the GUI's vertex buffer held open, so that fills and text reach the GPU together instead
     * of one draw call each ({@code GuiGraphics} flushes after every fill and every string otherwise, which made a
     * control panel cost a couple of hundred draw calls a frame). Inside it {@link #text} is held back and drawn after the
     * fills, at the end of the batch or just before a scissor changes ({@link #enableScissor}, {@link #disableScissor}),
     * so that a run of strings is one draw call rather than one for every string between two fills (each string keeps the
     * pose it was drawn under). That puts text over
     * every fill drawn in the same batch: a screen that batches must not draw a fill over its own text. Safe to nest:
     * only the outermost call opens and closes the batch.
     */
    public static void batch(GuiGraphics g, Runnable drawing) {
        if (batchDepth > 0) {
            drawing.run();
            return;
        }
        batchDepth++;
        try {
            g.drawManaged(() -> {
                drawing.run();
                drawQueuedText(g);
            });
        } finally {
            batchDepth--;
            discardQueuedText();
        }
    }

    /** {@link GuiGraphics#enableScissor}, after the text held back so far (it belongs outside the new scissor). */
    public static void enableScissor(GuiGraphics g, int x1, int y1, int x2, int y2) {
        drawQueuedText(g);
        g.enableScissor(x1, y1, x2, y2);
    }

    /** {@link GuiGraphics#disableScissor}, after the text held back so far (it belongs inside the scissor being left). */
    public static void disableScissor(GuiGraphics g) {
        drawQueuedText(g);
        g.disableScissor();
    }

    private static void queueText(GuiGraphics g, FormattedCharSequence text, int x, int y, int scale, int colour) {
        if (queued == queuedText.length) {
            int n = queued * 2;
            queuedText = java.util.Arrays.copyOf(queuedText, n);
            queuedPose = java.util.Arrays.copyOf(queuedPose, n);
            queuedX = java.util.Arrays.copyOf(queuedX, n);
            queuedY = java.util.Arrays.copyOf(queuedY, n);
            queuedColour = java.util.Arrays.copyOf(queuedColour, n);
            queuedScale = java.util.Arrays.copyOf(queuedScale, n);
        }
        queuedText[queued] = text;
        if (queuedPose[queued] == null) {
            queuedPose[queued] = new Matrix4f();
        }
        queuedPose[queued].set(g.pose().last().pose());
        queuedX[queued] = x;
        queuedY[queued] = y;
        queuedColour[queued] = colour;
        queuedScale[queued] = scale;
        queued++;
    }

    private static void drawQueuedText(GuiGraphics g) {
        int n = queued;
        queued = 0;
        Font font = font();
        var buffers = g.bufferSource();
        for (int i = 0; i < n; i++) {
            // the same call GuiGraphics.drawString makes, with the pose the string was queued under
            Matrix4f pose = queuedPose[i];
            int scale = queuedScale[i];
            if (scale == 1) {
                font.drawInBatch(queuedText[i], (float) queuedX[i], (float) queuedY[i], queuedColour[i], false, pose, buffers,
                        Font.DisplayMode.NORMAL, 0, FULL_BRIGHT);
            } else {
                SCRATCH.set(pose).translate(queuedX[i], queuedY[i], 0).scale(scale, scale, 1);
                font.drawInBatch(queuedText[i], 0f, 0f, queuedColour[i], false, SCRATCH, buffers, Font.DisplayMode.NORMAL, 0, FULL_BRIGHT);
            }
            queuedText[i] = null;
        }
    }

    private static final int FULL_BRIGHT = 15728880;

    private static void discardQueuedText() {
        java.util.Arrays.fill(queuedText, 0, queued, null);
        queued = 0;
    }

    private static void drawNow(GuiGraphics g, Font font, FormattedCharSequence text, int x, int y, int scale, int colour) {
        if (scale == 1) {
            g.drawString(font, text, x, y, colour, false);
            return;
        }
        var pose = g.pose();
        pose.pushPose();
        pose.translate(x, y, 0);
        pose.scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, colour, false);
        pose.popPose();
    }

    // ---------------------------------------------------------------
    // Live readings
    // ---------------------------------------------------------------

    private static int notLive;

    /**
     * Marks what is drawn until the matching {@code live(true)} as readings that are not live: the machine has not
     * reported, or the thing they measure is not built. Rows, bars and displays then show "---" dimmed instead of a zero
     * that looks like a measurement. A sub-panel or a column does this for its content ({@code liveIf}).
     */
    public static void live(boolean on) {
        notLive += on ? -1 : 1;
    }

    /** False inside a sub-panel whose readings are not live. */
    public static boolean live() {
        return notLive <= 0;
    }

    /** What a reading shows while it is not live. */
    public static final String NO_READING = "---";

    // ---------------------------------------------------------------
    // Fills
    // ---------------------------------------------------------------

    /**
     * One rectangle of a primitive that is made of many (a lamp, an LED bar, hazard stripes, a bevelled plate). Outside a
     * {@link #batch} {@code GuiGraphics.fill} is a draw call each; these go into the GUI's vertex buffer together and
     * {@link #done} sends them as one. The pixels are those of {@code GuiGraphics.fill}.
     */
    private static void q(GuiGraphics g, int x1, int y1, int x2, int y2, int colour) {
        if (x2 <= x1 || y2 <= y1) {
            return;
        }
        if (legacy) {
            g.fill(x1, y1, x2, y2, colour);
            return;
        }
        Matrix4f m = g.pose().last().pose();
        VertexConsumer vc = g.bufferSource().getBuffer(RenderType.gui());
        vc.addVertex(m, x1, y1, 0f).setColor(colour);
        vc.addVertex(m, x1, y2, 0f).setColor(colour);
        vc.addVertex(m, x2, y2, 0f).setColor(colour);
        vc.addVertex(m, x2, y1, 0f).setColor(colour);
    }

    /** Ends a primitive drawn with {@link #q}: outside a batch its rectangles are sent now, so what is drawn next lies over them. */
    private static void done(GuiGraphics g) {
        if (batchDepth == 0 && !legacy) {
            g.flush();
        }
    }

    /** A plain rectangle {@code w} by {@code h} at {@code (x, y)}, drawn with the primitives' own buffer (see {@link #fills}). */
    public static void fill(GuiGraphics g, int x, int y, int w, int h, int colour) {
        q(g, x, y, x + w, y + h, colour);
    }

    /** Sends the rectangles drawn with {@link #fill} since the last primitive. Call it before drawing text or a widget over them. */
    public static void fills(GuiGraphics g) {
        done(g);
    }

    /**
     * Interrupts a {@link #batch}: the text held back so far and every fill are drawn now. For something that is drawn
     * immediately (a texture) and must lie over what the batch has drawn so far. Does nothing outside a batch.
     */
    public static void breakBatch(GuiGraphics g) {
        if (batchDepth > 0) {
            drawQueuedText(g);
            g.flush();
        }
    }

    /** {@code a} moved a fraction {@code t} of the way to {@code b} (opaque colours). */
    public static int mix(int a, int b, double t) {
        int r = (int) Math.round((a >> 16 & 0xFF) + ((b >> 16 & 0xFF) - (a >> 16 & 0xFF)) * t);
        int gr = (int) Math.round((a >> 8 & 0xFF) + ((b >> 8 & 0xFF) - (a >> 8 & 0xFF)) * t);
        int bl = (int) Math.round((a & 0xFF) + ((b & 0xFF) - (a & 0xFF)) * t);
        return 0xFF000000 | r << 16 | gr << 8 | bl;
    }

    // ---------------------------------------------------------------
    // Surfaces
    // ---------------------------------------------------------------

    private static final int PANEL_SHADE = mix(BwrStyle.PANEL, 0xFF000000, 0.45);
    private static final int SEAM = 0xFF060807;
    private static final int SCREW_HEAD = mix(BwrStyle.BORDER_STRONG, 0xFFFFFFFF, 0.3);
    private static final int PLATE_SHADE = mix(BwrStyle.PLATE, 0xFF000000, 0.35);
    private static final int WINDOW_DARK_EDGE = mix(BwrStyle.WINDOW_DARK, 0xFFFFFFFF, 0.1);
    private static final int SLOT_FLOOR = 0xFF171B19;
    private static final int SLOT_SHADE = 0xFF0D100E;

    private static void frameQ(GuiGraphics g, int x, int y, int w, int h, int colour) {
        q(g, x, y, x + w, y + 1, colour);
        q(g, x, y + h - 1, x + w, y + h, colour);
        q(g, x, y + 1, x + 1, y + h - 1, colour);
        q(g, x + w - 1, y + 1, x + w, y + h - 1, colour);
    }

    private static void bevelQ(GuiGraphics g, int x, int y, int w, int h, int topLeft, int bottomRight) {
        q(g, x, y, x + w, y + 1, topLeft);
        q(g, x, y + 1, x + 1, y + h, topLeft);
        q(g, x + 1, y + h - 1, x + w, y + h, bottomRight);
        q(g, x + w - 1, y + 1, x + w, y + h - 1, bottomRight);
    }

    /** A one pixel frame inside {@code (x, y, w, h)}. */
    public static void frame(GuiGraphics g, int x, int y, int w, int h, int colour) {
        frameQ(g, x, y, w, h, colour);
        done(g);
    }

    /** A one pixel edge inside {@code (x, y, w, h)}: {@code topLeft} along the top and the left, {@code bottomRight} along the other two. */
    public static void bevel(GuiGraphics g, int x, int y, int w, int h, int topLeft, int bottomRight) {
        bevelQ(g, x, y, w, h, topLeft, bottomRight);
        done(g);
    }

    /**
     * The window: a bevelled painted-steel plate in a dark seam, a title rail of {@link BwrStyle#TITLE_BAR} px with a
     * groove under it, and four slotted screws in the corners.
     */
    public static void panel(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, SEAM);
        q(g, x + 1, y + 1, x + w - 1, y + h - 1, BwrStyle.PANEL);
        bevelQ(g, x + 1, y + 1, w - 2, h - 2, BwrStyle.BEVEL_LIGHT, PANEL_SHADE);
        q(g, x + 2, y + 2, x + w - 2, y + BwrStyle.TITLE_BAR, BwrStyle.TITLEBAR);
        q(g, x + 2, y + BwrStyle.TITLE_BAR, x + w - 2, y + BwrStyle.TITLE_BAR + 1, SEAM);
        q(g, x + 2, y + BwrStyle.TITLE_BAR + 1, x + w - 2, y + BwrStyle.TITLE_BAR + 2, BwrStyle.BEVEL_LIGHT);
        screwQ(g, x + 3, y + 8);
        screwQ(g, x + w - 8, y + 8);
        screwQ(g, x + 3, y + h - 8);
        screwQ(g, x + w - 8, y + h - 8);
        done(g);
    }

    /** Room the title rail keeps free at each end for its screw. */
    public static final int RAIL_INSET = 12;

    private static void screwQ(GuiGraphics g, int x, int y) {
        q(g, x + 1, y, x + 4, y + 5, BwrStyle.BORDER_STRONG);
        q(g, x, y + 1, x + 5, y + 4, BwrStyle.BORDER_STRONG);
        q(g, x + 1, y + 1, x + 4, y + 4, SCREW_HEAD);
        q(g, x + 1, y + 2, x + 4, y + 3, BwrStyle.BEVEL_DARK);
    }

    /** An engraved laminate nameplate: a cream plate with a shadow along the bottom and the right. Its legend is {@link BwrStyle#PLATE_INK}. */
    public static void nameplate(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, BwrStyle.PLATE);
        q(g, x, y + h - 1, x + w, y + h, PLATE_SHADE);
        q(g, x + w - 1, y, x + w, y + h - 1, PLATE_SHADE);
        done(g);
    }

    /** A sub-panel: a plate recessed into the board (dark edge top and left, lit edge bottom and right). */
    public static void card(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, BwrStyle.SURFACE);
        bevelQ(g, x, y, w, h, BwrStyle.BEVEL_DARK, BwrStyle.BEVEL_LIGHT);
        done(g);
    }

    /** The dark tag a group heading sits on; the heading is drawn over it in {@link BwrStyle.Type#HEADER}. */
    public static void tag(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, BwrStyle.TITLEBAR);
        done(g);
    }

    /** An engraved demarcation line. */
    public static void demarcation(GuiGraphics g, int x, int y, int w) {
        q(g, x, y, x + w, y + 1, BwrStyle.BORDER);
        done(g);
    }

    /** A recessed well, for troughs, fields and the core map. */
    public static void well(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, BwrStyle.INSET);
        bevelQ(g, x, y, w, h, SEAM, BwrStyle.BEVEL_LIGHT);
        done(g);
    }

    /** A readout window: black glass let into the plate, for one value of a row. */
    public static void window(GuiGraphics g, int x, int y, int w, int h) {
        q(g, x, y, x + w, y + h, BwrStyle.INSET);
        q(g, x, y, x + w, y + 1, SEAM);
        q(g, x, y + h - 1, x + w, y + h, BwrStyle.RULE);
        done(g);
    }

    /** A horizontal rule. */
    public static void rule(GuiGraphics g, int x, int y, int w) {
        q(g, x, y, x + w, y + 1, BwrStyle.RULE);
        done(g);
    }

    /** The background of one 16 x 16 item slot whose item is drawn at {@code (x, y)}: an 18 x 18 recessed well. */
    public static void slotWell(GuiGraphics g, int x, int y) {
        slotWell(g, x, y, 0);
    }

    /**
     * A slot well with a 2 px tag under it that says what the slot is for ({@link BwrStyle#SLOT_IN}: the machine takes
     * items here, {@link BwrStyle#SLOT_OUT}: it gives them); 0 for no tag.
     */
    public static void slotWell(GuiGraphics g, int x, int y, int tag) {
        int left = x - 1;
        int top = y - 1;
        q(g, left, top, left + 18, top + 18, SLOT_FLOOR);
        q(g, left, top, left + 18, top + 1, SEAM);
        q(g, left, top + 1, left + 1, top + 18, SEAM);
        q(g, left + 1, top + 1, left + 17, top + 2, SLOT_SHADE);
        q(g, left + 1, top + 2, left + 2, top + 17, SLOT_SHADE);
        q(g, left + 1, top + 17, left + 18, top + 18, BwrStyle.BEVEL_LIGHT);
        q(g, left + 17, top + 1, left + 18, top + 17, BwrStyle.BEVEL_LIGHT);
        if (tag != 0) {
            q(g, left + 1, top + 19, left + 17, top + 21, tag);
        }
        done(g);
    }

    /** A keyboard focus ring: a white frame one pixel outside the control, over a dark one so it reads on any surface. */
    public static void focusRing(GuiGraphics g, int x, int y, int w, int h) {
        frameQ(g, x - 1, y - 1, w + 2, h + 2, BwrStyle.FOCUS);
        frameQ(g, x, y, w, h, BwrStyle.INSET);
        done(g);
    }

    /**
     * Black and yellow hazard stripes over {@code (x, y, w, h)}, 4 px wide and running at 45 degrees. {@code (ox, oy)} is
     * where the pattern starts, so the four sides of a guard frame meet at the corners.
     */
    public static void hazard(GuiGraphics g, int x, int y, int w, int h, int ox, int oy) {
        q(g, x, y, x + w, y + h, BwrStyle.HAZARD_DARK);
        for (int row = 0; row < h; row++) {
            int phase = Math.floorMod(x - ox + y + row - oy, 8);
            // yellow where phase is 0 to 3
            int cx = x;
            if (phase < 4) {
                int run = Math.min(w, 4 - phase);
                q(g, cx, y + row, cx + run, y + row + 1, BwrStyle.HAZARD);
            }
            cx = x + (8 - phase);
            while (cx < x + w) {
                q(g, cx, y + row, Math.min(x + w, cx + 4), y + row + 1, BwrStyle.HAZARD);
                cx += 8;
            }
        }
        done(g);
    }

    /** A guard frame of hazard stripes, {@code t} px thick, just inside {@code (x, y, w, h)}. */
    public static void hazardFrame(GuiGraphics g, int x, int y, int w, int h, int t) {
        hazard(g, x, y, w, t, x, y);
        hazard(g, x, y + h - t, w, t, x, y);
        hazard(g, x, y + t, t, h - 2 * t, x, y);
        hazard(g, x + w - t, y + t, t, h - 2 * t, x, y);
    }

    /**
     * A bar graph: a recessed trough of LED segments (2 px lit, 1 px gap), the first {@code fraction} of them lit in
     * {@code colour}, with quarter ticks under the trough when {@code ticks} is set (they need 2 px below {@code h}).
     */
    public static void ledBar(GuiGraphics g, int x, int y, int w, int h, double fraction, int colour, boolean ticks) {
        q(g, x, y, x + w, y + h, BwrStyle.INSET);
        bevelQ(g, x, y, w, h, SEAM, BwrStyle.BEVEL_LIGHT);
        int inner = w - 2;
        int lit = (int) Math.round(Math.max(0.0, Math.min(1.0, fraction)) * inner);
        if (fraction > 0.0 && lit < 2) {
            lit = 2;
        }
        for (int sx = 0; sx < inner; sx += 3) {
            int sw = Math.min(2, inner - sx);
            q(g, x + 1 + sx, y + 1, x + 1 + sx + sw, y + h - 1, sx < lit ? colour : BwrStyle.LED_OFF);
        }
        if (ticks) {
            for (int quarter = 1; quarter < 4; quarter++) {
                int tx = x + 1 + inner * quarter / 4;
                q(g, tx, y + h, tx + 1, y + h + 2, BwrStyle.BORDER_STRONG);
            }
        }
        done(g);
    }

    /**
     * An annunciator window {@code (x, y, w, h)}: a tile in a black collar, dark until it is lit, then filled with the
     * status colour. The legend goes over it in {@link #windowInk}.
     */
    public static void tile(GuiGraphics g, int x, int y, int w, int h, Status lit) {
        q(g, x, y, x + w, y + h, BwrStyle.GLASS);
        if (lit == Status.NONE || lit == Status.OFF) {
            q(g, x + 1, y + 1, x + w - 1, y + h - 1, BwrStyle.WINDOW_DARK);
            q(g, x + 1, y + 1, x + w - 1, y + 2, WINDOW_DARK_EDGE);
        } else {
            q(g, x + 1, y + 1, x + w - 1, y + h - 1, lit.colour);
            q(g, x + 1, y + 1, x + w - 1, y + 2, LENS_LIGHT[lit.ordinal()]);
            q(g, x + 1, y + h - 2, x + w - 1, y + h - 1, LENS_SHADE[lit.ordinal()]);
        }
        done(g);
    }

    /** The colour of the legend on an annunciator window in that state. */
    public static int windowInk(Status lit) {
        return lit == Status.NONE || lit == Status.OFF ? BwrStyle.WINDOW_LEGEND : BwrStyle.WINDOW_INK;
    }

    /** Half a flash of an unacknowledged annunciator window, ms: lit for this long, dark for this long (1.25 flashes a second). */
    public static final int FLASH_HALF_MS = 400;

    /**
     * Fixes the flash for a check that takes pictures or compares pixels: TRUE holds every flashing window in its lit
     * half, FALSE in its dark half, null (the default) lets them flash.
     */
    public static Boolean flashOverride = Boolean.getBoolean("bwr.guiPerformancePixels") || Boolean.getBoolean("bwr.guiPerformanceCheck") ? Boolean.TRUE : null;

    /** False if the player turned the flashing off (the client option alarmWindowFlash): an unacknowledged window is then marked instead. */
    public static boolean flashes() {
        return flashOverride != null || dev.bwr.mod.client.VisualEffectsConfig.alarmWindowFlash();
    }

    /** True in the lit half of a flash, false in the dark half; always true with the flashing turned off. */
    public static boolean flashOn() {
        if (flashOverride != null) {
            return flashOverride;
        }
        return !flashes() || (net.minecraft.Util.getMillis() / FLASH_HALF_MS & 1L) == 0L;
    }

    /**
     * An annunciator window that is in and not acknowledged. It flashes: lit like any window in one half, and in the
     * other dark with its legend in the status colour ({@link #flashInk}), so what it says and how bad it is can be read
     * in both halves. With the flashing turned off it stays lit and carries a black mark in each top corner instead.
     */
    public static void tileFlashing(GuiGraphics g, int x, int y, int w, int h, Status lit) {
        if (!flashOn()) {
            tile(g, x, y, w, h, Status.NONE);
            return;
        }
        tile(g, x, y, w, h, lit);
        if (!flashes()) {
            q(g, x + 2, y + 2, x + 5, y + 5, BwrStyle.WINDOW_INK);
            q(g, x + w - 5, y + 2, x + w - 2, y + 5, BwrStyle.WINDOW_INK);
            done(g);
        }
    }

    /** Half a slow flash of a window that is ringing back, ms: 0.5 Hz, an eighth of the alarm flash's pace. */
    public static final int RINGBACK_HALF_MS = 1000;

    /** True in the lit half of a ring-back flash, false in the dark half; always true with the flashing turned off. */
    public static boolean ringbackOn() {
        if (flashOverride != null) {
            return flashOverride;
        }
        return !flashes() || (net.minecraft.Util.getMillis() / RINGBACK_HALF_MS & 1L) == 0L;
    }

    /**
     * An annunciator window that has cleared and is not acknowledged (ring-back): it flashes slowly, lit in the colour it had in one
     * half and dark in the other. With the flashing turned off it stays lit and carries a black mark in each <i>bottom</i> corner (the
     * unacknowledged alarm's marks are at the top).
     */
    public static void tileRingback(GuiGraphics g, int x, int y, int w, int h, Status lit) {
        if (!ringbackOn()) {
            tile(g, x, y, w, h, Status.NONE);
            return;
        }
        tile(g, x, y, w, h, lit);
        if (!flashes()) {
            q(g, x + 2, y + h - 5, x + 5, y + h - 2, BwrStyle.WINDOW_INK);
            q(g, x + w - 5, y + h - 5, x + w - 2, y + h - 2, BwrStyle.WINDOW_INK);
            done(g);
        }
    }

    /** The legend colour of a ringing-back window ({@link #tileRingback}) in the half it is in now. */
    public static int ringbackInk(Status lit) {
        return ringbackOn() ? windowInk(lit) : lit.colour;
    }

    /** The legend colour of a flashing window ({@link #tileFlashing}) in the half it is in now. */
    public static int flashInk(Status lit) {
        return flashOn() ? windowInk(lit) : lit.colour;
    }

    /**
     * A scroll bar in a trough {@code w} wide: the thumb is a raised cap. {@code more} draws the "more below" cue, a
     * small arrow under the thumb's end of the trough, while there is content below the view.
     */
    public static void scrollbar(GuiGraphics g, int x, int y, int w, int h, int thumbTop, int thumbHeight, boolean moreAbove, boolean moreBelow) {
        q(g, x, y, x + w, y + h, BwrStyle.INSET);
        q(g, x, thumbTop, x + w, thumbTop + thumbHeight, BwrStyle.BORDER_STRONG);
        q(g, x, thumbTop, x + w, thumbTop + 1, SCREW_HEAD);
        q(g, x, thumbTop + thumbHeight - 1, x + w, thumbTop + thumbHeight, BwrStyle.BORDER);
        if (moreAbove) {
            arrowQ(g, x + w - 7, y, false);
        }
        if (moreBelow) {
            arrowQ(g, x + w - 7, y + h - 5, true);
        }
        done(g);
    }

    /** A 7 x 5 arrow tab (cream on black) pointing down or up: there is more content that way. */
    private static void arrowQ(GuiGraphics g, int x, int y, boolean down) {
        q(g, x - 1, y - 1, x + 8, y + 6, BwrStyle.GLASS);
        for (int i = 0; i < 4; i++) {
            int row = down ? y + 1 + i : y + 4 - i;
            if (i == 3) {
                q(g, x + 3, row, x + 4, row + 1, BwrStyle.ACCENT);
            } else {
                q(g, x + i, row, x + 7 - i, row + 1, BwrStyle.ACCENT);
            }
        }
    }

    // ---------------------------------------------------------------
    // Seven-segment digits
    // ---------------------------------------------------------------

    /** Which of the segments a to g (bit 0 to bit 6) each digit lights. */
    private static final int[] DIGIT_SEGMENTS = {0x3F, 0x06, 0x5B, 0x4F, 0x66, 0x6D, 0x7D, 0x07, 0x7F, 0x6F};
    /** A seven-segment digit is 8 x 16 px in strokes 2 px thick; digits stand 2 px apart. */
    public static final int SEGMENT_DIGIT_W = 8;
    public static final int SEGMENT_DIGIT_H = 16;
    private static final int SEGMENT_STROKE = 2;
    private static final int SEGMENT_GAP = 2;
    private static final int SEGMENT_GHOST = mix(BwrStyle.INSET, BwrStyle.LED_OFF, 0.75);

    /** Whether {@link #sevenSegment} can show {@code s}: digits, a minus sign, a decimal point, spaces and thousands separators only. */
    public static boolean sevenSegmentShows(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (!(c >= '0' && c <= '9') && c != '-' && c != '.' && c != ' ' && c != ',') {
                return false;
            }
        }
        return true;
    }

    private static int segmentAdvance(char c) {
        return c == ',' ? 0 : c == '.' ? SEGMENT_STROKE + SEGMENT_GAP : SEGMENT_DIGIT_W + SEGMENT_GAP;
    }

    /** The width {@link #sevenSegment} draws {@code s} in. A thousands separator takes no room: a seven-segment display has none. */
    public static int sevenSegmentWidth(String s) {
        int total = 0;
        for (int i = 0; i < s.length(); i++) {
            total += segmentAdvance(s.charAt(i));
        }
        return Math.max(0, total - SEGMENT_GAP);
    }

    /**
     * Draws {@code s} in seven-segment digits {@link #SEGMENT_DIGIT_H} px high, ending at {@code right}, lit in
     * {@code colour}. The segments that are not lit show faintly, as on a real display. Plain fills: the text probe and
     * a screen reader do not see them, so the element that calls this says its value itself.
     */
    public static void sevenSegment(GuiGraphics g, String s, int right, int y, int colour) {
        int x = right - sevenSegmentWidth(s);
        int t = SEGMENT_STROKE;
        int w = SEGMENT_DIGIT_W;
        int half = (SEGMENT_DIGIT_H - 3 * t) / 2;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == ',') {
                continue;
            }
            if (c == '.') {
                q(g, x, y + SEGMENT_DIGIT_H - t, x + t, y + SEGMENT_DIGIT_H, colour);
                x += segmentAdvance(c);
                continue;
            }
            int lit = c >= '0' && c <= '9' ? DIGIT_SEGMENTS[c - '0'] : c == '-' ? 0x40 : 0;
            int upper = y + t;
            int middle = y + t + half;
            int lower = middle + t;
            // a (top), b and c (right), d (bottom), e and f (left), g (middle)
            q(g, x + t, y, x + w - t, y + t, (lit & 0x01) != 0 ? colour : SEGMENT_GHOST);
            q(g, x + w - t, upper, x + w, upper + half, (lit & 0x02) != 0 ? colour : SEGMENT_GHOST);
            q(g, x + w - t, lower, x + w, lower + half, (lit & 0x04) != 0 ? colour : SEGMENT_GHOST);
            q(g, x + t, lower + half, x + w - t, lower + half + t, (lit & 0x08) != 0 ? colour : SEGMENT_GHOST);
            q(g, x, lower, x + t, lower + half, (lit & 0x10) != 0 ? colour : SEGMENT_GHOST);
            q(g, x, upper, x + t, upper + half, (lit & 0x20) != 0 ? colour : SEGMENT_GHOST);
            q(g, x + t, middle, x + w - t, middle + t, (lit & 0x40) != 0 ? colour : SEGMENT_GHOST);
            x += segmentAdvance(c);
        }
        done(g);
    }

    // ---------------------------------------------------------------
    // Tank column, progress arrow, mimic line
    // ---------------------------------------------------------------

    /** Width of the graduation strip at the right of a tank column's sight glass. */
    private static final int TANK_STRIP = 5;

    /**
     * A tank column: a sight glass let into the plate, filled from the bottom to {@code fraction} in {@code colour} (one
     * of the fluid colours of {@link BwrStyle}), with graduations at every eighth (longer at the quarters) on a strip at
     * its right.
     */
    public static void tankColumn(GuiGraphics g, int x, int y, int w, int h, double fraction, int colour) {
        q(g, x, y, x + w, y + h, BwrStyle.INSET);
        bevelQ(g, x, y, w, h, SEAM, BwrStyle.BEVEL_LIGHT);
        int inner = h - 2;
        int glassRight = x + w - 1 - TANK_STRIP;
        double f = Double.isNaN(fraction) ? 0.0 : Math.max(0.0, Math.min(1.0, fraction));
        int level = (int) Math.round(f * inner);
        if (f > 0.0 && level < 1) {
            level = 1;
        }
        int top = y + 1 + inner - level;
        if (level > 0) {
            q(g, x + 1, top, glassRight, y + 1 + inner, colour);
            // the surface, and the shine of the glass down its left side
            q(g, x + 1, top, glassRight, top + 1, mix(colour, 0xFFFFFFFF, 0.45));
            q(g, x + 1, top + 1, x + 2, y + 1 + inner, mix(colour, 0xFFFFFFFF, 0.25));
            q(g, glassRight - 1, top + 1, glassRight, y + 1 + inner, mix(colour, 0xFF000000, 0.3));
        }
        q(g, glassRight, y + 1, glassRight + 1, y + 1 + inner, BwrStyle.RULE);
        for (int eighth = 1; eighth < 8; eighth++) {
            int ty = y + 1 + inner - (int) Math.round(inner * eighth / 8.0);
            int len = eighth % 2 == 0 ? TANK_STRIP - 1 : 2;
            q(g, glassRight + 1, ty, glassRight + 1 + len, ty + 1, BwrStyle.BORDER_STRONG);
        }
        done(g);
    }

    /**
     * A progress arrow {@code w} px long and 9 px high at {@code (x, y)}, pointing right: a shaft and a head, lit from
     * the left to {@code fraction} in {@code colour} and plain steel grey beyond. It goes between the slots a machine takes from and
     * the slot it gives to.
     */
    public static void progressArrow(GuiGraphics g, int x, int y, int w, double fraction, int colour) {
        double f = Double.isNaN(fraction) ? 0.0 : Math.max(0.0, Math.min(1.0, fraction));
        int lit = (int) Math.round(f * w);
        if (f > 0.0 && lit < 1) {
            lit = 1;
        }
        int centre = y + 4;
        for (int i = 0; i < w; i++) {
            int half = i < w - 5 ? 1 : w - 1 - i;
            q(g, x + i, centre - half, x + i + 1, centre + half + 1, i < lit ? colour : BwrStyle.BORDER_STRONG);
        }
        done(g);
    }

    /** A pipe of a mimic line from {@code x} to {@code x + w} at {@code y} (2 px thick), with an arrow head in its middle pointing right. */
    public static void mimicPipe(GuiGraphics g, int x, int y, int w, int colour) {
        q(g, x, y, x + w, y + 2, colour);
        if (w >= 12) {
            int ax = x + w / 2 - 1;
            q(g, ax, y - 2, ax + 1, y + 4, colour);
            q(g, ax + 1, y - 1, ax + 2, y + 3, colour);
        }
        done(g);
    }

    private static final int[] DISC_6 = {2, 4, 5, 5, 6, 6, 6, 6, 6, 5, 5, 4, 2};
    private static final int[] DISC_5 = {2, 3, 4, 4, 5, 5, 5, 4, 4, 3, 2};

    /** Side of the box a mimic symbol takes. */
    public static final int MIMIC_SYMBOL = 13;

    /**
     * The pump symbol of a mimic line, centred on {@code (cx, cy)}: a circle with a triangle that points the way the
     * water goes. The triangle is lit in {@code colour} while the pump runs and is a dark outline's worth of grey while
     * it is stopped, so the two differ by more than hue.
     */
    public static void mimicPump(GuiGraphics g, int cx, int cy, boolean running, int colour) {
        for (int r = 0; r < DISC_6.length; r++) {
            q(g, cx - DISC_6[r], cy - 6 + r, cx + DISC_6[r] + 1, cy - 5 + r, running ? BwrStyle.ACCENT : BwrStyle.BORDER_STRONG);
        }
        for (int r = 0; r < DISC_5.length; r++) {
            q(g, cx - DISC_5[r], cy - 5 + r, cx + DISC_5[r] + 1, cy - 4 + r, BwrStyle.GLASS);
        }
        for (int dy = -3; dy <= 3; dy++) {
            int reach = 4 - Math.abs(dy);
            if (running) {
                q(g, cx - 2, cy + dy, cx - 2 + reach + 1, cy + dy + 1, colour);
            } else {
                // stopped: the outline of the triangle only
                q(g, cx - 2, cy + dy, cx - 1, cy + dy + 1, BwrStyle.BORDER_STRONG);
                q(g, cx - 2 + reach, cy + dy, cx - 1 + reach, cy + dy + 1, BwrStyle.BORDER_STRONG);
            }
        }
        done(g);
    }

    /**
     * The turbine symbol of a mimic line, centred on {@code (cx, cy)}: a casing that widens the way the steam goes (narrow
     * at the inlet, wide at the exhaust). Filled in {@code colour} while it runs; an outline in grey while it is stopped.
     */
    public static void mimicTurbine(GuiGraphics g, int cx, int cy, boolean running, int colour) {
        for (int i = 0; i <= 10; i++) {
            int half = 2 + (i * 4 + 5) / 10;
            int px = cx - 5 + i;
            if (running || i == 0 || i == 10) {
                q(g, px, cy - half, px + 1, cy + half + 1, running ? colour : BwrStyle.BORDER_STRONG);
            } else {
                q(g, px, cy - half, px + 1, cy - half + 1, BwrStyle.BORDER_STRONG);
                q(g, px, cy + half, px + 1, cy + half + 1, BwrStyle.BORDER_STRONG);
            }
        }
        done(g);
    }

    /** The valve symbol of a mimic line, centred on {@code (cx, cy)}: a bow tie, filled in {@code colour} while open and an outline while shut. */
    public static void mimicValve(GuiGraphics g, int cx, int cy, boolean open, int colour) {
        for (int i = 0; i <= 5; i++) {
            int half = 5 - i;
            int c = open ? colour : BwrStyle.BORDER_STRONG;
            if (open || i == 0) {
                q(g, cx - 5 + i, cy - half, cx - 4 + i, cy + half + 1, c);
                q(g, cx + 5 - i, cy - half, cx + 6 - i, cy + half + 1, c);
            } else {
                q(g, cx - 5 + i, cy - half, cx - 4 + i, cy - half + 1, c);
                q(g, cx - 5 + i, cy + half, cx - 4 + i, cy + half + 1, c);
                q(g, cx + 5 - i, cy - half, cx + 6 - i, cy - half + 1, c);
                q(g, cx + 5 - i, cy + half, cx + 6 - i, cy + half + 1, c);
            }
        }
        done(g);
    }

    // ---------------------------------------------------------------
    // Lamps
    // ---------------------------------------------------------------

    /** The rows of each 7 x 7 silhouette, as {@code {from, to}} pairs (to exclusive); {@code {0, 0}} is an empty row. */
    private static final int[][] CIRCLE = {{2, 5}, {1, 6}, {0, 7}, {0, 7}, {0, 7}, {1, 6}, {2, 5}};
    private static final int[][] TRIANGLE = {{3, 4}, {2, 5}, {2, 5}, {1, 6}, {1, 6}, {0, 7}, {0, 7}};
    private static final int[][] DIAMOND = {{3, 4}, {2, 5}, {1, 6}, {0, 7}, {1, 6}, {2, 5}, {3, 4}};
    private static final int[][] SQUARE = {{0, 0}, {1, 6}, {1, 6}, {1, 6}, {1, 6}, {1, 6}, {0, 0}};
    private static final int[] LENS_LIGHT = new int[Status.values().length];
    private static final int[] LENS_SHADE = new int[Status.values().length];

    static {
        for (Status status : Status.values()) {
            LENS_LIGHT[status.ordinal()] = mix(status.colour, 0xFFFFFFFF, 0.5);
            LENS_SHADE[status.ordinal()] = mix(status.colour, 0xFF000000, 0.28);
        }
    }

    /**
     * A 7 x 7 indicator lamp: a lit lens in a black collar. The lens keeps the silhouette that identifies the status
     * without colour: circle (normal), triangle (caution), diamond (alarm), square (info); a lamp that is off is a dark
     * lens in a ring. The collar reaches one pixel outside the 7 x 7 box.
     */
    public static void statusIcon(GuiGraphics g, int x, int y, Status status) {
        Shape shape = status.shape;
        if (shape == Shape.NONE) {
            return;
        }
        int[][] rows = switch (shape) {
            case TRIANGLE -> TRIANGLE;
            case DIAMOND -> DIAMOND;
            case SQUARE -> SQUARE;
            default -> CIRCLE;
        };
        int first = -1;
        int last = -1;
        for (int r = 0; r < 7; r++) {
            int[] row = rows[r];
            if (row[1] > row[0]) {
                if (first < 0) {
                    first = r;
                }
                last = r;
                q(g, x + row[0] - 1, y + r, x + row[1] + 1, y + r + 1, BwrStyle.GLASS);
            }
        }
        q(g, x + rows[first][0], y + first - 1, x + rows[first][1], y + first, BwrStyle.GLASS);
        q(g, x + rows[last][0], y + last + 1, x + rows[last][1], y + last + 2, BwrStyle.GLASS);
        if (shape == Shape.RING) {
            int c = status.colour;
            q(g, x + 2, y, x + 5, y + 1, c);
            q(g, x + 1, y + 1, x + 2, y + 2, c);
            q(g, x + 5, y + 1, x + 6, y + 2, c);
            q(g, x, y + 2, x + 1, y + 5, c);
            q(g, x + 6, y + 2, x + 7, y + 5, c);
            q(g, x + 1, y + 5, x + 2, y + 6, c);
            q(g, x + 5, y + 5, x + 6, y + 6, c);
            q(g, x + 2, y + 6, x + 5, y + 7, c);
            q(g, x + 2, y + 1, x + 5, y + 2, BwrStyle.LAMP_OFF);
            q(g, x + 1, y + 2, x + 6, y + 5, BwrStyle.LAMP_OFF);
            q(g, x + 2, y + 5, x + 5, y + 6, BwrStyle.LAMP_OFF);
            done(g);
            return;
        }
        for (int r = first; r <= last; r++) {
            int[] row = rows[r];
            int c = r == first ? LENS_LIGHT[status.ordinal()] : r == last ? LENS_SHADE[status.ordinal()] : status.colour;
            q(g, x + row[0], y + r, x + row[1], y + r + 1, c);
        }
        // the glint of the lens: one bright pixel towards the top left
        int glint = first + 1;
        q(g, x + rows[glint][0] + (shape == Shape.SQUARE ? 0 : 1), y + glint, x + rows[glint][0] + (shape == Shape.SQUARE ? 1 : 2), y + glint + 1,
                LENS_LIGHT[status.ordinal()]);
        done(g);
    }

    // ---------------------------------------------------------------
    // Text
    // ---------------------------------------------------------------

    /**
     * A label that was written in capitals, as the style shows it: in sentence case ("LOAD" shows as "Load", "K-INF" as
     * "K-inf"). The label itself, which a screen reader says and a lookup matches, is not changed. Other text is returned as it is.
     */
    public static String sentence(String s) {
        if (legacy) {
            return sentenceUncached(s);
        }
        String hit = SENTENCES.get(s);
        if (hit == null) {
            hit = sentenceUncached(s);
            if (SENTENCES.size() >= SHAPED_LIMIT) {
                SENTENCES.clear();
            }
            SENTENCES.put(s, hit);
        }
        return hit;
    }

    private static String sentenceUncached(String s) {
        if (s.length() > 1 && s.chars().anyMatch(Character::isLetter) && s.equals(s.toUpperCase(Locale.ROOT))) {
            return s.charAt(0) + s.substring(1).toLowerCase(Locale.ROOT);
        }
        return s;
    }

    /** The string as the type shows it (the header type is upper case). */
    public static String styled(String s, Type type) {
        return type.upper ? s.toUpperCase(Locale.ROOT) : s;
    }

    /** One string as the style draws it: its glyph sequence and that sequence's width at scale 1. */
    private record Shaped(FormattedCharSequence sequence, int width) {
    }

    /** Most strings a type keeps shaped, and most sentence-case labels kept: a screen shows well under a hundred of either, so this only stops a leak. */
    private static final int SHAPED_LIMIT = 1024;
    private static final java.util.HashMap<String, String> SENTENCES = new java.util.HashMap<>();
    @SuppressWarnings("unchecked")
    private static final java.util.HashMap<String, Shaped>[] SHAPED = new java.util.HashMap[Type.values().length];
    private static Object shapedLanguage;
    private static Font shapedFont;

    static {
        for (int i = 0; i < SHAPED.length; i++) {
            SHAPED[i] = new java.util.HashMap<>();
        }
    }

    /**
     * Forgets every shaped string. Building a glyph sequence (bidirectional reordering) and measuring it is most of the
     * cost of laying text out, and a panel draws the same few dozen strings every frame, so they are kept; a font or a
     * language change (a resource reload) makes them stale.
     */
    public static void clearTextCache() {
        for (var map : SHAPED) {
            map.clear();
        }
        SENTENCES.clear();
        shapedLanguage = null;
        shapedFont = null;
    }

    private static Shaped shape(String s, Type type, Font font) {
        Component c = Component.literal(styled(s, type));
        FormattedCharSequence sequence = (type.bold ? c.copy().withStyle(ChatFormatting.BOLD) : c).getVisualOrderText();
        return new Shaped(sequence, font.width(sequence));
    }

    private static Shaped shaped(String s, Type type) {
        Font font = font();
        if (legacy) {
            return shape(s, type, font);
        }
        Object language = Language.getInstance();
        if (language != shapedLanguage || font != shapedFont) {
            clearTextCache();
            shapedLanguage = language;
            shapedFont = font;
        }
        var map = SHAPED[type.ordinal()];
        Shaped hit = map.get(s);
        if (hit == null) {
            if (map.size() >= SHAPED_LIMIT) {
                map.clear();
            }
            hit = shape(s, type, font);
            map.put(s, hit);
        }
        return hit;
    }

    private static FormattedCharSequence sequence(String s, Type type) {
        return shaped(s, type).sequence();
    }

    public static int width(String s, Type type) {
        return shaped(s, type).width() * type.scale;
    }

    public static int height(Type type) {
        return font().lineHeight * type.scale;
    }

    /** Draws {@code s} at {@code (x, y)} (top-left) in the type's own colour. */
    public static void text(GuiGraphics g, String s, int x, int y, Type type) {
        text(g, s, x, y, type, type.colour);
    }

    public static void text(GuiGraphics g, String s, int x, int y, Type type, int colour) {
        text(g, s, x, y, type, colour, 1);
    }

    /**
     * Draws {@code s} enlarged by a whole {@code zoom} on top of the type's own scale, with {@code (x, y)} the top-left in
     * screen pixels (so the probe sees where the text really is). The guide's book is laid out at a fixed design size and
     * drawn zoomed to fit the window; text zoomed by a whole number stays crisp.
     */
    public static void text(GuiGraphics g, String s, int x, int y, Type type, int colour, int zoom) {
        if (probing && !s.isEmpty()) {
            PROBE.add(new DrawnText(x, y, width(s, type) * zoom, height(type) * zoom, clipDepth > 0, s));
        }
        FormattedCharSequence sequence = sequence(s, type);
        if (batchDepth > 0) {
            queueText(g, sequence, x, y, type.scale * zoom, colour);
            return;
        }
        drawNow(g, font(), sequence, x, y, type.scale * zoom, colour);
    }

    /** Right-aligns {@code s} so that it ends at {@code right}. */
    public static void textRight(GuiGraphics g, String s, int right, int y, Type type, int colour) {
        text(g, s, right - width(s, type), y, type, colour);
    }

    /** Centres {@code s} on {@code cx}. */
    public static void textCentred(GuiGraphics g, String s, int cx, int y, Type type, int colour) {
        text(g, s, cx - width(s, type) / 2, y, type, colour);
    }

    /** Whether {@code s} would be cut by {@link #fit}. */
    public static boolean overflows(String s, Type type, int maxWidth) {
        return width(s, type) > maxWidth;
    }

    /** {@code s} cut to {@code maxWidth} with an ellipsis when it does not fit. */
    public static String fit(String s, Type type, int maxWidth) {
        if (maxWidth <= 0) {
            return "";
        }
        if (width(s, type) <= maxWidth) {
            return s;
        }
        String dots = "...";
        int budget = maxWidth - width(dots, type);
        if (budget <= 0) {
            return "";
        }
        Font font = font();
        String cut = font.plainSubstrByWidth(styled(s, type), budget / type.scale);
        // plainSubstrByWidth measures the regular weight; trim again for bold.
        while (!cut.isEmpty() && width(cut, type) > budget) {
            cut = cut.substring(0, cut.length() - 1);
        }
        return cut + dots;
    }

    /**
     * Word-wraps {@code s} to {@code width} as plain strings (a newline starts a new line). With {@code maxLines} above zero
     * the text is cut to that many lines and the last one ends in an ellipsis. Never empty.
     */
    public static List<String> wrapStrings(String s, int width, Type type, int maxLines) {
        List<String> out = new ArrayList<>();
        int limit = Math.max(8, width);
        for (String paragraph : s.split("\n", -1)) {
            StringBuilder current = new StringBuilder();
            for (String word : paragraph.split(" ")) {
                String trial = current.length() == 0 ? word : current + " " + word;
                if (width(trial, type) <= limit) {
                    current = new StringBuilder(trial);
                } else if (current.length() == 0) {
                    String rest = word;
                    while (width(rest, type) > limit) {
                        String part = font().plainSubstrByWidth(rest, limit / type.scale);
                        if (part.isEmpty()) {
                            break;
                        }
                        out.add(part);
                        rest = rest.substring(part.length());
                    }
                    current = new StringBuilder(rest);
                } else {
                    out.add(current.toString());
                    current = new StringBuilder(word);
                }
            }
            out.add(current.toString());
        }
        if (maxLines > 0 && out.size() > maxLines) {
            StringBuilder tail = new StringBuilder(out.get(maxLines - 1));
            for (int i = maxLines; i < out.size(); i++) {
                tail.append(' ').append(out.get(i));
            }
            List<String> cut = new ArrayList<>(out.subList(0, maxLines - 1));
            cut.add(fit(tail.toString(), type, limit));
            return cut;
        }
        return out;
    }

    /** Word-wraps {@code s} to {@code width}; never empty. */
    public static List<FormattedCharSequence> wrap(String s, int width) {
        List<FormattedCharSequence> lines = font().split(FormattedText.of(s), Math.max(8, width));
        return lines.isEmpty() ? List.of(FormattedCharSequence.EMPTY) : lines;
    }
}
