package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorLogic;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.AnnunciatorBox;
import dev.bwr.mod.panel.model.AnnunciatorLayout;
import dev.bwr.mod.panel.model.BakedPanelModel;
import dev.bwr.mod.panel.model.GaugeScale;
import dev.bwr.mod.panel.model.Legends;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;

/**
 * The annunciator box: a black frame holding a grid of window tiles, each wider than it is tall (3 x 2 cells), like the
 * reference boxes (ANN PANEL P800-C5, P603-A7). Every tile is a window of its own: dark and blank until it is set up, then a backlit tile in its colour
 * with up to four engraved lines.
 *
 * <p>Cost: the frame and the resting bodies of all the tiles are one static mesh (drawn from the block's vertex buffer); a frame
 * runs one cheap loop over the tiles and draws only the lit ones. The engraved text is captured once into the block's text
 * buffer ({@link #legendsCached}) and drawn with one call, in full detail only (the panel LOD: within 24 blocks); beyond that,
 * and out to 64 blocks, the tiles are colour only, and a blank tile is never drawn lit unless TEST is held.
 */
final class AnnunciatorGridModel implements ComponentModel {
    private static final float BASE_Z = AnnunciatorBox.BASE_Z;
    private static final float TILE_Z = AnnunciatorBox.TILE_Z;
    private static final float LIT_Z = AnnunciatorBox.LIT_Z;
    private static final float FLAG_Z = AnnunciatorBox.FLAG_Z;
    private static final float TEXT_Z = AnnunciatorBox.TEXT_Z;
    private static final float LIP_Z = AnnunciatorBox.LIP_Z;
    /** A blank tile at rest: a dark window. */
    static final int BLANK_BODY = 0x33352F;

    /** The face of the tile at {@code col, row}, {x0, y0, x1, y1}, in cells of the box: {@link AnnunciatorBox#tileRect}, which the editor uses too. */
    static float[] tileRect(PanelComponent component, AnnunciatorData data, int col, int row) {
        return AnnunciatorBox.tileRect(col, row, data.cols(), data.rows(), component.w(), component.h());
    }

    @Override
    public void buildStatic(QuadSink sink, PanelComponent component) {
        AnnunciatorData data = (AnnunciatorData) component.data();
        int cols = data.cols();
        int rows = data.rows();
        float w = component.w();
        float h = component.h();
        sink.box(0, 0, w, h, 0, BASE_Z, AnnunciatorModel.BOX_DARK, false);
        float lip = 0.05f;
        sink.box(0, 0, lip, h, BASE_Z, LIP_Z, AnnunciatorModel.BOX_LIP, false);
        sink.box(w - lip, 0, lip, h, BASE_Z, LIP_Z, AnnunciatorModel.BOX_LIP, false);
        sink.box(0, 0, w, lip, BASE_Z, LIP_Z, AnnunciatorModel.BOX_LIP, false);
        sink.box(0, h - lip, w, lip, BASE_Z, LIP_Z, AnnunciatorModel.BOX_LIP, false);
        for (int row = 0; row < rows; row++) {
            for (int col = 0; col < cols; col++) {
                AnnunciatorData tile = data.tile(col, row);
                float[] r = tileRect(component, data, col, row);
                int body = tile.blank() && component.source(row * cols + col) == dev.bwr.mod.panel.component.InputSources.NONE
                        ? BLANK_BODY : AnnunciatorLayout.offBody(tile.color);
                sink.box(r[0], r[1], r[2] - r[0], r[3] - r[1], BASE_Z, TILE_Z, body, false);
            }
        }
    }

    @Override
    public void renderDynamic(PanelRenderContext context, PanelComponent component) {
        drawLit(context, component);
        if (context.lod() >= PanelRenderContext.LOD_FULL) {
            emitLegends(context, component);
        }
    }

    /** Per frame: the lit tiles and the grey no-signal flag of tiles that are set up. Nothing is allocated. */
    @Override
    public void renderLive(PanelRenderContext context, PanelComponent component) {
        drawLit(context, component);
    }

