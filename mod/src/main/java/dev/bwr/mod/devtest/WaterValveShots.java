package dev.bwr.mod.devtest;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.water.MotorOperatedWaterValveBlock;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import dev.bwr.mod.water.client.MotorOperatedWaterValveRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;

import java.util.HashSet;

/**
 * The Motor-Operated Water Valve's part of the pipe pictures ({@link PipeShots}, client check {@code pipes}): four valves in a
 * water line on the fixture slab, one shut, one at rest half open, one open, and one that is stroked from shut to open by the
 * server while the client watches. Test harness only.
 *
 * <p>What it requires: the body (every facing), the drum and the item are baked, the drum carries its SHUT/OPEN texture and the
 * body its clear dome; the valve's block entity has the drum's renderer; the pipes laid against the valves join them and draw
 * their flange; valves at rest are drawn exactly at their position; the drum IS drawn and turns with the position (the SHUT
 * quarter's green is counted on the drum's wall in the middle of the close-up pictures, which look square at a window of the
 * dome: all of it shut, part of it half open and in mid-stroke, almost none open); and while the server strokes a valve the
 * client's drum follows it (never backwards, moving within a tick, close to the server's position in mid-stroke) and ends
 * exactly open and at rest.
 */
public final class WaterValveShots {
    private static final int Y = 120, Z = 194;
    /** The four valves, all facing east: the pipe runs along X, the motor is on the south side (towards the camera), the dome's windows look north and south. */
    static final BlockPos SHUT = new BlockPos(268, Y, Z), HALF = new BlockPos(271, Y, Z), OPEN = new BlockPos(274, Y, Z), STROKED = new BlockPos(277, Y, Z);
    static final BlockPos[] VALVES = {SHUT, HALF, OPEN, STROKED};
    static final int LINE_FROM = 266, LINE_TO = 279, LINE_Y = Y, LINE_Z = Z;
    /** How long the two pictures of the stroked valve wait: half a stroke, then past its end (a stroke is 400 ticks). */
    private static final int MID_STROKE_TICKS = 220, STROKE_DONE_TICKS = 250;

    private static int shutGreen = -1, halfGreen, midGreen, openGreen, otherSideGreen;
    private static float lastDrawn, midDrawn;
    private static double midServer;
    private static boolean sawPartTick, modelsVerified;
    private static int pictures;

    private WaterValveShots() {}

    private static void require(boolean ok, String what) {
        if (!ok) throw new IllegalStateException("WATER VALVE SHOTS FAIL: " + what);
    }

    /**
     * The middle of the drum's wall in a window of a valve's indicator dome, the south window ({@code side} 1) or the north one
     * (-1): what a close-up picture looks at, so the legend is in the middle of the frame.
     */
    static Vec3 window(BlockPos valve, int side) {
        return new Vec3(valve.getX() + .5, valve.getY() + 15.19 / 16, valve.getZ() + .5 + side * 1.5 / 16);
    }

    private static boolean mine(String view) { return view.startsWith("water-valve"); }

    // ---- server side

    /** A valve as a world makes it, from saved data: at {@code position}, demanded there, with a full buffer. */
    static void place(ServerLevel l, BlockPos at, double position) {
        l.setBlock(at, BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get().defaultBlockState().setValue(MotorOperatedWaterValveBlock.FACING, Direction.EAST), 3);
        var tag = new CompoundTag();
        tag.putInt("EnergyFe", MotorOperatedWaterValveBlockEntity.ENERGY_CAPACITY_FE);
        if (position != 0) {
            tag.putDouble("Position", position);
            tag.putDouble("Target", position);
        }
        ((MotorOperatedWaterValveBlockEntity) l.getBlockEntity(at)).loadWithComponents(tag, l.registryAccess());
    }

    /** Called on the server when a picture's view is taken up: the stroked valve is demanded open as its mid-stroke picture begins. */
    static void viewStarts(ServerLevel l, String view) {
        if (view.equals("water-valve-mid-stroke")) {
            var valve = (MotorOperatedWaterValveBlockEntity) l.getBlockEntity(STROKED);
            require(valve.position() == 0.0 && valve.isPowered(), "the stroked valve should start shut and powered: " + valve.position());
            valve.setTarget(1.0);
        }
    }

    // ---- client side

    static int ticks(String view, int otherwise) {
        return view.equals("water-valve-mid-stroke") ? MID_STROKE_TICKS : view.equals("water-valve-stroke-done") ? STROKE_DONE_TICKS : otherwise;
    }

    private static MotorOperatedWaterValveBlockEntity valve(Minecraft mc, BlockPos at) {
        require(mc.level.getBlockEntity(at) instanceof MotorOperatedWaterValveBlockEntity, "the client has no water valve at " + at + ": " + mc.level.getBlockState(at));
        return (MotorOperatedWaterValveBlockEntity) mc.level.getBlockEntity(at);
    }

