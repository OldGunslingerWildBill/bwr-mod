package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.component.AnnunciatorGroups;
import dev.bwr.mod.panel.component.BoardLinks;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.net.PanelPayloads;
import dev.bwr.mod.panel.wiring.WiringOps;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.List;

/**
 * The annunciator panels a control module or an ACK / RESET button is linked to (sneak-right-click it with the Networking Wrench):
 * one line a panel with its place and how many alarm windows its board holds, and a Remove button each. Everything shown comes from
 * the component's synced data; Remove sends the same validated {@code Bind} request as the other wiring screens.
 */
public final class PanelLinksScreen extends Screen {
    private static final int WIDTH = 300;
    private static final int ROW = 24;
    private final PanelBlockEntity block;
    private final PanelComponent component;
    private List<BlockPos> shown = List.of();

    public PanelLinksScreen(PanelBlockEntity block, PanelComponent component) {
        super(Component.translatable("screen.bwr.panel_links.title", component.label()));
        this.block = block;
        this.component = component;
    }

    private List<BlockPos> anchors() {
        BoardLinks links = component.data() instanceof BoardLinks.Holder holder ? holder.boardLinks() : null;
        return links == null ? List.of() : links.anchors();
    }

    private int left() {
        return (width - WIDTH) / 2;
    }

    private int top() {
        return Math.max(24, height / 2 - (BoardLinks.MAX * ROW + 70) / 2);
    }

    @Override
    protected void init() {
        shown = anchors();
        for (int i = 0; i < shown.size(); i++) {
            BlockPos anchor = shown.get(i);
            addRenderableWidget(Button.builder(Component.translatable("screen.bwr.panel_bind.remove_link"), button ->
                            PacketDistributor.sendToServer(new PanelPayloads.Bind(block.getBlockPos(), component.id(), true, 0,
                                    WiringOps.BindKind.REMOVE_PANEL.ordinal(), anchor, "", BlockPos.ZERO, 0, 0, 1.0)))
                    .bounds(left() + WIDTH - 62, top() + 34 + i * ROW, 62, 20).build());
        }
        addRenderableWidget(Button.builder(Component.translatable("gui.done"), button -> onClose())
                .bounds(left() + WIDTH / 2 - 50, top() + 44 + Math.max(1, shown.size()) * ROW, 100, 20).build());
    }

    /** Follows the panel while open: a link made or removed (by this player or another) redraws the list. */
    @Override
    public void tick() {
        super.tick();
        if (block.isRemoved() || block.component(component.id()) != component) {
            onClose();
        } else if (!anchors().equals(shown)) {
            rebuildWidgets();
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partial) {
        renderBackground(graphics, mouseX, mouseY, partial);
        int left = left();
        int top = top();
        graphics.fill(left - 6, top - 6, left + WIDTH + 6, top + 70 + Math.max(1, shown.size()) * ROW, 0xC0101010);
        graphics.drawString(font, title, left, top, 0xFFFFFF);
        graphics.drawString(font, Component.translatable("screen.bwr.panel_links.how"), left, top + 14, 0x9A9A9A);
        if (shown.isEmpty()) {
            graphics.drawString(font, Component.translatable("screen.bwr.panel_links.none"), left, top + 40, 0xCCCCCC);
        }
        for (int i = 0; i < shown.size(); i++) {
            BlockPos anchor = shown.get(i);
            boolean present = minecraft != null && minecraft.level != null && minecraft.level.isLoaded(anchor)
                    && minecraft.level.getBlockEntity(anchor) instanceof PanelBlockEntity;
            Component text = present
                    ? Component.translatable("screen.bwr.panel_links.row", anchor.getX(), anchor.getY(), anchor.getZ(),
                            AnnunciatorGroups.windowCount(AnnunciatorGroups.connected(minecraft.level, anchor)))
                    : Component.translatable("screen.bwr.panel_links.row_missing", anchor.getX(), anchor.getY(), anchor.getZ());
            graphics.drawString(font, text, left, top + 40 + i * ROW, present ? 0xCCCCCC : 0xFF40C0);
        }
        for (var widget : renderables) {
            widget.render(graphics, mouseX, mouseY, partial);
        }
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
