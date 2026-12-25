package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.core.math.MigFixedMath;

import java.util.Objects;

/**
 * Pure integer fixed-point internal ballistics calculator.
 * <p>
 * Handles barrel-length velocity scaling via the calibrated 11-point {@code (ratio)^0.205} LUT,
 * propellant temperature sensitivity ({@code ±0.12% per K} from {@code 2932}), workmanship
 * chamber seal/dispersion effects ({@code 0..8}), chamber pressure validation, muzzle energy ({@code J}),
 * and total recoil impulse ({@code mN·s}).
 */
public final class InternalBallistics {
    /**
     * Barrel-to-reference-barrel ratio knots in basis points ({@code 10_000 = 1.0}).
     */
    public static final int[] BARREL_RATIO_BP = {
            5_000, 6_000, 7_000, 8_000, 9_000, 10_000, 11_000, 12_000, 13_000, 14_000, 15_000
    };

    /**
     * Calibrated velocity scale factor in basis points approximating {@code (ratio)^0.205}.
     */
    public static final int[] BARREL_SCALE_BP = {
            8_675, 9_006, 9_295, 9_553, 9_786, 10_000, 10_197, 10_381, 10_553, 10_714, 10_867
    };

    /**
     * Propellant velocity sensitivity: {@code 12 bp} ({@code 0.12%}) per {@code 1 K} ({@code 10} units of {@code 0.1 K}).
     */
    public static final int TEMP_SENSITIVITY_BP_PER_K = 12;

    /**
     * Gas seal velocity loss per workmanship deficit point ({@code 50 bp = 0.50%} per point below 8).
     */
    public static final int WORKMANSHIP_SEAL_LOSS_BP_PER_DEFICIT = 50;

    /**
     * Effective ejecta propellant gas velocity in m/s (equivalently {@code mm/s / 1_000}).
     */
    public static final int PROPELLANT_GAS_VELOCITY_M_S = 1_200;

    /**
     * Peak chamber pressure multiplier when firing into a squib-obstructed bore (5x).
     */
    public static final int SQUIB_PRESSURE_MULTIPLIER = 5;

    private InternalBallistics() {}

    /**
     * Result of an internal ballistics shot calculation.
     *
     * @param muzzleVelocityMmS         effective muzzle velocity in {@code mm/s}
     * @param barrelScaleBp             barrel length scaling factor in {@code bp}
     * @param tempScaleBp               propellant temperature scaling factor in {@code bp}
     * @param sealScaleBp               workmanship chamber seal factor in {@code bp}
     * @param effectiveChamberPressurePa temperature-adjusted peak chamber pressure in {@code Pa}
     * @param pelletEnergyJ             kinetic energy of a single projectile/pellet in {@code J}
     * @param totalEnergyJ              total muzzle kinetic energy across all pellets in {@code J}
     * @param recoilImpulseMNs          total recoil impulse in {@code mN·s}
     * @param extraDispersion001Mrad    additional mechanical dispersion from workmanship deficit in {@code 0.01 mrad}
     */
    public record InternalSolution(
            int muzzleVelocityMmS,
            int barrelScaleBp,
            int tempScaleBp,
            int sealScaleBp,
            long effectiveChamberPressurePa,
            long pelletEnergyJ,
            long totalEnergyJ,
            long recoilImpulseMNs,
            int extraDispersion001Mrad
    ) {}

    /**
     * Computes barrel-length scaling factor in basis points using the 11-point LUT.
     */
    public static int barrelScaleBp(int barrelMm, int refBarrelMm) {
        if (barrelMm <= 0) throw new IllegalArgumentException("barrelMm must be > 0");
        if (refBarrelMm <= 0) throw new IllegalArgumentException("refBarrelMm must be > 0");
        int ratioBp = MigFixedMath.clamp((int) FixedMath.mulDiv(barrelMm, MigConstants.BP_ONE, refBarrelMm), 5_000, 15_000);
        return MigFixedMath.interpolatePiecewise(BARREL_RATIO_BP, BARREL_SCALE_BP, ratioBp);
    }

