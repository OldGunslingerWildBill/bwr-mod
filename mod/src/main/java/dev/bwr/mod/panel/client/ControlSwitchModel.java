package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.ControlSwitchData;
import dev.bwr.mod.panel.component.LampData;
import dev.bwr.mod.panel.component.PanelComponent;

/**
 * Pistol-grip control switch, US plant practice: turn right for the on action
 * (start, open a valve, close a breaker), left for the off action. A green
 * lamp (off: stopped / closed valve) sits top left over the off side and a red
 * lamp (on: running / open valve) top right over the on side, each captioned;
 * the handle swings to the left position (-1) / NORMAL (up) / the right
 * position (+1), and the name of the current position is along the bottom.
 * Lamps are driven by the inputs (0 red, 1 green) and glow
 * full-bright; no signal leaves them dark. Each lens is engraved in white, as real
 * plant lamp lenses are, by the switch's Device: CLOSE on the red one and OPEN on the green one
 * for a breaker (red = closed = on), OPEN on the red one and CLOSED on the green one for a valve
 * (red = valve open). Fixed text: only the Device chooses it.
 * Everything is laid out in fractions
 * of the footprint so the larger size scales the same way.
 */
public final class ControlSwitchModel implements ComponentModel {
    /** Lamp centres as a fraction of the width: green (off) on the left, red (on) on the right, over the side they belong to. */
    public static final float GREEN_X = 0.25f;
    public static final float RED_X = 0.75f;
    /** The engraving of a breaker switch's lamp lenses: fixed, uppercase, white (a valve switch reads OPEN / CLOSED: {@link ControlSwitchData#redEngraving}). */
    public static final String RED_LENS_TEXT = dev.bwr.mod.panel.model.FlagLegend.CLOSE;
    public static final String GREEN_LENS_TEXT = dev.bwr.mod.panel.model.FlagLegend.OPEN;
    public static final int LENS_INK = dev.bwr.mod.panel.model.FlagLegend.INK;
    /** How much of a lens's edge is left clear on each side of its engraving. */
    private static final float LENS_MARGIN = 0.12f;
    /** The lens stands 1.8 (dark) or 1.9 (lit) above the face; the engraving is a hair above the lit lens. */
    private static final float LENS_TEXT_Z = 1.93f;

    /**
     * The box the engraving of the lens centred at {@code centreX} cells is fitted into: {@code {x, y, w, h}} in cells. One line, as
     * large as fits the lens less its margin, so CLOSE and OPEN scale with the switch.
     */
    public static float[] lensTextBox(float centreX, float lampY, float lamp) {
        float inner = lamp * (1.0f - 2.0f * LENS_MARGIN);
        return new float[] {centreX - inner / 2.0f, lampY + lamp * LENS_MARGIN, inner, inner};
    }

    /** Edge of a lamp lens. */
    private static float lamp(PanelComponent component) {
        return component.w() * 0.36f;
    }

    private static float lampY(PanelComponent component) {
        return component.h() * 0.04f;
    }

    private static float centreY(PanelComponent component) {
        return component.h() * 0.64f;
    }

    private static float radius(PanelComponent component) {
        return Math.min(component.w() * 0.27f, component.h() * 0.18f);
    }

    @Override
    public void buildStatic(QuadSink sink, PanelComponent component) {
        float w = component.w();
        float h = component.h();
        sink.box(0, 0, w, h, 0, 1.0f, ModelDraw.HOUSING, false);
        float lamp = lamp(component);
        float y = lampY(component);
        sink.box(w * GREEN_X - lamp / 2, y, lamp, lamp, 0.8f, 1.8f, QuadSink.shade(ModelDraw.GREEN, 0.22f), false);
        sink.box(w * RED_X - lamp / 2, y, lamp, lamp, 0.8f, 1.8f, QuadSink.shade(ModelDraw.RED, 0.22f), false);
        // Escutcheon the handle turns on.
        float cx = w / 2.0f;
        float cy = centreY(component);
        float r = radius(component);
        sink.box(cx - r, cy - r, 2 * r, 2 * r, 1.0f, 2.2f, ModelDraw.STEEL, false);
    }

    @Override
    public void renderDynamic(PanelRenderContext context, PanelComponent component) {
        ControlSwitchData data = (ControlSwitchData) component.data();
        float w = component.w();
        float h = component.h();
        float lamp = lamp(component);
        float y = lampY(component);
        float edge = lamp * 0.08f;
        boolean red = LampData.active(component.input(0));
        boolean green = LampData.active(component.input(1));
        if (red) {
            context.box(w * RED_X - lamp / 2 + edge, y + edge, lamp - 2 * edge, lamp - 2 * edge, 0.8f, 1.9f, ModelDraw.RED, true);
        }
        if (green) {
            context.box(w * GREEN_X - lamp / 2 + edge, y + edge, lamp - 2 * edge, lamp - 2 * edge, 0.8f, 1.9f, ModelDraw.GREEN, true);
        }
        if (context.lod() == PanelRenderContext.LOD_FULL) {
            // The engraved lenses, close up only like all engraved text: white on the lit lens (and glowing with it) and on the dark one.
            // The words follow the Device: CLOSE / OPEN on a breaker, OPEN / CLOSED on a valve.
            float[] r = lensTextBox(w * RED_X, y, lamp);
            ModelDraw.centreText(context, ControlSwitchData.redEngraving(data.device), r[0], r[1], r[2], r[3], LENS_TEXT_Z, LENS_INK, red);
            float[] g = lensTextBox(w * GREEN_X, y, lamp);
            ModelDraw.centreText(context, ControlSwitchData.greenEngraving(data.device), g[0], g[1], g[2], g[3], LENS_TEXT_Z, LENS_INK, green);
        }
        int position = Math.max(-1, Math.min(1, (int) Math.round(component.output(0))));
        float cx = w / 2.0f;
        float cy = centreY(component);
        float r = radius(component);
        // The same angle as the baked models: clockwise to the right position (+1), so the bar points at the side it was turned to.
        float angle = (float) Math.toRadians(dev.bwr.mod.panel.model.Poses.controlSwitchAngle(position));
        ModelDraw.bar(context, cx, cy, angle, r * 1.5f, r * 0.34f, 3.2f, ModelDraw.RECESS, false);
        float hub = r * 0.22f;
        context.box(cx - hub, cy - hub, 2 * hub, 2 * hub, 2.2f, 3.6f, ModelDraw.RECESS, false);
        if (context.lod() == PanelRenderContext.LOD_FULL) {
            float captionY = y + lamp + h * 0.01f;
            float captionH = h * 0.14f;
            ModelDraw.centreText(context, data.greenText, 0.2f, captionY, w / 2 - 0.4f, captionH, 1.0f, ModelDraw.ENGRAVED, false);
            ModelDraw.centreText(context, data.redText, w / 2 + 0.2f, captionY, w / 2 - 0.4f, captionH, 1.0f, ModelDraw.ENGRAVED, false);
            String current = position < 0 ? data.closeText : position == 0 ? data.normalText : data.openText;
            float bottom = cy + r + h * 0.02f;
            ModelDraw.centreText(context, current, 0.3f, bottom, w - 0.6f, h - bottom - 0.2f, 1.0f, ModelDraw.AMBER, false);
        }
    }
}
