package dev.bwr.mod.devtest;

import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.cask.CaskPadBlock;
import dev.bwr.mod.cask.CaskPayload;
import dev.bwr.mod.cask.CaskTransporterEntity;
import dev.bwr.mod.cask.Casks;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity;
import dev.bwr.mod.refuelling.CraneRunwayRailBlock;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;

/**
 * The building crane and the cask transporter: a sealed cask goes from its pad down the open shaft onto a parked transporter, and back; a block in the
 * shaft, no transporter, a moving one, an unsealed canister and a full transporter are each refused with the reason and nothing moves; the transporter keeps
 * its cask through a save, a driver moves it, and the cask on it is as hard as the placed one. Namespace {@code bwrcaskcrane}.
 */
@GameTestHolder("bwrcaskcrane")
@PrefixGameTestTemplate(false)
public final class CaskCraneTests {
    private CaskCraneTests() {
    }

    private static BlockPos at(int i) {
        return new BlockPos(92000 + 200 * i, 180, 92000);
    }

    private static String english(Component c) {
        return c == null ? "(none)" : BwrText.english(c);
    }

    /** A flat stone floor, a crane over it (rails along x at 16 m, z -12 and +12), a cask pad at z +6 and room for a transporter at z -6. */
    static final class Site {
        final ServerLevel l;
        final BlockPos o;
        final BlockPos pad;
        final BlockPos console;
        final BuildingCraneBlockEntity crane;

