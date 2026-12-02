package dev.bwr.mod.gui.client.style;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;

import java.util.function.IntConsumer;
import java.util.function.IntSupplier;

/**
 * A selector switch: every position engraved side by side in a black collar, the one the machine is in raised as a cap
 * with a cream pointer bar under its legend. It replaces a button whose label was the state it was in: all the
 * positions can be read at once, and a click on one asks for that one.
 *
 * <p>The position shown is always the machine's ({@code selected} is read every frame); a click only sends the request.
 * The selected position differs from the others by its raised cap, its bar and its brighter legend, not by hue.
 *
 * <p>Keyboard: Left and Right ask for the neighbouring position, Enter and Space for the next one (round to the first
 * after the last). Where the positions do not fit the width side by side, the switch draws as one cap that shows the
 * current position with a pair of arrows, and a click asks for the next position.
 */
public final class BwrSelector extends AbstractWidget {
    /** Plate kept each side of a position's legend. */
    private static final int PAD = 4;
    /** Room the arrows of the narrow form take. */
    private static final int CYCLE = 9;

    private final String name;
    private final String[] positions;
    private final String[] legends;
    private final IntSupplier selected;
    private final IntConsumer onSelect;
    private final String[] tips;
    private String lockedWhy = "";
    private String tooltipFor;
    private int hoverPosition = -1;

    /**
     * @param name      what the switch selects ("Control", "Suction"), for the screen reader and the tooltip
     * @param positions the positions, in order; they are engraved in capitals
     * @param tips      for each position, what selecting it does
     * @param selected  the position the machine is in
     * @param onSelect  asks the machine for a position
     */
    public BwrSelector(String name, String[] positions, String[] tips, IntSupplier selected, IntConsumer onSelect) {
        super(0, 0, 120, BwrStyle.CONTROL, Component.literal(name));
        this.name = name;
        this.positions = positions;
        this.tips = tips;
        this.selected = selected;
        this.onSelect = onSelect;
        this.legends = new String[positions.length];
        for (int i = 0; i < positions.length; i++) {
            legends[i] = positions[i].toUpperCase(java.util.Locale.ROOT);
        }
        refresh();
    }

    /** Why the switch cannot be turned just now (shown first in the tooltip), or the empty string. */
    public void setLockedReason(String why) {
        this.lockedWhy = why;
    }

    private int current() {
        return Math.max(0, Math.min(positions.length - 1, selected.getAsInt()));
    }

    /** The position the machine is in, in words. */
    public String position() {
        return positions[current()];
    }

    private int needed() {
        int total = 2;
        for (String legend : legends) {
            total += Ui.width(legend, BwrStyle.Type.BODY) + 2 * PAD;
        }
        return total + (legends.length - 1);
    }

    /** True where the positions do not fit side by side and the switch shows only the current one. */
    public boolean narrow() {
        return needed() > getWidth();
    }

    /** Left edge of position {@code i} (and, for {@code i} = count, the right edge of the last), inside the collar. */
    private int edge(int i) {
        int inner = getWidth() - 2;
        int text = 0;
        int before = 0;
        for (int k = 0; k < legends.length; k++) {
            int lw = Ui.width(legends[k], BwrStyle.Type.BODY) + 2 * PAD;
            text += lw;
            if (k < i) {
                before += lw;
            }
        }
        // the room left over is shared out in proportion, so the positions fill the collar
        return getX() + 1 + (int) Math.round((double) before * inner / Math.max(1, text));
    }

    private int positionAt(double mouseX) {
        if (narrow()) {
            return -1;
        }
        for (int i = 0; i < legends.length; i++) {
            if (mouseX >= edge(i) && mouseX < edge(i + 1)) {
                return i;
            }
        }
        return -1;
    }

    /** The middle of position {@code i} on the screen, for a check that points at it; the middle of the cap in the narrow form. */
    public int positionCentre(int i) {
        return narrow() ? getX() + getWidth() / 2 : (edge(i) + edge(i + 1)) / 2;
    }

    private void refresh() {
        int now = current();
        setMessage(Component.literal(name + ": " + positions[now]));
        String text;
        if (!active && !lockedWhy.isEmpty()) {
            text = lockedWhy;
        } else if (hoverPosition >= 0 && hoverPosition != now) {
            text = tips[hoverPosition];
        } else {
            text = name + " is set to " + positions[now] + ". " + (narrow() ? "Click for the next position." : "Click a position to select it.");
        }
        if (!text.equals(tooltipFor)) {
            tooltipFor = text;
            setTooltip(Tooltip.create(Component.literal(text), getMessage()));
        }
    }

    private void ask(int position) {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        if (position != current()) {
            onSelect.accept(position);
        }
    }

    @Override
    public void onClick(double mouseX, double mouseY) {
        int at = positionAt(mouseX);
        ask(at >= 0 ? at : (current() + 1) % positions.length);
    }

