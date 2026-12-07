package dev.bwr.mod.devtest;

import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity.FailMode;
import dev.bwr.mod.water.ShownPosition;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.Set;

/**
 * What the clients are told of a Motor-Operated Water Valve's position, for the drum of its valve limit switch box: in steps of
 * 2.5 % while it strokes, exactly where it stops, once after a load; that the picture a client makes of it follows the stroke
 * evenly and ends at the valve's own position; and that none of it is saved (the save's keys are the ones it always had).
 *
 * <p>Unlike {@link WaterValveTests} these let real ticks pass, in a loaded chunk: it is the valve's ticker that tells the
 * clients. There is no client here, so "the clients were told" is {@link MotorOperatedWaterValveBlockEntity#toldClients()}
 * (set as the update is queued) and the client's picture is the same {@link ShownPosition} a client keeps, fed those values.
 */
@GameTestHolder("bwrcavity")
@PrefixGameTestTemplate(false)
public final class WaterValveSyncTests {
    private WaterValveSyncTests() {
    }

    private static final double STEP = MotorOperatedWaterValveBlockEntity.SHOWN_STEP;
    private static final Set<String> SAVED_KEYS = Set.of("EnergyFe", "Target", "Position", "FailMode", "Redstone", "id", "x", "y", "z");

    private static ShownPosition picture() {
        return new ShownPosition(MotorOperatedWaterValveBlockEntity.STROKE_TICKS, MotorOperatedWaterValveBlockEntity.SHOWN_RUN_TICKS_MAX);
    }

    private static double sent(GameTestHelper h, MotorOperatedWaterValveBlockEntity v) {
        var tag = v.getUpdateTag(h.getLevel().registryAccess());
        h.assertTrue(tag.getAllKeys().equals(Set.of("Position")), "a client is sent the position and nothing else: " + tag.getAllKeys());
        return tag.getDouble("Position");
    }

    /**
     * The clients' side of one valve, checked every tick once {@link #start} was called: the clients are never more than a step
     * behind, and the picture made of what they were told never runs back or ahead of the valve.
     */
    private static final class Watch {
        final ShownPosition client = picture();
        MotorOperatedWaterValveBlockEntity valve;
        boolean opening;
        double told, drawn;
        int tells;

        void start(MotorOperatedWaterValveBlockEntity v, boolean opens) {
            valve = v;
            opening = opens;
            told = drawn = v.toldClients();
            client.set(told);
            tells = 0;
        }

        void tick(GameTestHelper h) {
            if (valve == null) return;
            long now = h.getLevel().getGameTime();
            double position = valve.position(), heard = valve.toldClients();
            h.assertTrue(!Double.isNaN(heard) && Math.abs(position - heard) <= STEP + 1.0e-9,
                    "the clients are never more than a step behind: valve " + position + ", told " + heard);
            if (heard != told) {
                h.assertTrue(opening ? heard > told : heard < told, "told the way the valve goes: " + told + " then " + heard);
                h.assertTrue(Math.abs(heard - told) <= STEP + 1.0e-9, "told a step at a time: " + told + " then " + heard);
                told = heard;
                tells++;
                client.moveTo(heard, now);
            }
            double now_drawn = client.at(now, 0);
            h.assertTrue(opening ? now_drawn >= drawn - 1.0e-12 : now_drawn <= drawn + 1.0e-12, "the drum never runs back: " + drawn + " then " + now_drawn);
            h.assertTrue(opening ? now_drawn <= position + 1.0e-9 : now_drawn >= position - 1.0e-9, "the drum is never ahead of the valve: drawn " + now_drawn + ", valve " + position);
            h.assertTrue(Math.abs(position - now_drawn) <= 2 * STEP + 1.0e-9, "the drum is never two steps behind: drawn " + now_drawn + ", valve " + position);
            drawn = now_drawn;
        }
    }

