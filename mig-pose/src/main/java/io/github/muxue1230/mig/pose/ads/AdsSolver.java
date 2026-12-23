package io.github.muxue1230.mig.pose.ads;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.pose.hierarchy.Transform6D;
import io.github.muxue1230.mig.weapon.lean.LeanKinematics;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Aim-down-sights (ADS), eye-relief, FOV magnification, breath-hold sway, stencil mask radius,
 * and {@link LeanKinematics}-aligned camera/weapon transform solver.
 */
public final class AdsSolver {
    public static final float DEFAULT_EYE_RELIEF_M = 0.075f;
    public static final float DEFAULT_BASE_FOV_DEG = 70.0f;
    public static final float MAX_LEAN_OFFSET_M = MigConstants.LEAN_OFFSET_UM * 1e-6f;
    public static final float MAX_LEAN_ROLL_DEG = 18.0f;

    public static final float DEFAULT_HIPFIRE_X = 0.16f;
    public static final float DEFAULT_HIPFIRE_Y = -0.10f;
    public static final float DEFAULT_HIPFIRE_Z = -0.25f;

    public static final float DEFAULT_RETICLE_DATUM_X = 0.0f;
    public static final float DEFAULT_RETICLE_DATUM_Y = 0.09f;
    public static final float DEFAULT_RETICLE_DATUM_Z = 0.0f;

    public static final float NOMINAL_STENCIL_RADIUS = 0.38f;
    public static final float EYE_BOX_TOLERANCE_M = 0.045f;

    private AdsSolver() {}

    public record AdsInput(
            @Nullable WeaponSpec weapon,
            @Nullable OpticSpec optic,
            OpticStateData opticState,
            LeanKinematics.LeanPose leanPose,
            float adsProgress,
            float baseFovDeg,
            boolean breathHold,
            float reticleDatumX,
            float reticleDatumY,
            float reticleDatumZ,
            float hipfireOffsetX,
            float hipfireOffsetY,
            float hipfireOffsetZ,
            float actualEyeReliefDeltaM
    ) {
        public AdsInput {
            Objects.requireNonNull(opticState, "opticState");
            Objects.requireNonNull(leanPose, "leanPose");
            adsProgress = clamp01(adsProgress);
            if (baseFovDeg <= 1f || baseFovDeg >= 179f) {
                baseFovDeg = DEFAULT_BASE_FOV_DEG;
            }
        }

        public static AdsInput of(
                @Nullable WeaponSpec weapon,
                @Nullable OpticSpec optic,
                OpticStateData opticState,
                LeanKinematics.LeanPose leanPose,
                float adsProgress,
                float baseFovDeg,
                boolean breathHold
        ) {
            return new AdsInput(
                    weapon, optic, opticState, leanPose, adsProgress, baseFovDeg, breathHold,
                    DEFAULT_RETICLE_DATUM_X, DEFAULT_RETICLE_DATUM_Y, DEFAULT_RETICLE_DATUM_Z,
                    DEFAULT_HIPFIRE_X, DEFAULT_HIPFIRE_Y, DEFAULT_HIPFIRE_Z,
                    0f
            );
        }
    }

    public record AdsResult(
            float adsProgress,
            float smoothAds,
            float eyeReliefM,
            float magnification,
            float effectiveMagnification,
            float effectiveFovDeg,
            float scopeFovDeg,
            Transform6D weaponAlignTransform,
            float cameraLeanX,
            float cameraLeanDipY,
            float cameraLeanRollDeg,
            Transform6D weaponLeanTransform,
            float swayScale,
            float stencilMaskRadius,
            boolean thermalActive,
            float zeroElevationDeg
    ) {}

    /**
     * Convenience bridge to {@link LeanKinematics#solveFromCenterWallDistance} enforcing
     * {@code ±0.42 m} offset, {@code 0.22 m} anti-clipping radius, and {@code 0.18 m} clearance.
     */
    public static LeanKinematics.LeanPose solveLeanFromWallDistance(
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int targetLeanBp,
            long wallDistanceFromCenterUm
    ) {
        return LeanKinematics.solveFromCenterWallDistance(
                baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, targetLeanBp, wallDistanceFromCenterUm
        );
    }

    /**
     * Convenience bridge to {@link LeanKinematics#solveFromSphereCast}.
     */
    public static LeanKinematics.LeanPose solveLeanFromSphereCast(
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int targetLeanBp,
            long sphereTravelUm
    ) {
        return LeanKinematics.solveFromSphereCast(
                baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, targetLeanBp, sphereTravelUm
        );
    }

