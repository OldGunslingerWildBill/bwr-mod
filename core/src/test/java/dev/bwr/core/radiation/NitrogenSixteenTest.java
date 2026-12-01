package dev.bwr.core.radiation;

import dev.bwr.core.Check;
import dev.bwr.core.ReactorCore;
import dev.bwr.core.harness.TransientHarness;

/** N-16 and O-19 in the steam: what is in the line at power, how it decays in transit, and how fast it goes after a trip. */
public final class NitrogenSixteenTest {

    private NitrogenSixteenTest() {
    }

    private static void run(NitrogenSixteen n, double power, double flow, double seconds) {
        for (int i = 0; i < Math.round(seconds / 0.05); i++) {
            n.record(power, flow, 1050.0, 0.05);
        }
    }

    public static void test01_atRatedPowerTheSteamCarriesWhatTheTransitLeaves() {
        NitrogenSixteen n = new NitrogenSixteen();
        run(n, 1.0, 1.0, 120.0);
        double nozzle = n.strengthAtLineMetres(0.0);
        double far = n.strengthAtLineMetres(150.0);
        double expectedAge = (NitrogenSixteen.VESSEL_PATH_M) / NitrogenSixteen.LINE_SPEED_RATED_M_PER_S;
        double expectedNozzle = Math.exp(-NitrogenSixteen.N16_DECAY_PER_S * expectedAge)
                + NitrogenSixteen.O19_RELATIVE_WEIGHT * Math.exp(-NitrogenSixteen.O19_DECAY_PER_S * expectedAge);
        Check.relative(expectedNozzle, nozzle, 0.02, "strength at the nozzle is the decay over the vessel transit");
        Check.lessThan(nozzle, far, "further down the line the steam is older and weaker");
        Check.inRange(0.3, 0.8, nozzle, "N-16 at the nozzle, fraction of its zero-age strength");
        Check.note("rated: nozzle %.3f, 150 m down the line %.3f of zero-age strength (age %.1f s and %.1f s)", nozzle, far,
                n.ageAtPathMetres(NitrogenSixteen.VESSEL_PATH_M), n.ageAtPathMetres(NitrogenSixteen.VESSEL_PATH_M + 150));
    }

    public static void test02_strengthFollowsPowerAndNeedsFlowToMove() {
        NitrogenSixteen half = new NitrogenSixteen();
        run(half, 0.5, 0.5, 120.0);
        NitrogenSixteen full = new NitrogenSixteen();
        run(full, 1.0, 1.0, 120.0);
        // Power over steam flow is the concentration: half power with half the steam is the same steam, but slower, so older.
        Check.lessThan(full.strengthAtLineMetres(20), half.strengthAtLineMetres(20), "half the flow, twice the age: weaker");
        // Steam standing still in a line decays in place with the N-16 half-life.
        NitrogenSixteen stagnant = new NitrogenSixteen();
        run(stagnant, 1.0, 1.0, 120.0);
        double x = NitrogenSixteen.VESSEL_PATH_M + 60.0;
        double before = stagnant.strengthAtPathMetres(x);
        run(stagnant, 1.0, 0.0, NitrogenSixteen.N16_HALF_LIFE_S);
        double after = stagnant.strengthAtPathMetres(x);
        Check.inRange(0.45, 0.62, after / before, "a half-life with the steam standing still halves the N-16 in it");
        Check.note("stagnant line: %.4f -> %.4f after one N-16 half-life (ratio %.3f)", before, after, after / before);
    }

    public static void test03_aMinuteAfterATripTheSteamIsClean() {
        ReactorCore core = TransientHarness.ratedCore();
        core.setBurnupEnabled(false);
        TransientHarness.PlantOperator operator = new TransientHarness.PlantOperator(core);
        operator.setPressureRegulatorEnabled(true);
        operator.setLevelControlEnabled(true);
        operator.setRodControlEnabled(false);
        TransientHarness.runSeconds(core, operator, 30.0, null);
        NitrogenSixteen n = core.getNitrogen16();
        double atPower = n.strengthAtLineMetres(30.0);
        double turbineAtPower = n.strengthAtLineMetres(120.0);
        Check.greaterThan(0.2, atPower, "the main steam line carries N-16 at power");
        core.scram();
        double[] at = new double[4];
        double[] marks = {5.0, 15.0, 30.0, 60.0};
        double elapsed = 0.0;
        for (int i = 0; i < marks.length; i++) {
            TransientHarness.runSeconds(core, operator, marks[i] - elapsed, null);
            elapsed = marks[i];
            at[i] = n.strengthAtLineMetres(30.0) / atPower;
        }
        Check.lessThan(0.8, at[0], "five seconds after the trip the steam in the line has decayed in place");
        Check.lessThan(0.45, at[1], "fifteen seconds after the trip: under half");
        Check.lessThan(0.08, at[2], "thirty seconds after the trip: under 8 %");
        Check.lessThan(0.01, at[3], "sixty seconds after the trip: under 1 %");
        double turbineAfter = n.strengthAtLineMetres(120.0) / turbineAtPower;
        Check.lessThan(0.02, turbineAfter, "the turbine end is as clean");
        Check.note("after a scram, line strength / at-power: 5 s %.4f, 15 s %.4f, 30 s %.5f, 60 s %.6f; turbine end at 60 s %.6f",
                at[0], at[1], at[2], at[3], turbineAfter);
    }

    public static void test04_decayHeatMakesNoNitrogen() {
        NitrogenSixteen n = new NitrogenSixteen();
        run(n, 0.0, 0.1, 120.0);
        Check.exactly(0.0, n.strengthAtLineMetres(10.0), "a shut down core with steam flowing makes no N-16");
    }
}
