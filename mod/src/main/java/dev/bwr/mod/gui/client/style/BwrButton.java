package dev.bwr.mod.gui.client.style;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;

import java.util.Objects;

/**
 * The style's button: primary (the one action a panel is for), secondary (everything else) and danger (an action
 * that cannot be taken back, such as a scram). It is still a vanilla {@link Button}, so the keyboard (Tab, Enter and
 * Space), narration and click sound work as everywhere else; what changes is the look. It is a push-button cap in a
 * black collar: lit along the top and the left, shadowed along the bottom, and its four states are
 * <ul>
 *   <li>hover: a lighter cap and a cream edge;</li>
 *   <li>pressed: a darker cap with the bevel turned inside out and the label one pixel down, for as long as the mouse
 *       button is held;</li>
 *   <li>focus: a white ring one pixel outside the control, visible on every surface;</li>
 *   <li>disabled: flat, with no bevel, the sub-panel's colour and disabled text.</li>
 * </ul>
 * A button may carry a lamp in its cap for a state it holds ({@link #lamp}), and a control that cannot be taken back
 * sits in a guard frame of hazard stripes ({@link #guarded}).
 * Every button has a tooltip (the constructor insists), shown on hover and on keyboard focus; a label that does not
 * fit is cut with an ellipsis and the tooltip then starts with the whole label.
 */
public final class BwrButton extends Button {

    public enum Variant {
        PRIMARY, SECONDARY, DANGER
    }

    /** Room kept at the sides of the label: 3 px each, so a six-letter label fits a 42 px button. */
    private static final int FACE_PAD = 6;
    /** Thickness of the hazard-striped guard frame. */
    private static final int GUARD = 3;
    /** Room the selector arrows take at the right of the cap. */
    private static final int CYCLE = 9;

    private final Variant variant;
    private String tooltipText;
    private boolean pressed;
    private String tooltipFor = "";
    private java.util.function.Supplier<BwrStyle.Status> lamp;
    private boolean guarded;
    private boolean cycles;

    /**
     * Marks the button as a selector: its label is the position it is in, and a press moves it to the next one. The cap
     * carries two small arrows at the right for that, and the label keeps the capitals or the case it was given.
     */
    public BwrButton cycles() {
        this.cycles = true;
        return this;
    }

    /** Shows a lamp in the cap, before the label: the state this button holds (NONE for no lamp, OFF for a dark one). */
    public BwrButton lamp(java.util.function.Supplier<BwrStyle.Status> lamp) {
        this.lamp = lamp;
        return this;
    }

    /** Puts the cap inside a guard frame of hazard stripes. Only for a scram, an abort or another action that cannot be taken back. */
    public BwrButton guarded() {
        this.guarded = true;
        return this;
    }

    private int facePad() {
        BwrStyle.Status st = lamp == null ? BwrStyle.Status.NONE : lamp.get();
        return FACE_PAD + (guarded ? 2 * GUARD : 0) + (st == BwrStyle.Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1) + (cycles ? CYCLE : 0);
    }

    public BwrButton(Variant variant, Component label, Component tooltip, Button.OnPress onPress) {
        super(0, 0, 80, BwrStyle.CONTROL, label, onPress, DEFAULT_NARRATION);
        this.variant = variant;
        this.tooltipText = tooltip.getString();
        refreshTooltip();
    }

    public static BwrButton primary(String label, String tooltip, Button.OnPress onPress) {
        return new BwrButton(Variant.PRIMARY, Component.literal(label), Component.literal(tooltip), onPress);
    }

    public static BwrButton secondary(String label, String tooltip, Button.OnPress onPress) {
        return new BwrButton(Variant.SECONDARY, Component.literal(label), Component.literal(tooltip), onPress);
    }

    public static BwrButton danger(String label, String tooltip, Button.OnPress onPress) {
        return new BwrButton(Variant.DANGER, Component.literal(label), Component.literal(tooltip), onPress);
    }

    public Variant variant() {
        return variant;
    }

    /** Replaces the explanation shown on hover and focus (for a button whose action changes with the machine's state). */
    public void setTooltipText(String text) {
        if (!text.equals(tooltipText)) {
            tooltipText = text;
            refreshTooltip();
        }
    }

    @Override
    public void setMessage(Component message) {
        if (Objects.equals(message, getMessage())) {
            return;
        }
        super.setMessage(message);
        refreshTooltip();
    }

    @Override
    public void setWidth(int width) {
        super.setWidth(width);
        refreshTooltip();
    }

