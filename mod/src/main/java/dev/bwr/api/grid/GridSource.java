package dev.bwr.api.grid;

/**
 * A Realistic BWR generator as an electrical source, for add-ons that carry its power in watts. Found as the block capability
 * {@link GridSourceCapability#BLOCK} ({@code bwr:grid_source}) on the generator's terminal block, the same block that hands out its FE.
 *
 * <p>This is a stable, small API: nothing else of the mod's is meant to be used from outside. Every method is cheap and may be called
 * on the server thread at any time. None of them acts on the plant except {@link #reportLoadW}, which tells the generator what its
 * consumer actually took.
 *
 * <p>While a consumer keeps reporting a load the unit is <b>islanded</b>: the generator's electrical load is that reported power, the
 * shaft is not held at synchronous speed, and steam work minus the load speeds it up or slows it down. See {@code docs/GRID-SOURCE-API.md}.
 */
public interface GridSource {
    /** True while the generator breaker is closed and the unit is on line. False after the breaker is opened (by the player's controls) or with no closed breaker. */
    boolean online();

    /** Electrical frequency now, Hz, from the turbine shaft speed: 60 Hz at rated speed (1,800 rpm). It falls when the shaft is overloaded. Reads the shaft's frequency whether or not the unit is online. */
    double frequencyHz();

    /** Rated electrical output, W (for sizing and screens). */
    double ratedPowerW();

    /** The most the unit can deliver this tick, W: steam power plus what the spinning shaft can give up, limited by the generator's rating at the present speed. 0 when not online. */
    double availablePowerW();

    /**
     * Call once per server tick with the power the consumer actually took this tick, in W (&gt;= 0; a non-finite or negative value is
     * ignored). The turbine shaft is loaded by exactly this, and the generator's FE output does not deliver it a second time. Several
     * consumers on one generator add up within a tick. A report is ignored while the unit is not online. About four ticks after the last
     * report the unit stops being islanded and returns to the Grid Tie's demand and the FE path.
     */
    void reportLoadW(double watts);
}
