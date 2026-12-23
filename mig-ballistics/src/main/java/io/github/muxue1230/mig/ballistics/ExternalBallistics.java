package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.math.MigFixedMath;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

/**
 * Pure integer fixed-point 19-point G1 external ballistics engine using RK2 midpoint integration.
 * <p>
 * Substep is {@value #SUBSTEP_DT_MS} ms (2 substeps per 50 ms server tick). Positions are in {@code μm},
 * velocities in {@code mm/s}, and acceleration in {@code mm/s²}.
 */
public final class ExternalBallistics {
    public static final int SUBSTEP_DT_MS = 25;
    public static final int SUBSTEPS_PER_TICK = 2;
    public static final long K_DRAG = 68_416L;

    /**
     * 19-point G1 Mach breakpoints in milli-Mach ({@code 1_000 = Mach 1.0}).
     */
    public static final int[] MACH_MILLI = {
            0, 500, 700, 800, 850, 900, 950, 1_000, 1_050, 1_100,
            1_200, 1_350, 1_500, 1_750, 2_000, 2_500, 3_000, 3_500, 4_000
    };

    /**
     * 19-point G1 drag coefficient table scaled to basis points ({@code 10_000 = 1.0}).
     */
    public static final int[] CD_BP = {
            2_629, 2_030, 2_155, 2_422, 2_700, 3_127, 3_834, 4_805, 5_562, 5_944,
            6_256, 6_197, 5_988, 5_608, 5_280, 4_765, 4_393, 4_112, 3_894
    };

    /**
     * 11-point velocity ratio breakpoints in basis points ({@code 10_000 = 1.0}).
     */
    public static final int[] VEL_RATIO_BP = {
            0, 1_000, 2_000, 3_000, 4_000, 5_000, 6_000, 7_000, 8_000, 9_000, 10_000
    };

    /**
     * 11-point piecewise-linear LUT approximating {@code (v / vRef)^1.42} in basis points.
     */
    public static final int[] POW142_BP = {
            0, 380, 1_017, 1_809, 2_722, 3_737, 4_841, 6_026, 7_284, 8_610, 10_000
    };

    private ExternalBallistics() {}

    /**
     * Immutable fixed-point projectile trajectory state.
     *
     * @param xUm       X position in {@code μm}
     * @param yUm       Y position (vertical) in {@code μm}
     * @param zUm       Z position in {@code μm}
     * @param vxMmS     X velocity in {@code mm/s}
     * @param vyMmS     Y velocity in {@code mm/s}
     * @param vzMmS     Z velocity in {@code mm/s}
     * @param bcMilli   G1 ballistic coefficient in milli-units ({@code 393 = 0.393})
     * @param vRefMmS   reference muzzle velocity for RHA scaling in {@code mm/s}
     * @param rhaRefUm  reference RHA penetration at {@code vRefMmS} in {@code μm}
     * @param elapsedMs total simulated flight time in {@code ms}
     */
    public record ProjectileState(
            long xUm,
            long yUm,
            long zUm,
            int vxMmS,
            int vyMmS,
            int vzMmS,
            int bcMilli,
            int vRefMmS,
            int rhaRefUm,
            long elapsedMs
    ) {
        public ProjectileState {
            if (bcMilli <= 0) throw new IllegalArgumentException("bcMilli must be > 0");
            if (vRefMmS <= 0) throw new IllegalArgumentException("vRefMmS must be > 0");
            if (rhaRefUm < 0) throw new IllegalArgumentException("rhaRefUm must be >= 0");
            if (elapsedMs < 0) throw new IllegalArgumentException("elapsedMs must be >= 0");
        }

        public int speedMmS() {
            return vectorMagnitudeMmS(vxMmS, vyMmS, vzMmS);
        }

        public int horizontalSpeedMmS() {
            long sq = (long) vxMmS * vxMmS + (long) vzMmS * vzMmS;
            return (int) MigFixedMath.isqrt(sq);
        }

        public boolean isSupersonic() {
            return speedMmS() > MigConstants.SPEED_OF_SOUND_MM_S;
        }

        public int instantaneousRhaUm() {
            return ExternalBallistics.instantaneousRhaUm(rhaRefUm, speedMmS(), vRefMmS);
        }
    }

    /**
     * Result of advancing a projectile by one substep or full tick.
     *
     * @param previous        state before the step
     * @param current         state after the step
     * @param segmentLengthUm straight-line displacement length during the step in {@code μm}
     * @param supersonic      true if the projectile is supersonic at the end of the step
     */
    public record BallisticStepResult(
            ProjectileState previous,
            ProjectileState current,
            long segmentLengthUm,
            boolean supersonic
    ) {}

    /**
     * Interpolated trajectory sample at a specified horizontal range.
     *
     * @param rangeUm     horizontal range from origin in {@code μm}
     * @param dropUm      vertical displacement relative to muzzle in {@code μm} (negative = drop)
     * @param velocityMmS projectile speed at {@code rangeUm} in {@code mm/s}
     * @param rhaUm       instantaneous RHA penetration capacity at {@code rangeUm} in {@code μm}
     * @param timeMs      interpolated flight time in {@code ms}
     */
    public record RangeSample(
            long rangeUm,
            long dropUm,
            int velocityMmS,
            int rhaUm,
            int timeMs
    ) {}

