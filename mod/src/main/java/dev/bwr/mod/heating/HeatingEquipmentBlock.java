package dev.bwr.mod.heating;

import dev.bwr.mod.offgas.BigMachineBlock;
import dev.bwr.mod.steam.SteamLinePort;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * What the feedwater heaters and the moisture separator reheater share: a real-size {@link BigMachineBlock} (controller block entity
 * holds the state, any cell answers for it) whose flanges take water pipe (feedwater, drains), steam line (extraction or heating
 * steam) and air line (shell vents). Right-click reads the machine out; sneak-right-click with an empty hand takes it in or out of
 * service. Until the models agent's real layouts land every cell draws its own placeholder block.
 */
public abstract class HeatingEquipmentBlock extends BigMachineBlock implements SteamLinePort {
    public static final String FW_IN = "FW_IN", FW_OUT = "FW_OUT", STEAM = "STEAM", DRAIN_OUT = "DRAIN_OUT", VENT = "HEATER_VENT",
            STEAM_IN = "STEAM_IN", STEAM_OUT = "STEAM_OUT", HEATING_STEAM = "HEATING_STEAM";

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

    public boolean acceptsWaterLineOn(BlockState s, Direction face) {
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

    /** The flange a stream entering by the flange on {@code face} of cell {@code cell} leaves by (pass-through route), or null. */
    public final PortSpot passThrough(BlockPos cell, BlockState s, Direction face) {
        String role = roleAt(s, face);
        String other = role == null ? null : through(role);
        return other == null ? null : spot(root(cell, s), s, other);
    }

    @Override protected RenderShape getRenderShape(BlockState s) { return RenderShape.MODEL; }

    @Override protected abstract InteractionResult click(Level l, BlockPos root, BlockState rs, Player player, BlockHitResult hit);

    /** The shared click: sneak with an empty hand toggles service, a plain click reads the machine out. */
    protected final InteractionResult clickMachine(Level l, BlockPos root, Player player) {
        if (!l.isClientSide() && player instanceof ServerPlayer sp && l.getBlockEntity(root) instanceof HeatingEquipmentBlockEntity be) {
            if (player.isShiftKeyDown()) be.setInService(!be.inService());
            sp.displayClientMessage(be.status(), true);
        }
        return InteractionResult.sidedSuccess(l.isClientSide());
    }

    protected final <T extends BlockEntity> BlockEntityTicker<T> ticker(Level l, BlockEntityType<T> given, BlockEntityType<?> mine) {
        return l.isClientSide() || given != mine ? null : (lv, p, st, be) -> ((HeatingEquipmentBlockEntity) be).serverTick(lv, p, st);
    }
}
