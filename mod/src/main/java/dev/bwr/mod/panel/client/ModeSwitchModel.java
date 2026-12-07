package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.ModeSwitchData;
import dev.bwr.mod.panel.component.PanelComponent;

/** Reactor mode switch, procedural look (used only when no baked model is loaded): four ticks on a dark dial, a handle, the key, the position name. */
final class ModeSwitchModel implements ComponentModel {
    private static float band(PanelComponent component) {
        return Math.min(3.2f, component.h() * 0.3f);
    }

    @Override
    public void buildStatic(QuadSink sink, PanelComponent component) {
        float w = component.w();
        float h = component.h();
        float dial = h - band(component);
        float cx = w / 2.0f;
        float cy = dial / 2.0f;
        sink.box(0, 0, w, h, 0, 1.0f, ModelDraw.HOUSING, false);
        float radius = Math.min(w, dial) / 2.0f;
        float tickWidth = Math.max(0.3f, radius * 0.1f);
        for (float degrees : ModeSwitchData.DETENT_DEGREES) {
            ModelDraw.tick(sink, cx, cy, (float) Math.toRadians(degrees), radius * 0.8f, radius * 0.98f, tickWidth, 1.3f,
                    ModelDraw.ENGRAVED);
        }
        float knob = radius * 0.5f;
        sink.box(cx - knob, cy - knob, 2 * knob, 2 * knob, 1.0f, 3.0f, 0xB08D57, false); // the bronze handle
    }

    @Override
    public void renderDynamic(PanelRenderContext context, PanelComponent component) {
        ModeSwitchData data = (ModeSwitchData) component.data();
        int position = Math.max(0, Math.min(ModeSwitchData.POSITIONS - 1, (int) component.output(0)));
        float w = component.w();
        float h = component.h();
        float band = band(component);
        float dial = h - band;
        float cx = w / 2.0f;
        float cy = dial / 2.0f;
        float radius = Math.min(w, dial) / 2.0f;
        float angle = (float) Math.toRadians(ModeSwitchData.DETENT_DEGREES[position]);
        ModelDraw.bar(context, cx, cy, angle, radius * 0.62f, Math.max(0.5f, radius * 0.16f), 3.3f, ModelDraw.RECESS, false);
        if (data.keyIn) {
            float key = radius * 0.2f;
            context.box(cx - key, cy - key, 2 * key, 2 * key, 3.3f, 3.8f, 0xD8D8D8, false);
        }
        if (context.lod() == PanelRenderContext.LOD_FULL) {
            ModelDraw.centreText(context, data.nameAt(position).replace('|', ' '), 0.4f, dial + 0.1f, w - 0.8f, band - 0.3f, 1.3f,
                    ModelDraw.ENGRAVED, false);
        }
    }
}
