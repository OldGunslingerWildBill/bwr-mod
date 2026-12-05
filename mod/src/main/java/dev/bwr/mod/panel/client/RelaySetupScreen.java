package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.component.RelayData;
import dev.bwr.mod.panel.component.RelayLogic;
import dev.bwr.mod.panel.component.RelayType;
import dev.bwr.mod.panel.net.PanelPayloads;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

/**
 * The interlock relay's own settings screen, opened by the Panel Wrench (the recorder has its own for the same reason:
 * the generic screen listed 32 rows, every channel whether used or not, with each channel's input twenty rows from its
 * setpoint and neither a unit nor a live value).
 *
 * <p>Top: label, caption, legend, "Channels in use", how many must agree, and what happens after a trip. Then one block
 * per channel in use and only those: what the channel reads (in plain words), what it reads now with its unit and what
 * the channel is doing (clear, condition present, timing, blocked), then its direction, setpoint, deadband, delay and lamp
 * name. Then the reset and bypass inputs and what the trip output sends.
 *
 * <p>It edits the same {@link ConfigModel} and sends the same {@code Configure} edit as the generic screen, so the
 * server validates it exactly as before. Inputs are wired with the Networking Wrench or Panel Linker; this screen shows
 * them and, for an input that is not wired, can give it a fixed value.
 */
public final class RelaySetupScreen extends Screen {
    private final BlockPos owner;
    private final int componentId;
    private final PanelBlockEntity block;
    private final PanelComponent opened;
    private final ConfigModel model;
    private ConfigLayout layout;
    private ScrollRows rows;
    private Button done;
    private Component rowTip;
    private int row;
    private final List<Object[]> labels = new ArrayList<>();
    /** Rows of plain text in the widget column: the row, what to draw (asked every frame, so it is live) and its colour. */
    private record TextRow(int row, Supplier<Component> text, int color, boolean wide) {
    }

    private final List<TextRow> texts = new ArrayList<>();

    public RelaySetupScreen(PanelBlockEntity owner, PanelComponent component) {
        super(Component.translatable("screen.bwr.relay.title", component.label()));
        this.owner = owner.getBlockPos();
        this.componentId = component.id();
        this.block = owner;
        this.opened = component;
        this.model = new ConfigModel(component);
    }

    /** The relay as the panel has it now (its live values), or as it was when the screen opened. */
    private PanelComponent live() {
        PanelComponent now = block.component(componentId);
        return now != null && now.data() instanceof RelayData ? now : opened;
    }

    private ConfigModel.FieldRow field(String key) {
        for (ConfigModel.FieldRow fieldRow : model.fields) {
            if (fieldRow.field.key().equals(key)) {
                return fieldRow;
            }
        }
        throw new IllegalStateException("relay setting " + key);
    }

    private int number(String key, int fallback) {
        return field(key).parsed() instanceof Integer value ? value : fallback;
    }

    /** Channels in use, as the screen has it now (not yet sent). */
    public int channels() {
        return Math.max(1, Math.min(RelayLogic.CHANNELS, number("Channels", 1)));
    }

    /** Sets "Channels in use" the way its selector does (the client checks use it). */
    public void setChannels(int count) {
        field("Channels").text = Integer.toString(Math.max(1, Math.min(RelayLogic.CHANNELS, count)));
        if (number("Required", 1) > channels()) {
            field("Required").text = Integer.toString(channels());
        }
        rebuildWidgets();
    }

    /** How many rows the screen has now; one block of five per channel in use. */
    public int rowCount() {
        PanelComponent relay = live();
        return 6 + (RelayStatusView.of(relay).anyWiredOutside() ? 1 : 0) + channels() * 5 + 2
                + Math.max(1, relay.sinks(RelayType.STATE_OUTPUT).size());
    }

