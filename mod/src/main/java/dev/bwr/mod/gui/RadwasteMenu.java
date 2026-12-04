package dev.bwr.mod.gui;

import dev.bwr.mod.radwaste.RadwasteBlockEntity;
import dev.bwr.mod.registry.BwrMenus;
import dev.bwr.mod.rwcu.RwcuUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;

/** One screen for the radwaste machines: a headline, readings, and up to three buttons the machine names. Nothing here decides anything. */
public class RadwasteMenu extends BwrMenu {
    public static final int MAX_BUTTONS = 3;
    public String headline = "";
    public int headlineStatus;
    public List<RwcuUnit.Line> lines = List.of();
    public List<RadwasteBlockEntity.Button> buttons = List.of();

    public RadwasteMenu(int id, Inventory inv, RegistryFriendlyByteBuf b) { this(id, inv, b.readBlockPos()); }
    public RadwasteMenu(int id, Inventory inv, BlockPos p) {
        super(BwrMenus.RADWASTE.get(), id, inv, p, inv.player.level().getBlockState(p).getBlock());
    }

    public static void open(ServerPlayer p, BlockPos root) {
        var state = p.level().getBlockState(root);
        p.openMenu(new SimpleMenuProvider((id, inv, who) -> new RadwasteMenu(id, inv, root), state.getBlock().getName()), b -> b.writeBlockPos(root));
    }

    @Override protected void writeSnapshot(FriendlyByteBuf b) {
        var be = blockEntity(RadwasteBlockEntity.class);
        b.writeBoolean(be != null);
        if (be == null) return;
        var readout = be.readout();
        b.writeUtf(readout.headline());
        b.writeByte(readout.headlineStatus());
        b.writeVarInt(readout.lines().size());
        for (var l : readout.lines()) { b.writeUtf(l.label()); b.writeUtf(l.value()); b.writeUtf(l.unit()); b.writeByte(l.status()); }
        var buttons = be.buttons();
        b.writeVarInt(Math.min(MAX_BUTTONS, buttons.size()));
        for (int i = 0; i < Math.min(MAX_BUTTONS, buttons.size()); i++) {
            b.writeUtf(buttons.get(i).label()); b.writeUtf(buttons.get(i).tip()); b.writeBoolean(buttons.get(i).lit());
        }
    }

    @Override protected void readSnapshot(FriendlyByteBuf b) {
        if (!b.readBoolean()) return;
        headline = b.readUtf();
        headlineStatus = b.readByte();
        int n = b.readVarInt();
        List<RwcuUnit.Line> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(new RwcuUnit.Line(b.readUtf(), b.readUtf(), b.readUtf(), b.readByte()));
        lines = out;
        int k = b.readVarInt();
        List<RadwasteBlockEntity.Button> bs = new ArrayList<>(k);
        for (int i = 0; i < k; i++) bs.add(new RadwasteBlockEntity.Button(b.readUtf(), b.readUtf(), b.readBoolean()));
        buttons = bs;
    }

    @Override public void handleCommand(ServerPlayer sender, int command, int a, int b) {
        var be = blockEntity(RadwasteBlockEntity.class);
        if (be != null && command >= 0 && command < MAX_BUTTONS) {
            be.command(command, sender);
            markSnapshotDirty();
        }
    }
}
