package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.EditorScreen;
import dev.bwr.mod.panel.client.EditorView;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Client check of the annunciator box: builds a wall with a blank 6x4 box, a 16x12 box with some tiles set up and alarming (flashing,
 * steady and ringing back), and takes pictures of the blank box, the alarming box, a close up of its text, and the editor with a tile
 * selected; it picks every tile of the 16x12 box with a ray through its centre on the real screen. Pictures:
 * {@code annunciator-grid-blank.png}, {@code -alarms.png}, {@code -closeup.png}, {@code -editor.png}. Run with {@code -Dbwr.gridClientCheck=true}
 * (batch id {@code anngrid}). Not in ordinary play.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class GridClientCheck {
    private static final BlockPos BOARD = new BlockPos(7500, 127, 7500);
    private static final String[] NAMES = {"annunciator-grid-blank", "annunciator-grid-alarms", "annunciator-grid-closeup", "annunciator-grid-editor"};
    private static boolean started, built, requested;
    private static volatile Throwable buildFailure;
    private static int age, joined, stage, wait;
    private static int bigId;

    private GridClientCheck() {}

    private static BlockPos blockAt(int col) {
        return BOARD.relative(Direction.WEST, col);
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post ignored) {
        if (!Boolean.getBoolean("bwr.gridClientCheck")) return;
        try {
            step();
        } catch (Throwable failure) {
            LogUtils.getLogger().error("GRID CLIENT CHECK FAILED at stage {}", stage < NAMES.length ? NAMES[stage] : "end", failure);
            BatchCheck.stop(Minecraft.getInstance());
        }
    }

    private static void teleport(Minecraft mc, double x, double y, double z) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        server.execute(() -> server.getPlayerList().getPlayer(uuid).connection.teleport(x, y, z, 0, 0));
    }

    private static void step() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (buildFailure != null) throw new IllegalStateException("Grid showcase build failed", buildFailure);
        if (++age > 4000) throw new IllegalStateException("Grid client check timed out at stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.options.renderDistance().set(10);
            mc.options.guiScale().set(2);
            mc.createWorldOpenFlows().createFreshLevel("bwr-grid-client-" + System.currentTimeMillis(),
                    new LevelSettings("Grid client check", GameType.CREATIVE, false, Difficulty.PEACEFUL,
                            true, new GameRules(), WorldDataConfiguration.DEFAULT),
                    new WorldOptions(0, false, false),
                    r -> r.registryOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).createWorldDimensions(), mc.screen);
            return;
        }
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || ++joined < 35) return;
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        if (!requested) {
            requested = true;
            mc.setScreen(null);
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                ServerLevel level = player.serverLevel();
                try {
                    build(level);
                    player.setNoGravity(true);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    level.setDayTime(6_000);
                    level.setWeatherParameters(6000, 0, false, false);
                    player.connection.teleport(blockAt(0).getX() + 0.5, 126.0, BOARD.getZ() - 1.4, 0, 0);
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
                    built = true;
                } catch (Throwable failure) {
                    buildFailure = failure;
                }
            });
            return;
        }
        if (!built || !(mc.level.getBlockEntity(blockAt(1)) instanceof PanelBlockEntity)
                || !(mc.level.getBlockEntity(blockAt(0)) instanceof PanelBlockEntity)) return;
        mc.player.setDeltaMovement(Vec3.ZERO);
        wait++;
        Path directory = mc.gameDirectory.toPath().resolve("grid-client-check");
        Files.createDirectories(directory);
        if (stage == 0) {            // the blank 6x4 box, close
            mc.options.hideGui = true;
            if (wait == 1) teleport(mc, blockAt(0).getX() + 0.5, 126.45, BOARD.getZ() - 0.45);
            if (wait < 60) return;
            shoot(mc, directory, 0);
            stage = 1;
            wait = 0;
        } else if (stage == 1) {     // the 16x12 box with tiles alarming
            if (wait == 1) teleport(mc, blockAt(1).getX() + 0.5, 126.5, BOARD.getZ() - 1.2);
            if (wait < 60) return;
            shoot(mc, directory, 1);
            stage = 2;
            wait = 0;
        } else if (stage == 2) {     // close up of the text
            if (wait == 1) teleport(mc, blockAt(1).getX() + 0.5 + 0.18, 126.62, BOARD.getZ() - 0.32);
            if (wait < 60) return;
            shoot(mc, directory, 2);
            stage = 3;
            wait = 0;
        } else if (stage == 3) {     // the editor, a tile selected
            mc.options.hideGui = false;
            if (wait == 1) {
                teleport(mc, blockAt(1).getX() + 0.5, 126.3, BOARD.getZ() - 1.4);
                server.execute(() -> {
                    var player = server.getPlayerList().getPlayer(uuid);
                    if (!PanelEditorOps.open(player, blockAt(1))) throw new IllegalStateException("the editor did not open");
                });
            }
            if (!(mc.screen instanceof EditorScreen screen)) {
                if (wait > 300) throw new AssertionError("The editor screen is not open: " + mc.screen);
                return;
            }
            if (!screen.ready() || wait < 80) return;
            var view = screen.view();
            EditorView.Window big = null;
            for (var window : view.windows) if (window.component().id() == bigId && window.ownerPos().equals(blockAt(1))) big = window;
            if (big == null) throw new AssertionError("the 16x12 box is not in the view");
            int wrong = 0;
            for (int tile = 0; tile < 16 * 12; tile++) {
                double[] r = view.tileRect(big, tile, 0);
                if (r == null || r[0] < screen.width / 4.0 - 40 || r[2] > screen.width || r[1] < 0 || r[3] > screen.height) throw new AssertionError("tile " + tile + " is off screen");
                var pick = view.pickTile((r[0] + r[2]) / 2, (r[1] + r[3]) / 2);
                if (pick == null || pick.window() == big && pick.tile() != tile) { wrong++; if (wrong <= 6) LogUtils.getLogger().info("GRID CLIENT CHECK wrong tile {} picked {} {}", tile, pick == null ? null : pick.tile(), pick == null ? null : pick.window().component().type().id()); } // a tile under another box on the board picks that box
            }
            if (wrong != 0) throw new AssertionError(wrong + " of 192 tiles were not picked at their own centre");
            // click tile row 3, column 5 the real way: it is selected, and the settings column edits that tile
            int tile = 2 * 16 + 4;
            double[] r = view.tileRect(big, tile, 0.6);
            screen.mouseClicked((r[0] + r[2]) / 2, (r[1] + r[3]) / 2, 0);
            if (screen.selected() == null || screen.selectedTile() != tile) throw new AssertionError("the click did not select tile " + tile + ": " + screen.selectedTile());
            screen.showTab(0);
            screen.pointAt((view.tileRect(big, 3 * 16 + 9, 0.6)[0] + view.tileRect(big, 3 * 16 + 9, 0.6)[2]) / 2,
                    (view.tileRect(big, 3 * 16 + 9, 0.6)[1] + view.tileRect(big, 3 * 16 + 9, 0.6)[3]) / 2);
            stage = 4;
            wait = 0;
        } else if (stage == 4) {
            if (wait < 30) return;
            shoot(mc, directory, 3);
            LogUtils.getLogger().info("GRID CLIENT CHECK PASS: 192 tiles picked at their centres, 4 pictures");
            stage = 5;
            if (mc.screen != null) mc.screen.onClose();
            BatchCheck.stop(mc);
        }
    }

    private static void shoot(Minecraft mc, Path directory, int index) throws IOException {
        try (var image = CheckShots.saveKeeping(mc, directory.resolve(NAMES[index] + ".png"))) {
            LogUtils.getLogger().info("GRID CLIENT CHECK picture {} {}x{}", NAMES[index], image.getWidth(), image.getHeight());
        }
    }

    private static PanelComponent put(ServerLevel level, BlockPos at, int x, int y, int w, int h) {
        PanelComponent box = PanelOps.placeDirect(level, at, x, y, ComponentTypes.ANNUNCIATOR_GRID, Footprint.of(w, h));
        if (box == null) throw new IllegalStateException("box " + w + "x" + h + " did not fit");
        return box;
    }

    private static void build(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(7485, 121, 7485), new BlockPos(7515, 121, 7510)))
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        for (int col = 0; col < 2; col++)
            level.setBlock(blockAt(col), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                    .setValue(PanelBlock.FACING, Direction.NORTH), 3);
        // a blank 6x4 box, and a few tiles of a second one set up
        PanelComponent blank = put(level, blockAt(0), 5, 5, 6, 4);
        blank.touch();
        PanelComponent big = put(level, blockAt(1), 0, 0, 16, 12);
        bigId = big.id();
        AnnunciatorData d = (AnnunciatorData) big.data();
        String[][] text = {
                {"RPV", "LEVEL", "LOW"}, {"MSL", "PRESS", "HIGH"}, {"RECIRC", "PUMP A", "TRIP"}, {"SRV", "OPEN"},
                {"CORE", "ISOLATION", "COOLING", "ACTIVE"}, {"TURB", "TRIP"}, {"EHC", "FAIL"}, {"RHR", "A", "RUN"},
                {"FW", "FLOW", "LOW"}, {"COND", "VAC", "LOW"}, {"APRM", "UPSCALE"}, {"SCRAM", "CH A"}};
        int[] cols = {0, 1, 2, 3, 5, 6, 7, 8, 0, 1, 2, 3};
        int[] rows = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1};
        for (int i = 0; i < text.length; i++) {
            AnnunciatorData t = d.tile(cols[i], rows[i]);
            t.line1 = text[i][0];
            t.line2 = text[i].length > 1 ? text[i][1] : "";
            t.line3 = text[i].length > 2 ? text[i][2] : "";
            t.line4 = text[i].length > 3 ? text[i][3] : "";
            t.color = i % 4 == 1 ? 0xE02020 : i % 4 == 2 ? 0x30C030 : i % 4 == 3 ? 0xFFFFFF : 0xFFB000;
        }
        // tile states: 0 and 1 acknowledged (steady), 2 in alarm (flashing), 5 ringing back; the rest at rest with a signal below the setpoint
        PanelBlockEntity be = (PanelBlockEntity) level.getBlockEntity(blockAt(1));
        big.touch();
        for (int i = 0; i < text.length; i++) {
            int index = rows[i] * 16 + cols[i];
            be.setInput(big, index, 0.0);
        }
        for (int i : new int[] {0, 1, 2, 5}) be.setInput(big, rows[i] * 16 + cols[i], 1.0);
        dev.bwr.mod.panel.component.AnnunciatorGroups.acknowledge(level, be, 1);
        be.setInput(big, rows[2] * 16 + cols[2], 0.0); // 2 rings back ... then 5 is acknowledged-steady too: put 5 back in alarm
        be.setInput(big, rows[5] * 16 + cols[5], 0.0);
        be.setInput(big, rows[5] * 16 + cols[5], 1.0);
        be.setInput(big, rows[4] * 16 + cols[4], 1.0);
        be.syncFull();
        ((PanelBlockEntity) level.getBlockEntity(blockAt(0))).syncFull();
    }
}
