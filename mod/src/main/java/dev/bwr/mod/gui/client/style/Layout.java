package dev.bwr.mod.gui.client.style;

import dev.bwr.mod.gui.client.style.BwrStyle.Status;
import dev.bwr.mod.gui.client.style.BwrStyle.Type;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntUnaryOperator;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * The building blocks of a screen: containers (column, split, card), text (section header, label-value row, note,
 * line, status line), a meter, rows of controls, tabs and a box for one big widget. Each is a {@link UiElement}; the
 * factory methods at the top are what a screen calls.
 *
 * <p>Every text element truncates with an ellipsis and offers the whole text as a tooltip, wraps instead where it is a
 * paragraph, and says what a screen reader should read out; every element can hide itself with
 * {@link UiElement#showIf}. Values are suppliers, looked up each frame, so none of it needs rebuilding when the menu
 * changes.
 */
public final class Layout {
    private Layout() {
    }

    // ---------------------------------------------------------------
    // Factories
    // ---------------------------------------------------------------

    public static Column column(int gap, UiElement... kids) {
        return new Column(gap, kids);
    }

    /** A column with no gap: rows of a card sit flush, spacing is added with {@link #gap}. */
    public static Column stack(UiElement... kids) {
        return new Column(0, kids);
    }

    public static Split split(int gap, UiElement... kids) {
        Split s = new Split(gap);
        for (UiElement k : kids) {
            s.add(k, 1);
        }
        return s;
    }

    public static Card card(String title, UiElement... rows) {
        return new Card(() -> title, rows);
    }

    /** A card whose title depends on the machine's state. */
    public static Card card(Supplier<String> title, UiElement... rows) {
        return new Card(title, rows);
    }

    public static Section section(String title) {
        return new Section(title);
    }

    /** Forces its child to exactly {@code height} px (the child fills it). */
    public static Sized sized(int height, UiElement child) {
        return new Sized(height, child);
    }

    /** A viewport that scrolls its child with the mouse wheel and Page Up / Page Down when the child is taller. Flexible. */
    public static ScrollArea scrollArea(int minHeight, UiElement child) {
        return new ScrollArea(minHeight, child);
    }

    public static Spacer gap(int px) {
        return new Spacer(px, false);
    }

    /** A spacer that takes whatever height is left in its column. */
    public static Spacer flex() {
        return new Spacer(0, true);
    }

    public static ValueRow row(String label, Supplier<String> value, String unit) {
        return new ValueRow(() -> label, value, () -> unit);
    }

    /** A row whose unit changes with the machine's state (empty while the value is a word such as "No flow"). */
    public static ValueRow row(String label, Supplier<String> value, Supplier<String> unit) {
        return new ValueRow(() -> label, value, unit);
    }

    public static ValueRow row(Supplier<String> label, Supplier<String> value, String unit) {
        return new ValueRow(label, value, () -> unit);
    }

    public static ValueRow row(Supplier<String> label, Supplier<String> value, Supplier<String> unit) {
        return new ValueRow(label, value, unit);
    }

    public static ValueRow row(String label, Supplier<String> value) {
        return new ValueRow(() -> label, value, () -> "");
    }

    public static Note note(Supplier<String> text) {
        return new Note(text);
    }

    public static Note note(String text) {
        return new Note(() -> text);
    }

    public static Line line(Supplier<String> text, Type type) {
        return new Line(text, type);
    }

    public static StatusLine statusLine(Supplier<Status> status, Supplier<String> text, Supplier<String> right) {
        return new StatusLine(status, text, right);
    }

    public static Meter meter(String name, DoubleSupplier fraction, Supplier<Status> status, Supplier<String> text) {
        return new Meter(name, fraction, status, text);
    }

    public static Controls controls(int gap) {
        return new Controls(gap);
    }

    public static Tabs tabs(String[] labels, String[] tips, IntSupplier selected, IntConsumer onSelect) {
        return new Tabs(labels, tips, selected, onSelect);
    }

    public static Fill fill(AbstractWidget widget, int minHeight) {
        return new Fill(widget, minHeight);
    }

    /** A colour scale: a swatch gradient with a caption at each end. {@code colourAt} maps 0 to 1 onto an ARGB colour. */
    public static Legend legend(Supplier<String> low, Supplier<String> high, java.util.function.DoubleToIntFunction colourAt) {
        return new Legend(low, high, colourAt);
    }

    /** A status icon and word for the title bar. */
    public static Chip chip(Supplier<Status> status, Supplier<String> text) {
        return new Chip(status, text);
    }

    /** The right-aligned items of the title bar, in the order given (left to right). */
    public static TitleItems titleItems(UiElement... items) {
        return new TitleItems(items);
    }

    /**
     * A round switchboard dial {@code diameter} px across (black bezel, cream card, red pointer) showing {@code value} on
     * {@code scale}. {@code key} names the instrument; {@code name} and {@code spoken} are what a screen reader says.
     */
    public static Gauge dial(String key, GaugeArt.Scale scale, DoubleSupplier value, int diameter, String name, Supplier<String> spoken) {
        return new Gauge(key, scale, value, null, diameter, 0, name, spoken);
    }

    /** The same instrument as an edgewise meter {@code height} px high across the width it is given: for where a dial does not fit. */
    public static Gauge edgewise(String key, GaugeArt.Scale scale, DoubleSupplier value, int height, String name, Supplier<String> spoken) {
        return new Gauge(key, scale, value, GaugeArt.Edge.HORIZONTAL, height, 0, name, spoken);
    }

    /**
     * A slim edgewise meter {@code height} px high across all the width it is given: the scale, its bands and the pointer
     * without numerals, for under the readout that gives the number.
     */
    public static Gauge edgewiseSlim(String key, GaugeArt.Scale scale, DoubleSupplier value, int height, String name, Supplier<String> spoken) {
        return new Gauge(key, scale, value, GaugeArt.Edge.SLIM, height, 0, name, spoken).aspect(Integer.MAX_VALUE);
    }

    /** A vertical edgewise meter {@code width} px wide and {@code height} px high (the scale runs bottom to top), centred in the width it is given. */
    public static Gauge edgewiseVertical(String key, GaugeArt.Scale scale, DoubleSupplier value, int width, int height, String name, Supplier<String> spoken) {
        return new Gauge(key, scale, value, GaugeArt.Edge.VERTICAL, height, width, name, spoken);
    }

    /** A row of annunciator windows: dark until lit. Add the windows with {@link Tiles#add}. */
    public static Tiles tiles() {
        return new Tiles();
    }

    /** A headline number: caption and unit engraved above a readout window with the value in the large type. */
    public static Display display(String caption, Supplier<String> value, Supplier<String> unit) {
        return new Display(caption, value, unit);
    }

    /**
     * A tank column: a caption, a sight glass filled to {@code fraction} in {@code colour} (a fluid colour of
     * {@link BwrStyle}) with graduations, and {@code text} under it. Takes the height it is given. {@code name} is what a
     * screen reader calls it.
     */
    public static Tank tank(String name, String caption, DoubleSupplier fraction, int colour, Supplier<String> text) {
        return new Tank(name, caption, fraction, colour, text);
    }

    /**
     * A mimic line: where the fluid comes from, a pipe, a pump (or a valve, {@link Mimic#valve}), a pipe, and where it
     * goes. The pipes and the symbol are lit in {@code colour} while {@code flowing} holds and grey otherwise.
     */
    public static Mimic mimic(Supplier<String> from, Supplier<String> to, BooleanSupplier flowing, int colour) {
        return new Mimic(from, to, flowing, colour);
    }

    /** A readout window across the whole width with {@code value} centred in it: for a value in words that a row's window would cut. */
    public static Readout readout(String name, Supplier<String> value) {
        return new Readout(name, value);
    }

    /** An engraved demarcation line across the width, 1 px high: it separates two groups of controls. */
    public static Rule rule() {
        return new Rule();
    }

    // ---------------------------------------------------------------
    // Containers
    // ---------------------------------------------------------------

    /** Children stacked top to bottom; flexible children share any height left over. */
    public static final class Column extends UiElement {
        private final int gap;
        private final List<UiElement> kids = new ArrayList<>();

        Column(int gap, UiElement... kids) {
            this.gap = gap;
            this.kids.addAll(List.of(kids));
        }

        public Column add(UiElement kid) {
            kids.add(kid);
            return this;
        }

        private BooleanSupplier liveWhen = () -> true;

        /** While {@code condition} does not hold, the readings in this column show "---" dimmed (see {@link Ui#live}). */
        public Column liveIf(BooleanSupplier condition) {
            this.liveWhen = condition;
            return this;
        }

        @Override
        public boolean flexible() {
            for (UiElement k : kids) {
                if (k.isVisible() && k.flexible()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        protected int measure(int width) {
            int total = 0;
            int shown = 0;
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    total += k.naturalHeight(width);
                    shown++;
                }
            }
            return total + Math.max(0, shown - 1) * gap;
        }

        @Override
        protected void layout() {
            int unit = 0;
            for (UiElement k : kids) {
                if (k instanceof ValueRow r && r.isVisible()) {
                    unit = Math.max(unit, r.unitWidth());
                }
            }
            int content = 0;
            int room = Integer.MAX_VALUE;
            for (UiElement k : kids) {
                if (k instanceof ValueRow r && r.isVisible()) {
                    content = Math.max(content, r.lastContent);
                    room = Math.min(room, r.lastRoom);
                }
            }
            int window = Math.max(ValueRow.MIN_WINDOW, Math.min(content, room));
            for (UiElement k : kids) {
                if (k instanceof ValueRow r) {
                    r.unitColumn(unit);
                    r.window = window;
                }
            }
            int natural = measure(w);
            int extra = Math.max(0, h - natural);
            int flex = 0;
            for (UiElement k : kids) {
                if (k.isVisible() && k.flexible()) {
                    flex++;
                }
            }
            int cy = y;
            boolean first = true;
            int given = 0;
            int flexSeen = 0;
            for (UiElement k : kids) {
                if (!k.isVisible()) {
                    k.hideTree();
                    continue;
                }
                if (!first) {
                    cy += gap;
                }
                first = false;
                int kh = k.naturalHeight(w);
                if (k.flexible() && flex > 0) {
                    flexSeen++;
                    int share = flexSeen == flex ? extra - given : extra / flex;
                    given += share;
                    kh += share;
                }
                k.place(x, cy, w, kh);
                cy += kh;
            }
        }

        @Override
        protected void hide() {
            kids.forEach(UiElement::hideTree);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            boolean live = liveWhen.getAsBoolean();
            if (!live) {
                Ui.live(false);
            }
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    k.render(g, mx, my);
                }
            }
            if (!live) {
                Ui.live(true);
            }
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            kids.forEach(k -> k.collectWidgets(out));
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            for (UiElement k : kids) {
                List<Component> t = k.tooltipAt(mx, my);
                if (!t.isEmpty()) {
                    return t;
                }
            }
            return super.tooltipAt(mx, my);
        }

        @Override
        public boolean scroll(double mx, double my, double delta) {
            for (UiElement k : kids) {
                if (k.isVisible() && k.scroll(mx, my, delta)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean page(int direction) {
            for (UiElement k : kids) {
                if (k.isVisible() && k.page(direction)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void narrate(List<String> out) {
            boolean live = liveWhen.getAsBoolean();
            if (!live) {
                Ui.live(false);
            }
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    k.narrate(out);
                }
            }
            if (!live) {
                Ui.live(true);
            }
        }

        @Override
        public Status summary() {
            if (!liveWhen.getAsBoolean()) {
                return Status.NONE;
            }
            Status worst = Status.NONE;
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    worst = worst.worst(k.summary());
                }
            }
            return worst;
        }
    }

    /** Children side by side. A positive weight shares the free width; a negative one is a fixed width in px. */
    public static final class Split extends UiElement {
        private final int gap;
        private final List<UiElement> kids = new ArrayList<>();
        private final List<Integer> weights = new ArrayList<>();
        private int stackBelow;

        Split(int gap) {
            this.gap = gap;
        }

        /** On a narrow screen (less than {@code px} wide) the children are stacked, each as wide as the whole, instead of side by side. */
        public Split stackBelow(int px) {
            this.stackBelow = px;
            return this;
        }

        private boolean stacked(int width) {
            return stackBelow > 0 && width < stackBelow;
        }

        public Split add(UiElement kid, int weight) {
            kids.add(kid);
            weights.add(weight);
            return this;
        }

        /** Adds a child that is {@code px} wide. */
        public Split fixed(UiElement kid, int px) {
            return add(kid, -px);
        }

        private int[] widths(int width) {
            int n = 0;
            int fixed = 0;
            int weightSum = 0;
            for (int i = 0; i < kids.size(); i++) {
                if (!kids.get(i).isVisible()) {
                    continue;
                }
                n++;
                if (weights.get(i) < 0) {
                    fixed += -weights.get(i);
                } else {
                    weightSum += weights.get(i);
                }
            }
            int free = Math.max(0, width - fixed - Math.max(0, n - 1) * gap);
            int[] out = new int[kids.size()];
            int usedFree = 0;
            int lastWeighted = -1;
            for (int i = 0; i < kids.size(); i++) {
                if (kids.get(i).isVisible() && weights.get(i) >= 0) {
                    lastWeighted = i;
                }
            }
            for (int i = 0; i < kids.size(); i++) {
                if (!kids.get(i).isVisible()) {
                    continue;
                }
                if (weights.get(i) < 0) {
                    out[i] = -weights.get(i);
                } else {
                    out[i] = i == lastWeighted ? free - usedFree : free * weights.get(i) / Math.max(1, weightSum);
                    usedFree += out[i];
                }
            }
            return out;
        }

        @Override
        protected int measure(int width) {
            if (stacked(width)) {
                int total = 0;
                int shown = 0;
                for (UiElement k : kids) {
                    if (k.isVisible()) {
                        total += k.naturalHeight(width);
                        shown++;
                    }
                }
                return total + Math.max(0, shown - 1) * gap;
            }
            int[] ws = widths(width);
            int tallest = 0;
            for (int i = 0; i < kids.size(); i++) {
                if (kids.get(i).isVisible()) {
                    tallest = Math.max(tallest, kids.get(i).naturalHeight(ws[i]));
                }
            }
            return tallest;
        }

        @Override
        protected void layout() {
            if (stacked(w)) {
                int cy = y;
                boolean firstKid = true;
                for (UiElement k : kids) {
                    if (!k.isVisible()) {
                        k.hideTree();
                        continue;
                    }
                    if (!firstKid) {
                        cy += gap;
                    }
                    firstKid = false;
                    int kh = k.naturalHeight(w);
                    k.place(x, cy, w, kh);
                    cy += kh;
                }
                return;
            }
            int[] ws = widths(w);
            int cx = x;
            boolean first = true;
            for (int i = 0; i < kids.size(); i++) {
                UiElement k = kids.get(i);
                if (!k.isVisible()) {
                    k.hideTree();
                    continue;
                }
                if (!first) {
                    cx += gap;
                }
                first = false;
                k.place(cx, y, ws[i], h);
                cx += ws[i];
            }
        }

        @Override
        protected void hide() {
            kids.forEach(UiElement::hideTree);
        }

        @Override
        public boolean flexible() {
            return !stacked(w) && kids.stream().anyMatch(UiElement::flexible);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    k.render(g, mx, my);
                }
            }
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            kids.forEach(k -> k.collectWidgets(out));
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            for (UiElement k : kids) {
                List<Component> t = k.tooltipAt(mx, my);
                if (!t.isEmpty()) {
                    return t;
                }
            }
            return super.tooltipAt(mx, my);
        }

        @Override
        public boolean scroll(double mx, double my, double delta) {
            for (UiElement k : kids) {
                if (k.isVisible() && k.scroll(mx, my, delta)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean page(int direction) {
            for (UiElement k : kids) {
                if (k.isVisible() && k.page(direction)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public void narrate(List<String> out) {
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    k.narrate(out);
                }
            }
        }

        @Override
        public Status summary() {
            Status worst = Status.NONE;
            for (UiElement k : kids) {
                if (k.isVisible()) {
                    worst = worst.worst(k.summary());
                }
            }
            return worst;
        }
    }

    /**
     * A titled sub-panel: a plate recessed into the board. The title is engraved in capitals on a dark tag, with a
     * demarcation line running from it to the edge; content is padded by 8 px. At the right of the title sits the status
     * the screen gave the card (lamp and word) or, without one, a lamp alone while a row of the card reads caution or alarm.
     */
    public static final class Card extends UiElement {
        private final Supplier<String> title;
        private final Column inner;
        private Supplier<Status> status;
        private Supplier<String> statusWord;
        private int pad = BwrStyle.SP2;

        Card(Supplier<String> title, UiElement... rows) {
            this.title = title;
            this.inner = new Column(0, rows);
        }

        /** Shows a status (icon and word) at the right of the title. */
        public Card status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        /** Shows a status with its own word (for example HEAD OFF) at the right of the title. */
        public Card status(Supplier<Status> status, Supplier<String> word) {
            this.status = status;
            this.statusWord = word;
            return this;
        }

        /** While {@code condition} does not hold, the readings in this sub-panel show "---" dimmed (see {@link Ui#live}). */
        public Card liveIf(BooleanSupplier condition) {
            inner.liveIf(condition);
            return this;
        }

        /** Padding of 4 px instead of 8, for a card in a tight column. */
        public Card compact() {
            this.pad = BwrStyle.SP1;
            return this;
        }

        private int headerHeight() {
            return title.get().isEmpty() ? 0 : BwrStyle.ROW + BwrStyle.SP1;
        }

        @Override
        protected int measure(int width) {
            return pad + headerHeight() + inner.naturalHeight(width - 2 * pad) + pad;
        }

        @Override
        protected void layout() {
            int top = pad + headerHeight();
            inner.place(x + pad, y + top, w - 2 * pad, Math.max(0, h - top - pad));
        }

        @Override
        protected void hide() {
            inner.hideTree();
        }

        @Override
        public boolean flexible() {
            return inner.flexible();
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Ui.card(g, x, y, w, h);
            String title = this.title.get();
            if (!title.isEmpty()) {
                int right = x + w - pad;
                if (status != null) {
                    Status s = status.get();
                    if (s != Status.NONE) {
                        String word = statusWord == null ? s.label : statusWord.get();
                        int ww = Ui.width(word, Type.CAPTION);
                        Ui.text(g, word, right - ww, y + pad + 1, Type.CAPTION, s.colour);
                        Ui.statusIcon(g, right - ww - BwrStyle.SP1 - BwrStyle.ICON, y + pad + 1, s);
                        right -= ww + BwrStyle.SP1 + BwrStyle.ICON + BwrStyle.SP1;
                    }
                } else {
                    Status worst = inner.summary();
                    if (worst == Status.CAUTION || worst == Status.ALARM) {
                        Ui.statusIcon(g, right - BwrStyle.ICON, y + pad + 1, worst);
                        right -= BwrStyle.ICON + BwrStyle.SP1;
                    }
                }
                right = heading(g, title, x + pad, y + pad, right);
            }
            inner.render(g, mx, my);
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            inner.collectWidgets(out);
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            List<Component> t = inner.tooltipAt(mx, my);
            return t.isEmpty() ? super.tooltipAt(mx, my) : t;
        }

        @Override
        public boolean scroll(double mx, double my, double delta) {
            return inner.scroll(mx, my, delta);
        }

        @Override
        public boolean page(int direction) {
            return inner.page(direction);
        }

        @Override
        public void narrate(List<String> out) {
            String name = title.get();
            if (!name.isEmpty()) {
                out.add(name);
            }
            inner.narrate(out);
        }
    }

    /**
     * A group heading: {@code title} engraved in capitals on a dark tag at {@code (x, y)}, cut to fit, and a demarcation
     * line from the tag to {@code right}. 10 px high.
     */
    static int heading(GuiGraphics g, String title, int x, int y, int right) {
        String shown = Ui.fit(title, Type.HEADER, right - x - 6 - BwrStyle.SP3);
        int tw = Ui.width(shown, Type.HEADER) + 6;
        Ui.tag(g, x, y, tw, 10);
        Ui.text(g, shown, x + 3, y + 1, Type.HEADER);
        int from = x + tw + 3;
        if (right > from) {
            Ui.demarcation(g, from, y + 5, right - from);
        }
        return right;
    }

    // ---------------------------------------------------------------
    // Text
    // ---------------------------------------------------------------

    /** A group heading outside a card: capitals on a dark tag and a demarcation line. */
    public static final class Section extends UiElement {
        private final String title;

        Section(String title) {
            this.title = title;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW + BwrStyle.SP1;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            heading(g, title, x, y, x + w);
        }

        @Override
        public void narrate(List<String> out) {
            out.add(title);
        }
    }

    /** Gives its child exactly the height it is told to. */
    public static final class Sized extends UiElement {
        private final int height;
        private final UiElement child;

        Sized(int height, UiElement child) {
            this.height = height;
            this.child = child;
        }

        @Override
        protected int measure(int width) {
            return height;
        }

        @Override
        protected void layout() {
            child.place(x, y, w, h);
        }

        @Override
        protected void hide() {
            child.hideTree();
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            child.render(g, mx, my);
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            child.collectWidgets(out);
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            return child.tooltipAt(mx, my);
        }

        @Override
        public boolean scroll(double mx, double my, double delta) {
            return child.scroll(mx, my, delta);
        }

        @Override
        public boolean page(int direction) {
            return child.page(direction);
        }

        @Override
        public void narrate(List<String> out) {
            child.narrate(out);
        }
    }

    /** A clipped viewport onto a taller child, with a scroll bar. Holds no widgets (they could not be clipped). */
    public static final class ScrollArea extends UiElement {
        private final int minHeight;
        private final UiElement child;
        private int offset;
        private int maxOffset;

        private int rowHeight;
        private int view;

        ScrollArea(int minHeight, UiElement child) {
            this.minHeight = minHeight;
            this.child = child;
        }

        /** For a list of rows {@code px} high: the view shows whole rows only and scrolls a whole row at a time, so no row is cut in half. */
        public ScrollArea wholeRows(int px) {
            this.rowHeight = px;
            return this;
        }

        @Override
        protected int measure(int width) {
            return minHeight;
        }

        @Override
        public boolean flexible() {
            return true;
        }

        /** True while the child is taller than the viewport, that is, while the scroll bar shows. */
        public boolean overflows() {
            return maxOffset > 0;
        }

        @Override
        protected void layout() {
            int inner = w - BwrStyle.SP2;
            int natural = child.naturalHeight(inner);
            view = rowHeight > 0 && natural > h ? Math.max(rowHeight, h / rowHeight * rowHeight) : h;
            maxOffset = Math.max(0, natural - view);
            if (rowHeight > 0) {
                maxOffset = (maxOffset + rowHeight - 1) / rowHeight * rowHeight;
                offset = offset / rowHeight * rowHeight;
            }
            offset = Math.max(0, Math.min(offset, maxOffset));
            child.place(x, y - offset, maxOffset > 0 ? inner : w, natural);
        }

        @Override
        protected void hide() {
            child.hideTree();
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Ui.enableScissor(g, x, y, x + w, y + view);
            Ui.clipped(true);
            child.render(g, mx, my);
            Ui.clipped(false);
            Ui.disableScissor(g);
            if (maxOffset > 0) {
                int thumb = Math.max(12, view * view / (view + maxOffset));
                int top = y + (int) ((long) (view - thumb) * offset / Math.max(1, maxOffset));
                Ui.scrollbar(g, x + w - 4, y, 4, view, top, thumb, offset > 0, offset < maxOffset);
            }
        }

        @Override
        public boolean scroll(double mx, double my, double delta) {
            if (!contains((int) mx, (int) my) || maxOffset == 0) {
                return false;
            }
            offset = Math.max(0, Math.min(maxOffset, offset - (int) Math.round(delta * BwrStyle.ROW * 2)));
            return true;
        }

        @Override
        public boolean page(int direction) {
            if (maxOffset == 0) {
                return false;
            }
            int before = offset;
            offset = Math.max(0, Math.min(maxOffset, offset + direction * Math.max(BwrStyle.ROW, h - BwrStyle.ROW)));
            return offset != before;
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            return contains(mx, my) ? child.tooltipAt(mx, my) : List.of();
        }

        @Override
        public void narrate(List<String> out) {
            child.narrate(out);
        }
    }

    public static final class Spacer extends UiElement {
        private final int px;
        private final boolean flex;

        Spacer(int px, boolean flex) {
            this.px = px;
            this.flex = flex;
        }

        @Override
        protected int measure(int width) {
            return px;
        }

        @Override
        public boolean flexible() {
            return flex;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
        }
    }

    /**
     * Label on the left, the value right-aligned in a readout window (black glass let into the plate) that ends where the
     * other rows' windows end, unit in a column of its own after it. The windows of a column are the same width where the
     * labels leave room for it. An optional status puts its lamp inside the window and its colour on the value; a label or
     * value that does not fit is cut with an ellipsis and the tooltip carries the whole row.
     */
    public static final class ValueRow extends UiElement {
        private static final int MIN_LABEL = 24;
        /** The narrowest readout window, as the width of its content: room for a four-figure number. */
        static final int MIN_WINDOW = 28;
        /** Glass kept each side of the value. */
        private static final int GLASS = 2;

        /** Set by the column: the content width the windows of this column share. */
        int window = MIN_WINDOW;
        /** From the last frame: what this row's window holds, and the most it could hold beside the whole label. */
        int lastContent;
        int lastRoom = Integer.MAX_VALUE;
        private BooleanSupplier dimWhen = () -> false;

        private final Supplier<String> label;
        private final Supplier<String> value;
        private final Supplier<String> unitSupplier;
        private String unit = "";
        private Supplier<Status> status = () -> Status.NONE;
        private int unitColumn;
        private int rowHeight = BwrStyle.ROW;
        private String lastLabel = "";
        private String lastValue = "";
        private Status lastStatus = Status.NONE;
        private boolean cut;

        ValueRow(Supplier<String> label, Supplier<String> value, Supplier<String> unit) {
            this.label = label;
            this.value = value;
            this.unitSupplier = unit;
        }

        public ValueRow status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        public ValueRow status(Status status) {
            this.status = () -> status;
            return this;
        }

        /** Draws the value dimmed: a reading that is not live (the machine has not reported, or there is nothing to measure). */
        public ValueRow dimIf(BooleanSupplier condition) {
            this.dimWhen = condition;
            return this;
        }

        @Override
        public Status summary() {
            return status.get();
        }

        /** A row 10 px high instead of 12, for a card that has to hold many rows (text sits one pixel from the top). */
        public ValueRow dense() {
            this.rowHeight = 10;
            return this;
        }

        int unitWidth() {
            unit = unitSupplier.get();
            return unit.isEmpty() ? 0 : Ui.width(unit, Type.CAPTION);
        }

        void unitColumn(int px) {
            this.unitColumn = px;
        }

        @Override
        protected int measure(int width) {
            return rowHeight;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            boolean live = Ui.live();
            String lab = label.get();
            String val = live ? value.get() : Ui.NO_READING;
            Status st = live ? status.get() : Status.NONE;
            unit = unitSupplier.get();
            lastLabel = lab;
            lastValue = val;
            lastStatus = st;

            int right = x + w;
            int unitX = right - unitColumn;
            int windowRight = unitColumn > 0 ? unitX - BwrStyle.SP1 : right;
            int valueRight = windowRight - GLASS;
            int iconW = st == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            // Both fit: nothing is cut. Otherwise the longer one gives way, but neither is cut to less than a third.
            int avail = valueRight - x - BwrStyle.SP1 - GLASS - iconW;
            int labelNeeded = Ui.width(lab, Type.BODY);
            int valueNeeded = Ui.width(val, Type.BODY);
            int maxValue = valueNeeded;
            if (labelNeeded + valueNeeded > avail) {
                if (valueNeeded <= avail / 2) {
                    maxValue = valueNeeded;
                } else if (labelNeeded <= avail / 2) {
                    maxValue = avail - labelNeeded;
                } else {
                    maxValue = avail / 2;
                }
                maxValue = Math.max(MIN_LABEL, maxValue);
            }
            String shownValue = Ui.fit(val, Type.BODY, maxValue);
            int valueW = Ui.width(shownValue, Type.BODY);
            int valueX = valueRight - valueW;
            int labelMax = valueX - iconW - GLASS - BwrStyle.SP1 - x;
            String shownLabel = Ui.fit(lab, Type.BODY, labelMax);
            cut = !shownValue.equals(val) || !shownLabel.equals(lab);

            // The window: as wide as the column's, where this row's label leaves room for that; never narrower than its content.
            int content = valueW + iconW;
            int room = valueRight - GLASS - BwrStyle.SP1 - x - Ui.width(shownLabel, Type.BODY);
            lastContent = content;
            lastRoom = valueRight - GLASS - BwrStyle.SP1 - x - labelNeeded;
            int inside = Math.max(content, Math.min(window, room));
            int windowX = valueRight - inside - GLASS;

            int ty = y + (rowHeight - 8) / 2;
            Ui.text(g, shownLabel, x, ty, Type.BODY, BwrStyle.TEXT_SECONDARY);
            Ui.window(g, windowX, y, windowRight - windowX, rowHeight - 1);
            if (st != Status.NONE) {
                Ui.statusIcon(g, windowX + GLASS + 1, y + (rowHeight - 1 - BwrStyle.ICON) / 2, st);
            }
            int ink = st != Status.NONE ? st.colour : !live || dimWhen.getAsBoolean() ? BwrStyle.TEXT_DISABLED : BwrStyle.TEXT_PRIMARY;
            Ui.text(g, shownValue, valueX, ty, Type.BODY, ink);
            if (!unit.isEmpty()) {
                Ui.text(g, unit, unitX, ty, Type.CAPTION);
            }
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            if (explicit.isEmpty() && !cut) {
                return List.of();
            }
            List<Component> out = new ArrayList<>();
            out.add(Component.literal(lastLabel + ": " + lastValue + (unit.isEmpty() ? "" : " " + unit)));
            if (lastStatus != Status.NONE) {
                out.add(Component.literal(lastStatus.label).withStyle(Style.EMPTY.withColor(lastStatus.colour & 0xFFFFFF)));
            }
            out.addAll(explicit);
            return out;
        }

        @Override
        public void narrate(List<String> out) {
            if (!Ui.live()) {
                out.add(label.get() + ", no reading");
                return;
            }
            String unitText = unitSupplier.get();
            String text = label.get() + ", " + value.get() + (unitText.isEmpty() ? "" : " " + unitText);
            Status st = status.get();
            out.add(st == Status.NONE ? text : text + ", " + st.label.toLowerCase(java.util.Locale.ROOT));
        }
    }

    /** One line of text in a type, cut with an ellipsis (and a tooltip with the whole text) when it does not fit. */
    public static final class Line extends UiElement {
        private final Supplier<String> text;
        private final Type type;
        private Supplier<Status> status = () -> Status.NONE;
        private String last = "";
        private boolean cut;

        Line(Supplier<String> text, Type type) {
            this.text = text;
            this.type = type;
        }

        public Line status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            String full = text.get();
            Status st = status.get();
            last = full;
            int indent = st == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            String shown = Ui.fit(full, type, w - indent);
            cut = !shown.equals(full);
            if (st != Status.NONE) {
                Ui.statusIcon(g, x, y + (BwrStyle.ROW - BwrStyle.ICON) / 2, st);
            }
            Ui.text(g, shown, x + indent, y + (BwrStyle.ROW - 8) / 2, type, st == Status.NONE ? type.colour : st.colour);
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            if (!explicit.isEmpty()) {
                return explicit;
            }
            return cut ? List.of(Component.literal(last)) : List.of();
        }

        @Override
        public void narrate(List<String> out) {
            Status st = status.get();
            String s = text.get();
            out.add(st == Status.NONE ? s : s + ", " + st.label.toLowerCase(java.util.Locale.ROOT));
        }

        @Override
        public Status summary() {
            return status.get();
        }
    }

    /** A wrapped paragraph in caption type (or body type), optionally with a status icon, a colour and a line limit. */
    public static final class Note extends UiElement {
        private final Supplier<String> text;
        private Type type = Type.CAPTION;
        private Supplier<Status> status = () -> Status.NONE;
        private int maxLines;
        private String cachedText;
        private int cachedWidth = -1;
        private List<String> lines = List.of();

        Note(Supplier<String> text) {
            this.text = text;
        }

        public Note body() {
            this.type = Type.BODY;
            return this;
        }

        public Note status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        /** Cuts the paragraph to {@code n} lines, the last ending in an ellipsis; the tooltip then carries the whole text. */
        public Note maxLines(int n) {
            this.maxLines = n;
            return this;
        }

        private int indent() {
            return status.get() == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
        }

        private List<String> wrapped(int width) {
            String s = text.get();
            int inner = width - indent();
            if (!s.equals(cachedText) || inner != cachedWidth) {
                cachedText = s;
                cachedWidth = inner;
                lines = Ui.wrapStrings(s, inner, type, maxLines);
            }
            return lines;
        }

        @Override
        protected int measure(int width) {
            return wrapped(width).size() * BwrStyle.LINE;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Status st = status.get();
            int colour = st == Status.NONE ? type.colour : st.colour;
            int indent = indent();
            if (st != Status.NONE) {
                Ui.statusIcon(g, x, y + 1, st);
            }
            List<String> ls = wrapped(w);
            for (int i = 0; i < ls.size(); i++) {
                Ui.text(g, ls.get(i), x + indent, y + i * BwrStyle.LINE + 1, type, colour);
            }
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            if (!explicit.isEmpty()) {
                return explicit;
            }
            if (maxLines > 0 && Ui.wrapStrings(text.get(), w - indent(), type, 0).size() > maxLines) {
                return List.of(Component.literal(text.get()));
            }
            return List.of();
        }

        @Override
        public void narrate(List<String> out) {
            Status st = status.get();
            String s = text.get();
            out.add(st == Status.NONE ? s : st.label.toLowerCase(java.util.Locale.ROOT) + ": " + s);
        }

        @Override
        public Status summary() {
            return status.get();
        }
    }

    /** An icon, a word and optional detail: a state a reader should see at a glance ("Running", "Computer holds control"). */
    public static final class StatusLine extends UiElement {
        private final Supplier<Status> status;
        private final Supplier<String> text;
        private final Supplier<String> right;
        private Supplier<Status> rightStatus = () -> Status.NONE;
        private String lastText = "";
        private String lastRight = "";
        private boolean cut;

        StatusLine(Supplier<Status> status, Supplier<String> text, Supplier<String> right) {
            this.status = status;
            this.text = text;
            this.right = right;
        }

        /** Gives the right-hand text a status of its own (colour and icon), such as a SCRAM next to the vessel state. */
        public StatusLine rightStatus(Supplier<Status> rightStatus) {
            this.rightStatus = rightStatus;
            return this;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Status st = status.get();
            String t = text.get();
            String r = right == null ? "" : right.get();
            lastText = t;
            lastRight = r;
            int ty = y + (BwrStyle.ROW - 8) / 2;
            int left = x;
            if (st != Status.NONE) {
                Ui.statusIcon(g, x, y + (BwrStyle.ROW - BwrStyle.ICON) / 2, st);
                left += BwrStyle.ICON + BwrStyle.SP1;
            }
            Status rs = rightStatus.get();
            int rightIcon = rs == Status.NONE || r.isEmpty() ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            int rightW = r.isEmpty() ? 0 : Math.min(Ui.width(r, Type.CAPTION) + rightIcon, w / 2);
            String shownRight = Ui.fit(r, Type.CAPTION, Math.max(0, rightW - rightIcon));
            String shownText = Ui.fit(t, Type.BODY, x + w - left - (rightW > 0 ? rightW + BwrStyle.SP2 : 0));
            cut = !shownRight.equals(r) || !shownText.equals(t);
            Ui.text(g, shownText, left, ty, Type.BODY, st == Status.NONE ? BwrStyle.TEXT_PRIMARY : st.colour);
            if (rightW > 0) {
                Ui.textRight(g, shownRight, x + w, ty, Type.CAPTION, rs == Status.NONE ? BwrStyle.TEXT_SECONDARY : rs.colour);
                if (rightIcon > 0) {
                    Ui.statusIcon(g, x + w - Ui.width(shownRight, Type.CAPTION) - BwrStyle.SP1 - BwrStyle.ICON,
                            y + (BwrStyle.ROW - BwrStyle.ICON) / 2, rs);
                }
            }
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            if (!explicit.isEmpty()) {
                return explicit;
            }
            return cut ? List.of(Component.literal(lastRight.isEmpty() ? lastText : lastText + " - " + lastRight)) : List.of();
        }

        @Override
        public void narrate(List<String> out) {
            Status st = status.get();
            String t = text.get();
            String r = right == null ? "" : right.get();
            String s = (st == Status.NONE ? t : t + ", " + st.label.toLowerCase(java.util.Locale.ROOT)) + (r.isEmpty() ? "" : ", " + r);
            out.add(s);
        }

        @Override
        public Status summary() {
            return status.get().worst(rightStatus.get());
        }
    }

    // ---------------------------------------------------------------
    // Meter
    // ---------------------------------------------------------------

    /**
     * A horizontal bar graph: a recessed trough of LED segments with quarter ticks under it, and the value as text at the
     * right. The lit segments take the status colour when there is one and the engraving cream otherwise; the status lamp
     * sits before the text.
     */
    public static final class Meter extends UiElement {
        private final String name;
        private final DoubleSupplier fraction;
        private final Supplier<Status> status;
        private final Supplier<String> text;
        private String label = "";

        Meter(String name, DoubleSupplier fraction, Supplier<Status> status, Supplier<String> text) {
            this.name = name;
            this.fraction = fraction;
            this.status = status == null ? () -> Status.NONE : status;
            this.text = text;
        }

        /** A short label at the left of the bar. */
        public Meter label(String label) {
            this.label = label;
            return this;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            boolean live = Ui.live();
            double f = live ? Math.max(0.0, Math.min(1.0, fraction.getAsDouble())) : 0.0;
            if (Double.isNaN(f)) {
                f = 0.0;
            }
            Status st = live ? status.get() : Status.NONE;
            String t = text == null ? "" : live ? text.get() : text.get().isEmpty() ? "" : Ui.NO_READING;
            int textW = t.isEmpty() ? 0 : Ui.width(t, Type.BODY);
            int iconW = st == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            int labelW = label.isEmpty() ? 0 : Ui.width(label, Type.BODY) + BwrStyle.SP2;
            int bx = x + labelW;
            int barW = Math.max(16, w - labelW - (textW > 0 ? textW + BwrStyle.SP2 : 0) - iconW);
            int by = y + (BwrStyle.ROW - BwrStyle.METER) / 2;
            if (!label.isEmpty()) {
                Ui.text(g, label, x, y + (BwrStyle.ROW - 8) / 2, Type.BODY, BwrStyle.TEXT_SECONDARY);
            }
            Ui.ledBar(g, bx, by, barW, BwrStyle.METER, f, st == Status.NONE ? BwrStyle.ACCENT : st.colour, true);
            if (st != Status.NONE) {
                Ui.statusIcon(g, bx + barW + BwrStyle.SP1, y + (BwrStyle.ROW - BwrStyle.ICON) / 2, st);
            }
            if (!t.isEmpty()) {
                Ui.textRight(g, t, x + w, y + (BwrStyle.ROW - 8) / 2, Type.BODY, st != Status.NONE ? st.colour : live ? BwrStyle.TEXT_PRIMARY : BwrStyle.TEXT_DISABLED);
            }
        }

        @Override
        public void narrate(List<String> out) {
            Status st = status.get();
            String t = text == null ? "" : text.get();
            out.add(name + (t.isEmpty() ? "" : ", " + t) + (st == Status.NONE ? "" : ", " + st.label.toLowerCase(java.util.Locale.ROOT)));
        }

        @Override
        public Status summary() {
            return status.get();
        }
    }

    // ---------------------------------------------------------------
    // Controls
    // ---------------------------------------------------------------

    /** A row of widgets (and an optional leading label), sharing the width by weight. */
    public static final class Controls extends UiElement {
        private record Item(AbstractWidget widget, int weight, int fixed, BooleanSupplier shown) {
        }

        private final int gap;
        private final List<Item> items = new ArrayList<>();
        private Supplier<String> label;
        private int labelWidth;

        private int height = BwrStyle.CONTROL;

        Controls(int gap) {
            this.gap = gap;
        }

        /** A row {@code px} high instead of the usual control height (a row of selector switches is 18). */
        public Controls height(int px) {
            this.height = px;
            return this;
        }

        /** A text label before the widgets, {@code px} wide. */
        public Controls label(Supplier<String> text, int px) {
            this.label = text;
            this.labelWidth = px;
            return this;
        }

        public Controls label(String text, int px) {
            return label(() -> text, px);
        }

        public Controls add(AbstractWidget widget, int weight) {
            items.add(new Item(widget, weight, 0, () -> true));
            return this;
        }

        public Controls add(AbstractWidget widget, int weight, BooleanSupplier shown) {
            items.add(new Item(widget, weight, 0, shown));
            return this;
        }

        public Controls fixed(AbstractWidget widget, int px) {
            items.add(new Item(widget, 0, px, () -> true));
            return this;
        }

        public Controls fixed(AbstractWidget widget, int px, BooleanSupplier shown) {
            items.add(new Item(widget, 0, px, shown));
            return this;
        }

        @Override
        protected int measure(int width) {
            return height;
        }

        /** Fixed-width items only (a row of small buttons in the title bar): their widths and gaps; otherwise all the room. */
        @Override
        public int preferredWidth(int available) {
            int total = 0;
            int n = 0;
            for (Item it : items) {
                if (it.shown.getAsBoolean()) {
                    if (it.fixed == 0) {
                        return available;
                    }
                    total += it.fixed;
                    n++;
                }
            }
            return total + Math.max(0, n - 1) * gap;
        }

        @Override
        protected void layout() {
            int left = x + (label == null ? 0 : labelWidth + BwrStyle.SP1);
            int avail = x + w - left;
            int n = 0;
            int fixed = 0;
            int weights = 0;
            for (Item it : items) {
                if (it.shown.getAsBoolean()) {
                    n++;
                    fixed += it.fixed;
                    weights += it.weight;
                }
            }
            int free = Math.max(0, avail - fixed - Math.max(0, n - 1) * gap);
            int used = 0;
            int seen = 0;
            int cx = left;
            for (Item it : items) {
                if (!it.shown.getAsBoolean()) {
                    it.widget.visible = false;
                    continue;
                }
                seen++;
                int width;
                if (it.fixed > 0) {
                    width = it.fixed;
                } else {
                    boolean lastWeighted = true;
                    for (int j = items.indexOf(it) + 1; j < items.size(); j++) {
                        if (items.get(j).shown.getAsBoolean() && items.get(j).fixed == 0) {
                            lastWeighted = false;
                        }
                    }
                    width = lastWeighted ? free - used : free * it.weight / Math.max(1, weights);
                    used += width;
                }
                Placeable.place(it.widget, cx, y, Math.max(8, width), Math.min(height, Math.max(BwrStyle.TAB, h)));
                it.widget.visible = true;
                cx += width + gap;
            }
        }

        @Override
        protected void hide() {
            items.forEach(it -> it.widget.visible = false);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            if (label != null) {
                Ui.text(g, Ui.fit(label.get(), Type.BODY, labelWidth), x, y + (height - 8) / 2, Type.BODY, BwrStyle.TEXT_SECONDARY);
            }
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            items.forEach(it -> out.accept(it.widget));
        }

        @Override
        public void narrate(List<String> out) {
            // the widgets narrate themselves
        }
    }

    /** A strip of tabs: small plates, the selected one the lit cream one. On the title rail, or over a rule in the body. */
    public static final class Tabs extends UiElement {
        private final List<BwrTab> tabs = new ArrayList<>();
        private final String[] labels;

        Tabs(String[] labels, String[] tips, IntSupplier selected, IntConsumer onSelect) {
            this.labels = labels;
            for (int i = 0; i < labels.length; i++) {
                final int index = i;
                tabs.add(new BwrTab(labels[i], tips[i], () -> selected.getAsInt() == index, b -> onSelect.accept(index), dir -> {
                    int next = Math.floorMod(index + dir, labels.length);
                    onSelect.accept(next);
                    BwrTab.focus(tabs.get(next));
                }));
            }
        }

        public List<BwrTab> tabs() {
            return tabs;
        }

        private boolean compact;

        /** Tabs only as wide as their labels need, for a title rail that is short of room. */
        @Override
        public void compact(boolean on) {
            compact = on;
        }

        private int tabWidth(String label) {
            int text = Ui.width(label, Type.BODY);
            return compact ? text + BwrStyle.SP2 : Math.max(44, text + BwrStyle.SP4);
        }

        @Override
        public int preferredWidth(int available) {
            int total = labels.length - 1;
            for (String label : labels) {
                total += tabWidth(label);
            }
            return total;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.TAB;
        }

        @Override
        protected void layout() {
            int[] ws = new int[tabs.size()];
            int total = 0;
            for (int i = 0; i < ws.length; i++) {
                ws[i] = tabWidth(labels[i]);
                total += ws[i];
            }
            total += (ws.length - 1);
            int cx = x;
            double squeeze = total > w ? (double) (w - (ws.length - 1)) / (total - (ws.length - 1)) : 1.0;
            for (int i = 0; i < ws.length; i++) {
                int tw = (int) Math.floor(ws[i] * squeeze);
                Placeable.place(tabs.get(i), cx, y, tw, BwrStyle.TAB);
                tabs.get(i).visible = true;
                cx += tw + 1;
            }
        }

        @Override
        protected void hide() {
            tabs.forEach(t -> t.visible = false);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Ui.rule(g, x, y + BwrStyle.TAB - 1, w);
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            tabs.forEach(out);
        }
    }

    /** A colour scale for a map: a gradient of swatches with a caption at each end. */
    public static final class Legend extends UiElement {
        private static final int STEPS = 32;
        private final Supplier<String> low;
        private final Supplier<String> high;
        private final java.util.function.DoubleToIntFunction colourAt;

        Legend(Supplier<String> low, Supplier<String> high, java.util.function.DoubleToIntFunction colourAt) {
            this.low = low;
            this.high = high;
            this.colourAt = colourAt;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            String l = low.get();
            String hi = high.get();
            int lw = Ui.width(l, Type.CAPTION);
            // the bar keeps at least 24 px: a caption that would squeeze it is cut
            hi = Ui.fit(hi, Type.CAPTION, Math.max(0, w - lw - 24 - 2 * BwrStyle.SP2));
            int hw = Ui.width(hi, Type.CAPTION);
            int ty = y + (BwrStyle.ROW - 8) / 2;
            Ui.text(g, l, x, ty, Type.CAPTION);
            Ui.textRight(g, hi, x + w, ty, Type.CAPTION, BwrStyle.TEXT_SECONDARY);
            int bx = x + lw + BwrStyle.SP2;
            int bw = Math.max(16, w - lw - hw - 2 * BwrStyle.SP2);
            int by = y + (BwrStyle.ROW - BwrStyle.SP2) / 2;
            Ui.frame(g, bx - 1, by - 1, bw + 2, BwrStyle.SP2 + 2, BwrStyle.BORDER);
            for (int i = 0; i < STEPS; i++) {
                int x0 = bx + bw * i / STEPS;
                int x1 = bx + bw * (i + 1) / STEPS;
                g.fill(x0, by, x1, by + BwrStyle.SP2, colourAt.applyAsInt(i / (STEPS - 1.0)));
            }
        }

        @Override
        public void narrate(List<String> out) {
            out.add("Colour scale from " + low.get() + " to " + high.get());
        }
    }

    /**
     * A state for the title rail, as a small annunciator window sized to its legend: lit in the status colour with a black
     * legend in capitals, dark with a dim legend for "off" or no status. Where the rail is short of room it shrinks to
     * its lamp, and the legend moves to the tooltip.
     */
    public static final class Chip extends UiElement {
        private static final int HEIGHT = 12;
        private final Supplier<Status> status;
        private final Supplier<String> text;
        private Supplier<String> spoken;
        private boolean compact;

        Chip(Supplier<Status> status, Supplier<String> text) {
            this.status = status;
            this.text = text;
        }

        /** What a screen reader and the tooltip say, where the engraved legend alone would not do ("Scram": "No scram is active"). */
        public Chip spoken(Supplier<String> spoken) {
            this.spoken = spoken;
            return this;
        }

        private boolean keepLegend;

        /** Keeps the legend where the rail is short of room (the other items still take their narrow form): for a state that a lamp alone would not name. */
        public Chip keepLegend() {
            this.keepLegend = true;
            return this;
        }

        private String legend() {
            return text.get().toUpperCase(java.util.Locale.ROOT);
        }

        @Override
        public Status summary() {
            return status.get();
        }

        @Override
        public void compact(boolean on) {
            compact = on && !keepLegend;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public int preferredWidth(int available) {
            if (text.get().isEmpty()) {
                return 0;
            }
            if (compact && status.get() != Status.NONE) {
                return BwrStyle.ICON + 2;
            }
            return Ui.width(legend(), Type.CAPTION) + BwrStyle.SP2;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Status st = status.get();
            if (text.get().isEmpty()) {
                return;
            }
            if (compact && st != Status.NONE) {
                Ui.statusIcon(g, x + 1, y + (h - BwrStyle.ICON) / 2, st);
                return;
            }
            int top = y + (h - HEIGHT) / 2;
            Ui.tile(g, x, top, w, HEIGHT, st);
            String legend = Ui.fit(legend(), Type.CAPTION, w - 4);
            Ui.text(g, legend, x + (w - Ui.width(legend, Type.CAPTION) + 1) / 2, top + 2, Type.CAPTION, Ui.windowInk(st));
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            if (!explicit.isEmpty()) {
                return explicit;
            }
            if (spoken != null) {
                return List.of(Component.literal(spoken.get()));
            }
            return compact && status.get() != Status.NONE ? List.of(Component.literal(text.get())) : List.of();
        }

        @Override
        public void narrate(List<String> out) {
            out.add(spoken != null ? spoken.get() : text.get());
        }
    }

    /** The items of the title bar, placed from the right edge leftwards, each at its preferred width. */
    public static final class TitleItems extends UiElement {
        private final List<UiElement> items = new ArrayList<>();

        TitleItems(UiElement... items) {
            this.items.addAll(List.of(items));
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.TITLE_BAR - 4;
        }

        @Override
        public void compact(boolean on) {
            items.forEach(i -> i.compact(on));
        }

        @Override
        public int preferredWidth(int available) {
            int total = 0;
            int n = 0;
            for (UiElement item : items) {
                if (item.isVisible()) {
                    total += item.preferredWidth(available);
                    n++;
                }
            }
            return total + Math.max(0, n - 1) * BwrStyle.SP2;
        }

        @Override
        protected void layout() {
            int right = x + w;
            for (int i = items.size() - 1; i >= 0; i--) {
                UiElement item = items.get(i);
                if (!item.isVisible()) {
                    item.hideTree();
                    continue;
                }
                int pw = item.preferredWidth(w);
                right -= pw;
                item.place(right, y, pw, h);
                right -= BwrStyle.SP2;
            }
        }

        @Override
        protected void hide() {
            items.forEach(UiElement::hideTree);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            for (UiElement item : items) {
                if (item.isVisible()) {
                    item.render(g, mx, my);
                }
            }
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            items.forEach(i -> i.collectWidgets(out));
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            for (UiElement item : items) {
                List<Component> t = item.tooltipAt(mx, my);
                if (!t.isEmpty()) {
                    return t;
                }
            }
            return List.of();
        }

        @Override
        public void narrate(List<String> out) {
            items.forEach(i -> i.narrate(out));
        }
    }

    // ---------------------------------------------------------------
    // Instruments
    // ---------------------------------------------------------------

    /**
     * A switchboard instrument drawn by {@link GaugeArt}: a round dial, or the same scale as an edgewise meter. It shows
     * what a row beside it also gives as a number, so it adds nothing a screen reader needs beyond its one sentence.
     */
    public static final class Gauge extends UiElement {
        private final String key;
        private final GaugeArt.Scale scale;
        private final DoubleSupplier value;
        /** Null for the round dial. */
        private final GaugeArt.Edge edge;
        private final int size;
        private final int across;
        private final String name;
        private final Supplier<String> spoken;
        private DoubleSupplier demand;
        /** A horizontal edgewise meter is at most this many times as wide as it is high. */
        private int aspect = 7;

        Gauge(String key, GaugeArt.Scale scale, DoubleSupplier value, GaugeArt.Edge edge, int size, int across, String name, Supplier<String> spoken) {
            this.key = key;
            this.scale = scale;
            this.value = value;
            this.edge = edge;
            this.size = size;
            this.across = across;
            this.name = name;
            this.spoken = spoken;
        }

        /** Shows a blue demand bug at {@code demand}: what the instrument is asked for, against the red pointer that shows what it reads. Edgewise meters only. */
        public Gauge demand(DoubleSupplier demand) {
            this.demand = demand;
            return this;
        }

        /** Lets a horizontal edgewise meter be up to {@code times} as wide as it is high (7 unless told). */
        public Gauge aspect(int times) {
            this.aspect = times;
            return this;
        }

        @Override
        protected int measure(int width) {
            return edge == null ? Math.min(size, width) : size;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            if (edge == null) {
                int d = Math.min(Math.min(w, h), size);
                GaugeTextures.draw(g, key, scale, true, value.getAsDouble(), x + (w - d) / 2, y + (h - d) / 2, d, d);
                return;
            }
            // an instrument without a reading shows its card, with neither pointer nor bug
            boolean live = Ui.live();
            double shown = live ? value.getAsDouble() : Double.NaN;
            double bug = live && demand != null ? demand.getAsDouble() : Double.NaN;
            if (edge == GaugeArt.Edge.VERTICAL) {
                int gw = Math.min(w, across);
                GaugeTextures.draw(g, key, scale, edge, shown, bug, x + (w - gw) / 2, y, gw, Math.min(h, size));
            } else {
                int gw = (int) Math.min(w, (long) size * aspect);
                GaugeTextures.draw(g, key, scale, edge, shown, bug, x + (w - gw) / 2, y, gw, Math.min(h, size));
            }
        }

        @Override
        public void narrate(List<String> out) {
            out.add(name + ", " + (Ui.live() ? spoken.get() : "no reading"));
        }
    }

    /**
     * Annunciator windows side by side: each a tile with an engraved legend of one or two lines, dark until its condition
     * holds and then lit in its status colour with a black legend. The windows share the width equally; where a legend
     * would not fit they wrap onto more rows. A window's tooltip gives its full wording and whether it is lit.
     *
     * <p>With {@link #acknowledge} the row follows the annunciator sequence the machine keeps
     * ({@link dev.bwr.mod.gui.AlarmSequence}): an alarm window ({@link #window}) that comes in flashes until a player
     * presses the Acknowledge button at the end of the row, is then steadily lit, and goes dark when its condition clears.
     */
    public static final class Tiles extends UiElement {
        private int tileH = 22;
        private static final int GAP = 1;
        /** Width of the Acknowledge button at the end of the row. */
        private static final int ACK_W = 28;

        /** {@code window}: the window's number in the machine's alarm sequence, or -1 for one that shows a state and never flashes. */
        private record Tile(String[] legend, Supplier<Status> lit, Supplier<String> meaning, BooleanSupplier fitted, int window) {
        }

        private java.util.function.LongSupplier sequence;
        private BwrButton ack;
        /** False when the screen places the Acknowledge button itself ({@link #ackButton}). */
        private boolean ackInRow = true;

        /**
         * Gives the row its Acknowledge button and the machine's alarm sequence state ({@code state}, from the menu's
         * snapshot). {@code send} sends the acknowledge command to the server; the windows go steady when the next
         * snapshot says so, for every player with the screen open.
         */
        public Tiles acknowledge(java.util.function.LongSupplier state, Runnable send) {
            this.sequence = state;
            this.ack = BwrButton.secondary("Ack",
                    "Acknowledge the alarm windows. A window flashes from when its alarm comes in until someone presses this; then it stays lit until the alarm clears. It changes the lamps for every player, and nothing in the plant.",
                    b -> send.run());
            return this;
        }

        /**
         * The Acknowledge button, for a screen that places it itself (in a column of buttons beside the row) because the
         * row has no room to give up. The row then keeps its whole width; it still enables the button only while a
         * window flashes. Call after {@link #acknowledge}.
         */
        public BwrButton ackButton() {
            this.ackInRow = false;
            return ack;
        }

        /** Makes the window added last number {@code index} of the machine's alarm sequence: it flashes until it is acknowledged. */
        public Tiles window(int index) {
            Tile t = tiles.remove(tiles.size() - 1);
            tiles.add(new Tile(t.legend, t.lit, t.meaning, t.fitted, index));
            return this;
        }

        private static int level(Status st) {
            return st == Status.ALARM ? dev.bwr.mod.gui.AlarmSequence.ALARM : st == Status.CAUTION ? dev.bwr.mod.gui.AlarmSequence.CAUTION
                    : dev.bwr.mod.gui.AlarmSequence.DARK;
        }

        /** True while that window is in and the machine does not have it acknowledged. */
        private boolean flashing(Tile t, Status st) {
            return sequence != null && t.window >= 0
                    && dev.bwr.mod.gui.AlarmSequence.look(sequence.getAsLong(), t.window, level(st)) == dev.bwr.mod.gui.AlarmSequence.Look.FLASHING;
        }

        /** The status a window that has cleared and is ringing back is lit in (the colour it had), or null if it is not ringing back. */
        private Status ringback(Tile t, Status st) {
            if (sequence == null || t.window < 0 || level(st) != dev.bwr.mod.gui.AlarmSequence.DARK
                    || dev.bwr.mod.gui.AlarmSequence.look(sequence.getAsLong(), t.window, dev.bwr.mod.gui.AlarmSequence.DARK) != dev.bwr.mod.gui.AlarmSequence.Look.RINGBACK) {
                return null;
            }
            return dev.bwr.mod.gui.AlarmSequence.ringbackLevel(sequence.getAsLong(), t.window) == dev.bwr.mod.gui.AlarmSequence.ALARM ? Status.ALARM : Status.CAUTION;
        }

        private boolean anyFlashing() {
            for (Tile t : tiles) {
                if (t.fitted.getAsBoolean() && (flashing(t, t.lit.get()) || ringback(t, t.lit.get()) != null)) {
                    return true;
                }
            }
            return false;
        }

        /** The width the windows share: all of it, less the Acknowledge button. */
        private int tilesWidth(int width) {
            return ack == null || !ackInRow ? width : Math.max(8, width - ACK_W - GAP);
        }

        private final List<Tile> tiles = new ArrayList<>();
        private final List<Tile> shown = new ArrayList<>();
        private int perRow = 1;
        private int rows = 1;

        /**
         * Adds a window. {@code legend} is its engraving (a line break makes two lines), {@code lit} the status it is lit in
         * (NONE or OFF: dark), {@code meaning} the full wording for the tooltip and the screen reader.
         */
        public Tiles add(String legend, Supplier<Status> lit, String meaning) {
            return add(legend, lit, meaning, () -> true);
        }

        /** Adds a window that is only there while {@code fitted} holds (the system it watches exists). */
        public Tiles add(String legend, Supplier<Status> lit, String meaning, BooleanSupplier fitted) {
            tiles.add(new Tile(legend.toUpperCase(java.util.Locale.ROOT).split("\n"), lit, () -> meaning, fitted, -1));
            return this;
        }

        /** Adds a window whose full wording depends on its state (a window that is amber for one thing and red for another). */
        public Tiles add(String legend, Supplier<Status> lit, Supplier<String> meaning) {
            tiles.add(new Tile(legend.toUpperCase(java.util.Locale.ROOT).split("\n"), lit, meaning, () -> true, -1));
            return this;
        }

        /** Windows 12 px high with a one-line legend: a row of them fits over a screen that has no room for the tall ones. */
        public Tiles compact() {
            this.tileH = 12;
            return this;
        }

        private void arrange(int width) {
            shown.clear();
            int widest = 0;
            for (Tile t : tiles) {
                if (t.fitted.getAsBoolean()) {
                    shown.add(t);
                    for (String line : t.legend) {
                        widest = Math.max(widest, Ui.width(line, Type.CAPTION));
                    }
                }
            }
            width = tilesWidth(width);
            int n = Math.max(1, shown.size());
            int need = widest + 6;
            perRow = Math.max(1, Math.min(n, (width + GAP) / (need + GAP)));
            rows = (n + perRow - 1) / perRow;
            // spread the windows evenly over the rows (9 over two rows: 5 and 4, not 8 and 1)
            perRow = (n + rows - 1) / rows;
        }

        @Override
        protected int measure(int width) {
            arrange(width);
            return shown.isEmpty() ? 0 : rows * tileH + (rows - 1) * GAP;
        }

        private int tileX(int column, int inRow) {
            return x + (tilesWidth(w) + GAP) * column / inRow;
        }

        @Override
        protected void layout() {
            if (ack != null && ackInRow) {
                Placeable.place(ack, x + w - ACK_W, y, ACK_W, h);
                ack.visible = h > 0;
            }
        }

        @Override
        protected void hide() {
            if (ack != null && ackInRow) {
                ack.visible = false;
            }
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            if (ack != null && ackInRow) {
                out.accept(ack);
            }
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            arrange(w);
            if (ack != null) {
                // there is something to acknowledge only while a window flashes or rings back
                ack.active = anyFlashing();
            }
            for (int i = 0; i < shown.size(); i++) {
                Tile t = shown.get(i);
                int row = i / perRow;
                int inRow = Math.min(perRow, shown.size() - row * perRow);
                int column = i - row * perRow;
                int tx = tileX(column, inRow);
                int tw = tileX(column + 1, inRow) - GAP - tx;
                int ty = y + row * (tileH + GAP);
                Status st = t.lit.get();
                boolean flashing = flashing(t, st);
                Status ring = ringback(t, st);
                if (flashing) {
                    Ui.tileFlashing(g, tx, ty, tw, tileH, st);
                } else if (ring != null) {
                    Ui.tileRingback(g, tx, ty, tw, tileH, ring);
                } else {
                    Ui.tile(g, tx, ty, tw, tileH, st);
                }
                int ink = flashing ? Ui.flashInk(st) : ring != null ? Ui.ringbackInk(ring) : Ui.windowInk(st);
                int top = ty + (tileH - (t.legend.length * 9 - 1)) / 2;
                for (int l = 0; l < t.legend.length; l++) {
                    String line = Ui.fit(t.legend[l], Type.CAPTION, tw - 4);
                    Ui.text(g, line, tx + (tw - Ui.width(line, Type.CAPTION) + 1) / 2, top + l * 9, Type.CAPTION, ink);
                }
            }
        }

        private static boolean lit(Status st) {
            return st != Status.NONE && st != Status.OFF;
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            for (int i = 0; i < shown.size(); i++) {
                int row = i / perRow;
                int inRow = Math.min(perRow, shown.size() - row * perRow);
                int column = i - row * perRow;
                int tx = tileX(column, inRow);
                int ty = y + row * (tileH + GAP);
                if (mx >= tx && mx < tileX(column + 1, inRow) - GAP && my >= ty && my < ty + tileH) {
                    Tile t = shown.get(i);
                    Status st = t.lit.get();
                    List<Component> out = new ArrayList<>();
                    out.add(Component.literal(t.meaning.get()));
                    Status ring = ringback(t, st);
                    out.add(ring != null ? Component.literal(ring.label + ", cleared, not acknowledged").withStyle(Style.EMPTY.withColor(ring.colour & 0xFFFFFF))
                            : lit(st) ? Component.literal(st.label + sequenceWord(t, st)).withStyle(Style.EMPTY.withColor(st.colour & 0xFFFFFF))
                            : Component.literal("Not lit").withStyle(Style.EMPTY.withColor(BwrStyle.TEXT_SECONDARY & 0xFFFFFF)));
                    return out;
                }
            }
            return List.of();
        }

        /** ", not acknowledged" or ", acknowledged" for a lit alarm window of a row with an Acknowledge button; nothing otherwise. */
        private String sequenceWord(Tile t, Status st) {
            if (sequence == null || t.window < 0 || level(st) == dev.bwr.mod.gui.AlarmSequence.DARK) {
                return "";
            }
            return flashing(t, st) ? ", not acknowledged" : ", acknowledged";
        }

        @Override
        public void narrate(List<String> out) {
            for (Tile t : tiles) {
                Status st = t.lit.get();
                Status ring = ringback(t, st);
                if (t.fitted.getAsBoolean() && ring != null) {
                    out.add(t.meaning.get() + ", " + (ring.label + ", cleared, not acknowledged").toLowerCase(java.util.Locale.ROOT));
                } else if (t.fitted.getAsBoolean() && lit(st)) {
                    out.add(t.meaning.get() + ", " + (st.label + sequenceWord(t, st)).toLowerCase(java.util.Locale.ROOT));
                }
            }
        }

        @Override
        public Status summary() {
            Status worst = Status.NONE;
            for (Tile t : tiles) {
                if (t.fitted.getAsBoolean()) {
                    Status st = t.lit.get();
                    worst = worst.worst(st == Status.OFF ? Status.NONE : st);
                }
            }
            return worst;
        }
    }

    /**
     * A headline number: the caption and the unit engraved above a readout window, the value in the window in the large
     * type (right-aligned; in body type if the large one does not fit). 30 px high.
     */
    public static final class Display extends UiElement {
        private static final int CAPTION_H = 10;
        private static final int WINDOW_H = 20;
        private final String caption;
        private final Supplier<String> value;
        private final Supplier<String> unit;
        private Supplier<Status> status = () -> Status.NONE;
        private BooleanSupplier dimWhen = () -> false;
        private boolean segments;
        private Supplier<Status> lit;

        /** Shows the value in seven-segment digits (a number; anything else falls back to the large type). */
        public Display segments() {
            this.segments = true;
            return this;
        }

        /**
         * Makes the window an annunciator window for a state in words (RUNNING, STOPPED): lit in the status {@code lit}
         * gives with the value as its black legend, dark with a dim legend for NONE or OFF.
         */
        public Display lit(Supplier<Status> lit) {
            this.lit = lit;
            return this;
        }

        Display(String caption, Supplier<String> value, Supplier<String> unit) {
            this.caption = caption;
            this.value = value;
            this.unit = unit;
        }

        public Display status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        /** Draws the value dimmed: a reading that is not live. */
        public Display dimIf(BooleanSupplier condition) {
            this.dimWhen = condition;
            return this;
        }

        @Override
        protected int measure(int width) {
            return CAPTION_H + WINDOW_H;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            String u = unit.get();
            int uw = u.isEmpty() ? 0 : Ui.width(u, Type.CAPTION);
            if (uw > 0) {
                Ui.textRight(g, u, x + w - 1, y + 1, Type.CAPTION, BwrStyle.TEXT_SECONDARY);
            }
            Ui.text(g, Ui.fit(caption, Type.CAPTION, w - uw - (uw > 0 ? BwrStyle.SP1 : 0) - 1), x + 1, y + 1, Type.CAPTION);
            int wy = y + CAPTION_H;
            if (lit != null) {
                boolean on = Ui.live();
                Status state = on ? lit.get() : Status.NONE;
                Ui.tile(g, x, wy, w, WINDOW_H, state);
                String word = Ui.fit((on ? value.get() : Ui.NO_READING).toUpperCase(java.util.Locale.ROOT), Type.BODY, w - 6);
                Ui.text(g, word, x + (w - Ui.width(word, Type.BODY) + 1) / 2, wy + (WINDOW_H - 8) / 2, Type.BODY, Ui.windowInk(state));
                return;
            }
            Ui.well(g, x, wy, w, WINDOW_H);
            Status st = status.get();
            int lamp = st == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            if (lamp > 0) {
                Ui.statusIcon(g, x + 4, wy + (WINDOW_H - BwrStyle.ICON) / 2, st);
            }
            boolean live = Ui.live();
            String v = live ? value.get() : Ui.NO_READING;
            if (!live) {
                st = Status.NONE;
            }
            int ink = st != Status.NONE ? st.colour : !live || dimWhen.getAsBoolean() ? BwrStyle.TEXT_DISABLED : BwrStyle.TEXT_PRIMARY;
            int room = w - 8 - lamp;
            if (segments && Ui.sevenSegmentShows(v) && Ui.sevenSegmentWidth(v) <= room) {
                Ui.sevenSegment(g, v, x + w - 4, wy + (WINDOW_H - Ui.SEGMENT_DIGIT_H) / 2, ink);
            } else if (Ui.width(v, Type.DISPLAY) <= room) {
                Ui.textRight(g, v, x + w - 3, wy + (WINDOW_H - 16) / 2 + 1, Type.DISPLAY, ink);
            } else {
                Ui.textRight(g, Ui.fit(v, Type.BODY, room), x + w - 4, wy + (WINDOW_H - 8) / 2, Type.BODY, ink);
            }
        }

        @Override
        public void narrate(List<String> out) {
            String u = unit.get();
            Status st = status.get();
            out.add(caption + ", " + value.get() + (u.isEmpty() ? "" : " " + u) + (st == Status.NONE ? "" : ", " + st.label.toLowerCase(java.util.Locale.ROOT)));
        }

        @Override
        public Status summary() {
            return lit != null ? Status.NONE : status.get();
        }
    }

    /**
     * A tank column: the caption engraved above a sight glass with graduations, the amount under it. The glass takes all
     * the height the element is given, so a column beside a stack of sub-panels is as tall as they are.
     */
    public static final class Tank extends UiElement {
        private static final int CAPTION_H = 10;
        private static final int TEXT_H = 10;
        private final String name;
        private final String caption;
        private final DoubleSupplier fraction;
        private final int colour;
        private final Supplier<String> text;
        private Supplier<Status> status = () -> Status.NONE;
        private int minHeight = 48;

        Tank(String name, String caption, DoubleSupplier fraction, int colour, Supplier<String> text) {
            this.name = name;
            this.caption = caption;
            this.fraction = fraction;
            this.colour = colour;
            this.text = text;
        }

        /** Gives the amount a status: its colour on the text and its lamp beside the caption. */
        public Tank status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        @Override
        protected int measure(int width) {
            return minHeight;
        }

        @Override
        public boolean flexible() {
            return true;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            boolean live = Ui.live();
            Status st = live ? status.get() : Status.NONE;
            int lamp = st == Status.NONE ? 0 : BwrStyle.ICON + 2;
            String cap = Ui.fit(caption, Type.CAPTION, w - lamp);
            int cw = Ui.width(cap, Type.CAPTION);
            int cx = x + (w - cw - lamp) / 2;
            if (lamp > 0) {
                Ui.statusIcon(g, cx, y + 1, st);
            }
            Ui.text(g, cap, cx + lamp, y + 1, Type.CAPTION);
            Ui.tankColumn(g, x, y + CAPTION_H, w, Math.max(8, h - CAPTION_H - TEXT_H), live ? fraction.getAsDouble() : 0.0, colour);
            String t = Ui.fit(live ? text.get() : Ui.NO_READING, Type.CAPTION, w);
            Ui.text(g, t, x + (w - Ui.width(t, Type.CAPTION) + 1) / 2, y + h - TEXT_H + 2, Type.CAPTION,
                    st != Status.NONE ? st.colour : live ? BwrStyle.TEXT_PRIMARY : BwrStyle.TEXT_DISABLED);
        }

        @Override
        public void narrate(List<String> out) {
            Status st = status.get();
            out.add(name + ", " + (Ui.live() ? text.get() : "no reading") + (st == Status.NONE ? "" : ", " + st.label.toLowerCase(java.util.Locale.ROOT)));
        }

        @Override
        public Status summary() {
            return status.get();
        }
    }

    /**
     * A mimic line in a dark window: an engraved plate for where the fluid comes from, a pipe with an arrow, the pump or
     * valve symbol, a second pipe and the plate for where it goes. A short caption can sit over each pipe. While nothing
     * flows the pipes are grey and the symbol is an outline, so the state does not rest on colour. 26 px high.
     */
    public static final class Mimic extends UiElement {
        private static final int HEIGHT = 26;
        private final Supplier<String> from;
        private final Supplier<String> to;
        private final BooleanSupplier flowing;
        private final int colour;
        private boolean valve;
        private boolean turbine;
        private BooleanSupplier running;
        private String inCaption = "";
        private String outCaption = "";

        Mimic(Supplier<String> from, Supplier<String> to, BooleanSupplier flowing, int colour) {
            this.from = from;
            this.to = to;
            this.flowing = flowing;
            this.colour = colour;
        }

        /** When the pump symbol is lit, where that is not the same as water flowing (a pump that runs against a shut line). */
        public Mimic running(BooleanSupplier running) {
            this.running = running;
            return this;
        }

        /** Draws a valve (a bow tie) instead of the pump. */
        public Mimic valve() {
            this.valve = true;
            return this;
        }

        /** Draws a turbine (a casing that widens toward its exhaust) instead of the pump: a steam line that drives something. */
        public Mimic turbine() {
            this.turbine = true;
            return this;
        }

        /** Captions over the pipe before the symbol and the pipe after it ("Suction", "Discharge"). */
        public Mimic captions(String in, String out) {
            this.inCaption = in;
            this.outCaption = out;
            return this;
        }

        @Override
        protected int measure(int width) {
            return HEIGHT;
        }

        private static String legend(String s) {
            return s.toUpperCase(java.util.Locale.ROOT);
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Ui.well(g, x, y, w, h);
            boolean live = Ui.live();
            boolean on = live && flowing.getAsBoolean();
            int pipe = on ? colour : BwrStyle.BORDER_STRONG;
            int cy = y + 15;
            // the plates take what their legends need, as long as each pipe keeps 12 px; past that the longer legend is cut
            String a = legend(live ? from.get() : Ui.NO_READING);
            String b = legend(live ? to.get() : Ui.NO_READING);
            int room = Math.max(24, w - 8 - Ui.MIMIC_SYMBOL - 2 * 12 - 12);
            int wantA = Ui.width(a, Type.CAPTION);
            int wantB = Ui.width(b, Type.CAPTION);
            if (wantA + wantB > room) {
                if (wantA >= wantB) {
                    a = Ui.fit(a, Type.CAPTION, Math.max(room / 2, room - wantB));
                    b = Ui.fit(b, Type.CAPTION, room - Ui.width(a, Type.CAPTION));
                } else {
                    b = Ui.fit(b, Type.CAPTION, Math.max(room / 2, room - wantA));
                    a = Ui.fit(a, Type.CAPTION, room - Ui.width(b, Type.CAPTION));
                }
            }
            int aw = Ui.width(a, Type.CAPTION) + 6;
            int bw = Ui.width(b, Type.CAPTION) + 6;
            int left = x + 4;
            int right = x + w - 4;
            int symbol = (left + aw + right - bw) / 2;
            Ui.mimicPipe(g, left + aw, cy - 1, symbol - 6 - (left + aw), pipe);
            Ui.mimicPipe(g, symbol + 7, cy - 1, right - bw - (symbol + 7), pipe);
            if (valve) {
                Ui.mimicValve(g, symbol, cy, on, colour);
            } else if (turbine) {
                Ui.mimicTurbine(g, symbol, cy, live && (running == null ? on : running.getAsBoolean()), Status.NORMAL.colour);
            } else {
                Ui.mimicPump(g, symbol, cy, live && (running == null ? on : running.getAsBoolean()), Status.NORMAL.colour);
            }
            Ui.nameplate(g, left, cy - 6, aw, 12);
            Ui.nameplate(g, right - bw, cy - 6, bw, 12);
            Ui.text(g, a, left + 3, cy - 4, Type.CAPTION, BwrStyle.PLATE_INK);
            Ui.text(g, b, right - bw + 3, cy - 4, Type.CAPTION, BwrStyle.PLATE_INK);
            // the captions over the pipes: both or neither, so the line never reads lopsided
            if (fits(inCaption, left + aw, symbol - 6) && fits(outCaption, symbol + 7, right - bw)) {
                caption(g, inCaption, left + aw, symbol - 6);
                caption(g, outCaption, symbol + 7, right - bw);
            }
        }

        private static boolean fits(String text, int from, int to) {
            return text.isEmpty() || Ui.width(text, Type.CAPTION) <= to - from - 2;
        }

        private void caption(GuiGraphics g, String text, int from, int to) {
            if (!text.isEmpty()) {
                Ui.text(g, text, from + (to - from - Ui.width(text, Type.CAPTION) + 1) / 2, y + 2, Type.CAPTION);
            }
        }

        @Override
        public void narrate(List<String> out) {
            if (!Ui.live()) {
                return;
            }
            out.add("From " + from.get() + " to " + to.get() + ", " + (flowing.getAsBoolean() ? "flowing" : "no flow"));
        }
    }

    /**
     * A readout window as wide as the element, its value centred (cut with an ellipsis and a tooltip where even that is
     * too narrow). With a status the value takes its colour and the window its lamp. 12 px high.
     */
    public static final class Readout extends UiElement {
        private final String name;
        private final Supplier<String> value;
        private Supplier<Status> status = () -> Status.NONE;
        private String last = "";
        private boolean cut;

        Readout(String name, Supplier<String> value) {
            this.name = name;
            this.value = value;
        }

        public Readout status(Supplier<Status> status) {
            this.status = status;
            return this;
        }

        @Override
        protected int measure(int width) {
            return BwrStyle.ROW;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            boolean live = Ui.live();
            Status st = live ? status.get() : Status.NONE;
            last = live ? value.get() : Ui.NO_READING;
            int lamp = st == Status.NONE ? 0 : BwrStyle.ICON + BwrStyle.SP1;
            String shown = Ui.fit(last, Type.BODY, w - 6 - lamp);
            cut = !shown.equals(last);
            Ui.window(g, x, y, w, BwrStyle.ROW - 1);
            if (lamp > 0) {
                Ui.statusIcon(g, x + 3, y + (BwrStyle.ROW - 1 - BwrStyle.ICON) / 2, st);
            }
            Ui.text(g, shown, x + lamp + (w - lamp - Ui.width(shown, Type.BODY) + 1) / 2, y + (BwrStyle.ROW - 8) / 2, Type.BODY,
                    st != Status.NONE ? st.colour : live ? BwrStyle.TEXT_PRIMARY : BwrStyle.TEXT_DISABLED);
        }

        @Override
        public List<Component> tooltipAt(int mx, int my) {
            if (!contains(mx, my)) {
                return List.of();
            }
            List<Component> explicit = super.tooltipAt(mx, my);
            return !explicit.isEmpty() ? explicit : cut ? List.of(Component.literal(last)) : List.of();
        }

        @Override
        public void narrate(List<String> out) {
            out.add(name + ", " + (Ui.live() ? value.get() : "no reading"));
        }

        @Override
        public Status summary() {
            return status.get();
        }
    }

    /** An engraved demarcation line between two groups. */
    public static final class Rule extends UiElement {
        @Override
        protected int measure(int width) {
            return 1;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
            Ui.demarcation(g, x, y, w);
        }
    }

    /** One widget that fills the box it is given (at least {@code minHeight} high). Flexible. */
    public static final class Fill extends UiElement {
        private final AbstractWidget widget;
        private final int minHeight;

        Fill(AbstractWidget widget, int minHeight) {
            this.widget = widget;
            this.minHeight = minHeight;
        }

        @Override
        protected int measure(int width) {
            return minHeight;
        }

        @Override
        public boolean flexible() {
            return true;
        }

        @Override
        protected void layout() {
            Placeable.place(widget, x, y, w, h);
            widget.visible = true;
        }

        @Override
        protected void hide() {
            widget.visible = false;
        }

        @Override
        public void render(GuiGraphics g, int mx, int my) {
        }

        @Override
        public void collectWidgets(Consumer<AbstractWidget> out) {
            out.accept(widget);
        }
    }
}
