package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.api.spec.NijLevel;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;

import java.util.Objects;

/**
 * Pure integer fixed-point terminal ballistics calculator.
 * <p>
 * Handles armor obliquity, ricochet evaluation, penetration vs blunt trauma,
 * residual velocity, terminal expansion/fragmentation, NIJ plates, vanilla armor RHA equivalents,
 * and block traversal penetration.
 */
public final class TerminalBallistics {
    public static final int DEFAULT_RICOCHET_ANGLE_DEG = 70;
    public static final int MIN_COS_OBLIQUITY_BP = 1_500;
    public static final int FRAGMENTATION_EXPANSION_BOOST_BP = 13_500;

    private TerminalBallistics() {}

    /**
     * Vanilla armor material RHA equivalents in {@code μm}.
     */
    public enum VanillaArmorMaterial {
        NONE(0),
        LEATHER(MigConstants.RHA_LEATHER_UM),
        GOLD(MigConstants.RHA_GOLD_UM),
        CHAIN(MigConstants.RHA_CHAIN_IRON_UM),
        IRON(MigConstants.RHA_CHAIN_IRON_UM),
        DIAMOND(MigConstants.RHA_DIAMOND_UM),
        NETHERITE(MigConstants.RHA_NETHERITE_UM);

        private final int rhaUm;

        VanillaArmorMaterial(int rhaUm) {
            this.rhaUm = rhaUm;
        }

        public int rhaUm() {
            return rhaUm;
        }
    }

    /**
     * Result of terminal impact against armor/flesh target.
     *
     * @param outcome              penetration, stopped (blunt trauma), or ricochet
     * @param effectiveArmorUm     obliquity-adjusted effective RHA thickness in {@code μm}
     * @param impactRhaUm          projectile RHA penetration capacity at impact in {@code μm}
     * @param residualVelocityMmS  post-penetration velocity in {@code mm/s} (0 if stopped/ricocheted)
     * @param residualRhaUm        remaining RHA penetration capacity in {@code μm} (0 if stopped/ricocheted)
     * @param bluntImpulseMNs      blunt trauma impulse transferred when armor stops the round in {@code mN·s}
     * @param armorDamageBp        suggested armor/plate integrity loss in {@code bp}
     * @param effectiveExpansionBp terminal wound expansion multiplier in {@code bp}
     * @param fragmented           true if projectile penetrated and exceeded its fragmentation threshold
     */
    public record TerminalImpactResult(
            ImpactOutcome outcome,
            long effectiveArmorUm,
            int impactRhaUm,
            int residualVelocityMmS,
            int residualRhaUm,
            long bluntImpulseMNs,
            int armorDamageBp,
            int effectiveExpansionBp,
            boolean fragmented
    ) {
        public boolean penetrated() {
            return outcome == ImpactOutcome.PENETRATED;
        }

        public boolean ricocheted() {
            return outcome == ImpactOutcome.RICOCHET;
        }
    }

    /**
     * Result of projectile impact/traversal against a block.
     */
    public record BlockImpactResult(
            ImpactOutcome outcome,
            boolean shattered,
            long effectiveArmorUm,
            int residualVelocityMmS,
            int residualRhaUm,
            int spallBp
    ) {
        public boolean penetrated() {
            return outcome == ImpactOutcome.PENETRATED;
        }

        public boolean ricocheted() {
            return outcome == ImpactOutcome.RICOCHET;
        }
    }

    public enum ImpactOutcome {
        PENETRATED,
        STOPPED_BLUNT,
        RICOCHET
    }

    /**
     * Converts integer degrees {@code [0, 90]} to {@code 0.01 mrad}.
     */
    public static int degTo001Mrad(int degrees) {
        int clamped = MigFixedMath.clamp(degrees, 0, 90);
        return (int) FixedMath.mulDiv(clamped, MigTrigLut.HALF_TURN, 180L);
    }

    /**
     * Computes obliquity-adjusted effective armor RHA thickness in {@code μm}:
     * {@code effArmor_um = (baseArmor_um * 10_000L) / max(1500, cosBp(incidence001Mrad))}.
     */
    public static long effectiveArmorUm(int baseArmorUm, int incidence001Mrad) {
        if (baseArmorUm <= 0) {
            return 0L;
        }
        int clampedAngle = MigFixedMath.clamp(Math.abs(incidence001Mrad), 0, MigTrigLut.QUARTER_TURN);
        int cosBp = Math.max(MIN_COS_OBLIQUITY_BP, Math.abs(MigTrigLut.cosBp(clampedAngle)));
        return FixedMath.mulDiv(baseArmorUm, MigConstants.BP_ONE, cosBp);
    }

