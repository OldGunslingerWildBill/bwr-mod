package dev.bwr.mod.gui.client;

import dev.bwr.mod.gui.net.KeyMachineTagPayload;
import dev.bwr.mod.panel.KeyMachineMenu;
import dev.bwr.mod.panel.component.KeyCut;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;

/**
 * The key machine: blank, original (to copy), the cut key, and a text field for the tag name stamped on it. The screen decides
 * nothing; the server cuts the key and says its code (see {@link KeyMachineMenu}).
 */
public final class KeyMachineScreen extends AbstractContainerScreen<KeyMachineMenu> {
    private EditBox tagBox;

    public KeyMachineScreen(KeyMachineMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 176;
        imageHeight = 166;
        inventoryLabelY = 72;
    }

    @Override
    protected void init() {
        super.init();
        tagBox = new EditBox(font, leftPos + 27, topPos + 58, 122, 14, Component.translatable("gui.bwr.key_machine.tag"));
        tagBox.setMaxLength(KeyCut.MAX_TAG);
        tagBox.setHint(Component.translatable("gui.bwr.key_machine.tag_hint"));
        tagBox.setResponder(text -> PacketDistributor.sendToServer(new KeyMachineTagPayload(menu.containerId, text)));
        addRenderableWidget(tagBox);
    }

    @Override
    public boolean keyPressed(int key, int scan, int modifiers) {
        if (tagBox != null && tagBox.isFocused() && key != 256) {
            return tagBox.keyPressed(key, scan, modifiers) || tagBox.canConsumeInput(); // typing must not close the screen on the inventory key
        }
        return super.keyPressed(key, scan, modifiers);
    }

    @Override
    protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
        int x = leftPos;
        int y = topPos;
        graphics.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2E33);
        graphics.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFFC6C6C6);
        for (int i = 0; i < 3; i++) {
            int[] at = {27, 76, 134};
            well(graphics, x + at[i] - 1, y + 35 - 1);
        }
        graphics.drawString(font, Component.translatable("gui.bwr.key_machine.blank"), x + 14, y + 20, 0x404040, false);
        graphics.drawString(font, Component.translatable("gui.bwr.key_machine.original"), x + 62, y + 20, 0x404040, false);
        graphics.drawString(font, Component.translatable("gui.bwr.key_machine.key"), x + 128, y + 20, 0x404040, false);
        graphics.drawString(font, "->", x + 105, y + 39, 0x404040, false);
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                well(graphics, x + 7 + col * 18, y + 83 + row * 18);
            }
        }
        for (int col = 0; col < 9; col++) {
            well(graphics, x + 7 + col * 18, y + 141);
        }
    }

    private static void well(GuiGraphics graphics, int x, int y) {
        graphics.fill(x, y, x + 18, y + 18, 0xFF8B8B8B);
        graphics.fill(x + 1, y + 1, x + 17, y + 17, 0xFF373737);
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);
        renderTooltip(graphics, mouseX, mouseY);
    }
}
