package dev.bwr.mod.config;

import dev.bwr.core.ReactorCore;
import dev.bwr.core.accident.ContainmentAtmosphere;
import dev.bwr.core.accident.ContainmentWallStrength;
import dev.bwr.core.boundary.BoundaryStress;
import dev.bwr.core.fuel.CoreInsert;
import dev.bwr.mod.fuel.SpecialtyRodItem;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Per-world gameplay calibration. Defaults reproduce the pre-L1 behavior. */
public final class GameplayConfig {
    private GameplayConfig() {}
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.DoubleValue FAILURE_HAZARD_PER_SECOND = BUILDER
            .comment("Random pressure-boundary failure hazard per second per excess stress and pressure; zero disables only random rupture")
            .defineInRange("failureHazardPerSecond", BoundaryStress.HAZARD_PER_SECOND, 0.0, 10.0);
    public static final ModConfigSpec.DoubleValue ACCIDENT_PROGRESSION_MULTIPLIER = BUILDER
            .comment("Multiplier for relocation, lower-head creep, basemat attack, and ex-vessel release rates; 1 is the original calibration")
            .defineInRange("accidentProgressionMultiplier", 1.0, 0.01, 100.0);
    public static final ModConfigSpec.DoubleValue CONTAMINATION_HALF_LIFE_SECONDS = BUILDER
            .comment("Half-life in simulated seconds of plant and site contamination hazard indices")
            .defineInRange("contaminationHalfLifeSeconds", ContainmentAtmosphere.CONTAMINATION_HALF_LIFE_S, 60.0, 31_536_000.0);
    public static final ModConfigSpec.DoubleValue CONTAMINATION_DOSE_MULTIPLIER = BUILDER
            .comment("Multiplier on the hazard used for nearby player status effects; zero disables dose effects without erasing contamination")
            .defineInRange("contaminationDoseMultiplier", 1.0, 0.0, 100.0);
    public static final ModConfigSpec.DoubleValue ANTIMONY_EXPOSURE_HOURS = BUILDER
            .comment("Rated-flux hours to activate an antimony-beryllium source")
            .defineInRange("antimonyExposureHours", 48.0, 0.01, 100_000.0);
    public static final ModConfigSpec.DoubleValue COBALT_EXPOSURE_HOURS = BUILDER
            .comment("Rated-flux hours to complete a cobalt target")
            .defineInRange("cobaltExposureHours", 72.0, 0.01, 100_000.0);
    public static final ModConfigSpec.DoubleValue TRITIUM_EXPOSURE_HOURS = BUILDER
            .comment("Rated-flux hours to complete a tritium target")
            .defineInRange("tritiumExposureHours", 168.0, 0.01, 100_000.0);
    public static final ModConfigSpec.DoubleValue SILICON_EXPOSURE_HOURS = BUILDER
            .comment("Rated-flux hours to complete a silicon target")
            .defineInRange("siliconExposureHours", 24.0, 0.01, 100_000.0);
    public static final ModConfigSpec.DoubleValue WALL_STRENGTH_K = BUILDER
            .comment("Containment wall psig contribution coefficient multiplied by square root of block blast resistance")
            .defineInRange("wallStrengthK", ContainmentWallStrength.DEFAULT_K, 0.0, 10_000.0);
    public static final ModConfigSpec.DoubleValue WALL_STRENGTH_CAP_PSIG = BUILDER
            .comment("Maximum psig contribution of one wall block")
            .defineInRange("wallStrengthCapPsig", ContainmentWallStrength.DEFAULT_PER_BLOCK_CAP_PSIG, 0.0, 100_000.0);
    public static final ModConfigSpec.IntValue TRITIUM_SAMPLES_PER_ROD = BUILDER
            .comment("Sealed tritium samples harvested from one completed target rod")
            .defineInRange("tritiumSamplesPerRod", SpecialtyRodItem.TRITIUM_SAMPLES_PER_ROD, 1, 100_000);

    public static final ModConfigSpec.DoubleValue ROD_COLLET_FAILURE_HAZARD = BUILDER
            .comment("Optional per-rod collet failure hazard per simulated second; 0 disables random drift (default). Example rare rate: 0.000001")
            .defineInRange("rodColletFailureHazardPerSecond", 0.0, 0.0, 1.0);
    public static final ModConfigSpec.DoubleValue ROD_DRIFT_RATE = BUILDER
            .comment("Outward travel of an unlatched rod in notch spans per second; gameplay calibration")
            .defineInRange("rodDriftNotchesPerSecond", 0.1, 0.001, 24.0);

