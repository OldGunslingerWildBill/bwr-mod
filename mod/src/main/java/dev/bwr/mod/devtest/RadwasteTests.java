package dev.bwr.mod.devtest;

import dev.bwr.core.radwaste.ActivityBank;
import dev.bwr.core.radwaste.LiquidWaste;
import dev.bwr.core.radwaste.WastePackage;
import dev.bwr.mod.fuel.BwrDataComponents;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.radiation.RadiationSources;
import dev.bwr.mod.radwaste.*;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;

/**
 * The radwaste system: water in, cleaned water out with the activity on the resin; the sample readout; a discharge counted as a release; resin to a
 * HIC; items compacted into a drum; decay and dose; save and load; and a world without radwaste unchanged. Namespace {@code bwrradwaste}. No client types here.
 */
@GameTestHolder("bwrradwaste")
@PrefixGameTestTemplate(false)
public final class RadwasteTests {
    private RadwasteTests() {}

    private static void clear(ServerLevel l, BlockPos a, BlockPos b) {
        for (BlockPos p : BlockPos.betweenClosed(a, b)) if (!l.getBlockState(p).isAir()) l.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
    }

    private static void load(ServerLevel l, BlockPos at) {
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) l.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
    }

    private static ServerLevel fixture(GameTestHelper h, BlockPos origin) {
        var l = h.getLevel();
        load(l, origin);
        clear(l, origin.offset(-12, -2, -16), origin.offset(72, 16, 24));
        return l;
    }

    private static BlockPos place(ServerLevel l, BigMachineBlock b, BlockPos root, Direction facing) {
        var s = b.controllerState(facing);
        l.setBlock(root, s, 3);
        b.setPlacedBy(l, root, s, null, new ItemStack(b));
        return root;
    }

    private static BlockEntity be(ServerLevel l, BlockPos root) { return l.getBlockEntity(root); }

    /** A pipe run from the cell outside one flange to the cell outside another, through air only. */
    private static void pipe(ServerLevel l, BigMachineBlock a, BlockPos aRoot, String aRole, BigMachineBlock b, BlockPos bRoot, String bRole) {
        var la = a.layoutOf();
        var lb = b.layoutOf();
        var af = l.getBlockState(aRoot).getValue(BigMachineBlock.FACING);
        var bf = l.getBlockState(bRoot).getValue(BigMachineBlock.FACING);
        var from = la.portPos(aRoot, af, la.port(aRole)).relative(la.portFace(la.port(aRole), af));
        var to = lb.portPos(bRoot, bf, lb.port(bRole)).relative(lb.portFace(lb.port(bRole), bf));
        int x0 = Math.min(from.getX(), to.getX()) - 6, x1 = Math.max(from.getX(), to.getX()) + 6;
        int y0 = Math.min(from.getY(), to.getY()) - 3, y1 = Math.max(from.getY(), to.getY()) + 6;
        int z0 = Math.min(from.getZ(), to.getZ()) - 6, z1 = Math.max(from.getZ(), to.getZ()) + 6;
        Map<BlockPos, BlockPos> prev = new HashMap<>();
        var q = new ArrayDeque<BlockPos>();
        prev.put(from, from);
        q.add(from);
        while (!q.isEmpty() && !prev.containsKey(to)) {
            var c = q.remove();
            for (Direction d : Direction.values()) {
                var n = c.relative(d);
                if (n.getX() < x0 || n.getX() > x1 || n.getY() < y0 || n.getY() > y1 || n.getZ() < z0 || n.getZ() > z1) continue;
                if (prev.containsKey(n) || !l.getBlockState(n).isAir()) continue;
                prev.put(n, c);
                q.add(n);
            }
        }
        if (!prev.containsKey(to)) throw new AssertionError("no pipe route between " + aRole + " and " + bRole);
        var run = new java.util.ArrayList<BlockPos>();
        for (var p = to; ; p = prev.get(p)) { run.add(p); if (p.equals(from)) break; }
        var pipe = BwrBlocks.HIGH_PRESSURE_WATER_PIPE.get();
        for (var p : run) l.setBlock(p, pipe.defaultBlockState(), 3);
        for (var p : run) l.setBlock(p, pipe.stateWithConnections(l, p), 3);
        for (var p : run) dev.bwr.mod.piping.PipeTopology.changed(l, p);
    }

    private static void power(RadwasteBlockEntity be) { be.energy().setStored(be.energy().getMaxEnergyStored()); }

    // ------------------------------------------------------------------------------------------------------------------------------------------

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 400)
    public static void contaminatedWaterGoesInAndCleanedWaterComesOutWithTheActivityOnTheResin(GameTestHelper h) {
        var o = new BlockPos(15000, 210, 15000);
        var l = fixture(h, o);
        var cb = BwrBlocks.RADWASTE_COLLECTOR_TANK.get();
        var sk = BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get();
        var sb = BwrBlocks.RADWASTE_SAMPLE_TANK.get();
        var cr = place(l, cb, o, Direction.NORTH);
        var kr = place(l, sk, o.offset(16, 0, 0), Direction.NORTH);
        var sr = place(l, sb, o.offset(32, 0, 0), Direction.NORTH);
        pipe(l, cb, cr, "OUTLET", sk, kr, "INLET");
        pipe(l, sk, kr, "OUTLET", sb, sr, "INLET");
        var collector = (CollectorTankBlockEntity) be(l, cr);
        var skid = (FilterSkidBlockEntity) be(l, kr);
        var sample = (SampleTankBlockEntity) be(l, sr);
        // water in through the inlet flange handler, carrying activity (the RWCU reject's component)
        var inlet = collector.inlet();
        var water = new FluidStack(net.minecraft.world.level.material.Fluids.WATER, 2000);
        water.set(BwrDataComponents.WATER_ACTIVITY.get(), new WaterActivity(1.0e6, 0.02));
        h.assertTrue(inlet.fill(water, IFluidHandler.FluidAction.EXECUTE) == 2000, "the collector did not take 2000 kg");
        double bqIn = collector.tank().bank().totalBq();
        h.assertTrue(Math.abs(bqIn - 2.0e9) < 1e3, "the water did not bring its activity: " + bqIn);
        skid.bed().addCharge();
        skid.bed().addCharge();
        skid.bed().fitCartridge();
        skid.setRunning(true);
        for (int i = 0; i < 2100; i++) { power(skid); skid.serverTick(l); }
        h.assertTrue(collector.tank().kg() < 1.0, "the collector was not emptied: " + collector.tank().kg());
        h.assertTrue(Math.abs(sample.tank().kg() - 2000) < 1.0, "the sample tank did not get the water: " + sample.tank().kg());
        double out = sample.tank().bank().totalBq();
        double held = skid.bed().resinBank().totalBq() + skid.bed().cartridgeBank().totalBq();
        h.assertTrue(out < bqIn * 0.03, "the water is not cleaned: " + out + " of " + bqIn);
        h.assertTrue(Math.abs(out + held + collector.tank().bank().totalBq() - bqIn) < bqIn * 1e-6, "activity was not conserved: " + (out + held) + " vs " + bqIn);
        h.assertTrue(skid.bed().resinBank().totalBq() > bqIn * 0.5 && skid.bed().cartridgeBank().totalBq() > 0, "the activity is not on the resin and the cartridge");
        h.assertTrue(sample.tank().ionG() < 2000 * 0.02 * 0.1, "the ions were not removed: " + sample.tank().ionG());
        h.assertTrue(skid.gammaWattsNow(l.getGameTime()) > 0, "the loaded skid is not a gamma source");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 300)
    public static void theSkidDoesNothingUntilToldAndWithoutALineItMovesNoWater(GameTestHelper h) {
        var o = new BlockPos(15100, 210, 15000);
        var l = fixture(h, o);
        var sk = BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get();
        var kr = place(l, sk, o, Direction.NORTH);
        var skid = (FilterSkidBlockEntity) be(l, kr);
        h.assertTrue(!skid.ticks() && !skid.running(), "an idle skid asks to tick");
        var collector = (CollectorTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_COLLECTOR_TANK.get(), o.offset(12, 0, 0), Direction.NORTH));
        h.assertTrue(!collector.ticks(), "a collector tank asks to tick");
        skid.setRunning(true);
        power(skid);
        skid.serverTick(l);
        h.assertTrue(skid.flowKgPerS() == 0 && skid.statusText().startsWith("No line"), "a skid with no lines moved water: " + skid.statusText());
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 300)
    public static void theSampleTankReadsTheConcentrationAndTheSampleGoesStaleWhenTheWaterChanges(GameTestHelper h) {
        var o = new BlockPos(15200, 210, 15000);
        var l = fixture(h, o);
        var sr = place(l, BwrBlocks.RADWASTE_SAMPLE_TANK.get(), o, Direction.NORTH);
        var t = (SampleTankBlockEntity) be(l, sr);
        t.accept(new LiquidWaste.Portion(1000, 10, ActivityBank.crud(1000 * 500.0)));
        h.assertTrue(!t.sampled(), "sampled before anyone sampled");
        t.takeSample();
        h.assertTrue(t.sampled() && Math.abs(t.sampleBqPerKg() - 500) < 1e-6, "the sample concentration: " + t.sampleBqPerKg());
        h.assertTrue(t.sampleFraction() > 0.5 && t.sampleFraction() < 20, "the share of the limit: " + t.sampleFraction());
        h.assertTrue(Math.abs(t.sampleConductivity() - (0.01 * 1000 * 2.0 + 0.06)) < 0.01, "the conductivity: " + t.sampleConductivity());
        h.assertTrue(!t.sampleStale(), "a fresh sample reads stale");
        var readout = t.readout();
        h.assertTrue(readout.lines().stream().anyMatch(x -> x.label().equals("Sample concentration") && x.value().contains("5.00e+02")), "the readout does not show the sample");
        t.accept(new LiquidWaste.Portion(100, 0, new ActivityBank()));
        h.assertTrue(t.sampleStale() && t.readout().headline().contains("stale"), "adding water did not make the sample stale");
        t.takeSample();
        h.assertTrue(!t.sampleStale() && t.sampleBqPerKg() < 500, "a new sample is not fresh or did not see the dilution");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 300)
    public static void aDischargeIsCountedAsAReleaseAndOneAboveTheLimitIsFlaggedAndNothingStopsIt(GameTestHelper h) {
        var o = new BlockPos(15300, 210, 15000);
        var l = fixture(h, o);
        var sr = place(l, BwrBlocks.RADWASTE_SAMPLE_TANK.get(), o, Direction.NORTH);
        var t = (SampleTankBlockEntity) be(l, sr);
        t.accept(new LiquidWaste.Portion(1000, 0, ActivityBank.crud(1000 * 1.0e5)));
        double bq = t.tank().bank().totalBq();
        t.takeSample();
        h.assertTrue(t.sampleFraction() > 100, "the hot water does not read over the limit: " + t.sampleFraction());
        t.setDischarging(true);
        h.assertTrue(t.ticks() && !t.recycling(), "discharge did not start or left recycling on");
        for (int i = 0; i < 1000; i++) { power(t); t.serverTick(l); }
        t.setDischarging(false);
        var led = t.ledger();
        h.assertTrue(led.totalKg() > 490 && led.totalKg() < 510, "released water after 1000 ticks at 10 kg/s: " + led.totalKg());
        h.assertTrue(Math.abs(led.totalBq() - (bq - t.tank().bank().totalBq())) < bq * 1e-6, "the ledger does not match what left the tank");
        h.assertTrue(led.overLimitBatches() == led.batches() && led.batches() > 0 && led.overLimitBq() == led.totalBq(), "an over-limit release was not flagged: " + led.overLimitBatches() + "/" + led.batches());
        h.assertTrue(led.worstFraction() > 100, "worst fraction " + led.worstFraction());
        // a clean batch is counted but not flagged
        var clean = (SampleTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_SAMPLE_TANK.get(), o.offset(10, 0, 0), Direction.NORTH));
        clean.accept(new LiquidWaste.Portion(500, 0, ActivityBank.crud(500 * 1.0)));
        clean.setDischarging(true);
        for (int i = 0; i < 400; i++) { power(clean); clean.serverTick(l); }
        clean.setDischarging(false);
        h.assertTrue(clean.ledger().totalKg() > 100 && clean.ledger().overLimitBatches() == 0, "a clean discharge was flagged or not counted: " + clean.ledger().totalKg());
        // recycling with no line to a condensate tank sends nothing anywhere and counts nothing as released
        var idle = (SampleTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_SAMPLE_TANK.get(), o.offset(20, 0, 0), Direction.NORTH));
        idle.accept(new LiquidWaste.Portion(300, 0, ActivityBank.crud(300 * 10.0)));
        idle.setRecycling(true);
        for (int i = 0; i < 100; i++) { power(idle); idle.serverTick(l); }
        h.assertTrue(Math.abs(idle.tank().kg() - 300) < 1e-6 && !idle.ledger().any(), "recycling with no line lost water or counted a release: " + idle.tank().kg());
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 600)
    public static void spentResinFillsADewateredHicThroughTheLinesAndTheItemCarriesTheLoad(GameTestHelper h) {
        var o = new BlockPos(15400, 210, 15000);
        var l = fixture(h, o);
        var rb = BwrBlocks.SPENT_RESIN_TANK.get();
        var hb = BwrBlocks.HIC_DEWATERING_STATION.get();
        var cb = BwrBlocks.RADWASTE_COLLECTOR_TANK.get();
        var rr = place(l, rb, o, Direction.NORTH);
        var hr = place(l, hb, o.offset(16, 0, 0), Direction.NORTH);
        var cr = place(l, cb, o.offset(34, 0, 0), Direction.NORTH);
        pipe(l, rb, rr, "SLURRY_OUT", hb, hr, "SLURRY_IN");
        pipe(l, hb, hr, "DEWATER_OUT", cb, cr, "INLET");
        var tank = (SpentResinTankBlockEntity) be(l, rr);
        var station = (HicStationBlockEntity) be(l, hr);
        var collector = (CollectorTankBlockEntity) be(l, cr);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        // spent RWCU elements by hand: 20 L each, with their activity
        var elements = dev.bwr.mod.rwcu.SpentResinItem.make(5.0e11, 10, 20, 10);
        player.setItemInHand(InteractionHand.MAIN_HAND, elements);
        h.assertTrue(tank.useItem(player, elements, InteractionHand.MAIN_HAND), "the tank refused spent elements");
        h.assertTrue(elements.isEmpty() && Math.abs(tank.litres() - 200) < 1e-6, "ten elements are not 200 L: " + tank.litres());
        double bq = tank.bank().totalBq();
        h.assertTrue(Math.abs(bq - 5.0e12) < 1e6, "the elements' activity is not in the tank: " + bq);
        // load an empty HIC, fill
        var empty = new ItemStack(BwrItems.HIGH_INTEGRITY_CONTAINER.get());
        h.assertTrue(station.useItem(player, empty, InteractionHand.MAIN_HAND) && station.present(), "the HIC did not load");
        h.assertTrue(station.startFill(), "fill refused");
        for (int i = 0; i < 400; i++) { power(station); station.serverTick(l); }
        h.assertTrue(tank.litres() < 1 && Math.abs(station.hic().litres - 200) < 1e-3, "the resin did not move: tank " + tank.litres() + " hic " + station.hic().litres);
        h.assertTrue(Math.abs(station.hic().freeWaterKg - 400) < 1e-3 && !station.hic().dewatered, "free water or dewatered flag: " + station.hic().freeWaterKg);
        h.assertTrue(station.job() == HicStationBlockEntity.Job.IDLE, "the fill did not stop when the tank was empty");
        // dewater: no power, no progress; then the whole time
        h.assertTrue(station.startDewater(), "dewater refused");
        station.stepDewater(100, 0.0);
        h.assertTrue(!station.hic().dewatered, "dewatered with no power");
        station.stepDewater(12000, 1.0);
        h.assertTrue(station.hic().dewatered && station.hic().freeWaterKg == 0, "the HIC was not dewatered");
        h.assertTrue(Math.abs(collector.tank().kg() - 400) < 1e-3, "the decant water did not reach the collector: " + collector.tank().kg());
        double decantShare = collector.tank().bank().totalBq() / bq;
        h.assertTrue(decantShare > 0.009 && decantShare < 0.011, "the decant took " + decantShare + " of the activity");
        // take it: the item carries litres, activity and fill day
        var out = station.take();
        var data = out.get(BwrDataComponents.WASTE_LOAD.get());
        h.assertTrue(data != null && Math.abs(data.litres() - 200) < 1e-3 && data.dewatered() && data.fillTick() >= 0, "the HIC item does not carry its load");
        double itemBq = data.toPackage().bank.totalBq();
        h.assertTrue(Math.abs(itemBq - bq * 0.99) < bq * 1e-3, "the HIC activity: " + itemBq + " of " + bq);
        h.assertTrue(!station.present(), "the bay still holds a container");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 400)
    public static void itemsAreCompactedIntoADrumThirtyTwoToADrumWithTheirActivity(GameTestHelper h) {
        var o = new BlockPos(15500, 210, 15000);
        var l = fixture(h, o);
        var cr = place(l, BwrBlocks.WASTE_DRUM_COMPACTOR.get(), o, Direction.NORTH);
        var c = (DrumCompactorBlockEntity) be(l, cr);
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var blades = new ItemStack(BwrItems.DAMAGED_LP_BLADE_SECTION.get(), 40);
        h.assertTrue(DrumCompactorBlockEntity.isWaste(blades), "a tagged item is not waste");
        h.assertTrue(!DrumCompactorBlockEntity.isWaste(new ItemStack(net.minecraft.world.item.Items.STONE)), "stone is waste");
        h.assertTrue(!DrumCompactorBlockEntity.isWaste(dev.bwr.mod.rwcu.SpentResinItem.make(1e9, 0, 0, 1)), "wet spent resin goes in the compactor");
        // a used cartridge with its own load
        var p = new WastePackage();
        p.bank.addCrud(1.0e10);
        p.stampTick = l.getGameTime();
        p.packs = 1;
        var cart = new ItemStack(BwrItems.RADWASTE_PREFILTER_CARTRIDGE.get());
        cart.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(p));
        h.assertTrue(DrumCompactorBlockEntity.isWaste(cart), "a spent cartridge is not waste");
        h.assertTrue(c.useItem(player, cart, InteractionHand.MAIN_HAND), "the cartridge was not taken");
        // no drum: it cannot pack
        c.setRunning(true);
        h.assertTrue(c.step(400, 1.0) == 0, "it packed with no drum in the bay");
        h.assertTrue(c.useItem(player, new ItemStack(BwrItems.WASTE_DRUM.get()), InteractionHand.MAIN_HAND) && c.hasDrum(), "the drum did not load");
        // no power: no progress
        h.assertTrue(c.step(400, 0.0) == 0, "it packed with no power");
        int made = 0;
        for (int round = 0; round < 60 && made < 33; round++) {
            if (!blades.isEmpty()) c.useItem(player, blades, InteractionHand.MAIN_HAND);
            made += c.step(40, 1.0);
        }
        h.assertTrue(made == 32 && c.drum().packs == 32, "32 packs make a drum: " + made);
        h.assertTrue(c.step(400, 1.0) == 0 && c.statusText().contains("full"), "a full drum took more");
        // slot 0 is the cartridge (its own 1e10 Bq), then 31 nominal items
        double bq = c.drum().bankAt(l.getGameTime()).totalBq();
        double expect = 1.0e10 + 31 * WastePackage.DEFAULT_PACK_BQ;
        h.assertTrue(Math.abs(bq / expect - 1) < 0.01, "the drum's activity " + bq + " vs " + expect);
        h.assertTrue(blades.getCount() < 40, "the compactor took no blade sections from the stack");
        h.assertTrue(Math.abs(c.drum().litres - 32 * 5.0) < 1e-9, "the drum volume: " + c.drum().litres);
        var item = c.takeDrum();
        var data = item.get(BwrDataComponents.WASTE_LOAD.get());
        h.assertTrue(data != null && data.packs() == 32 && !c.hasDrum(), "the drum item does not carry 32 packs");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 400)
    public static void drumsAndHicsDecayWithTheMixedHalfLifeAndGiveDoseThroughTheRadiationField(GameTestHelper h) {
        var o = new BlockPos(15600, 210, 15000);
        var l = fixture(h, o);
        long now = l.getGameTime();
        var drumPos = o;
        var hicPos = o.offset(12, 0, 0);
        l.setBlock(drumPos, BwrBlocks.WASTE_DRUM.get().defaultBlockState(), 3);
        place(l, BwrBlocks.HIGH_INTEGRITY_CONTAINER.get(), hicPos, Direction.NORTH);
        var drum = (WasteContainerBlockEntity) be(l, drumPos);
        var hic = (WasteContainerBlockEntity) be(l, hicPos);
        var fresh = new WastePackage();
        fresh.bank.addCrud(1.0e11);
        fresh.packs = 32;
        fresh.litres = 160;
        fresh.stampTick = now;
        fresh.fillTick = now;
        drum.setPack(fresh.copy());
        var aged = fresh.copy();
        aged.stampTick = now - 24000L * 365; // filled a year ago
        hic.setPack(aged);
        var atDrum = Vec3.atCenterOf(drumPos).add(2, 0, 0);
        var atHic = hic.center().add(2, 0, 0);
        double dDrum = RadiationSources.doseRateMsvPerHour(l, atDrum);
        double dHic = RadiationSources.doseRateMsvPerHour(l, atHic);
        double wFresh = fresh.bankAt(now).gammaWatts();
        double expectDrum = dev.bwr.core.radiation.DoseModel.pointSourceMsvPerH(wFresh, 2.0, WastePackage.DRUM_TRANSMISSION);
        h.assertTrue(dDrum > 0 && Math.abs(dDrum / expectDrum - 1) < 0.2, "the drum's dose " + dDrum + " vs " + expectDrum);
        double wAged = aged.bankAt(now).gammaWatts();
        h.assertTrue(wAged < wFresh * 0.8 && wAged > wFresh * 0.3, "a year of decay: " + wAged + " of " + wFresh);
        double expectHic = dev.bwr.core.radiation.DoseModel.pointSourceMsvPerH(wAged, 2.0, WastePackage.HIC_TRANSMISSION);
        h.assertTrue(dHic > 0 && Math.abs(dHic / expectHic - 1) < 0.2, "the aged HIC's dose " + dHic + " vs " + expectHic);
        // a stored year is stored: the bank is unchanged until someone advances it
        h.assertTrue(hic.pack().bank.totalBq() == 1.0e11, "reading the dose changed the stored activity");
        // shielding: blocks between the drum and a person cut the dose
        var behind = Vec3.atCenterOf(drumPos).add(5, 0, 0);
        double open = RadiationSources.doseRateMsvPerHour(l, behind);
        for (int dy = 0; dy < 2; dy++) for (int dz = -1; dz <= 1; dz++) for (int dx = 1; dx <= 2; dx++) l.setBlock(drumPos.offset(dx, dy, dz), Blocks.STONE.defaultBlockState(), 3);
        double shielded = RadiationSources.doseRateMsvPerHour(l, behind);
        h.assertTrue(open > 0 && shielded < open * 0.5, "two blocks of stone did not shield the drum: " + open + " -> " + shielded);
        // a packed drum in a pack shines at the carrier
        var player = h.makeMockPlayer(GameType.SURVIVAL);
        var carried = new ItemStack(BwrItems.WASTE_DRUM.get());
        carried.set(BwrDataComponents.WASTE_LOAD.get(), WasteLoadData.of(fresh));
        player.getInventory().add(carried);
        player.setPos(o.getX() + 0.5, o.getY() + 60, o.getZ() + 40.5);
        double near = RadiationSources.doseRateMsvPerHour(l, player.position().add(1.5, 1, 0));
        h.assertTrue(near > 0, "a drum in a pack gives no dose");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 400)
    public static void everyRadwasteMachineAndPackageSavesAndLoadsWhatItHolds(GameTestHelper h) {
        var o = new BlockPos(15700, 210, 15000);
        var l = fixture(h, o);
        var reg = l.registryAccess();
        long now = l.getGameTime();
        var cb = (CollectorTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_COLLECTOR_TANK.get(), o, Direction.NORTH));
        cb.accept(1234, 50, ActivityBank.crud(7.5e9));
        var sk = (FilterSkidBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get(), o.offset(12, 0, 0), Direction.NORTH));
        sk.bed().addCharge();
        sk.bed().addCharge();
        sk.bed().fitCartridge();
        sk.bed().process(new LiquidWaste.Portion(100, 5, ActivityBank.crud(1e9)));
        sk.setRunning(true);
        var sm = (SampleTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_SAMPLE_TANK.get(), o.offset(24, 0, 0), Direction.NORTH));
        sm.accept(new LiquidWaste.Portion(800, 3, ActivityBank.crud(4e8)));
        sm.takeSample();
        sm.setDischarging(true);
        for (int i = 0; i < 100; i++) { power(sm); sm.serverTick(l); }
        sm.setDischarging(false);
        var rt = (SpentResinTankBlockEntity) be(l, place(l, BwrBlocks.SPENT_RESIN_TANK.get(), o.offset(32, 0, 0), Direction.NORTH));
        rt.acceptResin(500, ActivityBank.crud(3e11));
        var hs = (HicStationBlockEntity) be(l, place(l, BwrBlocks.HIC_DEWATERING_STATION.get(), o.offset(0, 0, -12), Direction.NORTH));
        hs.load();
        hs.hic().litres = 300;
        hs.hic().freeWaterKg = 600;
        hs.hic().bank.addCrud(2e11);
        hs.hic().stampTick = now;
        hs.hic().fillTick = now;
        var dc = (DrumCompactorBlockEntity) be(l, place(l, BwrBlocks.WASTE_DRUM_COMPACTOR.get(), o.offset(14, 0, -12), Direction.NORTH));
        dc.loadDrum();
        dc.inputs().insertItem(0, new ItemStack(BwrItems.DAMAGED_LP_BLADE_SECTION.get(), 5), false);
        dc.step(400, 1.0);
        RadwasteBlockEntity[] all = {cb, sk, sm, rt, hs, dc};
        for (var original : all) {
            var tag = original.saveWithFullMetadata(reg);
            var copy = BlockEntity.loadStatic(original.getBlockPos(), original.getBlockState(), tag, reg);
            h.assertTrue(copy != null && copy.getClass() == original.getClass(), "no block entity came back for " + original.getClass().getSimpleName());
            // the removal efficiency is a reading of the last step, not state
            var a = original.readout().lines().stream().filter(x -> !x.label().equals("Removal efficiency")).toList();
            var b = ((RadwasteBlockEntity) copy).readout().lines().stream().filter(x -> !x.label().equals("Removal efficiency")).toList();
            h.assertTrue(a.equals(b), original.getClass().getSimpleName() + " changed over save and load");
        }
        var copySkid = (FilterSkidBlockEntity) BlockEntity.loadStatic(sk.getBlockPos(), sk.getBlockState(), sk.saveWithFullMetadata(reg), reg);
        h.assertTrue(copySkid.running() && copySkid.bed().charges() == 2 && copySkid.bed().cartridge(), "the skid lost its bed or its run state");
        var copySample = (SampleTankBlockEntity) BlockEntity.loadStatic(sm.getBlockPos(), sm.getBlockState(), sm.saveWithFullMetadata(reg), reg);
        h.assertTrue(copySample.ledger().batches() == sm.ledger().batches() && copySample.ledger().totalBq() == sm.ledger().totalBq() && copySample.sampled(), "the release ledger or the sample was lost");
        // the package component: codec and stream codec round trips
        var pack = new WastePackage();
        pack.bank.addCrud(9e9);
        pack.packs = 7;
        pack.litres = 35;
        pack.stampTick = 123;
        pack.fillTick = 100;
        pack.dewatered = true;
        pack.freeWaterKg = 1.5;
        var data = WasteLoadData.of(pack);
        var nbt = WasteLoadData.CODEC.encodeStart(NbtOps.INSTANCE, data).getOrThrow();
        var back = WasteLoadData.CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
        h.assertTrue(back.equals(data), "the waste load changed over the codec");
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), reg);
        WasteLoadData.STREAM_CODEC.encode(buf, data);
        h.assertTrue(WasteLoadData.STREAM_CODEC.decode(buf).equals(data), "the waste load changed over the network codec");
        // a placed drum keeps its load through its own save, and is dropped with it
        var drumPos = o.offset(24, 0, -12);
        l.setBlock(drumPos, BwrBlocks.WASTE_DRUM.get().defaultBlockState(), 3);
        var wc = (WasteContainerBlockEntity) be(l, drumPos);
        wc.setPack(pack);
        var wcCopy = (WasteContainerBlockEntity) BlockEntity.loadStatic(drumPos, l.getBlockState(drumPos), wc.saveWithFullMetadata(reg), reg);
        h.assertTrue(WasteLoadData.of(wcCopy.pack()).equals(data), "a placed drum lost its load over save and load");
        var drops = net.minecraft.world.level.block.Block.getDrops(l.getBlockState(drumPos), l, drumPos, wc);
        h.assertTrue(drops.size() == 1 && data.equals(drops.get(0).get(BwrDataComponents.WASTE_LOAD.get())), "a broken drum did not drop itself with its load");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 300)
    public static void aWorldWithoutRadwasteIsUnchangedAndSpentResinStaysWhatItWas(GameTestHelper h) {
        var o = new BlockPos(15800, 210, 15000);
        var l = fixture(h, o);
        var far = Vec3.atCenterOf(o);
        double base = RadiationSources.doseRateMsvPerHour(l, far);
        int before = WasteSources.count(l);
        var elements = dev.bwr.mod.rwcu.SpentResinItem.make(1.0e12, 5, 5, 1);
        h.assertTrue(dev.bwr.mod.rwcu.SpentResinItem.activityBq(elements) == 1.0e12 && !elements.has(BwrDataComponents.WASTE_LOAD.get()), "spent resin changed");
        h.assertTrue(WasteSources.count(l) == before, "radwaste emitters appeared by themselves");
        var cb = (CollectorTankBlockEntity) be(l, place(l, BwrBlocks.RADWASTE_COLLECTOR_TANK.get(), o, Direction.NORTH));
        h.assertTrue(cb.tank().kg() == 0 && cb.tank().bank().isEmpty() && cb.readout().headline().equals("Empty"), "a new collector tank is not empty");
        h.assertTrue(Math.abs(RadiationSources.doseRateMsvPerHour(l, far) - base) <= 1e-12 + base * 0.001, "an empty tank radiates");
        h.assertTrue(WasteSources.count(l) == before + 1, "the tank is not registered as an emitter");
        l.removeBlock(o, false);
        h.assertTrue(WasteSources.count(l) == before, "a removed tank is still an emitter");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 300)
    public static void aHicIsATwoByTwoByTwoThatBreaksAsOneAndDropsItsLoadAndItemHatchesTakeOnlyTheirItems(GameTestHelper h) {
        var o = new BlockPos(15900, 210, 15000);
        var l = fixture(h, o);
        var hb = BwrBlocks.HIGH_INTEGRITY_CONTAINER.get();
        var root = place(l, hb, o, Direction.NORTH);
        int cells = 0;
        for (var c : hb.layoutOf().cells) if (l.getBlockState(hb.layoutOf().world(root, Direction.NORTH, c)).is(hb)) cells++;
        h.assertTrue(cells == 8 && hb.layoutOf().count() == 8, "a HIC is not eight cells: " + cells);
        var be = (WasteContainerBlockEntity) be(l, root);
        var pack = new WastePackage();
        pack.bank.addCrud(3e10);
        pack.litres = 400;
        pack.dewatered = true;
        pack.stampTick = l.getGameTime();
        pack.fillTick = l.getGameTime();
        be.setPack(pack);
        var data = WasteLoadData.of(pack);
        var drops = net.minecraft.world.level.block.Block.getDrops(l.getBlockState(root), l, root, be);
        h.assertTrue(drops.size() == 1 && data.equals(drops.get(0).get(BwrDataComponents.WASTE_LOAD.get())), "a broken HIC did not drop itself with its load");
        var stack = new ItemStack(BwrItems.HIGH_INTEGRITY_CONTAINER.get());
        stack.set(BwrDataComponents.WASTE_LOAD.get(), data);
        var fresh = (WasteContainerBlockEntity) be(l, root);
        fresh.setPack(new WastePackage());
        fresh.applyComponentsFromItemStack(stack);
        h.assertTrue(WasteLoadData.of(fresh.pack()).equals(data), "a placed HIC item did not hand its load to the block entity");
        l.removeBlock(hb.layoutOf().world(root, Direction.NORTH, hb.layoutOf().cells.get(hb.layoutOf().cells.size() - 1)), false);
        int left = 0;
        for (var c : hb.layoutOf().cells) if (l.getBlockState(hb.layoutOf().world(root, Direction.NORTH, c)).is(hb)) left++;
        h.assertTrue(left == 0, "breaking one cell left " + left + " cells of the HIC");
        // item hatches: the skid's resin hopper, the station's bay opening, the compactor's loading hatch and drum door
        var sb = BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get();
        var skr = place(l, sb, o.offset(16, 0, 0), Direction.NORTH);
        var skid = (FilterSkidBlockEntity) be(l, skr);
        var lay = sb.layoutOf();
        var hopper = lay.world(skr, Direction.NORTH, lay.cell(lay.port("RESIN_FILL").ordinal()));
        var hopperFace = lay.portFace(lay.port("RESIN_FILL"), Direction.NORTH);
        var resinCap = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, hopper, hopperFace);
        h.assertTrue(resinCap != null, "no item hatch on the resin hopper");
        var left9 = resinCap.insertItem(0, new ItemStack(BwrItems.ION_EXCHANGE_RESIN.get(), 11), false);
        h.assertTrue(skid.bed().charges() == 8 && left9.getCount() == 3, "the hopper did not stop at eight charges: " + skid.bed().charges());
        h.assertTrue(resinCap.insertItem(0, new ItemStack(net.minecraft.world.item.Items.STONE, 4), false).getCount() == 4, "the hopper took stone");
        // a water pipe joins a water flange and not an item hatch
        var inletFace = lay.portFace(lay.port("INLET"), Direction.NORTH);
        var inletCell = lay.world(skr, Direction.NORTH, lay.cell(lay.port("INLET").ordinal()));
        h.assertTrue(dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(l.getBlockState(inletCell), inletFace), "the inlet flange takes no water pipe");
        h.assertTrue(!dev.bwr.mod.water.WaterLineNetwork.acceptsLineOn(l.getBlockState(hopper), hopperFace), "a water pipe joins the resin hopper");
        var cb = BwrBlocks.WASTE_DRUM_COMPACTOR.get();
        var cr = place(l, cb, o.offset(30, 0, 0), Direction.NORTH);
        var press = (DrumCompactorBlockEntity) be(l, cr);
        var cl = cb.layoutOf();
        var door = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, cl.world(cr, Direction.NORTH, cl.cell(cl.port("DRUM_HATCH").ordinal())), cl.portFace(cl.port("DRUM_HATCH"), Direction.NORTH));
        var chute = l.getCapability(net.neoforged.neoforge.capabilities.Capabilities.ItemHandler.BLOCK, cl.world(cr, Direction.NORTH, cl.cell(cl.port("WASTE_IN").ordinal())), cl.portFace(cl.port("WASTE_IN"), Direction.NORTH));
        h.assertTrue(door != null && chute != null, "the compactor has no item hatches");
        h.assertTrue(door.insertItem(0, new ItemStack(BwrItems.WASTE_DRUM.get()), false).isEmpty() && press.hasDrum(), "the drum door did not take an empty drum");
        h.assertTrue(chute.insertItem(0, new ItemStack(BwrItems.DAMAGED_LP_BLADE_SECTION.get(), 1), false).isEmpty(), "the loading hatch did not take waste");
        h.assertTrue(!chute.insertItem(0, new ItemStack(net.minecraft.world.item.Items.DIRT, 1), false).isEmpty(), "the loading hatch took dirt");
        h.assertTrue(door.extractItem(0, 1, false).is(BwrItems.WASTE_DRUM.get()) && !press.hasDrum(), "the drum door did not give the drum back");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrradwaste", batch = "radwastebatch", timeoutTicks = 400)
    public static void aDischargeFlangePipedToACollectorTankIsAnotherPassNotARelease(GameTestHelper h) {
        var o = new BlockPos(16000, 210, 15000);
        var l = fixture(h, o);
        var sb = BwrBlocks.RADWASTE_SAMPLE_TANK.get();
        var cb = BwrBlocks.RADWASTE_COLLECTOR_TANK.get();
        var sr = place(l, sb, o, Direction.NORTH);
        var cr = place(l, cb, o.offset(16, 0, 0), Direction.NORTH);
        pipe(l, sb, sr, "DISCHARGE_OUT", cb, cr, "INLET");
        var sample = (SampleTankBlockEntity) be(l, sr);
        var collector = (CollectorTankBlockEntity) be(l, cr);
        sample.accept(new LiquidWaste.Portion(300, 0, ActivityBank.crud(300 * 1.0e5)));
        double bq = sample.tank().bank().totalBq();
        sample.setDischarging(true);
        for (int i = 0; i < 400; i++) { power(sample); sample.serverTick(l); }
        sample.setDischarging(false);
        h.assertTrue(collector.tank().kg() > 190 && !sample.ledger().any(), "the water did not go back to the collector, or was counted as released: " + collector.tank().kg());
        h.assertTrue(Math.abs(collector.tank().bank().totalBq() + sample.tank().bank().totalBq() - bq) < bq * 1e-6, "activity was lost on the way back");
        h.succeed();
    }
}