    /**
     * Computes ricochet probability in basis points {@code [0, 10_000]}.
     * Ricochet becomes possible when incidence angle exceeds {@code ricochetThresholdDeg} (typically {@code 70°})
     * and {@code effectiveArmorUm > rhaUm}.
     */
    public static int ricochetProbabilityBp(
            int incidence001Mrad,
            long effectiveArmorUm,
            int rhaUm,
            int ricochetThresholdDeg
    ) {
        if (effectiveArmorUm <= rhaUm) {
            return 0;
        }
        int absAngle = MigFixedMath.clamp(Math.abs(incidence001Mrad), 0, MigTrigLut.QUARTER_TURN);
        int threshold001Mrad = degTo001Mrad(ricochetThresholdDeg);
        if (absAngle <= threshold001Mrad) {
            return 0;
        }
        int span = Math.max(1, MigTrigLut.QUARTER_TURN - threshold001Mrad);
        return MigFixedMath.clamp((int) FixedMath.mulDiv(absAngle - threshold001Mrad, MigConstants.BP_ONE, span), 0, MigConstants.BP_ONE);
    }

    /**
     * Returns {@code true} if incidence exceeds {@code 70°} and {@code effectiveArmorUm > rhaUm}.
     */
    public static boolean meetsRicochetCondition(int incidence001Mrad, long effectiveArmorUm, int rhaUm) {
        return ricochetProbabilityBp(incidence001Mrad, effectiveArmorUm, rhaUm, DEFAULT_RICOCHET_ANGLE_DEG) > 0;
    }

    /**
     * Computes post-penetration residual velocity in {@code mm/s}:
     * {@code v_res = v * isqrt((rha - effArmor) * 10_000 / rha) / 100}.
     */
    public static int residualVelocityMmS(int impactVelocityMmS, int rhaUm, long effectiveArmorUm) {
        if (impactVelocityMmS <= 0 || rhaUm < effectiveArmorUm) {
            return 0;
        }
        if (effectiveArmorUm <= 0L) {
            return impactVelocityMmS;
        }
        if (rhaUm <= 0) {
            return 0;
        }
        long ratioBp = FixedMath.mulDiv(rhaUm - effectiveArmorUm, MigConstants.BP_ONE, rhaUm);
        long sqrtVal = MigFixedMath.isqrt(ratioBp);
        return (int) FixedMath.mulDiv(impactVelocityMmS, sqrtVal, 100L);
    }

    /**
     * Returns nominal RHA equivalent in {@code μm} for an {@link NijLevel}.
     */
    public static int nijPlateRhaUm(NijLevel level) {
        Objects.requireNonNull(level, "level");
        return switch (level) {
            case IIA -> MigConstants.RHA_NIJ_IIA_UM;
            case IIIA -> MigConstants.RHA_NIJ_IIIA_UM;
            case III -> MigConstants.RHA_NIJ_III_UM;
            case IV -> MigConstants.RHA_NIJ_IV_UM;
        };
    }

    /**
     * Returns remaining effective RHA equivalent in {@code μm} for a damaged {@link ArmorPlateSpec}.
     */
    public static int nijPlateEffectiveRhaUm(ArmorPlateSpec plate, int remainingIntegrityBp) {
        Objects.requireNonNull(plate, "plate");
        int clamped = MigFixedMath.clamp(remainingIntegrityBp, 0, plate.maxIntegrityBp());
        return (int) FixedMath.mulDiv(plate.rhaUm(), clamped, plate.maxIntegrityBp());
    }

    /**
     * Returns RHA equivalent in {@code μm} for a vanilla armor material.
     */
    public static int vanillaArmorRhaUm(VanillaArmorMaterial material) {
        Objects.requireNonNull(material, "material");
        return material.rhaUm();
    }

