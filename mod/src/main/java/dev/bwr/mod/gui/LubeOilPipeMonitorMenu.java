package dev.bwr.mod.gui;

import dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;

/** The Lube Oil Pipe Monitor's screen: readings, setpoints and flags. The two setpoints are the only commands; they move flags and nothing else. */
public class LubeOilPipeMonitorMenu extends BwrMenu {
    public static final int SET_TEMPERATURE_C = 1, SET_PRESSURE = 2;

    public boolean present, hasOil, pressureKnown, highTemperature, lowPressure;
    public double temperatureC = Double.NaN, psig = Double.NaN, flow = Double.NaN, highTemperatureSetpointC, lowPressureSetpointPsig;
    public int tanks, sections;

    public LubeOilPipeMonitorMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) { this(id, inv, b.readBlockPos()); }
    public LubeOilPipeMonitorMenu(int id, Inventory inv, BlockPos p) { super(BwrMenus.LUBE_OIL_PIPE_MONITOR.get(), id, inv, p, BwrBlocks.LUBE_OIL_PIPE_MONITOR.get()); }

    public static void open(ServerPlayer p, LubeOilPipeMonitorBlockEntity be) {
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new LubeOilPipeMonitorMenu(id, inv, be.getBlockPos()),
                BwrBlocks.LUBE_OIL_PIPE_MONITOR.get().getName()), b -> b.writeBlockPos(be.getBlockPos()));
    }

    @Override protected void writeSnapshot(FriendlyByteBuf b) {
        var be = blockEntity(LubeOilPipeMonitorBlockEntity.class);
        b.writeBoolean(be != null);
        if (be == null) return;
        var r = be.reading();
        b.writeBoolean(r.hasOil());
        b.writeBoolean(r.pressureKnown());
        b.writeBoolean(be.isHighTemperature());
        b.writeBoolean(be.isLowPressure());
        b.writeInt(r.tanks());
        b.writeInt(r.sections());
        for (double n : new double[] {r.temperatureC(), r.psig(), r.flow(), be.highTemperatureSetpointC(), be.lowPressureSetpointPsig()}) b.writeDouble(n);
    }

    @Override protected void readSnapshot(FriendlyByteBuf b) {
        present = b.readBoolean();
        if (!present) return;
        hasOil = b.readBoolean(); pressureKnown = b.readBoolean();
        highTemperature = b.readBoolean(); lowPressure = b.readBoolean();
        tanks = b.readInt(); sections = b.readInt();
        temperatureC = b.readDouble(); psig = b.readDouble(); flow = b.readDouble();
        highTemperatureSetpointC = b.readDouble(); lowPressureSetpointPsig = b.readDouble();
    }

    /** a is the setpoint as float bits (degrees C, or psig). */
    @Override public void handleCommand(ServerPlayer sender, int command, int a, int unused) {
        if (!stillValid(sender)) return;
        var be = blockEntity(LubeOilPipeMonitorBlockEntity.class);
        if (be == null || !sender.getAbilities().mayBuild || !dev.bwr.mod.world.AssemblyAccess.permitted(level(), sender, pos)) return;
        double value = Float.intBitsToFloat(a);
        switch (command) {
            case SET_TEMPERATURE_C -> be.setHighTemperatureSetpointC(value);
            case SET_PRESSURE -> be.setLowPressureSetpointPsig(value);
            default -> { return; }
        }
        markSnapshotDirty();
    }
}
