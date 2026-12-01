package dev.bwr.core.kinetics;

/**
 * The programmed rod sequence a rod worth minimizer enforces: a simple Banked Position Withdrawal Sequence style
 * checkerboard. Pure rules, no Minecraft, and nothing in here moves a rod: it only answers whether a withdrawal fits.
 *
 * <h2>Groups</h2>
 * The rods sit on the display grid of {@code CoreRodMap} (column from the west, row from the north, both counted from the
 * first rod of the bounding box). A rod's group comes from the parity of its column and row:
 * <pre>
 *             column even   column odd
 *   row even      A1            B2
 *   row odd       B1            A2
 * </pre>
 * {@code A1} and {@code A2} are one half of the checkerboard (column plus row even) and {@code B1} and {@code B2} the
 * other half. The groups are withdrawn in the order <b>A1, A2, B1, B2</b>. A group is pulled to full out before the next
 * one starts, rods inside a group in any order; a rod is never withdrawn while a group after it is out of the core, and
 * never before the groups ahead of it are fully out. Spreading the withdrawal over a checkerboard keeps every withdrawn
 * rod surrounded by inserted ones, so no single rod can be worth much: that is the point of the real sequence, which
 * limits the worth of a dropped rod.
 *
 * <p>Only a <i>withdrawal</i> is ever refused. Inserting a rod, and scram, are always allowed.
 */
public final class RodSequence {

    /** The four groups in withdrawal order. */
    public enum Group {
        A1, A2, B1, B2
    }

    /** Why a withdrawal was refused. */
    public enum Refusal {
        /** A group ahead of this rod's is not yet fully withdrawn. */
        EARLIER_GROUP_NOT_OUT,
        /** A group after this rod's has a rod out of the core. */
        LATER_GROUP_NOT_IN
    }

    /**
     * The outcome of a check.
     *
     * @param allowed       whether the withdrawal fits the sequence
     * @param refusal       why not, or null when allowed
     * @param rod           the rod that was asked about, 0 based
     * @param group         its group
     * @param blockingRod   the rod that breaks the sequence, or -1
     * @param blockingGroup its group, or null
     */
    public record Verdict(boolean allowed, Refusal refusal, int rod, Group group, int blockingRod, Group blockingGroup) {
        public static Verdict ok(int rod, Group group) {
            return new Verdict(true, null, rod, group, -1, null);
        }
    }

    private final int[] groupOfRod;

    /** Builds the sequence for rods at the given display-grid cells, one entry per rod in rod order. */
    public RodSequence(int[] col, int[] row) {
        if (col.length != row.length) {
            throw new IllegalArgumentException("col and row must have one entry per rod");
        }
        groupOfRod = new int[col.length];
        for (int rod = 0; rod < col.length; rod++) {
            groupOfRod[rod] = groupOf(col[rod], row[rod]).ordinal();
        }
    }

    /** The group of a rod at a display-grid cell. */
    public static Group groupOf(int col, int row) {
        boolean colOdd = (col & 1) != 0;
        boolean rowOdd = (row & 1) != 0;
        if (!colOdd) {
            return rowOdd ? Group.B1 : Group.A1;
        }
        return rowOdd ? Group.A2 : Group.B2;
    }

    public int rodCount() {
        return groupOfRod.length;
    }

    public Group groupOfRod(int rod) {
        return Group.values()[groupOfRod[rod]];
    }

    /**
     * Whether withdrawing {@code rod} to {@code targetNotch} fits the sequence, given where every rod is demanded to be
     * ({@code notches}, notch index 0 inserted to 24 fully withdrawn). A target at or below the rod's present notch is
     * not a withdrawal and is always allowed.
     */
    public Verdict checkWithdrawal(int rod, int[] notches, int targetNotch) {
        Group group = groupOfRod(rod);
        if (targetNotch <= notches[rod]) {
            return Verdict.ok(rod, group);
        }
        int mine = groupOfRod[rod];
        for (int r = 0; r < groupOfRod.length && r < notches.length; r++) {
            if (groupOfRod[r] < mine && notches[r] < RodWorth.NOTCH_INDEX_FULLY_WITHDRAWN) {
                return new Verdict(false, Refusal.EARLIER_GROUP_NOT_OUT, rod, group, r, groupOfRod(r));
            }
        }
        for (int r = 0; r < groupOfRod.length && r < notches.length; r++) {
            if (groupOfRod[r] > mine && notches[r] > RodWorth.NOTCH_INDEX_FULLY_INSERTED) {
                return new Verdict(false, Refusal.LATER_GROUP_NOT_IN, rod, group, r, groupOfRod(r));
            }
        }
        return Verdict.ok(rod, group);
    }
}
