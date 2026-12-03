package dev.bwr.mod.devtest;

import dev.bwr.core.grid.Synchronizer;
import dev.bwr.core.refuelling.BridgeMotion.Phase;
import dev.bwr.core.turbine.PowerTurbine;
import dev.bwr.core.turbine.ShaftDynamics;
import dev.bwr.core.turbine.TurbineAux;
import dev.bwr.core.turbine.TurbineBlades;
import dev.bwr.mod.config.GameplayConfig;
import dev.bwr.mod.grid.GridTieBlockEntity;
import dev.bwr.mod.power.PowerModuleBlock;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.power.PowerTrain;
import dev.bwr.mod.power.TurbineEvents;
import dev.bwr.mod.power.TurbineLoadItem;
import dev.bwr.mod.power.TurbineMissile;
import dev.bwr.mod.power.TurbineStandBlock;
import dev.bwr.mod.power.TurbineStandBlockEntity;
import dev.bwr.mod.refuelling.BuildingCraneBlockEntity;
import dev.bwr.mod.refuelling.CraneRunwayRailBlock;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import dev.bwr.mod.text.BwrText;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.animal.Pig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * The turbine hall (TURBINE-MAINTENANCE.md): the LP blade sections' damage causes (out-of-phase closing scaled by the angle, reverse
 * power heating the exhaust hood over time, wet-steam erosion as before, overspeed), the turbine missile (thrown at failure with the
 * shaft fast, through blocks by its energy, stopped by a chunk that is not loaded, none at standstill), the crane's COVER OFF / ON and
 * BLADES OUT / IN with their refusals and a save mid-lift, the stands as item handlers, and old saves. Each test builds an LP turbine and
 * a generator on one shaft at its own far-away origin and steps the real {@link PowerTrain} (and the real crane) a tick at a time.
 */
@GameTestHolder("bwrturbine")
@PrefixGameTestTemplate(false)
public final class TurbineMaintenanceTests {
    private TurbineMaintenanceTests() {
    }

    private static BlockPos at(int i) {
        return new BlockPos(64000 + 160 * i, 180, 64000);
    }

    /** An LP facing east at {@code root}, the generator on its shaft east of it; optionally a building crane over them with both stands. */
    static final class Hall {
        final ServerLevel l;
        final BlockPos root;
        final PowerModuleBlockEntity lp, gen;
        long t;
        BlockPos console, casing, blades, tiePos;
        BuildingCraneBlockEntity crane;
        GridTieBlockEntity tie;
        final List<Phase> phases = new ArrayList<>();

        Hall(ServerLevel l, BlockPos root) {
            this.l = l;
            this.root = root;
            t = l.getGameTime();
            clear();
            lp = PowerModuleRuntimeCheck.place(l, BwrBlocks.LP_TURBINE.get(), root, Direction.EAST);
            gen = PowerModuleRuntimeCheck.place(l, BwrBlocks.NUCLEAR_GENERATOR.get(), root.east(8), Direction.EAST);
            edit(gen, tag -> tag.putDouble("Energy", PowerModuleBlockEntity.ENERGY_CAPACITY));
        }

        static AABB bounds(BlockPos root) {
            return new AABB(root.getX() - 30, root.getY() - 9, root.getZ() - 16, root.getX() + 22, root.getY() + 22, root.getZ() + 16);
        }

        void clear() {
            for (var p : BlockPos.betweenClosed(root.offset(-29, -8, -15), root.offset(21, 21, 15))) {
                if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
            }
            for (var e : l.getEntitiesOfClass(ItemEntity.class, new AABB(root).inflate(40))) e.discard();
        }

        /** The crane over the hall: rails along x at y root+railDy, z root-12 and root+12; a casing stand south of the LP, a blade stand north. */
        Hall crane(int railDy) {
            int y = root.getY() + railDy;
            for (int x = -14; x <= 16; x++) {
                for (int z : new int[]{-12, 12}) {
                    l.setBlock(new BlockPos(root.getX() + x, y, root.getZ() + z), BwrBlocks.CRANE_RUNWAY_RAIL.get().defaultBlockState()
                            .setValue(CraneRunwayRailBlock.AXIS, Direction.Axis.X), 2);
                }
            }
            console = new BlockPos(root.getX() - 15, y, root.getZ() - 12);
            l.setBlock(console, BwrBlocks.BUILDING_CRANE_CONSOLE.get().defaultBlockState(), 2);
            crane = (BuildingCraneBlockEntity) l.getBlockEntity(console);
            casing = root.offset(0, 0, 8);
            l.setBlock(casing, BwrBlocks.CASING_LAYDOWN_STAND.get().defaultBlockState().setValue(TurbineStandBlock.FACING, Direction.EAST), 3);
            blades = root.offset(0, 0, -8);
            l.setBlock(blades, BwrBlocks.LP_BLADE_STAND.get().defaultBlockState().setValue(TurbineStandBlock.FACING, Direction.NORTH), 3);
            crane.refreshSite();
            return this;
        }

        TurbineStandBlockEntity casingStand() {
            return (TurbineStandBlockEntity) l.getBlockEntity(casing);
        }

        TurbineStandBlockEntity bladeStand() {
            return (TurbineStandBlockEntity) l.getBlockEntity(blades);
        }

        /** A grid tie bound to the generator, demand nothing. */
        GridTieBlockEntity tie() {
            tiePos = root.offset(4, 0, 6);
            l.setBlock(tiePos, BwrBlocks.GRID_TIE.get().defaultBlockState(), 3);
            tie = (GridTieBlockEntity) l.getBlockEntity(tiePos);
            if (!tie.bindGenerator(gen.getBlockPos())) throw new IllegalStateException("tie did not bind");
            return tie;
        }

        void setPhase(double degrees) {
            var tag = tie.saveWithoutMetadata(l.registryAccess());
            tag.putDouble("Phase", degrees);
            tie.loadWithComponents(tag, l.registryAccess());
        }

        void tick(int ticks) {
            for (int i = 0; i < ticks; i++) {
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(++t);
                PowerTrain.tick(gen);
                if (tie != null) tie.tickDevice();
            }
        }

        /**
         * The burst picks its release angle from the position and the game time ({@link TurbineMissile#pickAngle}), and the game
         * time a test starts at is whatever the server has reached. The shell is one cell grid 1.5 blocks thick, so a piece flying
         * along a diagonal of it can thread just one cell of it (about one angle in six does), where a piece flying along an axis of
         * the wheel meets two. This moves the clock on, never back, to the first tick at which the next {@link #tick} picks an angle
         * within 0.12 rad of an axis, so the test meets the same geometry every run.
         */
        void timeForAngleAlongAnAxisOfTheWheel() {
            for (long next = t + 1; next < t + 10_000; next++) {
                ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(next);
                double a = TurbineMissile.pickAngle(l, lp.getBlockPos());
                double fromAxis = Math.abs(a - Math.rint(a / (Math.PI / 2)) * (Math.PI / 2));
                if (fromAxis < 0.12) {
                    t = next - 1;
                    return;
                }
            }
            throw new IllegalStateException("no game time within 10000 ticks gives an angle along an axis of the wheel");
        }

        void edit(BlockEntity be, Consumer<CompoundTag> change) {
            var tag = be.saveWithoutMetadata(l.registryAccess());
            change.accept(tag);
            be.loadWithComponents(tag, l.registryAccess());
        }

        void rpm(double rpm) {
            for (var m : List.of(lp, gen)) edit(m, tag -> tag.putDouble("RPM", rpm));
        }

