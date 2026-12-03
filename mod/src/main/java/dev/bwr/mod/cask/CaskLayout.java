package dev.bwr.mod.cask;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Geometry of the dry storage cask: a vertical ventilated concrete overpack, 3.0 m across (it must fit three blocks) and 5.6 m tall,
 * holding a welded canister of 68 assemblies in a 10 x 10 basket with the corners cut (rows of 4, 6, 8, 8, 8, 8, 8, 8, 6, 4).
 *
 * <p>The cask is a 3 x 3 x 6 block multiblock. Cell (px, pz, py) sits at the controller's position plus (px - 1, py, pz - 1); the controller
 * is the middle of the bottom layer. Every cell has the voxel shape of the part of a round cylinder that passes through it (one-sixteenth
 * of a block resolution), so players and mobs stand against and walk round the real round shape. The top layer is a 0.6 m lid.
 */
public final class CaskLayout {
    private CaskLayout() {
    }

    public static final int WIDTH = 3;
    public static final int CELLS_HIGH = 6;
    /** Radius of the overpack, m. */
    public static final double RADIUS = 1.5;
    /** Radius of the lid layer, m. */
    public static final double LID_RADIUS = 1.3;
    /** Height of the top layer (the lid), m. */
    public static final double LID_HEIGHT = 0.6;
    /** Overall height, m. */
    public static final double HEIGHT = CELLS_HIGH - 1 + LID_HEIGHT;
    /** Assemblies in a canister. */
    public static final int CAPACITY = 68;
    /** Height of an assembly's lifting handle above the cask floor when it stands in the basket (0.3 m basket floor, 4.5 m assembly), m. */
    public static final double SEAT_ABOVE_BASE = 4.8;
    /** Pitch of the basket, m (the canister is about 1.7 m across). */
    public static final double PITCH = 0.16;
    private static final int[] ROWS = {4, 6, 8, 8, 8, 8, 8, 8, 6, 4};

    private static final double[][] CELL_XZ = new double[CAPACITY][];

    static {
        int i = 0;
        for (int r = 0; r < ROWS.length; r++) {
            double z = (r - (ROWS.length - 1) / 2.0) * PITCH;
            for (int c = 0; c < ROWS[r]; c++) {
                double x = (c - (ROWS[r] - 1) / 2.0) * PITCH;
                CELL_XZ[i++] = new double[]{x, z};
            }
        }
    }

    /** Offset from the cask's axis of the basket cell {@code i}: x, z in metres. */
    public static double[] cellOffset(int i) {
        return CELL_XZ[Math.floorMod(i, CAPACITY)];
    }

    /** The controller's position for a cask standing on the pad at {@code pad}. */
    public static BlockPos controllerAbove(BlockPos pad) {
        return pad.above();
    }

    /** World position of the cell (px, pz, py) of a cask whose controller is at {@code controller}. */
    public static BlockPos cell(BlockPos controller, int px, int pz, int py) {
        return controller.offset(px - 1, py, pz - 1);
    }

    // ------------------------------------------------------------------ shapes
    private static final VoxelShape[] SHAPES = new VoxelShape[WIDTH * WIDTH * CELLS_HIGH];

    /** The round collision and selection shape of one cell. */
    public static synchronized VoxelShape shape(int px, int pz, int py) {
        int key = (py * WIDTH + pz) * WIDTH + px;
        VoxelShape s = SHAPES[key];
        if (s == null) {
            s = build(px, pz, py);
            SHAPES[key] = s;
        }
        return s;
    }

    private static VoxelShape build(int px, int pz, int py) {
        boolean lid = py == CELLS_HIGH - 1;
        double radius = lid ? LID_RADIUS : RADIUS;
        double top = lid ? LID_HEIGHT : 1.0;
        double x0 = px - 1.5, z0 = pz - 1.5;
        VoxelShape shape = Shapes.empty();
        for (int i = 0; i < 16; i++) {
            double xa = x0 + i / 16.0, xb = xa + 1 / 16.0;
            // the column is as wide as the circle is at its most generous end, so the shape never sits inside the real cylinder
            double xm = Math.min(Math.abs(xa), Math.abs(xb));
            if (xm >= radius) {
                continue;
            }
            double half = Math.sqrt(radius * radius - xm * xm);
            double za = Math.max(z0, -half), zb = Math.min(z0 + 1, half);
            if (zb - za < 1e-6) {
                continue;
            }
            shape = Shapes.joinUnoptimized(shape, Shapes.box(xa - x0, 0, za - z0, xb - x0, top, zb - z0), BooleanOp.OR);
        }
        return shape.optimize();
    }
}