    public static AdsResult solve(AdsInput input) {
        Objects.requireNonNull(input, "input");

        float ads = clamp01(input.adsProgress());
        float smoothAds = ads * ads * (3f - 2f * ads);

        OpticSpec optic = input.optic();
        OpticStateData opticState = input.opticState();

        float eyeReliefM = optic != null
                ? optic.eyeReliefUm() * 1e-6f
                : DEFAULT_EYE_RELIEF_M;

        float magnification = 1.0f;
        if (optic != null) {
            List<Integer> steps = optic.magnificationStepsBp();
            int idx = Math.max(0, Math.min(steps.size() - 1, opticState.zoomIndex()));
            magnification = Math.max(1.0f, steps.get(idx) / (float) MigConstants.BP_ONE);
        }

        float effectiveMag = 1.0f + (magnification - 1.0f) * smoothAds;
        float effectiveFovDeg = computeMagnifiedFovDeg(input.baseFovDeg(), effectiveMag);
        float scopeFovDeg = computeMagnifiedFovDeg(input.baseFovDeg(), magnification);

        // Align reticle datum (rx, ry, rz) to (0, 0, -eyeReliefM) in camera space
        float targetX = -input.reticleDatumX();
        float targetY = -input.reticleDatumY();
        float targetZ = -eyeReliefM - input.reticleDatumZ();

        float zeroElevDeg = computeZeroElevationDeg(optic, opticState);

        Transform6D hipTransform = Transform6D.ofPosition(
                input.hipfireOffsetX(),
                input.hipfireOffsetY(),
                input.hipfireOffsetZ()
        );
        Transform6D adsTransform = new Transform6D(targetX, targetY, targetZ, zeroElevDeg, 0f, 0f);
        Transform6D weaponAlign = hipTransform.lerp(adsTransform, smoothAds);

        // Lean camera and weapon transforms matching LeanKinematics (±0.42m, 18°)
        LeanKinematics.LeanPose lean = input.leanPose();
        float leanRatio = lean.clampedLeanBp() / (float) MigConstants.BP_ONE;
        float cameraLeanX = lean.lateralOffsetUm() * 1e-6f;
        float cameraLeanRollDeg = MAX_LEAN_ROLL_DEG * leanRatio;
        float cameraLeanDipY = -0.030f * leanRatio * leanRatio;
        Transform6D weaponLean = new Transform6D(0f, 0f, 0f, 0f, 0f, cameraLeanRollDeg * (1.0f - 0.15f * smoothAds));

        // Breath-hold sway reduction scaled by firearm ergonomic sway and optional attachment sway modifier
        float weaponSwayFactor = input.weapon() != null
                ? input.weapon().handling().ergonomicSwayBp() / (float) MigConstants.BP_ONE
                : 1.0f;
        float baseSway = (1.0f - 0.45f * smoothAds) * weaponSwayFactor;
        float swayScale = input.breathHold() ? baseSway * 0.35f : baseSway;

        // Stencil eye-relief mask radius: peaks when ADS=1 and eye relief delta=0
        float stencilRadius = computeStencilMaskRadius(optic, smoothAds, input.actualEyeReliefDeltaM());

        boolean thermalActive = optic != null && optic.thermal() && opticState.thermalActive();

        return new AdsResult(
                ads,
                smoothAds,
                eyeReliefM,
                magnification,
                effectiveMag,
                effectiveFovDeg,
                scopeFovDeg,
                weaponAlign,
                cameraLeanX,
                cameraLeanDipY,
                cameraLeanRollDeg,
                weaponLean,
                swayScale,
                stencilRadius,
                thermalActive,
                zeroElevDeg
        );
    }

    public static AdsResult solve(AdsInput input, int attachmentSwayModBp) {
        AdsResult base = solve(input);
        float factor = Math.max(0.25f, Math.min(2.5f, attachmentSwayModBp / (float) MigConstants.BP_ONE));
        if (Math.abs(factor - 1.0f) <= 1e-4f) {
            return base;
        }
        return new AdsResult(
                base.adsProgress(), base.smoothAds(), base.eyeReliefM(),
                base.magnification(), base.effectiveMagnification(), base.effectiveFovDeg(),
                base.scopeFovDeg(), base.weaponAlignTransform(),
                base.cameraLeanX(), base.cameraLeanDipY(), base.cameraLeanRollDeg(),
                base.weaponLeanTransform(), base.swayScale() * factor,
                base.stencilMaskRadius(), base.thermalActive(), base.zeroElevationDeg()
        );
    }

    public static float computeMagnifiedFovDeg(float baseFovDeg, float magnification) {
        if (magnification <= 1.0001f) {
            return baseFovDeg;
        }
        double halfRad = Math.toRadians(baseFovDeg) * 0.5;
        double magHalfRad = Math.atan(Math.tan(halfRad) / magnification);
        return (float) Math.toDegrees(magHalfRad * 2.0);
    }

    public static float computeStencilMaskRadius(
            @Nullable OpticSpec optic,
            float smoothAds,
            float eyeReliefDeltaM
    ) {
        if (optic == null || smoothAds <= 0.01f) {
            return 0f;
        }
        float eyeBoxFactor = Math.max(0.05f, 1.0f - Math.abs(eyeReliefDeltaM) / EYE_BOX_TOLERANCE_M);
        float apertureScale = optic.magnificationStepsBp().stream().mapToInt(Integer::intValue).max().orElse(10_000) > 10_000
                ? NOMINAL_STENCIL_RADIUS
                : NOMINAL_STENCIL_RADIUS * 1.15f;
        return apertureScale * smoothAds * eyeBoxFactor;
    }

    private static float computeZeroElevationDeg(@Nullable OpticSpec optic, OpticStateData opticState) {
        if (optic == null) {
            return 0f;
        }
        int clampedZeroM = Math.max(optic.zeroMinM(), Math.min(optic.zeroMaxM(), opticState.zeroDistanceM()));
        // Subtle elevation compensation (~0.025 deg per 100m beyond 100m baseline)
        return Math.max(0, clampedZeroM - 100) * 0.00025f;
    }

    private static float clamp01(float v) {
        return Math.max(0f, Math.min(1f, v));
    }
}
