package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import com.mojang.logging.LogUtils;
import dev.bwr.mod.panel.DeskCornerBlock;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelGeometry;
import dev.bwr.mod.panel.PanelType;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.EditorView;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.AnnunciatorType;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;

/**
 * The zoomed view of an annunciator panel ({@link EditorView}, opened by a plain click with the Panel Wrench) on EVERY panel type in EVERY
 * facing: the gesture answers "open the editor" on a box and on a bare spot, the camera frames the board at a large and a small screen, stands
 * in front of the face looking straight at it, every tile of every box has an on-screen rectangle that is upright and square to the screen
 * (rows share top and bottom, columns share left and right, tile numbers grow to the right and down) inside the free part of the screen, and
 * a pick at the middle and at four inner points of each rectangle returns that tile. Each panel type is one test (all its facings and
 * variants in it); a test reports every failing combination in one message and prints one {@code EDITOR-ALL} line per combination.
 *
 * <p>The geometry is pure (no client types), so it runs here on the server. World fixtures at 168_000 / 146_000.
 */
@GameTestHolder("bwreditor")
@PrefixGameTestTemplate(false)
public final class EditorViewAllPanelsTests {
    private EditorViewAllPanelsTests() {
    }

    private static final int ORIGIN_X = 168_000;
    private static final int ORIGIN_Z = 146_000;
    private static final int FLOOR_Y = 100;
    static final Direction[] FACINGS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    /** Screen sizes the view is framed at: GUI pixels, as the editor screen computes its own column width. */
    private static final int[][] SCREENS = {{960, 540}, {427, 240}};

    private static int leftOf(int width) {
        return Math.min(190, Math.max(150, width * 40 / 100)) + 6;
    }

    /** One way of putting a panel type in the world. */
    record Variant(String name, Function<Ctx, List<BlockPos>> build) {
    }

    static final class Ctx {
        final ServerLevel level;
        final BlockPos floor;
        final Direction facing;
        final net.minecraft.server.level.ServerPlayer player;
        /** 1 for one block, 3 for three side by side (rows: 2 where the type stacks). */
        final int columns;

        Ctx(ServerLevel level, BlockPos floor, Direction facing, net.minecraft.server.level.ServerPlayer player, int columns) {
            this.level = level;
            this.floor = floor;
            this.facing = facing;
            this.player = player;
            this.columns = columns;
        }

        BlockPos origin() {
            return floor.above(3);
        }
    }

    // ---- ways of building each type

    private static Variant plain(Block block, PanelType type) {
        return new Variant("block", c -> {
            List<BlockPos> made = new ArrayList<>();
            BlockPos row0 = c.origin();
            for (int r = 0; r < (c.columns > 1 && type.hasRows() ? 2 : 1); r++) {
                BlockPos at = row0;
                for (int col = 0; col < c.columns; col++) {
                    c.level.setBlock(at, block.defaultBlockState().setValue(PanelBlock.FACING, c.facing), 3);
                    made.add(at);
                    at = PanelType.nextColumn(at, c.facing);
                }
                row0 = type.nextRow(row0, c.facing) == null ? row0 : type.nextRow(row0, c.facing);
            }
            return made;
        });
    }