    /**
     * Computes integer vector magnitude {@code sqrt(vx^2 + vy^2 + vz^2)} in {@code mm/s}.
     */
    public static int vectorMagnitudeMmS(int vxMmS, int vyMmS, int vzMmS) {
        long sq = (long) vxMmS * vxMmS + (long) vyMmS * vyMmS + (long) vzMmS * vzMmS;
        return (int) MigFixedMath.isqrt(sq);
    }

    /**
     * Looks up G1 drag coefficient in basis points for a given milli-Mach value.
     */
    public static int cdBpForMachMilli(int machMilli) {
        return MigFixedMath.interpolatePiecewise(MACH_MILLI, CD_BP, Math.max(0, machMilli));
    }

    /**
     * Looks up G1 drag coefficient in basis points for a projectile speed in {@code mm/s}.
     */
    public static int cdBpForVelocityMmS(int velocityMmS) {
        int machMilli = (int) FixedMath.mulDiv(Math.max(0, velocityMmS), 1_000L, MigConstants.SPEED_OF_SOUND_MM_S);
        return cdBpForMachMilli(machMilli);
    }

    /**
     * Evaluates {@code (v / vRef)^1.42} in basis points using the 11-point integer LUT.
     * Values above {@code vRef} clamp at {@code 10_000 bp} unless extrapolated? Wait: clamped to {@code [0, 10_000]}
     * per {@code VEL_RATIO_BP} table bounds, or linear above if v > vRef; wait: LUT clamps at [0, 10_000] per
     * {@link MigFixedMath#interpolatePiecewise(int[], int[], int)}.
     */
    public static int pow142Bp(int vMmS, int vRefMmS) {
        if (vRefMmS <= 0) throw new IllegalArgumentException("vRefMmS must be > 0");
        if (vMmS <= 0) return 0;
        int ratioBp = MigFixedMath.clamp((int) FixedMath.mulDiv(vMmS, MigConstants.BP_ONE, vRefMmS), 0, MigConstants.BP_ONE);
        return MigFixedMath.interpolatePiecewise(VEL_RATIO_BP, POW142_BP, ratioBp);
    }

    /**
     * Computes instantaneous RHA penetration in {@code μm}:
     * {@code rha_um = (rhaRef_um * pow142Bp(v_mm, vRef_mm)) / 10_000L}.
     */
    public static int instantaneousRhaUm(int rhaRefUm, int vMmS, int vRefMmS) {
        if (rhaRefUm <= 0 || vMmS <= 0) {
            return 0;
        }
        int factorBp = pow142Bp(vMmS, vRefMmS);
        return (int) FixedMath.mulDiv(rhaRefUm, factorBp, MigConstants.BP_ONE);
    }

    /**
     * Advances a projectile by a single {@value #SUBSTEP_DT_MS} ms RK2 midpoint substep.
     */
    public static BallisticStepResult stepSubstep25ms(ProjectileState state) {
        return stepSubstep(state, SUBSTEP_DT_MS);
    }

    /**
     * Advances a projectile by one 50 ms server tick ({@value #SUBSTEPS_PER_TICK} × {@value #SUBSTEP_DT_MS} ms substeps).
     */
    public static BallisticStepResult stepTick50ms(ProjectileState state) {
        Objects.requireNonNull(state, "state");
        ProjectileState mid = stepSubstep(state, SUBSTEP_DT_MS).current();
        ProjectileState end = stepSubstep(mid, SUBSTEP_DT_MS).current();
        long segLen = displacementUm(state, end);
        return new BallisticStepResult(state, end, segLen, end.isSupersonic());
    }

