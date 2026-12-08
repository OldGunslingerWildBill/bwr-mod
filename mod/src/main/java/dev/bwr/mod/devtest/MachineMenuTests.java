package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.containment.HydrogenRecombinerBlockEntity;
import dev.bwr.mod.gui.MachineMenu;
import dev.bwr.mod.gui.MachineMenu.Panel;
import dev.bwr.mod.heating.FeedwaterHeaterBlockEntity;
import dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.offgas.CarPumpBlock;
import dev.bwr.mod.offgas.CarPumpBlockEntity;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import dev.bwr.mod.offgas.SjaeBlockEntity;
import dev.bwr.mod.power.LubeOilValveBlock;
import dev.bwr.mod.power.LubeOilValveBlockEntity;
import dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity;
import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.charset.StandardCharsets;
import java.util.OptionalInt;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * The screens of the machines that had none ({@link MachineMenu}): for each kind of machine, a click by a survival player opens
 * its panel, the snapshot the client decodes carries the machine's own state, a command through the menu does what the same
 * signal command does, and a spectator's command (and a far player's) changes nothing. The gestures that were there before a
 * screen was (a sneak-click that switches, a click that turns the hand valve) still do what they did.
 *
 * <p>Each test builds its machine at a place of its own far from the others, in a chunk it loads. A fake player cannot be sent a
 * screen, so {@link Operator} keeps the menu the block asked to open and builds the client's copy from the open packet's data.
 */
@GameTestHolder("bwrgui")
@PrefixGameTestTemplate(false)
public final class MachineMenuTests {
    private MachineMenuTests() {
    }

    /** A player whose opened machine menu is kept: {@code server} is the menu the block made, {@code client} the copy built from the open packet. */
    private static final class Operator extends FakePlayer {
        MachineMenu server, client;
        int opened;

        Operator(ServerLevel level, String name, GameType mode) {
            super(level, new GameProfile(UUID.nameUUIDFromBytes(("machine-menu-" + name).getBytes(StandardCharsets.UTF_8)), "mm-" + name));
            setGameMode(mode);
        }

