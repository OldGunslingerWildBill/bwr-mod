package dev.bwr.core;

import dev.bwr.core.boundary.BoundaryStress;
import dev.bwr.core.harness.TransientHarness;
import dev.bwr.core.thermal.FuelThermal;
import dev.bwr.core.thermal.PressureVessel;

/** Regression tests for the alpha.61 review fixes that live in the core (alpha.62). */
public final class A62FixesTest {

    private A62FixesTest() {
    }

    /** The published Baker-Just parabolic constant is 33.3e6 (mg/cm2)^2/s with 45500 cal/mol; 1 (mg/cm2)^2 is 1e-4 (kg/m2)^2. */
    public static void test01_bakerJustConstantIsThePublishedOne() {
        Check.relative(3330.0, FuelThermal.BAKER_JUST_COEFFICIENT, 1e-9, "Baker-Just coefficient, (kg/m2)^2/s");
        Check.relative(45500.0 / 1.987, FuelThermal.BAKER_JUST_ACTIVATION_K, 1e-4, "activation temperature, K");
        // the parabolic rate at 1200 C: 33.3e6 * exp(-45500 / (1.987 * 1473.15)) mg^2/cm^4/s = about 5.9, i.e. 5.9e-4 (kg/m2)^2/s
        double kelvin = 1473.15;
        double expected = 33.3e6 * 1e-4 * Math.exp(-45500.0 / (1.987 * kelvin));
        FuelThermal fuel = new FuelThermal(new CoreConfig());
        double rate = fuel.kineticReactionRateKgPerS(kelvin - 273.15);
        double protective = Math.max(FuelThermal.MINIMUM_PROTECTIVE_AREAL_MASS_KG_PER_M2, fuel.getProtectiveArealMassKgPerM2());
        double parabolic = rate / fuel.getCladSurfaceAreaM2() * 2.0 * protective;
        Check.relative(expected, parabolic, 0.01, "parabolic rate at 1200 C against the published correlation");
    }

    /** Boron leaves with water that leaves the vessel; with no turnover it stays. */
    public static void test02_boronIsDilutedByTheLiquidThatLeavesTheVessel() {
        ReactorCore still = TransientHarness.ratedCore();
        ReactorCore draining = TransientHarness.ratedCore();
        still.setBoronPpm(500.0);
        draining.setBoronPpm(500.0);
        draining.setLiquidLeakKgPerS(2000.0);
        TransientHarness.PlantOperator keepLevel = new TransientHarness.PlantOperator(draining);
        keepLevel.setLevelControlEnabled(true);
        for (int i = 0; i < 1200; i++) {
            keepLevel.tick();
            still.step(still.getConfig().tickSeconds);
            draining.step(draining.getConfig().tickSeconds);
        }
        Check.relative(500.0, still.getBoronPpm(), 1e-9, "boron with nothing leaving, ppm");
        Check.lessThan(450.0, draining.getBoronPpm(), "boron after a minute of 2000 kg/s turnover, ppm");
    }

    /** The limit is a change over an hour, not one tick's rate extrapolated. */
    public static void test03_cooldownStressUsesTheHourNotTheTick() {
        BoundaryStress stress = new BoundaryStress();
        // 5 C in 10 s (a routine pressure dip), one tick at a time
        for (int i = 0; i < 200; i++) {
            stress.recordCoolantDrop(5.0 / 200.0, 0.05);
        }
        Check.exactly(0.0, stress.getCooldownThermalStress(), "stress from a 5 C dip over 10 s");
        // 100 C over half an hour is over the 55.6 C/h limit once the hour's drop passes it
        BoundaryStress slow = new BoundaryStress();
        for (int i = 0; i < 1800; i++) {
            slow.recordCoolantDrop(100.0 / 1800.0, 1.0);
        }
        Check.greaterThan(0.0, slow.getCooldownThermalStress(), "stress from a 100 C drop in half an hour");
        Check.lessThan(0.1, slow.getCooldownThermalStress(), "and it stays a small fraction of the head's life");
        // reset forgets it all
        slow.reset();
        Check.exactly(0.0, slow.getCooldownThermalStress(), "cooldown stress after reset");
        Check.exactly(0.0, slow.getSecondsAboveCooldownLimit(), "seconds above the limit after reset");
        Check.exactly(0.0, slow.getLastCooldownRateCPerHour(), "last cooldown rate after reset");
    }

    /** Steam from core spray that boiled on the fuel is steam in the dome. */
    public static void test04_steamSourceRaisesVesselPressureAndConservesMass() {
        PressureVessel a = new PressureVessel(new CoreConfig());
        PressureVessel b = new PressureVessel(new CoreConfig());
        b.setSteamSourceKgPerS(100.0);
        double p0 = a.getPressurePsig();
        for (int i = 0; i < 200; i++) {
            a.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
            b.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        }
        Check.isTrue(b.getPressurePsig() > a.getPressurePsig() + 0.5, "a steam source raises the pressure: %.3f against %.3f psig", b.getPressurePsig(), a.getPressurePsig());
        double gained = (b.getLiquidMassKg() + b.getSteamMassKg()) - (a.getLiquidMassKg() + a.getSteamMassKg());
        Check.relative(100.0 * 10.0, gained, 0.05, "water the vessel holds more of after 10 s of a 100 kg/s steam source, kg");
        Check.isTrue(p0 > 0.0, "sanity");
    }