    /** The tooltip carries the whole label when the face had to cut it. */
    private void refreshTooltip() {
        if (tooltipText == null) {
            return;
        }
        String label = Ui.sentence(getMessage().getString());
        boolean cut = Ui.overflows(label, BwrStyle.Type.BODY, getWidth() - facePad());
        String wanted = cut ? label + ": " + tooltipText : tooltipText;
        if (!wanted.equals(tooltipFor)) {
            tooltipFor = wanted;
            setTooltip(Tooltip.create(Component.literal(wanted), getMessage()));
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void onClick(double mouseX, double mouseY) {
        pressed = true;
        super.onClick(mouseX, mouseY);
    }

    @Override
    public void onRelease(double mouseX, double mouseY) {
        pressed = false;
        super.onRelease(mouseX, mouseY);
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        boolean hover = isHovered() && active;
        boolean down = pressed && hover;

        if (guarded) {
            Ui.hazardFrame(g, x, y, w, h, GUARD);
            x += GUARD;
            y += GUARD;
            w -= 2 * GUARD;
            h -= 2 * GUARD;
        }
        int face;
        int edge = 0;
        int text;
        if (!active) {
            face = BwrStyle.SURFACE;
            edge = BwrStyle.BORDER;
            text = BwrStyle.TEXT_DISABLED;
        } else {
            switch (variant) {
                case PRIMARY -> {
                    face = down ? BwrStyle.PRIMARY_PRESSED : hover ? BwrStyle.PRIMARY_HOVER : BwrStyle.PRIMARY;
                    edge = BwrStyle.PRIMARY_BORDER;
                    text = BwrStyle.ON_FILL;
                }
                case DANGER -> {
                    face = down ? BwrStyle.DANGER_PRESSED : hover ? BwrStyle.DANGER_HOVER : BwrStyle.DANGER;
                    edge = BwrStyle.DANGER_BORDER;
                    text = BwrStyle.ON_FILL;
                }
                default -> {
                    face = down ? BwrStyle.RAISED_PRESSED : hover ? BwrStyle.RAISED_HOVER : BwrStyle.RAISED;
                    edge = hover ? BwrStyle.ACCENT : 0;
                    text = BwrStyle.TEXT_PRIMARY;
                }
            }
        }
        // the collar, the cap, and the cap's bevel: lit top and left, a two pixel shadow along the bottom
        Ui.fill(g, x, y, w, h, BwrStyle.GLASS);
        Ui.fill(g, x + 1, y + 1, w - 2, h - 2, face);
        if (active) {
            int light = Ui.mix(face, 0xFFFFFFFF, 0.3);
            int shade = Ui.mix(face, 0xFF000000, 0.45);
            if (down) {
                Ui.fill(g, x + 1, y + 1, w - 2, 2, shade);
                Ui.fill(g, x + 1, y + 1, 1, h - 2, shade);
            } else {
                Ui.fill(g, x + 1, y + 1, w - 2, 1, light);
                Ui.fill(g, x + 1, y + 1, 1, h - 2, light);
                Ui.fill(g, x + 1, y + h - 3, w - 2, 2, shade);
                Ui.fill(g, x + w - 2, y + 1, 1, h - 2, shade);
            }
        }
        if (edge != 0) {
            Ui.fill(g, x + 1, y + 1, w - 2, 1, edge);
            Ui.fill(g, x + 1, y + h - 2, w - 2, 1, edge);
            Ui.fill(g, x + 1, y + 2, 1, h - 4, edge);
            Ui.fill(g, x + w - 2, y + 2, 1, h - 4, edge);
        }
        Ui.fills(g);
        BwrStyle.Status st = lamp == null ? BwrStyle.Status.NONE : lamp.get();
        int lampW = st == BwrStyle.Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
        int markW = cycles ? CYCLE : 0;
        String label = Ui.fit(Ui.sentence(getMessage().getString()), BwrStyle.Type.BODY, w - FACE_PAD - lampW - markW);
        int lift = !active || down ? 0 : 1;
        int ty = y + (h - 8) / 2 - lift + (down ? 1 : 0);
        int labelW = Ui.width(label, BwrStyle.Type.BODY);
        int tx = x + (w - markW - labelW - lampW) / 2 + lampW;
        if (cycles) {
            // two arrows, up and down: a press moves the selector on
            int ax = x + w - 3 - 7;
            int ay = y + h / 2 - lift + (down ? 1 : 0);
            for (int i = 0; i < 3; i++) {
                Ui.fill(g, ax + i, ay - 2 - (2 - i), 5 - 2 * i, 1, text);
                Ui.fill(g, ax + i, ay + 1 + (2 - i), 5 - 2 * i, 1, text);
            }
            Ui.fills(g);
        }
        if (lampW > 0) {
            Ui.statusIcon(g, tx - lampW, y + (h - BwrStyle.ICON) / 2 - lift + (down ? 1 : 0), st);
        }
        Ui.text(g, label, tx, ty, BwrStyle.Type.BODY, text);
        x = getX();
        y = getY();
        w = getWidth();
        h = getHeight();
        if (isFocused()) {
            Ui.focusRing(g, x, y, w, h);
        }
    }
}