    @Override
    public void playDownSound(net.minecraft.client.sounds.SoundManager handler) {
        // ask() plays the click, for the mouse and the keyboard alike
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (!active || !visible || !isFocused()) {
            return false;
        }
        int now = current();
        if (keyCode == 263 || keyCode == 262) {
            int next = now + (keyCode == 263 ? -1 : 1);
            if (next >= 0 && next < positions.length) {
                ask(next);
            }
            return true;
        }
        if (keyCode == 257 || keyCode == 335 || keyCode == 32) {
            ask((now + 1) % positions.length);
            return true;
        }
        return false;
    }

    @Override
    protected void renderWidget(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        int x = getX();
        int y = getY();
        int w = getWidth();
        int h = getHeight();
        int now = current();
        boolean hover = isHovered() && active;
        hoverPosition = hover ? positionAt(mouseX) : -1;
        refresh();
        Ui.fill(g, x, y, w, h, BwrStyle.GLASS);
        if (narrow()) {
            cap(g, x + 1, y + 1, w - 2, h - 2, hover);
            int ax = x + w - 3 - 7;
            int ay = y + h / 2 - 1;
            int ink = active ? BwrStyle.TEXT_PRIMARY : BwrStyle.TEXT_DISABLED;
            for (int i = 0; i < 3; i++) {
                Ui.fill(g, ax + i, ay - 2 - (2 - i), 5 - 2 * i, 1, ink);
                Ui.fill(g, ax + i, ay + 1 + (2 - i), 5 - 2 * i, 1, ink);
            }
            Ui.fills(g);
            String legend = Ui.fit(legends[now], BwrStyle.Type.BODY, w - 2 - 2 * PAD - CYCLE);
            Ui.text(g, legend, x + (w - CYCLE - Ui.width(legend, BwrStyle.Type.BODY) + 1) / 2, y + (h - 8) / 2 - 1, BwrStyle.Type.BODY, ink);
        } else {
            // the trough the unselected positions lie in
            Ui.fill(g, x + 1, y + 1, w - 2, h - 2, BwrStyle.TITLEBAR);
            for (int i = 1; i < legends.length; i++) {
                Ui.fill(g, edge(i), y + 2, 1, h - 4, BwrStyle.RULE);
            }
            int sx = edge(now);
            int sw = edge(now + 1) - sx;
            cap(g, sx, y + 1, sw, h - 2, hover && hoverPosition == now);
            // the pointer bar under the selected legend
            Ui.fill(g, sx + 3, y + h - 5, sw - 6, 1, active ? BwrStyle.ACCENT : BwrStyle.BORDER);
            if (hoverPosition >= 0 && hoverPosition != now) {
                int hx = edge(hoverPosition);
                Ui.fill(g, hx + (hoverPosition == 0 ? 0 : 1), y + 1, edge(hoverPosition + 1) - hx - (hoverPosition == 0 ? 0 : 1), h - 2, BwrStyle.RAISED_PRESSED);
            }
            Ui.fills(g);
            for (int i = 0; i < legends.length; i++) {
                int px = edge(i);
                int pw = edge(i + 1) - px;
                boolean on = i == now;
                int ink = !active ? BwrStyle.TEXT_DISABLED : on || i == hoverPosition ? BwrStyle.TEXT_PRIMARY : BwrStyle.TEXT_SECONDARY;
                Ui.text(g, legends[i], px + (pw - Ui.width(legends[i], BwrStyle.Type.BODY) + 1) / 2, y + (h - 8) / 2 - (on ? 1 : 0), BwrStyle.Type.BODY, ink);
            }
        }
        if (isFocused()) {
            Ui.focusRing(g, x, y, w, h);
        }
    }

    /** The raised cap of the selected position: lit along the top and the left, shadowed along the bottom; flat while the switch is locked. */
    private void cap(GuiGraphics g, int x, int y, int w, int h, boolean hover) {
        if (!active) {
            Ui.fill(g, x, y, w, h, BwrStyle.SURFACE);
            return;
        }
        int face = hover ? BwrStyle.RAISED_HOVER : BwrStyle.RAISED;
        Ui.fill(g, x, y, w, h, face);
        Ui.fill(g, x, y, w, 1, Ui.mix(face, 0xFFFFFFFF, 0.3));
        Ui.fill(g, x, y, 1, h, Ui.mix(face, 0xFFFFFFFF, 0.3));
        Ui.fill(g, x, y + h - 2, w, 2, Ui.mix(face, 0xFF000000, 0.45));
        Ui.fill(g, x + w - 1, y, 1, h, Ui.mix(face, 0xFF000000, 0.45));
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, Component.literal(name + " selector, set to " + positions[current()]));
        if (active) {
            output.add(NarratedElementType.USAGE, Component.literal("Left and Right choose a position"));
        }
    }
}