    private static BallisticStepResult stepSubstep(ProjectileState s, int dtMs) {
        Objects.requireNonNull(s, "state");
        int vx = s.vxMmS();
        int vy = s.vyMmS();
        int vz = s.vzMmS();
        int bc = s.bcMilli();

        long v1 = vectorMagnitudeMmS(vx, vy, vz);
        long ax1 = 0L;
        long ay1 = -MigConstants.GRAVITY_MM_S2;
        long az1 = 0L;
        if (v1 > 0L) {
            int cd1 = cdBpForVelocityMmS((int) v1);
            long f1 = (K_DRAG * cd1 * v1) / 1_000_000L;
            long denom = (long) bc * 1_000_000L;
            ax1 = -((f1 * vx) / denom);
            ay1 = -MigConstants.GRAVITY_MM_S2 - ((f1 * vy) / denom);
            az1 = -((f1 * vz) / denom);
        }

        int mvx = vx + (int) ((ax1 * dtMs) / 2_000L);
        int mvy = vy + (int) ((ay1 * dtMs) / 2_000L);
        int mvz = vz + (int) ((az1 * dtMs) / 2_000L);

        long v2 = vectorMagnitudeMmS(mvx, mvy, mvz);
        long ax2 = 0L;
        long ay2 = -MigConstants.GRAVITY_MM_S2;
        long az2 = 0L;
        if (v2 > 0L) {
            int cd2 = cdBpForVelocityMmS((int) v2);
            long f2 = (K_DRAG * cd2 * v2) / 1_000_000L;
            long denom = (long) bc * 1_000_000L;
            ax2 = -((f2 * mvx) / denom);
            ay2 = -MigConstants.GRAVITY_MM_S2 - ((f2 * mvy) / denom);
            az2 = -((f2 * mvz) / denom);
        }

        long nxUm = s.xUm() + (long) mvx * dtMs;
        long nyUm = s.yUm() + (long) mvy * dtMs;
        long nzUm = s.zUm() + (long) mvz * dtMs;

        int vxNext = vx + (int) ((ax2 * dtMs) / 1_000L);
        int vyNext = vy + (int) ((ay2 * dtMs) / 1_000L);
        int vzNext = vz + (int) ((az2 * dtMs) / 1_000L);

        ProjectileState next = new ProjectileState(
                nxUm, nyUm, nzUm,
                vxNext, vyNext, vzNext,
                bc, s.vRefMmS(), s.rhaRefUm(),
                s.elapsedMs() + dtMs
        );
        long segLen = displacementUm(s, next);
        return new BallisticStepResult(s, next, segLen, next.isSupersonic());
    }

    private static long displacementUm(ProjectileState a, ProjectileState b) {
        long dx = b.xUm() - a.xUm();
        long dy = b.yUm() - a.yUm();
        long dz = b.zUm() - a.zUm();
        // Scale down to mm first if needed to prevent squared overflow for multi-km steps, though 25ms step is <= ~50m
        if (Math.abs(dx) <= 1_000_000_000L && Math.abs(dy) <= 1_000_000_000L && Math.abs(dz) <= 1_000_000_000L) {
            return MigFixedMath.isqrt(dx * dx + dy * dy + dz * dz);
        }
        long dxMm = dx / 1_000L;
        long dyMm = dy / 1_000L;
        long dzMm = dz / 1_000L;
        return MigFixedMath.isqrt(dxMm * dxMm + dyMm * dyMm + dzMm * dzMm) * 1_000L;
    }

    /**
     * Simulates a horizontal shot along {@code +X} from origin {@code (0, 0, 0)} and records
     * interpolated {@link RangeSample} values as each requested {@code targetRangesUm} is crossed.
     */
    public static List<RangeSample> simulateToRanges(
            int muzzleVelocityMmS,
            int bcMilli,
            int vRefMmS,
            int rhaRefUm,
            long... targetRangesUm
    ) {
        if (muzzleVelocityMmS <= 0) throw new IllegalArgumentException("muzzleVelocityMmS must be > 0");
        if (targetRangesUm == null || targetRangesUm.length == 0) {
            return List.of();
        }
        long[] sortedTargets = Arrays.copyOf(targetRangesUm, targetRangesUm.length);
        Arrays.sort(sortedTargets);

        List<RangeSample> samples = new ArrayList<>(sortedTargets.length);
        ProjectileState state = new ProjectileState(
                0L, 0L, 0L,
                muzzleVelocityMmS, 0, 0,
                bcMilli, vRefMmS, rhaRefUm, 0L
        );

        int idx = 0;
        while (idx < sortedTargets.length && sortedTargets[idx] <= 0L) {
            samples.add(new RangeSample(sortedTargets[idx], 0L, muzzleVelocityMmS,
                    instantaneousRhaUm(rhaRefUm, muzzleVelocityMmS, vRefMmS), 0));
            idx++;
        }

        final long maxFlightMs = 30_000L;
        while (idx < sortedTargets.length && state.vxMmS() > 0 && state.elapsedMs() < maxFlightMs) {
            BallisticStepResult step = stepSubstep25ms(state);
            ProjectileState prev = step.previous();
            ProjectileState curr = step.current();
            long dx = curr.xUm() - prev.xUm();
            if (dx <= 0L) {
                break;
            }
            int prevV = prev.speedMmS();
            int currV = curr.speedMmS();
            while (idx < sortedTargets.length && curr.xUm() >= sortedTargets[idx]) {
                long targetX = sortedTargets[idx];
                long offset = targetX - prev.xUm();
                long dropUm = prev.yUm() + FixedMath.mulDiv(curr.yUm() - prev.yUm(), offset, dx);
                int vAtRange = prevV + (int) FixedMath.mulDiv(currV - prevV, offset, dx);
                int timeAtRange = (int) (prev.elapsedMs() + FixedMath.mulDiv(SUBSTEP_DT_MS, offset, dx));
                int rhaAtRange = instantaneousRhaUm(rhaRefUm, vAtRange, vRefMmS);
                samples.add(new RangeSample(targetX, dropUm, vAtRange, rhaAtRange, timeAtRange));
                idx++;
            }
            state = curr;
        }
        return samples;
    }
}