    /** Core spray onto a hot, uncovered core ends up as steam in the vessel, not nowhere. */
    public static void test05_evaporatedCoreSprayReachesTheVessel() {
        ReactorCore off = hotDryCore();
        ReactorCore on = hotDryCore();
        on.setCoreSprayFlowKgPerS(300.0);
        double dt = on.getConfig().tickSeconds;
        for (int i = 0; i < 200; i++) {
            off.step(dt);
            on.step(dt);
        }
        Check.isTrue(on.getPressurePsig() > off.getPressurePsig() + 2.0,
                "the steam the spray made is in the vessel: %.2f against %.2f psig", on.getPressurePsig(), off.getPressurePsig());
    }

    /** Fuel that is out of the water does not boil it with its full power. */
    public static void test06_uncoveredFuelDoesNotBoilTheVesselWithItsFullHeat() {
        ReactorCore core = hotDryCore();
        double dt = core.getConfig().tickSeconds;
        for (int i = 0; i < 200; i++) {
            core.step(dt);
        }
        double decayMW = core.getDecayHeatFraction() * core.getConfig().ratedThermalMW;
        Check.greaterThan(5.0, decayMW, "decay heat still being made, MW");
        double steamMW = core.getSteamGenerationKgPerS() * 1500.0 / 1000.0; // about 1.5 MJ/kg at these pressures
        Check.lessThan(0.5 * decayMW, steamMW, "heat boiling water with the fuel uncovered, MW, against the decay heat");
    }

    /** A scrammed, drained core whose clad has heated up. */
    private static ReactorCore hotDryCore() {
        ReactorCore core = TransientHarness.ratedCore();
        core.scram();
        core.setTurbineSteamFlowKgPerS(0.0);
        core.setBypassSteamFlowKgPerS(0.0);
        core.setFeedwaterFlowKgPerS(0.0);
        core.setLiquidLeakKgPerS(9000.0);
        double dt = core.getConfig().tickSeconds;
        int guard = 0;
        while (core.getUncoveredFuelFraction() < 0.999 && guard++ < 60 * 20 * 20) {
            core.step(dt);
        }
        core.setLiquidLeakKgPerS(0.0);
        while (core.getCladTemperatureC() < 900.0 && guard++ < 60 * 20 * 60) {
            core.step(dt);
        }
        return core;
    }

    /** A buffer that first filled at low pressure follows the steam that replaces it. */
    public static void test07_steamInventoryPressureIsTheMassWeightedMeanNotARunningMinimum() {
        var buffer = new dev.bwr.core.turbine.SteamInventory(400);
        buffer.offer(new dev.bwr.core.turbine.SteamInventory.Packet(10, 2490, 20));
        Check.relative(20.0, buffer.pressure(), 1e-9, "pressure of the first packet, psia");
        buffer.offer(new dev.bwr.core.turbine.SteamInventory.Packet(190, 2490, 145));
        Check.relative((10 * 20.0 + 190 * 145.0) / 200.0, buffer.pressure(), 1e-9, "pressure after mixing, psia");
        buffer.take(150);
        buffer.offer(new dev.bwr.core.turbine.SteamInventory.Packet(150, 2490, 145));
        Check.greaterThan(140.0, buffer.pressure(), "pressure once the steam has turned over, psia");
    }

    /** A change of prompt lifetime at steady state (a mixed core's weights moving) is not a power step. */
    public static void test08_changingThePromptLifetimeAtSteadyStateDoesNotStepThePower() {
        var kinetics = new dev.bwr.core.kinetics.PointKinetics(new CoreConfig(), dev.bwr.core.kinetics.DelayedNeutronData.U235);
        kinetics.setSourceStrengthPerSecond(0.0);
        kinetics.initialiseToEquilibrium(1.0);
        double n = 1.0;
        for (int i = 0; i < 100; i++) {
            n = kinetics.step(0.0, 0.05);
        }
        Check.relative(1.0, n, 1e-3, "power at equilibrium before the change");
        kinetics.setPromptLifetimeSeconds(kinetics.getPromptLifetimeSeconds() * 2.0);
        for (int i = 0; i < 100; i++) {
            n = kinetics.step(0.0, 0.05);
        }
        Check.relative(1.0, n, 1e-3, "power after doubling the prompt lifetime at equilibrium");
    }

    /** A breached vessel's cold metal takes its heat from the coolant: the pressure falls compared with metal already at coolant temperature. */
    public static void test09_ruptureStepChargesTheCoolantForWarmingTheMetal() {
        PressureVessel cold = new PressureVessel(new CoreConfig());
        PressureVessel warm = new PressureVessel(new CoreConfig());
        cold.restoreMetalTemperatureC(20.0);
        warm.restoreMetalTemperatureC(warm.getSaturationTemperatureC());
        double volume = cold.getOccupiedVolumeM3();
        cold.setBoundaryOpenings(java.util.List.of(), volume);
        warm.setBoundaryOpenings(java.util.List.of(), volume);
        for (int i = 0; i < 100; i++) {
            cold.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
            warm.step(0.0, 0.0, 0.0, 0.0, 0.0, 0.05);
        }
        Check.greaterThan(20.0, cold.getMetalTemperatureC(), "the cold metal warmed, degC");
        Check.greaterThan(0.2, warm.getPressurePsig() - cold.getPressurePsig(),
                "pressure kept with metal at coolant temperature, less pressure with cold metal taking its heat, psi");
    }
}
