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
 * Client check of the annunciator box. Two boards: a small one with a 6x4 box (a few tiles set up and lit) and a wall with a 16x12 box
 * (tiles alarming: flashing, steady and ringing back). It takes pictures of both, a close up of the text, and the editor on each board
 * with a tile selected and another hovered. In the editor it picks every tile of the box with a ray through its centre on the real
 * screen, and on the small board, where the camera is closest, it reads the frame it just drew and measures where the selected tile's
 * face ends beside its white outline. Pictures: {@code annunciator-tile-rect-6x4.png}, {@code annunciator-grid-alarms.png},
 * {@code -closeup.png}, {@code -editor.png}, {@code annunciator-tile-outline-closeup.png}. Then (alpha.66) it presses the editor's Mode button: a
 * flashing tile becomes SILENT and keeps flashing, a steady one becomes an INDICATOR, a plain steady light ({@code annunciator-modes-editor.png});
 * and it takes a close up of a classic control switch whose lamps are engraved CLOSE (red, lit) and OPEN (green, dark)
 * ({@code switch-lamp-close-open.png}), and of the GE and the Westinghouse switch, whose target flag is engraved CLOSE while red and
 * OPEN while green ({@code switch-flag-close-open-ge.png}, {@code -westinghouse.png}). Run with {@code -Dbwr.gridClientCheck=true}
 * (batch id {@code anngrid}). Not in ordinary play.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class GridClientCheck {
    private static final BlockPos BOARD = new BlockPos(7500, 127, 7500);
    /** The big box's wall starts this many blocks west of the small board (not joined to it). */
    private static final int BIG_COL = 6;
    private static int legendRebuildsBeforeEdit;
    private static final String[] NAMES = {"annunciator-tile-rect-6x4", "annunciator-grid-alarms", "annunciator-grid-closeup", "annunciator-grid-editor",
            "annunciator-tile-outline-closeup", "annunciator-modes-editor", "switch-lamp-close-open",
            "switch-flag-close-open-ge", "switch-flag-close-open-westinghouse", "switch-valve-lamps", "switch-valve-flag-ge"};
    private static boolean started, built, requested;
    private static volatile Throwable buildFailure;
    private static int age, joined, stage, wait;
    private static int bigId, smallId;
    private static String measured = "";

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

    private static void openEditor(Minecraft mc, BlockPos at) {
        var server = mc.getSingleplayerServer();
        var uuid = mc.player.getUUID();
        server.execute(() -> {
            var player = server.getPlayerList().getPlayer(uuid);
            if (!PanelEditorOps.open(player, at)) throw new IllegalStateException("the editor did not open");
        });
    }

    /** The box {@code id} of the block {@code at} in the open editor, after every one of its tiles was picked through the middle of its face. */
    private static EditorView.Window pickAll(EditorScreen screen, BlockPos at, int id, int tiles) {
        EditorView view = screen.view();
        EditorView.Window box = null;
        for (var window : view.windows) if (window.component().id() == id && window.ownerPos().equals(at)) box = window;
        if (box == null) throw new AssertionError("the box is not in the view");
        if (box.tiles() != tiles) throw new AssertionError("the box has " + box.tiles() + " tiles, not " + tiles);
        int wrong = 0;
        for (int tile = 0; tile < tiles; tile++) {
            double[] r = view.tileRect(box, tile, 0);
            if (r == null || r[0] < screen.width / 4.0 - 40 || r[2] > screen.width || r[1] < 0 || r[3] > screen.height) throw new AssertionError("tile " + tile + " is off screen");
            var pick = view.pickTile((r[0] + r[2]) / 2, (r[1] + r[3]) / 2);
            if (pick == null || pick.window() != box || pick.tile() != tile) { wrong++; if (wrong <= 6) LogUtils.getLogger().info("GRID CLIENT CHECK wrong tile {} picked {} {}", tile, pick == null ? null : pick.tile(), pick == null ? null : pick.window().component().type().id()); }
        }
        if (wrong != 0) throw new AssertionError(wrong + " of " + tiles + " tiles were not picked at their own centre");
        return box;
    }

    /** Clicks {@code tile} the real way (it must become the selection) and points the mouse at {@code hover}. */
    private static void selectAndHover(EditorScreen screen, EditorView.Window box, int tile, int hover) {
        EditorView view = screen.view();
        double[] r = view.tileRect(box, tile, 0);
        screen.mouseClicked((r[0] + r[2]) / 2, (r[1] + r[3]) / 2, 0);
        if (screen.selected() == null || screen.selectedTile() != tile) throw new AssertionError("the click did not select tile " + tile + ": " + screen.selectedTile());
        screen.showTab(0);
        double[] h = view.tileRect(box, hover, 0);
        screen.pointAt((h[0] + h[2]) / 2, (h[1] + h[3]) / 2);
    }

    private static void step() throws IOException {
        Minecraft mc = Minecraft.getInstance();
        if (buildFailure != null) throw new IllegalStateException("Grid showcase build failed", buildFailure);
        if (++age > 6000) throw new IllegalStateException("Grid client check timed out at stage " + stage);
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
        if (!built || !(mc.level.getBlockEntity(blockAt(BIG_COL)) instanceof PanelBlockEntity)
                || !(mc.level.getBlockEntity(blockAt(0)) instanceof PanelBlockEntity)) return;
        mc.player.setDeltaMovement(Vec3.ZERO);
        wait++;
        Path directory = mc.gameDirectory.toPath().resolve("grid-client-check");
        Files.createDirectories(directory);
        // cells run west (to the right of a player who looks south at the boards): a box at cell 0 starts at its block's east edge
        double smallX = blockAt(0).getX() + 1 - 9 / 16.0;       // the middle of the 6x4 box (18 x 8 cells)
        double bigX = blockAt(BIG_COL).getX() + 1 - 1.5;        // the middle of the 16x12 box (48 x 24 cells)
        if (stage == 0) {            // the 6x4 box, a few tiles lit, close
            mc.options.hideGui = true;
            if (wait == 1) teleport(mc, smallX, 127.75 - 1.62, BOARD.getZ() - 0.95);
            if (wait < 60) return;
            shoot(mc, directory, 0);
            stage = 1;
            wait = 0;
        } else if (stage == 1) {     // the 16x12 box with tiles alarming
            if (wait == 1) teleport(mc, bigX, 127.25 - 1.62, BOARD.getZ() - 2.5);
            if (wait < 60) return;
            shoot(mc, directory, 1);
            stage = 2;
            wait = 0;
        } else if (stage == 2) {     // close up of the text
            if (wait == 1) teleport(mc, blockAt(BIG_COL).getX() + 1 - 0.55, 127.62 - 1.62, BOARD.getZ() - 0.7);
            if (wait < 60) return;
            shoot(mc, directory, 2);
            stage = 3;
            wait = 0;
        } else if (stage == 3) {     // the editor on the wall, a tile selected
            mc.options.hideGui = false;
            if (wait == 1) {
                teleport(mc, blockAt(BIG_COL).getX() + 0.5, 126.3, BOARD.getZ() - 1.4);
                openEditor(mc, blockAt(BIG_COL));
            }
            if (!(mc.screen instanceof EditorScreen screen)) {
                if (wait > 300) throw new AssertionError("The editor screen is not open: " + mc.screen);
                return;
            }
            if (!screen.ready() || wait < 80) return;
            EditorView.Window big = pickAll(screen, blockAt(BIG_COL), bigId, 16 * 12);
            // click tile row 3, column 5 the real way: it is selected, and the settings column edits that tile
            selectAndHover(screen, big, 2 * 16 + 4, 3 * 16 + 9);
            stage = 4;
            wait = 0;
        } else if (stage == 4) {
            if (wait < 30) return;
            shootScreen(mc, directory, 3).close();
            if (mc.screen != null) mc.screen.onClose();
            stage = 5;
            wait = 0;
        } else if (stage == 5) {     // the editor on the small board: the camera is as close as it comes, so a raised tile shifts most
            if (wait == 20) {
                teleport(mc, blockAt(0).getX() + 0.5, 126.3, BOARD.getZ() - 1.4);
            }
            if (wait == 40) openEditor(mc, blockAt(0));
            if (wait < 41) return;
            if (!(mc.screen instanceof EditorScreen screen)) {
                if (wait > 340) throw new AssertionError("The editor screen is not open on the small board: " + mc.screen);
                return;
            }
            if (!screen.ready() || wait < 120) return;
            EditorView.Window small = pickAll(screen, blockAt(0), smallId, 24);
            // tile row 3, column 1 is set up, dark, and far from the middle of the screen; the mouse is on row 4, column 5 (blank)
            selectAndHover(screen, small, SELECTED, 3 * 6 + 4);
            stage = 6;
            wait = 0;
        } else if (stage == 6) {
            if (wait < 30) return;
            EditorScreen screen = (EditorScreen) mc.screen;
            EditorView.Window small = screen.selected();
            try (var image = shootScreen(mc, directory, 4)) {
                measured = measure(image, screen, small);
            }
            // the rest is done from 9 blocks away, out of arm's reach: only the open editor lets the tiles be changed from there
            teleport(mc, blockAt(0).getX() + 0.5, 126.3, BOARD.getZ() - 9.5);
            stage = 7;
            wait = 0;
        } else if (stage == 7) {     // going back to a tile shows what it holds, and the next edit does not wipe the one before
            EditorScreen screen = (EditorScreen) mc.screen;
            if (screen == null) throw new AssertionError("the editor closed when the player stepped back");
            if (wait == 30) {
                legendRebuildsBeforeEdit = dev.bwr.mod.panel.client.PanelRenderer.debugLegendRebuilds();
                screen.select(screen.selected(), EDITED);
                screen.type("Line1", "HI LEVEL");
                screen.select(screen.selected(), EDITED + 1);   // leaving the tile sends its edit
                screen.select(screen.selected(), EDITED);       // and straight back, before the server has answered
            }
            if (wait == 70) {
                if (!"HI LEVEL".equals(clientTile(mc).line1)) throw new AssertionError("the edit did not arrive: " + clientTile(mc).line1);
                // The words are on the client; they must also be on the tile. The box's lettering is drawn from a buffer captured once,
                // so an edit has to make the block capture it again (owner's report, 2026-12-08: typed words never appeared).
                if (dev.bwr.mod.panel.client.PanelRenderer.debugLegendRebuilds() == legendRebuildsBeforeEdit) {
                    throw new AssertionError("the edit arrived but the box's lettering was not drawn again: the tile still shows what it showed before");
                }
                if (!"HI LEVEL".equals(fieldText(screen, "Line1"))) throw new AssertionError("back on the tile, line 1 shows the old text: '" + fieldText(screen, "Line1") + "'");
                screen.type("Line2", "ALARM");
                screen.select(screen.selected(), EDITED + 1);
            }
            if (wait == 110) {
                AnnunciatorData t = clientTile(mc);
                if (!"HI LEVEL".equals(t.line1) || !"ALARM".equals(t.line2)) throw new AssertionError("the second edit wiped the first: '" + t.line1 + "' / '" + t.line2 + "'");
                screen.select(screen.selected(), EDITED);
                if (!"HI LEVEL".equals(fieldText(screen, "Line1")) || !"ALARM".equals(fieldText(screen, "Line2"))) throw new AssertionError("the tile's fields are stale");
                // an edit that was typed and not sent, then Esc: it is sent before the editor's session ends
                screen.type("Line3", "TRIP");
                screen.onClose();
                stage = 8;
                wait = 0;
            }
        } else if (stage == 8) {
            if (wait < 40) return;
            AnnunciatorData t = clientTile(mc);
            if (!"TRIP".equals(t.line3) || !"HI LEVEL".equals(t.line1) || !"ALARM".equals(t.line2)) throw new AssertionError("the edit typed before Esc was lost: '" + t.line1 + "' / '" + t.line2 + "' / '" + t.line3 + "'");
            stage = 9;
            wait = 0;
        } else if (stage == 9) {     // the window modes (alpha.66): the editor's Mode button on the small board
            if (wait == 20) teleport(mc, blockAt(0).getX() + 0.5, 126.3, BOARD.getZ() - 1.4);
            if (wait == 40) openEditor(mc, blockAt(0));
            if (wait < 41) return;
            if (!(mc.screen instanceof EditorScreen screen)) {
                if (wait > 340) throw new AssertionError("The editor screen did not open again on the small board: " + mc.screen);
                return;
            }
            if (!screen.ready() || wait < 120) return;
            // the flashing tile, made SILENT with one press of its Mode button: the button sends the ordinary tile edit at once
            screen.select(smallWindow(screen), SILENT_TILE);
            screen.showTab(0);
            pressMode(screen, 1);
            stage = 10;
            wait = 0;
        } else if (stage == 10) {
            if (wait < 40) return;
            EditorScreen screen = (EditorScreen) mc.screen;
            AnnunciatorData quiet = smallTile(mc, SILENT_TILE);
            if (!AnnunciatorData.MODE_SILENT.equals(quiet.mode) || quiet.logic.state() != dev.bwr.mod.panel.component.AnnunciatorLogic.State.ALARM)
                throw new AssertionError("the Mode button did not make the flashing tile SILENT and keep it flashing: " + quiet.mode + " / " + quiet.logic.state());
            // the steady (acknowledged, still true) tile, two presses: ALARM -> SILENT -> INDICATOR, a plain light that is simply lit
            screen.select(smallWindow(screen), INDICATOR_TILE);
            screen.showTab(0);
            pressMode(screen, 2);
            stage = 11;
            wait = 0;
        } else if (stage == 11) {
            if (wait < 40) return;
            EditorScreen screen = (EditorScreen) mc.screen;
            AnnunciatorData lamp = smallTile(mc, INDICATOR_TILE);
            if (!AnnunciatorData.MODE_INDICATOR.equals(lamp.mode) || lamp.logic.state() != dev.bwr.mod.panel.component.AnnunciatorLogic.State.NORMAL
                    || lamp.logic.display() != dev.bwr.mod.panel.component.AnnunciatorLogic.Display.STEADY)
                throw new AssertionError("the tile made an INDICATOR is not a steady plain light: " + lamp.mode + " / " + lamp.logic.state() + " / " + lamp.logic.display());
            // back on the silent tile: its column shows the mode it holds
            screen.select(smallWindow(screen), SILENT_TILE);
            screen.showTab(0);
            if (!AnnunciatorData.MODE_SILENT.equals(fieldText(screen, "Mode"))) throw new AssertionError("the column does not show the tile's mode: " + fieldText(screen, "Mode"));
            stage = 12;
            wait = 0;
        } else if (stage == 12) {
            if (wait < 30) return;
            EditorScreen screen = (EditorScreen) mc.screen;
            String label = modeButton(screen).getMessage().getString();
            if (!label.contains(net.minecraft.network.chat.Component.translatable("component.bwr.option.Mode.silent").getString()))
                throw new AssertionError("the Mode button does not read Silent: " + label);
            shootScreen(mc, directory, 5).close();
            screen.onClose();
            stage = 13;
            wait = 0;
        } else if (stage == 13) {    // the control switch's own lamps, engraved CLOSE (red, lit) and OPEN (green, dark), close up
            mc.options.hideGui = true;
            if (wait == 10) teleport(mc, blockAt(SWITCH_COL).getX() + 0.5, 127.62 - 1.62, BOARD.getZ() + 0.75 - 0.95);
            if (wait < 80) return;
            shoot(mc, directory, 6);
            stage = 14;
            wait = 0;
        } else if (stage == 14 || stage == 15) {   // the GE, then the Westinghouse target flags: green OPEN on the left, red CLOSE on the right
            int red = stage == 14 ? GE_RED_COL : W2_RED_COL;
            if (wait == 10) teleport(mc, blockAt(red).getX() + 1.0, 127.66 - 1.62, BOARD.getZ() + 0.75 - 0.8);
            if (wait < 80) return;
            shoot(mc, directory, stage == 14 ? 7 : 8);
            stage++;
            wait = 0;
        } else if (stage == 16) {    // a VALVE switch, classic: red lamp lit reads OPEN, green CLOSED
            if (wait == 10) teleport(mc, blockAt(VALVE_COL).getX() + 0.5, 127.62 - 1.62, BOARD.getZ() + 0.75 - 0.95);
            if (wait < 80) return;
            shoot(mc, directory, 9);
            stage = 17;
            wait = 0;
        } else if (stage == 17) {    // VALVE switches, GE: green flag CLOSED on the left, red flag OPEN on the right
            if (wait == 10) teleport(mc, blockAt(VALVE_GE_RED_COL).getX() + 1.0, 127.66 - 1.62, BOARD.getZ() + 0.75 - 0.8);
            if (wait < 80) return;
            shoot(mc, directory, 10);
            LogUtils.getLogger().info("GRID CLIENT CHECK PASS: 192 and 24 tiles picked at their centres, the selected tile's outline is on its face ({}), a tile gone back to shows its text and keeps it, an edit typed before Esc is kept from 9 blocks away, the Mode button made a flashing tile SILENT and a lit one an INDICATOR, {} pictures", measured, NAMES.length);
            stage = 18;
            BatchCheck.stop(mc);
        }
    }

    /** Tile row 2, column 3 of the small box: a new alarm, flashing ("SRV OPEN"); the check makes it SILENT in the editor. */
    private static final int SILENT_TILE = 8;
    /** Tile row 1, column 1 of the small box: acknowledged and still true, steady ("RPV LEVEL LOW"); the check makes it an INDICATOR. */
    private static final int INDICATOR_TILE = 0;
    /** The block, east of the small board and not joined to it, that holds the classic control switch of the lamp close up. */
    private static final int SWITCH_COL = -3;
    /** The blocks of the target flag close ups: each style's red (CLOSE) switch, its green (OPEN) one the next block east, on the left. */
    private static final int GE_RED_COL = -5;
    private static final int W2_RED_COL = -8;
    /** The classic VALVE switch of the valve lamp close up, and the GE valve pair (red on this block, green the next block east). */
    private static final int VALVE_COL = -11;
    private static final int VALVE_GE_RED_COL = -13;

    /** A breaker control switch of a baked look on block {@code col}, its red ({@code redLit}) or green lamp input lit, so its flag is that colour. */
    private static void flagSwitch(ServerLevel level, int col, String style, boolean redLit) {
        flagSwitch(level, col, style, redLit, dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_BREAKER);
    }

    private static void flagSwitch(ServerLevel level, int col, String style, boolean redLit, String device) {
        level.setBlock(blockAt(col), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH), 3);
        PanelComponent sw = PanelOps.placeDirect(level, blockAt(col), 2, 0, ComponentTypes.CONTROL_SWITCH, Footprint.of(12, 16));
        if (sw == null) throw new IllegalStateException("the " + style + " control switch did not fit");
        var d = (dev.bwr.mod.panel.component.ControlSwitchData) sw.data();
        d.style = style;
        d.variant = "pistol";
        d.device = device;
        if (dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_VALVE.equals(device)) {
            d.redText = "OPEN";
            d.greenText = "CLOSED";
        }
        boolean valve = dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_VALVE.equals(device);
        d.openText = "CLOSE";
        d.closeText = valve ? "OPEN" : "TRIP";
        sw.setLabel(valve ? (redLit ? "MOV-F001" : "MOV-F002") : redLit ? "BKR 52-1" : "BKR 52-2");
        sw.setSource(redLit ? 0 : 1, dev.bwr.mod.panel.component.InputSources.constant(1));
        PanelBlockEntity be = (PanelBlockEntity) level.getBlockEntity(blockAt(col));
        be.resample(sw, true);
        sw.touch();
        be.syncFull();
    }

    private static EditorView.Window smallWindow(EditorScreen screen) {
        for (var window : screen.view().windows) if (window.component().id() == smallId && window.ownerPos().equals(blockAt(0))) return window;
        throw new AssertionError("the small box is not in the view");
    }

    private static AnnunciatorData smallTile(Minecraft mc, int tile) {
        var be = (PanelBlockEntity) mc.level.getBlockEntity(blockAt(0));
        return ((AnnunciatorData) be.component(smallId).data()).tile(tile);
    }

    /** The settings column's Mode button (the only button whose message carries the Mode label). */
    private static net.minecraft.client.gui.components.CycleButton<?> modeButton(EditorScreen screen) {
        String label = net.minecraft.network.chat.Component.translatable("component.bwr.field.ann_mode").getString();
        for (var child : screen.children()) {
            if (child instanceof net.minecraft.client.gui.components.CycleButton<?> button && button.getMessage().getString().startsWith(label)) return button;
        }
        throw new AssertionError("the settings column has no Mode button");
    }

    /** Presses the Mode button {@code times} times, as a click does: each press cycles the value and sends the tile edit. */
    private static void pressMode(EditorScreen screen, int times) {
        for (int i = 0; i < times; i++) modeButton(screen).onPress();
    }

    /** Tile row 4, column 2 of the small box: blank; the check types its lines in the editor. */
    private static final int EDITED = 3 * 6 + 1;

    private static AnnunciatorData clientTile(Minecraft mc) {
        var be = (PanelBlockEntity) mc.level.getBlockEntity(blockAt(0));
        return ((AnnunciatorData) be.component(smallId).data()).tile(EDITED);
    }

    private static String fieldText(EditorScreen screen, String key) {
        for (var row : screen.config().fields) if (row.field.key().equals(key)) return row.text;
        throw new AssertionError("no field " + key);
    }

    /** Tile row 3, column 1 of the small box: set up amber, fed a signal below its setpoint, so it is dark and has no flag. */
    private static final int SELECTED = 2 * 6;

    private static boolean white(int abgr) {
        return (abgr & 0xFF) > 235 && (abgr >> 8 & 0xFF) > 235 && (abgr >> 16 & 0xFF) > 235;
    }

    /** The amber face (plain, or under the selection's pale veil): clearly more red than blue. The frame, the gaps and blank tiles are grey. */
    private static boolean face(int abgr) {
        return (abgr & 0xFF) - (abgr >> 16 & 0xFF) > 50 && (abgr & 0xFF) > 90;
    }

    /**
     * Reads the frame: from a point on the selected tile's face, walks to each of the four sides and finds the last pixel that is the amber face
     * or the white border. That is where the tile ends on the screen as the game drew it. The border must end there too (its outer edge is the edge
     * of the face): on the two sides away from the middle of the screen exactly, to the pixel the GUI can address (a GUI pixel is two of the
     * window's); on the two sides toward the middle the tile's own side wall (the same amber, a few pixels in this perspective) may follow.
     */
    private static String measure(com.mojang.blaze3d.platform.NativeImage image, EditorScreen screen, EditorView.Window box) {
        double[] r = screen.view().tileRect(box, SELECTED, screen.view().outlineLift(box));
        double g = (double) image.getWidth() / screen.width;
        int left = (int) Math.round(Math.round(r[0]) * g), top = (int) Math.round(Math.round(r[1]) * g);
        int right = (int) Math.round(Math.round(r[2]) * g), bottom = (int) Math.round(Math.round(r[3]) * g);   // the border covers [left, right) x [top, bottom)
        int w = right - left, h = bottom - top;
        if (w < 60 || h < 40) throw new AssertionError("the selected tile is only " + w + " x " + h + " pixels: not a close up");
        // the border is there, white, 2 GUI pixels thick, on all four sides
        int t = (int) Math.round(2 * g);
        int midX = left + w / 2, midY = top + h / 2;
        int[][] border = {{left + t / 2, midY}, {right - 1 - t / 2, midY}, {midX, top + t / 2}, {midX, bottom - 1 - t / 2}};
        for (int[] p : border) {
            if (!white(image.getPixelRGBA(p[0], p[1]))) throw new AssertionError("no white border at " + p[0] + "," + p[1] + ": " + Integer.toHexString(image.getPixelRGBA(p[0], p[1])));
        }
        // walk along a row and a column that hold no lettering: an eighth in from the bottom, and from the left
        int rowY = bottom - 1 - t - Math.max(2, h / 8), colX = left + t + Math.max(2, w / 12);
        if (!face(image.getPixelRGBA(colX, rowY))) throw new AssertionError("the start point is not on the amber face: " + Integer.toHexString(image.getPixelRGBA(colX, rowY)));
        int faceLeft = colX, faceRight = colX, faceTop = rowY, faceBottom = rowY;
        while (faceLeft > 0 && (face(image.getPixelRGBA(faceLeft - 1, rowY)) || white(image.getPixelRGBA(faceLeft - 1, rowY)))) faceLeft--;
        while (faceRight < image.getWidth() - 1 && (face(image.getPixelRGBA(faceRight + 1, rowY)) || white(image.getPixelRGBA(faceRight + 1, rowY)))) faceRight++;
        while (faceTop > 0 && (face(image.getPixelRGBA(colX, faceTop - 1)) || white(image.getPixelRGBA(colX, faceTop - 1)))) faceTop--;
        while (faceBottom < image.getHeight() - 1 && (face(image.getPixelRGBA(colX, faceBottom + 1)) || white(image.getPixelRGBA(colX, faceBottom + 1)))) faceBottom++;
        // how far the tile drawn goes past the border on each side (window pixels; negative: the border goes past the tile)
        int dl = left - faceLeft, dr = faceRight - (right - 1), dt = top - faceTop, db = faceBottom - (bottom - 1);
        boolean rightOfMiddle = (r[0] + r[2]) / 2 > screen.width / 2.0, belowMiddle = (r[1] + r[3]) / 2 > screen.height / 2.0;
        int farX = rightOfMiddle ? dr : dl, farY = belowMiddle ? db : dt, nearX = rightOfMiddle ? dl : dr, nearY = belowMiddle ? dt : db;
        String text = "tile " + w + "x" + h + " px; drawn tile past the border: left " + dl + ", right " + dr + ", top " + dt + ", bottom " + db + " px";
        LogUtils.getLogger().info("GRID CLIENT CHECK outline: {} (the far sides are {} and {})", text, rightOfMiddle ? "right" : "left", belowMiddle ? "bottom" : "top");
        int tolerance = (int) Math.ceil(g);
        if (Math.abs(farX) > tolerance || Math.abs(farY) > tolerance) throw new AssertionError("the outline is not on the tile's far edges: " + text);
        if (nearX < -tolerance || nearY < -tolerance || nearX > tolerance + 6 || nearY > tolerance + 6) throw new AssertionError("the outline is not on the tile's near edges: " + text);
        return text;
    }

    /**
     * A picture of the editor: the frame the window really showed, as the player sees it. The supersampled picture the other shots save is
     * drawn again at 1920 x 1080 whatever the window measures, which moves the world under the screen's own drawing (the outline) by a few
     * pixels when the window is another shape; that would make this picture useless for judging where the outline sits.
     */
    private static com.mojang.blaze3d.platform.NativeImage shootScreen(Minecraft mc, Path directory, int index) throws IOException {
        var image = CheckShots.saveKeeping(mc, directory.resolve(NAMES[index] + ".png"));
        image.writeToFile(directory.resolve(NAMES[index] + ".png"));
        LogUtils.getLogger().info("GRID CLIENT CHECK picture {} {}x{} (the window's own frame)", NAMES[index], image.getWidth(), image.getHeight());
        return image;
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

    private static void setUp(AnnunciatorData t, String[] text, int color) {
        t.line1 = text[0];
        t.line2 = text.length > 1 ? text[1] : "";
        t.line3 = text.length > 2 ? text[2] : "";
        t.line4 = text.length > 3 ? text[3] : "";
        t.color = color;
    }

    private static void build(ServerLevel level) {
        for (BlockPos pos : BlockPos.betweenClosed(new BlockPos(7485, 121, 7485), new BlockPos(7515, 121, 7510)))
            level.setBlock(pos, Blocks.SMOOTH_STONE.defaultBlockState(), 2);
        // the small board: two blocks side by side; the wall: three wide and two tall, some way west
        for (int col = 0; col < 2; col++)
            level.setBlock(blockAt(col), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                    .setValue(PanelBlock.FACING, Direction.NORTH), 3);
        for (int col = BIG_COL; col < BIG_COL + 3; col++)
            for (int row = 0; row < 2; row++)
                level.setBlock(blockAt(col).below(row), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState()
                        .setValue(PanelBlock.FACING, Direction.NORTH), 3);
        String[][] text = {
                {"RPV", "LEVEL", "LOW"}, {"MSL", "PRESS", "HIGH"}, {"RECIRC", "PUMP A", "TRIP"}, {"SRV", "OPEN"},
                {"CORE", "ISOLATION", "COOLING", "ACTIVE"}, {"TURB", "TRIP"}, {"EHC", "FAIL"}, {"RHR", "A", "RUN"},
                {"FW", "FLOW", "LOW"}, {"COND", "VAC", "LOW"}, {"APRM", "UPSCALE"}, {"SCRAM", "CH A"}};
        int[] colours = {0xFFB000, 0xE02020, 0x30C030, 0xFFFFFF};

        // the 6x4 box: six tiles set up; two steady, one flashing, three dark (one of them the tile the editor selects)
        PanelComponent small = put(level, blockAt(0), 0, 0, 6, 4);
        smallId = small.id();
        AnnunciatorData sd = (AnnunciatorData) small.data();
        int[] smallTiles = {0, 1, 3, 8, SELECTED, 17};
        for (int i = 0; i < smallTiles.length; i++) setUp(sd.tile(smallTiles[i]), text[i == 4 ? 8 : i], smallTiles[i] == SELECTED ? 0xFFB000 : colours[i % 4]);
        PanelBlockEntity smallBe = (PanelBlockEntity) level.getBlockEntity(blockAt(0));
        small.touch();
        for (int tile : smallTiles) smallBe.setInput(small, tile, 0.0);
        for (int tile : new int[] {0, 1}) smallBe.setInput(small, tile, 1.0);
        dev.bwr.mod.panel.component.AnnunciatorGroups.acknowledge(level, smallBe, 1);
        smallBe.setInput(small, 8, 1.0); // a new alarm: flashing

        PanelComponent big = put(level, blockAt(BIG_COL), 0, 0, 16, 12);
        bigId = big.id();
        AnnunciatorData d = (AnnunciatorData) big.data();
        int[] cols = {0, 1, 2, 3, 5, 6, 7, 8, 0, 1, 2, 3};
        int[] rows = {0, 0, 0, 0, 0, 0, 0, 0, 1, 1, 1, 1};
        for (int i = 0; i < text.length; i++) setUp(d.tile(cols[i], rows[i]), text[i], i % 4 == 1 ? 0xE02020 : i % 4 == 2 ? 0x30C030 : i % 4 == 3 ? 0xFFFFFF : 0xFFB000);
        // tile states: 0 and 1 acknowledged (steady), 2 in alarm (flashing), 5 ringing back; the rest at rest with a signal below the setpoint
        PanelBlockEntity be = (PanelBlockEntity) level.getBlockEntity(blockAt(BIG_COL));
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
        // the lamp close up: a classic control switch at its larger size, a breaker's (right CLOSE, left TRIP), its red lamp lit
        level.setBlock(blockAt(SWITCH_COL), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH), 3);
        PanelComponent sw = PanelOps.placeDirect(level, blockAt(SWITCH_COL), 2, 0, ComponentTypes.CONTROL_SWITCH, Footprint.of(12, 16));
        if (sw == null) throw new IllegalStateException("the control switch did not fit");
        var switchData = (dev.bwr.mod.panel.component.ControlSwitchData) sw.data();
        switchData.style = dev.bwr.mod.panel.component.PanelStyles.CLASSIC;
        switchData.variant = "pistol";
        switchData.redText = "CLOSED";
        switchData.greenText = "OPEN";
        switchData.openText = "CLOSE";
        switchData.closeText = "TRIP";
        sw.setLabel("BKR 52-1");
        sw.setSource(0, dev.bwr.mod.panel.component.InputSources.constant(1));
        PanelBlockEntity switchBe = (PanelBlockEntity) level.getBlockEntity(blockAt(SWITCH_COL));
        switchBe.resample(sw, true);
        sw.touch();
        switchBe.syncFull();
        flagSwitch(level, GE_RED_COL, dev.bwr.mod.panel.component.PanelStyles.GE, true);
        flagSwitch(level, GE_RED_COL - 1, dev.bwr.mod.panel.component.PanelStyles.GE, false);
        flagSwitch(level, W2_RED_COL, dev.bwr.mod.panel.component.PanelStyles.WESTINGHOUSE, true);
        flagSwitch(level, W2_RED_COL - 1, dev.bwr.mod.panel.component.PanelStyles.WESTINGHOUSE, false);
        flagSwitch(level, VALVE_COL, dev.bwr.mod.panel.component.PanelStyles.CLASSIC, true, dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_VALVE);
        flagSwitch(level, VALVE_GE_RED_COL, dev.bwr.mod.panel.component.PanelStyles.GE, true, dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_VALVE);
        flagSwitch(level, VALVE_GE_RED_COL - 1, dev.bwr.mod.panel.component.PanelStyles.GE, false, dev.bwr.mod.panel.component.ControlSwitchData.DEVICE_VALVE);
        for (int col = 0; col < 2; col++) ((PanelBlockEntity) level.getBlockEntity(blockAt(col))).syncFull();
        for (int col = BIG_COL; col < BIG_COL + 3; col++)
            for (int row = 0; row < 2; row++) ((PanelBlockEntity) level.getBlockEntity(blockAt(col).below(row))).syncFull();
    }
}
