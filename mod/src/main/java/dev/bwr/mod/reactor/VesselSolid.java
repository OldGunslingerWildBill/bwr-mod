package dev.bwr.mod.reactor;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The formed vessel as a solid thing, on both sides: what a player bumps into, where a block may go, and where the water is.
 *
 * <p>The construction box stays in the world for validation, but the drawn vessel is a cylinder with dished heads inside it
 * ({@link VesselProfile}). Three things follow that drawn shape here instead of the box:
 * <ul>
 *   <li><b>Shell cells</b> ({@link #cellShape}): a vessel block of a formed reactor collides and is picked only where the drawn
 *   steel passes through its cell. A cell the closed vessel never touches is <i>clear</i> ({@link #clear}): empty, and a block may
 *   be placed there ({@link ReactorVesselBlock#canBeReplaced}); {@link ReactorStructure} accepts that.</li>
 *   <li><b>Inside the box</b> ({@link #collisions}): the wall where it crosses interior cells, and the internals (shroud, core plate,
 *   fuel and top guide, shroud head and separators, dryer, jet pumps). Those cells are air, so the boxes are handed to entity
 *   movement by {@code EntityMixin}; nothing is written to the world.</li>
 *   <li><b>Water</b> ({@link #fluidAt}): with the head off, the cells under the drawn water surface in the vessel, and the cells of
 *   the flooded well, answer {@code Level.getFluidState} with water ({@code LevelMixin}). Swimming, the view, bubbles and drowning
 *   are then the game's own. The reactor's inventory is only read.</li>
 * </ul>
 * One immutable {@link Body} per formed reactor, rebuilt when the envelope, the head or a removable assembly changes; the lookups
 * are lock-free.
 */
public final class VesselSolid {
    /** Column width of the collision boxes: inside the box, and of a shell cell's block shape. */
    static final double FINE = .125, CELL = .25;

    /** The y-range a revolved part occupies over a column whose radius (a fraction of the width) runs from rmin to rmax. */
    private interface Span {
        boolean at(double rmin, double rmax, double[] out);
    }

    private record Rev(double rIn, double rOut, double yMin, double yMax, Span span) {
        static Rev ring(double rIn, double rOut, double y0, double y1) {
            return new Rev(rIn, rOut, y0, y1, (a, b, out) -> {
                out[0] = y0;
                out[1] = y1;
                return true;
            });
        }
    }

    /** One formed reactor. Local coordinates: x and z from the middle of the footprint, y up from the bottom of the envelope. */
    public static final class Body {
        final WeakReference<Level> level;
        final BlockPos owner, min, max;
        final int w, d, h;
        final double cx, cz;
        final boolean open;
        final int internalsOut;
        final List<VesselAppearance.Jet> jets;
        final VesselProfile p;
        /** The steel as it stands now, and with the head on (which decides the clear cells). */
        final List<Rev> shell = new ArrayList<>(), closedShell = new ArrayList<>(), internals = new ArrayList<>();
        final List<AABB> boxes = new ArrayList<>();
        final CavitySeal.Visual cavity;
        final CavitySeal.WellShape well;
        /** The cavity seal plate, drawn from the barrel out to the footprint and over a one-block gap: x0, z0, x1, z1, y0, y1; or null. */
        final double[] plate;
        final AABB reach;
        final ConcurrentHashMap<Long, VoxelShape> cells = new ConcurrentHashMap<>();
        /** Drawn water surface in the open vessel (local y; NaN for none) and in the well (0 for none). */
        volatile double vesselSurface = Double.NaN, wellSurface;

        /** {@code shellOnly}: just the steel, for the clear-cell question at validation. */
        Body(Level level, BlockPos owner, VesselAppearance.Envelope e, boolean open, int internalsOut, boolean internalPumps, boolean shellOnly) {
            this.level = new WeakReference<>(level);
            this.owner = owner.immutable();
            min = e.min();
            max = e.max();
            w = e.width();
            d = e.depth();
            h = e.height();
            cx = min.getX() + w / 2.0;
            cz = min.getZ() + d / 2.0;
            this.open = open;
            this.internalsOut = internalsOut;
            jets = e.jets();
            p = VesselProfile.of(e, internalPumps);
            cavity = e.cavity();
            well = cavity == null ? null : cavity.well();
            if (cavity == null) {
                plate = null;
            } else {
                int mask = cavity.gapMask();
                plate = new double[]{-w / 2.0 - ((mask & 4) != 0 ? 1 : 0), -d / 2.0 - ((mask & 1) != 0 ? 1 : 0),
                        w / 2.0 + ((mask & 8) != 0 ? 1 : 0), d / 2.0 + ((mask & 2) != 0 ? 1 : 0),
                        cavity.plateTop() - (cavity.plateAtFlange() ? .12 : .15), cavity.plateTop()};
            }
            buildShell(closedShell, true);
            buildShell(shell, !open);
            if (!shellOnly) buildInternals(e, internalsOut);
            AABB box = new AABB(min.getX() - 1, min.getY(), min.getZ() - 1, max.getX() + 2, max.getY() + 1, max.getZ() + 2);
            if (well != null) box = box.minmax(new AABB(well.minX, well.firstRow, well.minZ, well.minX + well.sizeX, well.topRow() + 1, well.minZ + well.sizeZ));
            reach = box;
        }

        private void buildShell(List<Rev> out, boolean head) {
            double ro = .46, ri = .448, fl = p.flangeHeight;
            // bottom head: between the outer and the inner ellipsoid, below the knuckle
            out.add(new Rev(0, ro, p.y0o, p.knuckle, (a, b, y) -> {
                if (a >= ro) return false;
                y[0] = p.knuckle - p.hbO * Math.sqrt(1 - a * a / (ro * ro));
                y[1] = b < ri ? p.knuckle - p.hbI * Math.sqrt(1 - b * b / (ri * ri)) : p.knuckle;
                return true;
            }));
            double taper = p.flangeFace - fl * 1.45;
            out.add(Rev.ring(ri, ro, p.knuckle, taper));
            out.add(Rev.ring(ri, .485, taper, p.flangeFace));
            // support skirt and its base ring
            double attach = p.bottomOuterY(.80) + .05;
            out.add(Rev.ring(.375, .41, 0, .12));
            out.add(Rev.ring(.356, .3956, .12, attach));
            if (!head) return;
            out.add(Rev.ring(ri, .485, p.flangeFace, p.flangeFace + fl * 1.45));
            double rise = p.headRise;
            out.add(new Rev(0, ro, p.flangeFace, p.flangeFace + rise, (a, b, y) -> {
                if (a >= ro) return false;
                y[1] = p.flangeFace + rise * Math.sqrt(1 - a * a / (ro * ro));
                y[0] = b < ri ? p.flangeFace + .94 * rise * Math.sqrt(1 - b * b / (ri * ri)) : p.flangeFace;
                return true;
            }));
        }

        private void buildInternals(VesselAppearance.Envelope e, int internalsOut) {
            double k = p.upperShroud / .418, yTg = p.topGuide(), yShf = p.shroudFlange(), cs = p.coreShroud;
            if (!p.internalPumps) {
                internals.add(Rev.ring(.368, .43, 1.62, 1.72));                    // shroud support plate: the annulus floor
                internals.add(Rev.ring(.368, .375, 1.27, yTg));                    // core shroud
                internals.add(Rev.ring(.368, .418, yTg, yTg + .12));               // the step out to the upper shroud
                internals.add(Rev.ring(.411, .418, yTg + .12, yShf - .1));
            } else {
                internals.add(Rev.ring(cs - .007, cs, 1.7, yShf - .1));            // the straight ABWR shroud
            }
            internals.add(Rev.ring(k * .405, k * .425, yShf - .1, yShf));          // shroud flange
            // lower plenum (guide tubes and housings), core plate, fuel and blades, top guide: one stack inside the shroud
            double inner = cs - .007;
            internals.add(new Rev(0, inner, p.y0i, 1.9, (a, b, y) -> {
                y[0] = a < .448 ? p.knuckle - p.hbI * Math.sqrt(Math.max(0, 1 - a * a / (.448 * .448))) : p.knuckle;
                y[1] = 1.9;
                return y[0] < y[1];
            }));
            internals.add(Rev.ring(0, inner, 1.9, yTg));
            if ((internalsOut & VesselInternal.SEPARATOR.bit()) == 0) {
                double rise = p.shroudHeadRise(), base = yShf + .12, R = k * .418;
                internals.add(Rev.ring(k * .405, k * .425, yShf, base));
                internals.add(new Rev(0, R, base, base + rise, (a, b, y) -> {
                    if (a >= R) return false;
                    y[0] = base;
                    y[1] = base + rise * Math.sqrt(1 - a * a / (R * R));
                    return true;
                }));
                double yBody = p.up(VesselProfile.IN_SEP_BODY) - .25, yTop = p.up(VesselProfile.IN_SEP_TOP);
                var grid = p.separatorGrid();
                double pitch = grid.isEmpty() ? .5 : grid.getFirst()[2];
                double rSep = p.separatorRadius(pitch), rStd = .52 * rSep;
                for (double[] c : grid) {
                    double rr = Math.hypot(c[0] / (p.upperShroud * w), c[1] / (p.upperShroud * d));
                    double foot = base + rise * Math.sqrt(Math.max(0, 1 - rr * rr)) - .05;
                    boxes.add(new AABB(c[0] - rStd * .9, foot, c[1] - rStd * .9, c[0] + rStd * .9, yBody, c[1] + rStd * .9));
                    boxes.add(new AABB(c[0] - rSep * .92, yBody, c[1] - rSep * .92, c[0] + rSep * .92, yTop, c[1] + rSep * .92));
                }
            }
            if ((internalsOut & VesselInternal.DRYER.bit()) == 0) {
                double yRing = p.up(VesselProfile.IN_DRYER_RING), ySkirt = p.up(VesselProfile.IN_SKIRT_BOTTOM), yTop = p.up(VesselProfile.IN_DRYER_TOP);
                internals.add(Rev.ring(.42, .443, yRing - .14, yRing + .04));
                internals.add(Rev.ring(.424, .432, ySkirt - .02, yRing - .14));
                double z0 = yRing + .05, hb = yTop - yRing - .25;
                internals.add(Rev.ring(.424, .430, z0, z0 + hb + .1));
                // the six vane banks, the hoods over the inlet plenums and the floors of the outlet plenums (VesselInternalsModel.buildDryer)
                double rBank = .427, span = 2 * rBank, gap = span / (6 * 1.2 + 7), bank = 1.2 * gap, at = -span / 2;
                for (int i = 0; i < 13; i++) {
                    double wi = i % 2 == 1 ? bank : gap, zc = at + wi / 2;
                    at += wi;
                    double lim = Math.abs(zc) + wi / 2;
                    if (lim >= rBank) lim = Math.abs(zc);
                    double half = Math.sqrt(Math.max(0, rBank * rBank - lim * lim)) - .05 / w;
                    if (half * w <= .2) continue;
                    double x1 = half * w, c = zc * d, hz = wi * d / 2;
                    if (i % 2 == 1) {
                        boxes.add(new AABB(-x1, z0 - .08, c - hz, x1, z0 + hb + .03, c + hz));
                    } else if (i % 4 == 0) {
                        double peak = Math.min(.5, .35 * wi * d);
                        for (int s = 0; s < 3; s++) {
                            double f = 1 - (s + .5) / 3;
                            boxes.add(new AABB(-x1, z0 + hb, c - hz * f, x1, z0 + hb + peak * (s + 1) / 3, c + hz * f));
                        }
                    } else {
                        boxes.add(new AABB(-x1, z0, c - hz, x1, z0 + .04, c + hz));
                    }
                }
            }
            // jet pumps in the annulus: one upright box per pump, where its cells stand between the shroud and the wall
            for (var jet : e.jets()) {
                double x = 0, z = 0, lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
                var cells = jet.cells();
                for (var c : cells) {
                    x += c.getX() + .5 - cx;
                    z += c.getZ() + .5 - cz;
                    lo = Math.min(lo, c.getY() - min.getY());
                    hi = Math.max(hi, c.getY() + 1 - min.getY());
                }
                x /= cells.size();
                z /= cells.size();
                double rho = Math.hypot(x / w, z / d);
                if (rho < 1e-6) continue;
                double mid = (cs + .448) / 2 / rho, r = Math.min(.3, (.448 - cs) * Math.min(w, d) * .42);
                boxes.add(new AABB(x * mid - r, lo, z * mid - r, x * mid + r, hi, z * mid + r));
            }
        }

        /** Lowest and highest radius (fractions of the width) over a column or a box, in the vessel's own ellipse. */
        private double rhoMin(double x0, double z0, double x1, double z1) {
            double x = x0 > 0 ? x0 : x1 < 0 ? x1 : 0, z = z0 > 0 ? z0 : z1 < 0 ? z1 : 0;
            return Math.hypot(x / w, z / d);
        }

        private double rhoMax(double x0, double z0, double x1, double z1) {
            return Math.hypot(Math.max(Math.abs(x0), Math.abs(x1)) / w, Math.max(Math.abs(z0), Math.abs(z1)) / d);
        }

        /** Boxes (local coordinates) of the revolved parts that reach into the given local box, in columns of width {@code g}. */
        private void columns(List<Rev> parts, double x0, double y0, double z0, double x1, double y1, double z1, double g, List<AABB> out) {
            double lo = rhoMin(x0, z0, x1, z1), hi = rhoMax(x0, z0, x1, z1);
            double[] y = new double[2];
            for (Rev part : parts) {
                if (part.yMax <= y0 || part.yMin >= y1 || lo > part.rOut || hi < part.rIn) continue;
                int ix0 = (int) Math.floor(x0 / g + 1e-9), ix1 = (int) Math.ceil(x1 / g - 1e-9);
                int iz0 = (int) Math.floor(z0 / g + 1e-9), iz1 = (int) Math.ceil(z1 / g - 1e-9);
                for (int ix = ix0; ix < ix1; ix++)
                    for (int iz = iz0; iz < iz1; iz++) {
                        double ax = ix * g, az = iz * g;
                        double a = rhoMin(ax, az, ax + g, az + g), b = rhoMax(ax, az, ax + g, az + g);
                        if (a > part.rOut || b < part.rIn || !part.span.at(a, b, y)) continue;
                        if (y[1] <= y0 || y[0] >= y1 || y[1] - y[0] < 1e-6) continue;
                        out.add(new AABB(ax, y[0], az, ax + g, y[1], az + g));
                    }
            }
        }

        /** The seal plate's boxes in the given local box: every column outside the barrel, within the plate's rectangle. */
        private void plate(double x0, double y0, double z0, double x1, double y1, double z1, double g, List<AABB> out) {
            if (plate == null || plate[5] <= y0 || plate[4] >= y1) return;
            x0 = Math.max(x0, plate[0]);
            z0 = Math.max(z0, plate[1]);
            x1 = Math.min(x1, plate[2]);
            z1 = Math.min(z1, plate[3]);
            for (int ix = (int) Math.floor(x0 / g + 1e-9); ix < (int) Math.ceil(x1 / g - 1e-9); ix++)
                for (int iz = (int) Math.floor(z0 / g + 1e-9); iz < (int) Math.ceil(z1 / g - 1e-9); iz++) {
                    double ax = ix * g, az = iz * g;
                    if (rhoMax(ax, az, ax + g, az + g) > .46) out.add(new AABB(ax, plate[4], az, ax + g, plate[5], az + g));
                }
        }

        boolean shellCell(BlockPos pos) {
            return pos.getX() >= min.getX() && pos.getX() <= max.getX() && pos.getY() >= min.getY() && pos.getY() <= max.getY()
                    && pos.getZ() >= min.getZ() && pos.getZ() <= max.getZ()
                    && (pos.getX() == min.getX() || pos.getX() == max.getX() || pos.getY() == min.getY() || pos.getY() == max.getY()
                    || pos.getZ() == min.getZ() || pos.getZ() == max.getZ());
        }

        private VoxelShape shape(List<Rev> parts, BlockPos pos) {
            double x0 = pos.getX() - cx, y0 = pos.getY() - min.getY(), z0 = pos.getZ() - cz;
            var found = new ArrayList<AABB>();
            columns(parts, x0, y0, z0, x0 + 1, y0 + 1, z0 + 1, CELL, found);
            plate(x0, y0, z0, x0 + 1, y0 + 1, z0 + 1, CELL, found);
            VoxelShape shape = Shapes.empty();
            for (AABB a : found) {
                // cell-relative, on the game's 1/8 grid (rounded outward) so the union stays a small bit grid
                double b0 = Math.max(0, Math.floor((a.minY - y0) * 8 + 1e-6) / 8), b1 = Math.min(1, Math.ceil((a.maxY - y0) * 8 - 1e-6) / 8);
                if (b1 <= b0) continue;
                shape = Shapes.or(shape, Shapes.box(a.minX - x0, b0, a.minZ - z0, a.maxX - x0, b1, a.maxZ - z0));
            }
            return shape.optimize();
        }

        VoxelShape cell(BlockPos pos) {
            return cells.computeIfAbsent(pos.asLong(), key -> shape(shell, pos));
        }

        boolean clear(BlockPos pos) {
            if (!shellCell(pos)) return false;
            double x0 = pos.getX() - cx, y0 = pos.getY() - min.getY(), z0 = pos.getZ() - cz;
            var found = new ArrayList<AABB>();
            columns(closedShell, x0, y0, z0, x0 + 1, y0 + 1, z0 + 1, CELL, found);
            return found.isEmpty();
        }

        void collisions(AABB box, List<VoxelShape> out) {
            var found = new ArrayList<AABB>();
            double bx0 = box.minX - cx, bx1 = box.maxX - cx, by0 = box.minY - min.getY(), by1 = box.maxY - min.getY(), bz0 = box.minZ - cz, bz1 = box.maxZ - cz;
            // the seal plate wherever it is drawn (the gap outside the box is air too)
            plate(bx0, by0, bz0, bx1, by1, bz1, FINE, found);
            // the rest inside the construction box only: the shell cells are blocks and answer for themselves
            double x0 = Math.max(bx0, 1 - w / 2.0), x1 = Math.min(bx1, w / 2.0 - 1);
            double y0 = Math.max(by0, 1), y1 = Math.min(by1, h - 1);
            double z0 = Math.max(bz0, 1 - d / 2.0), z1 = Math.min(bz1, d / 2.0 - 1);
            if (x0 < x1 && y0 < y1 && z0 < z1) {
                columns(shell, x0, y0, z0, x1, y1, z1, FINE, found);
                columns(internals, x0, y0, z0, x1, y1, z1, FINE, found);
                for (AABB b : boxes)
                    if (b.minX < x1 && b.maxX > x0 && b.minY < y1 && b.maxY > y0 && b.minZ < z1 && b.maxZ > z0) found.add(b);
            }
            for (AABB a : found) out.add(Shapes.create(a.move(cx, min.getY(), cz)));
        }

        /** How much of the cell at {@code pos} is under water, 0..1 (0 for none). */
        double waterIn(BlockPos pos) {
            double y = pos.getY() - min.getY();
            double rho = Math.hypot((pos.getX() + .5 - cx) / w, (pos.getZ() + .5 - cz) / d);
            boolean inRows = y >= 0 && y < h;
            if (open && inRows && y + 1 > p.y0i && rho < (y + .5 < p.knuckle ? p.waterRadiusFraction(y + .5) / .442 * .448 : .448)) {
                // in the vessel: inside the inner wall, under the drawn surface; over the lip the well's surface carries on
                double surface = vesselSurface > 0 ? vesselSurface : 0;
                if (wellSurface > p.rim) surface = Math.max(surface, wellSurface);
                return Math.clamp(surface - y, 0, 1);
            }
            if (!open && inRows && rho < .46 * p.shellSection(y + .5)) return 0;   // inside the closed vessel
            if (wellSurface > 0 && well != null && well.cell(pos.getY(), pos.getX(), pos.getZ())) return Math.clamp(wellSurface - y, 0, 1);
            return 0;
        }
    }

    private static volatile Body[] BODIES = new Body[0];

    /**
     * A formed concrete suppression pool or tank: its metered water is drawn by its controller and, like the vessel's, is
     * water to the game without a water block. Outer shell corners, the inner wall of a ring pool (or null), the drawn surface.
     */
    private static final class Pool {
        final WeakReference<Level> level;
        final BlockPos owner, min, max, innerMin, innerMax;
        volatile double surface;

        Pool(Level level, BlockPos owner, BlockPos min, BlockPos max, BlockPos innerMin, BlockPos innerMax) {
            this.level = new WeakReference<>(level);
            this.owner = owner;
            this.min = min;
            this.max = max;
            this.innerMin = innerMin;
            this.innerMax = innerMax;
        }

        /** How much of the cell is under the pool's water, 0..1: inside the walls, over the floor, outside a ring's inner wall and pit. */
        double waterIn(int x, int y, int z) {
            if (x <= min.getX() || x >= max.getX() || z <= min.getZ() || z >= max.getZ() || y <= min.getY() || y >= max.getY()) return 0;
            if (innerMin != null && x >= innerMin.getX() && x <= innerMax.getX() && z >= innerMin.getZ() && z <= innerMax.getZ()) return 0;
            return Math.clamp(surface - y, 0, 1);
        }
    }

    private static volatile Pool[] POOLS = new Pool[0];
    /** One flag for every hook: no formed vessel and no formed pool anywhere. */
    private static volatile boolean NONE = true;

    private VesselSolid() {
    }

    /** No formed vessel anywhere: every hook returns at once. */
    public static boolean none() {
        return NONE;
    }

    /**
     * Registers, moves or (with null bounds) removes the water of the suppression pool whose controller is at {@code owner}.
     * {@code surface}: the world height the water is drawn to. Called from the controller's own tick: cheap when nothing changed.
     */
    public static void pool(Level level, BlockPos owner, BlockPos min, BlockPos max, BlockPos innerMin, BlockPos innerMax, double surface) {
        if (level == null) return;
        for (Pool p : POOLS) {
            if (p.owner.equals(owner) && p.level.get() == level) {
                if (min != null && p.min.equals(min) && p.max.equals(max) && java.util.Objects.equals(p.innerMin, innerMin)
                        && java.util.Objects.equals(p.innerMax, innerMax)) {
                    if (p.surface != surface) p.surface = surface;
                    return;
                }
                break;
            }
        }
        if (min == null && POOLS.length == 0) return;
        setPool(level, owner, min, max, innerMin, innerMax, surface);
    }

    private static synchronized void setPool(Level level, BlockPos owner, BlockPos min, BlockPos max, BlockPos innerMin, BlockPos innerMax, double surface) {
        var next = new ArrayList<Pool>();
        for (Pool p : POOLS) {
            Level l = p.level.get();
            if (l != null && !(l == level && p.owner.equals(owner))) next.add(p);
        }
        if (min != null) {
            Pool p = new Pool(level, owner.immutable(), min, max, innerMin, innerMax);
            p.surface = surface;
            next.add(p);
        }
        POOLS = next.toArray(Pool[]::new);
        NONE = BODIES.length == 0 && POOLS.length == 0;
    }

    /** Whether a formed pool's drawn water covers this cell, whatever block is in it. */
    public static boolean inPoolWater(Level level, BlockPos pos) {
        for (Pool p : POOLS)
            if (p.waterIn(pos.getX(), pos.getY(), pos.getZ()) > 0 && p.level.get() == level) return true;
        return false;
    }

    /**
     * Registers, replaces or (with a null envelope) removes the body of the reactor whose controller is at {@code owner}.
     * {@code open}: the head is off or blown. {@code internalsOut}: {@link VesselInternal#bit()} of each assembly lifted out.
     */
    public static synchronized void update(Level level, BlockPos owner, VesselAppearance.Envelope e, boolean open, int internalsOut, boolean internalPumps) {
        if (level == null) return;
        Body old = null;
        var next = new ArrayList<Body>();
        for (Body b : BODIES) {
            Level l = b.level.get();
            if (l == null) continue;
            if (l == level && b.owner.equals(owner)) old = b;
            else next.add(b);
        }
        if (e != null) {
            if (old != null && old.open == open && old.min.equals(e.min()) && old.max.equals(e.max()) && old.p.internalPumps == internalPumps
                    && old.internalsOut == internalsOut && sameSeal(old.cavity, e.cavity())
                    && old.jets.equals(e.jets())) {
                return;
            }
            Body body = new Body(level, owner, e, open, internalsOut, internalPumps, false);
            if (old != null) {
                body.vesselSurface = old.vesselSurface;
                body.wellSurface = old.wellSurface;
            }
            next.add(body);
        } else if (old == null && next.size() == BODIES.length) {
            return;
        }
        BODIES = next.toArray(Body[]::new);
        NONE = BODIES.length == 0 && POOLS.length == 0;
    }

    private static boolean sameSeal(CavitySeal.Visual a, CavitySeal.Visual b) {
        return a == b || a != null && a.equals(b);
    }

    /** The drawn water: the surface in the open vessel (local y, NaN for none) and in the well (local y, 0 for none). */
    public static void water(Level level, BlockPos owner, double vesselSurface, double wellSurface) {
        for (Body b : BODIES)
            if (b.owner.equals(owner) && b.level.get() == level) {
                b.vesselSurface = vesselSurface;
                b.wellSurface = wellSurface;
                return;
            }
    }

    private static Body owning(BlockGetter world, BlockPos pos) {
        Body[] bodies = BODIES;
        if (bodies.length == 0 || !(world instanceof Level level)) return null;
        for (Body b : bodies)
            if (b.shellCell(pos) && b.level.get() == level) return level.isLoaded(b.owner) ? b : null;
        return null;
    }

    /** The shape of a vessel block in a formed reactor's shell, or null when the block belongs to none (a full cube then). */
    public static VoxelShape cellShape(BlockGetter world, BlockPos pos) {
        Body b = owning(world, pos);
        return b == null ? null : b.cell(pos);
    }

    /**
     * Whether this shell cell of a formed reactor is one the closed vessel never touches (so the reactor does without it) and
     * nothing is drawn through it now (the seal plate may cross it): empty, and free for a block.
     */
    public static boolean clear(BlockGetter world, BlockPos pos) {
        Body b = owning(world, pos);
        return b != null && b.clear(pos) && b.cell(pos).isEmpty();
    }

    /** The same question from the envelope alone, for validation: is this shell cell of a vessel with these bounds clear? */
    public static boolean clear(BlockPos min, BlockPos max, BlockPos pos) {
        return clearCells(min, max).test(pos);
    }

    /** A reusable form of {@link #clear(BlockPos, BlockPos, BlockPos)} for a sweep over one shell. */
    public static java.util.function.Predicate<BlockPos> clearCells(BlockPos min, BlockPos max) {
        Body b = new Body(null, BlockPos.ZERO, new VesselAppearance.Envelope(min, max, List.of()), false, 0, false, true);
        return b::clear;
    }

    /** {@code base} plus the boxes of every formed vessel's wall and internals that reach into {@code box} (world coordinates). */
    public static List<VoxelShape> withCollisions(Level level, AABB box, List<VoxelShape> base) {
        Body[] bodies = BODIES;
        List<VoxelShape> out = null;
        for (Body b : bodies) {
            if (!b.reach.intersects(box) || b.level.get() != level) continue;
            if (out == null) out = new ArrayList<>(base);
            b.collisions(box, out);
        }
        return out == null ? base : out;
    }

    /** The water a formed, open and flooded vessel (or its well) puts in this cell, or null. */
    public static FluidState fluidAt(Level level, BlockPos pos) {
        Body[] bodies = BODIES;
        for (Body b : bodies) {
            if (!b.reach.contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) || b.level.get() != level) continue;
            double f = b.waterIn(pos);
            if (f <= 0) continue;
            int amount = (int) Math.round(f * 9);
            if (amount < 1 || !passable(level, pos)) continue;
            return amount >= 8 ? Fluids.WATER.getSource(false) : Fluids.WATER.getFlowing(amount, false);
        }
        // a suppression pool's metered water: its air cells only (hardware and the player's own water answer for themselves)
        for (Pool p : POOLS) {
            double f = p.waterIn(pos.getX(), pos.getY(), pos.getZ());
            if (f <= 0 || p.level.get() != level) continue;
            int amount = (int) Math.round(f * 9);
            if (amount < 1 || !level.getBlockState(pos).isAir()) continue;
            return amount >= 8 ? Fluids.WATER.getSource(false) : Fluids.WATER.getFlowing(amount, false);
        }
        return null;
    }

    /**
     * Air and the vessel's own construction cells are wet. A cell with any other block in it answers for itself, so breaking
     * a block under water leaves air there (the game puts a real water block where the fluid state of a broken block's cell
     * says water; {@link ReactorVesselBlock} declines that for itself, and a hidden sparger or jet pump cannot be broken).
     */
    private static boolean passable(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.isAir()) return true;
        var block = state.getBlock();
        if (block instanceof ReactorVesselBlock) return true;
        return (block instanceof CoreSpraySpargerBlock || block instanceof dev.bwr.mod.flow.JetPumpBlock) && state.getShape(level, pos).isEmpty();
    }

    /** Whether the cell lies under a vessel's or a well's water, whatever block is in it. */
    public static boolean flooded(Level level, BlockPos pos) {
        for (Body b : BODIES)
            if (b.level.get() == level && b.reach.contains(pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5) && b.waterIn(pos) > 0) return true;
        return inPoolWater(level, pos);
    }

    /** Whether the cell answers "water" to the level (air or a hidden vessel cell under the drawn surface). */
    public static boolean wet(Level level, BlockPos pos) {
        return !none() && fluidAt(level, pos) != null;
    }

    /** Whether the entity is within a formed vessel's box or well, where the server must not take standing or swimming for flying. */
    public static boolean around(Entity entity) {
        if (NONE) return false;
        AABB box = entity.getBoundingBox().inflate(.0625).expandTowards(0, -.55, 0);
        for (Body b : BODIES)
            if (b.reach.intersects(box) && b.level.get() == entity.level()) return true;
        for (Pool p : POOLS)
            if (box.intersects(p.min.getX(), p.min.getY(), p.min.getZ(), p.max.getX() + 1, p.max.getY() + 1, p.max.getZ() + 1)
                    && p.level.get() == entity.level()) return true;
        return false;
    }
}
