package dev.bwr.mod.devtest;

import dev.bwr.mod.power.LubeOilPipeMonitorBlock;
import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.water.PipeProcessMonitorBlock;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;

/**
 * A pipe monitor nobody has read samples every IDLE_SAMPLE_TICKS (40), not every SAMPLE_TICKS (10): the "never watched" sentinel
 * must not be subtracted from the clock. After a read it samples at 10 until the watch window runs out, then at 40 again.
 * The monitors under test are detached (not in the world), so only this test drives their {@code serverTick}.
 */
@GameTestHolder("bwrcavity")
@PrefixGameTestTemplate(false)
public final class PipeMonitorIdleIntervalTests {
    private PipeMonitorIdleIntervalTests() {}

    private static final int UNREAD_TICKS = 85;
    private static final int READ_TICKS = 45;
    private static final int PAST_WATCH_TICKS = 100 + 25;
    private static final int AFTER_TICKS = 90;

    private static void run(GameTestHelper h, String what, Runnable tick, Runnable read, LongSupplier sampledAt) {
        var seen = new ArrayList<Long>();
        long[] t = {0};
        long[] last = {Long.MIN_VALUE};
        h.onEachTick(() -> {
            long n = t[0]++;
            tick.run();
            long s = sampledAt.getAsLong();
            if (s != last[0]) { last[0] = s; seen.add(s); }
            // phase edges: unread for UNREAD_TICKS, then one read, collect READ_TICKS, then wait out the watch window, then collect AFTER_TICKS
            if (n == UNREAD_TICKS) {
                check(h, what + " unread", seen, 40, 2);
                seen.clear();
                read.run();
                last[0] = sampledAt.getAsLong();
                seen.add(last[0]);
            } else if (n == UNREAD_TICKS + READ_TICKS) {
                check(h, what + " just read", seen, 10, 4);
                seen.clear();
            } else if (n == UNREAD_TICKS + READ_TICKS + PAST_WATCH_TICKS) {
                seen.clear();
                seen.add(sampledAt.getAsLong());
            } else if (n == UNREAD_TICKS + READ_TICKS + PAST_WATCH_TICKS + AFTER_TICKS) {
                check(h, what + " after the watch window", seen, 40, 2);
                h.succeed();
            }
        });
    }

    private static void check(GameTestHelper h, String what, List<Long> samples, long gap, int atLeast) {
        h.assertTrue(samples.size() >= atLeast, what + ": expected at least " + atLeast + " samples, got " + samples);
        for (int i = 1; i < samples.size(); i++)
            h.assertTrue(samples.get(i) - samples.get(i - 1) == gap, what + ": expected samples " + gap + " ticks apart, got " + samples);
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 500)
    public static void anUnreadWaterPipeMonitorSamplesEveryFortyTicksThenTenWhileReadThenFortyAgain(GameTestHelper h) {
        var l = h.getLevel();
        var at = h.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
        var state = BwrBlocks.PIPE_PROCESS_MONITOR.get().defaultBlockState().setValue(PipeProcessMonitorBlock.AXIS, Direction.Axis.X);
        var m = new PipeProcessMonitorBlockEntity(at, state);
        m.setLevel(l);
        run(h, "water monitor", m::serverTick, m::reading, m::sampledAtTick);
    }

    @GameTest(template = "empty", templateNamespace = "bwrcavity", timeoutTicks = 500)
    public static void anUnreadLubeOilMonitorSamplesEveryFortyTicksThenTenWhileReadThenFortyAgain(GameTestHelper h) {
        var l = h.getLevel();
        var at = h.absolutePos(new net.minecraft.core.BlockPos(1, 2, 1));
        var state = BwrBlocks.LUBE_OIL_PIPE_MONITOR.get().defaultBlockState().setValue(LubeOilPipeMonitorBlock.AXIS, Direction.Axis.X);
        var m = new LubeOilPipeMonitorBlockEntity(at, state);
        m.setLevel(l);
        run(h, "lube oil monitor", m::serverTick, m::reading, m::sampledAtTick);
    }
}
