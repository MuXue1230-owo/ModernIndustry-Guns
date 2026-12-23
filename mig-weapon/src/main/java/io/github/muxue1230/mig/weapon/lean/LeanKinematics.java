package io.github.muxue1230.mig.weapon.lean;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.ballistics.SegmentedHitbox;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;

/**
 * Pure integer lean kinematics and anti-clipping solver.
 * <p>
 * Computes lateral camera/muzzle offset up to {@code ±420_000 μm} ({@code ±0.42 m}) with
 * {@code 18°} roll ({@code 31_416} in {@code 0.01 mrad}) while enforcing a {@code 220_000 μm}
 * ({@code 0.22 m}) capsule radius plus {@code 180_000 μm} ({@code 0.18 m}) wall clearance.
 */
public final class LeanKinematics {
    public static final int MAX_LEAN_OFFSET_UM = MigConstants.LEAN_OFFSET_UM;
    public static final int CAPSULE_RADIUS_UM = MigConstants.LEAN_RADIUS_UM;
    public static final int WALL_CLEARANCE_UM = MigConstants.LEAN_CLEARANCE_UM;
    /** 18 degrees in 0.01 mrad: 18 * 314_159 / 180 = 31_416. */
    public static final int MAX_ROLL_001_MRAD = (int) FixedMath.mulDiv(18L, MigTrigLut.HALF_TURN, 180L);

    private LeanKinematics() {}

    public record LeanPose(
            int requestedLeanBp,
            int clampedLeanBp,
            int lateralOffsetUm,
            int roll001Mrad,
            long eyeXUm,
            long eyeYUm,
            long eyeZUm,
            boolean clipped
    ) {}

    /**
     * Solves anti-clipped lean using distance from player center to the nearest obstructing wall
     * in the lean direction ({@code wallDistanceFromCenterUm}).
     * Enforces {@code CAPSULE_RADIUS_UM (220_000) + WALL_CLEARANCE_UM (180_000) = 400_000 μm} minimum reserve.
     */
    public static LeanPose solveFromCenterWallDistance(
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int targetLeanBp,
            long wallDistanceFromCenterUm
    ) {
        int requested = MigFixedMath.clamp(targetLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        int clamped = SegmentedHitbox.clampLeanBpFromCenterWallDistance(requested, wallDistanceFromCenterUm);
        return buildPose(baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, requested, clamped);
    }

    /**
     * Solves anti-clipped lean using the free travel distance of a sphere cast of radius
     * {@code CAPSULE_RADIUS_UM (220_000 μm)}, reserving {@code WALL_CLEARANCE_UM (180_000 μm)}.
     */
    public static LeanPose solveFromSphereCast(
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int targetLeanBp,
            long sphereTravelUm
    ) {
        int requested = MigFixedMath.clamp(targetLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        int clamped = SegmentedHitbox.clampLeanBpFromSphereCast(requested, sphereTravelUm);
        return buildPose(baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, requested, clamped);
    }

    /**
     * Smoothly steps {@code currentLeanBp} toward {@code targetLeanBp} by at most {@code maxStepBp} per tick.
     */
    public static int stepLeanBp(int currentLeanBp, int targetLeanBp, int maxStepBp) {
        int clampedTarget = MigFixedMath.clamp(targetLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        if (maxStepBp <= 0) {
            return MigFixedMath.clamp(currentLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        }
        int delta = clampedTarget - currentLeanBp;
        if (Math.abs(delta) <= maxStepBp) {
            return clampedTarget;
        }
        return currentLeanBp + (delta > 0 ? maxStepBp : -maxStepBp);
    }

    /**
     * Builds the matching segmented biped hitbox for the leaned player.
     */
    public static SegmentedHitbox.BipedHitbox computeBipedHitbox(
            long feetXUm,
            long feetYUm,
            long feetZUm,
            int yaw001Mrad,
            int clampedLeanBp,
            boolean crouched
    ) {
        return SegmentedHitbox.BipedHitbox.forBipedYaw(feetXUm, feetYUm, feetZUm, yaw001Mrad, clampedLeanBp, crouched);
    }

    private static LeanPose buildPose(
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int requested,
            int clamped
    ) {
        int lateralOffsetUm = SegmentedHitbox.leanOffsetUm(clamped);
        int roll001Mrad = (int) FixedMath.mulDiv(MAX_ROLL_001_MRAD, clamped, MigConstants.BP_ONE);

        // Minecraft convention: yaw=0 looks +Z (South), right vector is (-cos(yaw), 0, -sin(yaw))
        int rightXMicro = -MigTrigLut.cosMicro(yaw001Mrad);
        int rightZMicro = -MigTrigLut.sinMicro(yaw001Mrad);

        long shiftX = FixedMath.mulDiv(lateralOffsetUm, rightXMicro, MigTrigLut.MICRO_SCALE);
        long shiftZ = FixedMath.mulDiv(lateralOffsetUm, rightZMicro, MigTrigLut.MICRO_SCALE);

        // Subtle vertical arc dip (~3 cm at full lean) via integer quadratic: dip = 30_000 * lean^2 / BP_ONE^2
        long absLean = Math.abs(clamped);
        long dipUm = FixedMath.mulDiv(30_000L, absLean * absLean, (long) MigConstants.BP_ONE * MigConstants.BP_ONE);

        boolean clipped = Math.abs(clamped) < Math.abs(requested);
        return new LeanPose(
                requested,
                clamped,
                lateralOffsetUm,
                roll001Mrad,
                baseEyeXUm + shiftX,
                baseEyeYUm - dipUm,
                baseEyeZUm + shiftZ,
                clipped
        );
    }
}
