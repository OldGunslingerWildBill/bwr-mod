package dev.bwr.mod.devtest;

import com.mojang.logging.LogUtils;
import dev.bwr.mod.BwrMod;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Runs several client checks one after another in ONE game launch (test harness only; nothing a player sees depends on it).
 *
 * <p>Every client check is switched on by a system property and does its own work from the title screen: it creates its
 * own flat world, drives the scene, saves its pictures, logs its verdict line and then asks the game to stop. This driver
 * does not change any of that. With {@code -Dbwr.checkBatch=id1,id2,...} (Gradle: {@code -PbwrCheckBatch=id1,id2,...}) it
 * switches the checks on one at a time: it sets one check's property, the check runs exactly as it does alone, and where
 * it used to stop the game it calls {@link #stop(Minecraft)} instead, which (in a batch) leaves the world, restores the
 * options file as the launch found it, switches that check's property off and moves to the next id. When the list is
 * done the game stops for real. Without the batch property {@link #stop(Minecraft)} is exactly {@code mc.stop()}.
 *
 * <p>Each check's own verdict line and pictures are unchanged. The driver adds one line per check,
 * {@code BATCH CHECK START id} and {@code BATCH CHECK END id}; a check that never ends within
 * {@code bwr.checkBatchTimeoutMin} minutes (default 40) gets {@code BATCH CHECK TIMEOUT id} and the batch goes on. A check
 * that crashes the whole game leaves no END line: the lane script (gates/run-client-batch.ps1) sees that, records the
 * crash for the first unfinished id and relaunches with the rest. A check that fails is told apart from one that passes by
 * its own PASS line, exactly as before.
 */
@EventBusSubscriber(modid = BwrMod.MOD_ID, value = Dist.CLIENT)
public final class BatchCheck {
    private BatchCheck() {}

    /** id to the system properties that switch that check on (the same ones its -Pbwr... Gradle property sets). */
    private static final Map<String, String[]> CHECKS = new LinkedHashMap<>();

    static {
        put("gui", "bwr.guiScreenCheck");
        put("blast", "bwr.accidentBlastClientCheck");
        put("cavity", "bwr.cavityCheck");
        put("rvu", "bwr.rvuCheck");
        put("bridge", "bwr.refuellingBridgeCheck");
        put("crane", "bwr.buildingCraneCheck");
        put("rpv", "bwr.rpvRemodelCheck");
        put("vessel", "bwr.vesselModelCheck");
        put("machine", "bwr.machineRenderCheck");
        put("vacuum", "bwr.vacuumShotsCheck");
        put("pipes", "bwr.pipeShots=a61");
        put("oilvalve", "bwr.oilValveShots");
        put("cooling", "bwr.coolingPanelCheck");
        put("aux", "bwr.turbineAuxCheck");
        put("shellhx", "bwr.shellExchangerCheck");
        put("rwcu", "bwr.rwcuClientCheck");
        put("power", "bwr.powerPanelCheck");
        put("suppression", "bwr.suppressionPanelCheck");
        put("pumppanel", "bwr.pumpPanelCheck");
        put("recirc", "bwr.recircRemodelCheck");
        put("hxmb", "bwr.hxMultiblockCheck");
        put("floodlight", "bwr.floodlightClientCheck");
        put("lamps", "bwr.lampClientCheck");
        put("rtg", "bwr.rtgClientCheck");
        put("largertg", "bwr.largeRtgClientCheck");
        put("breeding", "bwr.breedingClientCheck");
        put("thorium", "bwr.thoriumClientCheck");
        put("uranium", "bwr.uraniumClientCheck");
        put("pool", "bwr.spentFuelPoolCheck");
        put("radiation", "bwr.radiationClientCheck");
        put("networking", "bwr.networkingClientCheck");
        put("editor", "bwr.editorClientCheck");
        put("anngrid", "bwr.gridClientCheck");
        put("alpha", "bwr.alphaClientCheck");
        put("tank", "bwr.tankPanelCheck");
        put("shielding", "bwr.shieldingClientCheck");
        put("hall", "bwr.turbineHallCheck");
        put("keybind", "bwr.keybindClientCheck");
        put("panel", "bwr.panelClientCheck");
        put("containment", "bwr.containmentClientCheck");
        put("drycask", "bwr.caskClientCheck");
        put("a65models", "bwr.a65ModelsCheck");
        put("pipemon", "bwr.pipeMonitorCheck");
    }

    private static void put(String id, String... props) {
        CHECKS.put(id, props);
    }

    private static final String LIST = System.getProperty("bwr.checkBatch", "");
    private static final List<String> QUEUE = new ArrayList<>();

    static {
        for (String id : LIST.split(",")) {
            id = id.strip();
            if (!id.isEmpty()) QUEUE.add(id);
        }
    }

    private enum Phase { WAIT_TITLE, RUNNING, LEAVING, SETTLING, DONE }

    private static Phase phase = Phase.WAIT_TITLE;
    private static int index;
    private static int settle;
    private static long startedAtMillis;
    private static byte[] options;
    private static final long TIMEOUT_MILLIS = Long.getLong("bwr.checkBatchTimeoutMin", 40L) * 60_000L;

    /** True when the game was launched with a list of checks to run in turn. */
    public static boolean active() {
        return !QUEUE.isEmpty();
    }

    /**
     * What a check calls where it used to call {@code mc.stop()}: stops the game when it runs alone, and ends this check
     * of the batch (the next tick leaves the world and starts the next one) when it runs in a batch.
     */
    public static void stop(Minecraft mc) {
        if (!active()) {
            mc.stop();
            return;
        }
        if (phase != Phase.RUNNING) return;
        endCurrent("END");
    }

    private static void endCurrent(String how) {
        String id = QUEUE.get(index);
        for (String prop : CHECKS.get(id)) System.clearProperty(prop.split("=", 2)[0]);
        LogUtils.getLogger().info("BATCH CHECK {} {} after {} s", how, id, (System.currentTimeMillis() - startedAtMillis) / 1000);
        phase = Phase.LEAVING;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (!active() || phase == Phase.DONE) return;
        Minecraft mc = Minecraft.getInstance();
        switch (phase) {
            case WAIT_TITLE -> {
                // The first screen of a launch is normally the title screen, but the checks only ever needed "some screen".
                if (mc.level != null || mc.screen == null || mc.getOverlay() != null) return;
                if (options == null) options = readOptions(mc);
                if (index >= QUEUE.size()) {
                    finish(mc);
                    return;
                }
                String id = QUEUE.get(index);
                String[] props = CHECKS.get(id);
                if (props == null) throw new IllegalStateException("Unknown batch check id: " + id);
                restoreOptions(mc);
                for (String prop : props) {
                    String[] kv = prop.split("=", 2);
                    System.setProperty(kv[0], kv.length > 1 ? kv[1] : "true");
                }
                startedAtMillis = System.currentTimeMillis();
                LogUtils.getLogger().info("BATCH CHECK START {} ({} of {})", id, index + 1, QUEUE.size());
                phase = Phase.RUNNING;
            }
            case RUNNING -> {
                if (System.currentTimeMillis() - startedAtMillis > TIMEOUT_MILLIS) endCurrent("TIMEOUT");
            }
            case LEAVING -> {
                if (mc.level != null) {
                    mc.level.disconnect();
                    mc.disconnect(new TitleScreen());
                } else {
                    mc.setScreen(new TitleScreen());
                }
                settle = 0;
                phase = Phase.SETTLING;
            }
            case SETTLING -> {
                // Wait for the integrated server to be gone and the title screen to be back, then a few ticks more.
                if (mc.level != null || mc.getSingleplayerServer() != null || !(mc.screen instanceof TitleScreen)) {
                    if (mc.level == null && mc.getSingleplayerServer() == null && mc.screen == null) mc.setScreen(new TitleScreen());
                    return;
                }
                if (++settle < 40) return;
                index++;
                phase = Phase.WAIT_TITLE;
            }
            default -> { }
        }
    }

    private static void finish(Minecraft mc) {
        phase = Phase.DONE;
        LogUtils.getLogger().info("BATCH CHECK ALL DONE: {}", LIST);
        mc.stop();
    }

    private static Path optionsFile(Minecraft mc) {
        return mc.gameDirectory.toPath().resolve("options.txt");
    }

    /** The options file as the launch found it: every check then starts from the same settings, as a fresh launch does. */
    private static byte[] readOptions(Minecraft mc) {
        try {
            if (!Files.exists(optionsFile(mc))) mc.options.save();
            return Files.exists(optionsFile(mc)) ? Files.readAllBytes(optionsFile(mc)) : new byte[0];
        } catch (java.io.IOException e) {
            return new byte[0];
        }
    }

    private static void restoreOptions(Minecraft mc) {
        try {
            if (options != null && options.length > 0) {
                Files.write(optionsFile(mc), options);
                mc.options.load();
            }
        } catch (java.io.IOException e) {
            LogUtils.getLogger().warn("BATCH CHECK could not restore options.txt", e);
        }
        mc.options.hideGui = false;
    }
}
