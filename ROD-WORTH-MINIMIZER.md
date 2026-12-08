# The rod worth minimizer

A real BWR has a **rod worth minimizer (RWM)**: below about 10 % power it blocks control rod withdrawals that break the
programmed rod sequence, so an operator's slip cannot pull a rod that is worth far more than the plan allows (a rod drop
accident at low power is the reason it exists). This mod has an optional one, a small block for the control room. **Without one
nothing about rod control changes. With one, switched on, below the setpoint, an out-of-sequence withdrawal is refused and the
box says why. It never moves a rod by itself, never inserts, never scrams.**

## The block

`bwr:rod_worth_minimizer`, mounts on any face of any block (a wall, the back of a panel or a desk), face and lamp out, like the
area radiation monitor. Recipe: iron ingots around a repeater, two paper, a comparator and a gold ingot (steel, circuits and the
same gold, paper and repeater with Mekanism). Place it within **96 blocks** of the reactor: it serves the nearest formed reactor.

| Action | Effect |
| --- | --- |
| Right-click (empty hand) | Its screen: state, power, setpoint, refusals and, while the lamp is red, the reason of the last refusal; the Off / On switch and a field for the low power setpoint (1 to 30 %). The switch and the setpoint need permission to build there; the keylock bypass is not on the screen |
| Sneak-right-click (empty hand) | Switch it on or off. It is **on** when placed |
| Right-click with a **panel key** | The keylock **bypass**, on or off. Any key opens it: the bypass is the key |
| Networking Wrench | Selects it, so a panel binds to its signals (SIGNALS.md) |

Lamp (also the block's model): dark = off, **green** = on, **red** = rod block, for five seconds after each refusal (and 15 on
the redstone output), **amber** = bypassed. It glows a little. Right-clicks need permission to edit where it hangs.

## The rule

Below the **low power setpoint** (10 % of rated fission power; 1 to 30 % settable) and only then, a withdrawal that is not in
the programmed sequence is refused: the rod's demand stays where it was and the caller is told (`false` from the CC
`setRodPosition`, a refused panel or signal command, a held withdraw that does not advance). Insertion is never refused, scram is
never refused, and above the setpoint, switched off or bypassed it refuses nothing.

**The sequence.** The mod has no rod groups of its own, so the minimizer uses a Banked Position Withdrawal Sequence style
checkerboard on the display grid of the full core display (column from the west, row from the north, from the first rod of the
core):

|  | column even | column odd |
| --- | --- | --- |
| **row even** | A1 | B2 |
| **row odd** | B1 | A2 |

The groups go in the order **A1, A2, B1, B2**. A withdrawal of a rod is allowed when every rod of the groups **before** its group
is fully withdrawn and every rod of the groups **after** it is fully inserted. Rods inside a group may be pulled in any order.
A1 and A2 together are one half of a checkerboard (column plus row even) and B1 and B2 the other, so every rod being pulled has
inserted neighbours: no one rod can be worth much. After a scram everything is in, and the sequence starts again at A1.

The refusal message names the rod and its group and the rod that stands in the way, for example `ROD BLOCK: rod 18-31 (group A2)
is out of sequence, rod 10-03 of group A1 is not fully withdrawn`.

A core brought up through the old way (a hot start places the rods in a uniform pattern, which is not in the sequence) is
blocked below the setpoint until it is put right or the minimizer is bypassed: that is what the bypass is for.

## Signals and computers

Signals (SIGNALS.md, "Rod worth minimizer"): `enabled`, `bypassed`, `enforcing`, `rod_block`, `message` (TEXT), `power`,
`low_power_setpoint`, `refusals`; commands `enabled`, `bypass`, `low_power_setpoint`. Wire `rod_block` to a lamp or an
annunciator and `message` to a character LCD, and a key switch to `bypass`, and the panel has its rod block lamp, its message and
its keylock.

Peripheral `bwr_rod_worth_minimizer`: `isEnabled()`, `setEnabled(on)`, `isBypassed()`, `setBypass(on)`, `isEnforcing()`,
`isRodBlock()`, `getMessage()`, `getLowPowerSetpoint()` (percent), `setLowPowerSetpoint(percent)` (false outside 1 to 30), and
`getStatus()` with `enabled`, `bypassed`, `enforcing`, `rodBlock`, `message`, `lamp` (0 to 3), `power` (percent),
`lowPowerSetpoint` (percent) and `refusals`, plus the machine methods every device has. On the reactor, `setRodPosition` now
returns `true`, or `false` when a minimizer refused it.

## How it is built

`ControlRodDriveNetwork` is the one authority over rod demand. It has an optional `WithdrawalGuard`: before a demand is raised it
asks the guard, which returns true to refuse. The reactor puts a guard on its network that asks the loaded minimizers that serve it
(`RodWorthMinimizers`); with none, it refuses nothing. The rule itself is pure arithmetic in `dev.bwr.core.kinetics.RodSequence`
(`:core:acceptance`, `RodSequenceTest`). No block ticker: a once-a-second job only keeps the lamp right.

Saved: `Off`, `Bypass` and `Lpsp` only when not at their defaults.

## Tests

`:core:acceptance` runs `RodSequenceTest`. GameTests `RodWorthMinimizerTests`: no minimizer means no change; an out-of-sequence
withdrawal is refused, the rod stays, the lamp goes red, the message names the groups, the signals show it and insertion is
allowed; the sequence advances group by group; the bypass, the switch and the setpoint decide whether it enforces; above the
setpoint it allows; saves. `RodWorthMinimizerCcTests` (CC present): the peripheral.
