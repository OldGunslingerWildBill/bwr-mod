package dev.bwr.mod.offgas;

import dev.bwr.core.offgas.GasMix;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;

/** What the ejector and the pump share: finding the condensers behind a run of air line, and delivering what they pull to an off-gas bed. */
public final class AirRemovalSupport {
    private AirRemovalSupport() {}

    /** The ready condensers whose vacuum ports the run reaches, each once. */
    public static List<CondenserBlockEntity> condensers(Level l, List<AirLineNetwork.End> ends) {
        List<CondenserBlockEntity> out = new ArrayList<>();
        for (var e : ends) {
            if (e.role() != AirLineNetwork.Role.VACUUM_PORT) continue;
            var c = VacuumPortBlock.condenser(l, e.pos());
            if (c != null && !out.contains(c)) out.add(c);
        }
        return out;
    }

    /** The off-gas bed on the run, or null. */
    public static OffGasBlockEntity offGas(Level l, List<AirLineNetwork.End> ends) {
        for (var e : ends) {
            if (e.role() != AirLineNetwork.Role.OFFGAS_INLET) continue;
            BlockPos p = e.pos();
            // the inlet flange is on a cell of a full-size bed: its controller holds the bed
            if (l.isLoaded(p) && BigMachineBlock.controllerOf(l, p, l.getBlockState(p)) instanceof OffGasBlockEntity b) return b;
        }
        return null;
    }

    /** Hands the gas to the off-gas bed on the discharge run. Returns false when there is none (the machine vents it). */
    public static boolean deliver(Level l, List<AirLineNetwork.End> discharge, GasMix mix) {
        var bed = offGas(l, discharge);
        if (bed == null) return false;
        bed.accept(mix);
        return true;
    }
}
