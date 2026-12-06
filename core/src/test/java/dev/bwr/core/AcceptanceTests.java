package dev.bwr.core;

import dev.bwr.core.pool.SuppressionPoolTest;

import dev.bwr.core.accident.DamageBookkeepingTest;
import dev.bwr.core.accident.QuenchSpikeRefloodTest;
import dev.bwr.core.accident.SevereAccidentEscalationTest;
import dev.bwr.core.boundary.BoundaryStressTest;
import dev.bwr.core.feedwater.FeedwaterHeaterStringTest;
import dev.bwr.core.feedwater.HeaterDrainCascadeTest;
import dev.bwr.core.feedwater.FeedwaterPumpTest;
import dev.bwr.core.fuel.DepletedUraniumTest;
import dev.bwr.core.fuel.EnrichmentMassBalanceTest;
import dev.bwr.core.fuel.MoxMassBalanceTest;
import dev.bwr.core.fuel.ThoriumMassBalanceTest;
import dev.bwr.core.fuel.SpentFuelTest;
import dev.bwr.core.fuel.FuelTypeSpecTest;
import dev.bwr.core.fuel.HeatPerFissionTest;
import dev.bwr.core.fuel.MixedCoreTest;
import dev.bwr.core.harness.TransientHarnessTest;
import dev.bwr.core.instrument.AveragePowerRangePeriodTest;
import dev.bwr.core.instrument.SourceRangeMonitorTest;
import dev.bwr.core.kinetics.PointKineticsTest;
import dev.bwr.core.nodal.NodalFluxSolverTest;
import dev.bwr.core.thermal.SaturationTest;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.jar.JarFile;

/**
 * Runs the whole acceptance suite and exits non-zero if anything fails.
 *
 * <pre>
 *   java dev.bwr.core.AcceptanceTests             # everything
 *   java dev.bwr.core.AcceptanceTests kinetics    # classes whose name contains "kinetics"
 *   java dev.bwr.core.AcceptanceTests --jobs 4    # everything, in 4 parallel child JVMs (the Gradle default)
 * </pre>
 *
 * <p>Every {@code public static void test*()} method on the listed classes is a
 * test. There is no framework: a test passes if it returns and fails if it
 * throws. Measured values recorded with {@link Check#note} are printed under
 * each test, because a physics test that reports only pass or fail hides
 * whether it passed for the right reason.
 *
 * <h2>What these tests are for</h2>
 * Each has an exact analytic answer, and each catches a specific way the model
 * could be silently wrong:
 * <ol>
 *   <li>Zero reactivity with equilibrium precursors holds power flat — catches
 *       sign errors and bad initialisation on the first step.</li>
 *   <li>A small insertion gives the prompt jump {@code beta/(beta-rho)} and then
 *       the inhour equation's dominant root.</li>
 *   <li>Exactly prompt critical ramps and stays finite.</li>
 *   <li>Super prompt critical engages the denominator guard, subdivides, and
 *       stays finite and positive.</li>
 *   <li>Scram from rated drops promptly, decays on the precursor tail, and never
 *       reaches zero.</li>
 *   <li>Subcritical with a source settles at {@code Lambda*S/|rho|} and the SRM
 *       reads a finite count rate.</li>
 *   <li>The SRM rolls over rather than pegging.</li>
 *   <li>The saturation correlation matches the steam tables.</li>
 *   <li>Persistence round-trips every field exactly.</li>
 * </ol>
 */
public final class AcceptanceTests {

    private AcceptanceTests() {
    }