    // Every delayed step of a test is registered up front, never from inside another: the test's schedule is not changed while it runs.

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 600)
    public static void theClientsAreToldAStrokeInStepsAndItsExactEnd(GameTestHelper h) {
        var l = h.getLevel();
        var at = h.absolutePos(new BlockPos(1, 1, 1));
        var v = WaterValveTests.valveAt(l, at, Direction.NORTH);
        h.assertTrue(v.toldClients() == 0.0 && sent(h, v) == 0.0, "a new valve is shut and its clients know: told " + v.toldClients());
        WaterValveTests.power(v, 20_000);
        v.setTarget(1.0);
        var w = new Watch();
        w.start(v, true);
        int[] tellsAtTheEnd = {0};
        h.onEachTick(() -> w.tick(h));
        h.runAfterDelay(200, () -> {
            double position = v.position();
            h.assertTrue(position > 0.45 && position < 0.55, "half way after ten seconds: " + position);
            h.assertTrue(w.tells >= 18 && w.tells <= 21, "told about every half second, not every tick: " + w.tells + " times in 200 ticks");
            h.assertTrue(w.drawn > 0.40 && w.drawn < position + 1.0e-9, "the drum is part turned in mid-stroke: " + w.drawn);
            h.assertTrue(Math.abs(sent(h, v) - position) < 1.0e-12, "a client that starts watching now is sent where the valve is");
        });
        h.runAfterDelay(430, () -> {
            h.assertTrue(v.position() == 1.0 && v.isOpen(), "wide open after the stroke: " + v.position());
            h.assertTrue(v.toldClients() == 1.0 && sent(h, v) == 1.0, "the clients were told exactly open: " + v.toldClients());
            h.assertTrue(w.tells >= 39 && w.tells <= 41, "a whole stroke is about forty updates: " + w.tells);
            h.assertTrue(w.client.at(l.getGameTime(), 0) == 1.0 && !w.client.moving(l.getGameTime()), "the drum ends at OPEN and stands still: " + w.drawn);
            tellsAtTheEnd[0] = w.tells;
        });
        h.runAfterDelay(490, () -> {
            h.assertTrue(tellsAtTheEnd[0] > 0 && w.tells == tellsAtTheEnd[0], "a valve at rest tells nothing: " + (w.tells - tellsAtTheEnd[0]) + " updates in 60 ticks");
            l.removeBlock(at, false);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 600)
    public static void theClientsAreToldAClosingStrokeAndItsExactEnd(GameTestHelper h) {
        var l = h.getLevel();
        var at = h.absolutePos(new BlockPos(1, 1, 1));
        var v = WaterValveTests.valveWith(l, at, 1.0, 1.0, 20_000, FailMode.AS_IS);
        h.assertTrue(Double.isNaN(v.toldClients()), "a valve just loaded has told nobody yet: " + v.toldClients());
        h.assertTrue(sent(h, v) == 1.0, "the chunk a client is sent carries the loaded position");
        var w = new Watch();
        h.onEachTick(() -> w.tick(h));
        h.runAfterDelay(3, () -> {
            h.assertTrue(v.toldClients() == 1.0, "a loaded valve tells its position once, at rest too: " + v.toldClients());
            v.setTarget(0.0);
            w.start(v, false);
        });
        h.runAfterDelay(433, () -> {
            h.assertTrue(v.position() == 0.0 && v.isClosed(), "shut after the stroke: " + v.position());
            h.assertTrue(v.toldClients() == 0.0 && sent(h, v) == 0.0, "the clients were told exactly shut: " + v.toldClients());
            h.assertTrue(w.tells >= 39 && w.tells <= 41, "a whole stroke is about forty updates: " + w.tells);
            h.assertTrue(w.client.at(l.getGameTime(), 0) == 0.0 && !w.client.moving(l.getGameTime()), "the drum ends at SHUT and stands still: " + w.drawn);
            l.removeBlock(at, false);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 400)
    public static void aValveThatStopsBetweenStepsTellsItsExactPosition(GameTestHelper h) {
        var l = h.getLevel();
        // a throttled valve: 31 % is not a multiple of the 2.5 % step
        var throttled = WaterValveTests.valveAt(l, h.absolutePos(new BlockPos(1, 1, 1)), Direction.NORTH);
        WaterValveTests.power(throttled, 20_000);
        throttled.setTarget(0.31);
        // one that runs out of power in mid-stroke: 5500 FE is 110 ticks, 27.5 %
        var starved = WaterValveTests.valveAt(l, h.absolutePos(new BlockPos(1, 1, 3)), Direction.EAST);
        WaterValveTests.power(starved, 5_500);
        starved.setTarget(1.0);
        // one with no power at all does not move, and tells nothing
        var dead = WaterValveTests.valveAt(l, h.absolutePos(new BlockPos(3, 1, 1)), Direction.NORTH);
        dead.setTarget(1.0);
        h.runAfterDelay(160, () -> {
            h.assertTrue(Math.abs(throttled.position() - 0.31) < 1.0e-9 && throttled.toldClients() == throttled.position(),
                    "a throttled valve's clients are told exactly where it stopped: valve " + throttled.position() + ", told " + throttled.toldClients());
            h.assertTrue(Math.abs(starved.position() - 0.275) < 1.0e-9 && starved.toldClients() == starved.position(),
                    "a valve that ran out of power tells exactly where it stopped: valve " + starved.position() + ", told " + starved.toldClients());
            h.assertTrue(dead.position() == 0.0 && dead.toldClients() == 0.0, "no power, no stroke, nothing told: " + dead.toldClients());
            // the drum of a throttled valve stands part turned: 31 % of a quarter turn
            var picture = picture();
            picture.set(throttled.toldClients());
            h.assertTrue(Math.abs(picture.at(l.getGameTime(), 0.5f) * 90.0 - 27.9) < 1.0e-6, "31 % open is 27.9 degrees of the drum");
            for (var v : new MotorOperatedWaterValveBlockEntity[] {throttled, starved, dead}) l.removeBlock(v.getBlockPos(), false);
            h.succeed();
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 400)
    public static void theSaveKeepsThePositionAndNothingOfTheClientsPicture(GameTestHelper h) {
        var l = h.getLevel();
        var at = h.absolutePos(new BlockPos(1, 1, 1));
        var v = WaterValveTests.valveAt(l, at, Direction.NORTH);
        WaterValveTests.power(v, 20_000);
        v.setTarget(1.0);
        MotorOperatedWaterValveBlockEntity[] back = {null};
        double[] saved_position = {0};
        h.runAfterDelay(100, () -> {
            // saved in mid-stroke, after the clients were told a few times
            double position = v.position();
            h.assertTrue(position > 0.2 && position < 0.3 && v.toldClients() > 0.0, "stroking, and the clients told: " + position + ", told " + v.toldClients());
            CompoundTag saved = v.saveWithFullMetadata(l.registryAccess());
            h.assertTrue(SAVED_KEYS.containsAll(saved.getAllKeys()), "the save has only the keys it always had: " + saved.getAllKeys());
            h.assertTrue(saved.getDouble("Position") == position && saved.getDouble("Target") == 1.0, "position and demand are saved: " + saved);
            back[0] = (MotorOperatedWaterValveBlockEntity) BlockEntity.loadStatic(at, v.getBlockState(), saved, l.registryAccess());
            l.removeBlockEntity(at);
            l.setBlockEntity(back[0]);
            saved_position[0] = position;
            h.assertTrue(back[0].position() == position && back[0].target() == 1.0, "the position loaded: " + back[0].position() + " for " + position);
            h.assertTrue(Double.isNaN(back[0].toldClients()) && sent(h, back[0]) == position, "what the clients were told is not saved; the chunk carries the position");
        });
        h.runAfterDelay(140, () -> {
            // it goes on from where it was, and its clients are told on
            var loaded = back[0];
            h.assertTrue(loaded != null, "the valve was saved and loaded");
            double position = saved_position[0], later = loaded.position();
            h.assertTrue(later > position + 0.08 && later < position + 0.11, "the loaded valve goes on with its stroke: " + position + " then " + later);
            h.assertTrue(Math.abs(later - loaded.toldClients()) <= STEP + 1.0e-9, "and its clients are told on: valve " + later + ", told " + loaded.toldClients());
            // a save from before this (no key of the clients' picture ever existed) and a bare one load as they did
            var old = new CompoundTag();
            old.putDouble("Position", 0.25);
            loaded.loadWithComponents(old, l.registryAccess());
            h.assertTrue(loaded.position() == 0.25 && loaded.target() == 0.0 && loaded.failMode() == FailMode.AS_IS && loaded.energy().getEnergyStored() == 0,
                    "an old save loads as it did: " + loaded.position());
            h.assertTrue(sent(h, loaded) == 0.25, "and a client is sent its position");
            l.removeBlock(at, false);
            h.succeed();
        });
    }

    /** The client's arithmetic alone: a value told in steps is run to at the stroke's own speed, a jump is caught up with. */
    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 100)
    public static void theDrawnPositionRunsEvenlyFromOneToldValueToTheNext(GameTestHelper h) {
        var p = picture();
        p.set(0.4);
        h.assertTrue(p.at(1000, 0) == 0.4 && !p.moving(1000) && p.target() == 0.4, "the first value is drawn at once");
        p.moveTo(0.425, 1000);
        h.assertTrue(p.at(1000, 0) == 0.4 && p.moving(1000), "a later value is run to, starting where the drawing is");
        h.assertTrue(Math.abs(p.at(1004, 0) - 0.41) < 1.0e-12 && Math.abs(p.at(1004, 0.5f) - 0.41125) < 1.0e-12,
                "at the stroke's own speed, a four-hundredth a tick, part ticks too: " + p.at(1004, 0.5f));
        // the next value arrives before the run is done: the new run starts from the drawn point, not the old value
        p.moveTo(0.45, 1008);
        h.assertTrue(Math.abs(p.at(1008, 0) - 0.42) < 1.0e-12 && Math.abs(p.at(1016, 0) - 0.44) < 1.0e-12, "runs join without a jump: " + p.at(1016, 0));
        h.assertTrue(p.at(1020, 0) == 0.45 && !p.moving(1020), "and end exactly on the value told");
        // a jump (saved data put into a valve, a chunk sent again) is caught up with in a second, not crawled to
        p.moveTo(1.0, 2000);
        h.assertTrue(Math.abs(p.at(2010, 0) - 0.725) < 1.0e-12 && p.at(2020, 0) == 1.0, "a jump takes twenty ticks: " + p.at(2010, 0));
        // closing runs the other way
        p.moveTo(0.975, 3000);
        h.assertTrue(Math.abs(p.at(3005, 0) - 0.9875) < 1.0e-12 && p.at(3010, 0) == 0.975, "closing: " + p.at(3005, 0));
        // the same value again is no run
        p.moveTo(0.975, 3100);
        h.assertTrue(!p.moving(3100) && p.at(3100, 0) == 0.975, "told the same value: nothing moves");
        // a clock that went back ends the run instead of holding the drum
        p.moveTo(0.5, 4000);
        h.assertTrue(p.at(3990, 0) == 0.5, "a clock put back ends the run");
        h.succeed();
    }
}