    @Override
    protected void init() {
        layout = new ConfigLayout(width, height, rowCount());
        int keep = rows == null ? 0 : rows.scrolled();
        rows = new ScrollRows(layout);
        labels.clear();
        texts.clear();
        row = 0;

        tip("component.bwr.field.label");
        label("component.bwr.field.label");
        box(layout.widgetX, layout.widgetWidth, model.label, 64).setResponder(value -> {
            model.label = value;
            refresh();
        });
        row++;
        tip("component.bwr.field.caption_text");
        label("component.bwr.field.caption_text");
        box(layout.widgetX, layout.widgetWidth, model.caption, dev.bwr.mod.panel.MachineNames.MAX_CAPTION).setResponder(value -> {
            model.caption = value;
            refresh();
        });
        row++;
        textField("Legend", "component.bwr.field.relay_legend", layout.widgetX, layout.widgetWidth, RelayData.MAX_LEGEND);
        label("component.bwr.field.relay_legend");
        row++;

        int n = channels();
        tip("component.bwr.field.relay_channels.tip");
        label("screen.bwr.relay.channels");
        List<Integer> counts = List.of(1, 2, 3, 4);
        rows.add(addRenderableWidget(CycleButton.<Integer>builder(value -> Component.translatable("screen.bwr.relay.channels_value", value))
                .withValues(counts).withInitialValue(n).displayOnlyValue()
                .create(layout.widgetX, layout.rowY(row), layout.widgetWidth, layout.rowHeight - 2, Component.empty(),
                        (button, value) -> setChannels(value))));
        row++;

        tip("component.bwr.field.relay_required.tip");
        label("screen.bwr.relay.required");
        List<Integer> votes = new ArrayList<>();
        for (int k = 1; k <= n; k++) {
            votes.add(k);
        }
        int required = Math.max(1, Math.min(n, number("Required", 1)));
        rows.add(addRenderableWidget(CycleButton.<Integer>builder(value -> Component.translatable(
                        n == 1 ? "screen.bwr.relay.vote_single" : value == 1 ? "screen.bwr.relay.vote_any"
                                : value == n ? "screen.bwr.relay.vote_all" : "screen.bwr.relay.vote", value, n))
                .withValues(votes).withInitialValue(required).displayOnlyValue()
                .create(layout.widgetX, layout.rowY(row), layout.widgetWidth, layout.rowHeight - 2, Component.empty(),
                        (button, value) -> {
                            field("Required").text = Integer.toString(value);
                            refresh();
                        })));
        row++;

        tip("component.bwr.field.relay_auto_reset.tip");
        label("screen.bwr.relay.after_trip");
        ConfigModel.FieldRow auto = field("AutoReset");
        rows.add(addRenderableWidget(CycleButton.booleanBuilder(Component.translatable("screen.bwr.relay.auto_reset"),
                        Component.translatable("screen.bwr.relay.seal_in"))
                .withInitialValue(Boolean.parseBoolean(auto.text)).displayOnlyValue()
                .create(layout.widgetX, layout.rowY(row), layout.widgetWidth, layout.rowHeight - 2, Component.empty(),
                        (button, value) -> {
                            auto.text = Boolean.toString(value);
                            refresh();
                        })));
        row++;

        if (RelayStatusView.of(live()).anyWiredOutside()) {
            texts.add(new TextRow(row, this::outsideWarning, 0xFFDD33, true));
            row++;
        }

        for (int i = 0; i < n; i++) {
            channel(i);
        }

        inputRow(RelayType.RESET_INPUT, "screen.bwr.relay.reset_input", "screen.bwr.relay.reset_input.tip");
        inputRow(RelayType.BYPASS_INPUT, "screen.bwr.relay.bypass_input", "screen.bwr.relay.bypass_input.tip");

        List<OutputSink> sinks = live().sinks(RelayType.STATE_OUTPUT);
        if (sinks.isEmpty()) {
            label("screen.bwr.relay.on_trip");
            texts.add(new TextRow(row, () -> Component.translatable("screen.bwr.relay.on_trip_none"), 0x9A9A9A, false));
            row++;
        }
        for (int k = 0; k < sinks.size(); k++) {
            int index = k;
            if (k == 0) {
                label("screen.bwr.relay.on_trip");
            }
            texts.add(new TextRow(row, () -> {
                List<OutputSink> now = live().sinks(RelayType.STATE_OUTPUT);
                return index < now.size() ? LinkText.sink(now.get(index), true) : Component.empty();
            }, 0xE8E8A0, false));
            row++;
        }

        rowTip = Component.translatable("gui.done");
        done = addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> {
            if (model.valid()) {
                PacketDistributor.sendToServer(new PanelPayloads.Configure(owner, componentId, model.toEdit()));
                onClose();
            }
        }).bounds(layout.left, layout.buttonY, layout.width / 2 - 2, 20).build());
        rowTip = Component.translatable("gui.cancel");
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
                .bounds(layout.left + layout.width / 2 + 2, layout.buttonY, layout.width / 2 - 2, 20).build());
        rows.scrollTo(keep);
        refresh();
    }

    /** The five rows of one channel: what it reads, what it reads now, when it trips, deadband and delay, lamp name. */
    private void channel(int i) {
        String c = "component.bwr.field.relay_c" + (i + 1);
        inputRow(i, null, c + "_mode.tip");
        labels.set(labels.size() - 1, new Object[] {row - 1, Component.translatable("screen.bwr.relay.channel_reads", i + 1)});

        labels.add(new Object[] {row, Component.translatable("screen.bwr.relay.channel_now", i + 1)});
        texts.add(new TextRow(row, () -> channelNow(i), 0xE8E8A0, false));
        row++;

        ConfigModel.FieldRow mode = field(RelayData.key(i, "Mode"));
        boolean compares = mode.text.equals(RelayLogic.ABOVE) || mode.text.equals(RelayLogic.BELOW);
        labels.add(new Object[] {row, Component.translatable("screen.bwr.relay.channel_trips", i + 1)});
        tip(c + "_mode.tip");
        int unit = 44;
        int modeWidth = compares ? (layout.widgetWidth - unit) * 3 / 5 : layout.widgetWidth;
        String modeKey = RelayData.key(i, "Mode");
        rows.add(addRenderableWidget(CycleButton.<String>builder(value -> Component.translatable("screen.bwr.relay.mode." + value))
                .withValues(RelayData.MODES).withInitialValue(mode.text).displayOnlyValue()
                .create(layout.widgetX, layout.rowY(row), modeWidth - 2, layout.rowHeight - 2, Component.empty(),
                        (button, value) -> {
                            field(modeKey).text = value;
                            rebuildWidgets(); // a true/false test has no setpoint and no deadband
                        })));
        if (compares) {
            textField(RelayData.key(i, "Setpoint"), c + "_setpoint", layout.widgetX + modeWidth,
                    layout.widgetWidth - unit - modeWidth, 24);
            texts.add(new TextRow(-row - 1, () -> Component.literal(live().boundUnit(i)), 0xCCCCCC, false));
        }
        row++;

        labels.add(new Object[] {row, Component.translatable(compares ? "screen.bwr.relay.channel_timing" : "screen.bwr.relay.channel_delay", i + 1)});
        int half = layout.widgetWidth / 2;
        if (compares) {
            textField(RelayData.key(i, "Deadband"), c + "_deadband", layout.widgetX, half - 2, 24);
            textField(RelayData.key(i, "Delay"), c + "_delay", layout.widgetX + half, layout.widgetWidth - half, 24);
        } else {
            textField(RelayData.key(i, "Delay"), c + "_delay", layout.widgetX, layout.widgetWidth, 24);
        }
        row++;

        labels.add(new Object[] {row, Component.translatable("screen.bwr.relay.channel_name", i + 1)});
        textField(RelayData.key(i, "Name"), c + "_name", layout.widgetX, layout.widgetWidth, RelayData.MAX_NAME);
        row++;
    }

    /**
     * One input: in plain words when it is wired (read-only here; the wiring tools change it), or a "not connected /
     * fixed value" choice with its value when it is not, as on the generic screen.
     */
    private void inputRow(int index, String labelKey, String tipKey) {
        ConfigModel.InputRow input = model.inputs.get(index);
        labels.add(new Object[] {row, labelKey == null ? Component.empty() : Component.translatable(labelKey)});
        if (input.bound != null) {
            texts.add(new TextRow(row, () -> LinkText.source(live().source(index)), 0xCCCCCC, false));
            row++;
            return;
        }
        tip(tipKey);
        int half = layout.widgetWidth / 2;
        rows.add(addRenderableWidget(CycleButton.booleanBuilder(Component.translatable("screen.bwr.relay.fixed_value"),
                        Component.translatable("link.bwr.panel.not_connected"))
                .withInitialValue(input.constant).displayOnlyValue()
                .create(layout.widgetX, layout.rowY(row), half - 2, layout.rowHeight - 2, Component.empty(),
                        (button, value) -> {
                            input.constant = value;
                            input.touched = true;
                            refresh();
                        })));
        EditBox value = new EditBox(font, layout.widgetX + half, layout.rowY(row), layout.widgetWidth - half, layout.rowHeight - 2,
                Component.translatable("screen.bwr.relay.fixed_value"));
        value.setValue(input.valueText);
        value.setResponder(text -> {
            if (!text.equals(input.valueText)) {
                input.touched = true;
            }
            input.valueText = text;
            refresh();
        });
        rows.add(addRenderableWidget(value));
        row++;
    }

    /** "59.98 Hz: clear", "61.2 Hz: timing, 3.2 s left", "On: blocked until it clears once". */
    private Component channelNow(int i) {
        PanelComponent relay = live();
        RelayStatusView status = RelayStatusView.of(relay);
        String mode = field(RelayData.key(i, "Mode")).text;
        boolean onOff = mode.equals(RelayLogic.TRUE) || mode.equals(RelayLogic.FALSE);
        double value = relay.input(i);
        Component reading = LinkText.value(value, relay.boundUnit(i), onOff);
        String state;
        if (Double.isNaN(value)) {
            state = "no_signal";
        } else if (status.firstOut(i)) {
            state = "tripped";
        } else if (status.blocked(i)) {
            state = "blocked";
        } else if (status.timing(i)) {
            return Component.translatable("screen.bwr.relay.now", reading, Component.translatable("screen.bwr.relay.state.timing",
                    String.format(Locale.ROOT, "%.1f", status.timingSecondsLeft(i))));
        } else if (status.active(i)) {
            state = "active";
        } else if (status.conditionPresent(i)) {
            state = "present";
        } else {
            state = "clear";
        }
        return Component.translatable("screen.bwr.relay.now", reading, Component.translatable("screen.bwr.relay.state." + state));
    }

    private Component outsideWarning() {
        RelayStatusView status = RelayStatusView.of(live());
        for (int i = 0; i < RelayLogic.CHANNELS; i++) {
            if (status.wiredOutside(i)) {
                return Component.translatable("screen.bwr.relay.outside", i + 1, channels());
            }
        }
        return Component.empty();
    }

    // ---- small builders

    private void tip(String key) {
        rowTip = Component.translatable(key);
    }

    private void label(String key) {
        labels.add(new Object[] {row, Component.translatable(key)});
    }

    private EditBox box(int x, int boxWidth, String value, int maxLength) {
        EditBox box = new EditBox(font, x, layout.rowY(row), boxWidth, layout.rowHeight - 2, rowTip);
        box.setMaxLength(Math.max(1, maxLength));
        box.setValue(value);
        rows.add(addRenderableWidget(box));
        return box;
    }

    private void textField(String key, String tipBase, int x, int boxWidth, int maxLength) {
        ConfigModel.FieldRow fieldRow = field(key);
        rowTip = Component.translatable(net.minecraft.client.resources.language.I18n.exists(tipBase + ".tip") ? tipBase + ".tip" : tipBase);
        box(x, boxWidth, fieldRow.text, maxLength).setResponder(value -> {
            fieldRow.text = value;
            refresh();
        });
    }

    @Override
    protected <T extends GuiEventListener & Renderable & NarratableEntry> T addRenderableWidget(T widget) {
        if (rowTip != null && widget instanceof AbstractWidget w && w.getTooltip() == null) {
            w.setTooltip(Tooltip.create(rowTip));
        }
        return super.addRenderableWidget(widget);
    }

    private void refresh() {
        if (done != null) {
            done.active = model.valid();
        }
    }

    /** A wired input, a new link on the trip output or a channel wired outside the count changes the rows: lay out again. */
    @Override
    public void tick() {
        super.tick();
        if (layout != null && rowCount() != shownRows) {
            rebuildWidgets();
        }
    }

    private int shownRows;

    @Override
    protected void rebuildWidgets() {
        super.rebuildWidgets();
        shownRows = rowCount();
    }

    private void line(GuiGraphics graphics, Component text, int x, int y, int room, int color) {
        if (font.width(text) <= room) {
            graphics.drawString(font, text, x, y, color);
        } else {
            graphics.drawString(font, font.substrByWidth(text, Math.max(0, room - font.width("..."))).getString() + "...", x, y, color);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        if (shownRows == 0) {
            shownRows = rowCount();
        }
        renderBackground(graphics, mouseX, mouseY, partial);
        graphics.fill(layout.left - 6, layout.top - 4, layout.left + layout.width + 6, layout.panelBottom + 2, 0xC0101010);
        graphics.drawString(font, title, layout.left, layout.titleY(), 0xFFFFFF);
        for (Object[] entry : labels) {
            int labelRow = (Integer) entry[0];
            if (rows.visible(labelRow)) {
                line(graphics, (Component) entry[1], layout.left, rows.y(labelRow) + 5, layout.labelWidth - 4, 0xCCCCCC);
            }
        }
        for (TextRow text : texts) {
            // A negative row is the unit after a setpoint box, at the right end of that row.
            boolean unit = text.row() < 0;
            int textRow = unit ? -text.row() - 1 : text.row();
            if (!rows.visible(textRow)) {
                continue;
            }
            if (unit) {
                line(graphics, text.text().get(), layout.widgetX + layout.widgetWidth - 40, rows.y(textRow) + 5, 40, text.color());
            } else if (text.wide()) {
                line(graphics, text.text().get(), layout.left, rows.y(textRow) + 5, layout.width, text.color());
            } else {
                line(graphics, text.text().get(), layout.widgetX + 2, rows.y(textRow) + 5, layout.widgetWidth - 2, text.color());
            }
        }
        for (Renderable widget : renderables) {
            widget.render(graphics, mouseX, mouseY, partial);
        }
        rows.renderScrollbar(graphics);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY) || rows.scroll(scrollY);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
