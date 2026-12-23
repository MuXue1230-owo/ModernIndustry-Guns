package io.github.muxue1230.mig.core.math;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mi.api.unit.FixedMath;

/**
 * Pure integer trigonometric lookup tables in {@code 0.01 mrad} angular units.
 * <p>
 * Quarter-wave sine table has {@value #SIN_TABLE_SIZE} intervals (1025 entries) scaled to
 * {@code [-1_000_000, +1_000_000]} micro-units for sub-centimeter ballistic precision over 1 km.
 * {@code atan2_001Mrad} uses a 256-interval integer {@code atan} LUT over {@code [0, 1]}.
 */
public final class MigTrigLut {
    public static final int MICRO_SCALE = 1_000_000;
    public static final int SIN_TABLE_SIZE = 1024;
    public static final int ATAN_TABLE_SIZE = 256;

    public static final int QUARTER_TURN = 157_080; // pi/2 in 0.01 mrad
    public static final int HALF_TURN = 314_159;    // pi in 0.01 mrad
    public static final int THREE_QUARTER_TURN = 471_239;
    public static final int FULL_TURN = MigConstants.TWO_PI_001_MRAD; // 628_319

    private static final int[] QUARTER_SIN_MICRO = new int[SIN_TABLE_SIZE + 1];
    private static final int[] ATAN_001_MRAD = new int[ATAN_TABLE_SIZE + 1];

    static {
        for (int i = 0; i <= SIN_TABLE_SIZE; i++) {
            double rad = (Math.PI * 0.5 * i) / SIN_TABLE_SIZE;
            QUARTER_SIN_MICRO[i] = (int) Math.round(Math.sin(rad) * MICRO_SCALE);
        }
        QUARTER_SIN_MICRO[0] = 0;
        QUARTER_SIN_MICRO[SIN_TABLE_SIZE] = MICRO_SCALE;

        for (int i = 0; i <= ATAN_TABLE_SIZE; i++) {
            double ratio = (double) i / ATAN_TABLE_SIZE;
            ATAN_001_MRAD[i] = (int) Math.round(Math.atan(ratio) * MigConstants.RADIAN_001_MRAD);
        }
        ATAN_001_MRAD[0] = 0;
        ATAN_001_MRAD[ATAN_TABLE_SIZE] = 78_540; // pi/4 in 0.01 mrad
    }

    private MigTrigLut() {}

    /**
     * Normalized angle in {@code [0, FULL_TURN)}.
     */
    public static int normalizePositive(int angle001Mrad) {
        int a = angle001Mrad % FULL_TURN;
        return a < 0 ? a + FULL_TURN : a;
    }

    /**
     * Sine in {@code [-1_000_000, +1_000_000]} micro-units.
     */
    public static int sinMicro(int angle001Mrad) {
        int a = normalizePositive(angle001Mrad);
        if (a <= QUARTER_TURN) {
            return evalQuarterSin(a);
        } else if (a <= HALF_TURN) {
            return evalQuarterSin(HALF_TURN - a);
        } else if (a <= THREE_QUARTER_TURN) {
            return -evalQuarterSin(a - HALF_TURN);
        } else {
            return -evalQuarterSin(FULL_TURN - a);
        }
    }

    /**
     * Cosine in {@code [-1_000_000, +1_000_000]} micro-units.
     */
    public static int cosMicro(int angle001Mrad) {
        int a = normalizePositive(angle001Mrad);
        if (a <= QUARTER_TURN) {
            return evalQuarterSin(QUARTER_TURN - a);
        } else if (a <= HALF_TURN) {
            return -evalQuarterSin(a - QUARTER_TURN);
        } else if (a <= THREE_QUARTER_TURN) {
            return -evalQuarterSin(THREE_QUARTER_TURN - a);
        } else {
            return evalQuarterSin(a - THREE_QUARTER_TURN);
        }
    }

    private static int evalQuarterSin(int q) {
        if (q <= 0) return 0;
        if (q >= QUARTER_TURN) return QUARTER_SIN_MICRO[SIN_TABLE_SIZE];
        long scaled = (long) q * SIN_TABLE_SIZE;
        int idx = (int) (scaled / QUARTER_TURN);
        int rem = (int) (scaled % QUARTER_TURN);
        if (idx >= SIN_TABLE_SIZE) {
            return QUARTER_SIN_MICRO[SIN_TABLE_SIZE];
        }
        int y0 = QUARTER_SIN_MICRO[idx];
        int y1 = QUARTER_SIN_MICRO[idx + 1];
        return y0 + (int) (((long) (y1 - y0) * rem + (QUARTER_TURN / 2)) / QUARTER_TURN);
    }

    /**
     * Sine in basis points {@code [-10_000, +10_000]}.
     */
    public static int sinBp(int angle001Mrad) {
        int micro = sinMicro(angle001Mrad);
        return micro >= 0 ? (micro + 50) / 100 : (micro - 50) / 100;
    }

    /**
     * Cosine in basis points {@code [-10_000, +10_000]}.
     */
    public static int cosBp(int angle001Mrad) {
        int micro = cosMicro(angle001Mrad);
        return micro >= 0 ? (micro + 50) / 100 : (micro - 50) / 100;
    }

    /**
     * Pure integer {@code atan2(dy, dx)} returning angle in {@code [-HALF_TURN, +HALF_TURN]} ({@code 0.01 mrad}).
     */
    public static int atan2_001Mrad(long dy, long dx) {
        if (dx == 0L && dy == 0L) {
            return 0;
        }
        long absX = dx == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(dx);
        long absY = dy == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(dy);

        boolean swapped = absY > absX;
        long major = swapped ? absY : absX;
        long minor = swapped ? absX : absY;

        int firstOctant;
        if (minor == 0L) {
            firstOctant = 0;
        } else if (minor == major) {
            firstOctant = ATAN_001_MRAD[ATAN_TABLE_SIZE];
        } else {
            long num = FixedMath.mulDiv(minor, (long) ATAN_TABLE_SIZE * 1024L, major);
            int idx = (int) (num / 1024L);
            int rem = (int) (num % 1024L);
            if (idx >= ATAN_TABLE_SIZE) {
                firstOctant = ATAN_001_MRAD[ATAN_TABLE_SIZE];
            } else {
                int y0 = ATAN_001_MRAD[idx];
                int y1 = ATAN_001_MRAD[idx + 1];
                firstOctant = y0 + (int) (((long) (y1 - y0) * rem + 512L) / 1024L);
            }
        }

        int q1 = swapped ? (QUARTER_TURN - firstOctant) : firstOctant;
        if (dx >= 0) {
            return dy >= 0 ? q1 : -q1;
        } else {
            return dy >= 0 ? (HALF_TURN - q1) : -(HALF_TURN - q1);
        }
    }
}