    /** Every test class, in the order the runner executes them. */
    public static final Class<?>[] TEST_CLASSES = {
            FuelVarietyTest.class,
            CompactCoreLayoutTest.class,
            PowerTurbineTest.class,
            ShaftDynamicsTest.class,
            RumbleLawTest.class,
            GridArithmeticTest.class,
            SurfaceCondenserTest.class,
            A63FuelOffGasTest.class,
            A64CaskThermalTest.class,
            A65RadwasteTest.class,
            WaterSegmentTest.class,
            BoronSolutionTest.class,
            A62FixesTest.class,
            CoolingWaterUnitTest.class,
            RhrHeatExchangerTest.class,
            ReactorWaterCleanupTest.class,
            NanofilterTest.class,
            ShutdownCoolingTest.class,
            RecirculationSizingTest.class,
            ContinuousRodMotionTest.class,
            PumpSpeedControlTest.class,
            PointKineticsTest.class,
            SaturationTest.class,
            SourceRangeMonitorTest.class,
            AveragePowerRangePeriodTest.class,
            SubcriticalSourceTest.class,
            ColdStartTest.class,
            ReactorCoreScramTest.class,
            ReactorCoreTickTest.class,
            ReactorStateRoundTripTest.class,
            DeferredNodalRefreshTest.class,
            CriticalDefectRegressionTest.class,
            TransientHarnessTest.class,
            dev.bwr.core.harness.ThermalTargetOperatorTest.class,
            dev.bwr.core.instrument.LprmSpatialTest.class, dev.bwr.core.instrument.LprmStartupTest.class,
            dev.bwr.core.instrument.AprmCalibrationTest.class,
            dev.bwr.core.instrument.StartupDetectorLocationsTest.class,
            dev.bwr.core.kinetics.RodLatchDriftTest.class,
            dev.bwr.core.kinetics.RodSequenceTest.class,
            SuppressionPoolTest.class,
            dev.bwr.core.pool.SpentFuelPoolTest.class,
            dev.bwr.core.thermal.AssemblyDecayHeatTest.class,
            dev.bwr.core.thermal.PressureVesselWellTest.class,
            dev.bwr.core.thermal.PressureVesselClosureTopTest.class,
            dev.bwr.core.thermal.PressureVesselLevelRangesTest.class,
            dev.bwr.core.refuelling.BridgeMotionTest.class,
            dev.bwr.core.refuelling.CraneMotionTest.class,
            dev.bwr.core.refuelling.PlugLiftTest.class,
            dev.bwr.core.turbine.TurbineAuxTest.class,
            dev.bwr.core.turbine.TurbineBladesTest.class,
            dev.bwr.core.turbine.TurbineWreckTest.class,
            dev.bwr.core.turbine.ExternalLoadTest.class,
            BoundaryStressTest.class,
            dev.bwr.core.boundary.PortLocaTest.class,
            SevereAccidentEscalationTest.class,
            QuenchSpikeRefloodTest.class,
            DamageBookkeepingTest.class,
            GameplayTuningTest.class,
            dev.bwr.core.accident.CoreMeltProgressionTest.class,
            dev.bwr.core.accident.CoriumInventoryTest.class,
            dev.bwr.core.accident.ContainmentHydrogenTest.class,
            dev.bwr.core.accident.ContainmentRecombinerTest.class,
            dev.bwr.core.accident.ContainmentSteamTest.class,
            dev.bwr.core.accident.RhrContainmentScenarioTest.class,
            dev.bwr.core.accident.ContainmentStructurePhysicsTest.class,
            dev.bwr.core.accident.BlastPhysicsTest.class,
            dev.bwr.core.accident.HeadMissileTest.class,
            dev.bwr.core.accident.SevereAccidentIntegrationTest.class,
            NaturalCirculationTest.class,
            VesselHeightTest.class,
            NodalFluxSolverTest.class,
            FuelTypeSpecTest.class,
            EnrichmentMassBalanceTest.class,
            DepletedUraniumTest.class,
            SpentFuelTest.class,
            MoxMassBalanceTest.class,
            ThoriumMassBalanceTest.class,
            dev.bwr.core.fuel.BreedingTargetsTest.class,
            MixedCoreTest.class,
            HeatPerFissionTest.class,
            FeedwaterPumpTest.class,
            FeedwaterHeaterStringTest.class,
            HeaterDrainCascadeTest.class,
            dev.bwr.core.feedwater.RftLubeTest.class,
            dev.bwr.core.eccs.PipedTurbineTest.class,
            dev.bwr.core.radiation.DoseModelTest.class,
            dev.bwr.core.radiation.ShieldingTest.class,
            dev.bwr.core.radiation.NitrogenSixteenTest.class,
            dev.bwr.core.poison.NodalPoisonsTest.class,
            dev.bwr.core.isotope.RadioisotopePowerTest.class,
            dev.bwr.core.isotope.IsotopeExtractionTest.class,
            dev.bwr.core.isotope.LargeRtgStoreTest.class,
            dev.bwr.core.refuelling.FuelElevatorMotionTest.class,
            dev.bwr.core.display.DisplayUnitsTest.class,
    };

    public static final Class<?>[] LONG_TEST_CLASSES = {LoadFollowingLongTest.class};

