package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.api.spec.NijLevel;
import io.github.muxue1230.mig.api.spec.TechTier;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class TerminalAndHitboxTest {
    private static final AmmoSpec M855 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_556_m855"),
            TechTier.R3,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_556x45"),
            4_020L, 1_650L, 508, 940_000, 430_000_000L, 304, 10_500,
            1, 10_000, 10_000, 9_000, 760_000, false, false
    );

    private static final AmmoSpec M993 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_762x51_m993"),
            TechTier.R4,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_762x51"),
            8_200L, 3_050L, 508, 910_000, 415_000_000L, 385, 20_500,
            1, 8_000, 14_500, 10_000, 0, false, false
    );

    private static final AmmoSpec P9_JHP = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_9x19_jhp"),
            TechTier.R3,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_9x19"),
            8_040L, 390L, 115, 355_000, 235_000_000L, 130, 2_000,
            1, 15_000, 10_000, 9_500, 0, false, false
    );

    @Test
    void nijPlatesAndVanillaArmorRhaValues() {
        assertEquals(2_500, TerminalBallistics.nijPlateRhaUm(NijLevel.IIA));
        assertEquals(4_800, TerminalBallistics.nijPlateRhaUm(NijLevel.IIIA));
        assertEquals(12_500, TerminalBallistics.nijPlateRhaUm(NijLevel.III));
        assertEquals(19_000, TerminalBallistics.nijPlateRhaUm(NijLevel.IV));

        ArmorPlateSpec plateIII = new ArmorPlateSpec(
                ResourceLocation.fromNamespaceAndPath("mig", "plate_nij_iii"),
                "NIJ Level III", TechTier.R3, NijLevel.III, 12_500, 10_000, 2_900_000L
        );
        assertEquals(12_500, TerminalBallistics.nijPlateEffectiveRhaUm(plateIII, 10_000));
        assertEquals(6_250, TerminalBallistics.nijPlateEffectiveRhaUm(plateIII, 5_000));

        assertEquals(0, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.NONE));
        assertEquals(500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.LEATHER));
        assertEquals(1_500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.GOLD));
        assertEquals(3_500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.CHAIN));
        assertEquals(3_500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.IRON));
        assertEquals(6_500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.DIAMOND));
        assertEquals(9_500, TerminalBallistics.vanillaArmorRhaUm(TerminalBallistics.VanillaArmorMaterial.NETHERITE));

        // M855 (10.5mm RHA) defeats NIJ IIIA (4.8mm) and Netherite (9.5mm), stopped by NIJ III (12.5mm)
        TerminalBallistics.TerminalImpactResult vsIIIA = TerminalBallistics.evaluateImpact(
                M855, 940_000, TerminalBallistics.nijPlateRhaUm(NijLevel.IIIA), 0, 9_999
        );
        assertTrue(vsIIIA.penetrated());
        assertTrue(vsIIIA.residualVelocityMmS() > 0 && vsIIIA.residualVelocityMmS() < 940_000);

        TerminalBallistics.TerminalImpactResult vsIII = TerminalBallistics.evaluateImpact(
                M855, 940_000, TerminalBallistics.nijPlateRhaUm(NijLevel.III), 0, 9_999
        );
        assertFalse(vsIII.penetrated());
        assertEquals(TerminalBallistics.ImpactOutcome.STOPPED_BLUNT, vsIII.outcome());
        assertTrue(vsIII.bluntImpulseMNs() > 0L);

        // M993 (20.5mm RHA) penetrates NIJ IV (19.0mm) at point blank
        TerminalBallistics.TerminalImpactResult m993VsIV = TerminalBallistics.evaluateImpact(
                M993, 910_000, TerminalBallistics.nijPlateRhaUm(NijLevel.IV), 0, 9_999
        );
        assertTrue(m993VsIV.penetrated());
        assertEquals(1_500, m993VsIV.residualRhaUm());
    }

    @Test
    void obliquityRicochetExpansionAndFragmentation() {
        // 60 degrees -> cos(60 deg) ~ 0.5 -> effArmor doubles
        int sixtyDeg = TerminalBallistics.degTo001Mrad(60);
        long effAt60 = TerminalBallistics.effectiveArmorUm(5_000, sixtyDeg);
        assertTrue(Math.abs(effAt60 - 10_000L) <= 20L, "effAt60=" + effAt60);

        // Extreme obliquity clamps denominator to 1500 bp (max 6.667x)
        int eightyNineDeg = TerminalBallistics.degTo001Mrad(89);
        assertEquals(66_666L, TerminalBallistics.effectiveArmorUm(10_000, eightyNineDeg));

        // Ricochet at >70 degrees when effArmor > rha
        int eightyDeg = TerminalBallistics.degTo001Mrad(80);
        assertTrue(TerminalBallistics.meetsRicochetCondition(eightyDeg, 25_000L, 10_500));
        TerminalBallistics.TerminalImpactResult ricochet = TerminalBallistics.evaluateImpact(
                M855, 940_000, 5_000, eightyDeg, 0
        );
        assertTrue(ricochet.ricocheted());
        assertEquals(0, ricochet.residualVelocityMmS());

        // No ricochet when angle <= 70 deg even if armor stops round
        int seventyDeg = TerminalBallistics.degTo001Mrad(70);
        assertEquals(0, TerminalBallistics.ricochetProbabilityBp(seventyDeg, 25_000L, 10_500, 70));

        // Fragmentation above fragThreshold (760 m/s for M855) vs no fragmentation below
        TerminalBallistics.TerminalImpactResult unarmoredFast = TerminalBallistics.evaluateImpact(
                M855, 900_000, 0, 0, 9_999
        );
        assertTrue(unarmoredFast.penetrated());
        assertTrue(unarmoredFast.fragmented());
        assertTrue(unarmoredFast.effectiveExpansionBp() > M855.expansionBp());

        TerminalBallistics.TerminalImpactResult unarmoredSlow = TerminalBallistics.evaluateImpact(
                M855, 700_000, 0, 0, 9_999
        );
        assertTrue(unarmoredSlow.penetrated());
        assertFalse(unarmoredSlow.fragmented());
        assertEquals(M855.expansionBp(), unarmoredSlow.effectiveExpansionBp());

        // JHP expansion preserved on soft target, stopped by NIJ IIIA
        TerminalBallistics.TerminalImpactResult jhpUnarmored = TerminalBallistics.evaluateImpact(
                P9_JHP, 355_000, 0, 0, 9_999
        );
        assertTrue(jhpUnarmored.penetrated());
        assertEquals(15_000, jhpUnarmored.effectiveExpansionBp());
    }

    @Test
    void blockPenetrationAndShattering() {
        BlockBallisticsSpec glass = new BlockBallisticsSpec(
                ResourceLocation.withDefaultNamespace("glass"), false, 400, 85, true, 1_500
        );
        BlockBallisticsSpec concrete = new BlockBallisticsSpec(
                ResourceLocation.withDefaultNamespace("white_concrete"), false, 8_500, 70, false, 4_000
        );
        BlockBallisticsSpec obsidian = new BlockBallisticsSpec(
                ResourceLocation.withDefaultNamespace("obsidian"), false, 60_000, 65, false, 2_000
        );

        TerminalBallistics.BlockImpactResult glassHit = TerminalBallistics.evaluateBlockImpact(
                glass, 1_000_000, 0, 840_000, 12_000, 9_999
        );
        assertTrue(glassHit.penetrated());
        assertTrue(glassHit.shattered());
        assertEquals(11_600, glassHit.residualRhaUm());

        TerminalBallistics.BlockImpactResult concreteHit = TerminalBallistics.evaluateBlockImpact(
                concrete, 1_000_000, 0, 840_000, 12_000, 9_999
        );
        assertTrue(concreteHit.penetrated());
        assertFalse(concreteHit.shattered());
        assertEquals(3_500, concreteHit.residualRhaUm());

        TerminalBallistics.BlockImpactResult obsidianHit = TerminalBallistics.evaluateBlockImpact(
                obsidian, 1_000_000, 0, 840_000, 12_000, 9_999
        );
        assertFalse(obsidianHit.penetrated());
        assertEquals(TerminalBallistics.ImpactOutcome.STOPPED_BLUNT, obsidianHit.outcome());
    }

    @Test
    void acousticSupersonicCrackAndDelayedMuzzleReport() {
        assertTrue(AcousticCalculator.isSupersonic(840_000));
        assertFalse(AcousticCalculator.isSupersonic(300_000));
        assertFalse(AcousticCalculator.isSupersonic(MigConstants.SPEED_OF_SOUND_MM_S));

        assertEquals(20, AcousticCalculator.muzzleReportDelayTicksFromUm(340_300_000L));
        assertEquals(20, AcousticCalculator.muzzleReportDelayTicksFromMm(340_300L));
        assertEquals(40, AcousticCalculator.muzzleReportDelayTicksFromUm(680_600_000L));

        AcousticCalculator.AcousticReport report = AcousticCalculator.evaluate(
                840_000,
                0L, 0L, 0L,
                340_300_000L, 0L, 0L
        );
        assertTrue(report.supersonicCrack());
        assertEquals(0, report.supersonicCrackDelayTicks());
        assertEquals(20, report.muzzleReportDelayTicks());
    }

    @Test
    void segmentedHitboxesAndLeanAntiClipping() {
        SegmentedHitbox.BipedHitbox standing = SegmentedHitbox.BipedHitbox.forBipedYaw(
                0L, 0L, 0L, 0, 0, false
        );

        // Headshot at y = 1.60m
        Optional<SegmentedHitbox.HitResult> headHit = standing.intersect(
                0L, 1_600_000L, -5_000_000L,
                0L, 1_600_000L, 5_000_000L
        );
        assertTrue(headHit.isPresent());
        assertEquals(SegmentedHitbox.BodyZone.HEAD, headHit.get().zone());
        assertEquals(22_000, headHit.get().multiplierBp());

        // Torso hit at y = 1.05m
        Optional<SegmentedHitbox.HitResult> torsoHit = standing.intersect(
                0L, 1_050_000L, -5_000_000L,
                0L, 1_050_000L, 5_000_000L
        );
        assertTrue(torsoHit.isPresent());
        assertEquals(SegmentedHitbox.BodyZone.TORSO, torsoHit.get().zone());
        assertEquals(10_000, torsoHit.get().multiplierBp());

        // Limb hit at y = 0.35m (legs)
        Optional<SegmentedHitbox.HitResult> limbHit = standing.intersect(
                0L, 350_000L, -5_000_000L,
                0L, 350_000L, 5_000_000L
        );
        assertTrue(limbHit.isPresent());
        assertEquals(SegmentedHitbox.BodyZone.LIMB, limbHit.get().zone());
        assertEquals(6_500, limbHit.get().multiplierBp());

        // Leaning right (+10_000 bp) at yaw=0 shifts head by -420_000 um along X, so ray at x=0 misses head!
        SegmentedHitbox.BipedHitbox leaning = SegmentedHitbox.BipedHitbox.forBipedYaw(
                0L, 0L, 0L, 0, 10_000, false
        );
        Optional<SegmentedHitbox.HitResult> missOldCenter = leaning.intersect(
                0L, 1_600_000L, -5_000_000L,
                0L, 1_600_000L, 5_000_000L
        );
        assertTrue(missOldCenter.isEmpty());

        Optional<SegmentedHitbox.HitResult> hitShiftedHead = leaning.intersect(
                -420_000L, 1_600_000L, -5_000_000L,
                -420_000L, 1_600_000L, 5_000_000L
        );
        assertTrue(hitShiftedHead.isPresent());
        assertEquals(SegmentedHitbox.BodyZone.HEAD, hitShiftedHead.get().zone());

        // Lean anti-clipping clamp: 220_000 radius + 180_000 clearance = 400_000 reserved
        assertEquals(420_000, SegmentedHitbox.leanOffsetUm(10_000));
        assertEquals(-420_000, SegmentedHitbox.leanOffsetUm(-10_000));
        assertEquals(0, SegmentedHitbox.clampLeanBpFromCenterWallDistance(10_000, 400_000L));
        assertEquals(5_000, SegmentedHitbox.clampLeanBpFromCenterWallDistance(10_000, 610_000L));
        assertEquals(-10_000, SegmentedHitbox.clampLeanBpFromCenterWallDistance(-10_000, 1_000_000L));
        assertEquals(5_000, SegmentedHitbox.clampLeanBpFromSphereCast(10_000, 390_000L));
    }
}
