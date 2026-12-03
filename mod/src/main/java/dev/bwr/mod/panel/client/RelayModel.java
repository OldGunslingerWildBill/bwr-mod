package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayFace;
import dev.bwr.mod.panel.component.RelayLogic;
import dev.bwr.mod.panel.component.RelayType;

/**
 * Interlock relay: a dark housing with a status window (NORMAL green, TRIPPED red, BYPASSED amber), a row of four
 * first-out lamps with their names under them (the lamps of channels not in use stay dark), and the RESET and TEST buttons.
 * It draws what the server says: the state is output 0, a lamp is its channel's output, and BYPASSED is the bypass input.
 * The same font-scaled legends as the annunciator control module; at small sizes the distance fade drops them.
 */
final class RelayModel implements ComponentModel {
    private static final float HOUSING_TOP = 1.0f;
    private static final int NORMAL_GREEN = 0x30B050;
    private static final int LAMP_RED = 0xE02020;
    private static final int RESET_CAP = 0x4FA0E0;
    private static final int TEST_CAP = 0xE8A820;
    private static final int DARK_INK = 0x101214;
    private static final String[] NUMBERS = {"1", "2", "3", "4"};

    private static float windowX(float w) {
        return w * RelayFace.SIDE;
    }

    private static float windowW(float w) {
        return w * (1.0f - 2 * RelayFace.SIDE);
    }

    /** Side of one first-out lamp, and the left edge of lamp {@code i}: four lamps share the window's width. */
    private static float lamp(float w, float h) {
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        return Math.min(pitch * 0.62f, h * (RelayFace.LAMPS_BOTTOM - RelayFace.LAMPS_TOP) * 0.62f);
    }

    private static float lampX(float w, int i, float lamp) {
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        return windowX(w) + pitch * i + (pitch - lamp) / 2.0f;
    }

    private static float lampY(float h, float lamp) {
        return h * RelayFace.LAMPS_TOP + (h * (RelayFace.LAMPS_BOTTOM - RelayFace.LAMPS_TOP) * 0.58f - lamp) / 2.0f;
    }

    private static float buttonW(float w) {
        return (windowW(w) - w * RelayFace.GAP) / 2.0f;
    }

    private static float buttonX(float w, int button) {
        return windowX(w) + button * (buttonW(w) + w * RelayFace.GAP);
    }

