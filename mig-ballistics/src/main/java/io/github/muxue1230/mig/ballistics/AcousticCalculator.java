package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.math.MigFixedMath;

/**
 * Pure integer fixed-point acoustic propagation calculator.
 * <p>
 * Separates instantaneous supersonic Mach crack ({@code v > 340_300 mm/s}) from delayed
 * muzzle report ({@code delayTicks = (distance_um * 20L) / 340_300_000L}, equivalently
 * {@code (distance_mm * 20L) / 340_300L}).
 */
public final class AcousticCalculator {
    /** Speed of sound in {@code μm/s} ({@code 340.3 m/s = 340_300_000 μm/s}). */
    public static final long SPEED_OF_SOUND_UM_S = (long) MigConstants.SPEED_OF_SOUND_MM_S * 1_000L;

    private AcousticCalculator() {}

    /**
     * Summary of acoustic events for a listener relative to a shot/segment.
     *
     * @param supersonicCrack           true if projectile speed exceeds {@code 340_300 mm/s}
     * @param supersonicCrackDelayTicks arrival delay of supersonic crack in ticks (0 when supersonic)
     * @param muzzleReportDelayTicks    arrival delay of subsonic acoustic muzzle report in ticks
     * @param distanceUm                3D Euclidean distance from muzzle to listener in {@code μm}
     */
    public record AcousticReport(
            boolean supersonicCrack,
            int supersonicCrackDelayTicks,
            int muzzleReportDelayTicks,
            long distanceUm
    ) {}

    /**
     * Returns {@code true} if the projectile velocity exceeds Mach 1 ({@code 340_300 mm/s}).
     */
    public static boolean isSupersonic(int velocityMmS) {
        return velocityMmS > MigConstants.SPEED_OF_SOUND_MM_S;
    }

    /**
     * Computes integer 3D Euclidean distance in {@code μm} without intermediate overflow.
     */
    public static long distanceUm(long dxUm, long dyUm, long dzUm) {
        long ax = dxUm == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(dxUm);
        long ay = dyUm == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(dyUm);
        long az = dzUm == Long.MIN_VALUE ? Long.MAX_VALUE : Math.abs(dzUm);
        long max = Math.max(ax, Math.max(ay, az));
        if (max == 0L) {
            return 0L;
        }
        if (max <= 1_000_000_000L) {
            return MigFixedMath.isqrt(ax * ax + ay * ay + az * az);
        }
        long sx = ax / 1_000L;
        long sy = ay / 1_000L;
        long sz = az / 1_000L;
        return MigFixedMath.isqrt(sx * sx + sy * sy + sz * sz) * 1_000L;
    }

    /**
     * Computes delayed muzzle report arrival in server ticks from a distance in {@code μm}:
     * {@code delayTicks = (distance_um * 20L) / 340_300_000L}.
     */
    public static int muzzleReportDelayTicksFromUm(long distanceUm) {
        if (distanceUm <= 0L) {
            return 0;
        }
        return (int) ((distanceUm * MigConstants.TICKS_PER_SECOND) / SPEED_OF_SOUND_UM_S);
    }

    /**
     * Computes delayed muzzle report arrival in server ticks from a distance in {@code mm}:
     * {@code delayTicks = (distance_mm * 20L) / 340_300L}.
     */
    public static int muzzleReportDelayTicksFromMm(long distanceMm) {
        if (distanceMm <= 0L) {
            return 0;
        }
        return (int) ((distanceMm * MigConstants.TICKS_PER_SECOND) / MigConstants.SPEED_OF_SOUND_MM_S);
    }

    /**
     * Computes delayed muzzle report arrival in server ticks between two 3D points in {@code μm}.
     */
    public static int muzzleReportDelayTicks(
            long sourceXUm, long sourceYUm, long sourceZUm,
            long listenerXUm, long listenerYUm, long listenerZUm
    ) {
        long distUm = distanceUm(listenerXUm - sourceXUm, listenerYUm - sourceYUm, listenerZUm - sourceZUm);
        return muzzleReportDelayTicksFromUm(distUm);
    }

    /**
     * Evaluates both supersonic crack and delayed muzzle report for a shot and listener.
     */
    public static AcousticReport evaluate(
            int projectileVelocityMmS,
            long sourceXUm, long sourceYUm, long sourceZUm,
            long listenerXUm, long listenerYUm, long listenerZUm
    ) {
        long distUm = distanceUm(listenerXUm - sourceXUm, listenerYUm - sourceYUm, listenerZUm - sourceZUm);
        boolean supersonic = isSupersonic(projectileVelocityMmS);
        int reportTicks = muzzleReportDelayTicksFromUm(distUm);
        return new AcousticReport(supersonic, 0, reportTicks, distUm);
    }
}
