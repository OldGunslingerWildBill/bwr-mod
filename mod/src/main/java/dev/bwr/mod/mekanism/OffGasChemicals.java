package dev.bwr.mod.mekanism;

import dev.bwr.mod.BwrMod;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalBuilder;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.Optional;

/**
 * The gases the off-gas system separates. Krypton and xenon are ours ({@code bwr:krypton}, {@code bwr:xenon}); hydrogen and oxygen
 * are Mekanism's own. Loading this class resolves Mekanism types: only {@code BwrMod}'s Mekanism branch may touch it.
 */
public final class OffGasChemicals {
    private OffGasChemicals() {}

    public static final DeferredRegister<Chemical> CHEMICALS = DeferredRegister.create(MekanismAPI.CHEMICAL_REGISTRY_NAME, BwrMod.MOD_ID);

    public static final DeferredHolder<Chemical, Chemical> KRYPTON = CHEMICALS.register("krypton",
            () -> new Chemical(ChemicalBuilder.builder().gaseous().tint(0xB9D3E6)));
    public static final DeferredHolder<Chemical, Chemical> XENON = CHEMICALS.register("xenon",
            () -> new Chemical(ChemicalBuilder.builder().gaseous().tint(0xA38FD6)));

    public static void register(IEventBus modBus) { CHEMICALS.register(modBus); }

    private static Holder<Chemical> mekanism(String name) {
        Optional<? extends Holder<Chemical>> found = MekanismAPI.CHEMICAL_REGISTRY.getHolder(ResourceLocation.fromNamespaceAndPath("mekanism", name));
        return found.orElse(null);
    }

    public static Holder<Chemical> hydrogen() { return mekanism("hydrogen"); }
    public static Holder<Chemical> oxygen() { return mekanism("oxygen"); }
}
