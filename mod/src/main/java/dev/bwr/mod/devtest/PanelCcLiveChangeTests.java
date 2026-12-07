package dev.bwr.mod.devtest;

import com.mojang.authlib.GameProfile;
import dev.bwr.mod.BwrMod;
import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.UUID;

/**
 * A computer on a control room panel holds its {@code bwr_panel} peripheral for as long as the modem stays: the peripheral
 * must follow what happens to the panel afterwards (components mounted or removed, blocks joining or leaving the group, a
 * member's chunk unloading, the block it was obtained on being broken). Everything CC-specific is in
 * {@link PanelCcLiveChangeCcChecks}; without CC these tests just succeed.
 */
@GameTestHolder("bwr")
@PrefixGameTestTemplate(false)
public final class PanelCcLiveChangeTests {
    private PanelCcLiveChangeTests() {
    }

    /** A panel fixture far from anything else: a player, forced chunks, and a clean start and finish. */
    static final class Fx {
        final GameTestHelper helper;
        final ServerLevel level;
        final BlockPos origin;
        final ServerPlayer player;
        private final java.util.List<long[]> forced = new java.util.ArrayList<>();

        private Fx(GameTestHelper helper, BlockPos origin) {
            this.helper = helper;
            this.level = helper.getLevel();
            this.origin = origin;
            this.player = FakePlayerFactory.get(level, new GameProfile(
                    UUID.nameUUIDFromBytes("panel-cc-live-change".getBytes(java.nio.charset.StandardCharsets.UTF_8)), "panel-cc-live"));
        }

        static Fx open(GameTestHelper helper, int x, int y, int z) {
            Fx f = new Fx(helper, new BlockPos(x, y, z));
            f.player.setGameMode(GameType.SURVIVAL);
            f.player.getInventory().clearContent();
            f.player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(BwrItems.PANEL_WRENCH.get()));
            return f;
        }

        void force(int cx, int cz) {
            FixtureChunks.force(level, this, cx, cz, true);
            forced.add(new long[] {cx, cz});
            level.getChunk(cx, cz);
        }

        void unforce(int cx, int cz) {
            FixtureChunks.force(level, this, cx, cz, false);
            forced.removeIf(c -> c[0] == cx && c[1] == cz);
        }

        /** Forces the 3 x 3 chunks around the origin and empties the fixture volume. */
        void forceAround() {
            for (int cx = (origin.getX() >> 4) - 1; cx <= (origin.getX() >> 4) + 1; cx++) {
                for (int cz = (origin.getZ() >> 4) - 1; cz <= (origin.getZ() >> 4) + 1; cz++) {
                    force(cx, cz);
                }
            }
            clear();
        }

        void clear() {
            for (int dx = -6; dx <= 2; dx++) {
                for (int dy = -2; dy <= 2; dy++) {
                    for (int dz = -2; dz <= 2; dz++) {
                        BlockPos pos = origin.offset(dx, dy, dz);
                        if (level.isLoaded(pos) && !level.getBlockState(pos).isAir()) {
                            level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
                        }
                    }
                }
            }
        }

        /** Where the player stands: in front of the panel (it faces north) and in reach of the origin and two blocks to its west. */
        void standNear(BlockPos pos) {
            player.setPos(pos.getX() + 0.5, pos.getY() - 1.0, pos.getZ() - 2.5);
        }

        void panel(BlockPos pos, Direction facing) {
            panel(pos, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState(), facing);
        }

        void panel(BlockPos pos, BlockState state, Direction facing) {
            level.setBlock(pos, state.setValue(PanelBlock.FACING, facing), 3);
        }

        PanelBlockEntity be(BlockPos pos) {
            return (PanelBlockEntity) level.getBlockEntity(pos);
        }

        void close() {
            if (level.isLoaded(origin)) {
                clear();
            }
            for (long[] c : new java.util.ArrayList<>(forced)) {
                FixtureChunks.force(level, this, (int) c[0], (int) c[1], false);
            }
            forced.clear();
        }
    }

    private static boolean noCc(String name) {
        if (BwrMod.isComputerCraftPresent()) {
            return false;
        }
        System.out.println("CC-ABSENT SKIP: " + name);
        return true;
    }

    /** Points 1 to 3: a component mounted after the peripheral was obtained, removed, and removed then mounted again with the same label. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ccHeldPeripheralFollowsMountedAndRemovedComponents(GameTestHelper helper) throws Exception {
        if (noCc("ccHeldPeripheralFollowsMountedAndRemovedComponents")) {
            helper.succeed();
            return;
        }
        Fx f = Fx.open(helper, 61_000, 110, 61_000);
        try {
            f.forceAround();
            PanelCcLiveChangeCcChecks.componentChanges(helper, f);
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /** Points 4 to 6: a block joining the group later, leaving again, and blocks that do not join (other facing, other panel type). */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ccHeldPeripheralFollowsBlocksJoiningAndLeavingTheGroup(GameTestHelper helper) throws Exception {
        if (noCc("ccHeldPeripheralFollowsBlocksJoiningAndLeavingTheGroup")) {
            helper.succeed();
            return;
        }
        Fx f = Fx.open(helper, 61_000, 110, 61_032);
        try {
            f.forceAround();
            PanelCcLiveChangeCcChecks.groupChanges(helper, f);
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /** Point 7: the block the peripheral was obtained on is broken. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void ccHeldPeripheralOfABrokenBlockFailsCleanly(GameTestHelper helper) throws Exception {
        if (noCc("ccHeldPeripheralOfABrokenBlockFailsCleanly")) {
            helper.succeed();
            return;
        }
        Fx f = Fx.open(helper, 61_000, 110, 61_064);
        try {
            f.forceAround();
            PanelCcLiveChangeCcChecks.anchorRemoved(helper, f);
        } finally {
            f.close();
        }
        helper.succeed();
    }

    /**
     * Point 8: a group member whose chunk unloads. Panel block A sits at the west edge of its chunk and B west of it in the
     * neighbouring chunk; only a chunk three away from B is kept, so B unloads (distance 3) while A stays loaded without
     * ticking (distance 2).
     */
    @GameTest(template = "empty", timeoutTicks = 900)
    public static void ccHeldPeripheralDropsAndRegainsAMemberInAnUnloadedChunk(GameTestHelper helper) {
        if (noCc("ccHeldPeripheralDropsAndRegainsAMemberInAnUnloadedChunk")) {
            helper.succeed();
            return;
        }
        Fx f = Fx.open(helper, 61_024, 110, 62_008);
        PanelCcLiveChangeCcChecks.chunkUnload(helper, f);
    }
}
