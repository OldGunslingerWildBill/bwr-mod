package dev.bwr.mod.gui;

import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrMenus;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;

/** The Pipe Process Monitor's screen: readings, setpoints and flags. The two setpoints are the only commands; they move flags and nothing else. */
public class PipeProcessMonitorMenu extends BwrMenu {
    public static final int SET_RADIATION = 1, SET_TEMPERATURE_C = 2;

    public boolean present, hasWater, flowing, reactorLine, highRadiation, highTemperature;
    public double temperatureC = Double.NaN, flowKgPerS, lineDose, fieldDose, highRadiationSetpoint, highTemperatureSetpointC;
    public String towards = "";

    public PipeProcessMonitorMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) { this(id, inv, b.readBlockPos()); }
    public PipeProcessMonitorMenu(int id, Inventory inv, BlockPos p) { super(BwrMenus.PIPE_PROCESS_MONITOR.get(), id, inv, p, BwrBlocks.PIPE_PROCESS_MONITOR.get()); }

    public static void open(ServerPlayer p, PipeProcessMonitorBlockEntity be) {
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new PipeProcessMonitorMenu(id, inv, be.getBlockPos()),
                BwrBlocks.PIPE_PROCESS_MONITOR.get().getName()), b -> b.writeBlockPos(be.getBlockPos()));
    }

    @Override protected void writeSnapshot(FriendlyByteBuf b) {
        var be = blockEntity(PipeProcessMonitorBlockEntity.class);
        b.writeBoolean(be != null);
        if (be == null) return;
        var r = be.reading();
        b.writeBoolean(r.hasWater());
        b.writeBoolean(r.flowing());
        b.writeBoolean(r.reactorLine());
        b.writeBoolean(be.isHighRadiation());
        b.writeBoolean(be.isHighTemperature());
        b.writeUtf(r.towards() == null ? "" : r.towards().getName());
        for (double n : new double[] {r.temperatureC(), r.flowKgPerS(), r.lineDose(), r.fieldDose(), be.highRadiationSetpoint(), be.highTemperatureSetpointC()}) b.writeDouble(n);
    }

    @Override protected void readSnapshot(FriendlyByteBuf b) {
        present = b.readBoolean();
        if (!present) return;
        hasWater = b.readBoolean(); flowing = b.readBoolean(); reactorLine = b.readBoolean();
        highRadiation = b.readBoolean(); highTemperature = b.readBoolean();
        towards = b.readUtf();
        temperatureC = b.readDouble(); flowKgPerS = b.readDouble(); lineDose = b.readDouble(); fieldDose = b.readDouble();
        highRadiationSetpoint = b.readDouble(); highTemperatureSetpointC = b.readDouble();
    }

    /** a is the setpoint as float bits (mSv/h, or degrees C). */
    @Override public void handleCommand(ServerPlayer sender, int command, int a, int unused) {
        if (!stillValid(sender)) return;
        var be = blockEntity(PipeProcessMonitorBlockEntity.class);
        if (be == null || !sender.getAbilities().mayBuild || !dev.bwr.mod.world.AssemblyAccess.permitted(level(), sender, pos)) return;
        double value = Float.intBitsToFloat(a);
        switch (command) {
            case SET_RADIATION -> be.setHighRadiationSetpoint(value);
            case SET_TEMPERATURE_C -> be.setHighTemperatureSetpointC(value);
            default -> { return; }
        }
        markSnapshotDirty();
    }
}
