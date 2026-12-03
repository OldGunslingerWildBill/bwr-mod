# GridSource: the Realistic BWR generator as a source in watts (for add-on authors)

`dev.bwr.api.grid` is the one small, stable API of the mod meant for other mods. Nothing else of BWR's is. It lets an add-on take the
generator's power in **watts** and load the turbine shaft with exactly what it takes, instead of pulling FE at a fixed exchange rate.

```java
public interface GridSource {
    boolean online();          // breaker closed, unit on line
    double frequencyHz();      // 60 x shaft rpm / 1,800
    double ratedPowerW();      // 1.5e9
    double availablePowerW();  // most it can give this tick; 0 when not online
    void reportLoadW(double watts); // once per tick: what the consumer actually took
}
```

The capability is `dev.bwr.api.grid.GridSourceCapability.BLOCK`, a sided `BlockCapability<GridSource, Direction>` named `bwr:grid_source`.
It is registered on the generator's terminal cell, on the terminal face, exactly where the generator's FE capability is (the copper
terminal: the block a converter standing behind it pulls FE from). Any other face or cell answers `null`. The returned object is a live
proxy: it follows the block if it is replaced and reads as offline once the generator is gone, so it is safe to cache.

```java
GridSource src = level.getCapability(GridSourceCapability.BLOCK, terminalPos, terminalFace);
```

The API has no dependency on any add-on and the mod compiles and runs without one. Add-ons should declare a soft dependency and look the
capability up only when BWR is loaded.

## Using it each tick

1. If `src == null`, the block is not a BWR generator terminal: fall back to whatever you did before.
2. If `!src.online()`, deliver nothing and report nothing (a report while not online is ignored).
3. Work out your draw, never more than `src.availablePowerW()`, and call `src.reportLoadW(delivered)` once with the watts you
   **actually took** this tick. Several consumers on one generator add up within a tick.

## What a report does

While reports keep arriving the unit is **islanded**:

* The generator's electrical load is the reported power. It **replaces** the Grid Tie's fixed, daily-curve or remote MW demand (the tie
  shows demand 0, status `external_load`, the `islanded` signal reads 1).
* The shaft is **not held at synchronous speed**. The shaft step is the same one as ever: steam work minus the generator's work moves the
  rotor (`ShaftDynamics.step`). A load above the steam power slows the shaft and the frequency falls; a load below it lets the shaft run up.
  With steam still admitted and a report of 0 W, the shaft overspeeds into the overspeed model.
* The generator's **FE output is off**: its FE capability offers 0 and the terminal pushes nothing, so the power is never delivered a
  second time as FE. (The buffer is left as it was.) The generator's own counters (`delivered_mw_*`) count the reported power once.
* **Switch back:** about four server ticks (`ExternalLoad.HOLD_TICKS`) after the last report the unit is no longer islanded: the Grid Tie's
  demand and the FE path are back. Nothing needs configuring and nothing sticks if the add-on's block is removed.
* A report is taken from the last completed tick, or from the current tick when no earlier one exists: the load is at most one tick late
  whichever block entity ticks first.
* Non-finite or negative values are ignored. A load above what the generator can convert at its present speed loads the shaft by that
  limit (the rating times the square of the speed ratio, as for the FE path).

## What the numbers are

* `online()`: a Grid Tie bound to the generator has its breaker closed this tick (or the last) and the generator has not failed. The
  player closes the breaker (synchronising first) and opens it with the `trip_breaker` command.
* `frequencyHz()`: `60 * rpm / 1800`, the shaft's own frequency, also while offline (a coasting shaft reads its coast-down).
* `availablePowerW()`: 0 when not online; otherwise the smaller of the generator's conversion limit at the present speed
  (`1.5 GW * (rpm / 1800)^2`, at most the rating) and the generator efficiency (0.985) times the steam's power plus the train's stored
  rotor energy over one tick.
* `ratedPowerW()`: 1.5e9.

## No protection in the mod

The mod never trips the breaker, closes a valve or sheds load because the frequency fell. The player builds that: the frequency is the
`frequency_hz` signal (see SIGNALS.md) and the Grid Tie's `trip_breaker` command is the actuator; an Interlock Relay (or a computer) joins
them. An add-on must not add an automatic trip of its own that depends on this API either; read `frequencyHz()` and show it.

## Units

The mod's FE economy is 13.4 W per FE/t (`EnergyUnits.WATTS_PER_FE_PER_TICK`). This API is in plain watts so no add-on needs to know it.