    /**
     * Evaluates a terminal impact against an armored or unarmored target using deterministic {@code rollBp} ({@code 0..9999}).
     *
     * @param ammo              ammunition specification
     * @param impactVelocityMmS velocity at impact in {@code mm/s}
     * @param baseArmorUm       target normal RHA equivalent in {@code μm}
     * @param incidence001Mrad  incidence angle from surface normal in {@code 0.01 mrad}
     * @param rollBp            deterministic RNG roll in {@code [0, 10_000)} for ricochet resolution (use {@code 9999} to suppress stochastic ricochet or {@code 0} for maximum ricochet)
     */
    public static TerminalImpactResult evaluateImpact(
            AmmoSpec ammo,
            int impactVelocityMmS,
            int baseArmorUm,
            int incidence001Mrad,
            int rollBp
    ) {
        Objects.requireNonNull(ammo, "ammo");
        int rhaUm = ExternalBallistics.instantaneousRhaUm(ammo.rhaRefUm(), impactVelocityMmS, ammo.refVelocityMmS());
        long effArmorUm = effectiveArmorUm(baseArmorUm, incidence001Mrad);
        long impactImpulseMNs = FixedMath.mulDiv(ammo.projMassMg(), Math.max(0, impactVelocityMmS), 1_000_000L);

        int ricochetProbBp = ricochetProbabilityBp(incidence001Mrad, effArmorUm, rhaUm, DEFAULT_RICOCHET_ANGLE_DEG);
        if (ricochetProbBp > 0 && MigFixedMath.clamp(rollBp, 0, MigConstants.BP_ONE - 1) < ricochetProbBp) {
            return new TerminalImpactResult(
                    ImpactOutcome.RICOCHET,
                    effArmorUm,
                    rhaUm,
                    0,
                    0,
                    impactImpulseMNs / 4L,
                    500,
                    MigConstants.BP_ONE,
                    false
            );
        }

        if (rhaUm < effArmorUm) {
            long bluntFactorBp = FixedMath.mulDiv(effArmorUm - rhaUm, MigConstants.BP_ONE, effArmorUm);
            long bluntImpulse = FixedMath.mulDiv(impactImpulseMNs, bluntFactorBp, MigConstants.BP_ONE);
            int armorDamageBp = effArmorUm > 0
                    ? MigFixedMath.clamp((int) FixedMath.mulDiv(rhaUm, 3_500L, effArmorUm) + 500, 200, 5_000)
                    : 0;
            return new TerminalImpactResult(
                    ImpactOutcome.STOPPED_BLUNT,
                    effArmorUm,
                    rhaUm,
                    0,
                    0,
                    bluntImpulse,
                    armorDamageBp,
                    MigConstants.BP_ONE,
                    false
            );
        }

        int vRes = residualVelocityMmS(impactVelocityMmS, rhaUm, effArmorUm);
        int resRha = Math.max(0, rhaUm - (int) effArmorUm);
        boolean fragmented = ammo.fragThresholdMmS() > 0 && vRes >= ammo.fragThresholdMmS();
        int effectiveExpansionBp = fragmented
                ? (int) FixedMath.mulDiv(ammo.expansionBp(), FRAGMENTATION_EXPANSION_BOOST_BP, MigConstants.BP_ONE)
                : ammo.expansionBp();
        int armorDamageBp = baseArmorUm > 0
                ? MigFixedMath.clamp((int) FixedMath.mulDiv(rhaUm, 5_000L, Math.max(1L, effArmorUm)), 1_000, MigConstants.BP_ONE)
                : 0;

        return new TerminalImpactResult(
                ImpactOutcome.PENETRATED,
                effArmorUm,
                rhaUm,
                vRes,
                resRha,
                0L,
                armorDamageBp,
                effectiveExpansionBp,
                fragmented
        );
    }

    /**
     * Evaluates projectile traversal through a world block defined by {@link BlockBallisticsSpec}.
     *
     * @param blockSpec         block ballistic profile
     * @param pathLengthUm      ray chord length inside the block in {@code μm} (e.g. {@code 1_000_000} for full 1m block)
     * @param incidence001Mrad  incidence angle from surface normal in {@code 0.01 mrad}
     * @param impactVelocityMmS impact velocity in {@code mm/s}
     * @param impactRhaUm       projectile RHA capacity at impact in {@code μm}
     * @param rollBp            deterministic RNG roll in {@code [0, 10_000)}
     */
    public static BlockImpactResult evaluateBlockImpact(
            BlockBallisticsSpec blockSpec,
            int pathLengthUm,
            int incidence001Mrad,
            int impactVelocityMmS,
            int impactRhaUm,
            int rollBp
    ) {
        Objects.requireNonNull(blockSpec, "blockSpec");
        if (pathLengthUm <= 0) {
            return new BlockImpactResult(ImpactOutcome.PENETRATED, false, 0L, impactVelocityMmS, impactRhaUm, 0);
        }
        int baseBlockRhaUm = (int) FixedMath.mulDiv(blockSpec.rhaUm(), pathLengthUm, 1_000_000L);
        // pathLengthUm is already the true oblique chord through the block (includes 1/cos(theta)),
        // so the incidence angle must NOT be applied a second time; it only feeds ricochet probability.
        long effArmorUm = baseBlockRhaUm;
        boolean shattered = blockSpec.shatters() && impactVelocityMmS > 0;

        int ricochetProbBp = blockSpec.shatters() ? 0 :
                ricochetProbabilityBp(incidence001Mrad, effArmorUm, impactRhaUm, blockSpec.ricochetAngleDeg());
        if (ricochetProbBp > 0 && MigFixedMath.clamp(rollBp, 0, MigConstants.BP_ONE - 1) < ricochetProbBp) {
            return new BlockImpactResult(ImpactOutcome.RICOCHET, false, effArmorUm, 0, 0, blockSpec.spallBp() / 2);
        }

        if (impactRhaUm < effArmorUm) {
            return new BlockImpactResult(ImpactOutcome.STOPPED_BLUNT, shattered, effArmorUm, 0, 0, blockSpec.spallBp());
        }

        int vRes = residualVelocityMmS(impactVelocityMmS, impactRhaUm, effArmorUm);
        int resRha = Math.max(0, impactRhaUm - (int) effArmorUm);
        return new BlockImpactResult(ImpactOutcome.PENETRATED, shattered, effArmorUm, vRes, resRha, blockSpec.spallBp());
    }
}
