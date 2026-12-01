package dev.bwr.mod.gui.client.style;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The instrument faces of {@link GaugeArt} as textures: one per instrument and pixel size, drawn the first time it is
 * shown and again only when its pointer has moved a visible distance. The few most recent are kept (a screen shows one
 * or two, and reopening it should not redraw them); the rest are released.
 */
public final class GaugeTextures {
    private GaugeTextures() {
    }

    private static final int KEPT = 6;

    private static final class Face {
        ResourceLocation id;
        DynamicTexture texture;
        GaugeArt.Canvas face;
        GaugeArt.Canvas work;
        double shown = Double.NaN;
    }

    private static final Map<String, Face> FACES = new LinkedHashMap<>(8, 0.75f, true);
    private static int serial;

    /**
     * Draws the instrument over {@code (x, y, w, h)} GUI pixels with its pointer at {@code value}, at the window's real
     * pixel size. {@code key} names the instrument (two with the same key, size and value share a texture).
     */
    public static void draw(GuiGraphics g, String key, GaugeArt.Scale scale, boolean dial, double value, int x, int y, int w, int h) {
        double k = Minecraft.getInstance().getWindow().getGuiScale();
        int pw = Math.max(8, (int) Math.round(w * k));
        int ph = Math.max(8, (int) Math.round(h * k));
        String name = key + (dial ? "/dial/" : "/edgewise/") + pw + "x" + ph;
        Face face = FACES.get(name);
        if (face == null) {
            face = new Face();
            face.face = dial ? GaugeArt.dialFace(scale, pw) : GaugeArt.edgewiseFace(scale, pw, ph);
            face.work = face.face.copy();
            face.texture = new DynamicTexture(new NativeImage(pw, ph, false));
            face.id = ResourceLocation.fromNamespaceAndPath("bwr", "dynamic/gauge_" + serial++);
            Minecraft.getInstance().getTextureManager().register(face.id, face.texture);
            FACES.put(name, face);
            trim();
        }
        // the pointer's travel in pixels: redraw when it has moved a quarter of one
        double travel = dial ? pw * 0.5 * 0.7 * Math.toRadians(270.0) : pw * 0.8;
        double f = scale.fraction(value);
        if (Double.isNaN(face.shown) || Math.abs(f - face.shown) * travel >= 0.25) {
            face.shown = f;
            face.work.set(face.face);
            if (dial) {
                GaugeArt.dialPointer(face.work, scale, value);
            } else {
                GaugeArt.edgewisePointer(face.work, scale, value);
            }
            NativeImage image = face.texture.getPixels();
            int[] argb = face.work.argb;
            for (int py = 0; py < ph; py++) {
                for (int px = 0; px < pw; px++) {
                    int c = argb[py * pw + px];
                    // NativeImage wants ABGR
                    image.setPixelRGBA(px, py, c & 0xFF00FF00 | (c & 0xFF) << 16 | c >> 16 & 0xFF);
                }
            }
            face.texture.upload();
        }
        // a texture is drawn at once: everything a batch has drawn so far has to be on the screen first, or it would cover it
        Ui.breakBatch(g);
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        g.blit(face.id, x, y, w, h, 0f, 0f, pw, ph, pw, ph);
    }

    private static void trim() {
        Iterator<Map.Entry<String, Face>> it = FACES.entrySet().iterator();
        while (FACES.size() > KEPT && it.hasNext()) {
            Face old = it.next().getValue();
            it.remove();
            Minecraft.getInstance().getTextureManager().release(old.id);
        }
    }
}
