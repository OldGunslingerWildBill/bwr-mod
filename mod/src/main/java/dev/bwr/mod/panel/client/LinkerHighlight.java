package dev.bwr.mod.panel.client;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.panel.PanelLinkerItem;
import dev.bwr.mod.panel.component.OutputSink;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.wiring.PlantSink;
import dev.bwr.mod.panel.wiring.PlantSource;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.OptionalDouble;

/**
 * While a panel linker or a Networking Wrench is held and the crosshair is on a bound component, draws a see-through outline around the whole body of
 * every plant device that component reads from (cyan) or commands (orange), so a long wiring run can be
 * followed to its end across a room or a wall. Client only; reads the bindings the full-state packet already
 * carries.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class LinkerHighlight {
    private LinkerHighlight() {
    }
    private static long debugDraws;

    /** Number of frames with a bound-device outline, for the opt-in client check. */
    public static long debugDraws() { return debugDraws; }

    /** Lines that ignore depth, so the outline shows through blocks. Subclassing only reaches the shared states. */
    static final class Types extends RenderType {
        private Types() {
            super("bwr_linker_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL, VertexFormat.Mode.LINES, 256, false,
                    false, () -> {
                    }, () -> {
                    });
        }

        static final RenderType THROUGH_WALLS = create("bwr_linker_lines", DefaultVertexFormat.POSITION_COLOR_NORMAL,
                VertexFormat.Mode.LINES, 256, false, false, RenderType.CompositeState.builder()
                        .setShaderState(RENDERTYPE_LINES_SHADER)
                        .setLineState(new LineStateShard(OptionalDouble.of(3.0)))
                        .setTransparencyState(NO_TRANSPARENCY)
                        .setDepthTestState(NO_DEPTH_TEST)
                        .setCullState(NO_CULL)
                        .createCompositeState(false));
    }

    @SubscribeEvent
    public static void onRender(RenderLevelStageEvent event) {
        // Draw while the world target is active, after opaque block entities. Later translucent
        // stages can use intermediate targets and AFTER_LEVEL may no longer have this target bound.
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null
                || !(dev.bwr.mod.panel.LinkTools.isTool(minecraft.player.getMainHandItem())
                || dev.bwr.mod.panel.LinkTools.isTool(minecraft.player.getOffhandItem()))) {
            return;
        }
        PanelComponent hovered = PanelClientInput.hoveredComponent(minecraft);
        if (hovered == null || hovered.type() == null) {
            return;
        }
        MultiBufferSource.BufferSource buffers = minecraft.renderBuffers().bufferSource();
        VertexConsumer lines = buffers.getBuffer(Types.THROUGH_WALLS);
        PoseStack pose = event.getPoseStack();
        Vec3 camera = event.getCamera().getPosition();
        boolean drew = false;
        for (int i = 0; i < hovered.inputCount(); i++) {
            if (hovered.source(i) instanceof PlantSource plant) {
                box(minecraft.level, pose, lines, camera, plant.device(), 0.3f, 0.9f, 1.0f);
                drew = true;
            }
        }
        for (int i = 0; i < hovered.outputCount(); i++) {
            for (OutputSink sink : hovered.sinks(i)) {
                if (sink instanceof PlantSink plant) {
                    box(minecraft.level, pose, lines, camera, plant.device(), 1.0f, 0.6f, 0.2f);
                    drew = true;
                }
            }
        }
        dev.bwr.mod.panel.component.BoardLinks boards = dev.bwr.mod.panel.component.BoardLinks.of(hovered);
        if (boards != null) {
            // The annunciator panels a control module or an ACK / RESET button is linked to: the linked panel block, green; pink
            // and crossed out when the block is gone.
            for (BlockPos anchor : boards.anchors()) {
                AABB box = new AABB(anchor).inflate(0.01).move(-camera.x, -camera.y, -camera.z);
                if (panelPresent(minecraft.level, anchor)) {
                    LevelRenderer.renderLineBox(pose, lines, box, NetworkLines.ALARM[0], NetworkLines.ALARM[1], NetworkLines.ALARM[2], 1.0f);
                } else {
                    LevelRenderer.renderLineBox(pose, lines, box, BROKEN[0], BROKEN[1], BROKEN[2], 1.0f);
                    cross(pose, lines, box);
                    debugBroken++;
                }
                drew = true;
            }
        }
        if (drew) {
            debugDraws++;
            buffers.endBatch(Types.THROUGH_WALLS);
        }
    }

    /** Whether a linked annunciator panel is there: a panel block, or a place that is not loaded here (nothing is known, so nothing is called broken). */
    static boolean panelPresent(net.minecraft.world.level.Level level, BlockPos anchor) {
        return !level.isLoaded(anchor) || level.getBlockEntity(anchor) instanceof dev.bwr.mod.panel.PanelBlockEntity;
    }

    /** The colour of a link whose machine is gone: unlike the cyan of a reading and the orange of a command. */
    static final float[] BROKEN = {1.0f, 0.25f, 0.75f};
    private static long debugBroken;

    /** Number of broken-link outlines drawn, for the opt-in client check. */
    public static long debugBroken() { return debugBroken; }

    /**
     * The outline of a linked machine: its whole body ({@link MachineBounds}), in the link's colour. A link whose machine
     * is gone gets the block it pointed at in the broken colour, crossed out.
     */
    private static void box(net.minecraft.world.level.Level level, PoseStack pose, VertexConsumer lines, Vec3 camera,
                            BlockPos device, float r, float g, float b) {
        MachineBounds.Found found = MachineBounds.of(level, device);
        AABB box = found.box().inflate(0.01).move(-camera.x, -camera.y, -camera.z);
        if (found.present()) {
            LevelRenderer.renderLineBox(pose, lines, box, r, g, b, 1.0f);
            return;
        }
        LevelRenderer.renderLineBox(pose, lines, box, BROKEN[0], BROKEN[1], BROKEN[2], 1.0f);
        cross(pose, lines, box);
        debugBroken++;
    }

    /** The two long diagonals of a box, in the broken colour. */
    static void cross(PoseStack pose, VertexConsumer lines, AABB box) {
        diagonal(pose, lines, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ);
        diagonal(pose, lines, box.maxX, box.minY, box.minZ, box.minX, box.maxY, box.maxZ);
    }

    private static void diagonal(PoseStack pose, VertexConsumer lines, double x0, double y0, double z0, double x1, double y1,
                                 double z1) {
        float dx = (float) (x1 - x0);
        float dy = (float) (y1 - y0);
        float dz = (float) (z1 - z0);
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1.0e-6f) {
            return;
        }
        PoseStack.Pose last = pose.last();
        lines.addVertex(last, (float) x0, (float) y0, (float) z0).setColor(BROKEN[0], BROKEN[1], BROKEN[2], 1.0f)
                .setNormal(last, dx / length, dy / length, dz / length);
        lines.addVertex(last, (float) x1, (float) y1, (float) z1).setColor(BROKEN[0], BROKEN[1], BROKEN[2], 1.0f)
                .setNormal(last, dx / length, dy / length, dz / length);
    }
}
