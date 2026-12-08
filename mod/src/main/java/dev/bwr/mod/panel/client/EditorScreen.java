package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.EditorView;
import dev.bwr.mod.panel.LinkTools;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelConfig;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ConfigField;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.EditorPayloads;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.text.BwrText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;
import java.util.Locale;

/**
 * The zoomed view of an annunciator panel. The camera is detached and client only: it stands in front of the panel, looking straight at
 * its face, and the player does not move. The mouse hovers the windows (white outline) and a click selects one (outlined too). The left
 * column edits the selected window (the four lines, colour, condition, setpoint, deadband, group, reset mode, alarm behaviour, sent as the ordinary
 * {@link PanelPayloads.Configure}) and, on its second tab, lists every output signal of every machine on the panel's list with a search
 * box; picking one sends the ordinary {@link PanelPayloads.Bind}. Esc closes it and the view returns. Nothing here acts on the plant.
 */
public final class EditorScreen extends Screen {
    private static final int[] SWATCHES = {0xFFB000, 0xE02020, 0x30C030, 0xFFFFFF, 0x3080FF, 0xFFE020};
    private static final int ROW = 10;
    /** Ticks the camera needs to settle (the game eases a camera's eye height) before outlines and clicks are trusted. */
    private static final int SETTLE = 14;
    private static final int PINK = 0xFF6EC7;

    private final BlockPos anchor;
    private final EditorModel model = new EditorModel();
    private EditorView view;
    private Marker camera;
    private EditorView.Window selected;
    private EditorView.Window hovered;
    /** The tile of the selected and the hovered window (0 for an old window, which is one tile). */
    private int selectedTile;
    private int hoveredTile;
    private ConfigModel config;
    /** The part object {@link #config} was read from: when the block gets a new one (a full state came), the settings are read again. */
    private PanelComponent configOf;
    private int tab;
    private int colW;
    private EditBox search;
    private int scroll;
    private int ticks;
    private boolean dirty;
    private boolean requested;
    private String status = "";
    private List<BlockPos> listed = List.of();
    private int listTop, listBottom;
    /** The checks point the cursor here instead of at the real mouse. */
    private double[] pointed;

    public EditorScreen(BlockPos anchor) {
        super(BwrText.tr("screen.bwr.editor.title", "Annunciator panel"));
        this.anchor = anchor;
    }

    public BlockPos anchor() {
        return anchor;
    }

    public EditorModel model() {
        return model;
    }

    public ConfigModel config() {
        return config;
    }

    public String search() {
        return model.search;
    }

    public EditorView view() {
        return view;
    }

    public EditorView.Window selected() {
        return selected;
    }

    public EditorView.Window hovered() {
        return hovered;
    }

    /** The number of the selected tile ({@code row * cols + col}); 0 for an old window. */
    public int selectedTile() {
        return selectedTile;
    }

    public int hoveredTile() {
        return hoveredTile;
    }

    private boolean tiled(EditorView.Window window) {
        return window != null && window.component().data() instanceof dev.bwr.mod.panel.component.AnnunciatorData d && d.isGrid();
    }

    public int tab() {
        return tab;
    }

