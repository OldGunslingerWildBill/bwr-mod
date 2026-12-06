package dev.bwr.mod.condenser.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.bwr.mod.client.MachineMeshCache;
import dev.bwr.mod.condenser.CondenserBlock;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.eccs.TurbineAssemblyBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Vector3f;

/**
 * The heater cascade inlet nozzle: drawn where a steam line ends on the condenser shell (CONDENSER-AND-MSIV.md). The pipe brings its
 * own bolted flange up to the cell face; this is the condenser's half of the joint and what joins it to the shell: a gasket and a
 * weld-neck flange with its studs on the cell face, a neck as long as the shell is deep inside the cell at that point, and a reinforcing
 * pad in the shell's enamel where the neck goes through the plate. The steel, gasket and enamel colours are those of the condenser's
 * own make-up nozzles; the geometry is built here, in code, from nothing but those numbers.
 *
 * <p>How deep the shell is behind a face is measured once per face, on the client, by a ray through the condenser's own mesh along the
 * pipe's axis, so the neck ends on the plate that is really there, not on the cell's bounding box.
 */
public final class CondenserDrainNozzle {
    private CondenserDrainNozzle() {}

    private static final int SIDES = 16;
    // Sized for the steam line (pipe radius 6/16, its own machine flange 7.25/16).
    private static final float GASKET_R = .40f, GASKET_Z = .025f, FLANGE_R = .47f, FLANGE_Z = .12f, NECK_R = .375f, PAD_R = .495f, PAD_T = .035f, STUD_R = .425f;
    private static final float[] STEEL = {.722f, .767f, .792f}, PIPE_STEEL = {.527f, .575f, .601f}, GASKET = {.160f, .183f, .200f}, ENAMEL = {.172f, .373f, .473f};
    /** The longest neck drawn, blocks: a face with nothing behind it for this far gets a neck to the cell's own bounds instead. */
    private static final float MAX_DEPTH = 1.5f;

    private record Key(int depth64) {}

