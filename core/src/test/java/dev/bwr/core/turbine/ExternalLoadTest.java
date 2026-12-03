package dev.bwr.core.turbine;

import dev.bwr.core.Check;
import dev.bwr.core.grid.Synchronizer;

/** The 60 Hz turbine and an islanded generator (the GridSource API): frequency from the shaft, the shaft's response to a reported load. */
public final class ExternalLoadTest {
    private ExternalLoadTest() {}

    private static final double DT = .05;

    public static void test01_theTurbineIsA60HzMachine() {
        Check.exactly(1800.0, ShaftDynamics.RATED_RPM, "four poles at 60 Hz: 120 x 60 / 4");
        Check.exactly(1980.0, ShaftDynamics.OVERSPEED_RPM, "the overspeed limit is 110 % of rated");
        Check.exactly(60.0, ShaftDynamics.frequencyHz(ShaftDynamics.RATED_RPM), "60 Hz at rated speed");
        Check.exactly(0.0, ShaftDynamics.frequencyHz(0), "no speed, no frequency");
        Check.isTrue(Math.abs(ShaftDynamics.frequencyHz(1710) - 57) < 1e-12, "57 Hz at 1,710 rpm");
        Check.isTrue(Math.abs(ShaftDynamics.rpmForHz(ShaftDynamics.frequencyHz(1234.5)) - 1234.5) < 1e-9, "the two directions agree");
        Check.exactly(0.0, Synchronizer.slip(ShaftDynamics.RATED_RPM), "no slip at rated speed");
        Check.isTrue(Math.abs(Synchronizer.slip(ShaftDynamics.RATED_RPM + TurbineBlades.SYNC_HOLD_RPM) - 1) < 1e-12, "the hold window is 1 Hz either side");
        Check.isTrue(Math.abs(ShaftDynamics.energyKJ(ShaftDynamics.REFERENCE_INERTIA, ShaftDynamics.RATED_RPM) - ShaftDynamics.RATED_ENERGY_KJ) < 1e-6 * ShaftDynamics.RATED_ENERGY_KJ,
                "the stored energy at rated speed is still five seconds of the base power");
    }

    /** One second of steam at a power, in kJ per step. */
    private static double steamKJ(double watts) { return watts * DT / 1000; }

    private static double run(double inertia, double rpm, double steamW, double loadW, int steps) {
        for (int i = 0; i < steps; i++) {
            double request = ExternalLoad.workRequestKJ(loadW, rpm, DT);
            rpm = ShaftDynamics.step(inertia, rpm, steamKJ(steamW), request, DT).rpm();
        }
        return rpm;
    }

    public static void test02_aLoadAboveTheSteamSlowsTheShaftAndTheFrequencyFalls() {
        double inertia = ShaftDynamics.REFERENCE_INERTIA;
        double rpm = run(inertia, ShaftDynamics.RATED_RPM, 800e6, 1100e6, 20 * 20);
        Check.isTrue(rpm < ShaftDynamics.RATED_RPM - 100, "a 300 MW overload drags the shaft down: %.0f rpm after 20 s", rpm);
        Check.isTrue(ShaftDynamics.frequencyHz(rpm) < 57.5, "and the frequency under 57.5 Hz: %.2f Hz", ShaftDynamics.frequencyHz(rpm));
        double more = run(inertia, ShaftDynamics.RATED_RPM, 800e6, 1400e6, 20 * 20);
        Check.isTrue(more < rpm, "more load, a faster fall: %.0f rpm against %.0f", more, rpm);
        double lessSteam = run(inertia, ShaftDynamics.RATED_RPM, 400e6, 1100e6, 20 * 20);
        Check.isTrue(lessSteam < rpm, "less steam under the same load, a faster fall: %.0f rpm against %.0f", lessSteam, rpm);
        Check.note("800 MW of steam, 1,100 MW load: %.0f rpm (%.2f Hz) after 20 s; 1,400 MW load: %.0f rpm; 400 MW of steam: %.0f rpm", rpm, ShaftDynamics.frequencyHz(rpm), more, lessSteam);
    }