    public static final ModConfigSpec.DoubleValue REPROCESSING_MAX_DECAY_HEAT_KW = BUILDER
            .comment("Highest decay heat, in kW per assembly, at which the reprocessing plant will start on a spent assembly. "
                    + "A fresh discharge is 100 to 300 kW; the default is reached in about one to two hours of cooling. "
                    + "Zero turns the check off. Assemblies with no recorded discharge time count as long-cooled")
            .defineInRange("reprocessingMaxDecayHeatKw", 50.0, 0.0, 100_000.0);
    public static final ModConfigSpec.DoubleValue RTG_OUTPUT_MULTIPLIER = BUILDER
            .comment("Multiplier on the electricity an RTG makes: 1 is the physical figure (5 % of the capsules' thermal power, 13.4 W per FE/t); "
                    + "it scales nothing else (not the heat, the dose or the decay). A real radioisotope unit is small by the plant's standards: "
                    + "six strontium-90 capsules make about 5 FE/t. Raise it to taste; the default adds no hidden boost")
            .defineInRange("rtgOutputMultiplier", 1.0, 0.0, 1000.0);

    public static final ModConfigSpec.BooleanValue URANIUM_ORE_GENERATION = BUILDER
            .comment("Generate this mod's uranium ore (small blobs and the large veins) in newly generated chunks. Never touches chunks that already exist. "
                    + "Read when the server starts: changing it needs a restart to take effect on the biome lists (the vein feature itself re-reads it for every chunk). "
                    + "To turn off Mekanism's uranium instead, use Mekanism's own world config.")
            .define("uraniumOreGeneration", true);
    public static final ModConfigSpec.BooleanValue THORIUM_ORE_GENERATION = BUILDER
            .comment("Generate this mod's thorium ore (small blobs, the monazite sand placers and the large veins) in newly generated chunks. Never touches chunks that already exist. "
                    + "Read when the server starts: changing it needs a restart to take effect on the biome lists (the vein feature itself re-reads it for every chunk). "
                    + "Independent of uraniumOreGeneration. See THORIUM.md.")
            .define("thoriumOreGeneration", true);

    public static final ModConfigSpec.BooleanValue INSTANT_REFUELLING = BUILDER
            .comment("Old behaviour: load, unload and swap fuel instantly by clicking the refuelling map on the reactor panel. "
                    + "Default off: fuel moves on the refuelling bridge (rails, a console, the cattle chute and the spent fuel pool; see REFUELLING-BRIDGE.md). "
                    + "Existing worlds keep their fuel either way; with this off the map still shows the core but its buttons point you to the bridge")
            .define("instantRefuelling", false);

    public static final ModConfigSpec.BooleanValue INSTANT_HEAD_REMOVAL = BUILDER
            .comment("Old behaviour: the reactor panel's HEAD OFF / head on button lifts and seats the vessel head at once, with no stud tensioner and no crane. "
                    + "Default off: the head's studs are detensioned with a Stud Tensioner and the head is lifted onto a Head Stand by the reactor building crane "
                    + "(see BUILDING-CRANE.md); the button then explains the procedure. A head that is already off in an existing world stays off either way")
            .define("instantHeadRemoval", false);

    public static final ModConfigSpec.BooleanValue TURBINE_AUX_REQUIRED = BUILDER
            .comment("A turbine or generator section that a player places new starts a train that needs its auxiliaries: a Main Oil Tank with oil pumped, "
                    + "bearing temperature and bow, and a Generator Cooling Skid for the winding (see TURBINE-AUX.md). Default on. "
                    + "Sections already in a world, and sections picked up and set down again, are not changed by this: a train that has no auxiliaries "
                    + "runs as it always did until its player builds them. Off: new sections are as the old ones")
            .define("turbineAuxRequired", true);

    public static final ModConfigSpec.DoubleValue TURBINE_HOOD_MASS_T = BUILDER
            .comment("Mass of an LP turbine's hood (its upper outer and inner casing halves) as the turbine hall crane lifts it, tonnes. "
                    + "Over the crane's 125 t rating the crane refuses COVER OFF (see TURBINE-MAINTENANCE.md)")
            .defineInRange("turbineHoodMassT", 110.0, 1.0, 1000.0);

