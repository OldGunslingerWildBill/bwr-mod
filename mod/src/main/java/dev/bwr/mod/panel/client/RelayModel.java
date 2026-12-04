package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayFace;
import dev.bwr.mod.panel.component.RelayLogic;

/**
 * Interlock relay: a dark housing with a status window (NORMAL green, TRIPPED red, BYPASSED amber), a row of four
 * first-out lamps with their names under them (the lamps of channels not in use stay dark), and the RESET and TEST buttons.
 * It draws what the server says ({@link RelayStatusView}): the state is output 0, a lamp is its channel's output, and BYPASSED
 * is the bypass input. A lamp that is not lit red shows its channel: dim amber while its condition is present, flashing
 * amber while its delay runs, a grey bar while it is blocked. A line under the status word says whether RESET is ready.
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
    /**
     * How much of the lamp band's height a first-out lamp takes. The rest, and the gap down to the buttons, is the lamp's
     * name: at 0.62 the names were about half a cell tall and could not be read from the operator's seat.
     */
    private static final float LAMP_SHARE = 0.42f;
    /** The names may run this far down, into the gap above the buttons (a fraction of the height). */
    private static final float NAMES_BOTTOM = RelayFace.LAMPS_BOTTOM + 0.03f;

    private static float windowX(float w) {
        return w * RelayFace.SIDE;
    }

    private static float windowW(float w) {
        return w * (1.0f - 2 * RelayFace.SIDE);
    }

    /** Side of one first-out lamp, and the left edge of lamp {@code i}: four lamps share the window's width. */
    private static float lamp(float w, float h) {
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        return Math.min(pitch * 0.62f, h * (RelayFace.LAMPS_BOTTOM - RelayFace.LAMPS_TOP) * LAMP_SHARE);
    }

    private static float lampX(float w, int i, float lamp) {
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        return windowX(w) + pitch * i + (pitch - lamp) / 2.0f;
    }

    private static float lampY(float h, float lamp) {
        return h * RelayFace.LAMPS_TOP + (h * (RelayFace.LAMPS_BOTTOM - RelayFace.LAMPS_TOP) * (LAMP_SHARE + 0.06f) - lamp) / 2.0f;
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
            sink.box(x - lamp * 0.08f, y - lamp * 0.08f, lamp * 1.16f, lamp * 1.16f, HOUSING_TOP, HOUSING_TOP + 0.3f, ModelDraw.BEZEL, false);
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
        RelayStatusView status = RelayStatusView.of(component);
        boolean tripped = status.tripped();
        boolean bypassed = status.bypassed();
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
            float lx = lampX(w, i, lamp);
            float ly = lampY(h, lamp);
            if (status.firstOut(i)) {
                context.box(lx, ly, lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.7f, LAMP_RED, true);
            } else if (status.blocked(i)) {
                // Blocked: the condition was already there when the relay was wired, edited or loaded, so this channel
                // cannot trip until it has cleared once. A grey bar across a dark lamp, like a tagged-out switch.
                context.box(lx, ly + lamp * 0.36f, lamp, lamp * 0.28f, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.NO_SIGNAL, false);
            } else if (status.timing(i)) {
                if (context.blinkOn(2.0f)) {
                    context.box(lx, ly, lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
                }
            } else if (status.active(i)) {
                context.box(lx, ly, lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
            } else if (status.conditionPresent(i)) {
                context.box(lx, ly, lamp, lamp, HOUSING_TOP, HOUSING_TOP + 0.7f, QuadSink.shade(ModelDraw.AMBER, 0.5f), false);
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
        // A trip made with the TEST button says so: it looks like a real one otherwise, and it has no first-out lamp.
        String word = mode == 2 ? (status.byTest() ? "TEST TRIP" : "TRIPPED") : mode == 1 ? "BYPASSED" : "NORMAL";
        String under = underLine(status, data, mode);
        int ink = mode == 0 ? ModelDraw.ENGRAVED : DARK_INK;
        if (under.isEmpty()) {
            // The word sits in the middle of the window (it used to hang in the top 70 % with a blank band below).
            ModelDraw.centreText(context, word, sx, sy + sh * 0.15f, sw, sh * 0.7f, HOUSING_TOP + 0.7f, ink, mode != 0);
        } else {
            ModelDraw.centreText(context, word, sx, sy + sh * 0.07f, sw, sh * 0.56f, HOUSING_TOP + 0.7f, ink, mode != 0);
            ModelDraw.centreText(context, under, sx, sy + sh * 0.66f, sw * 1.0f, sh * 0.27f, HOUSING_TOP + 0.7f, ink, mode != 0);
        }
        float pitch = windowW(w) / RelayLogic.CHANNELS;
        float nameTop = lampY(h, lamp) + lamp * 1.12f;
        float nameH = h * NAMES_BOTTOM - nameTop;
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            if (status.wiredOutside(i)) {
                // Wired but not in use: an amber outline around the dark lamp, so the ignored channel can be found.
                float lx = lampX(w, i, lamp);
                float ly = lampY(h, lamp);
                float t = lamp * 0.14f;
                context.box(lx, ly, lamp, t, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
                context.box(lx, ly + lamp - t, lamp, t, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
                context.box(lx, ly + t, t, lamp - 2 * t, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
                context.box(lx + lamp - t, ly + t, t, lamp - 2 * t, HOUSING_TOP, HOUSING_TOP + 0.7f, ModelDraw.AMBER, true);
            }
        }
        for (int i = 0; i < RelayLogic.CHANNELS && nameH > 0; i++) {
            String name = data.names[i].isEmpty() ? NUMBERS[i] : data.names[i];
            ModelDraw.centreText(context, name, windowX(w) + pitch * i + pitch * 0.03f, nameTop, pitch * 0.94f, nameH, HOUSING_TOP + 0.05f,
                    i < data.logic.channels ? ModelDraw.ENGRAVED : ModelDraw.NO_SIGNAL, false);
        }
        float labelTop = by + bh * 0.64f;
        float labelH = h * RelayFace.BUTTONS_BOTTOM - labelTop;
        ModelDraw.centreText(context, "RESET", buttonX(w, RelayFace.RESET), labelTop, buttonW(w), labelH, HOUSING_TOP + 0.05f,
                ModelDraw.ENGRAVED, false);
        ModelDraw.centreText(context, "TEST", buttonX(w, RelayFace.TEST), labelTop, buttonW(w), labelH, HOUSING_TOP + 0.05f,
                ModelDraw.ENGRAVED, false);
    }

    /**
     * The small line under the status word: whether a tripped relay would take a RESET, and, while it is not tripped,
     * whether a delay is running, a channel is blocked or a condition is present. A channel wired above "Channels in
     * use" comes first: the relay ignores it, which is the commonest reason a relay "does not trip". Empty when there is
     * nothing to say.
     */
    private static String underLine(RelayStatusView status, RelayData data, int mode) {
        if (status.anyWiredOutside()) {
            return "CH NOT IN USE"; // an input is wired above "Channels in use": the relay ignores it
        }
        if (mode == 2) {
            return status.resetReady() ? "RESET READY" : "CONDITION IN";
        }
        boolean timing = false;
        boolean blocked = false;
        boolean present = false;
        for (int i = 0; i < RelayLogic.CHANNELS && i < data.logic.channels; i++) {
            timing |= status.timing(i);
            blocked |= status.blocked(i);
            present |= status.conditionPresent(i);
        }
        return mode == 1 ? (present ? "CONDITION IN" : "") : timing ? "TIMING" : blocked ? "BLOCKED" : present ? "CONDITION IN" : "";
    }
}