    /**
     * Computes propellant temperature velocity scale factor in basis points ({@code ±0.12% per K} from {@code 2932}).
     */
    public static int temperatureScaleBp(int propellantTemp01K) {
        long delta01K = (long) propellantTemp01K - MigConstants.AMBIENT_TEMP_01K;
        long deltaBp = (delta01K * TEMP_SENSITIVITY_BP_PER_K) / 10L;
        return MigFixedMath.clamp((int) (MigConstants.BP_ONE + deltaBp), 5_000, 15_000);
    }

    /**
     * Computes chamber seal velocity factor in basis points from workmanship {@code [0, 8]}.
     */
    public static int workmanshipSealBp(int workmanship) {
        int w = MigFixedMath.clamp(workmanship, 0, MigConstants.MAX_WORKMANSHIP);
        int deficit = MigConstants.MAX_WORKMANSHIP - w;
        return MigConstants.BP_ONE - deficit * WORKMANSHIP_SEAL_LOSS_BP_PER_DEFICIT;
    }

    /**
     * Computes additional dispersion in {@code 0.01 mrad} from workmanship deficit ({@code ±0.5 MOA} per deficit).
     */
    public static int workmanshipDispersion001Mrad(int workmanship) {
        int w = MigFixedMath.clamp(workmanship, 0, MigConstants.MAX_WORKMANSHIP);
        int deficit = MigConstants.MAX_WORKMANSHIP - w;
        return (deficit * MigConstants.MOA_001_MRAD + 1) / 2;
    }

    /**
     * Computes temperature-adjusted peak chamber pressure in {@code Pa}.
     */
    public static long effectiveChamberPressurePa(long basePressurePa, int propellantTemp01K) {
        if (basePressurePa <= 0) throw new IllegalArgumentException("basePressurePa must be > 0");
        int tempBp = temperatureScaleBp(propellantTemp01K);
        // Pressure scales more strongly than velocity (~square of velocity factor)
        long pressureBp = FixedMath.mulDiv(tempBp, tempBp, MigConstants.BP_ONE);
        return FixedMath.mulDiv(basePressurePa, pressureBp, MigConstants.BP_ONE);
    }

    /**
     * Returns {@code true} if effective chamber pressure does not exceed {@code maxSafePressurePa}.
     */
    public static boolean isChamberPressureSafe(long effectivePressurePa, long maxSafePressurePa) {
        return effectivePressurePa > 0 && effectivePressurePa <= maxSafePressurePa;
    }

    /**
     * Computes peak chamber pressure in {@code Pa} when firing into a squib-obstructed bore.
     */
    public static long squibObstructedPressurePa(long effectivePressurePa) {
        return FixedMath.mul(Math.max(1L, effectivePressurePa), SQUIB_PRESSURE_MULTIPLIER);
    }

    /**
     * Computes effective safe chamber pressure in {@code Pa} adjusted for workmanship, heat treatment, and barrel wear.
     */
    public static long effectiveSafePressurePa(long baseSafePressurePa, int workmanship, int heatTreatment, int barrelWearBp) {
        if (baseSafePressurePa <= 0) {
            throw new IllegalArgumentException("baseSafePressurePa must be > 0");
        }
        int w = MigFixedMath.clamp(workmanship, 0, MigConstants.MAX_WORKMANSHIP);
        int workFactorBp = MigConstants.BP_ONE - 500 * (MigConstants.MAX_WORKMANSHIP - w);
        int ht = MigFixedMath.clamp(heatTreatment, 0, MigConstants.MAX_HEAT_TREATMENT);
        int htFactorBp = switch (ht) {
            case 1 -> 11_000;
            case 2 -> 9_000;
            case 3 -> 10_500;
            default -> MigConstants.BP_ONE;
        };
        int clampedWearBp = MigFixedMath.clamp(barrelWearBp, 0, MigConstants.BP_ONE);
        int wearFactorBp = MigConstants.BP_ONE - (clampedWearBp * 2_500) / MigConstants.BP_ONE;

        long afterWork = FixedMath.mulDiv(baseSafePressurePa, workFactorBp, MigConstants.BP_ONE);
        long afterHt = FixedMath.mulDiv(afterWork, htFactorBp, MigConstants.BP_ONE);
        long afterWear = FixedMath.mulDiv(afterHt, wearFactorBp, MigConstants.BP_ONE);
        return Math.max(baseSafePressurePa / 2L, afterWear);
    }