    /** Draw the nozzles of one shell cell: one for each face of it that is a drain inlet. The pose is at the cell's corner. */
    public static void render(CondenserBlockEntity be, PoseStack pose, MultiBufferSource buffers, int overlay) {
        var state = be.getBlockState();
        for (Direction d : Direction.values()) {
            if (!state.getValue(CondenserBlock.DRAIN_INLET.get(d))) continue;
            float depth = be.drainNozzleDepth[d.ordinal()];
            if (Float.isNaN(depth)) depth = be.drainNozzleDepth[d.ordinal()] = depth(be, d);
            int depth64 = Math.round(depth * 64);
            int light = be.getLevel() == null ? 15728880 : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(d));
            pose.pushPose();
            pose.translate(.5, .5, .5);
            // The nozzle is built facing north: its flange on z = 0, the shell towards +z.
            switch (d) {
                case SOUTH -> pose.mulPose(Axis.YP.rotationDegrees(180));
                case WEST -> pose.mulPose(Axis.YP.rotationDegrees(90));
                case EAST -> pose.mulPose(Axis.YP.rotationDegrees(-90));
                case UP -> pose.mulPose(Axis.XP.rotationDegrees(90));
                case DOWN -> pose.mulPose(Axis.XP.rotationDegrees(-90));
                default -> { }
            }
            pose.translate(-.5, -.5, -.5);
            MachineMeshCache.draw(new Key(depth64), b -> build(b, depth64 / 64f), pose, buffers, light, overlay);
            pose.popPose();
        }
    }

    /** Distance from the face {@code d} of this cell to the condenser's shell along the pipe's axis, blocks. */
    static float depth(CondenserBlockEntity be, Direction d) {
        var layout = be.layout();
        var cell = layout.cell(be.cellIndex());
        var facing = be.getBlockState().getValue(CondenserBlock.FACING);
        float fallback = 0;
        if (cell != null) {
            var box = cell.shape(facing).bounds();
            fallback = (float) switch (d) {
                case WEST -> box.minX; case EAST -> 1 - box.maxX; case DOWN -> box.minY; case UP -> 1 - box.maxY; case NORTH -> box.minZ; default -> 1 - box.maxZ;
            };
        }
        if (cell == null) return fallback;
        // The face in the model's own frame (the layout's, facing north).
        Direction local = d;
        if (d.getAxis().isHorizontal()) for (Direction candidate : Direction.Plane.HORIZONTAL) if (TurbineAssemblyBlock.turn(candidate, facing) == d) local = candidate;
        var model = Minecraft.getInstance().getModelManager().getModel(modelOf(be));
        var n = local.getNormal();
        float ox = cell.local().getX() + .5f + n.getX() * .51f, oy = cell.local().getY() + .5f + n.getY() * .51f, oz = cell.local().getZ() + .5f + n.getZ() * .51f;
        float dx = -n.getX(), dy = -n.getY(), dz = -n.getZ();
        float best = Float.MAX_VALUE;
        int stride = DefaultVertexFormat.BLOCK.getVertexSize() / 4;
        var random = RandomSource.create(42);
        for (int side = 0; side < 7; side++) {
            for (var quad : model.getQuads(null, side < 6 ? Direction.values()[side] : null, random, ModelData.EMPTY, null)) {
                int[] v = quad.getVertices();
                if (v.length < stride * 4) continue;
                Vector3f[] p = new Vector3f[4];
                for (int i = 0; i < 4; i++) p[i] = new Vector3f(Float.intBitsToFloat(v[i * stride]), Float.intBitsToFloat(v[i * stride + 1]), Float.intBitsToFloat(v[i * stride + 2]));
                best = Math.min(best, Math.min(hit(ox, oy, oz, dx, dy, dz, p[0], p[1], p[2]), hit(ox, oy, oz, dx, dy, dz, p[0], p[2], p[3])));
            }
        }
        float found = best - .01f;
        return found >= 0 && found <= MAX_DEPTH ? found : Math.max(0, fallback);
    }

    private static ModelResourceLocation modelOf(CondenserBlockEntity be) {
        var layout = be.layout();
        return layout == dev.bwr.mod.condenser.CondenserLayout.LEGACY ? CondenserRenderer.LEGACY_MODEL : layout == dev.bwr.mod.condenser.CondenserLayout.COMPACT_V2 ? CondenserRenderer.COMPACT_V2_MODEL
                : layout == dev.bwr.mod.condenser.CondenserLayout.WIDE_V3 ? CondenserRenderer.WIDE_V3_MODEL : CondenserRenderer.MODEL;
    }

    /** Ray against one triangle (either side): the distance along the ray, or MAX_VALUE. */
    private static float hit(float ox, float oy, float oz, float dx, float dy, float dz, Vector3f a, Vector3f b, Vector3f c) {
        float e1x = b.x - a.x, e1y = b.y - a.y, e1z = b.z - a.z, e2x = c.x - a.x, e2y = c.y - a.y, e2z = c.z - a.z;
        float px = dy * e2z - dz * e2y, py = dz * e2x - dx * e2z, pz = dx * e2y - dy * e2x;
        float det = e1x * px + e1y * py + e1z * pz;
        if (Math.abs(det) < 1e-9f) return Float.MAX_VALUE;
        float inv = 1 / det, tx = ox - a.x, ty = oy - a.y, tz = oz - a.z;
        float u = (tx * px + ty * py + tz * pz) * inv;
        if (u < 0 || u > 1) return Float.MAX_VALUE;
        float qx = ty * e1z - tz * e1y, qy = tz * e1x - tx * e1z, qz = tx * e1y - ty * e1x;
        float w = (dx * qx + dy * qy + dz * qz) * inv;
        if (w < 0 || u + w > 1) return Float.MAX_VALUE;
        float t = (e2x * qx + e2y * qy + e2z * qz) * inv;
        return t > 0 ? t : Float.MAX_VALUE;
    }

    // --- geometry ------------------------------------------------------------------------------------------------------------------------

    private static void build(MachineMeshCache.Builder b, float depth) {
        var sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(ResourceLocation.withDefaultNamespace("block/white_concrete"));
        float u = sprite.getU(.5f), v = sprite.getV(.5f);
        // gasket, on the joint face
        tube(b, u, v, GASKET_R, 0, GASKET_Z, GASKET);
        // flange: rim, the face towards the pipe (what shows outside the pipe's own flange) and the back
        tube(b, u, v, FLANGE_R, GASKET_Z, FLANGE_Z, STEEL);
        ring(b, u, v, GASKET_R, FLANGE_R, GASKET_Z, false, STEEL);
        ring(b, u, v, NECK_R, FLANGE_R, FLANGE_Z, true, STEEL);
        // eight studs with their nuts behind the flange
        for (int i = 0; i < 8; i++) {
            double a = (i + .5) * Math.PI / 4;
            float cx = .5f + (float) Math.cos(a) * STUD_R, cy = .5f + (float) Math.sin(a) * STUD_R;
            box(b, u, v, cx - .028f, cy - .028f, FLANGE_Z, cx + .028f, cy + .028f, FLANGE_Z + .04f, PIPE_STEEL);
            box(b, u, v, cx - .014f, cy - .014f, FLANGE_Z + .04f, cx + .014f, cy + .014f, FLANGE_Z + .065f, STEEL);
        }
        // neck, into the plate
        float end = depth + .03f;
        if (end > FLANGE_Z) tube(b, u, v, NECK_R, FLANGE_Z, end, STEEL);
        // reinforcing pad on the shell, in the shell's enamel
        float front = Math.max(0.002f, depth - PAD_T);
        if (depth > front) {
            tube(b, u, v, PAD_R, front, depth, ENAMEL);
            ring(b, u, v, NECK_R, PAD_R, front, false, ENAMEL);
        }
    }

    private static float cx(int i, float r) { return .5f + r * (float) Math.cos(2 * Math.PI * (i + .5) / SIDES); }
    private static float cy(int i, float r) { return .5f + r * (float) Math.sin(2 * Math.PI * (i + .5) / SIDES); }

    /** The outside of a cylinder about the nozzle's axis from z0 to z1. */
    private static void tube(MachineMeshCache.Builder b, float u, float v, float r, float z0, float z1, float[] c) {
        for (int i = 0; i < SIDES; i++) {
            int j = (i + 1) % SIDES;
            float nx = (float) Math.cos(2 * Math.PI * (i + 1) / SIDES), ny = (float) Math.sin(2 * Math.PI * (i + 1) / SIDES);
            quad(b, u, v, c, nx, ny, 0, cx(i, r), cy(i, r), z0, cx(j, r), cy(j, r), z0, cx(j, r), cy(j, r), z1, cx(i, r), cy(i, r), z1);
        }
    }

    /** A flat ring at z, facing the shell ({@code inward}) or the pipe. */
    private static void ring(MachineMeshCache.Builder b, float u, float v, float r0, float r1, float z, boolean inward, float[] c) {
        for (int i = 0; i < SIDES; i++) {
            int j = (i + 1) % SIDES;
            quad(b, u, v, c, 0, 0, inward ? 1 : -1, cx(i, r0), cy(i, r0), z, cx(j, r0), cy(j, r0), z, cx(j, r1), cy(j, r1), z, cx(i, r1), cy(i, r1), z);
        }
    }

    private static void box(MachineMeshCache.Builder b, float u, float v, float x0, float y0, float z0, float x1, float y1, float z1, float[] c) {
        quad(b, u, v, c, 0, 0, -1, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0);
        quad(b, u, v, c, 0, 0, 1, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(b, u, v, c, -1, 0, 0, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1);
        quad(b, u, v, c, 1, 0, 0, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
        quad(b, u, v, c, 0, -1, 0, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(b, u, v, c, 0, 1, 0, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1);
    }

    /** One quad with normal n, wound so that it faces along n whatever order the corners were given in. */
    private static void quad(MachineMeshCache.Builder b, float u, float v, float[] c, float nx, float ny, float nz,
                             float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz) {
        float ux = bx - ax, uy = by - ay, uz = bz - az, wx = cx - ax, wy = cy - ay, wz = cz - az;
        float facing = (uy * wz - uz * wy) * nx + (uz * wx - ux * wz) * ny + (ux * wy - uy * wx) * nz;
        if (facing >= 0) {
            b.vertex(ax, ay, az, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(bx, by, bz, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(cx, cy, cz, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(dx, dy, dz, u, v, nx, ny, nz, c[0], c[1], c[2]);
        } else {
            b.vertex(dx, dy, dz, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(cx, cy, cz, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(bx, by, bz, u, v, nx, ny, nz, c[0], c[1], c[2]);
            b.vertex(ax, ay, az, u, v, nx, ny, nz, c[0], c[1], c[2]);
        }
    }
}
