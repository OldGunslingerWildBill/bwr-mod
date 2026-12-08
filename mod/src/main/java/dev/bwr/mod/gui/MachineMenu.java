package dev.bwr.mod.gui;

import dev.bwr.mod.containment.ContainmentControllerRegistry;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.containment.HydrogenRecombinerBlockEntity;
import dev.bwr.mod.heating.FeedwaterHeaterBlockEntity;
import dev.bwr.core.feedwater.FeedwaterHeaterString;
import dev.bwr.mod.heating.HeatingEquipmentBlockEntity;
import dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity;
import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.offgas.CarPumpBlockEntity;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import dev.bwr.mod.offgas.SjaeBlockEntity;
import dev.bwr.mod.power.LubeOilValveBlockEntity;
import dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity;
import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import dev.bwr.mod.registry.BwrMenus;
import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import dev.bwr.mod.signal.SignalProvider;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity;
import dev.bwr.mod.world.AssemblyAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Arrays;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * One menu for the machines whose whole face is a list of readings and a few switches: the condenser air removal machines, the
 * off-gas bed, the feedwater heaters, the moisture separator reheater, the fission gas station, the hydrogen recombiner, the
 * containment nitrogen supply and vent, the water and lube oil valves, the rod worth minimizer and the area radiation monitor.
 *
 * <p>A {@link Panel} names what one kind of machine shows and takes. A reading is read by its signal key from the machine's own
 * signal table (the one a control panel, the Networking Wrench and a computer already read), so the screen cannot show a number
 * the rest of the plant does not see; the few readings a table lacks are read from the block entity's own getters. A command is
 * sent by its signal key to the same table, so a button does exactly what the linked panel switch or the computer call does.
 *
 * <p>Nothing here decides anything: the menu reads, and passes on the order of the player who pressed. Operating orders are taken
 * from any player but a spectator ({@link AssemblyAccess#mayOperate}); the orders that configure a machine (a setpoint, a fail
 * position) need a player who may build ({@link AssemblyAccess#mayEdit}), as the blocks' own sneak-clicks do; both need the place
 * to be one the player may interact with.
 */
public final class MachineMenu extends BwrMenu {

    /** A command a table does not have: the block entity's own action, as the block's click runs it. */
    @FunctionalInterface public interface Special { void run(BlockEntity be, ServerPlayer who, double value); }

    /** One reading: its key, and how to read it when it is not a signal of the machine's table ({@code custom} null: it is). */
    public record Value(String key, ToDoubleFunction<BlockEntity> custom) {}

    /** One command: its signal key (or its own name with {@code special}), and whether it configures ({@code edit}) or operates. */
    public record Cmd(String key, boolean edit, Special special) {}

    public enum Panel {
        CAR_PUMP(CarPumpBlockEntity.class, be -> true,
                signals("running", "connected", "speed", "pulled_air", "to_off_gas", "energy_fe", "vented_bq"),
                texts(), op("run")),
        SJAE(SjaeBlockEntity.class, be -> true,
                signals("connected", "motive_pressure", "motive_flow", "ejected_air", "to_off_gas", "vented_bq"),
                texts()),
        OFF_GAS(OffGasBlockEntity.class, be -> true,
                join(signals("inlet_rate", "held", "stack_rate", "stack_total", "recombiner", "hydrogen", "oxygen", "krypton", "xenon"),
                        custom("inlet_uci", be -> ((OffGasBlockEntity) be).system().inletMicroCiPerS())),
                texts(), op("recombiner")),
        FEEDWATER_HEATER(FeedwaterHeaterBlockEntity.class, be -> true,
                join(signals("inlet_temperature", "outlet_temperature", "ttd", "dca", "shell_pressure", "shell_level", "extraction_flow",
                                "steam_supply", "drain_flow", "drain_temperature", "drain_in_flow", "valve_opening", "valve_passed_flow",
                                "valve_bypass_flow", "in_service", "water_piped", "steam_piped", "drain_piped"),
                        custom("hp", be -> ((FeedwaterHeaterBlockEntity) be).kind() == FeedwaterHeaterString.Kind.HP ? 1 : 0),
                        custom("stage", be -> ((FeedwaterHeaterBlockEntity) be).stage()),
                        custom("problem", be -> heaterProblem(((FeedwaterHeaterBlockEntity) be).problem()))),
                texts(be -> ((HeatingEquipmentBlockEntity) be).drainStatus()), op("in_service")),
        MSR(MoistureSeparatorReheaterBlockEntity.class, be -> true,
                join(signals("inlet_quality", "outlet_quality", "inlet_temperature", "outlet_temperature", "reheat_steam_flow",
                                "separated_flow", "reheat_power", "valve_opening", "valve_passed_flow", "valve_bypass_flow", "in_service",
                                "heating_steam_piped", "live_steam", "reheater_outlet_flow", "reheater_outlet_pressure", "drain_piped"),
                        custom("working", be -> ((MoistureSeparatorReheaterBlockEntity) be).working() ? 1 : 0)),
                texts(be -> ((HeatingEquipmentBlockEntity) be).drainStatus()), op("in_service")),
        FISSION_GAS(FissionGasStationBlockEntity.class, be -> true,
                join(signals("bundle_present", "working", "progress", "energy_fe", "krypton", "xenon"),
                        custom("state", be -> gasStationState((FissionGasStationBlockEntity) be)),
                        custom("mekanism", be -> dev.bwr.mod.BwrMod.isMekanismPresent() ? 1 : 0)),
                texts(), special("take", (be, who, v) -> {
                    // The same as a sneak-click on the block: the assembly comes out unless the draw is running.
                    ItemStack out = ((FissionGasStationBlockEntity) be).takeBundle();
                    if (!out.isEmpty() && !who.getInventory().add(out)) who.drop(out, false);
                })),
        HYDROGEN_RECOMBINER(HydrogenRecombinerBlockEntity.class, be -> true,
                join(custom("in_room", be -> recombiner(be, "inFormedRoom")), custom("chimney_clear", be -> recombiner(be, "chimneyClear")),
                        custom("working", be -> recombiner(be, "working")), custom("start_percent", be -> recombiner(be, "startsAtHydrogenPercent")),
                        custom("recombiners", be -> recombiner(be, "recombinersInRoom")), custom("removal_rate", be -> recombiner(be, "roomRemovalKgPerHour")),
                        custom("hydrogen", be -> recombiner(be, "drywellHydrogenPercent")), custom("oxygen", be -> recombiner(be, "drywellOxygenPercent"))),
                texts()),
        NITROGEN_SUPPLY(ContainmentEquipmentBlockEntity.class, be -> !((ContainmentEquipmentBlockEntity) be).isVent(),
                join(signals("demand", "supplied", "energy_fe", "nitrogen_canister", "nitrogen_gas_mb"),
                        custom("in_room", be -> room(be) != null ? 1 : 0),
                        custom("active", be -> ((ContainmentEquipmentBlockEntity) be).active(room(be)) ? 1 : 0)),
                texts(), op("active")),
        CONTAINMENT_VENT(ContainmentEquipmentBlockEntity.class, be -> ((ContainmentEquipmentBlockEntity) be).isVent(),
                join(signals("demand", "supplied", "energy_fe"),
                        custom("in_room", be -> room(be) != null ? 1 : 0),
                        custom("ready", be -> ((ContainmentEquipmentBlockEntity) be).ready(room(be)) ? 1 : 0),
                        custom("active", be -> ((ContainmentEquipmentBlockEntity) be).active(room(be)) ? 1 : 0)),
                texts(), op("active")),
        WATER_VALVE(MotorOperatedWaterValveBlockEntity.class, be -> true,
                join(signals("target", "position", "open", "closed", "flow", "powered", "energy_fe", "fail_mode", "rating_psi", "wear_above_psig"),
                        custom("moving", be -> ((MotorOperatedWaterValveBlockEntity) be).isMoving() ? 1 : 0)),
                texts(), op("position"), op("open"), edit("fail_mode")),
        LUBE_OIL_VALVE(LubeOilValveBlockEntity.class, be -> true,
                signals("open", "closed", "position", "step"),
                texts(), op("open"), op("step")),
        ROD_WORTH_MINIMIZER(RodWorthMinimizerBlockEntity.class, be -> true,
                signals("enabled", "bypassed", "enforcing", "rod_block", "power", "low_power_setpoint", "refusals"),
                texts(be -> Component.literal(((RodWorthMinimizerBlockEntity) be).message())),
                edit("enabled"), edit("low_power_setpoint")),
        AREA_RADIATION_MONITOR(AreaRadiationMonitorBlockEntity.class, be -> true,
                signals("dose_rate", "high_radiation", "radiation_alert", "alarm_setpoint", "alert_setpoint"),
                texts(), new Cmd("alarm_setpoint", true, (be, who, v) -> {
                    // The same as the block's own sneak-click: the setpoint, then the lamp follows it at once.
                    var monitor = (AreaRadiationMonitorBlockEntity) be;
                    if (monitor.setHighSetpoint(v)) {
                        monitor.invalidate();
                        monitor.refresh();
                    }
                }));

        public final Class<? extends BlockEntity> type;
        private final Predicate<BlockEntity> accepts;
        public final Value[] values;
        private final Function<BlockEntity, Component>[] texts;
        public final Cmd[] commands;

        Panel(Class<? extends BlockEntity> type, Predicate<BlockEntity> accepts, Value[] values, Function<BlockEntity, Component>[] texts, Cmd... commands) {
            this.type = type;
            this.accepts = accepts;
            this.values = values;
            this.texts = texts;
            this.commands = commands;
        }

        /** Whether {@code be} is a machine this panel is for. */
        public boolean accepts(BlockEntity be) {
            return type.isInstance(be) && !be.isRemoved() && accepts.test(be);
        }

        public int textCount() { return texts.length; }

        /** The index of the reading {@code key}; an unknown key is a programming error. */
        public int index(String key) {
            for (int i = 0; i < values.length; i++) if (values[i].key().equals(key)) return i;
            throw new IllegalArgumentException(name() + " has no reading " + key);
        }

        /** The number of the command {@code key} on the wire. */
        public int command(String key) {
            for (int i = 0; i < commands.length; i++) if (commands[i].key().equals(key)) return i;
            throw new IllegalArgumentException(name() + " has no command " + key);
        }
    }

    private static Value[] signals(String... keys) {
        return Arrays.stream(keys).map(k -> new Value(k, null)).toArray(Value[]::new);
    }

    private static Value[] custom(String key, ToDoubleFunction<BlockEntity> reader) {
        return new Value[] {new Value(key, reader)};
    }

    private static Value[] join(Value[]... parts) {
        return Arrays.stream(parts).flatMap(Arrays::stream).toArray(Value[]::new);
    }

    @SafeVarargs
    private static Function<BlockEntity, Component>[] texts(Function<BlockEntity, Component>... readers) {
        return readers;
    }

    private static Cmd op(String key) { return new Cmd(key, false, null); }
    private static Cmd edit(String key) { return new Cmd(key, true, null); }
    private static Cmd special(String key, Special body) { return new Cmd(key, false, body); }

    /** The heater's own problem word as a number for the wire: 0 none. */
    private static double heaterProblem(String problem) {
        return switch (problem) {
            case "unformed" -> 1;
            case "no_reactor" -> 2;
            case "no_stage" -> 3;
            case "out_of_service" -> 4;
            case "no_steam" -> 5;
            default -> 0;
        };
    }

    /** What is in the station's slot: 0 nothing, 1 an assembly it is drawing, 2 one already degassed, 3 one it cannot draw. */
    private static double gasStationState(FissionGasStationBlockEntity be) {
        ItemStack s = be.inventory().getStackInSlot(0);
        if (s.isEmpty()) return 0;
        if (FissionGasStationBlockEntity.acceptable(s)) return 1;
        return dev.bwr.mod.fuel.FuelAssemblies.dataOf(s).degassed() ? 2 : 3;
    }

    /** One entry of the recombiner's own status table (what its computer face reads); NaN when the room has no reactor to report it. */
    private static double recombiner(BlockEntity be, String key) {
        Object v = ((HydrogenRecombinerBlockEntity) be).status().get(key);
        return v instanceof Boolean b ? (b ? 1 : 0) : v instanceof Number n ? n.doubleValue() : Double.NaN;
    }

    private static dev.bwr.mod.containment.ContainmentControllerBlockEntity room(BlockEntity be) {
        return be.getLevel() == null ? null : ContainmentControllerRegistry.roomAt(be.getLevel(), be.getBlockPos());
    }

    // -----------------------------------------------------------------

    public final Panel panel;
    /** The block the player clicked: reach is measured from it, since the controller of a big machine may be far from the cell in front of the player. */
    private final BlockPos anchor;
    public boolean present;
    private final double[] values;
    private final String[] texts;

    /** Client constructor. */
    public MachineMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) {
        this(id, inv, b.readEnum(Panel.class), b.readBlockPos(), b.readBlockPos());
    }

    public MachineMenu(int id, Inventory inv, Panel panel, BlockPos root, BlockPos anchor) {
        super(BwrMenus.MACHINE.get(), id, inv, root, inv.player.level().getBlockState(root).getBlock());
        this.panel = panel;
        this.anchor = anchor.immutable();
        this.values = new double[panel.values.length];
        Arrays.fill(values, Double.NaN);
        this.texts = new String[panel.textCount()];
        Arrays.fill(texts, "");
    }

    /**
     * Opens the panel of the machine whose block entity is at {@code root} for a player who clicked its cell at {@code anchor}
     * (the same position for a one-block machine). Nothing opens when the block entity there is not that kind of machine.
     */
    public static boolean open(ServerPlayer player, Panel panel, BlockPos root, BlockPos anchor) {
        Level level = player.level();
        if (!panel.accepts(level.getBlockEntity(root))) return false;
        BlockPos at = root.immutable(), clicked = anchor.immutable();
        player.openMenu(new SimpleMenuProvider((id, inv, who) -> new MachineMenu(id, inv, panel, at, clicked),
                level.getBlockState(clicked).getBlock().getName()), b -> {
            b.writeEnum(panel);
            b.writeBlockPos(at);
            b.writeBlockPos(clicked);
        });
        return true;
    }

    /** The controller of the machine the cell at {@code cell} belongs to: the cell itself for a one-block machine. */
    private static BlockPos rootOf(BlockPos cell, BlockState state) {
        return state.getBlock() instanceof BigMachineBlock big ? big.root(cell, state) : cell;
    }

    /** Still the machine it was opened on, and the player still within 8 blocks of the cell they clicked. */
    @Override
    public boolean stillValid(Player who) {
        Level l = level();
        if (!l.isLoaded(pos) || !l.isLoaded(anchor)) return false;
        if (who.distanceToSqr(anchor.getX() + .5, anchor.getY() + .5, anchor.getZ() + .5) > 64.0) return false;
        return rootOf(anchor, l.getBlockState(anchor)).equals(pos) && panel.accepts(l.getBlockEntity(pos));
    }

    // ---- what the screen reads

    /** The reading {@code key}; NaN while the machine has not reported or has no such signal now. */
    public double v(String key) { return values[panel.index(key)]; }
    /** A boolean reading. */
    public boolean on(String key) { return v(key) >= 0.5; }
    public boolean has(String key) { return !Double.isNaN(v(key)); }
    /** A line of text from the machine, in the player's language; "" for none. */
    public String text(int index) { return texts[index]; }

    /** For the GUI screen check and tests: sets a reading as a snapshot would. */
    public MachineMenu put(String key, double value) {
        values[panel.index(key)] = value;
        return this;
    }

    public MachineMenu putText(int index, String text) {
        texts[index] = text;
        return this;
    }

    /** Client side: sends the command {@code key} with {@code value} (a switch: 1 on, 0 off). */
    public void send(String key, double value) {
        sendCommand(panel.command(key), Float.floatToIntBits((float) value));
    }

    // ---- snapshot

    @Override
    protected void writeSnapshot(FriendlyByteBuf b) {
        BlockEntity be = level().getBlockEntity(pos);
        boolean ok = panel.accepts(be);
        b.writeBoolean(ok);
        if (!ok) return;
        SignalProvider signals = SignalProviders.of(be);
        for (Value value : panel.values) {
            double n = value.custom() != null ? value.custom().applyAsDouble(be)
                    : signals == null ? Double.NaN : signals.read(value.key()).orElse(Double.NaN);
            b.writeDouble(n);
        }
        for (var text : panel.texts) {
            Component line = text.apply(be);
            b.writeUtf(line == null ? "" : Component.Serializer.toJson(line, level().registryAccess()), 8192);
        }
    }

    @Override
    protected void readSnapshot(FriendlyByteBuf b) {
        present = b.readBoolean();
        if (!present) return;
        for (int i = 0; i < values.length; i++) values[i] = b.readDouble();
        for (int i = 0; i < texts.length; i++) {
            String json = b.readUtf(8192);
            Component line = json.isEmpty() ? null : Component.Serializer.fromJson(json, level().registryAccess());
            texts[i] = line == null ? "" : line.getString();
        }
    }

    // ---- commands

    /** {@code a} is the value as float bits (a switch: 1 on, 0 off). */
    @Override
    public void handleCommand(ServerPlayer sender, int command, int a, int unused) {
        if (command < 0 || command >= panel.commands.length || !stillValid(sender)) return;
        Cmd cmd = panel.commands[command];
        if (cmd.edit() ? !AssemblyAccess.mayEdit(sender) : !AssemblyAccess.mayOperate(sender)) return;
        if (!AssemblyAccess.permitted(level(), sender, pos)) return;
        BlockEntity be = level().getBlockEntity(pos);
        double value = Float.intBitsToFloat(a);
        if (!Double.isFinite(value)) return;
        if (cmd.special() != null) {
            cmd.special().run(be, sender, value);
        } else {
            SignalProvider signals = SignalProviders.of(be);
            if (signals != null) signals.command(cmd.key(), value);
        }
        markSnapshotDirty();
    }
}