        Site(GameTestHelper h, int i) {
            this.l = h.getLevel();
            this.o = at(i);
            for (int cx = (o.getX() - 32) >> 4; cx <= (o.getX() + 32) >> 4; cx++) {
                for (int cz = (o.getZ() - 32) >> 4; cz <= (o.getZ() + 32) >> 4; cz++) {
                    FixtureChunks.force(l, o, cx, cz, true);
                    l.getChunk(cx, cz);
                }
            }
            clear();
            for (int x = -16; x <= 18; x++) {
                for (int z = -14; z <= 14; z++) {
                    l.setBlock(o.offset(x, 0, z), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            for (int x = -14; x <= 16; x++) {
                for (int z : new int[]{-12, 12}) {
                    l.setBlock(o.offset(x, 16, z), BwrBlocks.CRANE_RUNWAY_RAIL.get().defaultBlockState().setValue(CraneRunwayRailBlock.AXIS, Direction.Axis.X), 2);
                }
            }
            console = o.offset(-15, 16, -12);
            l.setBlock(console, BwrBlocks.BUILDING_CRANE_CONSOLE.get().defaultBlockState(), 2);
            crane = (BuildingCraneBlockEntity) l.getBlockEntity(console);
            pad = o.offset(0, 1, 6);
            CaskPadBlock.lay(l, pad);
            crane.refreshSite();
        }

        void clear() {
            for (var p : BlockPos.betweenClosed(o.offset(-20, -2, -16), o.offset(22, 24, 16))) {
                if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            for (var e : l.getEntitiesOfClass(net.minecraft.world.entity.Entity.class, new AABB(o).inflate(40))) {
                if (!(e instanceof net.minecraft.world.entity.player.Player)) e.discard();
            }
        }

        CaskBlockEntity caskOnPad() {
            return l.getBlockEntity(pad.above()) instanceof CaskBlockEntity c ? c : null;
        }

        CaskTransporterEntity transporter() {
            return CaskTransporterEntity.spawn(l, new Vec3(o.getX() + 0.5, o.getY() + 1.0, o.getZ() - 5.5), Direction.EAST);
        }

        int run() {
            int n = 0;
            while (crane.busy() && n < 60_000) {
                crane.scheduledTick(l);
                n++;
            }
            return n;
        }

        void dispose() {
            clear();
            for (int cx = (o.getX() - 32) >> 4; cx <= (o.getX() + 32) >> 4; cx++) {
                for (int cz = (o.getZ() - 32) >> 4; cz <= (o.getZ() + 32) >> 4; cz++) {
                    FixtureChunks.force(l, o, cx, cz, false);
                }
            }
        }
    }

    // ---------------------------------------------------------------------------------------------------------- the lift

    @GameTest(template = "empty", templateNamespace = "bwrcaskcrane", timeoutTicks = 600)
    public static void aSealedCaskGoesDownTheShaftOntoAParkedTransporterAndBack(GameTestHelper h) {
        Site s = new Site(h, 0);
        h.runAfterDelay(30, () -> {
        try {
            long now = s.l.getGameTime();
            Casks.place(s.l, s.pad, CaskTests.payload(5, true, now));
            CaskTransporterEntity t = s.transporter();
            h.assertTrue(t.parked() && !t.hasCask(), "a parked empty transporter under the shaft");
            Component why = s.crane.queueCask(null, null);
            h.assertTrue(why == null, "the lift is queued: " + english(why));
            int ticks = 0;
            double nearest = 1e9, farthest = 0;
            boolean lowered = false;
            while (s.crane.busy() && ticks < 60_000) {
                s.crane.scheduledTick(s.l);
                ticks++;
                var tip = s.crane.tip();
                if (tip != null && s.crane.phase() == dev.bwr.core.refuelling.BridgeMotion.Phase.LOWER_LOADED) {
                    lowered = true;
                    nearest = Math.min(nearest, Math.hypot(tip.x() - t.getX(), tip.z() - t.getZ()));
                    farthest = Math.max(farthest, Math.hypot(tip.x() - t.getX(), tip.z() - t.getZ()));
                }
            }
            h.assertTrue(lowered && farthest < 0.3, "the hook lowers the cask over the transporter's middle, not elsewhere: off by up to " + farthest + " m");
            h.assertTrue(!s.crane.busy() && ticks > 400, "the lift took real time (" + ticks + " ticks) and finished: " + s.crane.haltMessage());
            h.assertTrue(s.caskOnPad() == null && !s.l.getBlockState(s.pad.above()).is(BwrBlocks.CASK.get()), "the pad is clear");
            h.assertTrue(t.hasCask() && t.cask().count() == 5 && t.cask().sealed(), "the cask is on the transporter with its five sealed assemblies");
            h.assertTrue(s.crane.carriedSummary().isEmpty() || !s.crane.carriedSummary().contains("cask"), "the hook is empty: " + s.crane.carriedSummary());
            // and back: the nearest free pad
            h.assertTrue(s.crane.queueCask(null, null) == null, "queued back");
            s.run();
            h.assertTrue(!t.hasCask() && s.caskOnPad() != null && s.caskOnPad().count() == 5 && s.caskOnPad().sealed(), "the cask is back on the pad with its fuel");
            h.succeed();
        } finally {
            s.dispose();
        }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcaskcrane", timeoutTicks = 600)
    public static void aBlockInTheShaftOrNoTransporterOrAMovingOneOrAnOpenCanisterRefusesTheLift(GameTestHelper h) {
        Site s = new Site(h, 1);
        h.runAfterDelay(30, () -> {
        try {
            long now = s.l.getGameTime();
            Casks.place(s.l, s.pad, CaskTests.payload(3, true, now));
            // no transporter
            String why = english(s.crane.queueCask(null, null));
            h.assertTrue(why.contains("no cask transporter") || why.contains("There is no cask transporter"), "no transporter: " + why);
            CaskTransporterEntity t = s.transporter();
            // a block in the shaft: a girder across the hatch over the transporter, 9 m up
            BlockPos girder = s.o.offset(1, 9, -6);
            s.l.setBlock(girder, Blocks.IRON_BLOCK.defaultBlockState(), 2);
            why = english(s.crane.queueCask(null, null));
            h.assertTrue(why.contains("shaft is blocked") && why.contains("Block of Iron"), "a girder in the shaft is named: " + why);
            h.assertTrue(!s.crane.busy() && s.caskOnPad() != null && !t.hasCask(), "nothing moved");
            s.l.setBlock(girder, Blocks.AIR.defaultBlockState(), 2);
            // a block outside the cask's 3 m column is not in the way: the hatch is wide enough
            s.l.setBlock(s.o.offset(3, 9, -6), Blocks.IRON_BLOCK.defaultBlockState(), 2);
            h.assertTrue(s.crane.queueCask(null, null) == null, "a girder beside the 3 x 3 m column leaves the shaft open");
            s.crane.abort();
            s.l.setBlock(s.o.offset(3, 9, -6), Blocks.AIR.defaultBlockState(), 2);
            // a moving transporter
            t.setDeltaMovement(0.1, 0, 0);
            why = english(s.crane.queueCask(null, null));
            h.assertTrue(why.contains("not parked"), "a moving transporter: " + why);
            t.setDeltaMovement(Vec3.ZERO);
            // an open canister with fuel in it never leaves the pool
            s.caskOnPad().install(CaskTests.payload(3, false, now));
            why = english(s.crane.queueCask(null, null));
            h.assertTrue(why.contains("not sealed"), "an unsealed loaded canister: " + why);
            s.caskOnPad().install(CaskTests.payload(3, true, now));
            // the transporter already full
            t.loadCask(CaskPayload.EMPTY);
            why = english(s.crane.queueCask(null, null));
            h.assertTrue(why.contains("no cask transporter") || why.contains("already carries"), "a full transporter: " + why);
            h.succeed();
        } finally {
            s.dispose();
        }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcaskcrane", timeoutTicks = 600)
    public static void aTransporterKeepsItsCaskThroughASaveAndTheCaskOnItIsHardAndRound(GameTestHelper h) {
        Site s = new Site(h, 2);
        h.runAfterDelay(30, () -> {
        try {
            long now = s.l.getGameTime();
            CaskTransporterEntity t = s.transporter();
            h.assertTrue(t.loadCask(CaskTests.payload(9, true, now)), "loaded");
            t.tick();
            var tag = new net.minecraft.nbt.CompoundTag();
            t.saveWithoutId(tag);
            CaskTransporterEntity back = new CaskTransporterEntity(dev.bwr.mod.registry.BwrEntities.CASK_TRANSPORTER.get(), s.l);
            back.load(tag);
            h.assertTrue(back.hasCask() && back.cask().count() == 9 && back.cask().sealed() && back.heading() == Direction.EAST,
                    "the cask, its nine assemblies and its seal come back from the save: " + back.cask());
            // the cask on it is solid: a mob-sized box inside its radius collides, one outside does not, the lid height is the cask's
            double x = t.getX(), z = t.getZ(), y = t.bedTopY();
            AABB inside = new AABB(x + 1.0 - 0.3, y + 1, z + 0.4 - 0.3, x + 1.0 + 0.3, y + 2.8, z + 0.4 + 0.3);
            h.assertTrue(!s.l.getEntityCollisions(null, inside).isEmpty(), "a body 1.1 m from the axis collides with the cask");
            AABB corner = new AABB(x + 1.45 - 0.2, y + 1, z + 1.45 - 0.2, x + 1.45 + 0.2, y + 2.8, z + 1.45 + 0.2);
            h.assertTrue(s.l.getEntityCollisions(null, corner).isEmpty(), "the diagonal 2 m from the axis is outside the round shape");
            AABB onLid = new AABB(x - 0.3, y + 5.6 + 0.01, z - 0.3, x + 0.3, y + 7.4, z + 0.3);
            h.assertTrue(s.l.getEntityCollisions(null, onLid).isEmpty() && !s.l.getEntityCollisions(null, onLid.move(0, -0.2, 0)).isEmpty(), "a player on the lid stands at 5.6 m (parts in the world: " + s.l.getEntitiesOfClass(dev.bwr.mod.cask.CaskCollisionEntity.class, new AABB(s.o).inflate(20)).size() + ")");
            // the chassis is a solid deck
            AABB onDeck = new AABB(x + 2.6 - 0.3, y, z + 1.5 - 0.3, x + 2.6 + 0.3, y + 1.8, z + 1.5 + 0.3);
            h.assertTrue(s.l.getEntityCollisions(null, onDeck.move(0, -0.3, 0)).stream().anyMatch(sh -> !sh.isEmpty()) || t.getBoundingBox().intersects(onDeck.move(0, -0.3, 0)), "the deck holds a player up");
            // removing it never loses the cask
            t.remove(net.minecraft.world.entity.Entity.RemovalReason.KILLED);
            List<ItemEntity> items = s.l.getEntitiesOfClass(ItemEntity.class, new AABB(s.o).inflate(12));
            h.assertTrue(items.stream().anyMatch(e -> e.getItem().is(dev.bwr.mod.registry.BwrItems.CASK.get())
                    && e.getItem().get(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get()) != null
                    && e.getItem().get(dev.bwr.mod.fuel.BwrDataComponents.CASK_PAYLOAD.get()).count() == 9), "a killed transporter drops the cask with its fuel");
            h.succeed();
        } finally {
            s.dispose();
        }
        });
    }

    @GameTest(template = "empty", templateNamespace = "bwrcaskcrane", timeoutTicks = 600)
    public static void aDriverMovesTheTransporterSlowlyAndAWallStopsIt(GameTestHelper h) {
        Site s = new Site(h, 3);
        h.runAfterDelay(30, () -> {
        try {
            CaskTransporterEntity t = s.transporter();
            double x0 = t.getX();
            t.driveForTest(1.0f, 0.0f);
            for (int i = 0; i < 40; i++) {
                t.tick();
            }
            double moved = t.getX() - x0;
            h.assertTrue(moved > 1.0 && moved < 3.2, "40 ticks at full ahead is about 2.8 m (1.4 m/s): " + moved);
            h.assertTrue(!t.parked(), "a moving transporter is not parked");
            t.driveForTest(-1.0f, 0.0f);
            for (int i = 0; i < 20; i++) {
                t.tick();
            }
            h.assertTrue(t.getX() < x0 + moved - 0.5, "reverse takes it back");
            t.driveForTest(0.0f, 1.0f);
            t.tick();
            h.assertTrue(t.heading() == Direction.NORTH || t.heading() == Direction.SOUTH, "a quarter turn: " + t.heading());
            t.driveForTest(0.0f, 0.0f);
            if (t.heading() != Direction.EAST) {
                t.setHeading(Direction.EAST);
            }
            // a wall ahead
            t.driveForTest(1.0f, 0.0f);
            for (int y = 1; y <= 3; y++) {
                for (int z = -9; z <= -2; z++) {
                    s.l.setBlock(s.o.offset(8, y, z), Blocks.STONE.defaultBlockState(), 2);
                }
            }
            for (int i = 0; i < 400; i++) {
                t.tick();
            }
            h.assertTrue(t.getBoundingBox().maxX <= s.o.getX() + 8 + 1e-3, "it stops at the wall: reaches " + t.getBoundingBox().maxX);
            h.succeed();
        } finally {
            s.dispose();
        }
        });
    }
}
