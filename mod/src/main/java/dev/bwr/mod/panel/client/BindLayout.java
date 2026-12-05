package dev.bwr.mod.panel.client;

/**
 * Where the binding screen puts things, as pure arithmetic: a vertical stack of title, machine line, result line, the
 * port and mode selectors side by side, the current wiring, then (when the mode lists choices) a filter and a selection
 * list, an optional send / scale row with a line under it, an alarm row for an annunciator window, and the buttons.
 * Replace this class to restyle the screen; {@link BindModel} is untouched.
 */
public final class BindLayout {
    public static final int ROW = 22;
    /** Height of a line of plain text. */
    public static final int LINE = 11;

    public final int left;
    public final int width;
    public final int top;
    public final int titleY;
    public final int statusY;
    /** The "Connected: ..." line under the machine line. */
    public final int resultY;
    /** Row of the port page buttons; only meaningful when the layout was made with a pager. */
    public final int pagerY;
    public final int portY;
    /** The port selector's width; the mode selector takes the rest of the row. */
    public final int portWidth;
    public final int modeX;
    public final int modeWidth;
    public final int currentY;
    public final int filterY;
    public final int listY;
    public final int listHeight;
    public final int scaleY;
    /** The row under the scale row: transform presets for an input, a line of text for a command. */
    public final int presetY;
    public final int alarmY;
    public final int buttonY;
    public final int bottom;

    /**
     * @param currentHeight pixels used by the "now wired to" lines and buttons
     * @param listed        whether a filter and selection list are shown
     * @param scaled        whether the scale or send row is shown
     * @param under         whether a row follows the scale row (presets, or the line saying what a command link does)
     * @param alarm         whether the alarm direction and setpoint row of an annunciator window is shown
     * @param pager         whether a row of page buttons sits above the port selector (a component with more ports than
     *                      fit a selector, such as a 48 channel recorder)
     */
    public BindLayout(int screenWidth, int screenHeight, int currentHeight, boolean listed, boolean scaled,
                      boolean under, boolean alarm, boolean pager) {
        this.width = Math.min(360, screenWidth - 20);
        this.left = (screenWidth - width) / 2;
        this.top = 4;
        this.titleY = top + 4;
        this.statusY = titleY + 12;
        this.resultY = statusY + LINE;
        this.pagerY = resultY + LINE + 2;
        this.portY = pagerY + (pager ? ROW : 0);
        this.portWidth = width * 3 / 5 - 2;
        this.modeX = left + width * 3 / 5 + 2;
        this.modeWidth = width - width * 3 / 5 - 2;
        this.currentY = portY + ROW + 2;
        int y = currentY + Math.max(LINE, currentHeight) + 2;
        this.filterY = y;
        int listTop = listed ? y + ROW : y;
        int reserved = (scaled ? ROW : 0) + (under ? ROW : 0) + (alarm ? ROW : 0) + ROW + 8;
        this.listY = listTop;
        this.listHeight = listed ? Math.max(30, screenHeight - listTop - reserved - 6) : 0;
        this.scaleY = listTop + listHeight + (listed ? 4 : 0);
        this.presetY = scaleY + (scaled ? ROW : 0);
        this.alarmY = presetY + (under ? ROW : 0);
        this.buttonY = alarmY + (alarm ? ROW : 0) + 4;
        this.bottom = buttonY + ROW;
    }
}
