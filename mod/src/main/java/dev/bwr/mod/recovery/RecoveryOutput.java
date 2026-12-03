package dev.bwr.mod.recovery;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Indirection so the recovery station can push krypton and xenon into Mekanism tanks without this package naming a Mekanism type. */
public interface RecoveryOutput {
    void push(Level level, BlockPos pos, FissionGasStationBlockEntity station);

    final class Hook {
        private static volatile RecoveryOutput output;
        private Hook() {}
        public static void install(RecoveryOutput o) { output = o; }
        public static RecoveryOutput get() { return output; }
    }
}
