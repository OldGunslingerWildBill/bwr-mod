package dev.bwr.mod.signal.adapters;

import dev.bwr.core.offgas.NobleGas;
import dev.bwr.core.offgas.OffGasSystem;
import dev.bwr.mod.offgas.CarPumpBlockEntity;
import dev.bwr.mod.offgas.OffGasBlockEntity;
import dev.bwr.mod.offgas.SjaeBlockEntity;
import dev.bwr.mod.recovery.FissionGasStationBlockEntity;
import dev.bwr.mod.signal.Schema;

/**
 * The condenser air-removal machines, the off-gas holdup bed and the fission gas station: the same readings and switches as their
 * computer faces (AirRemovalPeripherals, FissionGasStationPeripheral). Air flows are in g/s, as on the machines' own screens.
 * A switch here is the player's own order; nothing in this table acts by itself.
 */
final class AirRemovalSignals {
    private AirRemovalSignals() {}

    static final Schema<SjaeBlockEntity> SJAE = new Schema<SjaeBlockEntity>()
            .bool("connected", "Connected to a condenser", SjaeBlockEntity::connected)
            .number("motive_pressure", "Motive steam pressure", "psig", 0, 1200, SjaeBlockEntity::motivePsig)
            .number("motive_flow", "Motive steam flow", "kg/s", 0, 0.5, SjaeBlockEntity::motiveKgPerS)
            .number("ejected_air", "Air removed from the condenser", "g/s", 0, 50, be -> be.ejectedAirKgPerS() * 1000.0)
            .bool("to_off_gas", "Discharging to the off-gas system", SjaeBlockEntity::dischargingToOffGas)
            .number("vented_bq", "Released to the atmosphere (running total)", "Bq", 0, 1e15, SjaeBlockEntity::releasedBq);

    static final Schema<CarPumpBlockEntity> CAR = new Schema<CarPumpBlockEntity>()
            .bool("running", "Switched on", CarPumpBlockEntity::running)
            .bool("connected", "Connected to a condenser", CarPumpBlockEntity::connected)
            .number("speed", "Pump speed", "fraction", 0, 1, CarPumpBlockEntity::speedFraction)
            .number("pulled_air", "Air removed from the condenser", "g/s", 0, 500, be -> be.pulledAirKgPerS() * 1000.0)
            .bool("to_off_gas", "Discharging to the off-gas system", CarPumpBlockEntity::dischargingToOffGas)
            .number("energy_fe", "Stored energy", "FE", 0, CarPumpBlockEntity.FE_PER_TICK * 20.0, CarPumpBlockEntity::storedFE)
            .number("vented_bq", "Released to the atmosphere (running total)", "Bq", 0, 1e15, CarPumpBlockEntity::releasedBq)
            .toggle("run", "Start / stop", (be, v) -> { be.setRunning(v >= 0.5); return true; });

    static final Schema<OffGasBlockEntity> OFF_GAS = new Schema<OffGasBlockEntity>()
            .number("inlet_rate", "Activity arriving", "Bq/s", 0, 1e12, be -> be.system().inletBqPerS())
            .number("held", "Activity held in the bed", "Bq", 0, 1e15, be -> be.system().heldBq())
            .number("stack_rate", "Release up the stack", "Bq/s", 0, 1e12, be -> be.system().stackBqPerS())
            .number("stack_total", "Released up the stack (running total)", "Bq", 0, 1e15, be -> be.system().totalStackBq())
            .bool("recombiner", "Recombiner switched on", be -> be.system().recombiner())
            .number("hydrogen", "Hydrogen held", "kg", 0, OffGasSystem.PERMANENT_BUFFER_KG, be -> be.system().hydrogenKg())
            .number("oxygen", "Oxygen held", "kg", 0, OffGasSystem.PERMANENT_BUFFER_KG, be -> be.system().oxygenKg())
            .number("krypton", "Krypton held", "mB", 0, OffGasSystem.NOBLE_BUFFER_MB, be -> be.system().bufferMb(NobleGas.Family.KRYPTON))
            .number("xenon", "Xenon held", "mB", 0, OffGasSystem.NOBLE_BUFFER_MB, be -> be.system().bufferMb(NobleGas.Family.XENON))
            .toggle("recombiner", "Recombiner on / off", (be, v) -> { be.system().setRecombiner(v >= 0.5); be.setChanged(); return true; });

    static final Schema<FissionGasStationBlockEntity> FISSION_GAS = new Schema<FissionGasStationBlockEntity>()
            .bool("bundle_present", "Fuel assembly in the station", be -> !be.inventory().getStackInSlot(0).isEmpty())
            .bool("working", "Drawing gas", FissionGasStationBlockEntity::working)
            .number("progress", "Progress on this assembly", "fraction", 0, 1, FissionGasStationBlockEntity::progress)
            .number("energy_fe", "Stored energy", "FE", 0, FissionGasStationBlockEntity.FE_PER_TICK * 20.0, FissionGasStationBlockEntity::storedFE)
            .number("krypton", "Krypton held", "mB", 0, FissionGasStationBlockEntity.BUFFER_MB, FissionGasStationBlockEntity::kryptonMb)
            .number("xenon", "Xenon held", "mB", 0, FissionGasStationBlockEntity.BUFFER_MB, FissionGasStationBlockEntity::xenonMb);
}
