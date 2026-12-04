package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.containment.ContainmentEquipmentBlockEntity;
import dev.bwr.mod.signal.DeviceCommands;
import dev.bwr.mod.signal.Schema;
import dev.bwr.mod.signal.SignalProvider;

/**
 * The containment vent valve and the nitrogen supply, which share a block entity but not a meaning: the vent lists no nitrogen and its
 * switch opens and closes it; the nitrogen supply lists its canister and gas. Same orders as the computer face (equipmentActive).
 */
final class ContainmentEquipmentSignals {
    private ContainmentEquipmentSignals() {}

    static final Schema<ContainmentEquipmentBlockEntity> VENT = new Schema<ContainmentEquipmentBlockEntity>()
            .bool("demand", "Demanded open", ContainmentEquipmentBlockEntity::demand)
            .bool("supplied", "Powered", ContainmentEquipmentBlockEntity::supplied)
            .number("energy_fe", "Stored energy", "FE", 0, 20_000, be -> be.energy().getEnergyStored())
            .toggle("active", "Open / close", (be, v) -> DeviceCommands.equipmentActive(be, v >= 0.5));

    static final Schema<ContainmentEquipmentBlockEntity> NITROGEN = new Schema<ContainmentEquipmentBlockEntity>()
            .bool("demand", "Demanded on", ContainmentEquipmentBlockEntity::demand)
            .bool("supplied", "Powered and supplied", ContainmentEquipmentBlockEntity::supplied)
            .number("energy_fe", "Stored energy", "FE", 0, 20_000, be -> be.energy().getEnergyStored())
            .number("nitrogen_ticks", "Nitrogen left in the canister (20 ticks = 1 second)", "ticks", 0, 72_000, ContainmentEquipmentBlockEntity::nitrogenTicks)
            .number("nitrogen_canister", "Nitrogen left in the canister", "%", 0, 100, be -> be.nitrogenTicks() / 720.0)
            .number("nitrogen_gas_mb", "Nitrogen gas", "mB", 0, ContainmentEquipmentBlockEntity.GAS_CAPACITY_MB, ContainmentEquipmentBlockEntity::gasMb)
            .toggle("active", "Start / stop", (be, v) -> DeviceCommands.equipmentActive(be, v >= 0.5));

    static SignalProvider of(ContainmentEquipmentBlockEntity be) { return be.isVent() ? VENT.bind(be) : NITROGEN.bind(be); }
}
