package dev.bwr.mod.devtest;

import dev.bwr.mod.panel.PanelBlock;
import dev.bwr.mod.panel.PanelBlockEntity;
import dev.bwr.mod.panel.PanelOps;
import dev.bwr.mod.panel.component.ComponentTypes;
import dev.bwr.mod.panel.component.Footprint;
import dev.bwr.mod.panel.component.Footprints;
import dev.bwr.mod.panel.component.ModeSwitchData;
import dev.bwr.mod.panel.component.PanelComponent;
import dev.bwr.mod.panel.model.PanelModels;
import dev.bwr.mod.registry.BwrBlocks;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * The Reactor Mode Switch and the Key Machine in the panel client check: the switch at each of its four positions with the key
 * out and with the key in (a block each, in a row), a view of the whole row, the machine, and a row above with the switch at
 * every size it offers (smallest to biggest, left to right) next to a standard 8 x 12 control switch. Every picture is 1920 x 1080.
 * The check confirms that the client holds each switch at the position and key state it was built with and that the baked
 * model {@code ge_sb_mode_key} is loaded (otherwise the pictures would show the procedural fallback).
 */
final class PanelModeSwitchShowcase {
    private PanelModeSwitchShowcase() {
    }

    private static final int BASE_X = 6600;
    private static final int Y = 130;
    private static final int Z = 5700;
    private static final long KEY_CODE = 0x4F2A_1111_2222_3333L;
    static final String[] NAMES = {"mode-switch-sd-key-out", "mode-switch-refuel-key-out", "mode-switch-start-key-out",
            "mode-switch-run-key-out", "mode-switch-sd-key-in", "mode-switch-refuel-key-in", "mode-switch-start-key-in",
            "mode-switch-run-key-in", "mode-switch-row", "key-machine", "mode-switch-sizes"};
    private static final int SIZES_STAGE = 10;

    private static BlockPos panel(int i) {
        return new BlockPos(BASE_X + 2 * i, Y, Z);
    }

    private static BlockPos machine() {
        return new BlockPos(BASE_X + 2 * 8, Y, Z);
    }

    /** The block of size {@code j} (in offered order) of the sizes row; the viewer looks south, so a lower x is further right. */
    private static BlockPos sizePanel(int j) {
        return new BlockPos(BASE_X + 12 - j, Y + 2, Z);
    }

    private static Footprint size(int j) {
        return ComponentTypes.REACTOR_MODE_SWITCH.footprints().get(Footprints.offered(ComponentTypes.REACTOR_MODE_SWITCH)[j]);
    }

    private static int sizes() {
        return Footprints.offered(ComponentTypes.REACTOR_MODE_SWITCH).length;
    }

    static Vec3 target(int stage) {
        if (stage == SIZES_STAGE) {
            return new Vec3(BASE_X + 13 - sizes() / 2.0, Y + 2.5, Z);
        }
        if (stage == 8) {
            return new Vec3(BASE_X + 8.0, Y + 0.5, Z);
        }
        BlockPos at = stage == 9 ? machine() : panel(stage);
        return new Vec3(at.getX() + 0.5, Y + (stage == 9 ? 0.25 : 0.53), stage == 9 ? Z + 0.5 : Z);
    }

    static Vec3 camera(int stage) {
        Vec3 target = target(stage);
        if (stage == SIZES_STAGE) {
            return new Vec3(target.x, target.y - 1.62, Z - 4.4);
        }
        if (stage == 8) {
            return new Vec3(target.x, target.y - 1.62 + 0.5, Z - 12.0);
        }
        if (stage == 9) {
            return new Vec3(target.x, target.y + 0.9 - 1.62, Z - 1.0);
        }
        return new Vec3(target.x, target.y - 1.62, Z - 0.9);
    }