    @Override
    public void buildStatic(QuadSink sink, PanelComponent component) {
        float w = component.w();
        float h = component.h();
        sink.box(0, 0, w, h, 0, HOUSING_TOP, ModelDraw.HOUSING, false);
        float wh = h * (RelayFace.STATUS_BOTTOM - RelayFace.STATUS_TOP);
        sink.box(windowX(w), h * RelayFace.STATUS_TOP, windowW(w), wh, HOUSING_TOP, HOUSING_TOP + 0.3f, ModelDraw.BEZEL, false);
        float ring = Math.min(w, h) * 0.02f;
        sink.box(windowX(w) + ring, h * RelayFace.STATUS_TOP + ring, windowW(w) - 2 * ring, wh - 2 * ring, HOUSING_TOP,
                HOUSING_TOP + 0.5f, ModelDraw.RECESS, false);
        float lamp = lamp(w, h);
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            float x = lampX(w, i, lamp);
            float y = lampY(h, lamp);
            sink.box(x - lamp * 0.12f, y - lamp * 0.12f, lamp * 1.24f, lamp * 1.24f, HOUSING_TOP, HOUSING_TOP + 0.3f, ModelDraw.BEZEL, false);
            sink.box(x, y, lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.5f, QuadSink.shade(LAMP_RED, 0.22f), false);
        }
        float bh = h * (RelayFace.BUTTONS_BOTTOM - RelayFace.BUTTONS_TOP);
        float by = h * RelayFace.BUTTONS_TOP;
        float stand = Math.min(1.0f, Math.min(w, h) / 12.0f);
        for (int b = 0; b < 2; b++) {
            sink.box(buttonX(w, b), by, buttonW(w), bh * 0.62f, HOUSING_TOP, HOUSING_TOP + 0.3f * stand, ModelDraw.BEZEL, false);
        }
    }

    @Override
    public void renderDynamic(PanelRenderContext context, PanelComponent component) {
        RelayData data = (RelayData) component.data();
        float w = component.w();
        float h = component.h();
        boolean tripped = component.output(RelayType.STATE_OUTPUT) > 0.5;
        double bypass = component.input(RelayType.BYPASS_INPUT);
        boolean bypassed = !Double.isNaN(bypass) && bypass >= 0.5;
        // A relay that is bypassed and not tripped says BYPASSED; a trip that is already in stays TRIPPED until reset.
        int mode = tripped ? 2 : bypassed ? 1 : 0;
        float wh = h * (RelayFace.STATUS_BOTTOM - RelayFace.STATUS_TOP);
        float ring = Math.min(w, h) * 0.02f;
        float sx = windowX(w) + ring;
        float sy = h * RelayFace.STATUS_TOP + ring;
        float sw = windowW(w) - 2 * ring;
        float sh = wh - 2 * ring;
        int windowColor = mode == 2 ? LAMP_RED : mode == 1 ? ModelDraw.AMBER : QuadSink.shade(NORMAL_GREEN, 0.55f);
        context.box(sx, sy, sw, sh, HOUSING_TOP, HOUSING_TOP + 0.6f, windowColor, mode != 0);

        float lamp = lamp(w, h);
        for (int i = 0; i < RelayLogic.CHANNELS && i < data.logic.channels; i++) {
            if (component.output(1 + i) > 0.5) {
                context.box(lampX(w, i, lamp), lampY(h, lamp), lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.7f, LAMP_RED, true);
            }
        }
        float bh = h * (RelayFace.BUTTONS_BOTTOM - RelayFace.BUTTONS_TOP);
        float by = h * RelayFace.BUTTONS_TOP;
        float stand = Math.min(1.0f, Math.min(w, h) / 12.0f);
        float inset = Math.min(buttonW(w), bh) * 0.12f;
        for (int b = 0; b < 2; b++) {
            context.box(buttonX(w, b) + inset, by + inset, buttonW(w) - 2 * inset, bh * 0.62f - 2 * inset, HOUSING_TOP,
                    HOUSING_TOP + 1.6f * stand, QuadSink.shade(b == RelayFace.RESET ? RESET_CAP : TEST_CAP, 0.85f), false);
        }
        if (context.lod() < PanelRenderContext.LOD_FULL) {
            return;
        }
        if (!data.legend.isEmpty()) {
            ModelDraw.centreText(context, data.legend, windowX(w), h * RelayFace.LEGEND_TOP, windowW(w),
                    h * (RelayFace.LEGEND_BOTTOM - RelayFace.LEGEND_TOP), HOUSING_TOP + 0.05f, ModelDraw.ENGRAVED, false);
        }
        String word = mode == 2 ? "TRIPPED" : mode == 1 ? "BYPASSED" : "NORMAL";
        ModelDraw.centreText(context, word, sx, sy, sw, sh * 0.7f, HOUSING_TOP + 0.7f, mode == 0 ? ModelDraw.ENGRAVED : DARK_INK, mode != 0);
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        float nameTop = lampY(h, lamp) + lamp * 1.25f;
        float nameH = h * RelayFace.LAMPS_BOTTOM - nameTop;
        for (int i = 0; i < RelayLogic.CHANNELS && nameH > 0; i++) {
            String name = data.names[i].isEmpty() ? NUMBERS[i] : data.names[i];
            ModelDraw.centreText(context, name, windowX(w) + pitch * i, nameTop, pitch, nameH, HOUSING_TOP + 0.05f,
                    i < data.logic.channels ? ModelDraw.ENGRAVED : ModelDraw.NO_SIGNAL, false);
        }
        float labelTop = by + bh * 0.64f;
        float labelH = h * RelayFace.BUTTONS_BOTTOM - labelTop;
        ModelDraw.centreText(context, "RESET", buttonX(w, RelayFace.RESET), labelTop, buttonW(w), labelH, HOUSING_TOP + 0.05f,
                ModelDraw.ENGRAVED, false);
        ModelDraw.centreText(context, "TEST", buttonX(w, RelayFace.TEST), labelTop, buttonW(w), labelH, HOUSING_TOP + 0.05f,
                ModelDraw.ENGRAVED, false);
    }
}
