package dev.bwr.mod.panel.client;

import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelGeometry;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.AnnunciatorBox;
import dev.bwr.mod.panel.model.Placement;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The zoomed view of an annunciator panel, as pure geometry (no widgets, no client types): where a detached camera stands to frame the
 * whole joined board with room kept on the left for the settings column, which window lies under a screen point, and where a window
 * lands on the screen.
 *
 * <p>The camera looks straight at the face along its normal, so a window is a plain rectangle on the screen. A screen point is
 * turned into a ray from the camera through that point and cut with the face grid of each window's block
 * ({@link PanelGeometry#rayToCell}, 16 cells to a block face), so picking works for every window size and for a window that spans blocks.
 * The camera is close and its view is in perspective, so anything that stands off the face is seen further from the middle of the screen
 * than the face under it: the tiles of a box are therefore outlined and picked on their own raised faces ({@link AnnunciatorBox#tileRect}),
 * the same rectangles the box model draws.
 * Everything is worked out from the camera's own yaw and pitch, the same ones the game renders with, so what is outlined is what is drawn.
 */
public final class EditorView {
    /** The vertical field of view the editor renders with. */
    public static final double FOV_DEGREES = 60.0;
    /** Gap in GUI pixels between the settings column, the screen edges and the board. */
    private static final int MARGIN = 36;
    /** Nearest the camera comes to the face, in blocks. */
    private static final double MIN_DISTANCE = 1.5;

    /** One annunciator window of the board: its block, the part and the block's face frame. */
    public record Window(PanelBlockEntity owner, PanelComponent component, PanelGeometry.Frame frame) {
        /**
         * The part as its block holds it now. Every full state from the server replaces the block's part objects, so the one this window
         * was made with goes stale (its text, its wiring) the moment an edit comes back: the part is looked up by its id each time, and
         * the old object is the answer only while the part is gone.
         */
        @Override
        public PanelComponent component() {
            PanelComponent live = owner.component(component.id());
            return live != null ? live : component;
        }

        public BlockPos ownerPos() {
            return owner.getBlockPos();
        }

        public int id() {
            return component.id(); // the id never changes: no lookup
        }

        /** How many tiles the part has: one for an old window, columns times rows for a box. */
        public int tiles() {
            return component.data() instanceof dev.bwr.mod.panel.component.AnnunciatorData d ? d.tileCount() : 1;
        }

        public int cols() {
            return component.data() instanceof dev.bwr.mod.panel.component.AnnunciatorData d ? d.cols() : 1;
        }
    }

    /** A tile under a point: the window and the tile's number in it ({@code row * cols + col}; 0 for an old window). */
    public record Pick(Window window, int tile) {
        public boolean same(Pick other) {
            return other != null && other.tile == tile && other.window.component() == window.component();
        }
    }

    public final BlockPos anchor;
    public final List<Window> windows;
    /** Where the camera is, and the way it looks. */
    public final Vec3 camera;
    public final float yaw;
    public final float pitch;
    /** The camera's unit axes: forward, to its right, up. */
    public final Vec3 forward;
    public final Vec3 right;
    public final Vec3 up;
    /** The size of the screen in GUI pixels. */
    public final int width;
    public final int height;
    /** Half the tangent of the vertical field of view. */
    private final double halfTan;
    /** Blocks the camera stands from the face. */
    public final double distance;

    private EditorView(BlockPos anchor, List<Window> windows, Vec3 camera, float yaw, float pitch, int width, int height, double distance) {
        this.anchor = anchor;
        this.windows = windows;
        this.camera = camera;
        this.yaw = yaw;
        this.pitch = pitch;
        this.width = width;
        this.height = height;
        this.distance = distance;
        this.halfTan = Math.tan(Math.toRadians(FOV_DEGREES) / 2.0);
        // The axes the game builds the camera from: forward from yaw and pitch, right = forward x up, up = right x forward.
        double yawRad = Math.toRadians(yaw);
        double pitchRad = Math.toRadians(pitch);
        this.forward = new Vec3(-Math.sin(yawRad) * Math.cos(pitchRad), -Math.sin(pitchRad), Math.cos(yawRad) * Math.cos(pitchRad));
        Vec3 r = forward.cross(new Vec3(0, 1, 0));
        // Looking straight up or down the cross product vanishes: the camera's right is then the limit it has as the pitch nears 90, which
        // still turns with the yaw (so the yaw alone decides how a level face is turned on the screen).
        this.right = r.lengthSqr() < 1.0e-9 ? new Vec3(-Math.cos(yawRad), 0, -Math.sin(yawRad)) : r.normalize();
        this.up = right.cross(forward).normalize();
    }

    /**
     * Frames the joined board that holds {@code anchor}: the camera on the face normal, far enough that the whole board fits in the part of the
     * screen right of {@code leftPixels}. Null when the board is not loaded or holds no annunciator window.
     */
    public static EditorView frame(Level level, BlockPos anchor, int width, int height, int leftPixels) {
        List<PanelBlockEntity> board = PanelEditorOps.board(level, anchor);
        if (board.isEmpty() || !(level.getBlockEntity(anchor) instanceof PanelBlockEntity clicked)) {
            return null;
        }
        PanelGeometry.Frame face = PanelGeometry.frame(clicked);
        Vec3 normal = new Vec3(face.nx, face.ny, face.nz);
        Vec3 faceRight = new Vec3(face.rightX, face.rightY, face.rightZ);
        Vec3 faceDown = new Vec3(face.downX, face.downY, face.downZ);
        double minR = Double.MAX_VALUE, maxR = -Double.MAX_VALUE, minD = Double.MAX_VALUE, maxD = -Double.MAX_VALUE;
        double planeN = 0;
        boolean first = true;
        List<Window> windows = new ArrayList<>();
        for (PanelBlockEntity be : board) {
            PanelGeometry.Frame frame = PanelGeometry.frame(be);
            BlockPos at = be.getBlockPos();
            int rows = PanelGeometry.rows(be.panelType());
            for (int corner = 0; corner < 4; corner++) {
                double cu = (corner & 1) == 0 ? 0 : PanelGeometry.GRID;
                double cv = (corner & 2) == 0 ? 0 : rows;
                Vec3 p = new Vec3(at.getX() + frame.x(cu, cv, 0), at.getY() + frame.y(cu, cv, 0), at.getZ() + frame.z(cu, cv, 0));
                double pr = p.dot(faceRight);
                double pd = p.dot(faceDown);
                minR = Math.min(minR, pr);
                maxR = Math.max(maxR, pr);
                minD = Math.min(minD, pd);
                maxD = Math.max(maxD, pd);
                if (first) {
                    planeN = p.dot(normal);
                    first = false;
                }
            }
            for (PanelComponent component : be.owned()) {
                if (component.type() instanceof AnnunciatorType) {
                    windows.add(new Window(be, component, frame));
                }
            }
        }
        if (windows.isEmpty()) {
            return null;
        }
        double boardWidth = Math.max(0.5, maxR - minR);
        double boardHeight = Math.max(0.5, maxD - minD);
        Vec3 centre = faceRight.scale((minR + maxR) / 2.0).add(faceDown.scale((minD + maxD) / 2.0)).add(normal.scale(planeN));

        double half = Math.tan(Math.toRadians(FOV_DEGREES) / 2.0);
        double availableWidth = Math.max(40, width - leftPixels - 2 * MARGIN);
        double availableHeight = Math.max(40, height - 2 * MARGIN);
        double distance = Math.max(MIN_DISTANCE, Math.max(boardWidth * height / (2.0 * half * availableWidth),
                boardHeight * height / (2.0 * half * availableHeight)));

        Vec3 look = normal.scale(-1.0);
        float yaw = (float) Math.toDegrees(Math.atan2(-look.x, look.z));
        if (Math.abs(look.y) > 0.9999) {
            // A level face (a desk top) is looked at straight down: the look has no heading, so the yaw turns the picture instead. The top of the
            // screen is the far side of the face (away from the operator): the face's "up" is minus its down direction, and looking down the
            // screen's up is the camera's heading (looking up it is the opposite).
            double sign = look.y < 0 ? 1.0 : -1.0;
            yaw = (float) Math.toDegrees(Math.atan2(sign * faceDown.x, -sign * faceDown.z));
        }
        float pitch = (float) -Math.toDegrees(Math.asin(Math.max(-1.0, Math.min(1.0, look.y))));
        // Put the board's centre in the middle of the free part of the screen: the camera slides sideways by the offset.
        double pixelsPerBlock = height / (2.0 * distance * half);
        double centreX = leftPixels + MARGIN + availableWidth / 2.0;
        double shift = (centreX - width / 2.0) / pixelsPerBlock;
        EditorView probe = new EditorView(anchor, windows, centre, yaw, pitch, width, height, distance);
        Vec3 camera = centre.add(normal.scale(distance)).subtract(probe.right.scale(shift));
        return new EditorView(anchor, windows, camera, yaw, pitch, width, height, distance);
    }

    /** The unit direction of the ray from the camera through the screen point (GUI pixels). */
    public Vec3 ray(double mouseX, double mouseY) {
        double x = (mouseX - width / 2.0) / (height / 2.0) * halfTan;
        double y = (height / 2.0 - mouseY) / (height / 2.0) * halfTan;
        return forward.add(right.scale(x)).add(up.scale(y)).normalize();
    }

    /** The window under the screen point, or null. */
    public Window pick(double mouseX, double mouseY) {
        Pick pick = pickTile(mouseX, mouseY);
        return pick == null ? null : pick.window();
    }

    /**
     * The tile under the screen point, or null. An old window is one tile that covers its whole footprint: the ray is cut with the face grid of
     * its block. The tiles of a box stand off the face, and the camera is close, so the ray is cut with the plane of the tile faces
     * ({@link AnnunciatorBox#TILE_Z} above the face) and the tile is the one whose share of the box holds that point
     * ({@link AnnunciatorBox#tileAt}): the tile picked is the tile drawn there.
     */
    public Pick pickTile(double mouseX, double mouseY) {
        Vec3 dir = ray(mouseX, mouseY);
        double[] cell = new double[2];
        Pick best = null;
        double bestDistance = Double.MAX_VALUE;
        for (Window window : windows) {
            BlockPos at = window.ownerPos();
            PanelGeometry.Frame frame = window.frame();
            PanelComponent part = window.component();
            AnnunciatorData box = box(part);
            Placement fit = fit(window);
            double lift = box == null ? 0.0 : fit.z(AnnunciatorBox.TILE_Z) / PanelGeometry.GRID;
            if (!PanelGeometry.rayToCell(frame, at.getX() + frame.nx * lift, at.getY() + frame.ny * lift, at.getZ() + frame.nz * lift,
                    camera.x, camera.y, camera.z, dir.x, dir.y, dir.z, cell)) {
                continue;
            }
            if (cell[0] >= part.x() && cell[0] < part.x() + part.w() && cell[1] >= part.y() && cell[1] < part.y() + part.h()) {
                double d = distanceTo(window, cell[0], cell[1]);
                if (d < bestDistance) {
                    bestDistance = d;
                    // the cell on the face back to the box's own cells (the inverse of the fit the box is drawn with)
                    best = new Pick(window, box == null ? 0
                            : AnnunciatorBox.tileAt((cell[0] - part.x() - fit.offsetX) / fit.scale, (cell[1] - part.y() - fit.offsetY) / fit.rowScale,
                            box.cols(), box.rows(), part.w(), part.h()));
                }
            }
        }
        return best;
    }

    /** The part's data when it is a tile box, else null. */
    private static AnnunciatorData box(PanelComponent part) {
        return part.data() instanceof AnnunciatorData ann && ann.isGrid() ? ann : null;
    }

    private double distanceTo(Window window, double cu, double cv) {
        BlockPos at = window.ownerPos();
        PanelGeometry.Frame frame = window.frame();
        return camera.distanceTo(new Vec3(at.getX() + frame.x(cu, cv, 0), at.getY() + frame.y(cu, cv, 0), at.getZ() + frame.z(cu, cv, 0)));
    }

    /** Where a world point lands on the screen, in GUI pixels, or null when it is behind the camera. */
    public double[] project(Vec3 world) {
        Vec3 rel = world.subtract(camera);
        double z = rel.dot(forward);
        if (z < 1.0e-4) {
            return null;
        }
        double scale = (height / 2.0) / halfTan;
        return new double[] {width / 2.0 + rel.dot(right) / z * scale, height / 2.0 - rel.dot(up) / z * scale};
    }

    /**
     * The screen rectangle of one tile of a window. For a box it is the tile's own face as the box model draws it
     * ({@link AnnunciatorBox#tileRect}, at {@link AnnunciatorBox#TILE_Z}), lifted {@code lift} sixteenths of a block off that face, so with no
     * lift it lies exactly on the tile. An old window's one tile is the whole part ({@link #rect}).
     */
    public double[] tileRect(Window window, int tile, double lift) {
        PanelComponent part = window.component();
        AnnunciatorData box = box(part);
        if (box == null) {
            return rect(window, lift);
        }
        float[] r = AnnunciatorBox.tileRect(tile % box.cols(), tile / box.cols(), box.cols(), box.rows(), part.w(), part.h());
        Placement fit = fit(window);
        return rectOf(window, part.x() + fit.x(r[0]), part.y() + fit.y(r[1]), (r[2] - r[0]) * fit.scale, (r[3] - r[1]) * fit.rowScale,
                fit.z(AnnunciatorBox.TILE_Z) + lift);
    }

    /**
     * How the game draws a window onto its face: every annunciator model goes through {@code ProportionedComponentModel}, which fits the window's
     * cell rectangle onto the face in real lengths. On a sloped face a row is longer than a column is wide ({@code vLength}: 1.41 on a bench
     * face), so the drawing keeps its proportions, is as wide as the footprint and shorter than it, and is centred in it. A flat or level face
     * has aspect 1 and the fit changes nothing. The outlines and the picking use the same fit, so what is outlined and picked is what is drawn.
     */
    static Placement fit(Window window) {
        PanelComponent part = window.component();
        return Placement.fit(part.w(), part.h(), part.w(), part.h(), (float) window.frame().vLength)
                .withElevation(Placement.elevationFactor(part.w(), part.h()));
    }

    /** How far off its surface the outline of a window's tile is drawn: on the very face of a box's tile, a little off an old window's footprint. */
    public double outlineLift(Window window) {
        return box(window.component()) == null ? 0.6 : 0.0;
    }

    /** The screen rectangle {@code {left, top, right, bottom}} of a window, lifted {@code lift} sixteenths of a block off the face; null if it is off screen. */
    public double[] rect(Window window, double lift) {
        PanelComponent part = window.component();
        Placement fit = fit(window);
        return rectOf(window, part.x() + fit.offsetX, part.y() + fit.offsetY, part.w() * fit.scale, part.h() * fit.rowScale, lift);
    }

    /** The screen bounds of a rectangle of cells of the window's block, {@code lift} sixteenths of a block above the face. */
    private double[] rectOf(Window window, double x, double y, double w, double h, double lift) {
        BlockPos at = window.ownerPos();
        PanelGeometry.Frame frame = window.frame();
        double left = Double.MAX_VALUE, top = Double.MAX_VALUE, right = -Double.MAX_VALUE, bottom = -Double.MAX_VALUE;
        for (int corner = 0; corner < 4; corner++) {
            double cu = x + ((corner & 1) == 0 ? 0 : w);
            double cv = y + ((corner & 2) == 0 ? 0 : h);
            double[] screen = project(new Vec3(at.getX() + frame.x(cu, cv, lift), at.getY() + frame.y(cu, cv, lift),
                    at.getZ() + frame.z(cu, cv, lift)));
            if (screen == null) {
                return null;
            }
            left = Math.min(left, screen[0]);
            top = Math.min(top, screen[1]);
            right = Math.max(right, screen[0]);
            bottom = Math.max(bottom, screen[1]);
        }
        return new double[] {left, top, right, bottom};
    }

    /** The window of {@code ownerPos} with part id {@code id}, or null. */
    public Window window(BlockPos ownerPos, int id) {
        for (Window window : windows) {
            if (window.ownerPos().equals(ownerPos) && window.id() == id) {
                return window;
            }
        }
        return null;
    }
}