        void blades(double a, double b) {
            edit(lp, tag -> {
                var list = new ListTag();
                list.add(DoubleTag.valueOf(a));
                list.add(DoubleTag.valueOf(b));
                tag.put("Blades", list);
            });
        }

        int runCrane(int limit) {
            int n = 0;
            while (crane.busy() && n < limit) {
                if (phases.isEmpty() || phases.get(phases.size() - 1) != crane.phase()) phases.add(crane.phase());
                crane.scheduledTick(l);
                n++;
            }
            return n;
        }

        int runCraneUntil(Phase phase, int limit) {
            int n = 0;
            while (crane.busy() && crane.phase() != phase && n < limit) {
                crane.scheduledTick(l);
                n++;
            }
            return n;
        }

        void finish(long time) {
            if (crane != null) {
                try {
                    crane.abort();
                } catch (RuntimeException ignored) {
                }
            }
            clear();
            ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
        }
    }

    @FunctionalInterface
    private interface Body {
        void run(Hall f) throws Exception;
    }

    private static void run(GameTestHelper h, BlockPos root, Body body) {
        run(h, root, Hall.bounds(root), body);
    }

    private static void run(GameTestHelper h, BlockPos root, AABB bounds, Body body) {
        var l = h.getLevel();
        EntityLookupProbe.runWhenLive(h, bounds, () -> {
            // The clock is restored to what it is now, when the body starts: the wait for the chunks has gone by on the real clock,
            // and putting back the time from before it would turn the level clock back by that many ticks for every other GameTest
            // of the batch (their delays and waits run on it, and items they dropped keep falling on the real ticks).
            long time = l.getGameTime();
            Hall f = null;
            try {
                f = new Hall(l, root);
                body.run(f);
                h.succeed();
            } finally {
                if (f != null) f.finish(time);
                else ((net.minecraft.world.level.storage.ServerLevelData) l.getLevelData()).setGameTime(time);
            }
        });
    }

    private static String english(Component c) {
        return c == null ? "" : BwrText.english(c);
    }

    /** Collects the turbine events posted while a test runs. */
    public static final class Listener {
        final List<TurbineEvents.Missile> missiles = new ArrayList<>();
        final List<TurbineEvents.Vibration> vibrations = new ArrayList<>();
        final List<TurbineEvents.Excursion> excursions = new ArrayList<>();

        @SubscribeEvent
        public void missile(TurbineEvents.Missile e) {
            missiles.add(e);
        }

        @SubscribeEvent
        public void vibration(TurbineEvents.Vibration e) {
            vibrations.add(e);
        }

        @SubscribeEvent
        public void excursion(TurbineEvents.Excursion e) {
            excursions.add(e);
        }
    }

