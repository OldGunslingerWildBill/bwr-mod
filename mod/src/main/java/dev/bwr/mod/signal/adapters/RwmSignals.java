package dev.bwr.mod.signal.adapters;

import dev.bwr.mod.rods.RodWorthMinimizerBlockEntity;
import dev.bwr.mod.signal.Kind;
import dev.bwr.mod.signal.Schema;

/**
 * The rod worth minimizer. {@code rod_block} is the lamp for a panel (lit for a few seconds after a refused withdrawal) and
 * {@code message} says why; {@code enforcing} says whether it would refuse one right now. The commands are the switch, the
 * keylock bypass and the low power setpoint, a player's or a program's explicit choice: nothing here moves a rod.
 */
final class RwmSignals {
    private RwmSignals() {}

    static final Schema<RodWorthMinimizerBlockEntity> RWM = new Schema<RodWorthMinimizerBlockEntity>()
            .bool("enabled", "Rod worth minimizer on", RodWorthMinimizerBlockEntity::isEnabled)
            .bool("bypassed", "Rod worth minimizer bypassed", RodWorthMinimizerBlockEntity::isBypassed)
            .bool("enforcing", "Enforcing the rod sequence", RodWorthMinimizerBlockEntity::isEnforcing)
            .bool("rod_block", "Rod block", RodWorthMinimizerBlockEntity::isRodBlock)
            .text("message", "Rod block reason", RodWorthMinimizerBlockEntity::message)
            .number("power", "Neutron power seen", "% rated", 0, 125, be -> be.power() * 100.0)
            .number("low_power_setpoint", "Low power setpoint", "% rated", 1, 30, be -> be.lowPowerSetpoint() * 100.0)
            .number("refusals", "Withdrawals refused", "count", 0, 1000, RodWorthMinimizerBlockEntity::refusalCount)
            .command("enabled", "Switch the rod worth minimizer", Kind.BOOLEAN, 0, 1, (be, v) -> {
                be.setEnabled(v >= 0.5);
                return true;
            })
            .command("bypass", "Keylock bypass", Kind.BOOLEAN, 0, 1, (be, v) -> {
                be.setBypassed(v >= 0.5);
                return true;
            })
            .command("low_power_setpoint", "Set low power setpoint", Kind.NUMBER, 1, 30,
                    (be, v) -> be.setLowPowerSetpoint(v / 100.0));
}
