package dev.bwr.mod.a65;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.offgas.BigMachineItem;
import dev.bwr.mod.registry.BwrItems;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * PROVISIONAL registration of the a65 models (docs/A65-MODELS-SPEC.md), so they can be placed and looked at before their behaviour exists: every
 * block id of the a65 round as a behaviour-less {@link ModelMachineBlock} (the drum: {@link WasteDrumBlock}), with its item, all drawn through one
 * block entity type. It is kept apart from BwrBlocks / BwrItems / BwrBlockEntities on purpose. To adopt a block, register the real one under the same
 * id in the usual place and delete its line from {@link #MACHINES} (or the drum's two fields) here; when nothing is left, delete this package
 * and its one line in BwrMod.
 */
public final class A65Models {
    private A65Models() {}

    public static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(BwrMod.MOD_ID);
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(BwrMod.MOD_ID);
    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, BwrMod.MOD_ID);

    /** A model block: its id (also the layout's name), the model folder group, and the model per variant (one, or empty then loaded). */
    public record Entry(String id, String group, String[] models, DeferredBlock<ModelMachineBlock> block, DeferredItem<BlockItem> item) {}

    public static final Map<String, Entry> MACHINES = new LinkedHashMap<>();

    static {
        machine("lp_feedwater_heater", "fwheat");
        machine("hp_feedwater_heater", "fwheat");
        machine("moisture_separator_reheater", "fwheat");
        machine("radwaste_collector_tank", "radwaste");
        machine("radwaste_filter_demineralizer", "radwaste");
        machine("radwaste_sample_tank", "radwaste");
        machine("spent_resin_tank", "radwaste");
        machine("hic_dewatering_station", "radwaste", "hic_dewatering_station_empty", "hic_dewatering_station_loaded");
        machine("waste_drum_compactor", "radwaste", "waste_drum_compactor_empty", "waste_drum_compactor_loaded");
        machine("high_integrity_container", "radwaste");
    }

    public static final DeferredBlock<WasteDrumBlock> WASTE_DRUM = BLOCKS.register("waste_drum", () -> new WasteDrumBlock(properties()));
    public static final DeferredItem<BlockItem> WASTE_DRUM_ITEM = ITEMS.registerSimpleBlockItem(WASTE_DRUM);

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ModelMachineBlockEntity>> MODEL_MACHINE =
            BLOCK_ENTITIES.register("a65_model_machine", () -> BlockEntityType.Builder.of(ModelMachineBlockEntity::new,
                    MACHINES.values().stream().map(e -> (Block) e.block().get()).toArray(Block[]::new)).build(null));

    private static BlockBehaviour.Properties properties() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.METAL).strength(4.0F, 60.0F).sound(SoundType.METAL);
    }

    private static void machine(String id, String group, String... models) {
        boolean variants = models.length > 1;
        DeferredBlock<ModelMachineBlock> block = BLOCKS.register(id, () -> ModelMachineBlock.create(id, variants, properties()));
        DeferredItem<BlockItem> item = ITEMS.register(id, () -> new BigMachineItem(block.get(), new Item.Properties()));
        MACHINES.put(id, new Entry(id, group, models.length == 0 ? new String[] {id} : models, block, item));
    }

    public static ModelMachineBlock block(String id) { return MACHINES.get(id).block().get(); }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        modBus.addListener(A65Models::tab);
    }

    private static void tab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() != BwrItems.TAB.get()) return;
        for (Entry e : MACHINES.values()) event.accept(e.item().get());
        event.accept(WASTE_DRUM_ITEM.get());
    }
}