    public static void test03_aLoadBelowTheSteamSpeedsTheShaftUpAndNothingHoldsIt() {
        double inertia = ShaftDynamics.REFERENCE_INERTIA;
        double rpm = run(inertia, ShaftDynamics.RATED_RPM, 1000e6, 600e6, 20 * 20);
        Check.isTrue(rpm > ShaftDynamics.RATED_RPM + 100, "400 MW of surplus steam speeds the islanded shaft up: %.0f rpm", rpm);
        double reject = run(inertia, ShaftDynamics.RATED_RPM, 1000e6, 0, 20 * 10);
        Check.isTrue(reject > ShaftDynamics.OVERSPEED_RPM, "no load at all (a consumer reporting 0 W) overspeeds it with steam still admitted: %.0f rpm", reject);
        Check.isTrue(ShaftDynamics.damage(0, reject, 1) > 0, "into the existing overspeed damage law");
    }

    public static void test04_aLoadThatTheSteamBalancesHoldsTheSpeed() {
        double inertia = ShaftDynamics.REFERENCE_INERTIA;
        // steam = load / efficiency + the windage and friction loss at rated speed
        double load = 900e6;
        double loss = ShaftDynamics.energyKJ(inertia, ShaftDynamics.RATED_RPM) / ShaftDynamics.H_SECONDS * .005 * 1000 / 1; // W: kJ/s * 1000
        double steam = load / PowerTurbine.GENERATOR_EFFICIENCY + loss;
        double rpm = run(inertia, ShaftDynamics.RATED_RPM, steam, load, 20 * 60);
        Check.isTrue(Math.abs(rpm - ShaftDynamics.RATED_RPM) < 0.5, "steam equal to the load and the losses is steady: %.3f rpm", rpm);
    }

    public static void test05_theShaftGivesUpItsStoredEnergyWhenTheSteamIsGone() {
        double inertia = ShaftDynamics.REFERENCE_INERTIA;
        double rpm = run(inertia, ShaftDynamics.RATED_RPM, 0, 600e6, 20 * 5);
        Check.isTrue(rpm < ShaftDynamics.RATED_RPM && rpm > 0.5 * ShaftDynamics.RATED_RPM, "5 s of a 600 MW load on a coasting shaft: %.0f rpm", rpm);
        double stored = ShaftDynamics.energyKJ(inertia, ShaftDynamics.RATED_RPM) - ShaftDynamics.energyKJ(inertia, rpm);
        Check.isTrue(stored > 0.9 * 600e3 * 5 / PowerTurbine.GENERATOR_EFFICIENCY, "the work came out of the rotor: %.0f MJ", stored / 1000);
    }

    public static void test06_availablePower() {
        Check.exactly(0.0, ExternalLoad.availableW(false, ShaftDynamics.RATED_RPM, 1e9, 1e6, DT), "nothing when the unit is not on line");
        double atRated = ExternalLoad.availableW(true, ShaftDynamics.RATED_RPM, 1.6e9, 7.5e6, DT);
        Check.exactly(PowerTurbine.GENERATOR_RATING_W, atRated, "at rated speed with plenty of steam: the rating");
        double steamLimited = ExternalLoad.availableW(true, ShaftDynamics.RATED_RPM, 0, 0, DT);
        Check.exactly(0.0, steamLimited, "no steam and no stored energy: nothing");
        double coasting = ExternalLoad.availableW(true, ShaftDynamics.RATED_RPM, 0, 7.5e6, DT);
        Check.isTrue(coasting > 0.9 * PowerTurbine.GENERATOR_RATING_W, "a spinning shaft with no steam can still give up its stored energy: %.0f MW", coasting / 1e6);
        double slow = ExternalLoad.availableW(true, 0.5 * ShaftDynamics.RATED_RPM, 1.6e9, 7.5e6, DT);
        Check.isTrue(Math.abs(slow - 0.25 * PowerTurbine.GENERATOR_RATING_W) < 1, "a slow generator converts less: %.0f MW at half speed", slow / 1e6);
        Check.exactly(0.0, ExternalLoad.workRequestKJ(-5, ShaftDynamics.RATED_RPM, DT), "a negative report is no load");
        Check.exactly(0.0, ExternalLoad.workRequestKJ(Double.NaN, ShaftDynamics.RATED_RPM, DT), "nor is a non-finite one");
        double capped = ExternalLoad.workRequestKJ(1e12, ShaftDynamics.RATED_RPM, DT);
        Check.isTrue(Math.abs(capped - ExternalLoad.workRequestKJ(PowerTurbine.GENERATOR_RATING_W, ShaftDynamics.RATED_RPM, DT)) < 1e-9, "a report above the rating loads the shaft by the rating");
    }
}
