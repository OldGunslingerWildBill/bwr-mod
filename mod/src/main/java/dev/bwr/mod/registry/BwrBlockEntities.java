package dev.bwr.mod.registry;

import dev.bwr.mod.BwrMod;
import dev.bwr.mod.containment.ContainmentControllerBlockEntity;
import dev.bwr.mod.containment.ContainmentPenetrationBlockEntity;
import dev.bwr.mod.containment.ContainmentVaultDoorBlockEntity;
import dev.bwr.mod.containment.ContainmentAirlockBlockEntity;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.eccs.AdsControllerBlockEntity;
import dev.bwr.mod.eccs.CondensateStorageTankBlockEntity;
import dev.bwr.mod.eccs.EccsPumpBlockEntity;
import dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity;
import dev.bwr.mod.flow.RecirculationPumpBlockEntity;
import dev.bwr.mod.fuel.FuelFabricatorBlockEntity;
import dev.bwr.mod.fuel.ReprocessingPlantBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.rods.ControlRodDriveBlockEntity;
import dev.bwr.mod.steam.MainSteamIsolationValveBlockEntity;
import dev.bwr.mod.steam.SafetyReliefValveBlockEntity;
import dev.bwr.mod.steam.TurbineSteamOutletBlockEntity;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Block entity types. Only blocks that carry state get one. */
public final class BwrBlockEntities {

    private BwrBlockEntities() {
    }

