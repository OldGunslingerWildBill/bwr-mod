package dev.bwr.mod.water;

/**
 * A position (0 to 1) as a client draws it: told a new value now and then, it runs to each from wherever it is drawn at that
 * moment, at the speed the real thing moves, so a value that arrives in steps is seen to move evenly. Used for the indicator
 * drum of the Motor-Operated Water Valve, whose server tells its clients the position every
 * {@link MotorOperatedWaterValveBlockEntity#SHOWN_STEP} of the stroke and exactly when it stops.
 *
 * <p>No world, no side: the times are game ticks handed in, so it is the same arithmetic in a test as on a client.
 */
public final class ShownPosition {
    private final double ticksPerUnit;
    private final double longestRunTicks;
    private double from;
    private double to;
    /** The game tick the run under way started on, or {@link Long#MIN_VALUE} at rest. */
    private long since = Long.MIN_VALUE;

    /**
     * @param ticksPerUnit    how long the real thing takes over the whole range, in ticks: the speed a run is drawn at
     * @param longestRunTicks a run never takes longer than this, so a value that jumps (a block placed from a saved one, a
     *                        command) is caught up with instead of crawled to
     */
    public ShownPosition(double ticksPerUnit, double longestRunTicks) {
        this.ticksPerUnit = ticksPerUnit;
        this.longestRunTicks = longestRunTicks;
    }

    /** The value as first learnt: drawn there at once. */
    public void set(double value) {
        from = to = value;
        since = Long.MIN_VALUE;
    }

    /** A new value, learnt at game tick {@code now}: the run starts from where the drawing is at that tick. */
    public void moveTo(double value, long now) {
        from = at(now, 0);
        to = value;
        since = from == to ? Long.MIN_VALUE : now;
    }

    /** The value the drawing is on its way to (the last one told). */
    public double target() {
        return to;
    }

    /** Whether a run is still under way at game tick {@code now}. */
    public boolean moving(long now) {
        return at(now, 0) != to;
    }

    /** The value to draw at game tick {@code now} and {@code partialTick} (0 to 1) into it. */
    public double at(long now, float partialTick) {
        if (since == Long.MIN_VALUE) return to;
        double span = Math.min(longestRunTicks, Math.abs(to - from) * ticksPerUnit);
        // a clock that went back (it never does in play) ends the run rather than holding it
        double t = span <= 0 || now < since ? 1 : (now - since + partialTick) / span;
        if (t >= 1) {
            since = Long.MIN_VALUE;
            from = to;
            return to;
        }
        return t <= 0 ? from : from + (to - from) * t;
    }
}