    private static void drawLit(PanelRenderContext context, PanelComponent component) {
        AnnunciatorData data = (AnnunciatorData) component.data();
        RenderCache cache = RenderCache.of(component);
        boolean testing = AnnunciatorBoxes.testing(cache);
        boolean testOn = testing && context.blinkOn(AnnunciatorBoxes.TEST_FLASH_HZ);
        boolean fast = context.blinkOn(4.0f);
        boolean slow = context.blinkOn(0.5f);
        boolean full = context.lod() >= PanelRenderContext.LOD_FULL;
        int cols = data.cols();
        int rows = data.rows();
        int count = data.tileCount();
        float unit = AnnunciatorBox.tileUnit(component.w(), component.h(), cols, rows);
        float gap = AnnunciatorBox.tileGap(unit);
        float frame = AnnunciatorBox.tileFrame(unit);
        float px = AnnunciatorBox.tilePitch(component.w(), cols, frame, gap);
        float py = AnnunciatorBox.tilePitch(component.h(), rows, frame, gap);
        for (int i = 0; i < count; i++) {
            AnnunciatorData tile = data.tile(i);
            AnnunciatorLogic.Display display = tile.logic.display();
            boolean lit = testing ? testOn : display == AnnunciatorLogic.Display.STEADY
                    || display == AnnunciatorLogic.Display.FLASH && fast || display == AnnunciatorLogic.Display.RINGBACK && slow;
            boolean flag = full && !tile.blank() && Double.isNaN(component.input(i));
            if (!lit && !flag) {
                continue;
            }
            // AnnunciatorBox.tileRect, written out so that a frame allocates nothing
            float x0 = frame + (i % cols) * px;
            float y0 = frame + (i / cols) * py;
            float x1 = x0 + px - gap;
            float y1 = y0 + py - gap;
            if (lit) {
                context.box(x0, y0, x1 - x0, y1 - y0, TILE_Z, LIT_Z, tile.color, true);
            }
            if (flag) {
                context.box(x1 - 0.32f * unit, y0 + 0.04f * unit, 0.26f * unit, 0.14f * unit, TILE_Z, FLAG_Z, ModelDraw.NO_SIGNAL, false);
            }
        }
    }

    @Override
    public boolean legendsCached() {
        return true;
    }

    @Override
    public void renderLegends(PanelRenderContext context, PanelComponent component) {
        emitLegends(context, component);
    }

    /** The engraving of every set up tile, scaled to its tile; captured into the block's text buffer once per revision. */
    @Override
    public void emitLegends(PanelRenderContext context, PanelComponent component) {
        AnnunciatorData data = (AnnunciatorData) component.data();
        int cols = data.cols();
        int rows = data.rows();
        for (int i = 0; i < data.tileCount(); i++) {
            AnnunciatorData tile = data.tile(i);
            if (tile.blank()) {
                continue;
            }
            String[] lines = tile.legend();
            AnnunciatorLayout.Fit fit = fit(component, data, i % cols, i / cols, lines, context.rowAspect(), context.font()::width);
            int ink = AnnunciatorLayout.ink(tile.color, true);
            for (int line = 0; line < fit.lines(); line++) {
                context.text(lines[line], fit.x()[line], fit.y()[line], fit.scale(), TEXT_Z, ink, false);
            }
        }
    }

    @Override
    public List<Legends.Item> textLayout(PanelComponent component, float rowAspect) {
        AnnunciatorData data = (AnnunciatorData) component.data();
        List<Legends.Item> items = new ArrayList<>();
        for (int i = 0; i < data.tileCount(); i++) {
            AnnunciatorData tile = data.tile(i);
            if (tile.blank()) {
                continue;
            }
            String[] lines = tile.legend();
            AnnunciatorLayout.Fit fit = fit(component, data, i % data.cols(), i / data.cols(), lines, rowAspect, GaugeScale::textPixels);
            float cap = Legends.CAP_PIXELS * fit.scale();
            float half = Legends.CAP_PIXELS / 2.0f * fit.scale() * rowAspect;
            for (int line = 0; line < fit.lines(); line++) {
                items.add(new Legends.Item(lines[line], fit.x()[line], fit.y()[line] + half, TEXT_Z, cap, 0.0f,
                        BakedPanelModel.Align.LEFT, AnnunciatorLayout.ink(tile.color, true), false, tile.color));
            }
        }
        return items;
    }

    /** The legend of one tile placed on its face in the box (component cells): up to four lines, fitted to the tile's own width and height. */
    static AnnunciatorLayout.Fit fit(PanelComponent component, AnnunciatorData data, int col, int row, String[] lines, float rowAspect,
                                     ToIntFunction<String> widths) {
        int[] pixels = new int[lines.length];
        for (int i = 0; i < lines.length; i++) {
            pixels[i] = widths.applyAsInt(lines[i]);
        }
        // the tile's face is the window: the legend is fitted to its own width and height
        float[] r = tileRect(component, data, col, row);
        AnnunciatorLayout.Fit local = AnnunciatorLayout.fit(r[2] - r[0], r[3] - r[1], new float[4], pixels, rowAspect);
        float[] x = new float[local.lines()];
        float[] y = new float[local.lines()];
        for (int i = 0; i < x.length; i++) {
            x[i] = local.x()[i] + r[0];
            y[i] = local.y()[i] + r[1];
        }
        return new AnnunciatorLayout.Fit(local.scale(), local.lines(), x, y, local.lineHeight());
    }
}
