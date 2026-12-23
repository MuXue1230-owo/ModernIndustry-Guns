package io.github.muxue1230.mig.core;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MigFixedMathAndTrigTest {
    @Test
    void isqrtExactFloorValues() {
        assertEquals(0L, MigFixedMath.isqrt(0L));
        assertEquals(1L, MigFixedMath.isqrt(1L));
        assertEquals(1L, MigFixedMath.isqrt(3L));
        assertEquals(2L, MigFixedMath.isqrt(4L));
        assertEquals(1000L, MigFixedMath.isqrt(1_000_000L));
        assertEquals(3_037_000_499L, MigFixedMath.isqrt(Long.MAX_VALUE));
        assertThrows(IllegalArgumentException.class, () -> MigFixedMath.isqrt(-1L));
    }

    @Test
    void applyBpAndPiecewiseLut() {
        assertEquals(700L, MigFixedMath.applyBp(1000L, 7000));
        assertEquals(5_000_000_000_000L, MigFixedMath.applyBp(10_000_000_000_000L, 5000));

        int[] xs = {5000, 10000, 15000};
        int[] ys = {8675, 10000, 10867};
        assertEquals(8675, MigFixedMath.interpolatePiecewise(xs, ys, 3000));
        assertEquals(10000, MigFixedMath.interpolatePiecewise(xs, ys, 10000));
        assertEquals(10867, MigFixedMath.interpolatePiecewise(xs, ys, 20000));
        assertEquals(9337, MigFixedMath.interpolatePiecewise(xs, ys, 7500));
    }

    @Test
    void trigLutCardinalAndPythagoreanAccuracy() {
        assertEquals(0, MigTrigLut.sinMicro(0));
        assertEquals(1_000_000, MigTrigLut.cosMicro(0));
        assertEquals(1_000_000, MigTrigLut.sinMicro(MigTrigLut.QUARTER_TURN));
        assertEquals(0, MigTrigLut.cosMicro(MigTrigLut.QUARTER_TURN));
        assertEquals(0, MigTrigLut.sinMicro(MigTrigLut.HALF_TURN));
        assertEquals(-1_000_000, MigTrigLut.cosMicro(MigTrigLut.HALF_TURN));
        assertEquals(-1_000_000, MigTrigLut.sinMicro(MigTrigLut.THREE_QUARTER_TURN));
        assertEquals(0, MigTrigLut.cosMicro(MigTrigLut.THREE_QUARTER_TURN));
        assertEquals(-1_000_000, MigTrigLut.sinMicro(-MigTrigLut.QUARTER_TURN));

        for (int deg = -180; deg <= 180; deg += 5) {
            double rad = Math.toRadians(deg);
            int angle = (int) Math.round(rad * MigConstants.RADIAN_001_MRAD);
            long s = MigTrigLut.sinMicro(angle);
            long c = MigTrigLut.cosMicro(angle);
            assertTrue(Math.abs(s - Math.round(Math.sin(rad) * 1_000_000.0)) <= 10,
                    "sinMicro error > 1e-5 at " + deg + " deg: s=" + s);
            assertTrue(Math.abs(c - Math.round(Math.cos(rad) * 1_000_000.0)) <= 10,
                    "cosMicro error > 1e-5 at " + deg + " deg: c=" + c);
            long r2 = s * s + c * c;
            assertTrue(Math.abs(r2 - 1_000_000_000_000L) < 20_000_000L,
                    "Pythagorean error too large at " + deg + " deg: r2=" + r2);
        }
    }

    @Test
    void atan2AccuracyAcrossAllOctants() {
        for (int deg = -175; deg <= 175; deg += 10) {
            double rad = Math.toRadians(deg);
            long dx = Math.round(Math.cos(rad) * 100_000.0);
            long dy = Math.round(Math.sin(rad) * 100_000.0);
            int expected = (int) Math.round(rad * MigConstants.RADIAN_001_MRAD);
            int actual = MigTrigLut.atan2_001Mrad(dy, dx);
            assertTrue(Math.abs(actual - expected) <= 5,
                    "atan2 mismatch at " + deg + " deg: expected=" + expected + " actual=" + actual);
        }
        assertEquals(0, MigTrigLut.atan2_001Mrad(0, 0));
        assertEquals(MigTrigLut.QUARTER_TURN, MigTrigLut.atan2_001Mrad(1000, 0));
        assertEquals(-MigTrigLut.QUARTER_TURN, MigTrigLut.atan2_001Mrad(-1000, 0));
    }
}
