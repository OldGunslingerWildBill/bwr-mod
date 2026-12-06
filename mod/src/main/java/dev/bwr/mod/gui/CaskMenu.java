package dev.bwr.mod.gui;

import dev.bwr.mod.cask.CaskBlockEntity;
import dev.bwr.mod.registry.BwrBlocks;
import dev.bwr.mod.registry.BwrMenus;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;

/**
 * The dry storage cask's screen: the temperatures (peak cladding against the 400 C limit, canister shell, outer surface, the air going in and
 * out of the vents), the heat load, how many assemblies are loaded, the vents, and the state of the canister. One button: SEAL or UNSEAL, a
 * player's command. It is a readout; nothing here trips or vents anything.
 */
public class CaskMenu extends BwrMenu {
    public static final int CMD_SEAL = 0;

    public boolean present;
    public int assemblies;
    public int capacity = 68;
    public boolean sealed;
    public boolean inWater;
    public double heatKw;
    public double claddingC = 25;
    public double limitC = 400;
    public double shellC = 25;
    public double surfaceC = 25;
    public double airInC = 25;
    public double airOutC = 25;
    public double airKgPerS;
    public int inletsOpen = 4;
    public int outletsOpen = 4;
    public double waterCoverM;
    /** Seconds until the cladding reaches the limit at the present vents; infinity when it never does. */
    public double secondsToLimit = Double.POSITIVE_INFINITY;
    public String lastMessage = "";

    /** Client constructor. */
    public CaskMenu(int containerId, Inventory inventory, RegistryFriendlyByteBuf extra) {
        this(containerId, inventory, extra.readBlockPos());
    }

    public CaskMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(BwrMenus.CASK.get(), containerId, inventory, pos, BwrBlocks.CASK.get());
    }

    public static void open(ServerPlayer player, CaskBlockEntity be) {
        player.openMenu(new SimpleMenuProvider((id, inventory, who) -> new CaskMenu(id, inventory, be.getBlockPos()),
                Component.translatable("menu.bwr.cask")), be.getBlockPos());
    }

    private CaskBlockEntity cask() {
        return blockEntity(CaskBlockEntity.class);
    }

    @Override
    protected int syncIntervalTicks() {
        return 20;
    }

    @Override
    protected void writeSnapshot(FriendlyByteBuf buf) {
        CaskBlockEntity be = cask();
        buf.writeBoolean(be != null);
        if (be == null) {
            return;
        }
        var s = be.status();
        buf.writeVarInt(s.assemblies());
        buf.writeVarInt(s.capacity());
        buf.writeBoolean(s.sealed());
        buf.writeBoolean(s.inWater());
        buf.writeDouble(s.heatKw());
        buf.writeDouble(s.claddingC());
        buf.writeDouble(s.limitC());
        buf.writeDouble(s.shellC());
        buf.writeDouble(s.surfaceC());
        buf.writeDouble(s.airInC());
        buf.writeDouble(s.airOutC());
        buf.writeDouble(s.airKgPerS());
        buf.writeVarInt(s.inletsOpen());
        buf.writeVarInt(s.outletsOpen());
        buf.writeDouble(s.waterCoverM());
        buf.writeDouble(s.secondsToLimit());
        buf.writeUtf(dev.bwr.mod.text.BwrText.cut(lastMessage, 256), 256);
    }

    @Override
    protected void readSnapshot(FriendlyByteBuf buf) {
        present = buf.readBoolean();
        if (!present) {
            return;
        }
        assemblies = buf.readVarInt();
        capacity = buf.readVarInt();
        sealed = buf.readBoolean();
        inWater = buf.readBoolean();
        heatKw = buf.readDouble();
        claddingC = buf.readDouble();
        limitC = buf.readDouble();
        shellC = buf.readDouble();
        surfaceC = buf.readDouble();
        airInC = buf.readDouble();
        airOutC = buf.readDouble();
        airKgPerS = buf.readDouble();
        inletsOpen = buf.readVarInt();
        outletsOpen = buf.readVarInt();
        waterCoverM = buf.readDouble();
        secondsToLimit = buf.readDouble();
        lastMessage = buf.readUtf(256);
    }

    @Override
    public void handleCommand(ServerPlayer sender, int command, int a, int b) {
        CaskBlockEntity be = cask();
        if (be == null) {
            return;
        }
        if (command == CMD_SEAL) {
            var why = be.setSealed(!be.sealed());
            lastMessage = why == null ? "" : dev.bwr.mod.text.BwrText.english(why);
            if (why != null) {
                sender.displayClientMessage(why, true);
            }
        }
        markSnapshotDirty();
    }
}