    public static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, BwrMod.MOD_ID);
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity>>
            AREA_RADIATION_MONITOR = BLOCK_ENTITIES.register("area_radiation_monitor", () -> BlockEntityType.Builder.of(
                    dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity::new, BwrBlocks.AREA_RADIATION_MONITOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.rods.RodWorthMinimizerBlockEntity>>
            ROD_WORTH_MINIMIZER = BLOCK_ENTITIES.register("rod_worth_minimizer", () -> BlockEntityType.Builder.of(
                    dev.bwr.mod.rods.RodWorthMinimizerBlockEntity::new, BwrBlocks.ROD_WORTH_MINIMIZER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.grid.FeMeterBlockEntity>> FE_METER=BLOCK_ENTITIES.register("fe_meter",()->BlockEntityType.Builder.of(dev.bwr.mod.grid.FeMeterBlockEntity::new,BwrBlocks.FE_METER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.converter.RedstoneConverterBlockEntity>>
            REDSTONE_CONVERTER = BLOCK_ENTITIES.register("redstone_converter", () -> BlockEntityType.Builder.of(
                    dev.bwr.mod.converter.RedstoneConverterBlockEntity::new, BwrBlocks.REDSTONE_CONVERTER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.grid.GridTieBlockEntity>> GRID_TIE=
            BLOCK_ENTITIES.register("grid_tie",()->BlockEntityType.Builder.of(dev.bwr.mod.grid.GridTieBlockEntity::new,BwrBlocks.GRID_TIE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ReactorControllerBlockEntity>>
            REACTOR_CONTROLLER = BLOCK_ENTITIES.register("reactor_controller",
            () -> BlockEntityType.Builder.of(ReactorControllerBlockEntity::new,
                    BwrBlocks.REACTOR_CONTROLLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ContainmentControllerBlockEntity>>
            CONTAINMENT_CONTROLLER = BLOCK_ENTITIES.register("containment_controller",
            () -> BlockEntityType.Builder.of(ContainmentControllerBlockEntity::new,
                    BwrBlocks.CONTAINMENT_CONTROLLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ContainmentVaultDoorBlockEntity>>
            CONTAINMENT_VAULT_DOOR = BLOCK_ENTITIES.register("containment_vault_door",
            () -> BlockEntityType.Builder.of(ContainmentVaultDoorBlockEntity::new,
                    BwrBlocks.CONTAINMENT_VAULT_DOOR.get(),BwrBlocks.CONTAINMENT_VAULT_DOOR_4X4.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ContainmentAirlockBlockEntity>>
            CONTAINMENT_AIRLOCK = BLOCK_ENTITIES.register("containment_airlock",
            () -> BlockEntityType.Builder.of(ContainmentAirlockBlockEntity::new,
                    BwrBlocks.CONTAINMENT_AIRLOCK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ContainmentEquipmentBlockEntity>>
            CONTAINMENT_EQUIPMENT = BLOCK_ENTITIES.register("containment_equipment",
            () -> BlockEntityType.Builder.of(ContainmentEquipmentBlockEntity::new,
                    BwrBlocks.CONTAINMENT_NITROGEN_SUPPLY.get(), BwrBlocks.CONTAINMENT_VENT_VALVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.containment.HydrogenRecombinerBlockEntity>>
            HYDROGEN_RECOMBINER = BLOCK_ENTITIES.register("hydrogen_recombiner",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.containment.HydrogenRecombinerBlockEntity::new,
                    BwrBlocks.HYDROGEN_RECOMBINER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ContainmentPenetrationBlockEntity>>
            CONTAINMENT_PENETRATION = BLOCK_ENTITIES.register("containment_penetration",
            () -> BlockEntityType.Builder.of(ContainmentPenetrationBlockEntity::new,
                    BwrBlocks.CONTAINMENT_STEAM_PENETRATION.get(),
                    BwrBlocks.CONTAINMENT_WATER_PENETRATION.get(),
                    BwrBlocks.CONTAINMENT_PASS_THROUGH.get(),
                    BwrBlocks.CONTAINMENT_POWER_PENETRATION.get(),
                    BwrBlocks.CONTAINMENT_DATA_PENETRATION.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ControlRodDriveBlockEntity>>
            CONTROL_ROD_DRIVE = BLOCK_ENTITIES.register("control_rod_drive",
            () -> BlockEntityType.Builder.of(ControlRodDriveBlockEntity::new,
                    BwrBlocks.CONTROL_ROD_DRIVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RecirculationPumpBlockEntity>>
            RECIRCULATION_PUMP = BLOCK_ENTITIES.register("recirculation_pump",
            () -> BlockEntityType.Builder.of(RecirculationPumpBlockEntity::new,
                    BwrBlocks.RECIRCULATION_PUMP.get(), BwrBlocks.RIP_PUMP.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SafetyReliefValveBlockEntity>>
            SAFETY_RELIEF_VALVE = BLOCK_ENTITIES.register("safety_relief_valve",
            () -> BlockEntityType.Builder.of(SafetyReliefValveBlockEntity::new,
                    BwrBlocks.SAFETY_RELIEF_VALVE.get(), BwrBlocks.ADS_RELIEF_VALVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<MainSteamIsolationValveBlockEntity>>
            MSIV = BLOCK_ENTITIES.register("msiv",
            () -> BlockEntityType.Builder.of(MainSteamIsolationValveBlockEntity::new,
                    BwrBlocks.MSIV.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.reactor.RpvWaterInjectionPortBlockEntity>>
            RPV_WATER_INJECTION_PORT = BLOCK_ENTITIES.register("rpv_water_injection_port",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.reactor.RpvWaterInjectionPortBlockEntity::new,
                    BwrBlocks.RPV_WATER_INJECTION_PORT.get(), BwrBlocks.RECIRCULATION_OUTLET.get(), BwrBlocks.RECIRCULATION_INLET.get(),
                    BwrBlocks.RPV_BOTTOM_DRAIN_PORT.get()).build(null));

    /**
     * The RPV main steam nozzle. It carries a stop position, so it needs state;
     * it carries no ticker, because the controller walks its own nozzles.
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<RpvSteamOutletBlockEntity>>
            RPV_STEAM_OUTLET = BLOCK_ENTITIES.register("rpv_steam_outlet",
            () -> BlockEntityType.Builder.of(RpvSteamOutletBlockEntity::new,
                    BwrBlocks.RPV_STEAM_OUTLET.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<TurbineSteamOutletBlockEntity>>
            TURBINE_STEAM_OUTLET = BLOCK_ENTITIES.register("turbine_steam_outlet",
            () -> BlockEntityType.Builder.of(TurbineSteamOutletBlockEntity::new,
                    BwrBlocks.TURBINE_STEAM_OUTLET.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.steam.TurbineValveBlockEntity>> TURBINE_VALVE =
            BLOCK_ENTITIES.register("turbine_valve", () -> BlockEntityType.Builder.of(dev.bwr.mod.steam.TurbineValveBlockEntity::new,
                    BwrBlocks.STEAM_STOP_VALVE.get(), BwrBlocks.TURBINE_CONTROL_VALVE.get(), BwrBlocks.BYPASS_STEAM_VALVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.water.PipeProcessMonitorBlockEntity>> PIPE_PROCESS_MONITOR =
            BLOCK_ENTITIES.register("pipe_process_monitor", () -> BlockEntityType.Builder.of(dev.bwr.mod.water.PipeProcessMonitorBlockEntity::new,
                    BwrBlocks.PIPE_PROCESS_MONITOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity>> LUBE_OIL_PIPE_MONITOR =
            BLOCK_ENTITIES.register("lube_oil_pipe_monitor", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity::new,
                    BwrBlocks.LUBE_OIL_PIPE_MONITOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity>> MOTOR_OPERATED_WATER_VALVE =
            BLOCK_ENTITIES.register("motor_operated_water_valve", () -> BlockEntityType.Builder.of(dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity::new,
                    BwrBlocks.MOTOR_OPERATED_WATER_VALVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.LubeOilValveBlockEntity>> LUBE_OIL_VALVE =
            BLOCK_ENTITIES.register("lube_oil_valve", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.LubeOilValveBlockEntity::new,
                    BwrBlocks.LUBE_OIL_VALVE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.TurbineStandBlockEntity>> TURBINE_STAND =
            BLOCK_ENTITIES.register("turbine_stand", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.TurbineStandBlockEntity::new,
                    BwrBlocks.LP_BLADE_STAND.get(), BwrBlocks.CASING_LAYDOWN_STAND.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.TurbineWreckBlockEntity>> TURBINE_SHAFT_WRECK =
            BLOCK_ENTITIES.register("turbine_shaft_wreck", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.TurbineWreckBlockEntity::new,
                    BwrBlocks.TURBINE_SHAFT_WRECK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.TurbineAuxBlockEntity>> TURBINE_AUX =
            BLOCK_ENTITIES.register("turbine_aux", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.TurbineAuxBlockEntity::new,
                    BwrBlocks.MAIN_OIL_TANK.get(), BwrBlocks.SHAFT_OIL_PUMP.get(), BwrBlocks.GENERATOR_COOLING_SKID.get(), BwrBlocks.OIL_FILTER_HOUSING.get(),
                    BwrBlocks.LUBE_OIL_CONDITIONER.get(), BwrBlocks.RFT_AUX_OIL_PUMP.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.reactor.CavityDrainPortBlockEntity>> CAVITY_DRAIN_PORT =
            BLOCK_ENTITIES.register("cavity_drain_port", () -> BlockEntityType.Builder.of(dev.bwr.mod.reactor.CavityDrainPortBlockEntity::new,
                    BwrBlocks.CAVITY_DRAIN_PORT.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.reactor.CavityFillPortBlockEntity>> CAVITY_FILL_PORT =
            BLOCK_ENTITIES.register("cavity_fill_port", () -> BlockEntityType.Builder.of(dev.bwr.mod.reactor.CavityFillPortBlockEntity::new,
                    BwrBlocks.CAVITY_FILL_PORT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.offgas.SjaeBlockEntity>> SJAE =
            BLOCK_ENTITIES.register("steam_jet_air_ejector", () -> BlockEntityType.Builder.of(dev.bwr.mod.offgas.SjaeBlockEntity::new,
                    BwrBlocks.STEAM_JET_AIR_EJECTOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.heating.FeedwaterHeaterBlockEntity>> FEEDWATER_HEATER =
            BLOCK_ENTITIES.register("feedwater_heater", () -> BlockEntityType.Builder.of(dev.bwr.mod.heating.FeedwaterHeaterBlockEntity::new,
                    BwrBlocks.LP_FEEDWATER_HEATER.get(), BwrBlocks.HP_FEEDWATER_HEATER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity>> MOISTURE_SEPARATOR_REHEATER =
            BLOCK_ENTITIES.register("moisture_separator_reheater", () -> BlockEntityType.Builder.of(dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity::new,
                    BwrBlocks.MOISTURE_SEPARATOR_REHEATER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.offgas.CarPumpBlockEntity>> CAR_PUMP =
            BLOCK_ENTITIES.register("car_pump", () -> BlockEntityType.Builder.of(dev.bwr.mod.offgas.CarPumpBlockEntity::new,
                    BwrBlocks.CAR_PUMP.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.CollectorTankBlockEntity>> RW_COLLECTOR =
            BLOCK_ENTITIES.register("radwaste_collector_tank", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.CollectorTankBlockEntity::new, BwrBlocks.RADWASTE_COLLECTOR_TANK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.FilterSkidBlockEntity>> RW_SKID =
            BLOCK_ENTITIES.register("radwaste_filter_demineralizer", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.FilterSkidBlockEntity::new, BwrBlocks.RADWASTE_FILTER_DEMINERALIZER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.SampleTankBlockEntity>> RW_SAMPLE =
            BLOCK_ENTITIES.register("radwaste_sample_tank", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.SampleTankBlockEntity::new, BwrBlocks.RADWASTE_SAMPLE_TANK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.SpentResinTankBlockEntity>> RW_RESIN_TANK =
            BLOCK_ENTITIES.register("spent_resin_tank", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.SpentResinTankBlockEntity::new, BwrBlocks.SPENT_RESIN_TANK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.HicStationBlockEntity>> RW_HIC_STATION =
            BLOCK_ENTITIES.register("hic_dewatering_station", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.HicStationBlockEntity::new, BwrBlocks.HIC_DEWATERING_STATION.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.DrumCompactorBlockEntity>> RW_COMPACTOR =
            BLOCK_ENTITIES.register("waste_drum_compactor", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.DrumCompactorBlockEntity::new, BwrBlocks.WASTE_DRUM_COMPACTOR.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.radwaste.WasteContainerBlockEntity>> WASTE_CONTAINER =
            BLOCK_ENTITIES.register("waste_container", () -> BlockEntityType.Builder.of(dev.bwr.mod.radwaste.WasteContainerBlockEntity::new, BwrBlocks.WASTE_DRUM.get(), BwrBlocks.HIGH_INTEGRITY_CONTAINER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.offgas.OffGasBlockEntity>> OFF_GAS =
            BLOCK_ENTITIES.register("off_gas_holdup_bed", () -> BlockEntityType.Builder.of(dev.bwr.mod.offgas.OffGasBlockEntity::new,
                    BwrBlocks.OFF_GAS_HOLDUP_BED.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.recovery.FissionGasStationBlockEntity>> FISSION_GAS_STATION =
            BLOCK_ENTITIES.register("fission_gas_station", () -> BlockEntityType.Builder.of(dev.bwr.mod.recovery.FissionGasStationBlockEntity::new,
                    BwrBlocks.FISSION_GAS_STATION.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.condenser.CondenserBlockEntity>> CONDENSER =
            BLOCK_ENTITIES.register("condenser", () -> BlockEntityType.Builder.of(dev.bwr.mod.condenser.CondenserBlockEntity::new,
                    BwrBlocks.ARABELLE_CONDENSER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.cooling.CoolingBlockEntity>> COOLING =
            BLOCK_ENTITIES.register("cooling", () -> BlockEntityType.Builder.of(dev.bwr.mod.cooling.CoolingBlockEntity::new,
                    BwrBlocks.NATURAL_DRAFT_TOWER.get(), BwrBlocks.MECHANICAL_DRAFT_TOWER.get(), BwrBlocks.CIRCULATING_WATER_PUMP.get(),
                    BwrBlocks.MAKEUP_WATER_PUMP.get(), BwrBlocks.SCREENED_WATER_INTAKE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.power.PowerModuleBlockEntity>> POWER_MODULE =
            BLOCK_ENTITIES.register("power_module", () -> BlockEntityType.Builder.of(dev.bwr.mod.power.PowerModuleBlockEntity::new,
                    BwrBlocks.HP_TURBINE.get(), BwrBlocks.LP_TURBINE.get(), BwrBlocks.NUCLEAR_GENERATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FuelFabricatorBlockEntity>>
            FUEL_FABRICATOR = BLOCK_ENTITIES.register("fuel_fabricator",
            () -> BlockEntityType.Builder.of(FuelFabricatorBlockEntity::new,
                    BwrBlocks.FUEL_FABRICATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<ReprocessingPlantBlockEntity>>
            REPROCESSING_PLANT = BLOCK_ENTITIES.register("reprocessing_plant",
            () -> BlockEntityType.Builder.of(ReprocessingPlantBlockEntity::new,
                    BwrBlocks.REPROCESSING_PLANT.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.isotope.IsotopeSeparatorBlockEntity>>
            ISOTOPE_SEPARATOR = BLOCK_ENTITIES.register("isotope_separator",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.isotope.IsotopeSeparatorBlockEntity::new,
                    BwrBlocks.ISOTOPE_SEPARATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.isotope.RtgBlockEntity>>
            RTG = BLOCK_ENTITIES.register("rtg",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.isotope.RtgBlockEntity::new,
                    BwrBlocks.RTG.get()).build(null));
    /** The Large RTG's controller cell: the only cell with a block entity. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.isotope.LargeRtgBlockEntity>>
            LARGE_RTG = BLOCK_ENTITIES.register("large_rtg",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.isotope.LargeRtgBlockEntity::new,
                    BwrBlocks.LARGE_RTG.get()).build(null));

    /** The beam lamps (xenon floodlight, xenon high-bay, HPS flat panel): the aim and the list of light blocks placed. */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.floodlight.BeamLampBlockEntity>>
            BEAM_LAMP = BLOCK_ENTITIES.register("beam_lamp",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.floodlight.BeamLampBlockEntity::new,
                    BwrBlocks.XENON_FLOODLIGHT.get(), BwrBlocks.XENON_HIGH_BAY.get(), BwrBlocks.HPS_FLAT_PANEL.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.spentfuel.SpentFuelPoolBlockEntity>>
            SPENT_FUEL_POOL = BLOCK_ENTITIES.register("spent_fuel_pool",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.spentfuel.SpentFuelPoolBlockEntity::new,
                    BwrBlocks.SPENT_FUEL_POOL_CONTROLLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity>>
            REFUELLING_BRIDGE = BLOCK_ENTITIES.register("refuelling_bridge",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.refuelling.RefuellingBridgeBlockEntity::new,
                    BwrBlocks.REFUELLING_BRIDGE_CONSOLE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.refuelling.BuildingCraneBlockEntity>>
            BUILDING_CRANE = BLOCK_ENTITIES.register("building_crane",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.refuelling.BuildingCraneBlockEntity::new,
                    BwrBlocks.BUILDING_CRANE_CONSOLE.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.refuelling.HeadStandBlockEntity>>
            HEAD_STAND = BLOCK_ENTITIES.register("head_stand",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.refuelling.HeadStandBlockEntity::new,
                    BwrBlocks.HEAD_STAND.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.reactor.StudTensionerBlockEntity>>
            STUD_TENSIONER = BLOCK_ENTITIES.register("stud_tensioner",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.reactor.StudTensionerBlockEntity::new,
                    BwrBlocks.STUD_TENSIONER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.spentfuel.NewFuelElevatorBlockEntity>>
            NEW_FUEL_ELEVATOR = BLOCK_ENTITIES.register("new_fuel_elevator",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.spentfuel.NewFuelElevatorBlockEntity::new,
                    BwrBlocks.NEW_FUEL_ELEVATOR.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.cask.CaskBlockEntity>>
            CASK = BLOCK_ENTITIES.register("cask",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.cask.CaskBlockEntity::new, BwrBlocks.CASK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.refuelling.EquipmentPadBlockEntity>>
            EQUIPMENT_PAD = BLOCK_ENTITIES.register("equipment_pad",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.refuelling.EquipmentPadBlockEntity::new,
                    BwrBlocks.EQUIPMENT_PAD.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<SuppressionPoolBlockEntity>>
            SUPPRESSION_POOL = BLOCK_ENTITIES.register("suppression_pool",
            () -> BlockEntityType.Builder.of(SuppressionPoolBlockEntity::new,
                    BwrBlocks.SUPPRESSION_POOL_CONTROLLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.suppression.SuppressionPoolPortBlockEntity>> SUPPRESSION_POOL_PORT =
            BLOCK_ENTITIES.register("suppression_pool_port",()->BlockEntityType.Builder.of(dev.bwr.mod.suppression.SuppressionPoolPortBlockEntity::new,
                    BwrBlocks.SUPPRESSION_POOL_SUCTION.get(),BwrBlocks.SUPPRESSION_POOL_RETURN.get(),BwrBlocks.SUPPRESSION_POOL_DRAIN.get(),BwrBlocks.SUPPRESSION_POOL_STEAM_INLET.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.suppression.RhrHeatExchangerBlockEntity>> RHR_HEAT_EXCHANGER =
            BLOCK_ENTITIES.register("rhr_heat_exchanger",()->BlockEntityType.Builder.of(dev.bwr.mod.suppression.RhrHeatExchangerBlockEntity::new,
                    BwrBlocks.RHR_HEAT_EXCHANGER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.rwcu.RwcuPumpBlockEntity>> RWCU_PUMP =
            BLOCK_ENTITIES.register("rwcu_pump",()->BlockEntityType.Builder.of(dev.bwr.mod.rwcu.RwcuPumpBlockEntity::new,BwrBlocks.RWCU_PUMP.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.rwcu.RwcuRegenBlockEntity>> RWCU_REGEN =
            BLOCK_ENTITIES.register("rwcu_regenerative_heat_exchanger",()->BlockEntityType.Builder.of(dev.bwr.mod.rwcu.RwcuRegenBlockEntity::new,BwrBlocks.RWCU_REGENERATIVE_HEAT_EXCHANGER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.rwcu.RwcuCoolerBlockEntity>> RWCU_COOLER =
            BLOCK_ENTITIES.register("rwcu_nonregenerative_heat_exchanger",()->BlockEntityType.Builder.of(dev.bwr.mod.rwcu.RwcuCoolerBlockEntity::new,BwrBlocks.RWCU_NONREGENERATIVE_HEAT_EXCHANGER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.rwcu.RwcuDeminBlockEntity>> RWCU_DEMIN =
            BLOCK_ENTITIES.register("rwcu_filter_demineralizer",()->BlockEntityType.Builder.of(dev.bwr.mod.rwcu.RwcuDeminBlockEntity::new,BwrBlocks.RWCU_FILTER_DEMINERALIZER.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.containment.ContainmentSprayHeaderBlockEntity>> CONTAINMENT_SPRAY_HEADER =
            BLOCK_ENTITIES.register("containment_spray_header", () -> BlockEntityType.Builder.of(
                    dev.bwr.mod.containment.ContainmentSprayHeaderBlockEntity::new,
                    BwrBlocks.CONTAINMENT_SPRAY_HEADER.get()).build(null));

    /**
     * One type for all six emergency injection machines. They differ only in
     * the {@code EccsDesign} their block carries, which the block entity reads
     * off its own block state, so there is nothing per-machine to register.
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<EccsPumpBlockEntity>>
            ECCS_PUMP = BLOCK_ENTITIES.register("eccs_pump",
            () -> BlockEntityType.Builder.of(EccsPumpBlockEntity::new,
                    BwrBlocks.RCIC_TWL.get(),
                    BwrBlocks.HPCI_TURBINE.get(),
                    BwrBlocks.RCIC_TURBINE_PUMP.get(),
                    BwrBlocks.HPCI_TURBINE_PUMP.get(),
                    BwrBlocks.HPCS_PUMP.get(),
                    BwrBlocks.LPCS_PUMP.get(),
                    BwrBlocks.RHR_PUMP.get(),
                    BwrBlocks.SLC_PUMP.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<AdsControllerBlockEntity>>
            ADS_CONTROLLER = BLOCK_ENTITIES.register("ads_controller",
            () -> BlockEntityType.Builder.of(AdsControllerBlockEntity::new,
                    BwrBlocks.ADS_CONTROLLER.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<CondensateStorageTankBlockEntity>>
            CONDENSATE_STORAGE_TANK = BLOCK_ENTITIES.register("condensate_storage_tank",
            () -> BlockEntityType.Builder.of(CondensateStorageTankBlockEntity::new,
                    BwrBlocks.CONDENSATE_STORAGE_TANK.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.eccs.SlcTankBlockEntity>> SLC_TANK =
            BLOCK_ENTITIES.register("slc_boron_tank", () -> BlockEntityType.Builder.of(dev.bwr.mod.eccs.SlcTankBlockEntity::new,BwrBlocks.SLC_BORON_TANK.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.water.WaterDischargeBlockEntity>> WATER_DISCHARGE =
            BLOCK_ENTITIES.register("water_discharge_port", () -> BlockEntityType.Builder.of(dev.bwr.mod.water.WaterDischargeBlockEntity::new,BwrBlocks.WATER_DISCHARGE_PORT.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>,BlockEntityType<dev.bwr.mod.water.WaterOutletChuteBlockEntity>> WATER_OUTLET_CHUTE =
            BLOCK_ENTITIES.register("water_outlet_chute", () -> BlockEntityType.Builder.of(dev.bwr.mod.water.WaterOutletChuteBlockEntity::new,BwrBlocks.WATER_OUTLET_CHUTE.get()).build(null));

    /**
     * One type for both reactor feed pumps. They differ only in the
     * {@code FeedwaterDesign} their block carries, which the block entity reads
     * off its own block state, so there is nothing per-machine to register.
     */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FeedwaterPumpBlockEntity>>
            FEEDWATER_PUMP = BLOCK_ENTITIES.register("feedwater_pump",
            () -> BlockEntityType.Builder.of(FeedwaterPumpBlockEntity::new,
                    BwrBlocks.MOTOR_FEED_PUMP.get(),
                    BwrBlocks.TURBINE_FEED_PUMP.get()).build(null));

    /** One type for all the control panel blocks (vertical, benchboard, console, back panel, the duplex board's panel cells, the mountable trim blocks). */
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<dev.bwr.mod.panel.PanelBlockEntity>>
            PANEL = BLOCK_ENTITIES.register("panel",
            () -> BlockEntityType.Builder.of(dev.bwr.mod.panel.PanelBlockEntity::new,
                    java.util.stream.Stream.concat(
                            BwrBlocks.ANGLED_RUNS.values().stream().map(b -> (net.minecraft.world.level.block.Block) b.get()),
                            java.util.stream.Stream.of(
                    BwrBlocks.CONTROL_PANEL_VERTICAL.get(),
                    BwrBlocks.CONTROL_PANEL_BENCHBOARD.get(),
                    BwrBlocks.CONTROL_PANEL_CONSOLE.get(),
                    BwrBlocks.CONTROL_PANEL_BACK.get(),
                    BwrBlocks.CONTROL_PANEL_DUPLEX.get(),
                    BwrBlocks.CONTROL_PANEL_DESK.get(),
                    BwrBlocks.CONTROL_PANEL_DESK_WIDE.get(),
                    BwrBlocks.CONTROL_PANEL_DESK_CORNER_INSIDE.get(),
                    BwrBlocks.CONTROL_PANEL_DESK_CORNER_OUTSIDE.get(),
                    BwrBlocks.CONTROL_PANEL_HEADER_STRIP.get(),
                    BwrBlocks.CONTROL_PANEL_HEADER_CANOPY.get(),
                    BwrBlocks.CONTROL_PANEL_CORNER_VERTICAL_CHAMFER.get(),
                    BwrBlocks.CONTROL_PANEL_CORNER_BENCH_CHAMFER.get())).toArray(net.minecraft.world.level.block.Block[]::new)).build(null));
}