    /**
     * Computes single-projectile kinetic energy in Joules ({@code J}).
     */
    public static long muzzleEnergyJ(long projMassMg, int velocityMmS) {
        if (projMassMg <= 0) throw new IllegalArgumentException("projMassMg must be > 0");
        if (velocityMmS < 0) throw new IllegalArgumentException("velocityMmS must be >= 0");
        long vSquared = (long) velocityMmS * (long) velocityMmS;
        return FixedMath.mulDiv(projMassMg, vSquared, 2_000_000_000_000L);
    }

    /**
     * Computes total recoil impulse in {@code mN·s}:
     * {@code I_mNs = (projMass_mg * v0_mm_s) / 1_000_000L + (propMass_mg * 1_200L) / 1_000L}.
     */
    public static long recoilImpulseMNs(long totalProjMassMg, int v0MmS, long propMassMg) {
        if (totalProjMassMg <= 0) throw new IllegalArgumentException("totalProjMassMg must be > 0");
        if (v0MmS < 0) throw new IllegalArgumentException("v0MmS must be >= 0");
        if (propMassMg < 0) throw new IllegalArgumentException("propMassMg must be >= 0");
        long projImpulse = FixedMath.mulDiv(totalProjMassMg, v0MmS, 1_000_000L);
        long gasImpulse = FixedMath.mulDiv(propMassMg, PROPELLANT_GAS_VELOCITY_M_S, 1_000L);
        return FixedMath.add(projImpulse, gasImpulse);
    }

    /**
     * Solves internal ballistics for the given {@link AmmoSpec}, barrel length, ambient/propellant temperature,
     * and firearm workmanship.
     */
    public static InternalSolution solve(AmmoSpec ammo, int barrelMm, int propellantTemp01K, int workmanship) {
        Objects.requireNonNull(ammo, "ammo");
        int barrelBp = barrelScaleBp(barrelMm, ammo.refBarrelMm());
        int tempBp = temperatureScaleBp(propellantTemp01K);
        int sealBp = workmanshipSealBp(workmanship);

        long vAfterBarrel = FixedMath.mulDiv(ammo.refVelocityMmS(), barrelBp, MigConstants.BP_ONE);
        long vAfterTemp = FixedMath.mulDiv(vAfterBarrel, tempBp, MigConstants.BP_ONE);
        int v0 = MigFixedMath.toInt(FixedMath.mulDiv(vAfterTemp, sealBp, MigConstants.BP_ONE));

        long effPressurePa = effectiveChamberPressurePa(ammo.chamberPressurePa(), propellantTemp01K);
        long pelletEnergyJ = muzzleEnergyJ(ammo.projMassMg(), v0);
        long totalEnergyJ = FixedMath.mul(pelletEnergyJ, ammo.pellets());
        long totalProjMassMg = FixedMath.mul(ammo.projMassMg(), ammo.pellets());
        long impulseMNs = recoilImpulseMNs(totalProjMassMg, v0, ammo.propMassMg());
        int extraDispersion = workmanshipDispersion001Mrad(workmanship);

        return new InternalSolution(
                v0,
                barrelBp,
                tempBp,
                sealBp,
                effPressurePa,
                pelletEnergyJ,
                totalEnergyJ,
                impulseMNs,
                extraDispersion
        );
    }

    /**
     * Solves internal ballistics at standard ambient conditions ({@code 2932 = 20°C}, workmanship {@code 8}).
     */
    public static InternalSolution solveNominal(AmmoSpec ammo, int barrelMm) {
        return solve(ammo, barrelMm, MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP);
    }
}
