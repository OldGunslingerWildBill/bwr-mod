package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.radwaste.*;
import dev.bwr.mod.condenser.CondenserBlockEntity;
import dev.bwr.mod.containment.ContainmentAirlockBlockEntity;
import dev.bwr.mod.containment.ContainmentControllerBlockEntity;
import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.containment.ContainmentPenetrationBlockEntity;
import dev.bwr.mod.containment.ContainmentSprayHeaderBlockEntity;
import dev.bwr.mod.containment.ContainmentVaultDoorBlockEntity;
import dev.bwr.mod.cooling.CoolingBlockEntity;
import dev.bwr.mod.eccs.CondensateStorageTankBlockEntity;
import dev.bwr.mod.eccs.EccsPumpBlockEntity;
import dev.bwr.mod.feedwater.FeedwaterPumpBlockEntity;
import dev.bwr.mod.flow.RecirculationPumpBlockEntity;
import dev.bwr.mod.power.PowerModuleBlockEntity;
import dev.bwr.mod.reactor.ReactorControllerBlockEntity;
import dev.bwr.mod.reactor.RpvSteamOutletBlockEntity;
import dev.bwr.mod.signal.SignalProviders;
import dev.bwr.mod.steam.MainSteamIsolationValveBlockEntity;
import dev.bwr.mod.steam.SafetyReliefValveBlockEntity;
import dev.bwr.mod.steam.TurbineSteamOutletBlockEntity;
import dev.bwr.mod.steam.TurbineValveBlockEntity;
import dev.bwr.mod.suppression.RhrHeatExchangerBlockEntity;
import dev.bwr.mod.suppression.SuppressionPoolBlockEntity;

/** Registers every built-in adapter, one per block-entity class. Called once by {@link SignalProviders}. */
public final class SignalAdapters {
    private SignalAdapters() {}