    public static final ModConfigSpec.DoubleValue LP_BLADE_SECTION_MASS_T = BUILDER
            .comment("Mass of one LP turbine blade section (one flow's bladed rotor section) as the crane lifts it, tonnes. "
                    + "Over the crane's 125 t rating the crane refuses BLADES OUT and BLADES IN")
            .defineInRange("lpBladeSectionMassT", 62.0, 1.0, 1000.0);

    public static final ModConfigSpec.BooleanValue GIVE_GUIDE_ON_FIRST_JOIN = BUILDER
            .comment("Give each player one Operator's Guide (the in-game guide book) the first time they join this world, once only. "
                    + "A player who has had one is never given another, whether or not they still have it; craft it with a book and a nameplate. "
                    + "Off: nobody is given one, and players who have not had one get theirs when it is turned back on (see GUIDE.md)")
            .define("giveGuideOnFirstJoin", true);

    /** The feedwater heating and LP steam model (FEEDWATER-HEATING.md). */
    public enum FeedwaterHeatingModel { WORLD, REALISTIC, SIMPLIFIED }

    public static final ModConfigSpec.EnumValue<FeedwaterHeatingModel> FEEDWATER_HEATING_MODEL = BUILDER
            .comment("WORLD (default): each world uses its own setting, kept in the world's saved data: REALISTIC for a world created with this version, SIMPLIFIED for "
                    + "one that existed before it, changed with /bwr feedwaterheating realistic|simplified. REALISTIC or SIMPLIFIED here overrides every world. "
                    + "REALISTIC: feedwater is heated only by the feedwater heaters you build (with none it arrives at the condensate temperature, and a reactor "
                    + "cannot be run at rated power on rated feed), and the HP exhaust reaches the LP turbine wet (about 13 % water: lower output, blade erosion) unless a "
                    + "moisture separator reheater dries it. SIMPLIFIED: feedwater temperature follows feedwater flow with no heaters, and the LP steam is dry with no MSR. "
                    + "A heater or MSR you build is real either way. See FEEDWATER-HEATING.md")
            .defineEnum("feedwaterHeatingModel", FeedwaterHeatingModel.WORLD);

    public static final ModConfigSpec SPEC = BUILDER.build();

    private static volatile FeedwaterHeatingModel feedwaterModelOverride;

    /** Test and tooling hook: force the model regardless of the config (null removes the override). */
    public static void overrideFeedwaterHeatingModel(FeedwaterHeatingModel model) { feedwaterModelOverride = model; }

    /**
     * Whether the realistic feedwater heating and wet LP steam rules apply. Order: a test override, the {@code bwr.feedwaterHeatingModel} system
     * property (the GameTest run sets it to SIMPLIFIED so the older tests keep their rated-power fixtures), the server config if it is not WORLD, then the world's own setting.
     */
    public static boolean realisticFeedwaterHeating() {
        var forced = feedwaterModelOverride;
        if (forced != null && forced != FeedwaterHeatingModel.WORLD) return forced == FeedwaterHeatingModel.REALISTIC;
        String property = System.getProperty("bwr.feedwaterHeatingModel");
        if (property != null) return !property.equalsIgnoreCase("SIMPLIFIED");
        var configured = SPEC.isLoaded() ? FEEDWATER_HEATING_MODEL.get() : FEEDWATER_HEATING_MODEL.getDefault();
        if (configured != FeedwaterHeatingModel.WORLD) return configured == FeedwaterHeatingModel.REALISTIC;
        return FeedwaterWorldSetting.realisticWorld();
    }

