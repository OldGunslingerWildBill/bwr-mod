package dev.bwr.mod.radwaste;

import com.mojang.serialization.MapCodec;
import dev.bwr.mod.offgas.BigLayout;
import dev.bwr.mod.registry.BwrBlockEntities;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;

/** The six radwaste machines. Each is a tiny subclass: its layout, its cell property and its controller block entity. */
public final class RadwasteBlocks {
    private RadwasteBlocks() {}

    public static final BigLayout COLLECTOR_LAYOUT = BigLayout.of("radwaste_collector_tank"), SKID_LAYOUT = BigLayout.of("radwaste_filter_demineralizer"),
            SAMPLE_LAYOUT = BigLayout.of("radwaste_sample_tank"), RESIN_LAYOUT = BigLayout.of("spent_resin_tank"),
            HIC_LAYOUT = BigLayout.of("hic_dewatering_station"), COMPACTOR_LAYOUT = BigLayout.of("waste_drum_compactor");

    public static final class Collector extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, COLLECTOR_LAYOUT.count() - 1);
        public static final MapCodec<Collector> CODEC = simpleCodec(Collector::new);
        public Collector(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return COLLECTOR_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_COLLECTOR.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new CollectorTankBlockEntity(p, s); }
        @Override protected String stem() { return "radwaste_collector_tank"; }
    }

    public static final class Skid extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, SKID_LAYOUT.count() - 1);
        public static final MapCodec<Skid> CODEC = simpleCodec(Skid::new);
        public Skid(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return SKID_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_SKID.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new FilterSkidBlockEntity(p, s); }
        @Override protected String stem() { return "radwaste_filter_demineralizer"; }
    }

    public static final class Sample extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, SAMPLE_LAYOUT.count() - 1);
        public static final MapCodec<Sample> CODEC = simpleCodec(Sample::new);
        public Sample(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return SAMPLE_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_SAMPLE.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new SampleTankBlockEntity(p, s); }
        @Override protected String stem() { return "radwaste_sample_tank"; }
    }

    public static final class ResinTank extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, RESIN_LAYOUT.count() - 1);
        public static final MapCodec<ResinTank> CODEC = simpleCodec(ResinTank::new);
        public ResinTank(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return RESIN_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_RESIN_TANK.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new SpentResinTankBlockEntity(p, s); }
        @Override protected String stem() { return "spent_resin_tank"; }
    }

    public static final class HicStation extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, HIC_LAYOUT.count() - 1);
        public static final MapCodec<HicStation> CODEC = simpleCodec(HicStation::new);
        public HicStation(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return HIC_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_HIC_STATION.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new HicStationBlockEntity(p, s); }
        @Override protected String stem() { return "hic_dewatering_station"; }
    }

    public static final class Compactor extends RadwasteBlock {
        public static final IntegerProperty CELL = IntegerProperty.create("cell", 0, COMPACTOR_LAYOUT.count() - 1);
        public static final MapCodec<Compactor> CODEC = simpleCodec(Compactor::new);
        public Compactor(Properties p) { super(p); }
        @Override protected MapCodec<? extends BaseEntityBlock> codec() { return CODEC; }
        @Override protected BigLayout layout() { return COMPACTOR_LAYOUT; }
        @Override protected IntegerProperty cellProperty() { return CELL; }
        @Override protected BlockEntityType<?> type() { return BwrBlockEntities.RW_COMPACTOR.get(); }
        @Override protected RadwasteBlockEntity newController(BlockPos p, BlockState s) { return new DrumCompactorBlockEntity(p, s); }
        @Override protected String stem() { return "waste_drum_compactor"; }
    }
}
