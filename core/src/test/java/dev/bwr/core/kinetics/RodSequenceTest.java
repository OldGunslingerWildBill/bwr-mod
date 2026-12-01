package dev.bwr.core.kinetics;

import dev.bwr.core.Check;

import java.util.Arrays;

/** The programmed rod sequence: groups by checkerboard parity, withdrawn A1, A2, B1, B2, and only withdrawals are ever refused. */
public final class RodSequenceTest {

    private RodSequenceTest() {
    }

    /** A 6 x 6 grid of rods, rod = row * 6 + col. */
    private static RodSequence grid() {
        int[] col = new int[36];
        int[] row = new int[36];
        for (int r = 0; r < 36; r++) {
            col[r] = r % 6;
            row[r] = r / 6;
        }
        return new RodSequence(col, row);
    }

    private static int[] inserted() {
        return new int[36];
    }

    private static int rodIn(RodSequence s, RodSequence.Group g) {
        for (int r = 0; r < s.rodCount(); r++) {
            if (s.groupOfRod(r) == g) {
                return r;
            }
        }
        throw new AssertionError("no rod in " + g);
    }

    public static void test01_groupsAreACheckerboardOfFourEqualSets() {
        Check.isTrue(RodSequence.groupOf(0, 0) == RodSequence.Group.A1 && RodSequence.groupOf(1, 1) == RodSequence.Group.A2
                && RodSequence.groupOf(0, 1) == RodSequence.Group.B1 && RodSequence.groupOf(1, 0) == RodSequence.Group.B2,
                "the parity table");
        RodSequence s = grid();
        int[] count = new int[4];
        for (int r = 0; r < 36; r++) {
            count[s.groupOfRod(r).ordinal()]++;
            // A1 and A2 are the even half of the checkerboard, B1 and B2 the odd half.
            int c = r % 6;
            int w = r / 6;
            boolean aHalf = s.groupOfRod(r) == RodSequence.Group.A1 || s.groupOfRod(r) == RodSequence.Group.A2;
            Check.isTrue(aHalf == (((c + w) & 1) == 0), "A groups are the even checkerboard half");
        }
        Check.isTrue(Arrays.equals(count, new int[] {9, 9, 9, 9}), "four equal groups: " + Arrays.toString(count));
    }

    public static void test02_theSequenceGoesA1A2B1B2() {
        RodSequence s = grid();
        int[] n = inserted();
        int a1 = rodIn(s, RodSequence.Group.A1);
        int a2 = rodIn(s, RodSequence.Group.A2);
        int b1 = rodIn(s, RodSequence.Group.B1);
        int b2 = rodIn(s, RodSequence.Group.B2);
        Check.isTrue(s.checkWithdrawal(a1, n, 24).allowed(), "A1 first, any way out");
        RodSequence.Verdict v = s.checkWithdrawal(a2, n, 1);
        Check.isTrue(!v.allowed() && v.refusal() == RodSequence.Refusal.EARLIER_GROUP_NOT_OUT && v.blockingGroup() == RodSequence.Group.A1,
                "A2 waits for A1: " + v);
        Check.isTrue(!s.checkWithdrawal(b1, n, 1).allowed() && !s.checkWithdrawal(b2, n, 1).allowed(), "B1 and B2 wait too");
        for (int r = 0; r < 36; r++) {
            if (s.groupOfRod(r) == RodSequence.Group.A1) {
                n[r] = 24;
            }
        }
        Check.isTrue(s.checkWithdrawal(a2, n, 12).allowed(), "A1 all out: A2 may go");
        Check.isTrue(!s.checkWithdrawal(b1, n, 1).allowed(), "but B1 still waits for A2");
        for (int r = 0; r < 36; r++) {
            if (s.groupOfRod(r) == RodSequence.Group.A2) {
                n[r] = 24;
            }
        }
        Check.isTrue(s.checkWithdrawal(b1, n, 5).allowed() && !s.checkWithdrawal(b2, n, 5).allowed(), "B1 then B2");
        for (int r = 0; r < 36; r++) {
            if (s.groupOfRod(r) == RodSequence.Group.B1) {
                n[r] = 24;
            }
        }
        Check.isTrue(s.checkWithdrawal(b2, n, 24).allowed(), "B2 last");
    }

    public static void test03_aLaterGroupOutOfTheCoreBlocksAnEarlierOne() {
        RodSequence s = grid();
        int[] n = inserted();
        int b2 = rodIn(s, RodSequence.Group.B2);
        int a1 = rodIn(s, RodSequence.Group.A1);
        n[b2] = 3;
        RodSequence.Verdict v = s.checkWithdrawal(a1, n, 2);
        Check.isTrue(!v.allowed() && v.refusal() == RodSequence.Refusal.LATER_GROUP_NOT_IN && v.blockingRod() == b2, "later group out: " + v);
    }

    public static void test04_onlyWithdrawalsAreEverRefused() {
        RodSequence s = grid();
        int[] n = new int[36];
        Arrays.fill(n, 10);
        for (int r = 0; r < 36; r++) {
            Check.isTrue(s.checkWithdrawal(r, n, 9).allowed(), "insertion by a notch is allowed for rod " + r);
            Check.isTrue(s.checkWithdrawal(r, n, 0).allowed(), "full insertion is allowed for rod " + r);
            Check.isTrue(s.checkWithdrawal(r, n, 10).allowed(), "no movement is allowed for rod " + r);
        }
    }

    public static void test05_aWholeSequenceCanBeWalked() {
        RodSequence s = grid();
        int[] n = inserted();
        for (RodSequence.Group g : RodSequence.Group.values()) {
            for (int r = 0; r < 36; r++) {
                if (s.groupOfRod(r) == g) {
                    for (int target = 1; target <= 24; target++) {
                        Check.isTrue(s.checkWithdrawal(r, n, target).allowed(), "rod " + r + " of " + g + " to " + target);
                        n[r] = target;
                    }
                }
            }
        }
        for (int r = 0; r < 36; r++) {
            Check.exactly(24, n[r], "every rod ends fully out");
        }
    }
}