    public static double failureHazardPerSecond() { return read(FAILURE_HAZARD_PER_SECOND); }
    public static double accidentProgressionMultiplier() { return read(ACCIDENT_PROGRESSION_MULTIPLIER); }
    public static double contaminationHalfLifeSeconds() { return read(CONTAMINATION_HALF_LIFE_SECONDS); }
    public static double contaminationDoseMultiplier() { return read(CONTAMINATION_DOSE_MULTIPLIER); }
    public static double wallStrengthK() { return read(WALL_STRENGTH_K); }
    public static double wallStrengthCapPsig() { return read(WALL_STRENGTH_CAP_PSIG); }
    public static double reprocessingMaxDecayHeatKw() { return read(REPROCESSING_MAX_DECAY_HEAT_KW); }
    public static double rtgOutputMultiplier() { return read(RTG_OUTPUT_MULTIPLIER); }
    /** Whether the refuelling map may move fuel instantly. False until the server config says otherwise (and before it is loaded). */
    public static boolean instantRefuelling() {
        return SPEC.isLoaded() ? INSTANT_REFUELLING.get() : INSTANT_REFUELLING.getDefault();
    }

    /** Whether the reactor panel's head button lifts and seats the head at once (no stud tensioner, no crane). False until the server config says otherwise. */
    public static boolean instantHeadRemoval() {
        return SPEC.isLoaded() ? INSTANT_HEAD_REMOVAL.get() : INSTANT_HEAD_REMOVAL.getDefault();
    }

    /** Whether a turbine section a player places new starts a train that needs its auxiliaries. True until the server config says otherwise. */
    public static boolean turbineAuxRequired() {
        return SPEC.isLoaded() ? TURBINE_AUX_REQUIRED.get() : TURBINE_AUX_REQUIRED.getDefault();
    }

    public static double turbineHoodMassT() {
        return SPEC.isLoaded() ? TURBINE_HOOD_MASS_T.get() : TURBINE_HOOD_MASS_T.getDefault();
    }

    public static double lpBladeSectionMassT() {
        return SPEC.isLoaded() ? LP_BLADE_SECTION_MASS_T.get() : LP_BLADE_SECTION_MASS_T.getDefault();
    }

    /** Whether a player's first join gives them the guide book. True until the server config says otherwise (and before it is loaded). */
    public static boolean giveGuideOnFirstJoin() {
        return SPEC.isLoaded() ? GIVE_GUIDE_ON_FIRST_JOIN.get() : GIVE_GUIDE_ON_FIRST_JOIN.getDefault();
    }

    public static int tritiumSamplesPerRod() {
        return SPEC.isLoaded() ? TRITIUM_SAMPLES_PER_ROD.get() : TRITIUM_SAMPLES_PER_ROD.getDefault();
    }

    /** Whether new chunks get uranium ore. True until the server config says otherwise (and before it is loaded). */
    public static boolean uraniumOreGeneration() {
        return SPEC.isLoaded() ? URANIUM_ORE_GENERATION.get() : URANIUM_ORE_GENERATION.getDefault();
    }

    /** Whether new chunks get thorium ore. True until the server config says otherwise (and before it is loaded). */
    public static boolean thoriumOreGeneration() {
        return SPEC.isLoaded() ? THORIUM_ORE_GENERATION.get() : THORIUM_ORE_GENERATION.getDefault();
    }

    private static double read(ModConfigSpec.DoubleValue value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }

    /** Refreshes global insert ratings when a server config is loaded or reloaded. */
    public static void refreshIrradiationTimes() {
        CoreInsert.Kind.ANTIMONY_BERYLLIUM_SOURCE.setExposureSeconds(read(ANTIMONY_EXPOSURE_HOURS) * 3600);
        CoreInsert.Kind.COBALT_TARGET.setExposureSeconds(read(COBALT_EXPOSURE_HOURS) * 3600);
        CoreInsert.Kind.TRITIUM_TARGET.setExposureSeconds(read(TRITIUM_EXPOSURE_HOURS) * 3600);
        CoreInsert.Kind.SILICON_TARGET.setExposureSeconds(read(SILICON_EXPOSURE_HOURS) * 3600);
    }

    /** Config is applied to already-loaded cores, including after hot reload. */
    public static void applyTo(ReactorCore core) {
        if (core == null) return;
        core.getBoundaryStress().setFailureHazardPerSecond(failureHazardPerSecond());
        core.getConfig().rodColletFailureHazardPerSecond = read(ROD_COLLET_FAILURE_HAZARD);
        core.getConfig().rodDriftNotchesPerSecond = read(ROD_DRIFT_RATE);
        core.getSevereAccident().setProgressionMultiplier(accidentProgressionMultiplier());
        core.getContainment().setContaminationHalfLifeSeconds(contaminationHalfLifeSeconds());
        refreshIrradiationTimes();
    }
}