    public static void registerAll() {
        SignalProviders.register(dev.bwr.mod.grid.GridTieBlockEntity.class, GridSignals.TIE::bind);
        SignalProviders.register(dev.bwr.mod.grid.FeMeterBlockEntity.class, GridSignals.METER::bind);
        SignalProviders.register(ReactorControllerBlockEntity.class, ReactorSignals.SCHEMA::bind);
        SignalProviders.register(MainSteamIsolationValveBlockEntity.class, SteamSignals.MSIV::bind);
        SignalProviders.register(SafetyReliefValveBlockEntity.class, SteamSignals.SRV::bind);
        SignalProviders.register(TurbineValveBlockEntity.class, SteamSignals.TURBINE_VALVE::bind);
        SignalProviders.register(TurbineSteamOutletBlockEntity.class, SteamSignals.TURBINE_OUTLET::bind);
        SignalProviders.register(RpvSteamOutletBlockEntity.class, SteamSignals.RPV_OUTLET::bind);
        SignalProviders.register(dev.bwr.mod.water.MotorOperatedWaterValveBlockEntity.class, WaterSignals.WATER_VALVE::bind);
        SignalProviders.register(FeedwaterPumpBlockEntity.class, PumpSignals.FEEDWATER::bind);
        SignalProviders.register(RecirculationPumpBlockEntity.class, PumpSignals.RECIRCULATION::bind);
        SignalProviders.register(EccsPumpBlockEntity.class, PumpSignals.ECCS::bind);
        SignalProviders.register(SuppressionPoolBlockEntity.class, PlantSignals.POOL::bind);
        SignalProviders.register(RhrHeatExchangerBlockEntity.class, PlantSignals.HEAT_EXCHANGER::bind);
        SignalProviders.register(dev.bwr.mod.water.WaterOutletChuteBlockEntity.class, PlantSignals.WATER_OUTLET_CHUTE::bind);
        SignalProviders.register(CondenserBlockEntity.class, PlantSignals.CONDENSER::bind);
        SignalProviders.register(CondensateStorageTankBlockEntity.class, PlantSignals.CONDENSATE_TANK::bind);
        SignalProviders.register(CoolingBlockEntity.class, PlantSignals.COOLING::bind);
        SignalProviders.register(PowerModuleBlockEntity.class, PlantSignals::powerModule);
        SignalProviders.register(dev.bwr.mod.power.TurbineAuxBlockEntity.class, PlantSignals::aux);
        SignalProviders.register(dev.bwr.mod.power.LubeOilValveBlockEntity.class, PlantSignals.LUBE_OIL_VALVE::bind);
        SignalProviders.register(ContainmentControllerBlockEntity.class, ContainmentSignals.CONTROLLER::bind);
        SignalProviders.register(ContainmentSprayHeaderBlockEntity.class, ContainmentSignals.SPRAY_HEADER::bind);
        SignalProviders.register(ContainmentPenetrationBlockEntity.class, ContainmentSignals.PENETRATION::bind);
        SignalProviders.register(ContainmentVaultDoorBlockEntity.class, ContainmentSignals.VAULT_DOOR::bind);
        SignalProviders.register(ContainmentAirlockBlockEntity.class, ContainmentSignals.AIRLOCK::bind);
        SignalProviders.register(ContainmentEquipmentBlockEntity.class, ContainmentEquipmentSignals::of);
        SignalProviders.register(dev.bwr.mod.eccs.AdsControllerBlockEntity.class, AdsSignals.CONTROLLER::bind);
        SignalProviders.register(dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity.class, RadiationSignals.MONITOR::bind);
        SignalProviders.register(dev.bwr.mod.water.PipeProcessMonitorBlockEntity.class, RadiationSignals.PIPE_MONITOR::bind);
        SignalProviders.register(dev.bwr.mod.power.LubeOilPipeMonitorBlockEntity.class, RadiationSignals.OIL_PIPE_MONITOR::bind);
        SignalProviders.register(dev.bwr.mod.rods.RodWorthMinimizerBlockEntity.class, RwmSignals.RWM::bind);
        SignalProviders.register(dev.bwr.mod.heating.FeedwaterHeaterBlockEntity.class, HeatingSignals.HEATER::bind);
        SignalProviders.register(dev.bwr.mod.heating.MoistureSeparatorReheaterBlockEntity.class, HeatingSignals.MSR::bind);
        SignalProviders.register(dev.bwr.mod.rwcu.RwcuDeminBlockEntity.class, RwcuSignals.NANOFILTER::bind);
        SignalProviders.register(CollectorTankBlockEntity.class, RadwasteSignals.COLLECTOR::bind);
        SignalProviders.register(FilterSkidBlockEntity.class, RadwasteSignals.SKID::bind);
        SignalProviders.register(SampleTankBlockEntity.class, RadwasteSignals.SAMPLE::bind);
        SignalProviders.register(SpentResinTankBlockEntity.class, RadwasteSignals.RESIN_TANK::bind);
        SignalProviders.register(HicStationBlockEntity.class, RadwasteSignals.HIC::bind);
        SignalProviders.register(DrumCompactorBlockEntity.class, RadwasteSignals.COMPACTOR::bind);
        SignalProviders.register(dev.bwr.mod.isotope.RtgBlockEntity.class, IsotopeSignals.RTG::bind);
        SignalProviders.register(dev.bwr.mod.isotope.LargeRtgBlockEntity.class, IsotopeSignals.LARGE_RTG::bind);
        SignalProviders.register(dev.bwr.mod.offgas.SjaeBlockEntity.class, AirRemovalSignals.SJAE::bind);
        SignalProviders.register(dev.bwr.mod.offgas.CarPumpBlockEntity.class, AirRemovalSignals.CAR::bind);
        SignalProviders.register(dev.bwr.mod.offgas.OffGasBlockEntity.class, AirRemovalSignals.OFF_GAS::bind);
        SignalProviders.register(dev.bwr.mod.recovery.FissionGasStationBlockEntity.class, AirRemovalSignals.FISSION_GAS::bind);
        SignalProviders.register(dev.bwr.mod.rwcu.RwcuPumpBlockEntity.class, RwcuSignals.PUMP::bind);
        SignalProviders.register(dev.bwr.mod.rwcu.RwcuRegenBlockEntity.class, RwcuSignals.REGEN::bind);
        SignalProviders.register(dev.bwr.mod.rwcu.RwcuCoolerBlockEntity.class, RwcuSignals.COOLER::bind);
        SignalProviders.register(dev.bwr.mod.cask.CaskBlockEntity.class, StorageSignals.CASK::bind);
        SignalProviders.register(dev.bwr.mod.spentfuel.SpentFuelPoolBlockEntity.class, StorageSignals.SPENT_FUEL_POOL::bind);
        SignalProviders.register(dev.bwr.mod.eccs.SlcTankBlockEntity.class, StorageSignals.SLC::bind);
        SignalProviders.register(dev.bwr.mod.water.WaterDischargeBlockEntity.class, StorageSignals.WATER_DISCHARGE::bind);
        SignalProviders.register(dev.bwr.mod.reactor.CavityDrainPortBlockEntity.class, StorageSignals.CAVITY_DRAIN::bind);
        SignalProviders.register(dev.bwr.mod.reactor.CavityFillPortBlockEntity.class, StorageSignals.CAVITY_FILL::bind);
        SignalProviders.register(dev.bwr.mod.containment.HydrogenRecombinerBlockEntity.class, StorageSignals.RECOMBINER::bind);
        SignalProviders.register(dev.bwr.mod.spentfuel.NewFuelElevatorBlockEntity.class, ElevatorSignals.ELEVATOR::bind);
        SignalProviders.register(dev.bwr.mod.converter.RedstoneConverterBlockEntity.class, dev.bwr.mod.converter.ConverterSignals.CONVERTER::bind);
    }
}