    public static void main(String[] args) throws Exception {
        List<String> argList = Arrays.asList(args);
        int unitArg = argList.indexOf("--unit");
        if (unitArg >= 0) {
            // Worker mode, started by --jobs: run one test method (Class#method) or all methods of one class, in this JVM.
            System.exit(runUnitInThisJvm(args[unitArg + 1]));
        }
        // Run before filtering too: a targeted run must not hide an unregistered class.
        verifyRegistration();
        if (argList.contains("--verify-registration")) {
            System.out.printf("Test registration verified: %d classes, %d methods%n",
                    TEST_CLASSES.length, Arrays.stream(TEST_CLASSES).mapToInt(c -> testMethods(c).size()).sum());
            return;
        }
        long startedAtNanos = System.nanoTime();
        List<String> failures = new ArrayList<>();
        int passed = 0;
        int run = 0;

        boolean longRun = argList.contains("--long");
        int jobs = 1;
        List<String> filters = new ArrayList<>();
        for (int i = 0; i < args.length; i++) {
            if (args[i].equals("--jobs")) { jobs = Math.max(1, Integer.parseInt(args[++i])); continue; }
            if (args[i].startsWith("--")) continue;
            filters.add(args[i]);
        }
        String[] filterArray = filters.toArray(new String[0]);
        List<Class<?>> selected = new ArrayList<>();
        for (Class<?> testClass : longRun ? LONG_TEST_CLASSES : TEST_CLASSES) {
            if (!longRun && !filters.isEmpty() && !matchesAny(testClass, filterArray)) continue;
            selected.add(testClass);
        }

        Map<String, Result> parallelResults = jobs > 1 ? runInChildJvms(selected, jobs) : null;
        for (Class<?> testClass : selected) {
            System.out.println();
            System.out.println("== " + testClass.getName());

            for (Method method : testMethods(testClass)) {
                run++;
                String name = testClass.getSimpleName() + "." + method.getName();
                Result result = parallelResults != null
                        ? parallelResults.get(testClass.getName() + "#" + method.getName())
                        : runOne(method);
                System.out.print(result.transcript);
                if (result.passed) {
                    passed++;
                } else {
                    failures.add(name + ": " + result.failure);
                }
            }
        }

        double seconds = (System.nanoTime() - startedAtNanos) / 1.0e9;
        System.out.println();
        System.out.println("============================================================");
        System.out.printf(Locale.ROOT, "%d tests, %d passed, %d failed, %.1f s%n",
                run, passed, failures.size(), seconds);
        if (!failures.isEmpty()) {
            System.out.println("------------------------------------------------------------");
            for (String failure : failures) {
                System.out.println("FAILED  " + failure);
            }
        }
        System.out.println("============================================================");
        System.exit(failures.isEmpty() ? 0 : 1);
    }

    /** What one test method printed (exactly the lines the serial run prints) and whether it passed. */
    private static final class Result {
        boolean passed;
        String failure = "";
        String transcript = "";
    }

    private static Result runOne(Method method) {
        Check.clearNotes();
        long t0 = System.nanoTime();
        Throwable thrown = null;
        try {
            method.invoke(null);
        } catch (InvocationTargetException e) {
            thrown = e.getCause() == null ? e : e.getCause();
        } catch (Throwable t) {
            thrown = t;
        }
        double millis = (System.nanoTime() - t0) / 1.0e6;
        StringBuilder out = new StringBuilder();
        Result result = new Result();
        String nl = System.lineSeparator();
        if (thrown == null) {
            result.passed = true;
            out.append(String.format(Locale.ROOT, "  PASS  %-52s %8.1f ms%n", method.getName(), millis));
        } else {
            out.append(String.format(Locale.ROOT, "  FAIL  %-52s %8.1f ms%n", method.getName(), millis));
            out.append("        ").append(describe(thrown)).append(nl);
            if (!(thrown instanceof Check.Failure)) {
                for (StackTraceElement frame : thrown.getStackTrace()) {
                    if (frame.getClassName().startsWith("dev.bwr.core")) {
                        out.append("        at ").append(frame).append(nl);
                    }
                }
            }
            result.failure = describe(thrown);
        }
        for (String note : Check.notes()) {
            out.append("        . ").append(note).append(nl);
        }
        result.transcript = out.toString();
        return result;
    }

    private static final String RESULT_MARK = "@@RESULT ";

