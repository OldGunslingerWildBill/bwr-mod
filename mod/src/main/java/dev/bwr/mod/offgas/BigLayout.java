package dev.bwr.mod.offgas;

import com.google.gson.JsonParser;
import dev.bwr.mod.eccs.TurbineAssemblyBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The sparse cell layout of a Blender-authored machine (data/bwr/offgas/NAME.json, written by tools-export-vacuum.py): the cells it occupies with the
 * collision box inside each, and the port cells. Authored facing north; {@link #world} turns it for the other facings. Cell {@code ordinal}s
 * are the values of the block's {@code cell} property.
 */
public final class BigLayout {
    public record Cell(int ordinal, BlockPos local, VoxelShape[] shapes) {
        public VoxelShape shape(Direction facing) { return shapes[facing.get2DDataValue()]; }
    }

    /**
     * A flange: its role name, the cell it is in, the face of that cell (as authored, facing north) and the pipe it takes
     * ({@code water}, {@code steam}, {@code air} or {@code item}; empty for the older layouts, whose blocks know their own roles).
     */
    public record Port(String role, int ordinal, Direction face, String pipe) {}

    private static final Map<String, BigLayout> CACHE = new HashMap<>();
    public static final BigLayout SJAE = of("sjae"), CAR = of("car_pump"), BED = of("off_gas_bed"), STATION = of("fission_gas_station"),
            RWCU_PUMP = of("rwcu_pump"), LP_HEATER = of("lp_feedwater_heater"), HP_HEATER = of("hp_feedwater_heater"),
            MSR = of("moisture_separator_reheater");

    public final BlockPos size, controller;
    public final List<Cell> cells = new ArrayList<>();
    public final List<Port> ports = new ArrayList<>();
    private final Map<BlockPos, Cell> byLocal = new HashMap<>();

    public static synchronized BigLayout of(String name) {
        return CACHE.computeIfAbsent(name, BigLayout::new);
    }

    private BigLayout(String name) {
        try (var in = BigLayout.class.getResourceAsStream("/data/bwr/offgas/" + name + ".json")) {
            if (in == null) throw new IllegalStateException("Missing machine layout " + name);
            var json = JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            size = pos(json.getAsJsonArray("size"));
            controller = pos(json.getAsJsonArray("controller"));
            Map<BlockPos, Integer> ordinalOf = new HashMap<>();
            for (var e : json.getAsJsonArray("cells")) {
                var c = e.getAsJsonObject();
                var a = c.getAsJsonArray("bounds");
                double x = a.get(0).getAsDouble(), y = a.get(1).getAsDouble(), z = a.get(2).getAsDouble();
                double X = a.get(3).getAsDouble(), Y = a.get(4).getAsDouble(), Z = a.get(5).getAsDouble();
                var shapes = new VoxelShape[4];
                shapes[Direction.NORTH.get2DDataValue()] = Shapes.box(x, y, z, X, Y, Z);
                shapes[Direction.EAST.get2DDataValue()] = Shapes.box(1 - Z, y, x, 1 - z, Y, X);
                shapes[Direction.SOUTH.get2DDataValue()] = Shapes.box(1 - X, y, 1 - Z, 1 - x, Y, 1 - z);
                shapes[Direction.WEST.get2DDataValue()] = Shapes.box(z, y, 1 - X, Z, Y, 1 - x);
                var cell = new Cell(c.get("ordinal").getAsInt(), pos(c.getAsJsonArray("cell")), shapes);
                cells.add(cell);
                byLocal.put(cell.local(), cell);
            }
            for (var e : json.getAsJsonArray("ports")) {
                var p = e.getAsJsonObject();
                var cell = byLocal.get(pos(p.getAsJsonArray("cell")));
                ports.add(new Port(p.get("role").getAsString(), cell.ordinal(), Direction.byName(p.get("face").getAsString()),
                        p.has("pipe") ? p.get("pipe").getAsString() : ""));
            }
        } catch (java.io.IOException e) {
            throw new IllegalStateException("Cannot load machine layout " + name, e);
        }
    }

    private static BlockPos pos(com.google.gson.JsonArray a) { return new BlockPos(a.get(0).getAsInt(), a.get(1).getAsInt(), a.get(2).getAsInt()); }

    public int count() { return cells.size(); }
    public Cell cell(int ordinal) { return cells.get(Math.clamp(ordinal, 0, cells.size() - 1)); }
    public int controllerOrdinal() { return byLocal.get(controller).ordinal(); }

    /** World position of a cell for a controller at {@code root} facing {@code facing}. */
    public BlockPos world(BlockPos root, Direction facing, Cell c) {
        return root.offset(TurbineAssemblyBlock.turn(c.local().subtract(controller), facing));
    }

    /** The controller position, given the position of one cell. */
    public BlockPos rootOf(BlockPos cellPos, Direction facing, Cell c) {
        return cellPos.subtract(TurbineAssemblyBlock.turn(c.local().subtract(controller), facing));
    }

    public Port portAt(int ordinal) {
        for (Port p : ports) if (p.ordinal() == ordinal) return p;
        return null;
    }

    public Port port(String role) {
        for (Port p : ports) if (p.role().equals(role)) return p;
        return null;
    }

    public BlockPos portPos(BlockPos root, Direction facing, Port p) { return world(root, facing, cell(p.ordinal())); }
    public Direction portFace(Port p, Direction facing) { return TurbineAssemblyBlock.turn(p.face(), facing); }

    public AABB bounds(BlockPos root, Direction facing) {
        var a = root.offset(TurbineAssemblyBlock.turn(controller.multiply(-1), facing));
        var b = root.offset(TurbineAssemblyBlock.turn(size.offset(-1, -1, -1).subtract(controller), facing));
        return new AABB(Math.min(a.getX(), b.getX()), Math.min(a.getY(), b.getY()), Math.min(a.getZ(), b.getZ()),
                Math.max(a.getX(), b.getX()) + 1, Math.max(a.getY(), b.getY()) + 1, Math.max(a.getZ(), b.getZ()) + 1);
    }
}
