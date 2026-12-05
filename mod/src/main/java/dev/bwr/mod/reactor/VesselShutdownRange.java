package dev.bwr.mod.reactor;

/**
 * The top of the shutdown range for a built vessel. Columbia's shutdown range reads 0 to +400 in, to the top of its reactor
 * head (FSAR Am. 67, 7.5.1.1.1). Inches stay real inches on every build: the fuel zone, the wide range and the upset range
 * cover the same height whatever the vessel, because the core does not change height. Only the shutdown range follows the
 * build, since it is the one that reaches the head: a taller vessel has more to measure and reads further, a shorter one less.
 *
 * <p>The top is 400 in for a vessel drawn at Columbia's proportions (the lowest envelope of this width and depth that is at
 * true scale above the core, {@link VesselProfile#sUp} equal to {@link VesselProfile#sH}; 39 high for a 17 wide one), in
 * proportion to the envelope's height from there, and rounded up to the next {@value #STEP_IN} in. A 57 high vessel of that
 * width reads 0 to 600. Pure arithmetic on the profile; no world access.
 */
public final class VesselShutdownRange {
    private VesselShutdownRange() {}

    /** Columbia's shutdown range top, in (FSAR 7.5.1.1.1). */
    public static final double COLUMBIA_TOP_IN = 400.0;
    /** The top is rounded up to a multiple of this, in. */
    public static final double STEP_IN = 50.0;
    private static final int SEARCH_LIMIT = 400;

    /** The envelope height (as {@link VesselHeightBuild#ofEnvelope} counts it) from which the stack above the core is at true scale. */
    public static int trueScaleHeight(int width, int depth) {
        for (int height = 4; height < SEARCH_LIMIT; height++) {
            VesselProfile p = VesselProfile.of(width, depth, height, false);
            if (p.sUp >= p.sH) {
                return height;
            }
        }
        return SEARCH_LIMIT;
    }

    public static double topIn(int width, int depth, int height) {
        double raw = COLUMBIA_TOP_IN * height / trueScaleHeight(width, depth);
        return Math.max(STEP_IN, Math.ceil(raw / STEP_IN - 1e-9) * STEP_IN);
    }
}
