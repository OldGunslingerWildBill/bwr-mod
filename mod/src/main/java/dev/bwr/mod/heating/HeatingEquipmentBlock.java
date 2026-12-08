package dev.bwr.mod.heating;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.steam.SteamLinePort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * What the feedwater heaters and the moisture separator reheater share: a real-size {@link BigMachineBlock} (controller block entity
 * holds the state, any cell answers for it) whose flanges take water pipe (feedwater, drains), steam line (extraction or heating
 * steam). Right-click reads the machine out; sneak-right-click with an empty hand takes it in or out of
 * service. The model is the models agent's, drawn from the controller by HeatingRenderer.
 */
public abstract class HeatingEquipmentBlock extends BigMachineBlock implements SteamLinePort, dev.bwr.mod.water.WaterLinePort {
    /** The roles of the models' flanges (docs/A65-MODELS-SPEC.md). The MSR's twin nozzles are one node each: either may be piped. */
    public static final String FW_IN = "FEEDWATER_IN", FW_OUT = "FEEDWATER_OUT", STEAM = "EXTRACTION_STEAM_IN", DRAIN_OUT = "DRAIN_OUT", DRAIN_IN = "DRAIN_IN",
            STEAM_IN = "COLD_REHEAT_IN_1", STEAM_IN_2 = "COLD_REHEAT_IN_2", STEAM_OUT = "HOT_REHEAT_OUT_1", STEAM_OUT_2 = "HOT_REHEAT_OUT_2",
            HEATING_STEAM_1 = "HEATING_STEAM_1_IN", HEATING_STEAM_2 = "HEATING_STEAM_2_IN",
            SEPARATOR_DRAIN = "SEPARATOR_DRAIN_OUT", REHEATER_DRAIN = "REHEATER_DRAIN_OUT";

    protected HeatingEquipmentBlock(Properties p) { super(p); }

    /** Roles on this machine's flanges that take steam line. */
    protected abstract String[] steamRoles();
    /** Roles that take water pipe. */
    protected abstract String[] waterRoles();

    /** The role of the flange on {@code face} of this cell, or null. */
    public final String roleAt(BlockState s, Direction face) {
        if (!s.getValue(FORMED)) return null;
        var layout = layout();
        var port = layout.portAt(s.getValue(cellProperty()));
        return port != null && layout.portFace(port, s.getValue(FACING)) == face ? port.role() : null;
    }

    @Override public boolean acceptsSteamLineOn(BlockState s, Direction face) {
        String role = roleAt(s, face);
        if (role != null) for (String r : steamRoles()) if (r.equals(role)) return true;
        return false;
    }

    @Override public boolean acceptsWaterLineOn(BlockState s, Direction face) {
        String role = roleAt(s, face);
        if (role != null) for (String r : waterRoles()) if (r.equals(role)) return true;
        return false;
    }

    /** World position and face of the flange of this machine (controller at {@code root}) with {@code role}, or null. */
    public final PortSpot spot(BlockPos root, BlockState rootState, String role) {
        var layout = layout();
        var port = layout.port(role);
        if (port == null || !rootState.getValue(FORMED)) return null;
        Direction facing = rootState.getValue(FACING);
        return new PortSpot(layout.portPos(root, facing, port), layout.portFace(port, facing));
    }

    public record PortSpot(BlockPos pos, Direction face) {}

    /** The machine's own through-route: the flange a stream entering at {@code role} leaves by, or null. */
    protected abstract String through(String role);

    /**
     * Every flange a stream entering at {@code role} may leave by. A machine with one through-route (the feedwater heaters) gives just
     * {@link #through}; the moisture separator reheater overrides it, since either flange of the opposite side may be piped.
     */
    protected String[] throughAll(String role) {
        String other = through(role);
        return other == null ? new String[0] : new String[] {other};
    }

    /** Every flange a stream entering by the flange on {@code face} of cell {@code cell} may leave by (those that exist on this machine). */
    public final java.util.List<PortSpot> passThroughs(BlockPos cell, BlockState s, Direction face) {
        String role = roleAt(s, face);
        if (role == null) return java.util.List.of();
        var out = new java.util.ArrayList<PortSpot>();
        BlockPos root = root(cell, s);
        for (String other : throughAll(role)) {
            var spot = spot(root, s, other);
            if (spot != null) out.add(spot);
        }
        return out;
    }

    /** The flange a stream entering by the flange on {@code face} of cell {@code cell} leaves by (pass-through route), or null. */
    public final PortSpot passThrough(BlockPos cell, BlockState s, Direction face) {
        String role = roleAt(s, face);
        String other = role == null ? null : through(role);
        return other == null ? null : spot(root(cell, s), s, other);
    }

    @Override protected abstract InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit);

    /**
     * The shared click: a plain click opens the machine's screen (its readings and the service switch); sneak with an empty hand
     * toggles service and reads the machine out in one line, as a click always did.
     */
    protected final InteractionResult clickMachine(Level l, BlockPos root, Player player, BlockHitResult hit) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof HeatingEquipmentBlockEntity be) {
            if (!player.isShiftKeyDown()) {
                dev.bwr.mod.gui.MachineMenu.open(sp, be instanceof MoistureSeparatorReheaterBlockEntity
                        ? dev.bwr.mod.gui.MachineMenu.Panel.MSR : dev.bwr.mod.gui.MachineMenu.Panel.FEEDWATER_HEATER, root, hit.getBlockPos());
                return InteractionResult.CONSUME;
            }
            be.setInService(!be.inService());
            sp.displayClientMessage(be.status(), true);
            // The drains are a second line, in chat: the action bar holds one.
            var drains = be.drainStatus();
            if (drains != null) sp.displayClientMessage(drains, false);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    protected final <T extends BlockEntity> BlockEntityTicker<T> ticker(Level l, BlockEntityType<T> given, BlockEntityType<?> mine) {
        return l.isClientSide() || given != mine ? null : (lv, p, st, be) -> ((HeatingEquipmentBlockEntity) be).serverTick(lv, p, st);
    }
}
