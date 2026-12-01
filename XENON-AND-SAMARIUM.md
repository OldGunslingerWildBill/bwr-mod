# Xenon and samarium

Two fission product poisons decide how a reactor can be restarted, and where in the core the power sits. Both are modelled per
nodal cell, not as one number for the core.

## What is modelled

Per poison cell (`NodalPoisons`, `dev.bwr.core.poison`; a cell is one fuel assembly position times 4 axial zones, in single precision, its power the mean of the flux mesh nodes it covers), at that cell's own power `p` (the core power times the
cell's share of the fissions, mean 1.0), backward Euler, one integration per minute of game time:

```
dI /dt = gamma_I  F - lambda_I I                              I-135, 6.57 h
dXe/dt = gamma_Xe F + lambda_I I - lambda_Xe Xe - sigma_Xe phi Xe     Xe-135, 9.14 h, 2.65e6 b
dPm/dt = gamma_Pm F - lambda_Pm Pm                            Pm-149, 53.1 h, yield 1.08 % (Nd-149 folded in)
dSm/dt = lambda_Pm Pm - sigma_Sm phi Sm                       Sm-149, stable, 4.1e4 b
```

The xenon constants are those of `Xenon` (the core-average model, unchanged). Samarium is new.

**Xenon** gives the post-trip peak (production from iodine goes on after the burn-up stops), the burnout when the reactor
returns to power, and, because each cell has its own flux, a distribution that follows the flux: a rod pattern leaves a xenon
shadow where the flux was held down, and after a trip each cell keeps its own inventory while the shape moves on.

**Samarium** builds to an equilibrium worth of about **-0.70 % dk/k that does not depend on flux level** (it needs a few days
at power to get there: the burn time is `1 / (sigma phi)`, a week at rated), **rises after shutdown** as the promethium decays
into it (to about -1.0 % over a week), **never decays**, and is only burned out by running at power. A core that has been shut
down for a month needs more rods out than the same core a day after a trip, and much more than a fresh one.

## What the rest of the model sees

* **The reactivity balance** takes the cell-average xenon, scaled so that a rated-power equilibrium reads exactly the lumped
  model's 1.0 (`-2.8 %`, the existing calibration: xenon saturates, so cells at different power do not average to the lumped
  figure without it), and the cell-average samarium as a new eighth component, `samarium` (`ReactivityBalance`, appended after
  `boron`; the total is the sum of all eight).
* **The flux shape.** The flux solver sees each cell's deviation from the equilibrium poison distribution *at the present power*
  as extra (or missing) absorption, interpolated axially to its nodes, quarter strength, with the mean removed: a shape effect only,
  the scalar worth is the balance's. At any equilibrium, rated or part load, the deviation is zero, so a core solves exactly as it did
  before. After a trip the xenon peak sits where the iodine was made (the middle of the core), which flattens the radial shape on
  the way back up (radial peaking 2.06 to 1.40 with the full post-trip xenon). (An earlier version took the deviation from the
  rated-power distribution at full strength: a core at 70 % power then read as poisoned, the shape flattened, the rods lost their
  worth and the long load-following test ran out of rods. The cause was the reference and the strength, not the samarium.)
* **Samarium in the fuel.** A real design loads the fuel with the equilibrium samarium in its excess reactivity, so the fuel term of
  the balance carries `+0.0070` (`ReactivityBalance.SAMARIUM_DESIGN_MARGIN_DK_K`): a core at samarium equilibrium sits where it always
  did, a fresh core has that much more than it needs. It is not in the saved fuel excess, so alpha.61 saves load unchanged.
* **`Xenon`** stays as the core-average readout (`getXenonAtomsPerCm3`, `getIodineAtomsPerCm3`, the INFO tab, `ReactorState.xenon`
  and `.iodine`), set from the cell averages after every step.

## Saves

* `ReactorState.poisonState` (NBT keys `poisons` and `poisonCells`, written only when there is something to write): a header (the
  calibration, last power, core-average promethium and samarium, the unintegrated minute of buffer, a pending equilibrium start, the
  nodal refresh phase) and, for each fuelled position and zone, iodine, xenon, promethium, samarium and relative power as float bits in
  an int array: 20 bytes a cell, about 60 KB for a 748 assembly core (the first version stored 112,000 doubles, about 900 KB). A snapshot never integrates the poisons (it
  would move the flux shape), so a saved and restored core steps on exactly as the original did.
* **Old saves** have only the average `xe` and `i`. They load with every cell seeded uniformly from those averages (the shape
  re-establishes itself over the next hours, the average is exactly what was saved) and get samarium by what the core is: with
  burnup, the full equilibrium samarium and the promethium for the power its iodine implies; holding iodine only, the equilibrium
  scaled by `power / 1 %` (so a source-range hot start has almost none); a clean core, none.
* **A fresh core has none.** `initialiseAtTotalPowerFraction(p)` puts the poisons at their equilibrium at that power
  (samarium scaled by `p / 1 %` below 1 %).
* A bundle loaded into a core that already holds poisons starts with none; a bundle taken out takes its cells with it.

## Where to read it

* **INFO tab** of the reactor panel, "Core condition": xenon (% of rated equilibrium), xenon worth (% dk/k), the hottest cell
  over the average, samarium worth (% dk/k) and samarium inventory (% of equilibrium).
* **CC** (`bwr_reactor`): `getReactivity()` has a `samarium` entry beside `xenon` (both dk/k); `getPoisons()` returns
  `xenonFraction`, `xenonWorth`, `xenonAtomsPerCm3`, `iodineAtomsPerCm3`, `xenonCellPeaking`, `samariumFraction`,
  `samariumWorth`, `promethiumFraction` and `xenonAxial` (the axial profile, 4 zones, mean 1.0, index 1 at the bottom: an axial oscillation
  is this moving up and down over hours).
* **Signals** (SIGNALS.md, reactor controller): `xenon_worth`, `xenon_percent`, `samarium_worth`, `samarium_percent`.

## Tests

`NodalPoisonsTest` in `:core:acceptance`: rated equilibrium keeps the lumped number; the post-trip peak (timing and size); burnout
on restart; samarium equilibrium worth and its independence from power; the post-shutdown rise (one promethium half-life gives
half of it), that it never decays and that power burns it out; a clean core builds it over days; the cell distribution and the
shape feedback; the lumped limit with no flux solution is bit-identical to `Xenon`; the save round trip is exact and old saves get
the documented defaults; the balance carries both and a snapshot reproduces it.