    // ------------------------------------------------------------------------------------------------ damage causes

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void anOutOfPhaseCloseDamagesTheTrainScaledByTheAngle(GameTestHelper h) {
        run(h, at(0), f -> {
            f.tie();
            double[] angles = {5, 30, 60, 90, 120};
            double lastBlade = -1, lastShaft = -1;
            for (double angle : angles) {
                f.rpm(ShaftDynamics.RATED_RPM);
                f.blades(0, 0);
                f.edit(f.lp, t -> t.putDouble("ShaftDamage", 0));
                f.edit(f.gen, t -> t.putDouble("ShaftDamage", 0));
                f.tie.tripBreaker();
                f.setPhase(angle);
                double slip = Synchronizer.slip(f.gen.rpm);
                h.assertTrue(f.tie.closeBreaker(), "the close is allowed at " + angle + " degrees");
                double pu = TurbineBlades.closingTorquePu(angle, slip);
                double blade = f.lp.blade(0), shaft = f.lp.shaftDamage();
                h.assertTrue(Math.abs(blade - TurbineBlades.closingBladeDamage(pu)) < 1e-9 && f.lp.blade(1) == blade,
                        "both LP blade sections take the law's damage at " + angle + " deg: " + blade);
                h.assertTrue(Math.abs(shaft - TurbineBlades.closingShaftDamage(pu)) < 1e-9, "the LP shaft and couplings too: " + shaft);
                h.assertTrue(Math.abs(f.gen.damage() - Synchronizer.closingDamage(angle, slip)) < 1e-9, "the generator keeps the grid tie's own law");
                h.assertTrue(f.lp.hasCloseShock() && Math.abs(f.lp.closeAngle() - angle) < 1e-9 && Math.abs(f.lp.closeTorquePu() - pu) < 1e-9,
                        "the close is recorded on the section");
                h.assertTrue(blade >= lastBlade && shaft >= lastShaft, "more angle, no less damage");
                if (angle <= 30) h.assertTrue(blade == 0 && shaft == 0, "a close near the window costs the turbine nothing at " + angle);
                if (angle >= 90) h.assertTrue(blade > 0.2, "a close at " + angle + " degrees hurts the blades: " + blade);
                lastBlade = blade;
                lastShaft = shaft;
            }
            h.assertTrue(f.lp.bladesThrownCount() == 0, "120 degrees damages but throws nothing by itself");
            var tag = f.lp.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(tag.contains("CloseAngle") && tag.contains("ClosePu"), "the last close is saved");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void reversePowerMotorsTheTrainAndWindageHeatsTheBladesOverTime(GameTestHelper h) {
        run(h, at(1), f -> {
            f.tie();
            f.rpm(ShaftDynamics.RATED_RPM);
            f.setPhase(0);
            h.assertTrue(f.tie.closeBreaker() && !f.tie.lastCloseFault(), "an in-phase close");
            double[] hood = new double[6];
            for (int minute = 0; minute < 6; minute++) {
                f.tick(1200);
                hood[minute] = f.lp.hoodC;
                h.assertTrue(f.lp.motoring && f.gen.motoring && f.lp.reverseMW > 0, "the grid drives the train with no steam: minute " + minute);
                h.assertTrue(Math.abs(f.gen.rpm - ShaftDynamics.RATED_RPM) < 0.01, "held in step at synchronous speed: " + f.gen.rpm);
                h.assertTrue(f.gen.electricMW == 0 && f.gen.status.startsWith("Motoring"), "the generator delivers nothing; its status says so: " + f.gen.status);
                if (minute > 0) h.assertTrue(hood[minute] > hood[minute - 1] || hood[minute] > 160, "the hood keeps heating: " + hood[minute]);
            }
            h.assertTrue(hood[0] > TurbineAux.AMBIENT_C + 30 && hood[1] > TurbineBlades.HOOD_DAMAGE_ONSET_C, "the hood passes 120 C within two minutes: " + hood[0] + " " + hood[1]);
            double after6 = f.lp.blade(0);
            h.assertTrue(after6 > 0.3 && f.lp.blade(1) == after6, "six minutes of motoring cost the blades: " + after6);
            double reverse = f.gen.reverseMW;
            double expected = ShaftDynamics.energyKJ(f.lp.shaftInertia() + f.gen.shaftInertia(), ShaftDynamics.RATED_RPM) / ShaftDynamics.H_SECONDS * .005 / 1000;
            h.assertTrue(Math.abs(reverse - expected) < 1e-6, "the reverse power is the train's windage and friction: " + reverse + " MW vs " + expected);
            // nothing opened the breaker; the player does
            h.assertTrue(f.tie.closed(), "the breaker is still closed: nothing acted");
            f.tie.tripBreaker();
            f.tick(40);
            h.assertTrue(!f.lp.motoring && f.lp.reverseMW == 0 && f.gen.rpm < ShaftDynamics.RATED_RPM, "the breaker open: no reverse power, the shaft coasts");
            double peak = f.lp.hoodC;
            f.tick(1200);
            h.assertTrue(f.lp.hoodC < peak - 50, "without windage the hood cools: " + f.lp.hoodC);
            // the same train with the breaker open from the start never motors
            var g = new Hall(f.l, f.root.offset(0, 0, 0));
            g.rpm(ShaftDynamics.RATED_RPM);
            g.tick(1200);
            h.assertTrue(!g.lp.motoring && g.lp.hoodC < TurbineAux.AMBIENT_C + 0.01 && g.lp.blade(0) == 0, "no grid, no motoring, no heat");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void wetSteamErodesTheLpBladeSectionsByTheSameLaw(GameTestHelper h) {
        run(h, at(2), f -> {
            var c = PowerModuleRuntimeCheck.attachCondenser(f.lp);
            double moisture = 0.03, expected = 0;
            f.rpm(1000); // under 110 % speed all the way, so overspeed adds nothing

            for (int i = 0; i < 40; i++) {
                f.edit(f.lp, t -> {
                    var steam = new CompoundTag();
                    steam.putDouble("Mass", 50);
                    steam.putDouble("Enthalpy", 2600);
                    steam.putDouble("Pressure", 145);
                    steam.putDouble("Moisture", moisture);
                    t.put("Inlet", steam);
                });
                c.plant().steam.take(c.plant().steam.mass());
                f.tick(1);
                expected += PowerTurbine.erosionIncrement(f.lp.flowKgPerS / 20, moisture);
            }
            h.assertTrue(expected > 0 && f.lp.flowKgPerS > 0, "steam went through: " + f.lp.flowKgPerS);
            h.assertTrue(Math.abs(f.lp.blade(0) - expected) < 1e-12 && Math.abs(f.lp.blade(1) - expected) < 1e-12,
                    "both sections wear by the existing erosion law: " + f.lp.blade(0) + " vs " + expected);
            h.assertTrue(f.lp.shaftDamage() == 0 && Math.abs(f.lp.damage() - expected) < 1e-12, "the section's condition reads the wear; the shaft has none");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void anOldLpSaveKeepsItsWearAsBladeWear(GameTestHelper h) {
        run(h, at(3), f -> {
            f.edit(f.lp, t -> {
                t.remove("Blades");
                t.putDouble("ShaftDamage", 0.4);
            });
            h.assertTrue(Math.abs(f.lp.blade(0) - 0.4) < 1e-12 && f.lp.blade(1) == f.lp.blade(0) && f.lp.shaftDamage() == 0 && Math.abs(f.lp.damage() - 0.4) < 1e-12,
                    "an old LP's wear becomes the wear of its blade sections");
            h.assertTrue(f.lp.saveWithoutMetadata(f.l.registryAccess()).contains("Blades"), "and is saved the new way");
            f.edit(f.lp, t -> {
                t.remove("Blades");
                t.putDouble("ShaftDamage", 1.0);
            });
            h.assertTrue(f.lp.blade(0) == 0.95, "an old failed LP reads as blades about to fail");
            f.rpm(ShaftDynamics.RATED_RPM);
            f.tick(20);
            h.assertTrue(f.lp.bladesThrownCount() == 0, "and throws nothing the moment it loads");
            var gen = f.gen.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(!gen.contains("Blades") && !gen.contains("CoverOff"), "a generator writes no blade keys");
        });
    }

    // ------------------------------------------------------------------------------------------------ missiles

    /** A shell of stone 6 to 7.5 blocks round the wheel of flow A, in the plane of the wheel, so a missile in any direction meets it. */
    private static List<BlockPos> shell(Hall f) {
        Vec3 w = TurbineMissile.wheel(f.lp, 0);
        List<BlockPos> out = new ArrayList<>();
        int x = (int) Math.floor(w.x);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dy = -8; dy <= 8; dy++) {
                for (int dz = -8; dz <= 8; dz++) {
                    BlockPos p = new BlockPos(x + dx, (int) Math.floor(w.y) + dy, (int) Math.floor(w.z) + dz);
                    double r = Math.hypot(p.getY() + 0.5 - w.y, p.getZ() + 0.5 - w.z);
                    if (r >= 6 && r <= 7.5 && f.l.getBlockState(p).isAir()) {
                        f.l.setBlock(p, Blocks.STONE.defaultBlockState(), 2);
                        out.add(p);
                    }
                }
            }
        }
        return out;
    }

    private static int standing(Hall f, List<BlockPos> blocks) {
        int n = 0;
        for (BlockPos p : blocks) if (f.l.getBlockState(p).is(Blocks.STONE)) n++;
        return n;
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aFailedSectionThrowsABladeWhileTheShaftIsFastAndItBreaksBlocksByItsEnergy(GameTestHelper h) {
        run(h, at(4), f -> {
            var listener = new Listener();
            NeoForge.EVENT_BUS.register(listener);
            try {
                List<BlockPos> stone = shell(f);
                f.rpm(ShaftDynamics.RATED_RPM);
                f.blades(1.0, 0.2);
                f.tick(1);
                h.assertTrue(f.lp.bladeThrown(0) && !f.lp.bladeThrown(1), "the failed section A threw a blade; B did not");
                h.assertTrue(listener.missiles.size() == 1, "one missile event: " + listener.missiles.size());
                var m = listener.missiles.get(0);
                double energy = TurbineBlades.missileEnergyJ(TurbineBlades.Missile.BLADE, m.rpm());
                h.assertTrue(m.kind() == TurbineBlades.Missile.BLADE && Math.abs(m.energyJ() - energy) < 1 && energy > 3e6,
                        "a blade of " + m.massKg() + " kg at " + m.speedMps() + " m/s, " + m.energyJ() / 1e6 + " MJ");
                h.assertTrue(Math.abs(m.direction().x) < 1e-9, "it flies in the plane of the wheel, across the shaft: " + m.direction());
                int broken = stone.size() - standing(f, stone);
                h.assertTrue(broken >= 1 && broken == m.blocksBroken() && broken <= 6, "it broke through the stone by its energy: " + broken + " blocks");
                double first = Double.MAX_VALUE;
                for (BlockPos p : stone) {
                    if (!f.l.getBlockState(p).is(Blocks.STONE)) {
                        Vec3 c = Vec3.atCenterOf(p).subtract(m.origin());
                        double along = c.dot(m.direction());
                        double off = c.subtract(m.direction().scale(along)).length();
                        h.assertTrue(along > 0 && off < 1.6, "every hole is on the missile's line: " + p.toShortString() + " off " + off);
                        first = Math.min(first, along);
                    }
                }
                h.assertTrue(first > 5 && first < 8, "the first hole is where the shell is: " + first);
                h.assertTrue(f.lp.damage() == 1 && f.lp.vibration > 30, "the section is wrecked and the train shakes: " + f.lp.vibration);
                f.tick(40);
                h.assertTrue(listener.missiles.size() == 1, "a section throws once");
                h.assertTrue(!listener.vibrations.isEmpty() && listener.vibrations.get(listener.vibrations.size() - 1).mmPerS() > 30,
                        "the vibration hook reports the imbalance");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void noMissileFromAFailedSectionAtStandstillOrUnderHalfSpeed(GameTestHelper h) {
        run(h, at(5), f -> {
            List<BlockPos> stone = shell(f);
            f.blades(1.0, 1.0);
            f.rpm(0);
            f.tick(40);
            f.rpm(0.45 * ShaftDynamics.RATED_RPM);
            f.tick(40);
            h.assertTrue(f.lp.bladesThrownCount() == 0 && standing(f, stone) == stone.size(), "a failed section at standstill or under half speed throws nothing");
            f.rpm(0.55 * ShaftDynamics.RATED_RPM);
            f.tick(1);
            h.assertTrue(f.lp.bladesThrownCount() == 2, "past half speed both failed sections let go");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aMissileStopsAtAChunkThatIsNotLoadedAndHurtsWhatItMeets(GameTestHelper h) {
        BlockPos root = at(6);
        // only the chunks up to 10 blocks south of the LP are loaded; the missile goes south (angle 0, to the right of an east-facing LP)
        AABB bounds = new AABB(root.getX() - 30, root.getY() - 2, root.getZ() - 16, root.getX() + 22, root.getY() + 22, root.getZ() + 10);
        run(h, root, bounds, f -> {
            var pig = EntityType.PIG.create(f.l);
            Vec3 w = TurbineMissile.wheel(f.lp, 0);
            pig.moveTo(w.x, w.y - 0.4, w.z + 5);
            pig.setNoAi(true);
            f.l.addFreshEntity(pig);
            f.rpm(ShaftDynamics.RATED_RPM);
            // a forced chunk keeps a border of loaded chunks round it: the first chunk south that is not loaded at all
            int beyond = (int) Math.floor(w.z) >> 4;
            while (f.l.hasChunk((int) Math.floor(w.x) >> 4, beyond) && beyond < ((int) Math.floor(w.z) >> 4) + 8) beyond++;
            ChunkPos next = new ChunkPos((int) Math.floor(w.x) >> 4, beyond);
            h.assertTrue(!f.l.hasChunk(next.x, next.z) && (beyond << 4) - w.z < TurbineMissile.RANGE_BLOCKS, "a chunk south within range is not loaded: " + beyond);
            var r = PowerTrain.throwBlade(f.l, f.lp, 0, 0.0);
            h.assertTrue(r.stop() == TurbineMissile.Stop.UNLOADED, "it stopped at the unloaded chunk: " + r.stop() + " at " + r.end());
            h.assertTrue(Math.floor(r.end().z) >= root.getZ() + 10 && ((int) Math.floor(r.end().z) >> 4) == beyond, "right at its edge: " + r.end());
            h.assertTrue(!f.l.hasChunk(next.x, next.z), "and no chunk was loaded");
            h.assertTrue(r.entitiesHit() >= 1 && (!pig.isAlive() || pig.getHealth() < pig.getMaxHealth()), "the pig on its line was hit");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aDiscBurstsAt150PercentSpeedAndWrecksTheSection(GameTestHelper h) {
        run(h, at(7), f -> {
            List<BlockPos> stone = shell(f);
            f.rpm(TurbineBlades.BURST_RPM + 10);
            f.timeForAngleAlongAnAxisOfTheWheel();
            f.tick(1);
            h.assertTrue(f.lp.bladesThrownCount() == 2 && f.lp.shaftDamage() == 1, "a disc burst wrecks the section");
            int broken = stone.size() - standing(f, stone);
            h.assertTrue(broken >= 2, "a disc fragment goes through more of the shell than a blade: " + broken);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void failedIsTheWorseOfTheShaftAndTheBladeSections(GameTestHelper h) {
        run(h, at(15), f -> {
            boolean cc = net.neoforged.fml.ModList.get().isLoaded("computercraft");
            f.blades(0.4, 0.4);
            h.assertTrue(!f.lp.failed() && f.lp.damage() == 0.4, "worn blades have not failed the section");
            if (cc) CcFixChecks.lpStatusReportsBladeFailure(h, f.lp, false);
            f.blades(1.0, 0.2);
            h.assertTrue(f.lp.shaftDamage() == 0 && f.lp.damage() == 1.0, "a failed blade section is the section's damage; the shaft is sound");
            h.assertTrue(f.lp.failed(), "a failed blade section fails the LP section");
            if (cc) CcFixChecks.lpStatusReportsBladeFailure(h, f.lp, true);
            h.assertTrue(!f.gen.failed(), "the generator on the same shaft has not failed");
            f.blades(0, 0);
            f.edit(f.lp, t -> t.putDouble("ShaftDamage", 1.0));
            h.assertTrue(f.lp.failed(), "a failed shaft still fails the section");
            if (cc) CcFixChecks.lpStatusReportsBladeFailure(h, f.lp, true);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aDiscBurstsOncePerRotorWhileABladeSectionIsOut(GameTestHelper h) {
        run(h, at(16), f -> {
            var listener = new Listener();
            NeoForge.EVENT_BUS.register(listener);
            try {
                h.assertTrue(!Double.isNaN(f.lp.takeBladeSection(0)) && !f.lp.bladeIn(0), "blade section A lifted out");
                f.rpm(TurbineBlades.BURST_RPM + 10);
                f.tick(1);
                h.assertTrue(f.lp.bladeThrown(1) && f.lp.shaftDamage() == 1, "the disc of the section left in burst");
                h.assertTrue(listener.missiles.size() == 1 && listener.missiles.get(0).kind() == TurbineBlades.Missile.DISC,
                        "one disc fragment flew: " + listener.missiles.size());
                // the shaft is still fast: nothing may launch another disc from a rotor that has already burst
                f.rpm(TurbineBlades.BURST_RPM + 10);
                f.tick(40);
                h.assertTrue(listener.missiles.size() == 1, "a rotor bursts once, not once a tick: " + listener.missiles.size() + " missiles");
                // a new section set into the empty flow is a new disc
                h.assertTrue(f.lp.installBladeSection(0, 0.0), "a spare section set into flow A");
                f.rpm(TurbineBlades.BURST_RPM + 10);
                f.tick(1);
                h.assertTrue(listener.missiles.size() == 2, "the new section bursts once more: " + listener.missiles.size());
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void theCranesTurbineLiftsRefuseAPositionInAChunkThatIsNotLoaded(GameTestHelper h) {
        run(h, at(17), f -> {
            f.crane(16);
            BlockPos far = new BlockPos(25_000_000, 64, 25_000_000);
            try (ChunkLab lab = new ChunkLab(f.l)) {
                h.assertTrue(!lab.loaded(far), "the far chunk starts unloaded");
                for (boolean on : new boolean[] {true, false}) {
                    String why = english(f.crane.queueCover(on, far));
                    h.assertTrue(why.contains("not loaded"), "COVER " + (on ? "OFF" : "ON") + " at an unloaded position: " + why);
                    why = english(f.crane.queueBlades(on, far));
                    h.assertTrue(why.contains("not loaded"), "BLADES " + (on ? "OUT" : "IN") + " at an unloaded position: " + why);
                }
                h.assertTrue(!lab.loaded(far) && lab.syncLoads.isEmpty(), "no chunk was loaded or generated: " + lab.syncLoads);
            }
        });
    }

    // ------------------------------------------------------------------------------------------------ the crane

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void coverOffIsRefusedWithReasons(GameTestHelper h) {
        run(h, at(8), f -> {
            f.crane(16);
            f.rpm(100);
            String why = english(f.crane.queueCover(true, null));
            h.assertTrue(why.contains("turning"), "a turning shaft: " + why);
            f.rpm(0);
            h.assertTrue(f.gen.setTurningGear(true), "the gear engages at standstill");
            why = english(f.crane.queueCover(true, null));
            h.assertTrue(why.contains("turning gear"), "the turning gear on: " + why);
            f.gen.setTurningGear(false);
            f.edit(f.lp, t -> {
                var steam = new CompoundTag();
                steam.putDouble("Mass", 50);
                steam.putDouble("Enthalpy", 2600);
                steam.putDouble("Pressure", 145);
                t.put("Inlet", steam);
            });
            why = english(f.crane.queueCover(true, null));
            h.assertTrue(why.contains("Steam is in the casing"), "steam in the casing: " + why);
            f.edit(f.lp, t -> t.remove("Inlet"));
            f.edit(f.lp, t -> t.putDouble("RotorC", 160));
            why = english(f.crane.queueCover(true, null));
            h.assertTrue(why.contains("too hot"), "a hot casing: " + why);
            f.edit(f.lp, t -> t.putDouble("RotorC", 30));
            double mass = GameplayConfig.TURBINE_HOOD_MASS_T.get();
            try {
                GameplayConfig.TURBINE_HOOD_MASS_T.set(140.0);
                why = english(f.crane.queueCover(true, null));
                h.assertTrue(why.contains("over the crane's rated 125 t"), "an overweight hood: " + why);
            } finally {
                GameplayConfig.TURBINE_HOOD_MASS_T.set(mass);
            }
            // a second LP outside the rails is not under the crane
            var far = PowerModuleRuntimeCheck.place(f.l, BwrBlocks.LP_TURBINE.get(), f.root.offset(-22, 0, 0), Direction.EAST);
            why = english(f.crane.queueCover(true, far.getBlockPos()));
            h.assertTrue(why.contains("not under the crane"), "not under the crane: " + why);
            why = english(f.crane.queueBlades(true, null));
            h.assertTrue(why.contains("COVER OFF first"), "no blades out with the cover on: " + why);
            h.assertTrue(!f.crane.busy() && !f.lp.coverOff() && f.casingStand().count() == 0, "nothing moved");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void coverOffIsRefusedUnderRailsTooLow(GameTestHelper h) {
        run(h, at(9), f -> {
            f.crane(8);
            String why = english(f.crane.queueCover(true, null));
            h.assertTrue(why.contains("too low") && why.contains("Raise the rails"), "rails too low: " + why);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void theCraneLiftsTheHoodOffAndBackAndAnOpenCasingVentsItsSteam(GameTestHelper h) {
        run(h, at(10), f -> {
            f.crane(16);
            h.assertTrue(f.crane.queueCover(true, null) == null, "COVER OFF queued");
            boolean sawHood = false;
            int n = 0;
            while (f.crane.busy() && n++ < 40000) {
                f.crane.scheduledTick(f.l);
                if (f.crane.phase() == Phase.TRANSIT) {
                    sawHood |= TurbineLoadItem.isHood(f.crane.carriedTurbine()) && f.lp.coverOff() && f.crane.carriedSummary().contains("hood");
                }
            }
            h.assertTrue(sawHood, "the hood hung from the hook in transit, the LP open");
            h.assertTrue(f.crane.phase() == Phase.IDLE && f.crane.carriedTurbine().isEmpty(), "the crane finished: " + f.crane.phase() + " " + english(f.crane.haltMessage()));
            h.assertTrue(f.lp.coverOff() && TurbineLoadItem.isHood(f.casingStand().items().getStackInSlot(0)), "the hood is on the casing stand");
            BlockPos top = f.root.above(4);
            h.assertTrue(f.l.getBlockState(top).getValue(PowerModuleBlock.OPEN) && f.l.getBlockState(top).getShape(f.l, top).isEmpty(), "the hood's cells are open");
            // steam admitted to the open casing vents: no work, nothing to the condenser
            f.edit(f.lp, t -> {
                var steam = new CompoundTag();
                steam.putDouble("Mass", 50);
                steam.putDouble("Enthalpy", 2600);
                steam.putDouble("Pressure", 145);
                t.put("Inlet", steam);
            });
            f.tick(1);
            h.assertTrue(f.lp.flowKgPerS > 0 && f.lp.shaftMW == 0 && f.lp.status.contains("vents"), "the steam vents: " + f.lp.status);
            h.assertTrue(f.crane.queueCover(false, null) == null, "COVER ON queued");
            f.runCrane(40000);
            h.assertTrue(!f.lp.coverOff() && f.casingStand().count() == 0 && !f.l.getBlockState(top).getValue(PowerModuleBlock.OPEN), "the hood is back on");
            h.assertTrue(f.l.getEntitiesOfClass(ItemEntity.class, new AABB(f.root).inflate(30)).isEmpty(), "nothing dropped");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void bladeSectionsAreLiftedOutAndInByTheCraneAndANewSectionResetsTheDamage(GameTestHelper h) {
        run(h, at(11), f -> {
            f.crane(16);
            f.blades(0.8, 0.3);
            f.bladeStand().items().insertItem(0, new ItemStack(BwrItems.LP_BLADE_SECTION.get()), false);
            h.assertTrue(f.crane.queueCover(true, null) == null, "COVER OFF queued");
            f.runCrane(40000);
            double mass = GameplayConfig.LP_BLADE_SECTION_MASS_T.get();
            try {
                GameplayConfig.LP_BLADE_SECTION_MASS_T.set(130.0);
                String why = english(f.crane.queueBlades(true, null));
                h.assertTrue(why.contains("over the crane's rated"), "an overweight section: " + why);
            } finally {
                GameplayConfig.LP_BLADE_SECTION_MASS_T.set(mass);
            }
            f.rpm(5);
            h.assertTrue(english(f.crane.queueBlades(true, null)).contains("turning"), "not with the shaft turning");
            f.rpm(0);
            h.assertTrue(f.crane.queueBlades(true, null) == null, "BLADES OUT queued");
            f.runCrane(40000);
            h.assertTrue(!f.lp.bladeIn(0) && f.lp.bladeIn(1), "the worse section (A) is out");
            ItemStack out = f.bladeStand().items().getStackInSlot(1);
            h.assertTrue(out.is(BwrItems.DAMAGED_LP_BLADE_SECTION.get()) && Math.abs(TurbineLoadItem.condition(out) - 0.8) < 1e-9,
                    "it came out as a damaged section with its wear: " + out);
            h.assertTrue(english(f.crane.queueCover(false, null)).contains("BLADES IN"), "no cover on with a section out");
            h.assertTrue(f.crane.queueBlades(false, null) == null, "BLADES IN queued");
            f.runCrane(40000);
            h.assertTrue(f.lp.bladeIn(0) && f.lp.blade(0) == 0 && Math.abs(f.lp.blade(1) - 0.3) < 1e-12, "the spare is in: section A as new, B untouched");
            h.assertTrue(f.bladeStand().items().getStackInSlot(0).isEmpty() && f.bladeStand().items().getStackInSlot(1).is(BwrItems.DAMAGED_LP_BLADE_SECTION.get()),
                    "the stand holds the damaged one");
            String why = english(f.crane.queueBlades(false, null));
            h.assertTrue(!why.isEmpty(), "no flow is empty now: " + why);
            h.assertTrue(f.crane.queueCover(false, null) == null, "COVER ON queued");
            f.runCrane(40000);
            h.assertTrue(!f.lp.coverOff() && Math.abs(f.lp.damage() - 0.3) < 1e-12, "closed again, its condition the worse remaining section");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 600)
    public static void aHoodHangingFromTheHookSavesAndLoadsOnceAndABrokenConsolePutsItBack(GameTestHelper h) {
        run(h, at(12), f -> {
            f.crane(16);
            var regs = f.l.registryAccess();
            h.assertTrue(f.crane.queueCover(true, null) == null, "COVER OFF queued");
            f.runCraneUntil(Phase.TRANSIT, 40000);
            for (int i = 0; i < 100; i++) f.crane.scheduledTick(f.l);
            h.assertTrue(f.crane.phase() == Phase.TRANSIT && TurbineLoadItem.isHood(f.crane.carriedTurbine()), "in transit with the hood");
            double progress = f.crane.progress();
            CompoundTag tag = f.crane.saveWithoutMetadata(regs);
            h.assertTrue(tag.contains("CarriedTurbine"), "the hood is in the crane's save");
            f.l.removeBlockEntity(f.console);
            var again = new BuildingCraneBlockEntity(f.console, f.l.getBlockState(f.console));
            again.setLevel(f.l);
            again.loadWithComponents(tag, regs);
            f.l.setBlockEntity(again);
            f.crane = again;
            h.assertTrue(TurbineLoadItem.isHood(again.carriedTurbine()) && Math.abs(again.progress() - progress) < 1e-9 && f.lp.coverOff()
                    && f.casingStand().count() == 0, "it loads on the hook, where it was, once");
            f.runCrane(40000);
            h.assertTrue(f.casingStand().count() == 1 && again.carriedTurbine().isEmpty(), "and finishes on the stand");
            h.assertTrue(f.l.getEntitiesOfClass(ItemEntity.class, new AABB(f.root).inflate(30)).isEmpty(), "no hood dropped or duplicated");
            // lift it again and break the console in transit: the hood goes back on its turbine
            h.assertTrue(again.queueCover(false, null) == null, "COVER ON queued");
            f.runCraneUntil(Phase.TRANSIT, 40000);
            h.assertTrue(TurbineLoadItem.isHood(again.carriedTurbine()), "the hood hangs");
            f.l.destroyBlock(f.console, false);
            h.assertTrue(!f.lp.coverOff() || f.casingStand().count() == 1 || !f.l.getEntitiesOfClass(ItemEntity.class, new AABB(f.root).inflate(30),
                    e -> TurbineLoadItem.isHood(e.getItem())).isEmpty(), "the hood is back where it came from, or dropped: never lost");
            f.crane = null;
        });
    }

    // ------------------------------------------------------------------------------------------------ the stands

    // ------------------------------------------------------------------------------------------------ closing on a stalled shaft

    /**
     * A tie bound to a stopped train, closed at a phase of 0: the bad-close law runs as always. The close's own damage to the LP is put back to
     * nothing so the tests follow the motoring alone. {@code draw} is the 0..1 draw behind the destruct speed (the hook), NaN for the level's random.
     */
    private static void closeStopped(Hall f, double draw) {
        f.tie();
        f.setPhase(0);
        GridTieBlockEntity.testDestructDraw = draw;
        try {
            if (!f.tie.closeBreaker()) throw new IllegalStateException("the close on a stopped train is allowed");
        } finally {
            GridTieBlockEntity.testDestructDraw = Double.NaN;
        }
        f.edit(f.lp, tag -> tag.putDouble("ShaftDamage", 0));
        f.blades(0, 0);
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aBreakerClosedOnAStoppedTrainMotorsItUpAsReversePower(GameTestHelper h) {
        run(h, at(18), f -> {
            h.assertTrue(f.gen.rpm == 0 && f.lp.rpm == 0, "a stopped train");
            closeStopped(f, 0.9);
            h.assertTrue(f.tie.lastCloseFault() && Math.abs(f.gen.damage() - Synchronizer.closingDamage(f.tie.lastAngle(), f.tie.lastSlip())) < 1e-9,
                    "closing at standstill still costs the generator the bad-close law");
            double destruct = f.gen.destructRpm();
            h.assertTrue(Math.abs(destruct - TurbineBlades.destructRpm(0, 0.9)) < 1e-9 && destruct > 1440 && destruct < 1764, "a destruct speed was armed: " + destruct);
            double inertia = f.lp.shaftInertia() + f.gen.shaftInertia(), lastRpm = 0, lastShake = 0;
            for (int step = 1; step <= 5; step++) {
                f.tick(100);
                h.assertTrue(f.gen.rpm > lastRpm + 100 && f.lp.rpm == f.gen.rpm, "the grid drives the shaft up with no steam: " + f.gen.rpm);
                h.assertTrue(f.gen.motoring && f.lp.motoring && f.gen.reverseMW > 0, "reverse power at " + f.gen.rpm + " rpm");
                h.assertTrue(f.gen.electricMW == 0 && f.gen.status.startsWith("Motoring: the grid drives the stalled shaft up"), "the status says so: " + f.gen.status);
                double expected = TurbineBlades.asyncDriveKJ(inertia, f.gen.rpm - 1.25, 0.05) * 20 / 1000;
                h.assertTrue(Math.abs(f.gen.reverseMW - expected) < 0.03 * expected, "the reverse power is the grid's torque times the speed: " + f.gen.reverseMW + " vs " + expected);
                h.assertTrue(f.lp.vibration > lastShake, "the shaking climbs: " + f.lp.vibration);
                lastRpm = f.gen.rpm;
                lastShake = f.lp.vibration;
            }
            h.assertTrue(lastRpm > 708 && lastRpm < 768, "25 s on, a little under 750 rpm (the ramp is 60 s to rated): " + lastRpm);
            h.assertTrue(!f.lp.wrecked() && f.tie.closed(), "nothing has come apart yet; nothing opened the breaker");
            // a stalled close is the only case: one in the window arms nothing
            var g = new Hall(f.l, f.root);
            g.rpm(ShaftDynamics.RATED_RPM);
            g.tie();
            g.setPhase(0);
            h.assertTrue(g.tie.closeBreaker() && g.gen.destructRpm() == 0, "a close in the window arms no destruct speed");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theGeneratorsElectricMWSignalIsNegativeWhileItMotorsAndNeverBelowTheSignalRange(GameTestHelper h) {
        run(h, at(26), f -> {
            var signals = dev.bwr.mod.signal.SignalProviders.of(f.gen);
            h.assertTrue(signals != null, "the generator has a signal provider");
            var spec = signals.signals().stream().filter(s -> s.key().equals("electric_mw")).findFirst().orElseThrow();
            h.assertTrue(spec.min() < 0 && spec.max() > 0, "the declared range includes reverse power: " + spec.min() + " .. " + spec.max());
            closeStopped(f, 0.9);
            f.tick(100);
            h.assertTrue(f.gen.motoring && f.gen.reverseMW > 0 && f.gen.electricMW == 0, "motoring: " + f.gen.reverseMW + " MW reverse, " + f.gen.electricMW + " produced");
            double read = signals.read("electric_mw").orElse(Double.NaN);
            h.assertTrue(Math.abs(read + f.gen.reverseMW) < 1e-9 && read < 0 && read >= spec.min(), "the signal reads minus the reverse power: " + read + " vs " + f.gen.reverseMW);
            // a trip leaves a non-negative reading again
            f.tie.tripBreaker();
            f.tick(5);
            double after = signals.read("electric_mw").orElse(Double.NaN);
            h.assertTrue(after >= 0, "no longer negative once the breaker is open: " + after);
            // the redstone sink of a panel never emits a negative strength
            h.assertTrue(new dev.bwr.mod.panel.wiring.RedstoneSink(15.0 / 1500.0).strength(read) == 0, "a negative reading emits no redstone");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTrainMotoredUpToItsDestructSpeedShakesItselfApart(GameTestHelper h) {
        run(h, at(19), f -> {
            var listener = new Listener();
            NeoForge.EVENT_BUS.register(listener);
            try {
                closeStopped(f, 0.2);
                double destruct = f.gen.destructRpm();
                h.assertTrue(Math.abs(destruct - TurbineBlades.destructRpm(0, 0.2)) < 1e-9 && destruct > 300 && destruct < 396, "the destruct speed: " + destruct);
                int ticks = 0;
                double before = 0, peakShake = 0;
                while (ticks < 600 && !f.lp.sheared()) {
                    before = f.gen.rpm;
                    f.tick(1);
                    ticks++;
                    if (!f.lp.sheared()) {
                        peakShake = Math.max(peakShake, f.lp.vibration);
                        h.assertTrue(f.gen.rpm < destruct, "not before the destruct speed: " + f.gen.rpm);
                    }
                }
                h.assertTrue(f.lp.sheared() && f.lp.wreck() == PowerModuleBlockEntity.WRECK_SHAFT_OUT && f.lp.discBurst(),
                        "the burst rotor broke loose: the shaft excursion, after " + ticks + " ticks");
                h.assertTrue(ticks > 190 && ticks < 250, "at 30 rpm a second, about 235 ticks to " + destruct + " rpm: " + ticks);
                h.assertTrue(before + 2 > destruct && peakShake > TurbineAux.VIBRATION_DAMAGE_MM_S * 3, "it came apart at the destruct speed, shaking hard: " + before + " rpm, " + peakShake + " mm/s");
                h.assertTrue(listener.excursions.size() == 1 && !listener.missiles.isEmpty(), "the existing excursion and disc missile: " + listener.excursions.size() + " " + listener.missiles.size());
                double alarm = 0;
                for (var v : listener.vibrations) alarm = Math.max(alarm, v.mmPerS());
                h.assertTrue(alarm > TurbineAux.VIBRATION_DAMAGE_MM_S, "the vibration event saw it: " + alarm);
                h.assertTrue(f.gen.wreck() == PowerModuleBlockEntity.WRECK_NONE && f.gen.seized() && f.lp.seized() && f.gen.destructRpm() == 0 && f.gen.rpm == 0 && f.lp.rpm == 0,
                        "every rotor stopped and seized, the destruct speed spent");
                f.tick(100);
                h.assertTrue(f.tie.closed() && !f.gen.motoring && f.gen.rpm == 0 && f.gen.reverseMW == 0, "the breaker is still closed but the grid cannot turn the seized rotors");
                h.assertTrue(listener.excursions.size() == 1, "and it happens once");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTrainWithNoBladeSectionToBurstIsWreckedAtItsDestructSpeedToo(GameTestHelper h) {
        run(h, at(20), f -> {
            closeStopped(f, 0.1);
            f.lp.takeBladeSection(0);
            f.lp.takeBladeSection(1);
            h.assertTrue(f.gen.destructRpm() > 100, "armed");
            f.tick(400);
            h.assertTrue(f.gen.seized() && f.lp.seized() && f.lp.wrecked() && !f.lp.sheared() && f.gen.destructRpm() == 0 && f.gen.shaftDamage() >= 1 && f.gen.rpm == 0,
                    "with no blade section to burst, the sections are wrecked and the rotors seized: wreck " + f.lp.wreck());
            f.tick(40);
            h.assertTrue(!f.gen.motoring && f.gen.rpm == 0, "the seized train stays put");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void openingTheBreakerBeforeTheDestructSpeedSavesTheTrain(GameTestHelper h) {
        run(h, at(21), f -> {
            var listener = new Listener();
            NeoForge.EVENT_BUS.register(listener);
            try {
                closeStopped(f, 0.9);
                double first = f.gen.destructRpm();
                f.tick(300);
                double atTrip = f.gen.rpm, shake = f.lp.vibration;
                h.assertTrue(f.gen.motoring && atTrip > 350 && shake > 2, "motoring up: " + atTrip + " rpm, " + shake + " mm/s");
                f.tie.tripBreaker();
                h.assertTrue(f.gen.destructRpm() == 0 && !f.tie.closed(), "the destruct speed is gone with the breaker");
                f.tick(1);
                h.assertTrue(!f.gen.motoring && f.gen.reverseMW == 0 && !f.lp.motoring && f.gen.rpm < atTrip && f.gen.rpm > atTrip - 2, "no more reverse power; the shaft coasts: " + f.gen.rpm);
                f.tick(400);
                h.assertTrue(f.lp.vibration < 0.05 * shake, "the extra shaking died away: " + f.lp.vibration + " from " + shake);
                h.assertTrue(!f.lp.wrecked() && !f.gen.seized() && listener.excursions.isEmpty() && f.gen.rpm > 0 && f.gen.rpm < atTrip, "nothing came apart; the shaft coasts: " + f.gen.rpm);
                // a new close below the window arms a new destruct speed, drawn from the level's random between this speed and the window
                double rpm = f.gen.rpm;
                f.setPhase(0);
                // the second draw is pinned (the level's random could put it a few rpm above the shaft, which then shakes apart in the next ticks)
                GridTieBlockEntity.testDestructDraw = 0.5;
                try {
                    h.assertTrue(f.tie.closeBreaker(), "closed again");
                } finally {
                    GridTieBlockEntity.testDestructDraw = Double.NaN;
                }
                double second = f.gen.destructRpm();
                h.assertTrue(second >= rpm && second <= ShaftDynamics.RATED_RPM - TurbineBlades.SYNC_HOLD_RPM && second != first, "a new destruct speed between " + rpm + " and the window: " + second);
                f.tick(40);
                h.assertTrue(f.gen.motoring, "and the grid drives it up again");
            } finally {
                NeoForge.EVENT_BUS.unregister(listener);
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theDestructSpeedSurvivesASaveAndTheTrainStillComesApartAtIt(GameTestHelper h) {
        run(h, at(22), f -> {
            closeStopped(f, 0.35);
            f.tick(100);
            double destruct = f.gen.destructRpm();
            h.assertTrue(Math.abs(destruct - TurbineBlades.destructRpm(0, 0.35)) < 1e-9, "armed: " + destruct);
            var tag = f.gen.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(tag.getDouble("DestructRpm") == destruct && !f.lp.saveWithoutMetadata(f.l.registryAccess()).contains("DestructRpm"), "saved on the generator only");
            f.edit(f.gen, t -> {
            });
            h.assertTrue(f.gen.destructRpm() == destruct, "and loaded");
            int ticks = 0;
            double before = 0;
            while (ticks < 400 && !f.lp.sheared()) {
                before = f.gen.rpm;
                f.tick(1);
                ticks++;
            }
            h.assertTrue(f.lp.sheared() && before + 2 > destruct && before < destruct + 1e-9, "after the reload the grid took the train on to the same destruct speed: " + before + " vs " + destruct);
            var after = f.gen.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(!after.contains("DestructRpm") && after.getBoolean("Seized"), "spent, and the seized rotor is saved");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aBreakerClosedInStepThatSagsUnderTheWindowIsNotMotoredForFree(GameTestHelper h) {
        run(h, at(23), f -> {
            f.rpm(ShaftDynamics.RATED_RPM);
            f.tie();
            f.setPhase(0);
            h.assertTrue(f.tie.closeBreaker() && f.gen.destructRpm() == 0, "a close in the window arms no destruct speed");
            f.rpm(ShaftDynamics.RATED_RPM - TurbineBlades.SYNC_HOLD_RPM - 200);
            double sagged = f.gen.rpm;
            f.tick(100);
            h.assertTrue(!f.gen.motoring && f.gen.reverseMW == 0 && !f.lp.motoring, "no stalled-motor pull with no destruct speed armed: " + f.gen.reverseMW + " MW");
            h.assertTrue(f.gen.rpm <= sagged + 1e-9, "the shaft is not driven up by the grid: " + f.gen.rpm + " from " + sagged);
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void openingASecondTieDoesNotDisarmTheDestructSpeedWhileTheFirstStaysClosed(GameTestHelper h) {
        run(h, at(24), f -> {
            closeStopped(f, 0.9);
            f.tick(20);
            h.assertTrue(f.gen.destructRpm() > 0 && f.gen.motoring, "armed and motoring");
            BlockPos otherPos = f.root.offset(4, 0, -6);
            f.l.setBlock(otherPos, BwrBlocks.GRID_TIE.get().defaultBlockState(), 3);
            var other = (GridTieBlockEntity) f.l.getBlockEntity(otherPos);
            h.assertTrue(other.bindGenerator(f.gen.getBlockPos()), "a second tie binds the same generator");
            // The second close on the still-stalled shaft draws its own destruct speed. Left to the level's random it can be only a few
            // rpm above the shaft's speed, and the train then shakes itself apart inside the 65 ticks below (a 1-in-20 flake): pin the draw.
            GridTieBlockEntity.testDestructDraw = 0.9;
            try {
                h.assertTrue(other.closeBreaker(), "and closes");
            } finally {
                GridTieBlockEntity.testDestructDraw = Double.NaN;
            }
            double armed = f.gen.destructRpm();
            f.tick(5);
            other.tripBreaker();
            h.assertTrue(f.gen.destructRpm() > 0 && f.gen.destructRpm() == armed, "the first tie still holds the shaft, so the destruct speed stays: " + f.gen.destructRpm());
            f.tick(60);
            h.assertTrue(f.gen.destructRpm() == armed && f.gen.motoring, "and the grid still motors it toward that speed");
            f.tie.tripBreaker();
            h.assertTrue(f.gen.destructRpm() == 0, "the last tie opening releases it");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aTieInAnUnloadedChunkDoesNotLoseTheDestructSpeedWhileItIsAway(GameTestHelper h) {
        run(h, at(25), f -> {
            closeStopped(f, 0.9);
            f.tick(10);
            double armed = f.gen.destructRpm();
            // the tie's chunk unloads while the generator's stays: the generator is saved and read back with the tie elsewhere
            var tag = f.gen.saveWithoutMetadata(f.l.registryAccess());
            h.assertTrue(tag.getLongArray("DestructTies").length == 1, "the saved generator remembers the tie that holds it");
            tag.putLongArray("DestructTies", new long[]{new BlockPos(30_000_000, 100, 30_000_000).asLong()});
            f.gen.loadWithComponents(tag, f.l.registryAccess());
            f.tie = null; // nothing ticks the tie now: it cannot say it holds the shaft
            f.tick(100);
            h.assertTrue(f.gen.destructRpm() == armed, "the destruct speed is still armed after 100 ticks of silence from an unloaded tie: " + f.gen.destructRpm());
            h.assertTrue(!f.gen.motoring, "nothing drives the shaft while the tie is away");
        });
    }

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void theBladeStandIsAnItemHandlerAndDropsWhatItHolds(GameTestHelper h) {
        run(h, at(13), f -> {
            BlockPos stand = f.root.offset(0, 0, -9);
            f.l.setBlock(stand, BwrBlocks.LP_BLADE_STAND.get().defaultBlockState(), 3);
            var items = f.l.getCapability(Capabilities.ItemHandler.BLOCK, stand, Direction.UP);
            h.assertTrue(items != null && items.getSlots() == 2, "a two-saddle item handler");
            h.assertTrue(items.insertItem(0, new ItemStack(Items.IRON_INGOT), false).getCount() == 1, "it takes no iron");
            h.assertTrue(items.insertItem(0, new ItemStack(BwrItems.LP_BLADE_SECTION.get(), 2), false).getCount() == 1, "one section per saddle");
            h.assertTrue(items.insertItem(1, TurbineLoadItem.section(0.7), false).isEmpty(), "a damaged one too");
            h.assertTrue(items.insertItem(1, new ItemStack(BwrItems.LP_BLADE_SECTION.get()), false).getCount() == 1, "full");
            var be = (TurbineStandBlockEntity) f.l.getBlockEntity(stand);
            h.assertTrue(be.count() == 2 && be.getUpdateTag(f.l.registryAccess()).contains("Items"), "it holds two, synced for drawing");
            h.assertTrue(items.extractItem(1, 1, false).is(BwrItems.DAMAGED_LP_BLADE_SECTION.get()), "a hopper takes the damaged one off");
            items.insertItem(1, TurbineLoadItem.section(0.02), false);
            BlockPos casing = f.root.offset(8, 0, -9);
            f.l.setBlock(casing, BwrBlocks.CASING_LAYDOWN_STAND.get().defaultBlockState(), 3);
            h.assertTrue(f.l.getCapability(Capabilities.ItemHandler.BLOCK, casing, Direction.UP) == null, "the casing cradle is not an item handler");
            f.l.destroyBlock(stand, true);
            var drops = f.l.getEntitiesOfClass(ItemEntity.class, new AABB(stand).inflate(3), e -> TurbineLoadItem.isBladeSection(e.getItem()));
            h.assertTrue(drops.size() == 2, "breaking it drops both sections: " + drops.size());
            h.assertTrue(TurbineLoadItem.isGoodSection(TurbineLoadItem.section(0.02)) && !TurbineLoadItem.isGoodSection(TurbineLoadItem.section(0.05)),
                    "a section under 5 % wear is a spare, over it a damaged one");
        });
    }

    // ------------------------------------------------------------------------------------------------ placement by building mods

    @GameTest(template = "empty", timeoutTicks = 400)
    public static void aCompactPlacementByABuildingModBuildsTheFullTurbineOrGivesTheItemBack(GameTestHelper h) {
        run(h, at(14), f -> {
            // Effortless and the like place the default (compact) state and then call setPlacedBy
            var hp = BwrBlocks.HP_TURBINE.get();
            BlockPos p = f.root.offset(-20, 0, 0);
            f.l.setBlock(p, hp.defaultBlockState(), 3);
            hp.setPlacedBy(f.l, p, hp.defaultBlockState(), null, new ItemStack(hp));
            var s = f.l.getBlockState(p);
            h.assertTrue(hp.isFull(s) && hp.complete(f.l, hp.origin(p, s), s), "the full turbine was built, not the one-block miniature: " + s);
            var full = hp.placementState();
            int k = hp.controllerCell(full) == 0 ? 1 : 0;
            BlockPos q = p.above(12);
            BlockPos blocker = q.offset(dev.bwr.mod.eccs.TurbineAssemblyBlock.turn(hp.cellOffset(full, k), full.getValue(dev.bwr.mod.eccs.PumpAssemblyBlock.FACING)));
            f.l.setBlock(blocker, Blocks.STONE.defaultBlockState(), 3);
            f.l.setBlock(q, hp.defaultBlockState(), 3);
            hp.setPlacedBy(f.l, q, hp.defaultBlockState(), null, new ItemStack(hp));
            h.assertTrue(f.l.getBlockState(q).isAir() && f.l.getBlockState(blocker).is(Blocks.STONE), "no room: nothing is left there and the blocker stands");
            h.assertTrue(f.l.getEntitiesOfClass(ItemEntity.class, new AABB(q).inflate(2), e -> e.getItem().is(hp.asItem())).size() == 1, "and the item came back");
        });
    }
}