    private static boolean useOn(net.minecraft.server.level.ServerPlayer player, ItemStack stack, BlockPos at, Direction facing, boolean sneak) {
        player.setPos(Vec3.atBottomCenterOf(at.relative(facing, 4)));
        player.setYRot(facing.getOpposite().toYRot());
        player.setXRot(0);
        player.setShiftKeyDown(sneak);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos floor = at.below();
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(floor).add(0, 0.5, 0), Direction.UP, floor, false);
        boolean ok = stack.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND, hit)).consumesAction();
        player.setShiftKeyDown(false);
        return ok;
    }

    private static Variant byItem(String name, Item item, boolean sneak) {
        return new Variant(name, c -> {
            List<BlockPos> made = new ArrayList<>();
            BlockPos at = c.floor.above();
            for (int col = 0; col < c.columns; col++) {
                if (!useOn(c.player, new ItemStack(item), at, c.facing, sneak)) {
                    throw new IllegalStateException(name + ": the item did not place at " + at + " facing " + c.facing);
                }
                made.add(at);
                at = PanelType.nextColumn(at, c.facing);
            }
            return made;
        });
    }

    private static Item cornerItem(boolean inside) {
        return BwrBlocks.BLOCKS.getEntries().stream().map(e -> e.get())
                .filter(b -> b instanceof DeskCornerBlock d && d.inside() == inside && d.length() == 1).findFirst().orElseThrow().asItem();
    }

    private static Item run(String name) {
        return BwrBlocks.ANGLED_RUNS.get(name).get().asItem();
    }

    static List<Variant> variants(PanelType type) {
        return switch (type) {
            case VERTICAL -> List.of(plain(BwrBlocks.CONTROL_PANEL_VERTICAL.get(), type));
            case BENCHBOARD -> List.of(plain(BwrBlocks.CONTROL_PANEL_BENCHBOARD.get(), type));
            case CONSOLE -> List.of(plain(BwrBlocks.CONTROL_PANEL_CONSOLE.get(), type));
            case BACK_PANEL -> List.of(plain(BwrBlocks.CONTROL_PANEL_BACK.get(), type));
            case DESK -> List.of(plain(BwrBlocks.CONTROL_PANEL_DESK.get(), type));
            case HEADER_TILT -> List.of(plain(BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get(), type));
            case CHAMFER_VERTICAL -> List.of(plain(BwrBlocks.CONTROL_PANEL_CORNER_VERTICAL_CHAMFER.get(), type));
            case CHAMFER_BENCH -> List.of(plain(BwrBlocks.CONTROL_PANEL_CORNER_BENCH_CHAMFER.get(), type));
            case DUPLEX_BOARD, DUPLEX_BENCH, DUPLEX_HEADER -> List.of(byItem("column", BwrItems.CONTROL_PANEL_DUPLEX.get(), false));
            case DESK_CORNER_INSIDE -> List.of(byItem("inside-1", cornerItem(true), false));
            case DESK_CORNER_OUTSIDE -> List.of(byItem("outside-1", cornerItem(false), false));
            case DESK_RUN -> List.of(
                    byItem("desk-inside", run("control_panel_desk_run_inside_unit"), false),
                    byItem("desk-inside-mirror", run("control_panel_desk_run_inside_unit"), true),
                    byItem("desk-outside", run("control_panel_desk_run_outside_unit"), false),
                    byItem("desk-outside-mirror", run("control_panel_desk_run_outside_unit"), true));
            case RUN_BENCH, RUN_VERTICAL, RUN_HEADER -> List.of(
                    byItem("tall-inside", run("control_panel_tall_run_inside_unit"), false),
                    byItem("tall-inside-mirror", run("control_panel_tall_run_inside_unit"), true),
                    byItem("tall-outside", run("control_panel_tall_run_outside_unit"), false),
                    byItem("tall-outside-mirror", run("control_panel_tall_run_outside_unit"), true));
        };
    }

    // ---- the fixture

    static void clear(ServerLevel level, BlockPos floor) {
        for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-9, 0, -9), floor.offset(9, 9, 9))) {
            var want = pos.getY() == floor.getY() ? Blocks.STONE.defaultBlockState() : Blocks.AIR.defaultBlockState();
            if (level.getBlockState(pos) != want) {
                level.setBlock(pos, want, 2);
            }
        }
        level.getEntitiesOfClass(ItemEntity.class, new AABB(floor).inflate(12)).forEach(ItemEntity::discard);
    }

    static List<PanelBlockEntity> found(ServerLevel level, BlockPos floor, PanelType type) {
        List<PanelBlockEntity> list = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(floor.offset(-9, 1, -9), floor.offset(9, 9, 9))) {
            if (level.getBlockEntity(pos) instanceof PanelBlockEntity be && be.panelType() == type) {
                list.add(be);
            }
        }
        return list;
    }

    private static void fixture(GameTestHelper h, int slot, java.util.function.Consumer<BlockPos> withFloor) {
        ServerLevel level = h.getLevel();
        BlockPos floor = new BlockPos(ORIGIN_X + slot * 40, FLOOR_Y, ORIGIN_Z);
        AABB bounds = new AABB(floor.getX() - 12, FLOOR_Y, floor.getZ() - 12, floor.getX() + 12, FLOOR_Y + 12, floor.getZ() + 12);
        EntityLookupProbe.runWhenLive(h, bounds, () -> {
            clear(level, floor);
            try {
                withFloor.accept(floor);
            } finally {
                clear(level, floor);
            }
            h.succeed();
        });
    }

    // ---- boxes

    /** Puts a box on the board: the first size (in the given order) and spot where it fits. Null when none does. */
    static PanelComponent putBox(ServerLevel level, List<PanelBlockEntity> blocks, boolean large) {
        List<Footprint> sizes = new ArrayList<>(AnnunciatorType.GRID_FOOTPRINTS);
        sizes.sort((a, b) -> large ? b.w() * b.h() - a.w() * a.h() : a.w() * a.h() - b.w() * b.h());
        for (Footprint size : sizes) {
            for (PanelBlockEntity be : blocks) {
                for (int cy = 0; cy < PanelGeometry.GRID; cy++) {
                    for (int cx = 0; cx < PanelGeometry.GRID; cx++) {
                        PanelComponent box = PanelOps.placeDirect(level, be.getBlockPos(), cx, cy, ComponentTypes.ANNUNCIATOR_GRID, size);
                        if (box != null) {
                            AnnunciatorData data = (AnnunciatorData) box.data();
                            for (int i : new int[] {0, 1, data.cols(), data.tileCount() - 1}) {
                                if (i >= 0 && i < data.tileCount()) {
                                    data.tile(i).line1 = "T" + i;
                                    data.tile(i).line2 = "TEST";
                                }
                            }
                            box.touch();
                            be.syncFull();
                            return box;
                        }
                    }
                }
            }
        }
        return null;
    }

    /** The old single window (still placeable from a saved part): the largest size that fits, one tile. Null when none does. */
    static PanelComponent putWindow(ServerLevel level, List<PanelBlockEntity> blocks) {
        List<Footprint> sizes = new ArrayList<>(ComponentTypes.ANNUNCIATOR.footprints());
        sizes.sort((x, y) -> y.w() * y.h() - x.w() * x.h());
        for (Footprint size : sizes) {
            for (PanelBlockEntity be : blocks) {
                for (int cy = 0; cy < PanelGeometry.GRID; cy++) {
                    for (int cx = 0; cx < PanelGeometry.GRID; cx++) {
                        PanelComponent window = PanelOps.placeDirect(level, be.getBlockPos(), cx, cy, ComponentTypes.ANNUNCIATOR, size);
                        if (window != null) {
                            ((AnnunciatorData) window.data()).line1 = "WINDOW";
                            window.touch();
                            be.syncFull();
                            return window;
                        }
                    }
                }
            }
        }
        return null;
    }

    private static PanelBlockEntity ownerOf(List<PanelBlockEntity> blocks, PanelComponent box) {
        for (PanelBlockEntity be : blocks) {
            if (be.component(box.id()) == box) {
                return be;
            }
        }
        return blocks.get(0);
    }

    // ---- the checks

    private static final class Report {
        /** The first few failures of each combination (type/variant/facing/board/scenario), in order. */
        final List<String> failures = new ArrayList<>();
        /** How many failures each combination had, all of them counted. */
        final java.util.Map<String, Integer> perCombination = new java.util.TreeMap<>();
        int total;
        int combos;
        int checks;

        void fail(String what) {
            total++;
            String key = what.split(" ", 2)[0].replace(":", "");
            int n = perCombination.merge(key, 1, Integer::sum);
            if (n <= 8) {
                failures.add(what);
            }
        }

        int count(String tag) {
            return perCombination.getOrDefault(tag, 0);
        }
    }

    private static String where(PanelType type, String variant, Direction facing, String board, String scenario) {
        return type + "/" + variant + "/" + facing + "/" + board + "/" + scenario;
    }

    private static void checkBoard(ServerLevel level, FakePlayer player, PanelType type, String tag, List<PanelBlockEntity> board,
                                   List<PanelComponent> boxes, Report report) {
        for (PanelComponent box : boxes) {
            PanelBlockEntity owner = ownerOf(board, box);
            AnnunciatorData data = (AnnunciatorData) box.data();
            String what = tag + " box " + data.cols() + "x" + data.rows();
            // the gesture: a plain click on the box and on a bare spot opens the editor for a survival player with the Panel Wrench
            player.setGameMode(GameType.SURVIVAL);
            player.setShiftKeyDown(false);
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            report.checks++;
            var claim = owner.claimAt(box.x() + 1, box.y() + 1);
            if (claim == null || claim.id() != box.id()) {
                report.fail(what + ": the cell inside the box is claimed by " + claim);
            } else {
                var gesture = PanelEditorOps.gesture(level, player, owner, claim);
                if (gesture != PanelEditorOps.Gesture.OPEN) {
                    report.fail(what + ": a click on the box with the Panel Wrench answers " + gesture);
                }
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.NETWORKING_WRENCH.get()));
            if (claim != null && PanelEditorOps.gesture(level, player, owner, claim) != PanelEditorOps.Gesture.OPEN) {
                report.fail(what + ": the Networking Wrench with no machine selected does not open the editor on the box");
            }
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            boolean bareSeen = false;
            outer:
            for (PanelBlockEntity be : board) {
                int rows = PanelGeometry.rows(be.panelType());
                for (int cy = 0; cy < rows; cy++) {
                    for (int cx = 0; cx < PanelGeometry.GRID; cx++) {
                        if (PanelGeometry.cellUsable(be.panelType(), cx, cy) && be.claimAt(cx, cy) == null) {
                            bareSeen = true;
                            report.checks++;
                            var gesture = PanelEditorOps.gesture(level, player, be, null);
                            if (gesture != PanelEditorOps.Gesture.OPEN) {
                                report.fail(what + ": a click on a bare spot (" + cx + "," + cy + " of " + be.getBlockPos().toShortString()
                                        + ") answers " + gesture);
                            }
                            break outer;
                        }
                    }
                }
            }
            if (!bareSeen) {
                LogUtils.getLogger().info("EDITOR-ALL note {}: the box leaves no bare spot to click", what);
            }
        }
        // the camera, from every block of the board, at two screen sizes
        for (PanelBlockEntity from : board) {
            for (int[] screen : SCREENS) {
                int width = screen[0], height = screen[1], left = leftOf(width);
                String at = tag + " from " + from.getBlockPos().toShortString() + " screen " + width + "x" + height;
                report.checks++;
                EditorView view = EditorView.frame(level, from.getBlockPos(), width, height, left);
                if (view == null) {
                    report.fail(at + ": frame is null");
                    continue;
                }
                for (PanelComponent box : boxes) {
                    PanelBlockEntity owner = ownerOf(board, box);
                    checkBox(level, type, at, view, owner, box, left, report);
                }
            }
        }
    }

    private static void checkBox(ServerLevel level, PanelType type, String at, EditorView view, PanelBlockEntity owner, PanelComponent box,
                                 int left, Report report) {
        AnnunciatorData data = (AnnunciatorData) box.data();
        String what = at + " box " + data.cols() + "x" + data.rows() + " at " + owner.getBlockPos().toShortString() + " cell " + box.x() + "," + box.y();
        EditorView.Window window = view.window(owner.getBlockPos(), box.id());
        if (window == null) {
            report.fail(what + ": the view does not hold the box (" + view.windows.size() + " windows)");
            return;
        }
        // the camera: in front of the face (the side the windows face), looking straight at it, in free air
        PanelGeometry.Frame face = PanelGeometry.frame(owner);
        double cu = box.x() + box.w() / 2.0, cv = box.y() + box.h() / 2.0;
        Vec3 centre = new Vec3(owner.getBlockPos().getX() + face.x(cu, cv, 0), owner.getBlockPos().getY() + face.y(cu, cv, 0),
                owner.getBlockPos().getZ() + face.z(cu, cv, 0));
        Vec3 normal = new Vec3(face.nx, face.ny, face.nz);
        double side = view.camera.subtract(centre).dot(normal);
        report.checks++;
        if (side < 0.5) {
            report.fail(what + ": the camera is " + String.format("%.2f", side) + " blocks in front of the face (behind or inside it)");
        }
        if (view.forward.dot(normal) > -0.999) {
            report.fail(what + ": the camera does not look straight at the face (forward . normal = " + String.format("%.4f", view.forward.dot(normal)) + ")");
        }
        BlockPos camBlock = BlockPos.containing(view.camera);
        if (!level.getBlockState(camBlock).getCollisionShape(level, camBlock).isEmpty()) {
            report.fail(what + ": the camera is inside the block " + level.getBlockState(camBlock) + " at " + camBlock.toShortString());
        }
        // the screen's right and up are the face's right and up: not rolled, not mirrored
        Vec3 faceRight = new Vec3(face.rightX, face.rightY, face.rightZ);
        Vec3 faceDown = new Vec3(face.downX, face.downY, face.downZ);
        if (view.right.dot(faceRight) < 0.999 || view.up.dot(faceDown) > -0.999) {
            report.fail(what + ": the view is rolled: screen right . face right = " + String.format("%.3f", view.right.dot(faceRight))
                    + ", screen up . face down = " + String.format("%.3f", view.up.dot(faceDown)) + " (yaw " + view.yaw + ", pitch " + view.pitch + ")");
        }
        int cols = data.cols(), rows = data.rows(), tiles = data.tileCount();
        double[][] rect = new double[tiles][];
        for (int t = 0; t < tiles; t++) {
            report.checks++;
            double[] r = view.tileRect(window, t, 0);
            String tileAt = what + " tile " + t + " (row " + t / cols + ", col " + t % cols + ")";
            if (r == null) {
                report.fail(tileAt + ": no screen rectangle");
                continue;
            }
            rect[t] = r;
            if (!(r[2] - r[0] > 0.01 && r[3] - r[1] > 0.01)) {
                report.fail(tileAt + ": the rectangle has no area " + fmt(r));
            }
            if (r[0] < left - 0.01 || r[2] > view.width + 0.01 || r[1] < -0.01 || r[3] > view.height + 0.01) {
                report.fail(tileAt + ": the rectangle " + fmt(r) + " is off the free part of the screen (left " + left + ", " + view.width + "x" + view.height + ")");
            }
            // the tile is drawn with the proportions of a real window (3 x 2 cells, 1.5 : 1) on every slope: the box model is fitted to the
            // real lengths of the face (ProportionedComponentModel), so the outline must have that shape on the screen too
            if (data.isGrid() && r[2] - r[0] > 0.01 && r[3] - r[1] > 0.01) {
                double aspect = (r[2] - r[0]) / (r[3] - r[1]);
                if (aspect < 1.4 || aspect > 1.65) {
                    report.fail(tileAt + ": the rectangle " + fmt(r) + " is " + String.format("%.2f", aspect) + " : 1 on the screen, a drawn tile is 1.5 : 1");
                }
            }
            double[][] points = {{0.5, 0.5}, {0.25, 0.25}, {0.75, 0.25}, {0.25, 0.75}, {0.75, 0.75}};
            for (double[] p : points) {
                double x = r[0] + (r[2] - r[0]) * p[0], y = r[1] + (r[3] - r[1]) * p[1];
                EditorView.Pick pick = view.pickTile(x, y);
                if (pick == null || pick.tile() != t || pick.window().id() != box.id() || !pick.window().ownerPos().equals(owner.getBlockPos())) {
                    report.fail(tileAt + ": a pick at " + p[0] + "," + p[1] + " of its rectangle " + fmt(r) + " finds "
                            + (pick == null ? "nothing" : "tile " + pick.tile() + " of box " + pick.window().id() + " at " + pick.window().ownerPos().toShortString()));
                    break;
                }
            }
        }
        for (int t = 0; t < tiles; t++) {
            if (rect[t] == null) {
                continue;
            }
            int row = t / cols, col = t % cols;
            double[] first = rect[row * cols];
            if (first != null && (Math.abs(rect[t][1] - first[1]) > 1.0 || Math.abs(rect[t][3] - first[3]) > 1.0)) {
                report.fail(what + ": tile " + t + " does not share top and bottom with its row (" + fmt(rect[t]) + " vs " + fmt(first) + "): skewed or rolled");
            }
            double[] top = rect[col];
            if (top != null && (Math.abs(rect[t][0] - top[0]) > 1.0 || Math.abs(rect[t][2] - top[2]) > 1.0)) {
                report.fail(what + ": tile " + t + " does not share left and right with its column (" + fmt(rect[t]) + " vs " + fmt(top) + "): skewed or rolled");
            }
            if (col + 1 < cols && rect[t + 1] != null && !(rect[t + 1][0] > rect[t][0] + 0.01)) {
                report.fail(what + ": tile " + (t + 1) + " is not to the right of tile " + t + ": the view is mirrored or turned");
            }
            if (row + 1 < rows && rect[t + cols] != null && !(rect[t + cols][1] > rect[t][1] + 0.01)) {
                report.fail(what + ": tile " + (t + cols) + " is not below tile " + t + ": the view is upside down or turned");
            }
        }
    }

    private static String fmt(double[] r) {
        return String.format("[%.1f,%.1f,%.1f,%.1f]", r[0], r[1], r[2], r[3]);
    }

    // ---- one type

    private static void runType(GameTestHelper h, int slot, PanelType type) {
        fixture(h, slot, floor -> {
            ServerLevel level = h.getLevel();
            FakePlayer player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes(("editor-all-" + type).getBytes(StandardCharsets.UTF_8)), "ea-" + slot));
            Report report = new Report();
            List<String> noBox = new ArrayList<>();
            for (Variant variant : variants(type)) {
                for (Direction facing : FACINGS) {
                    // single: the unit by itself; joined: three side by side (two rows where the type stacks) when the type joins sideways
                    for (int columns : type.hasColumns() ? new int[] {1, 3} : new int[] {1}) {
                        String board = columns == 1 ? "single" : "joined";
                        for (String scenario : new String[] {"large", "small", "mixed"}) {
                            if (scenario.equals("mixed") && columns == 1) {
                                continue;
                            }
                            String base = where(type, variant.name(), facing, board, scenario);
                            clear(level, floor);
                            try {
                                variant.build().apply(new Ctx(level, floor, facing, player, columns));
                                List<PanelBlockEntity> all = found(level, floor, type);
                                if (all.isEmpty()) {
                                    report.combos++;
                                    report.fail(base + ": no panel block of this type was made");
                                    continue;
                                }
                                // every separate board the unit made (a tall run unit holds two faces of one type, each its own group)
                                List<List<PanelBlockEntity>> boards = new ArrayList<>();
                                for (PanelBlockEntity be : all) {
                                    List<PanelBlockEntity> members = PanelEditorOps.board(level, be.getBlockPos());
                                    boolean known = false;
                                    for (List<PanelBlockEntity> seen : boards) {
                                        known |= seen.stream().anyMatch(m -> m.getBlockPos().equals(be.getBlockPos()));
                                    }
                                    if (!known) {
                                        boards.add(members);
                                    }
                                }
                                for (int bi = 0; bi < boards.size(); bi++) {
                                    List<PanelBlockEntity> boardBlocks = boards.get(bi);
                                    String tag = boards.size() == 1 ? base : base + "#" + bi;
                                    report.combos++;
                                    if (columns == 3 && boardBlocks.size() < 3) {
                                        report.fail(tag + ": three blocks side by side did not join (board of " + boardBlocks.size() + ")");
                                        continue;
                                    }
                                    List<PanelComponent> boxes = new ArrayList<>();
                                    PanelComponent first = putBox(level, boardBlocks, !scenario.equals("small"));
                                    String kind = "boxes";
                                    if (first == null) {
                                        // nothing in the box sizes fits this surface: record it, and still prove the view on the old single window
                                        noBox.add(tag);
                                        first = putWindow(level, boardBlocks);
                                        kind = "NO BOX FITS; old window";
                                        if (first == null) {
                                            report.fail(tag + ": neither a box nor an old window fits this surface");
                                            continue;
                                        }
                                    }
                                    boxes.add(first);
                                    if (scenario.equals("mixed")) {
                                        PanelComponent second = putBox(level, boardBlocks, false);
                                        if (second != null) {
                                            boxes.add(second);
                                        }
                                    }
                                    checkBoard(level, player, type, tag, boardBlocks, boxes, report);
                                    StringBuilder size = new StringBuilder();
                                    for (PanelComponent box : boxes) {
                                        AnnunciatorData d = (AnnunciatorData) box.data();
                                        size.append(' ').append(d.isGrid() ? d.cols() + "x" + d.rows() : box.w() + "x" + box.h() + "cells");
                                    }
                                    int bad = report.count(tag);
                                    LogUtils.getLogger().info("EDITOR-ALL {}: {}{} on {} block(s) -> {}", tag, kind, size, boardBlocks.size(),
                                            bad == 0 ? "ok" : bad + " FAILURES");
                                }
                            } catch (RuntimeException | AssertionError e) {
                                report.combos++;
                                report.fail(base + ": threw " + e);
                            }
                        }
                    }
                }
            }
            LogUtils.getLogger().info("EDITOR-ALL {}: {} combinations, {} checks, {} failures, {} without a box", type, report.combos,
                    report.checks, report.total, noBox.size());
            if (report.total > 0) {
                for (String failure : report.failures) {
                    LogUtils.getLogger().error("EDITOR-ALL FAIL {}", failure);
                }
                // the GameTest message is limited to 1024 characters: the failing combinations first, the full list is in the log
                String message = type + ": " + report.total + " failures in " + report.perCombination.size() + " of " + report.combos
                        + " combinations (type/variant/facing/board/scenario): " + report.perCombination.keySet();
                if (message.length() > 700) {
                    message = message.substring(0, 700) + "...";
                }
                String first = report.failures.get(0);
                message += " First: " + (first.length() > 250 ? first.substring(0, 250) + "..." : first);
                h.assertTrue(false, message);
            }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAVerticalPanelWorksInEveryFacing(GameTestHelper h) {
        runType(h, 0, PanelType.VERTICAL);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnABenchboardWorksInEveryFacing(GameTestHelper h) {
        runType(h, 1, PanelType.BENCHBOARD);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAConsoleWorksInEveryFacing(GameTestHelper h) {
        runType(h, 2, PanelType.CONSOLE);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnABackPanelWorksInEveryFacing(GameTestHelper h) {
        runType(h, 3, PanelType.BACK_PANEL);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheDuplexBoardWorksInEveryFacing(GameTestHelper h) {
        runType(h, 4, PanelType.DUPLEX_BOARD);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheDuplexBenchWorksInEveryFacing(GameTestHelper h) {
        runType(h, 5, PanelType.DUPLEX_BENCH);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheDuplexHeaderWorksInEveryFacing(GameTestHelper h) {
        runType(h, 6, PanelType.DUPLEX_HEADER);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnADeskWorksInEveryFacing(GameTestHelper h) {
        runType(h, 7, PanelType.DESK);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAHeaderStripWorksInEveryFacing(GameTestHelper h) {
        runType(h, 8, PanelType.HEADER_TILT);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAVerticalChamferWorksInEveryFacing(GameTestHelper h) {
        runType(h, 9, PanelType.CHAMFER_VERTICAL);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnABenchChamferWorksInEveryFacing(GameTestHelper h) {
        runType(h, 10, PanelType.CHAMFER_BENCH);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAnInsideDeskCornerWorksInEveryFacing(GameTestHelper h) {
        runType(h, 11, PanelType.DESK_CORNER_INSIDE);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnAnOutsideDeskCornerWorksInEveryFacing(GameTestHelper h) {
        runType(h, 12, PanelType.DESK_CORNER_OUTSIDE);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnADeskRunUnitWorksInEveryFacing(GameTestHelper h) {
        runType(h, 13, PanelType.DESK_RUN);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheBenchFaceOfATallRunUnitWorksInEveryFacing(GameTestHelper h) {
        runType(h, 14, PanelType.RUN_BENCH);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheVerticalFaceOfATallRunUnitWorksInEveryFacing(GameTestHelper h) {
        runType(h, 15, PanelType.RUN_VERTICAL);
    }

    @GameTest(template = "empty", templateNamespace = "bwreditor", timeoutTicks = 600)
    public static void zoomOnTheHeaderFaceOfATallRunUnitWorksInEveryFacing(GameTestHelper h) {
        runType(h, 16, PanelType.RUN_HEADER);
    }
}
