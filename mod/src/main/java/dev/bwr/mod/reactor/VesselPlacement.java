package dev.bwr.mod.reactor;

import dev.bwr.mod.BwrMod;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;

/** What placing a block against or inside a formed vessel leaves behind. */
@EventBusSubscriber(modid = BwrMod.MOD_ID)
public final class VesselPlacement {
    private VesselPlacement() {
    }

    @SubscribeEvent
    public static void placed(BlockEvent.EntityPlaceEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !(event.getEntity() instanceof Player player)) return;
        var replaced = event.getBlockSnapshot().getState();
        // A clear shell cell gave way to this block: hand the vessel block back rather than lose it.
        if (replaced.getBlock() instanceof ReactorVesselBlock && !(event.getPlacedBlock().getBlock() instanceof ReactorVesselBlock)
                && !player.getAbilities().instabuild) {
            Block.popResource(level, event.getPos(), new ItemStack(replaced.getBlock()));
        }
        // The vessel's water is not a block. A block that took it for one and came out waterlogged would leave a real
        // water source behind when broken.
        var placed = event.getPlacedBlock();
        if (placed.hasProperty(BlockStateProperties.WATERLOGGED) && placed.getValue(BlockStateProperties.WATERLOGGED)
                && replaced.getFluidState().isEmpty() && VesselSolid.flooded(level, event.getPos())) {
            level.setBlock(event.getPos(), placed.setValue(BlockStateProperties.WATERLOGGED, false), Block.UPDATE_ALL);
        }
    }
}