    /** Worker body: one line "@@RESULT Class#method PASS|FAIL reason" follows each method's transcript. */
    private static int runUnitInThisJvm(String unit) throws Exception {
        int hash = unit.indexOf('#');
        Class<?> testClass = Class.forName(hash < 0 ? unit : unit.substring(0, hash));
        List<Method> methods = new ArrayList<>();
        for (Method m : testMethods(testClass)) {
            if (hash < 0 || m.getName().equals(unit.substring(hash + 1))) methods.add(m);
        }
        if (methods.isEmpty()) throw new IllegalStateException("No such test: " + unit);
        int exit = 0;
        for (Method m : methods) {
            Result result = runOne(m);
            System.out.print(result.transcript);
            System.out.println(RESULT_MARK + testClass.getName() + "#" + m.getName() + " "
                    + (result.passed ? "PASS" : "FAIL " + result.failure.replace('\n', ' ')));
            if (!result.passed) exit = 1;
        }
        System.out.flush();
        return exit;
    }

    /** True when the class keeps mutable static state, so its methods must stay in one JVM, in order. */
    private static boolean hasMutableStatics(Class<?> testClass) {
        for (java.lang.reflect.Field f : testClass.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) && !Modifier.isFinal(f.getModifiers()) && !f.isSynthetic()) return true;
        }
        return false;
    }

    /**
     * Runs the suite in parallel child JVMs: one JVM per test method, except classes with mutable static state, which
     * run whole in one child (their methods may depend on each other's leftovers, as in the serial run). Every
     * registered method runs exactly once; a method with no result is reported as a failure. The parent prints the
     * results in registration order, so the transcript reads like the serial one.
     */
    private static Map<String, Result> runInChildJvms(List<Class<?>> classes, int jobs) throws Exception {
        record Unit(String arg, List<String> keys, double weight) { }
        Map<String, Double> seed = loadWeights();
        List<Unit> units = new ArrayList<>();
        for (Class<?> c : classes) {
            if (hasMutableStatics(c)) {
                double w = 0;
                List<String> keys = new ArrayList<>();
                for (Method m : testMethods(c)) {
                    String key = c.getName() + "#" + m.getName();
                    w += seed.getOrDefault(key, 1.0);
                    keys.add(key);
                }
                units.add(new Unit(c.getName(), keys, w));
            } else {
                for (Method m : testMethods(c)) {
                    String key = c.getName() + "#" + m.getName();
                    units.add(new Unit(key, List.of(key), seed.getOrDefault(key, 1.0)));
                }
            }
        }
        // Slowest first, so the long tests start at once and short ones fill the gaps.
        units.sort(Comparator.comparingDouble((Unit u) -> u.weight).reversed());
        String javaCmd = ProcessHandle.current().info().command().orElse("java");
        String classpath = System.getProperty("java.class.path");
        Map<String, Result> results = new java.util.concurrent.ConcurrentHashMap<>();
        java.util.concurrent.ConcurrentLinkedQueue<Unit> queue = new java.util.concurrent.ConcurrentLinkedQueue<>(units);
        List<Thread> workers = new ArrayList<>();
        for (int w = 0; w < jobs; w++) {
            Thread t = new Thread(() -> {
                Unit u;
                while ((u = queue.poll()) != null) {
                    try {
                        runUnitInChild(javaCmd, classpath, u.arg, results);
                    } catch (Exception e) {
                        System.err.println("worker error on " + u.arg + ": " + e);
                    }
                    for (String key : u.keys) {
                        results.computeIfAbsent(key, k -> {
                            Result r = new Result();
                            r.failure = "no result from the child JVM";
                            r.transcript = "  FAIL  " + k + System.lineSeparator() + "        " + r.failure + System.lineSeparator();
                            return r;
                        });
                    }
                }
            });
            t.start();
            workers.add(t);
        }
        for (Thread t : workers) t.join();
        return results;
    }

    private static void runUnitInChild(String javaCmd, String classpath, String arg, Map<String, Result> results) throws Exception {
        Process p = new ProcessBuilder(javaCmd, "-cp", classpath, "dev.bwr.core.AcceptanceTests", "--unit", arg)
                .redirectErrorStream(true).start();
        String output = new String(p.getInputStream().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        int exit = p.waitFor();
        StringBuilder sb = new StringBuilder();
        String nl = System.lineSeparator();
        for (String line : output.split("\\R")) {
            if (line.startsWith(RESULT_MARK)) {
                String[] parts = line.substring(RESULT_MARK.length()).split(" ", 3);
                Result r = new Result();
                r.passed = parts[1].equals("PASS");
                if (!r.passed) r.failure = parts.length > 2 ? parts[2] : "";
                r.transcript = sb.toString();
                results.put(parts[0], r);
                sb.setLength(0);
            } else {
                sb.append(line).append(nl);
            }
        }
        if (sb.toString().strip().length() > 0 && exit != 0) {
            // Output after the last result line: the child died. Attach it to a failure so it is not lost.
            System.err.println("child " + arg + " exited " + exit + " with trailing output:" + nl + sb);
        }
    }

    /** Scheduling hints only: seconds per test from a past run. A missing entry just means "short". */
    private static Map<String, Double> loadWeights() {
        Map<String, Double> m = new java.util.HashMap<>();
        try (var in = AcceptanceTests.class.getResourceAsStream("/acceptance-weights.txt")) {
            if (in == null) return m;
            for (String line : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8).split("\\R")) {
                String[] parts = line.trim().split("\\s+");
                if (parts.length == 2 && !line.startsWith("#")) m.put(parts[0], Double.parseDouble(parts[1]));
            }
        } catch (Exception ignored) { }
        return m;
    }

    private static boolean matchesAny(Class<?> testClass, String[] filters) {
        String name = testClass.getName().toLowerCase(Locale.ROOT);
        for (String filter : filters) {
            if (name.contains(filter.toLowerCase(Locale.ROOT))) {
                return true;
            }
        }
        return false;
    }

    private static List<Method> testMethods(Class<?> testClass) {
        List<Method> methods = new ArrayList<>();
        for (Method method : testClass.getDeclaredMethods()) {
            if (method.getName().startsWith("test")
                    && Modifier.isStatic(method.getModifiers())
                    && Modifier.isPublic(method.getModifiers())
                    && method.getReturnType() == void.class
                    && method.getParameterCount() == 0) {
                methods.add(method);
            }
        }
        // Declared order is not specified by the JVM, so sort for a reproducible
        // transcript. Test method names carry a leading ordinal for readability.
        methods.sort(Comparator.comparing(Method::getName));
        return methods;
    }

    private static String describe(Throwable thrown) {
        String message = thrown.getMessage();
        if (thrown instanceof Check.Failure) {
            return message;
        }
        return thrown.getClass().getSimpleName() + (message == null ? "" : ": " + message);
    }

    /** For a caller that wants the class list without running anything. */
    public static List<Class<?>> testClasses() {
        return Arrays.asList(TEST_CLASSES);
    }

    /** Preserve the deliberate execution order, but fail if the compiled test tree disagrees. */
    public static void verifyRegistration() {
        Set<String> discovered = new TreeSet<>();
        try {
            Path location = Path.of(AcceptanceTests.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (Files.isDirectory(location)) {
                try (var files = Files.walk(location)) {
                    for (Path file : files.filter(p -> p.toString().endsWith(".class")).toList())
                        inspectClass(location.relativize(file).toString().replace('\\', '/'), discovered);
                }
            } else {
                try (var jar = new JarFile(location.toFile())) {
                    for (var entry : jar.stream().filter(e -> e.getName().endsWith(".class")).toList())
                        inspectClass(entry.getName(), discovered);
                }
            }
        } catch (Exception e) {
            throw new IllegalStateException("Cannot verify acceptance test registration", e);
        }
        Set<String> registered = new TreeSet<>();
        for (Class<?> type : TEST_CLASSES) {
            if (!registered.add(type.getName())) throw new IllegalStateException("Duplicate test class: " + type.getName());
        }
        for (Class<?> type : LONG_TEST_CLASSES) {
            if (!registered.add(type.getName())) throw new IllegalStateException("Duplicate long test class: " + type.getName());
        }
        Set<String> missing = new TreeSet<>(discovered); missing.removeAll(registered);
        Set<String> empty = new TreeSet<>(registered); empty.removeAll(discovered);
        if (!missing.isEmpty() || !empty.isEmpty()) throw new IllegalStateException(
                "Acceptance test registration mismatch. Add to TEST_CLASSES: " + missing
                        + "; registered classes without test methods: " + empty);
    }

    private static void inspectClass(String path, Set<String> discovered) throws ClassNotFoundException {
        if (path.equals("module-info.class") || path.endsWith("package-info.class")) return;
        String name = path.substring(0, path.length() - ".class".length()).replace('/', '.');
        Class<?> type = Class.forName(name, false, AcceptanceTests.class.getClassLoader());
        if (!testMethods(type).isEmpty()) discovered.add(name);
    }
}
