package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.radiation.AreaRadiationMonitorBlockEntity;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Schema;
import dev.bwr.mod.water.PipeProcessMonitorBlockEntity;

/**
 * The area radiation monitor. Its dose rate and setpoints are in mSv/h (quantity DOSE_RATE, so a gauge that Measures
 * DOSE_RATE takes them and refuses a pressure); {@code high_radiation} and {@code radiation_alert} are booleans for an
 * annunciator or a lamp. The one command sets the alarm setpoint, a player's or a program's explicit choice.
 */
final class RadiationSignals {
    private RadiationSignals() {}

    static final Schema<AreaRadiationMonitorBlockEntity> MONITOR = new Schema<AreaRadiationMonitorBlockEntity>()
            .number("dose_rate", "Dose rate", "mSv/h", 0, 1000, AreaRadiationMonitorBlockEntity::doseRate)
            .bool("high_radiation", "High radiation", AreaRadiationMonitorBlockEntity::isHigh)
            .bool("radiation_alert", "Radiation alert", AreaRadiationMonitorBlockEntity::isAlert)
            .number("alarm_setpoint", "High radiation setpoint", "mSv/h", 0, 1000, AreaRadiationMonitorBlockEntity::highSetpoint)
            .number("alert_setpoint", "Radiation alert setpoint", "mSv/h", 0, 1000, AreaRadiationMonitorBlockEntity::alertSetpoint)
            .command("alarm_setpoint", "Set high radiation setpoint", Kind.NUMBER,
                    AreaRadiationMonitorBlockEntity.MIN_HIGH_MSV_PER_H, AreaRadiationMonitorBlockEntity.MAX_HIGH_MSV_PER_H,
                    AreaRadiationMonitorBlockEntity::setHighSetpoint);

    /**
     * The pipe process monitor: the radiation and temperature of the line it sits in as analog signals for meters and recorders, and
     * its two flags as booleans for lamps and annunciator windows. The setpoints are commands from a player or a program; the flags
     * act on nothing.
     */
    static final Schema<PipeProcessMonitorBlockEntity> PIPE_MONITOR = new Schema<PipeProcessMonitorBlockEntity>()
            .number("radiation", "Radiation at the pipe", "mSv/h", 0, 1000, PipeProcessMonitorBlockEntity::radiation)
            .number("line_radiation", "Radiation from the water in the line", "mSv/h", 0, 1000, PipeProcessMonitorBlockEntity::lineRadiation)
            .number("temperature", "Water temperature", "degC", 0, 350, PipeProcessMonitorBlockEntity::temperatureC)
            .number("flow", "Water flow", "kg/s", 0, 1000, PipeProcessMonitorBlockEntity::flowKgPerS)
            .bool("high_radiation", "High radiation in the line water", PipeProcessMonitorBlockEntity::isHighRadiation)
            .bool("high_temperature", "High temperature", PipeProcessMonitorBlockEntity::isHighTemperature)
            .bool("flowing", "Water flowing", PipeProcessMonitorBlockEntity::flowing)
            .number("radiation_setpoint", "High radiation setpoint (line water)", "mSv/h", 0, 1000, PipeProcessMonitorBlockEntity::highRadiationSetpoint)
            .number("temperature_setpoint", "High temperature setpoint", "degC", 0, 350, PipeProcessMonitorBlockEntity::highTemperatureSetpointC)
            .command("radiation_setpoint", "Set high radiation setpoint", Kind.NUMBER,
                    PipeProcessMonitorBlockEntity.MIN_HIGH_RADIATION, PipeProcessMonitorBlockEntity.MAX_HIGH_RADIATION,
                    PipeProcessMonitorBlockEntity::setHighRadiationSetpoint)
            .command("temperature_setpoint", "Set high temperature setpoint", Kind.NUMBER,
                    PipeProcessMonitorBlockEntity.MIN_HIGH_TEMPERATURE_C, PipeProcessMonitorBlockEntity.MAX_HIGH_TEMPERATURE_C,
                    PipeProcessMonitorBlockEntity::setHighTemperatureSetpointC);
}