    /** Whether the camera has settled and the outlines are drawn. */
    public boolean ready() {
        return ticks >= SETTLE;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    // ---- selection and widgets

    /** Selects a window (an old window, or tile 0 of a box; null for none), applying unsent edits to the one left. */
    public void select(EditorView.Window window) {
        select(window, 0);
    }

    /** Selects a tile of a window, applying unsent edits to the tile left. */
    public void select(EditorView.Window window, int tile) {
        if (dirty) {
            applyNow();
        }
        selected = window;
        selectedTile = window == null ? 0 : tile;
        readConfig();
        scroll = 0;
        status = "";
        // A tile with no signal yet goes straight to the list of signals, when there are machines to pick from.
        tab = window != null && window.component().source(selectedTile) instanceof dev.bwr.mod.panel.wiring.PlantSource == false
                && !listed.isEmpty() ? 1 : 0;
        rebuildWidgets();
    }

    /** Reads the settings of the selected tile from the part as its block holds it now. */
    private void readConfig() {
        configOf = selected == null ? null : selected.component();
        // an old window is its own tile 0: it is edited with the tile's settings too, which is where its alarm behaviour (Mode) is
        config = selected == null ? null : new ConfigModel(configOf, selectedTile);
    }

    /** For the client checks: the text of the settings field {@code key} is typed over, as the field's own box does it (an unsent edit). */
    public void type(String key, String text) {
        for (ConfigModel.FieldRow row : config.fields) {
            if (row.field.key().equals(key)) {
                row.text = text;
                dirty = true;
                return;
            }
        }
        throw new IllegalArgumentException("no field " + key);
    }

    /** Selects the tile of a pick (null for none). */
    public void select(EditorView.Pick pick) {
        if (pick == null) {
            select(null, 0);
        } else {
            select(pick.window(), pick.tile());
        }
    }

    /** For the client checks: the cursor stands at this point of the screen (GUI pixels) until the real mouse is used. */
    public void pointAt(double x, double y) {
        pointed = new double[] {x, y};
    }

    public void showTab(int tab) {
        this.tab = tab;
        rebuildWidgets();
    }

    @Override
    protected void init() {
        Minecraft mc = Minecraft.getInstance();
        colW = Math.min(190, Math.max(150, width * 40 / 100));
        view = EditorView.frame(mc.level, anchor, width, height, colW + 6);
        if (view == null) {
            onClose();
            return;
        }
        if (camera == null) {
            camera = new Marker(EntityType.MARKER, mc.level);
        }
        camera.moveTo(view.camera.x, view.camera.y, view.camera.z, view.yaw, view.pitch);
        mc.setCameraEntity(camera);
        if (selected != null) {
            selected = view.window(selected.ownerPos(), selected.id());
        }
        refreshListed();
        if (!requested) {
            requested = true;
            PacketDistributor.sendToServer(new EditorPayloads.Request(anchor));
        }
        int x = 6;
        int w = colW - 12;
        if (selected == null) {
            return;
        }
        if (config == null || config.fields.isEmpty() && selected != null) {
            readConfig();
        }
        addRenderableWidget(Button.builder(BwrText.tr("screen.bwr.editor.tab_settings", "Settings"), b -> showTab(0))
                .bounds(x, 26, w / 2 - 1, 16).build()).active = tab != 0;
        addRenderableWidget(Button.builder(BwrText.tr("screen.bwr.editor.tab_signals", "Signals"), b -> showTab(1))
                .bounds(x + w / 2 + 1, 26, w / 2 - 1, 16).build()).active = tab != 1;
        int y = 48;
        if (tab == 0) {
            int pitch = pitch();
            for (ConfigModel.FieldRow row : config.fields) {
                ConfigField field = row.field;
                String key = field.key();
                if (key.equals("Condition") || key.equals("Reset") || key.equals("Mode")) {
                    continue; // placed together below
                }
                boolean numeric = field.kind() != ConfigField.Kind.TEXT && field.kind() != ConfigField.Kind.COLOR;
                int labelW = numeric ? 76 : 0;
                int unitW = key.equals("Setpoint") || key.equals("Deadband") ? 34 : 0;
                int boxW = key.equals("Color") ? 56 : w - labelW - unitW;
                if (field.kind() == ConfigField.Kind.ENUM || field.kind() == ConfigField.Kind.BOOL || field.kind() == ConfigField.Kind.SLIDER) {
                    continue;
                }
                EditBox box = new EditBox(font, x + labelW, y, boxW, 15, Component.translatable(field.labelKey()));
                box.setMaxLength(Math.max(4, field.max() > 0 && field.kind() == ConfigField.Kind.TEXT ? (int) field.max() : 24));
                box.setValue(row.text);
                if (!numeric) {
                    box.setHint(Component.translatable(field.labelKey()));
                }
                box.setResponder(value -> {
                    row.text = value;
                    dirty = true;
                });
                addRenderableWidget(box);
                y += pitch;
            }
            ConfigModel.FieldRow condition = field("Condition");
            ConfigModel.FieldRow reset = field("Reset");
            int half = w / 2;
            if (condition != null) {
                addRenderableWidget(cycle(condition, x, y, reset != null ? half - 1 : w));
            }
            if (reset != null) {
                addRenderableWidget(cycle(reset, x + half + 1, y, half - 1));
            }
            y += pitch;
            // the alarm behaviour of the window, under the condition and the reset mode: ALARM, SILENT or INDICATOR
            ConfigModel.FieldRow mode = field("Mode");
            if (mode != null) {
                addRenderableWidget(CycleButton.<String>builder(value -> Component.translatable("component.bwr.option.Mode." + value))
                        .withValues(mode.field.options()).withInitialValue(mode.text)
                        .withTooltip(value -> net.minecraft.client.gui.components.Tooltip.create(Component.translatable("component.bwr.field.ann_mode.tip")))
                        .create(x, y, w, 15, Component.translatable(mode.field.labelKey()), (button, value) -> {
                            mode.text = value;
                            applyNow();
                        }));
                y += pitch;
            }
            int bottom = height - 22;
            addRenderableWidget(Button.builder(BwrText.tr("screen.bwr.editor.apply", "Apply"), b -> applyNow())
                    .bounds(x, bottom, w / 2 - 1, 16).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                    .bounds(x + w / 2 + 1, bottom, w / 2 - 1, 16).build());
        } else {
            search = new EditBox(font, x, y, w, 15, BwrText.tr("screen.bwr.editor.search", "Search machine or signal"));
            search.setHint(BwrText.tr("screen.bwr.editor.search", "Search machine or signal"));
            search.setValue(model.search);
            search.setResponder(value -> {
                model.search = value;
                scroll = 0;
            });
            addRenderableWidget(search);
            listTop = y + 34;
            listBottom = height - 26;
            addRenderableWidget(Button.builder(Component.translatable("gui.done"), b -> onClose())
                    .bounds(x, height - 22, w, 16).build());
        }
    }

    /**
     * The name of a number field in the settings column: the short editor wording where the full one (the pushbutton's
     * "Annunciator group", "Alarm deadband") does not fit the 72 pixels beside the box.
     */
    private static Component fieldLabel(ConfigField field) {
        return switch (field.key()) {
            case "AnnGroup" -> BwrText.tr("screen.bwr.editor.field.group", "Group");
            case "Deadband" -> BwrText.tr("screen.bwr.editor.field.deadband", "Deadband");
            case "Setpoint" -> BwrText.tr("screen.bwr.editor.field.setpoint", "Setpoint");
            default -> Component.translatable(field.labelKey());
        };
    }

    /** From one row of the settings column to the next: closer on a short screen, so the rows end above the status line and the buttons. */
    private int pitch() {
        return height < 252 ? 16 : height < 270 ? 17 : 19;
    }

    private ConfigModel.FieldRow field(String key) {
        for (ConfigModel.FieldRow row : config.fields) {
            if (row.field.key().equals(key)) {
                return row;
            }
        }
        return null;
    }

    private CycleButton<String> cycle(ConfigModel.FieldRow row, int x, int y, int w) {
        return CycleButton.<String>builder(value -> Component.translatable("component.bwr.option." + row.field.key() + "." + value))
                .withValues(row.field.options()).withInitialValue(row.text).displayOnlyValue()
                .create(x, y, w, 15, Component.empty(), (button, value) -> {
                    row.text = value;
                    applyNow();
                });
    }

    /** Sends the settings as the ordinary configure edit; the server checks the tool, reach, permission and every value. */
    public void applyNow() {
        if (selected == null || config == null) {
            return;
        }
        if (!config.valid()) {
            status = BwrText.tr("screen.bwr.editor.invalid", "A value is not a number").getString();
            return;
        }
        PacketDistributor.sendToServer(new PanelPayloads.Configure(selected.ownerPos(), selected.id(), config.toEdit()));
        dirty = false;
        status = BwrText.tr("screen.bwr.editor.applied", "Applied").getString();
    }

    /** Picks {@code key} of {@code machine} as the input of the selected window: the same bind the binding screen sends. */
    public void pick(BlockPos machine, String key) {
        if (selected != null) {
            PacketDistributor.sendToServer(EditorModel.bind(selected.ownerPos(), selected.id(), selectedTile, machine, key));
        }
    }

    private void refreshListed() {
        List<BlockPos> now = PanelEditorOps.boardMachines(Minecraft.getInstance().level, anchor);
        if (!now.equals(listed)) {
            listed = now;
            model.sync(now);
            if (requested) {
                PacketDistributor.sendToServer(new EditorPayloads.Request(anchor));
            }
        }
    }

    // ---- tick

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        ticks++;
        if (mc.player == null || mc.level == null || !mc.level.isLoaded(anchor)
                || !(mc.level.getBlockEntity(anchor) instanceof PanelBlockEntity)
                || mc.player.position().distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(anchor)) > (double) PanelConfig.linkRange() * PanelConfig.linkRange()
                || LinkTools.heldWrench(mc.player).isEmpty() && PanelOps.holdsTool(mc.player) == false
                || !PanelEditorOps.isAnnunciatorPanel(mc.level, anchor)) {
            onClose();
            return;
        }
        // The server answered an edit or a new wire with a full state, which gave the block new part objects. With nothing typed and unsent,
        // the column is read again from the new one: going back to a tile shows what it holds, and the next Apply cannot send old values.
        if (selected != null && config != null && !dirty && selected.component() != configOf) {
            readConfig();
            rebuildWidgets();
        }
        refreshListed();
        if (ticks % 100 == 0) {
            PacketDistributor.sendToServer(new EditorPayloads.Request(anchor));
        }
    }

    @Override
    public void removed() {
        // The unsent edit goes first: Close ends the session, and without it the server lets a tile be changed from arm's reach only.
        if (dirty) {
            applyNow();
        }
        PacketDistributor.sendToServer(new EditorPayloads.Close());
        Minecraft mc = Minecraft.getInstance();
        if (mc.getCameraEntity() == camera) {
            mc.setCameraEntity(mc.player);
        }
    }

    // ---- drawing

    private static void outline(GuiGraphics g, double[] r, int thick, int color) {
        int l = (int) Math.floor(r[0]) - thick, t = (int) Math.floor(r[1]) - thick, rr = (int) Math.ceil(r[2]) + thick, b = (int) Math.ceil(r[3]) + thick;
        g.fill(l, t, rr, t + thick, color);
        g.fill(l, b - thick, rr, b, color);
        g.fill(l, t, l + thick, b, color);
        g.fill(rr - thick, t, rr, b, color);
    }

    /**
     * The white mark on a hovered or selected tile: a veil and a border. The border of a box's tile is drawn inside the tile's face, its outer
     * edge on the edge of the face, so it never spills onto the tiles beside it; an old window keeps its border just outside the window.
     */
    private static void mark(GuiGraphics g, double[] r, int thick, int veil, boolean inside) {
        if (!inside) {
            g.fill((int) r[0], (int) r[1], (int) r[2], (int) r[3], veil);
            outline(g, r, thick, 0xFFFFFFFF);
            return;
        }
        int l = (int) Math.round(r[0]), t = (int) Math.round(r[1]), rr = (int) Math.round(r[2]), b = (int) Math.round(r[3]);
        g.fill(l, t, rr, b, veil);
        g.fill(l, t, rr, t + thick, 0xFFFFFFFF);
        g.fill(l, b - thick, rr, b, 0xFFFFFFFF);
        g.fill(l, t, l + thick, b, 0xFFFFFFFF);
        g.fill(rr - thick, t, rr, b, 0xFFFFFFFF);
    }

    /** Draws the column and the outlines; no blur, so the world stays sharp behind it. */
    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partial) {
        g.fill(0, 0, colW, height, 0xD0101418);
        g.fill(colW - 1, 0, colW, height, 0xFF506070);
        if (view == null || !ready()) {
            return;
        }
        EditorView.Pick under = mouseX > colW ? view.pickTile(mouseX, mouseY) : null;
        hovered = under == null ? null : under.window();
        hoveredTile = under == null ? 0 : under.tile();
        if (hovered != null && (selected == null || hovered.component() != selected.component() || hoveredTile != selectedTile)) {
            double[] r = view.tileRect(hovered, hoveredTile, view.outlineLift(hovered));
            if (r != null) {
                mark(g, r, 1, 0x22FFFFFF, tiled(hovered));
            }
        }
        if (selected != null) {
            double[] r = view.tileRect(selected, selectedTile, view.outlineLift(selected));
            if (r != null) {
                mark(g, r, 2, 0x30FFFFFF, tiled(selected));
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float partial) {
        if (pointed != null) {
            mouseX = (int) pointed[0];
            mouseY = (int) pointed[1];
        }
        super.render(g, mouseX, mouseY, partial);
        int x = 6;
        int w = colW - 12;
        if (selected == null) {
            g.drawString(font, title, x, 8, 0xFFFFFF);
            int tiles = 0;
            if (view != null) {
                for (EditorView.Window window : view.windows) {
                    tiles += window.tiles();
                }
            }
            g.drawWordWrap(font, BwrText.tr("screen.bwr.editor.hint",
                    "Point at a tile and click it to edit it. %s tiles, %s machines listed. Esc closes this view.", tiles, listed.size()),
                    x, 26, w, 0xC0C0C0);
            return;
        }
        PanelComponent part = selected.component();
        g.drawString(font, font.substrByWidth(tileTitle(part), w).getString(), x, 8, 0xFFFFFF);
        String unit = part.boundUnit(selectedTile);
        g.drawString(font, font.substrByWidth(bindingText(part), w).getString(), x, 17, 0x9FE0FF);
        if (tab == 0) {
            renderSettings(g, x, w, unit);
        } else {
            renderSignals(g, mouseX, mouseY, x, w);
        }
        if (!status.isEmpty()) {
            g.drawString(font, font.substrByWidth(Component.literal(status), w).getString(), x, height - 34, 0xA0FFA0);
        }
    }

    private Component tileTitle(PanelComponent part) {
        if (!tiled(selected)) {
            return Component.literal(part.label()).withStyle(net.minecraft.ChatFormatting.BOLD);
        }
        int cols = ((dev.bwr.mod.panel.component.AnnunciatorData) part.data()).cols();
        return BwrText.tr("screen.bwr.editor.tile", "Tile row %s, column %s", selectedTile / cols + 1, selectedTile % cols + 1)
                .copy().withStyle(net.minecraft.ChatFormatting.BOLD);
    }

    private net.minecraft.network.chat.FormattedText bindingText(PanelComponent part) {
        var source = part.source(selectedTile);
        if (source instanceof PlantSource) {
            return BindModel.describeSource(source);
        }
        return BwrText.tr("screen.bwr.editor.unwired", "No signal wired");
    }

    private void renderSettings(GuiGraphics g, int x, int w, String unit) {
        int pitch = pitch();
        int y = 48;
        for (ConfigModel.FieldRow row : config.fields) {
            ConfigField field = row.field;
            String key = field.key();
            if (field.kind() == ConfigField.Kind.ENUM || field.kind() == ConfigField.Kind.BOOL || field.kind() == ConfigField.Kind.SLIDER) {
                continue;
            }
            if (key.equals("Color")) {
                Integer rgb = ConfigModel.parseColor(row.text);
                g.fill(x + 58, y, x + 72, y + 15, 0xFF000000 | (rgb == null ? 0 : rgb));
                for (int i = 0; i < SWATCHES.length; i++) {
                    int sx = x + 76 + i * 13;
                    g.fill(sx, y + 2, sx + 11, y + 13, 0xFF000000 | SWATCHES[i]);
                }
            } else if (field.kind() != ConfigField.Kind.TEXT) {
                g.drawString(font, font.substrByWidth(fieldLabel(field), 72).getString(), x, y + 4, 0xD0D0D0);
                if ((key.equals("Setpoint") || key.equals("Deadband")) && !unit.isEmpty()) {
                    g.drawString(font, unit, x + w - 32, y + 4, 0x9FE0FF);
                }
            }
            y += pitch;
        }
    }

    private void renderSignals(GuiGraphics g, int mouseX, int mouseY, int x, int w) {
        List<EditorModel.Row> rows = model.rows();
        g.drawString(font, BwrText.tr("screen.bwr.editor.count", "%s machines, %s signals", listed.size(), model.signalCount()), x, 66, 0x909090);
        if (listed.isEmpty()) {
            g.drawWordWrap(font, BwrText.tr("screen.bwr.editor.no_machines",
                    "No machines on this panel. Select a machine with the Networking Wrench, then click the panel."), x, listTop, w, 0xC0C0C0);
            return;
        }
        int visible = (listBottom - listTop) / ROW;
        scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));
        g.enableScissor(x, listTop, x + w, listBottom);
        var wired = selected.component().source(selectedTile) instanceof PlantSource p ? p : null;
        for (int i = 0; i < visible && scroll + i < rows.size(); i++) {
            EditorModel.Row row = rows.get(scroll + i);
            int y = listTop + i * ROW;
            if (row.heading()) {
                EditorModel.Group group = row.group();
                String text = group.name + (!group.known() ? "  ..." : group.broken() ? "  " + BwrText.tr("screen.bwr.editor.gone", "(removed)").getString()
                        : !group.readable() ? "  " + BwrText.tr("screen.bwr.editor.unreadable", "(not available)").getString() : "");
                g.fill(x, y, x + w, y + ROW - 1, 0x40FFFFFF);
                g.drawString(font, font.plainSubstrByWidth(text, w - 12), x + 2, y + 1, group.broken() ? PINK : 0xFFFFFF);
                if (!group.readable() && group.known()) {
                    g.drawString(font, "x", x + w - 8, y + 1, PINK);
                }
            } else {
                boolean current = wired != null && wired.key().equals(row.signal().key())
                        && (wired.device().equals(row.group().machine));
                boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + ROW;
                if (over || current) {
                    g.fill(x, y, x + w, y + ROW - 1, current ? 0x5040C040 : 0x30FFFFFF);
                }
                String unit = row.signal().unit().isEmpty() ? "" : "  " + row.signal().unit();
                g.drawString(font, font.plainSubstrByWidth(row.signal().label() + unit, w - 6), x + 6, y + 1, 0xE0E0E0);
            }
        }
        g.disableScissor();
    }

    // ---- input

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (mouseX < colW && tab == 1) {
            scroll -= (int) Math.signum(scrollY) * 3;
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        pointed = null;
        if (mouseX < colW) {
            if (super.mouseClicked(mouseX, mouseY, button)) {
                return true;
            }
            if (selected != null && tab == 1 && button == 0) {
                clickList(mouseX, mouseY);
            } else if (selected != null && tab == 0 && button == 0) {
                clickSwatch(mouseX, mouseY);
            }
            return true;
        }
        if (button == 0 && view != null && ready()) {
            select(view.pickTile(mouseX, mouseY));
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void clickSwatch(double mouseX, double mouseY) {
        int y = 48;
        int pitch = pitch();
        for (ConfigModel.FieldRow row : config.fields) {
            ConfigField field = row.field;
            if (field.kind() == ConfigField.Kind.ENUM || field.kind() == ConfigField.Kind.BOOL || field.kind() == ConfigField.Kind.SLIDER) {
                continue;
            }
            if (field.key().equals("Color") && mouseY >= y && mouseY < y + 15) {
                for (int i = 0; i < SWATCHES.length; i++) {
                    int sx = 6 + 76 + i * 13;
                    if (mouseX >= sx && mouseX < sx + 11) {
                        row.text = String.format(Locale.ROOT, "#%06X", SWATCHES[i]);
                        applyNow();
                        rebuildWidgets();
                        return;
                    }
                }
            }
            y += pitch;
        }
    }

    private void clickList(double mouseX, double mouseY) {
        if (mouseY < listTop || mouseY >= listBottom) {
            return;
        }
        List<EditorModel.Row> rows = model.rows();
        int index = scroll + (int) ((mouseY - listTop) / ROW);
        if (index < 0 || index >= rows.size()) {
            return;
        }
        EditorModel.Row row = rows.get(index);
        if (row.heading()) {
            if (row.group().known() && !row.group().readable() && mouseX >= colW - 20) {
                PacketDistributor.sendToServer(new EditorPayloads.Remove(anchor, row.group().machine));
            }
            return;
        }
        pick(row.group().machine, row.signal().key());
        status = BwrText.tr("screen.bwr.editor.picked", "Wired to %s", row.signal().label()).getString();
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if ((key == org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER || key == org.lwjgl.glfw.GLFW.GLFW_KEY_KP_ENTER) && tab == 0 && selected != null
                && getFocused() instanceof EditBox) {
            applyNow();
            return true;
        }
        return super.keyPressed(key, scan, modifiers);
    }
}
