package io.github.muxue1230.mig.core.math;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;

/**
 * Fixed-point integer arithmetic utilities delegating overflow-safe operations to {@link FixedMath}.
 */
public final class MigFixedMath {
    private MigFixedMath() {}

    public static long add(long a, long b) {
        return FixedMath.add(a, b);
    }

    public static long sub(long a, long b) {
        return FixedMath.sub(a, b);
    }

    public static long mul(long a, long b) {
        return FixedMath.mul(a, b);
    }

    public static long mulDiv(long a, long b, long c) {
        return FixedMath.mulDiv(a, b, c);
    }

    public static int toInt(long v) {
        return FixedMath.toInt(v);
    }

    public static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }

    public static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    /**
     * Applies a basis-points multiplier ({@code 10_000 == 1.0}) with 128-bit intermediate precision.
     */
    public static long applyBp(long value, int bp) {
        return FixedMath.mulDiv(value, bp, MigConstants.BP_ONE);
    }

    /**
     * Linearly interpolates between {@code a} and {@code b} by {@code tBp} in basis points.
     */
    public static long lerpBp(long a, long b, int tBp) {
        return add(a, FixedMath.mulDiv(sub(b, a), tBp, MigConstants.BP_ONE));
    }

    /**
     * Exact floor integer square root for all non-negative {@code long} values.
     */
    public static long isqrt(long x) {
        if (x < 0) {
            throw new IllegalArgumentException("isqrt requires non-negative input, got: " + x);
        }
        if (x < 2) {
            return x;
        }
        long res = 0L;
        long bit = 1L << 62;
        while (bit > x) {
            bit >>>= 2;
        }
        while (bit != 0L) {
            long trial = res + bit;
            if (x >= trial) {
                x -= trial;
                res = (res >>> 1) + bit;
            } else {
                res >>>= 1;
            }
            bit >>>= 2;
        }
        return res;
    }

    /**
     * Piecewise-linear integer interpolation over sorted monotonic {@code xs}.
     */
    public static int interpolatePiecewise(int[] xs, int[] ys, int x) {
        if (xs.length == 0 || xs.length != ys.length) {
            throw new IllegalArgumentException("Invalid LUT arrays");
        }
        if (x <= xs[0]) {
            return ys[0];
        }
        int last = xs.length - 1;
        if (x >= xs[last]) {
            return ys[last];
        }
        for (int i = 0; i < last; i++) {
            int x0 = xs[i];
            int x1 = xs[i + 1];
            if (x <= x1) {
                int dx = x1 - x0;
                if (dx <= 0) {
                    return ys[i];
                }
                int dy = ys[i + 1] - ys[i];
                return ys[i] + (int) FixedMath.mulDiv(dy, x - x0, dx);
            }
        }
        return ys[last];
    }
}
