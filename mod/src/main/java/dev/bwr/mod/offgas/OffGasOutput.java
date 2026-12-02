package dev.bwr.mod.offgas;

import dev.bwr.core.offgas.OffGasSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Indirection so the off-gas bed can push separated gases into Mekanism tanks without this package naming a Mekanism type.
 * {@code BwrMod} installs the real one from {@code dev.bwr.mod.mekanism} only when Mekanism is loaded; with none installed the gas
 * goes to the stack and is counted.
 */
public interface OffGasOutput {
    void push(Level level, BlockPos pos, BlockState state, OffGasSystem system);

    final class Hook {
        private static volatile OffGasOutput output;
        private Hook() {}
        public static void install(OffGasOutput o) { output = o; }
        public static OffGasOutput get() { return output; }
    }
}
