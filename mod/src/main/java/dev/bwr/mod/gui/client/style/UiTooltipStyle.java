package dev.bwr.mod.gui.client.style;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.gui.client.BwrScreen;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderTooltipEvent;

/**
 * Tooltips over a machine screen are black plates with a cream hairline border, like the readout windows, instead of
 * vanilla's purple. Only the colours change, and only while one of the mod's machine screens is open.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class UiTooltipStyle {
    private UiTooltipStyle() {
    }

    @SubscribeEvent
    public static void colours(RenderTooltipEvent.Color event) {
        if (!(Minecraft.getInstance().screen instanceof BwrScreen<?>)) {
            return;
        }
        event.setBackground(0xF0000000 | BwrStyle.GLASS & 0xFFFFFF);
        event.setBorderStart(BwrStyle.PLATE);
        event.setBorderEnd(BwrStyle.PLATE);
    }
}
