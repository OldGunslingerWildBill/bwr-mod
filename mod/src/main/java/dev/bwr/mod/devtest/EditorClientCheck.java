package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.panel.MachineNames;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelEditorOps;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.client.EditorModel;
import dev.bwr.mod.panel.client.EditorScreen;
import dev.bwr.mod.panel.component.AnnunciatorData;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.wiring.PlantSource;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.steam.MainSteamIsolationValveBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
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

/**
 * Disposable real-client check of the annunciator panel editor (run with BatchCheck id "editor"): a board of windows of every size on 3 x 2
 * panel blocks, two machines put on the panel's list with the Networking Wrench through the real server code, then the zoomed view opened
 * with the Panel Wrench. Pictures: the hover outline, a selected window with the settings column, and the signal list searched over two
 * machines. It also edits a line and picks a signal through the real packets and reads the result back. Not in ordinary play.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class EditorClientCheck {
    private static final BlockPos BOARD = new BlockPos(7300, 127, 7300);
    private static final BlockPos VALVE_A = new BlockPos(7304, 124, 7297);
    private static final BlockPos VALVE_B = new BlockPos(7296, 124, 7297);
    private static final Vec3 STAND = new Vec3(7299.0, 125.4, 7297.0);
    private static final String[] NAMES = {"annunciator-editor-hover", "annunciator-editor-selected", "annunciator-editor-search"};

    private static boolean started, built, requested;
    private static volatile Throwable buildFailure;
    private static int age, joined, stage, shown, captures;
    private static final BlockPos[] OWNERS = new BlockPos[8];
    private static final int[] IDS = new int[8];
    private static int windowCount;

    private EditorClientCheck() {}

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post ignored) {
        if (!Boolean.getBoolean("bwr.editorClientCheck")) return;
        try {
            step();
        } catch (Throwable failure) {
            LogUtils.getLogger().error("EDITOR CLIENT CHECK FAILED at stage {}", stage < NAMES.length ? NAMES[stage] : "end", failure);
            BatchCheck.stop(Minecraft.getInstance());
        }
    }

    private static BlockPos blockAt(int col, int row) {
        return BOARD.relative(Direction.WEST, col).below(row);
    }

    private static void step() {
        Minecraft mc = Minecraft.getInstance();
        if (buildFailure != null) throw new IllegalStateException("Editor showcase build failed", buildFailure);
        if (++age > 3000) throw new IllegalStateException("Editor client check timed out at stage " + stage);
        if (!started && mc.screen != null && mc.getOverlay() == null) {
            started = true;
            mc.options.pauseOnLostFocus = false;
            mc.getTutorial().setStep(net.minecraft.client.tutorial.TutorialSteps.NONE);
            mc.options.renderDistance().set(10);
            mc.options.guiScale().set(2);
            mc.createWorldOpenFlows().createFreshLevel("bwr-editor-client-" + System.currentTimeMillis(),
                    new LevelSettings("Editor client check", GameType.CREATIVE, false, Difficulty.PEACEFUL,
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
                    player.connection.teleport(STAND.x, STAND.y, STAND.z, 0, 0);
                    // The Networking Wrench puts both machines on the panel's list, as a player does: select, click the panel.
                    for (BlockPos valve : new BlockPos[] {VALVE_A, VALVE_B}) {
                        ItemStack wrench = new ItemStack(BwrItems.NETWORKING_WRENCH.get());
                        wrench.set(BwrDataComponents.LINKED_DEVICE.get(), GlobalPos.of(level.dimension(), valve));
                        player.setItemInHand(InteractionHand.MAIN_HAND, wrench);
                        var result = PanelEditorOps.addMachine(player, blockAt(1, 0));
                        if (result != PanelEditorOps.Result.OK) throw new IllegalStateException("adding a machine: " + result);
                    }
                    player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
                    built = true;
                } catch (Throwable failure) {
                    buildFailure = failure;
                }
            });
            return;
        }
        if (!built) return;
        if (!(mc.level.getBlockEntity(blockAt(1, 0)) instanceof dev.bwr.mod.panel.PanelBlockEntity)) return; // the client has not got the board's chunk yet
        if (stage == 0 && shown == 0) {
            // open the zoomed view the way a click does: the server checks and tells the client
            mc.options.hideGui = false;
            server.execute(() -> {
                var player = server.getPlayerList().getPlayer(uuid);
                if (!PanelEditorOps.open(player, blockAt(1, 0))) throw new IllegalStateException("the editor did not open");
            });
        }
        if (stage >= 3) return;
        mc.player.setDeltaMovement(Vec3.ZERO);
        shown++;
        if (shown < 40) return;
        if (!(mc.screen instanceof EditorScreen screen)) {
            if (shown > 200) throw new AssertionError("The editor screen is not open: " + mc.screen);
            return;
        }
        if (!screen.ready()) return;
        var view = screen.view();
        if (view.windows.size() != windowCount) throw new AssertionError("The view found " + view.windows.size() + " windows, expected " + windowCount);
        // the camera is a client-only one: the player has not moved
        if (mc.player.position().distanceToSqr(STAND) > 0.5) throw new AssertionError("The player moved");
        if (mc.getCameraEntity() == mc.player) throw new AssertionError("The camera is still the player");
        // every window frames, projects inside the free part of the screen, and is found by a ray through its own centre
        for (var window : view.windows) {
            double[] r = view.rect(window, 0.6);
            if (r == null || r[0] < 0 || r[2] > screen.width || r[1] < 0 || r[3] > screen.height)
                throw new AssertionError("A " + window.component().w() + "x" + window.component().h() + " window is not on screen");
            var found = view.pick((r[0] + r[2]) / 2, (r[1] + r[3]) / 2);
            if (found == null || found.component() != window.component())
                throw new AssertionError("A ray through the centre of a " + window.component().w() + "x" + window.component().h() + " window found "
                        + (found == null ? "nothing" : found.component().label()));
        }
        var first = view.windows.get(0);
        var second = view.windows.get(4);
        double[] a = view.rect(first, 0.6);
        double[] b = view.rect(second, 0.6);
        try {
            var directory = mc.gameDirectory.toPath().resolve("editor-client-check");
            Files.createDirectories(directory);
            if (stage == 0) {
                screen.pointAt((a[0] + a[2]) / 2, (a[1] + a[3]) / 2);
                if (shown < 50) return;
                if (screen.hovered() == null || screen.hovered().component() != first.component()) throw new AssertionError("The window under the cursor is not hovered");
                shoot(mc, directory, 0, true);
                // click selects (the real handler, the cursor point is a click)
                screen.mouseClicked((b[0] + b[2]) / 2, (b[1] + b[3]) / 2, 0);
                if (screen.selected() == null || screen.selected().component() != second.component()) throw new AssertionError("The click did not select the window");
                screen.pointAt((a[0] + a[2]) / 2, (a[1] + a[3]) / 2);
                screen.showTab(0);
                stage = 1;
                shown = 40;
            } else if (stage == 1) {
                if (shown < 55) return;
                // edit a line the way the column does: the same packet as the config screen; the server answers with the new state
                if (shown == 55) {
                    var edit = screen.selected().component();
                    LogUtils.getLogger().info("EDITOR CLIENT CHECK editing {}", edit.label());
                    var field = screenField(screen);
                    field.text = "INLET";
                    screen.applyNow();
                    return;
                }
                if (shown < 90) return;
                var clientBe = (PanelBlockEntity) mc.level.getBlockEntity(screen.selected().ownerPos());
                var data = (AnnunciatorData) clientBe.component(screen.selected().id()).data();
                if (!"INLET".equals(data.line1) && shown < 160) return;
                if (!"INLET".equals(data.line1)) {
                    var sel = screen.selected();
                    var srv = mc.getSingleplayerServer();
                    String[] onServer = new String[1];
                    srv.executeBlocking(() -> {
                        var be = (PanelBlockEntity) srv.overworld().getBlockEntity(sel.ownerPos());
                        onServer[0] = String.valueOf(((AnnunciatorData) be.component(sel.id()).data()).line1);
                    });
                    LogUtils.getLogger().info("EDITOR CLIENT CHECK server line1 = {}", onServer[0]);
                }
                if (!"INLET".equals(data.line1)) throw new AssertionError("The edited line did not come back from the server: '" + data.line1 + "'");
                shoot(mc, directory, 1, true);
                screen.showTab(1);
                screen.model().search = "";
                stage = 2;
                shown = 40;
            } else {
                if (shown < 70) return;
                var groups = screen.model().groups();
                if (groups.size() != 2) throw new AssertionError("The editor lists " + groups.size() + " machines, expected 2");
                for (var group : groups) if (!group.readable() || group.signals.isEmpty()) throw new AssertionError("Machine " + group.name + " has no signals yet");
                screen.model().search = "pos";
                var rows = screen.model().rows();
                long headings = rows.stream().filter(EditorModel.Row::heading).count();
                if (headings != 2) throw new AssertionError("A search for 'pos' should show both machines, shows " + headings);
                screen.model().search = "fwp-2 pos";
                if (screen.model().rows().stream().filter(EditorModel.Row::heading).count() != 1) throw new AssertionError("Machine name plus signal name did not narrow to one machine");
                screen.model().search = "pos";
                screen.showTab(1);
                if (shown < 74) return;
                shoot(mc, directory, 2, false);
                // pick a signal of the second machine through the real packets
                var target = rows.stream().filter(r -> !r.heading() && r.group().name.contains("FWP-2")).findFirst().orElseThrow();
                screen.pick(target.group().machine, target.signal().key());
                stage = 3;
                shown = 0;
            }
            return;
        } catch (IOException ex) {
            throw new IllegalStateException("Editor screenshot failed", ex);
        }
    }

    private static dev.bwr.mod.panel.client.ConfigModel.FieldRow screenField(EditorScreen screen) {
        for (var row : screen.config().fields) if (row.field.key().equals("Line1")) return row;
        throw new AssertionError("no Line1 field");
    }

    private static void shoot(Minecraft mc, java.nio.file.Path directory, int index, boolean outlined) throws IOException {
        try (var image = CheckShots.saveKeeping(mc, directory.resolve(NAMES[index] + ".png"))) {
            int white = 0;
            for (int y = 0; y < image.getHeight(); y++) for (int x = 0; x < image.getWidth(); x++) {
                int abgr = image.getPixelRGBA(x, y);
                if ((abgr & 0xFF) > 250 && (abgr >> 8 & 0xFF) > 250 && (abgr >> 16 & 0xFF) > 250) white++;
            }
            LogUtils.getLogger().info("EDITOR CLIENT CHECK {}: white={}", NAMES[index], white);
            if (outlined && white < 200) throw new AssertionError("The white outline is not visible: white=" + white);
        }
        captures++;
    }

    private static int verifyTicks;

    /** After the pick: the window is wired to the second machine on the client's copy of the panel. */
    @SubscribeEvent
    public static void verify(ClientTickEvent.Post ignored) {
        if (!Boolean.getBoolean("bwr.editorClientCheck") || stage != 3) return;
        Minecraft mc = Minecraft.getInstance();
        if (!(mc.screen instanceof EditorScreen screen)) return;
        var source = ((PanelBlockEntity) mc.level.getBlockEntity(screen.selected().ownerPos())).component(screen.selected().id()).source(0);
        if (source instanceof PlantSource plant && plant.device().equals(VALVE_B)) {
            LogUtils.getLogger().info("EDITOR CLIENT CHECK PASS: {} pictures, window wired to {} {} from the list", captures, plant.device(), plant.key());
            screen.onClose();
            stage = 4;
            BatchCheck.stop(mc);
        } else if (++verifyTicks > 100) {
            LogUtils.getLogger().error("EDITOR CLIENT CHECK FAILED: the picked signal did not wire the window: {}", source);
            stage = 4;
            BatchCheck.stop(mc);
        }
    }

    private static void build(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(7285, 121, 7285), new BlockPos(7315, 121, 7310)))
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        for (int row = 0; row < 2; row++) for (int col = 0; col < 3; col++)
            level.setBlock(blockAt(col, row), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                    .setValue(PanelBlock.FACING, Direction.NORTH), 3);
        valve(level, VALVE_A, "FWP-1");
        valve(level, VALVE_B, "FWP-2");
        // windows of every size the panel offers (the retired 1x1 and 2x2 are not placed)
        int[][] spec = {
                {0, 0, 0, 0, 8, 6}, {0, 0, 8, 0, 8, 6}, {0, 0, 0, 6, 8, 8}, {0, 0, 8, 6, 6, 4},
                {1, 0, 0, 0, 16, 12},
                {2, 0, 0, 0, 12, 8}, {2, 0, 12, 0, 3, 6}, {2, 0, 12, 8, 4, 6},
        };
        String[][] text = {{"FW", "FLOW"}, {"RPV", "LEVEL", "LOW"}, {"MSL", "PRESS", "HIGH"}, {"SRV", "OPEN"},
                {"CORE", "ISOLATION", "COOLING", "ACTIVE"}, {"TURB", "TRIP"}, {"EHC", "FAIL"}, {"RHR", "A"}};
        windowCount = spec.length;
        for (int i = 0; i < spec.length; i++) {
            int[] s = spec[i];
            BlockPos at = blockAt(s[0], s[1]);
            PanelComponent window = PanelOps.placeDirect(level, at, s[2], s[3], ComponentTypes.ANNUNCIATOR, Footprint.of(s[4], s[5]));
            if (window == null) throw new IllegalStateException("window " + s[4] + "x" + s[5] + " did not fit");
            AnnunciatorData data = (AnnunciatorData) window.data();
            data.line1 = text[i][0];
            data.line2 = text[i].length > 1 ? text[i][1] : "";
            data.line3 = text[i].length > 2 ? text[i][2] : "";
            data.line4 = text[i].length > 3 ? text[i][3] : "";
            data.color = i % 3 == 1 ? 0xE02020 : i % 3 == 2 ? 0x30C030 : 0xFFB000;
            window.touch();
            OWNERS[i] = at;
            IDS[i] = window.id();
        }
        for (int row = 0; row < 2; row++) for (int col = 0; col < 3; col++) {
            if (level.getBlockEntity(blockAt(col, row)) instanceof PanelBlockEntity be) be.syncFull();
        }
    }

    private static void valve(ServerLevel level, BlockPos root, String name) {
        var block = BwrBlocks.MSIV.get();
        var state = block.placementState().setValue(MainSteamIsolationValveBlock.FACING, Direction.NORTH);
        level.setBlock(root, state, 3);
        block.setPlacedBy(level, root, state, null, new ItemStack(block));
        MachineNames.setName(level.getBlockEntity(root), name);
    }
}