        @Override
        public OptionalInt openMenu(MenuProvider provider, Consumer<RegistryFriendlyByteBuf> extraData) {
            if (provider.createMenu(31, getInventory(), this) instanceof MachineMenu menu) {
                opened++;
                server = menu;
                RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), registryAccess());
                try {
                    extraData.accept(buf);
                    client = new MachineMenu(31, getInventory(), buf);
                } finally {
                    buf.release();
                }
            }
            return OptionalInt.empty();
        }

        /** The client's copy after the next snapshot. */
        MachineMenu read() {
            client.acceptSnapshot(server.encodeSnapshot());
            return client;
        }
    }

    private static BlockPos site(ServerLevel level, int n) {
        BlockPos at = new BlockPos(29_000 + 48 * n, 220, -29_000);
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) level.getChunk((at.getX() >> 4) + x, (at.getZ() >> 4) + z);
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-8, -2, -8), at.offset(8, 8, 8))) {
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), 2 | 16);
        }
        return at;
    }

    private static Operator stand(Operator player, BlockPos pos) {
        player.setPos(Vec3.atBottomCenterOf(pos.south(2)));
        player.setShiftKeyDown(false);
        return player;
    }

    private static void click(ServerLevel level, Operator player, BlockPos pos, boolean sneak) {
        player.setShiftKeyDown(sneak);
        level.getBlockState(pos).useWithoutItem(level, player, new BlockHitResult(Vec3.atCenterOf(pos), Direction.SOUTH, pos, false));
        player.setShiftKeyDown(false);
    }

    private static int bits(double value) {
        return Float.floatToIntBits((float) value);
    }

    private static void send(MachineMenu menu, Operator who, String key, double value) {
        menu.handleCommand(who, menu.panel.command(key), bits(value), 0);
    }

    /** Places {@code block} in its default state at site {@code n} and opens it with a click by a survival player standing beside it. */
    private static Operator openAt(GameTestHelper h, BlockPos pos, Block block, Panel panel) {
        ServerLevel level = h.getLevel();
        level.setBlock(pos, block.defaultBlockState(), 3);
        Operator player = stand(new Operator(level, panel.name(), GameType.SURVIVAL), pos);
        click(level, player, pos, false);
        h.assertTrue(player.opened == 1 && player.server != null && player.server.panel == panel,
                panel + ": a survival player's click did not open the machine's screen");
        h.assertTrue(player.client.panel == panel && player.client.pos().equals(pos), panel + ": the open packet does not name the panel and the machine");
        h.assertTrue(player.server.stillValid(player), panel + ": the screen is not valid for the player beside the machine");
        h.assertTrue(player.read().present, panel + ": the first snapshot does not report the machine");
        return player;
    }

    /** A spectator and a player 30 blocks away, each with a menu on the machine: their {@code order} must leave {@code state} as it is. */
    private static void refused(GameTestHelper h, BlockPos pos, Panel panel, Consumer<Operator> order, java.util.function.Supplier<Object> state) {
        ServerLevel level = h.getLevel();
        Object before = state.get();
        Operator ghost = stand(new Operator(level, panel.name() + "-ghost", GameType.SPECTATOR), pos);
        ghost.server = new MachineMenu(32, ghost.getInventory(), panel, pos, pos);
        order.accept(ghost);
        h.assertTrue(before.equals(state.get()), panel + ": a spectator's command was taken (" + before + " -> " + state.get() + ")");
        Operator far = stand(new Operator(level, panel.name() + "-far", GameType.SURVIVAL), pos.north(30));
        far.server = new MachineMenu(33, far.getInventory(), panel, pos, pos);
        order.accept(far);
        h.assertTrue(before.equals(state.get()), panel + ": a command from 30 blocks away was taken (" + before + " -> " + state.get() + ")");
        // A command number the panel does not have is dropped without an error.
        Operator near = stand(new Operator(level, panel.name() + "-near", GameType.SURVIVAL), pos);
        MachineMenu menu = new MachineMenu(34, near.getInventory(), panel, pos, pos);
        menu.handleCommand(near, panel.commands.length, bits(1), 0);
        menu.handleCommand(near, -1, bits(1), 0);
        h.assertTrue(before.equals(state.get()), panel + ": an unknown command changed the machine");
    }

    // -----------------------------------------------------------------

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void carPumpScreenOpensReadsAndSwitchesThePump(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 0);
        Operator player = openAt(h, pos, BwrBlocks.CAR_PUMP.get(), Panel.CAR_PUMP);
        var pump = (CarPumpBlockEntity) level.getBlockEntity(pos);
        pump.energy().setStored(1234);
        MachineMenu shown = player.read();
        h.assertTrue(!shown.on("running") && shown.v("energy_fe") == 1234 && shown.v("speed") == 0 && shown.v("vented_bq") == 0,
                "the screen does not read a stopped pump with 1,234 FE: running " + shown.v("running") + ", " + shown.v("energy_fe") + " FE");
        send(player.server, player, "run", 1);
        h.assertTrue(pump.running() && level.getBlockState(pos).getValue(CarPumpBlock.RUNNING), "the screen's start switch did not start the pump");
        h.assertTrue(player.read().on("running"), "the next snapshot does not show the pump switched on");
        refused(h, pos, Panel.CAR_PUMP, who -> send(who.server, who, "run", 0), pump::running);
        send(player.server, player, "run", 0);
        h.assertTrue(!pump.running(), "the screen's stop switch did not stop the pump");
        // The quick gesture is kept: a sneak-click starts or stops it and opens nothing.
        click(level, player, pos, true);
        h.assertTrue(pump.running() && player.opened == 1, "a sneak-click no longer starts the pump, or it opened the screen");
        click(level, player, pos, true);
        h.assertTrue(!pump.running(), "a second sneak-click no longer stops the pump");
        h.succeed();
    }

    /** The full-size pump (3 x 5 x 3): the screen opens from the cell farthest from the controller, reads the controller and commands it. */
    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void fullSizeCarPumpScreenOpensFromAnyCell(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos root = site(level, 1);
        CarPumpBlock block = BwrBlocks.CAR_PUMP.get();
        BlockState state = block.controllerState(Direction.EAST);
        level.setBlock(root, state, 3);
        block.setPlacedBy(level, root, state, null, new ItemStack(block));
        var layout = block.layoutOf();
        var pump = (CarPumpBlockEntity) level.getBlockEntity(root);
        h.assertTrue(pump != null && level.getBlockState(root).getValue(BigMachineBlock.FORMED), "the full-size pump did not form");
        int opened = 0;
        for (var cell : layout.cells) {
            BlockPos at = layout.world(root, Direction.EAST, cell);
            Operator player = stand(new Operator(level, "cell" + cell.ordinal(), GameType.SURVIVAL), at);
            click(level, player, at, false);
            h.assertTrue(player.server != null && player.server.pos().equals(root) && player.server.panel == Panel.CAR_PUMP,
                    "the cell at " + cell.local() + " does not open the pump's screen on its controller");
            h.assertTrue(player.server.stillValid(player) && player.read().present, "the screen opened from the cell at " + cell.local() + " is not valid or reads nothing");
            boolean want = !pump.running();
            send(player.server, player, "run", want ? 1 : 0);
            h.assertTrue(pump.running() == want, "the switch on the screen opened from the cell at " + cell.local() + " did not reach the pump");
            opened++;
        }
        h.assertTrue(opened == layout.count() && opened > 1, "not every cell was tried: " + opened);
        // Reach is measured from the clicked cell; once the machine is gone the screen is no longer valid.
        BlockPos farCell = layout.world(root, Direction.EAST, layout.cell(layout.count() - 1));
        Operator player = stand(new Operator(level, "leaving", GameType.SURVIVAL), farCell);
        click(level, player, farCell, false);
        player.setPos(Vec3.atBottomCenterOf(farCell.north(30)));
        h.assertTrue(!player.server.stillValid(player), "the screen stays valid 30 blocks from the clicked cell");
        stand(player, farCell);
        level.removeBlock(root, false);
        h.assertTrue(!player.server.stillValid(player), "the screen stays valid after the machine is removed");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void sjaeScreenOpensAndReadsTheEjector(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 2);
        Operator player = openAt(h, pos, BwrBlocks.STEAM_JET_AIR_EJECTOR.get(), Panel.SJAE);
        var ejector = (SjaeBlockEntity) level.getBlockEntity(pos);
        var tag = ejector.saveWithoutMetadata(level.registryAccess());
        tag.putDouble("ReleasedBq", 5.0e6);
        ejector.loadWithComponents(tag, level.registryAccess());
        MachineMenu shown = player.read();
        h.assertTrue(shown.v("vented_bq") == 5.0e6 && !shown.on("connected") && shown.v("motive_flow") == 0 && shown.v("ejected_air") == 0,
                "the screen does not read an idle ejector that has released 5e6 Bq: " + shown.v("vented_bq"));
        h.assertTrue(Panel.SJAE.commands.length == 0, "the ejector has no switch, and its screen must have none");
        refused(h, pos, Panel.SJAE, who -> who.server.handleCommand(who, 0, bits(1), 0), ejector::releasedBq);
        // The one-line readout is kept on a sneak-click, which opens nothing.
        click(level, player, pos, true);
        h.assertTrue(player.opened == 1, "a sneak-click opened the screen");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void offGasScreenOpensReadsAndSwitchesTheRecombiner(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 3);
        Operator player = openAt(h, pos, BwrBlocks.OFF_GAS_HOLDUP_BED.get(), Panel.OFF_GAS);
        var bed = (OffGasBlockEntity) level.getBlockEntity(pos);
        bed.system().setRecombiner(true);
        MachineMenu shown = player.read();
        h.assertTrue(shown.on("recombiner") && shown.v("held") == bed.system().heldBq() && shown.v("inlet_uci") == bed.system().inletMicroCiPerS()
                && shown.v("hydrogen") == bed.system().hydrogenKg(), "the screen does not read the bed's own figures");
        send(player.server, player, "recombiner", 0);
        h.assertTrue(!bed.system().recombiner() && !player.read().on("recombiner"), "the screen's switch did not turn the recombiner off");
        refused(h, pos, Panel.OFF_GAS, who -> send(who.server, who, "recombiner", 1), () -> bed.system().recombiner());
        click(level, player, pos, true);
        h.assertTrue(bed.system().recombiner() && player.opened == 1, "a sneak-click no longer switches the recombiner, or it opened the screen");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void feedwaterHeaterScreenOpensReadsAndTakesItOutOfService(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 4);
        Operator player = openAt(h, pos, BwrBlocks.LP_FEEDWATER_HEATER.get(), Panel.FEEDWATER_HEATER);
        var heater = (FeedwaterHeaterBlockEntity) level.getBlockEntity(pos);
        heater.serverTick(level, pos, level.getBlockState(pos));
        MachineMenu shown = player.read();
        h.assertTrue(shown.on("in_service") && shown.v("hp") == 0 && shown.v("problem") == 1 && shown.v("stage") == -1 && !shown.on("water_piped"),
                "the screen does not read a compact LP heater in service: problem " + shown.v("problem") + ", stage " + shown.v("stage") + ", hp " + shown.v("hp"));
        send(player.server, player, "in_service", 0);
        h.assertTrue(!heater.inService() && !player.read().on("in_service"), "the screen's switch did not take the heater out of service");
        refused(h, pos, Panel.FEEDWATER_HEATER, who -> send(who.server, who, "in_service", 1), heater::inService);
        click(level, player, pos, true);
        h.assertTrue(heater.inService() && player.opened == 1, "a sneak-click no longer puts the heater back in service, or it opened the screen");
        // The HP heater opens the same panel and says which it is.
        BlockPos hp = pos.east(4);
        Operator other = openAt(h, hp, BwrBlocks.HP_FEEDWATER_HEATER.get(), Panel.FEEDWATER_HEATER);
        h.assertTrue(other.read().v("hp") == 1, "the HP heater's screen does not say it is one");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void reheaterScreenOpensReadsAndTakesItOutOfService(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 5);
        Operator player = openAt(h, pos, BwrBlocks.MOISTURE_SEPARATOR_REHEATER.get(), Panel.MSR);
        var msr = (MoistureSeparatorReheaterBlockEntity) level.getBlockEntity(pos);
        MachineMenu shown = player.read();
        h.assertTrue(shown.on("in_service") && !shown.on("working") && !shown.on("heating_steam_piped") && shown.v("reheat_power") == 0 && shown.text(0).isEmpty(),
                "the screen does not read an idle reheater in service");
        send(player.server, player, "in_service", 0);
        h.assertTrue(!msr.inService() && !player.read().on("in_service"), "the screen's switch did not take the reheater out of service");
        refused(h, pos, Panel.MSR, who -> send(who.server, who, "in_service", 1), msr::inService);
        click(level, player, pos, true);
        h.assertTrue(msr.inService() && player.opened == 1, "a sneak-click no longer puts the reheater back in service, or it opened the screen");
        h.succeed();
    }

    private static ItemStack spentValvedAssembly() {
        return dev.bwr.mod.fuel.FuelAssemblyItem.stackOf(dev.bwr.mod.registry.BwrItems.FUEL_ASSEMBLY.get(),
                new dev.bwr.mod.fuel.FuelAssemblyData("leu", 0.035, 180.0, 60000, 1.0, false, true, false, 0.0273));
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void gasStationScreenOpensReadsAndGivesTheAssemblyBack(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 6);
        Operator player = openAt(h, pos, BwrBlocks.FISSION_GAS_STATION.get(), Panel.FISSION_GAS);
        var station = (FissionGasStationBlockEntity) level.getBlockEntity(pos);
        MachineMenu shown = player.read();
        h.assertTrue(!shown.on("bundle_present") && shown.v("state") == 0 && shown.v("krypton") == 0, "the screen does not read an empty station");
        station.energy().setStored(0);
        h.assertTrue(station.inventory().insertItem(0, spentValvedAssembly(), false).isEmpty(), "fixture: the station refused a spent, valved assembly");
        shown = player.read();
        h.assertTrue(shown.on("bundle_present") && shown.v("state") == 1 && !shown.on("working") && shown.v("energy_fe") == 0,
                "the screen does not read a station holding an assembly it has no power to draw: state " + shown.v("state"));
        refused(h, pos, Panel.FISSION_GAS, who -> send(who.server, who, "take", 1), () -> station.inventory().getStackInSlot(0).isEmpty());
        send(player.server, player, "take", 1);
        h.assertTrue(station.inventory().getStackInSlot(0).isEmpty(), "the screen's button did not take the assembly out");
        h.assertTrue(player.getInventory().items.stream().anyMatch(s -> s.getItem() instanceof dev.bwr.mod.fuel.FuelAssemblyItem), "the assembly did not reach the player's inventory");
        h.assertTrue(!player.read().on("bundle_present"), "the next snapshot still shows an assembly");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void hydrogenRecombinerScreenOpensAndReadsTheUnit(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 7);
        Operator player = openAt(h, pos, BwrBlocks.HYDROGEN_RECOMBINER.get(), Panel.HYDROGEN_RECOMBINER);
        var unit = (HydrogenRecombinerBlockEntity) level.getBlockEntity(pos);
        MachineMenu shown = player.read();
        h.assertTrue(!shown.on("in_room") && shown.on("chimney_clear") && !shown.on("working")
                        && Math.abs(shown.v("start_percent") - 100.0 * dev.bwr.core.accident.ContainmentAtmosphere.RECOMBINER_START_FRACTION) < 1e-9,
                "the screen does not read a recombiner outside a containment with a clear cell above");
        h.assertTrue(!shown.has("hydrogen") && !shown.has("recombiners"), "a recombiner outside a containment reports a room's hydrogen");
        level.setBlock(pos.above(), Blocks.STONE.defaultBlockState(), 3);
        h.assertTrue(!player.read().on("chimney_clear") && Boolean.FALSE.equals(unit.status().get("chimneyClear")), "the screen does not read the blocked chimney");
        h.assertTrue(Panel.HYDROGEN_RECOMBINER.commands.length == 0, "the recombiner is passive, and its screen must have no switch");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void nitrogenSupplyAndVentScreensOpenReadAndSwitch(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 8);
        Operator player = openAt(h, pos, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get(), Panel.NITROGEN_SUPPLY);
        var supply = (ContainmentEquipmentBlockEntity) level.getBlockEntity(pos);
        MachineMenu shown = player.read();
        h.assertTrue(!shown.on("demand") && !shown.on("supplied") && !shown.on("in_room") && shown.v("energy_fe") == 0, "the screen does not read an idle, empty supply");
        // Without power and nitrogen the start is refused, as it is for a panel switch and a computer.
        send(player.server, player, "active", 1);
        h.assertTrue(!supply.demand(), "the supply took a start with no power and no nitrogen");
        supply.energy().receiveEnergy(5000, false);
        h.assertTrue(supply.refill(), "fixture: the canister was not fitted");
        shown = player.read();
        h.assertTrue(shown.on("supplied") && shown.v("energy_fe") == 5000 && shown.v("nitrogen_canister") == 100, "the screen does not read the power and the full canister");
        send(player.server, player, "active", 1);
        h.assertTrue(supply.demand() && player.read().on("demand"), "the screen's switch did not start the supply");
        refused(h, pos, Panel.NITROGEN_SUPPLY, who -> send(who.server, who, "active", 0), supply::demand);

        BlockPos ventPos = pos.east(4);
        Operator other = openAt(h, ventPos, BwrBlocks.CONTAINMENT_VENT_VALVE.get(), Panel.CONTAINMENT_VENT);
        var vent = (ContainmentEquipmentBlockEntity) level.getBlockEntity(ventPos);
        vent.energy().receiveEnergy(800, false);
        shown = other.read();
        h.assertTrue(shown.on("supplied") && shown.v("energy_fe") == 800 && !shown.on("demand") && !shown.on("ready") && !shown.on("active"),
                "the screen does not read a powered, closed vent outside a containment");
        send(other.server, other, "active", 1);
        h.assertTrue(vent.demand() && other.read().on("demand") && !other.read().on("active"), "the screen's switch did not demand the vent open (it cannot vent here)");
        refused(h, ventPos, Panel.CONTAINMENT_VENT, who -> send(who.server, who, "active", 0), vent::demand);
        // A vent's panel is not opened on a supply, nor the other way round.
        h.assertTrue(!MachineMenu.open(player, Panel.CONTAINMENT_VENT, pos, pos) && !MachineMenu.open(player, Panel.NITROGEN_SUPPLY, ventPos, ventPos)
                && !MachineMenu.open(player, Panel.CAR_PUMP, pos, pos), "a panel opened on a machine it is not for");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void waterValveScreenOpensReadsAndCommandsTheValve(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 9);
        Operator player = openAt(h, pos, BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get(), Panel.WATER_VALVE);
        var valve = (MotorOperatedWaterValveBlockEntity) level.getBlockEntity(pos);
        valve.setTarget(0);
        MachineMenu shown = player.read();
        h.assertTrue(shown.v("target") == 0 && shown.v("position") == valve.position() && shown.v("fail_mode") == valve.failMode().ordinal()
                && shown.v("rating_psi") == MotorOperatedWaterValveBlockEntity.RATING_PSI, "the screen does not read the valve's demand, position, fail position and rating");
        send(player.server, player, "open", 1);
        h.assertTrue(valve.target() == 1.0 && player.read().v("target") == 1.0, "the screen's Open did not demand the valve open");
        send(player.server, player, "position", 0.25);
        h.assertTrue(valve.target() == 0.25, "the screen's slider did not demand 25 %: " + valve.target());
        send(player.server, player, "position", 1.5);
        h.assertTrue(valve.target() == 0.25, "a demand outside 0 to 1 was taken: " + valve.target());
        send(player.server, player, "fail_mode", 2);
        h.assertTrue(valve.failMode() == MotorOperatedWaterValveBlockEntity.FailMode.CLOSED, "the screen's fail position switch did not set FAIL CLOSED");
        // The fail position is configuration: a player who may not build cannot change it, but can still operate the valve.
        Operator visitor = stand(new Operator(level, "valve-adventure", GameType.ADVENTURE), pos);
        visitor.server = new MachineMenu(35, visitor.getInventory(), Panel.WATER_VALVE, pos, pos);
        send(visitor.server, visitor, "fail_mode", 1);
        h.assertTrue(valve.failMode() == MotorOperatedWaterValveBlockEntity.FailMode.CLOSED, "a player who may not build changed the fail position");
        send(visitor.server, visitor, "open", 0);
        h.assertTrue(valve.target() == 0.0, "an adventure player could not close the valve");
        refused(h, pos, Panel.WATER_VALVE, who -> {
            send(who.server, who, "open", 1);
            send(who.server, who, "position", 0.5);
            send(who.server, who, "fail_mode", 0);
        }, () -> valve.target() + " " + valve.failMode());
        // The sneak-click still steps the fail position and opens nothing.
        click(level, player, pos, true);
        h.assertTrue(valve.failMode() == MotorOperatedWaterValveBlockEntity.FailMode.AS_IS && player.opened == 1, "a sneak-click no longer steps the fail position, or it opened the screen");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void lubeOilValveScreenOpensOnASneakClickAndAClickStillTurnsIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 10);
        level.setBlock(pos, BwrBlocks.LUBE_OIL_VALVE.get().defaultBlockState(), 3);
        var valve = (LubeOilValveBlockEntity) level.getBlockEntity(pos);
        valve.setStep(0);
        Operator player = stand(new Operator(level, "oil-valve", GameType.SURVIVAL), pos);
        // The hand valve turns on a click, as it always did, and that opens nothing.
        click(level, player, pos, false);
        h.assertTrue(valve.step() == LubeOilValveBlock.MAX_STEP && player.opened == 0, "a click no longer runs the valve open, or it opened the screen: step " + valve.step());
        click(level, player, pos, true);
        h.assertTrue(player.opened == 1 && player.server.panel == Panel.LUBE_OIL_VALVE && valve.step() == LubeOilValveBlock.MAX_STEP,
                "a sneak-click did not open the valve's screen, or it turned the valve");
        MachineMenu shown = player.read();
        h.assertTrue(shown.present && shown.on("open") && !shown.on("closed") && shown.v("step") == LubeOilValveBlock.MAX_STEP && shown.v("position") == 1.0,
                "the screen does not read a wide open valve");
        send(player.server, player, "step", 4);
        h.assertTrue(valve.step() == 4 && player.read().v("step") == 4 && !player.read().on("open"), "the screen's step order did not set step 4: " + valve.step());
        send(player.server, player, "open", 0);
        h.assertTrue(valve.step() == 0 && player.read().on("closed"), "the screen's Shut did not shut the valve");
        refused(h, pos, Panel.LUBE_OIL_VALVE, who -> {
            send(who.server, who, "open", 1);
            send(who.server, who, "step", 7);
        }, valve::step);
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void rodWorthMinimizerScreenOpensReadsAndSetsIt(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 11);
        Operator player = openAt(h, pos, BwrBlocks.ROD_WORTH_MINIMIZER.get(), Panel.ROD_WORTH_MINIMIZER);
        var rwm = (RodWorthMinimizerBlockEntity) level.getBlockEntity(pos);
        rwm.setEnabled(true);
        MachineMenu shown = player.read();
        h.assertTrue(shown.on("enabled") && !shown.on("bypassed") && !shown.on("rod_block") && shown.text(0).isEmpty()
                        && Math.abs(shown.v("low_power_setpoint") - 100 * rwm.lowPowerSetpoint()) < 1e-9,
                "the screen does not read the minimizer's switch and setpoint");
        send(player.server, player, "low_power_setpoint", 12.5);
        h.assertTrue(Math.abs(rwm.lowPowerSetpoint() - 0.125) < 1e-9, "the screen's field did not set the low power setpoint to 12.5 %: " + rwm.lowPowerSetpoint());
        send(player.server, player, "low_power_setpoint", 45);
        h.assertTrue(Math.abs(rwm.lowPowerSetpoint() - 0.125) < 1e-9, "a setpoint above 30 % was taken");
        send(player.server, player, "enabled", 0);
        h.assertTrue(!rwm.isEnabled() && !player.read().on("enabled"), "the screen's switch did not turn the minimizer off");
        // A rod block's reason reaches the screen as text.
        rwm.setEnabled(true);
        rwm.lightRodBlock("Rod 22-31 is out of sequence", 100);
        h.assertTrue(player.read().on("rod_block") && player.read().text(0).equals("Rod 22-31 is out of sequence"), "the rod block and its reason do not reach the screen: " + player.read().text(0));
        // Its switch and setpoint are for a player who may build, as the block's own sneak-click is; the keylock bypass is not on the screen.
        Operator visitor = stand(new Operator(level, "rwm-adventure", GameType.ADVENTURE), pos);
        visitor.server = new MachineMenu(35, visitor.getInventory(), Panel.ROD_WORTH_MINIMIZER, pos, pos);
        send(visitor.server, visitor, "enabled", 0);
        send(visitor.server, visitor, "low_power_setpoint", 20);
        h.assertTrue(rwm.isEnabled() && Math.abs(rwm.lowPowerSetpoint() - 0.125) < 1e-9, "a player who may not build changed the minimizer");
        h.assertTrue(java.util.Arrays.stream(Panel.ROD_WORTH_MINIMIZER.commands).noneMatch(c -> c.key().contains("bypass")), "the screen offers the keylock bypass without a key");
        refused(h, pos, Panel.ROD_WORTH_MINIMIZER, who -> {
            send(who.server, who, "enabled", 0);
            send(who.server, who, "low_power_setpoint", 20);
        }, () -> rwm.isEnabled() + " " + rwm.lowPowerSetpoint());
        click(level, player, pos, true);
        h.assertTrue(!rwm.isEnabled() && player.opened == 1, "a sneak-click no longer switches the minimizer, or it opened the screen");
        h.succeed();
    }

    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void areaRadiationMonitorScreenOpensReadsAndSetsTheAlarm(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 12);
        Operator player = openAt(h, pos, BwrBlocks.AREA_RADIATION_MONITOR.get(), Panel.AREA_RADIATION_MONITOR);
        var monitor = (AreaRadiationMonitorBlockEntity) level.getBlockEntity(pos);
        MachineMenu shown = player.read();
        h.assertTrue(shown.v("alarm_setpoint") == monitor.highSetpoint() && shown.v("alert_setpoint") == monitor.alertSetpoint()
                && shown.v("dose_rate") == monitor.doseRate() && !shown.on("high_radiation"), "the screen does not read the monitor's dose rate and setpoints");
        send(player.server, player, "alarm_setpoint", 5);
        h.assertTrue(monitor.highSetpoint() == 5.0 && player.read().v("alarm_setpoint") == 5.0 && player.read().v("alert_setpoint") == 0.5,
                "the screen's field did not set the alarm to 5 mSv/h: " + monitor.highSetpoint());
        send(player.server, player, "alarm_setpoint", 0);
        send(player.server, player, "alarm_setpoint", 5.0e7);
        h.assertTrue(monitor.highSetpoint() == 5.0, "a setpoint outside the monitor's range was taken: " + monitor.highSetpoint());
        Operator visitor = stand(new Operator(level, "arm-adventure", GameType.ADVENTURE), pos);
        visitor.server = new MachineMenu(35, visitor.getInventory(), Panel.AREA_RADIATION_MONITOR, pos, pos);
        send(visitor.server, visitor, "alarm_setpoint", 20);
        h.assertTrue(monitor.highSetpoint() == 5.0, "a player who may not build changed the alarm setpoint");
        refused(h, pos, Panel.AREA_RADIATION_MONITOR, who -> send(who.server, who, "alarm_setpoint", 20), monitor::highSetpoint);
        click(level, player, pos, true);
        h.assertTrue(monitor.highSetpoint() != 5.0 && player.opened == 1, "a sneak-click no longer steps the alarm setpoint, or it opened the screen");
        h.succeed();
    }

    /**
     * The screens' words are formatted even when they take no argument, so a bare percent sign in one shows "Format error" in its
     * place: every {@code gui.bwr.machine.*} entry of the English catalog formats with up to four arguments.
     */
    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void everyMachineScreenStringFormats(GameTestHelper h) throws java.io.IOException {
        int checked = 0;
        try (var in = MachineMenuTests.class.getResourceAsStream("/assets/bwr/lang/en_us.json")) {
            h.assertTrue(in != null, "the English catalog is not on the class path");
            var catalog = com.google.gson.JsonParser.parseReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var entry : catalog.entrySet()) {
                if (!entry.getKey().startsWith("gui.bwr.machine.")) continue;
                String value = entry.getValue().getAsString();
                try {
                    String shown = String.format(value, "1", "2", "3", "4");
                    h.assertTrue(!shown.isBlank(), entry.getKey() + " is empty");
                } catch (java.util.IllegalFormatException e) {
                    h.fail(entry.getKey() + " does not format (a bare percent sign?): " + value);
                }
                checked++;
            }
        }
        h.assertTrue(checked > 200, "the machine screens' strings were not found: " + checked);
        h.succeed();
    }

    /** Every panel's readings exist in the machine's own signal table, so no key on a screen reads nothing by a typing mistake. */
    @GameTest(template = "empty", templateNamespace = "bwrgui", timeoutTicks = 100)
    public static void everyReadingAndCommandOfAPanelIsOneTheMachineHas(GameTestHelper h) {
        ServerLevel level = h.getLevel();
        BlockPos pos = site(level, 13);
        Object[][] machines = {
                {Panel.CAR_PUMP, BwrBlocks.CAR_PUMP.get()}, {Panel.SJAE, BwrBlocks.STEAM_JET_AIR_EJECTOR.get()},
                {Panel.OFF_GAS, BwrBlocks.OFF_GAS_HOLDUP_BED.get()}, {Panel.FEEDWATER_HEATER, BwrBlocks.LP_FEEDWATER_HEATER.get()},
                {Panel.MSR, BwrBlocks.MOISTURE_SEPARATOR_REHEATER.get()}, {Panel.FISSION_GAS, BwrBlocks.FISSION_GAS_STATION.get()},
                {Panel.HYDROGEN_RECOMBINER, BwrBlocks.HYDROGEN_RECOMBINER.get()}, {Panel.NITROGEN_SUPPLY, BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get()},
                {Panel.CONTAINMENT_VENT, BwrBlocks.CONTAINMENT_VENT_VALVE.get()}, {Panel.WATER_VALVE, BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get()},
                {Panel.LUBE_OIL_VALVE, BwrBlocks.LUBE_OIL_VALVE.get()}, {Panel.ROD_WORTH_MINIMIZER, BwrBlocks.ROD_WORTH_MINIMIZER.get()},
                {Panel.AREA_RADIATION_MONITOR, BwrBlocks.AREA_RADIATION_MONITOR.get()}};
        h.assertTrue(machines.length == Panel.values().length, "a panel is missing from this test: " + machines.length + " of " + Panel.values().length);
        for (Object[] machine : machines) {
            Panel panel = (Panel) machine[0];
            level.setBlock(pos, ((Block) machine[1]).defaultBlockState(), 3);
            var be = level.getBlockEntity(pos);
            h.assertTrue(panel.accepts(be), panel + " does not accept its own machine");
            var signals = dev.bwr.mod.signal.SignalProviders.of(be);
            for (MachineMenu.Value value : panel.values) {
                if (value.custom() != null) continue;
                h.assertTrue(signals != null && signals.signals().stream().anyMatch(s -> s.key().equals(value.key())),
                        panel + " reads the signal '" + value.key() + "', which the machine does not have");
            }
            for (MachineMenu.Cmd cmd : panel.commands) {
                if (cmd.special() != null) continue;
                h.assertTrue(signals != null && signals.commands().stream().anyMatch(c -> c.key().equals(cmd.key())),
                        panel + " sends the command '" + cmd.key() + "', which the machine does not have");
            }
            // The snapshot fits the packet and the client reads all of it.
            Operator player = stand(new Operator(level, "all-" + panel, GameType.SURVIVAL), pos);
            MachineMenu server = new MachineMenu(36, player.getInventory(), panel, pos, pos);
            byte[] data = server.encodeSnapshot();
            h.assertTrue(data.length <= dev.bwr.mod.gui.net.MenuSyncPayload.MAX_BYTES, panel + ": the snapshot is too big for its packet: " + data.length);
            MachineMenu client = new MachineMenu(36, player.getInventory(), panel, pos, pos);
            client.acceptSnapshot(data);
            h.assertTrue(client.present, panel + ": the client did not read the snapshot");
            level.removeBlock(pos, false);
            client.acceptSnapshot(server.encodeSnapshot());
            h.assertTrue(!client.present && !server.stillValid(player), panel + ": a removed machine is still reported, or its screen still valid");
        }
        h.succeed();
    }
}
