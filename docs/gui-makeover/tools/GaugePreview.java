import dev.bwr.mod.gui.client.style.BwrStyle;
import dev.bwr.mod.gui.client.style.GaugeArt;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;

import javax.imageio.ImageIO;

/**
 * Draws the turbine speed dial and its edgewise meter outside the game, for looking at a face without a launch.
 * Not part of the mod. GaugeArt and BwrStyle import nothing from Minecraft, so three files compile on their own:
 *
 * <pre>
 * javac -d out docs/gui-makeover/tools/GaugePreview.java \
 *     mod/src/main/java/dev/bwr/mod/gui/client/style/GaugeArt.java mod/src/main/java/dev/bwr/mod/gui/client/style/BwrStyle.java
 * java -cp out GaugePreview some/folder
 * </pre>
 *
 * The scale is the one of {@code ShaftSpeedGauge} (0 to 2,400 rpm, rated 1,800, +/- 30 rpm window, 1,980 rpm overspeed),
 * written out here because that class needs the core module.
 */
public final class GaugePreview {
    public static void main(String[] args) throws Exception {
        GaugeArt.Scale s = new GaugeArt.Scale(0, 2000, 200, 100, 20, 100, 1500,
                List.of(new GaugeArt.Band(1770, 1830, BwrStyle.ZONE_NORMAL, false), new GaugeArt.Band(1980, 2400, BwrStyle.ZONE_LIMIT, false)),
                "SHAFT SPEED", "RPM", "X 100");
        String dir = args.length > 0 ? args[0] : ".";
        for (int size : new int[] {208, 312, 416}) {
            for (double rpm : new double[] {0, 3, 640, 1800, 2050}) {
                GaugeArt.Canvas c = GaugeArt.dialFace(s, size);
                GaugeArt.dialPointer(c, s, rpm);
                write(c, dir + "/dial-" + size + "-" + (int) rpm + ".png");
            }
        }
        for (int k : new int[] {2, 3, 4}) {
            GaugeArt.Canvas c = GaugeArt.edgewiseFace(s, 150 * k, 28 * k);
            GaugeArt.edgewisePointer(c, s, 1500);
            write(c, dir + "/edgewise-" + k + ".png");
        }
        // phase 2: the slim and the vertical form, and the demand bug (the reactor's level scale and a 0 to 100 % scale)
        GaugeArt.Scale level = new GaugeArt.Scale(-180, 60, 60, 20, 10, 1, Double.NaN,
                List.of(new GaugeArt.Band(10.5, 52, BwrStyle.ZONE_NORMAL, false), new GaugeArt.Band(-180, -167, BwrStyle.ZONE_LIMIT, true)), "", "IN", "");
        GaugeArt.Scale percent = new GaugeArt.Scale(0, 100, 20, 10, 2, 1, Double.NaN, List.of(), "", "%", "");
        for (int k : new int[] {2, 3, 4}) {
            GaugeArt.Canvas c = GaugeArt.edgewiseFace(GaugeArt.Edge.SLIM, level, 128 * k, 12 * k);
            GaugeArt.edgewisePointer(GaugeArt.Edge.SLIM, c, level, 33.2);
            write(c, dir + "/slim-level-" + k + ".png");
            c = GaugeArt.edgewiseFace(GaugeArt.Edge.HORIZONTAL, percent, 176 * k, 18 * k);
            GaugeArt.edgewiseBug(GaugeArt.Edge.HORIZONTAL, c, percent, 65);
            GaugeArt.edgewisePointer(GaugeArt.Edge.HORIZONTAL, c, percent, 61.2);
            write(c, dir + "/speed-bug-" + k + ".png");
            c = GaugeArt.edgewiseFace(GaugeArt.Edge.VERTICAL, level, 30 * k, 150 * k);
            GaugeArt.edgewiseBug(GaugeArt.Edge.VERTICAL, c, level, 33.5);
            GaugeArt.edgewisePointer(GaugeArt.Edge.VERTICAL, c, level, -12.4);
            write(c, dir + "/vertical-level-" + k + ".png");
            c = GaugeArt.edgewiseFace(GaugeArt.Edge.VERTICAL, percent, 28 * k, 120 * k);
            GaugeArt.edgewiseBug(GaugeArt.Edge.VERTICAL, c, percent, 65);
            GaugeArt.edgewisePointer(GaugeArt.Edge.VERTICAL, c, percent, 61.2);
            write(c, dir + "/vertical-percent-" + k + ".png");
        }
    }

    private static void write(GaugeArt.Canvas c, String path) throws Exception {
        BufferedImage im = new BufferedImage(c.w, c.h, BufferedImage.TYPE_INT_ARGB);
        im.setRGB(0, 0, c.w, c.h, c.argb, 0, c.w);
        ImageIO.write(im, "png", new File(path));
    }
}
