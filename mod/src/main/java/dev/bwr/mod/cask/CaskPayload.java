package dev.bwr.mod.cask;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Everything a cask holds, as it travels on the item, in the crane's hook and on the transporter: the assemblies by basket cell (empty stack =
 * free cell, every item component kept, so an assembly comes out exactly as it went in), whether the canister is sealed, and the temperatures
 * with the game time they were true at.
 */
public record CaskPayload(List<ItemStack> cells, boolean sealed, double fuelC, double shellC, double surfaceC, long atTick) {
    public static final CaskPayload EMPTY = new CaskPayload(List.of(), false, Double.NaN, Double.NaN, Double.NaN, 0L);

    /** Cells as a compact list: the slot and the stack for each assembly. */
    public record Slot(int slot, ItemStack stack) {
        public static final Codec<Slot> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.intRange(0, CaskLayout.CAPACITY - 1).fieldOf("slot").forGetter(Slot::slot),
                ItemStack.CODEC.fieldOf("stack").forGetter(Slot::stack)).apply(i, Slot::new));
        public static final StreamCodec<RegistryFriendlyByteBuf, Slot> STREAM = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Slot::slot, ItemStack.STREAM_CODEC, Slot::stack, Slot::new);
    }

    public static final Codec<CaskPayload> CODEC = RecordCodecBuilder.create(i -> i.group(
            Slot.CODEC.listOf().optionalFieldOf("cells", List.of()).forGetter(CaskPayload::slots),
            Codec.BOOL.optionalFieldOf("sealed", false).forGetter(CaskPayload::sealed),
            Codec.DOUBLE.optionalFieldOf("fuel_c", Double.NaN).forGetter(CaskPayload::fuelC),
            Codec.DOUBLE.optionalFieldOf("shell_c", Double.NaN).forGetter(CaskPayload::shellC),
            Codec.DOUBLE.optionalFieldOf("surface_c", Double.NaN).forGetter(CaskPayload::surfaceC),
            Codec.LONG.optionalFieldOf("at", 0L).forGetter(CaskPayload::atTick)).apply(i, CaskPayload::ofSlots));
    public static final StreamCodec<RegistryFriendlyByteBuf, CaskPayload> STREAM_CODEC = StreamCodec.composite(
            Slot.STREAM.apply(ByteBufCodecs.list()), CaskPayload::slots,
            ByteBufCodecs.BOOL, CaskPayload::sealed,
            ByteBufCodecs.DOUBLE, CaskPayload::fuelC,
            ByteBufCodecs.DOUBLE, CaskPayload::shellC,
            ByteBufCodecs.DOUBLE, CaskPayload::surfaceC,
            ByteBufCodecs.VAR_LONG, CaskPayload::atTick,
            CaskPayload::ofSlots);

    private static CaskPayload ofSlots(List<Slot> slots, boolean sealed, double f, double s, double o, long at) {
        ItemStack[] cells = new ItemStack[CaskLayout.CAPACITY];
        java.util.Arrays.fill(cells, ItemStack.EMPTY);
        int top = 0;
        for (Slot sl : slots) {
            if (sl.slot() < CaskLayout.CAPACITY && !sl.stack().isEmpty()) {
                cells[sl.slot()] = sl.stack();
                top = Math.max(top, sl.slot() + 1);
            }
        }
        return new CaskPayload(List.of(cells).subList(0, top), sealed, f, s, o, at);
    }

    public List<Slot> slots() {
        List<Slot> out = new ArrayList<>();
        for (int i = 0; i < cells.size(); i++) {
            if (!cells.get(i).isEmpty()) {
                out.add(new Slot(i, cells.get(i)));
            }
        }
        return out;
    }

    public boolean isEmpty() {
        return count() == 0 && !sealed && Double.isNaN(fuelC);
    }

    public int count() {
        int n = 0;
        for (ItemStack s : cells) {
            if (!s.isEmpty()) {
                n++;
            }
        }
        return n;
    }

    public boolean hasTemperatures() {
        return !Double.isNaN(fuelC);
    }

    public CompoundTag toTag(HolderLookup.Provider registries) {
        return (CompoundTag) CODEC.encodeStart(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), this).getOrThrow();
    }

    public static CaskPayload fromTag(CompoundTag tag, HolderLookup.Provider registries) {
        return CODEC.parse(registries.createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE), tag).result().orElse(EMPTY);
    }
}