    private static double serverPosition(Minecraft mc, BlockPos at) {
        var server = mc.getSingleplayerServer();
        return server.submit(() -> ((MotorOperatedWaterValveBlockEntity) server.overworld().getBlockEntity(at)).position()).join();
    }

    /** The fixtures as the client has them, before the first picture. */
    static void verifyModels(Minecraft mc) {
        var models = mc.getModelManager();
        var missing = models.getMissingModel();
        var random = RandomSource.create(0);
        var drum = models.getModel(MotorOperatedWaterValveRenderer.DRUM);
        var drumQuads = drum.getQuads(null, null, random, ModelData.EMPTY, null);
        require(drum != missing && !drumQuads.isEmpty(), "the drum " + MotorOperatedWaterValveRenderer.DRUM + " is not baked");
        require(drumQuads.stream().anyMatch(q -> q.getSprite().contents().name().getPath().equals("block/water_valves/limit_switch_drum")),
                "the drum does not carry its SHUT/OPEN texture");
        var hashes = new HashSet<Integer>();
        for (var facing : Direction.Plane.HORIZONTAL) {
            BlockState state = BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get().defaultBlockState().setValue(MotorOperatedWaterValveBlock.FACING, facing);
            var quads = mc.getBlockRenderer().getBlockModel(state).getQuads(state, null, random, ModelData.EMPTY, null);
            require(quads.size() > 500, "the valve facing " + facing + " has no body model: " + quads.size() + " quads");
            require(quads.stream().anyMatch(q -> q.getSprite().contents().name().getPath().equals("block/water_valves/limit_switch_glass")),
                    "the body facing " + facing + " has no clear dome");
            require(quads.stream().noneMatch(q -> q.getSprite().contents().name().getPath().equals("block/water_valves/limit_switch_drum")),
                    "the drum is part of the body facing " + facing + ": it would be drawn twice");
            int h = quads.size();
            for (var q : quads) h = 31 * h + java.util.Arrays.hashCode(q.getVertices());
            require(hashes.add(h), "two facings draw alike: " + facing);
        }
        var item = mc.getItemRenderer().getModel(new ItemStack(BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get()), mc.level, null, 0);
        require(item != missing, "the valve's item has no model");
        double[] at = {0, .5, 1, 0};
        for (int i = 0; i < VALVES.length; i++) {
            var be = valve(mc, VALVES[i]);
            require(mc.getBlockEntityRenderDispatcher().getRenderer(be) instanceof MotorOperatedWaterValveRenderer, "the valve at " + VALVES[i] + " has no drum renderer");
            require(be.shownPosition(0) == (float) at[i] && be.shownPosition(1) == (float) at[i] && !be.shownMoving(),
                    "a valve at rest is drawn at its position: " + be.shownPosition(0) + " for " + at[i] + " at " + VALVES[i]);
            require(Math.abs(serverPosition(mc, VALVES[i]) - at[i]) < 1e-9, "the server's valve at " + VALVES[i] + " is not at " + at[i]);
            // The pipes on both flanges join the valve and draw their machine flange towards it; the valve itself is no pipe.
            for (var side : new Direction[] {Direction.WEST, Direction.EAST}) {
                var pipe = VALVES[i].relative(side);
                var state = mc.level.getBlockState(pipe);
                require(state.is(BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get()) && state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side.getOpposite())),
                        "the pipe at " + pipe + " does not join the valve: " + state);
                int mask = dev.bwr.mod.piping.client.PipeJointModels.ports(mc.level, pipe, state);
                require(mask == 1 << side.getOpposite().ordinal(), "the pipe at " + pipe + " should draw one flange, towards the valve: " + mask);
            }
        }
        // The outline is as wide as the flanges, the motor and the handwheel: 13 of 16 across the pipe, the whole block along it.
        var shape = mc.level.getBlockState(SHUT).getShape(mc.level, SHUT).bounds();
        require(shape.minX == 0 && shape.maxX == 1 && Math.abs(shape.minZ - 1.5 / 16) < 1e-6 && Math.abs(shape.maxZ - 14.5 / 16) < 1e-6 && shape.minY == 0 && shape.maxY == 1,
                "the valve's outline: " + shape);
        modelsVerified = true;
    }

    /** Every client tick of a picture's wait: while the stroked valve is on its way, its drum is drawn moving, and never backwards. */
    static void tick(Minecraft mc, String view, int shown) {
        if (!view.equals("water-valve-mid-stroke") && !view.equals("water-valve-stroke-done")) return;
        var be = valve(mc, STROKED);
        float drawn = be.shownPosition(0);
        if (view.equals("water-valve-mid-stroke") && shown <= 1) lastDrawn = drawn;
        require(drawn >= lastDrawn - 1e-6f, "the drum ran backwards: " + lastDrawn + " then " + drawn);
        require(drawn >= 0 && drawn <= 1, "the drum is drawn outside its stroke: " + drawn);
        if (be.shownMoving() && be.shownPosition(.5f) > drawn + 1e-5f) sawPartTick = true;
        lastDrawn = drawn;
    }

    /**
     * The green of the drum's SHUT quarter in the middle of the frame on screen: a box about the size of the drum's wall in the
     * window of a close-up (not the drum's top, of which a sliver of each colour shows past the dome's masks at every position).
     */
    private static int green(Minecraft mc) {
        try (NativeImage frame = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            int w = frame.getWidth(), h = frame.getHeight(), n = 0;
            for (int y = (int) (h * .472); y < h * .528; y++)
                for (int x = (int) (w / 2 - h * .05); x < w / 2 + h * .05; x++) {
                    int abgr = frame.getPixelRGBA(x, y);
                    int r = abgr & 255, g = abgr >> 8 & 255, b = abgr >> 16 & 255;
                    if (g >= 60 && g > 1.8 * r && g > 1.5 * b) n++;
                }
            return n;
        }
    }

    /** Just before one of the valve's pictures is saved: what must be true of the frame on screen and of the valve in it. */
    static void beforeShot(Minecraft mc, String view) {
        if (!mine(view)) return;
        require(modelsVerified, "the models were not verified before the first picture");
        pictures++;
        switch (view) {
            case "water-valve-shut-close-up" -> {
                shutGreen = green(mc);
                require(shutGreen >= 1500, "the shut valve's drum is not drawn: " + shutGreen + " green pixels in its window");
            }
            case "water-valve-half-open-close-up" -> {
                halfGreen = green(mc);
                require(shutGreen > 0 && halfGreen > shutGreen * .25 && halfGreen < shutGreen * .75,
                        "a half open valve's window should show half SHUT, half OPEN: " + halfGreen + " green pixels, " + shutGreen + " when shut");
            }
            case "water-valve-open-close-up" -> {
                openGreen = green(mc);
                require(shutGreen > 0 && openGreen < shutGreen * .15, "an open valve's window still shows SHUT: " + openGreen + " green pixels, " + shutGreen + " when shut");
            }
            case "water-valve-mid-stroke" -> {
                var be = valve(mc, STROKED);
                midDrawn = be.shownPosition(0);
                midServer = serverPosition(mc, STROKED);
                require(midServer > .3 && midServer < .75, "the server's valve should be in mid-stroke: " + midServer);
                require(be.shownMoving() && midDrawn > .3f && midDrawn < .75f, "the client's drum should be in mid-stroke: " + midDrawn);
                require(midDrawn <= midServer + 1e-6 && midServer - midDrawn < .08, "the drum is not close behind the valve: drawn " + midDrawn + ", valve " + midServer);
                require(sawPartTick, "the drum never moved within a tick: no animation between the server's updates");
                midGreen = green(mc);
                require(shutGreen > 0 && midGreen > shutGreen * .05 && midGreen < shutGreen * .95,
                        "in mid-stroke the window should show part SHUT, part OPEN: " + midGreen + " green pixels, " + shutGreen + " when shut");
            }
            case "water-valve-stroke-done" -> {
                var be = valve(mc, STROKED);
                double server = serverPosition(mc, STROKED);
                require(server == 1.0, "the server's valve did not finish its stroke: " + server);
                require(be.shownPosition(0) == 1f && be.shownPosition(1) == 1f && !be.shownMoving(), "the drum did not end exactly open and at rest: " + be.shownPosition(0));
                int done = green(mc);
                require(shutGreen > 0 && done < shutGreen * .15, "the stroked valve's window still shows SHUT: " + done + " green pixels, " + shutGreen + " when shut");
            }
            case "water-valve-shut-other-side" -> {
                otherSideGreen = green(mc);
                require(otherSideGreen >= 600, "the shut valve does not read SHUT from the other side of the pipe: " + otherSideGreen + " green pixels");
            }
            default -> { }
        }
    }

    /** After the last picture. */
    static void passed() {
        require(pictures == 7 && shutGreen > 0, "not every water valve picture was taken: " + pictures);
        LogUtils.getLogger().info("WATER VALVE SHOTS PASS: body, drum and item baked, drum renderer on the valve, pipes flanged to it; the drum is drawn and turns "
                        + "(green pixels in the window: shut {}, half {}, mid-stroke {}, open {}, shut from the other side {}); stroked by the server the client's drum "
                        + "followed (mid-stroke drawn {} for {}), moved within ticks and ended exactly open; {} pictures",
                shutGreen, halfGreen, midGreen, openGreen, otherSideGreen, midDrawn, midServer, pictures);
    }
}