    static void build(ServerLevel level) {
        for (int x = BASE_X - 2; x <= BASE_X + 20; x++) {
            for (int z = Z - 14; z <= Z + 2; z++) {
                level.setBlock(new BlockPos(x, Y - 1, z), Blocks.SMOOTH_STONE.defaultBlockState(), 2);
                for (int y = Y; y <= Y + 4; y++) {
                    level.setBlock(new BlockPos(x, y, z), Blocks.AIR.defaultBlockState(), 2);
                }
            }
        }
        for (int i = 0; i < 8; i++) {
            BlockPos pos = panel(i);
            level.setBlock(pos, BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH), 3);
            PanelComponent sw = PanelOps.placeDirect(level, pos, 3, 3, ComponentTypes.REACTOR_MODE_SWITCH, ComponentTypes.REACTOR_MODE_SWITCH.realDefaultFootprint());
            ModeSwitchData data = (ModeSwitchData) sw.data();
            data.position = i % 4;
            if (i >= 4) {
                data.keyIn = true;
                data.keyBitting = KEY_CODE;
                data.lockCode = KEY_CODE;
            }
            sw.type().onLoaded(sw);
            if (level.getBlockEntity(pos) instanceof PanelBlockEntity be) {
                be.setChanged();
                be.syncFull();
            }
        }
        level.setBlock(machine(), BwrBlocks.KEY_MACHINE.get().defaultBlockState(), 3);
        // The sizes row: one block per offered size, the switch centred on it and standing on its bottom edge, then a control switch.
        for (int j = 0; j <= sizes(); j++) {
            level.setBlock(sizePanel(j), BwrBlocks.CONTROL_PANEL_VERTICAL.get().defaultBlockState().setValue(PanelBlock.FACING, Direction.NORTH), 3);
        }
        for (int j = 0; j < sizes(); j++) {
            Footprint f = size(j);
            PanelComponent sw = PanelOps.placeDirect(level, sizePanel(j), (16 - f.w()) / 2, 16 - f.h(), ComponentTypes.REACTOR_MODE_SWITCH, f);
            if (sw == null) {
                throw new IllegalStateException("the " + f + " mode switch does not fit its block");
            }
            ((ModeSwitchData) sw.data()).position = 3;
            sw.type().onLoaded(sw);
        }
        if (PanelOps.placeDirect(level, sizePanel(sizes()), 4, 4, ComponentTypes.CONTROL_SWITCH, Footprint.of(8, 12)) == null) {
            throw new IllegalStateException("the control switch does not fit its block");
        }
        for (int j = 0; j <= sizes(); j++) {
            if (level.getBlockEntity(sizePanel(j)) instanceof PanelBlockEntity be) {
                be.setChanged();
                be.syncFull();
            }
        }
    }

    static String verify(Minecraft mc, int stage) {
        if (!PanelModels.has("ge_sb_mode_key")) {
            throw new AssertionError("ge_sb_mode_key is not loaded: the pictures would show the procedural fallback");
        }
        int checked = 0;
        for (int i = 0; i < 8; i++) {
            if (!(mc.level.getBlockEntity(panel(i)) instanceof PanelBlockEntity be) || be.owned().isEmpty()) {
                throw new AssertionError("mode switch panel " + i + " is not on the client");
            }
            PanelComponent sw = be.owned().get(0);
            ModeSwitchData data = (ModeSwitchData) sw.data();
            if (data.position != i % 4 || (int) sw.output(0) != i % 4 || data.keyIn != (i >= 4)) {
                throw new AssertionError("mode switch " + i + " shows position " + data.position + " key " + data.keyIn);
            }
            checked++;
        }
        if (mc.level.getBlockState(machine()).getBlock() != BwrBlocks.KEY_MACHINE.get()) {
            throw new AssertionError("the key machine is not on the client");
        }
        for (int j = 0; j < sizes(); j++) {
            Footprint f = size(j);
            if (!(mc.level.getBlockEntity(sizePanel(j)) instanceof PanelBlockEntity be) || be.owned().size() != 1
                    || be.owned().get(0).w() != f.w() || be.owned().get(0).h() != f.h()) {
                throw new AssertionError("the " + f + " mode switch of the sizes row is not on the client");
            }
            if (f.w() != f.h()) {
                throw new AssertionError("the switch offers " + f + ", which its square plate does not fill");
            }
            checked++;
        }
        return checked + " mode switches and the key machine";
    }
}
