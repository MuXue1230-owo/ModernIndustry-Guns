package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.TechTier;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BallisticsGoldenTableTest {
    private static final AmmoSpec M80 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_762x51_m80"),
            TechTier.R2,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_762x51"),
            9_530L, 2_850L, 508, 840_000, 415_000_000L, 393, 12_000,
            1, 10_000, 10_000, 10_000, 0, false, false
    );

    private static final AmmoSpec M993 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_762x51_m993"),
            TechTier.R4,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_762x51"),
            8_200L, 3_050L, 508, 910_000, 415_000_000L, 385, 20_500,
            1, 8_000, 14_500, 10_000, 0, false, false
    );

    private static final AmmoSpec M855 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_556_m855"),
            TechTier.R3,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_556x45"),
            4_020L, 1_650L, 508, 940_000, 430_000_000L, 304, 10_500,
            1, 10_000, 10_000, 9_000, 760_000, false, false
    );

    private static final AmmoSpec M903 = new AmmoSpec(
            ResourceLocation.fromNamespaceAndPath("mig", "ammo_127_m903"),
            TechTier.R4,
            ResourceLocation.fromNamespaceAndPath("mig", "caliber_127x99"),
            23_200L, 16_500L, 737, 1_219_000, 417_000_000L, 520, 42_000,
            1, 8_500, 16_000, 11_000, 0, false, false
    );

    @Test
    void m80GoldenTable100_300_600_1000m() {
        List<ExternalBallistics.RangeSample> samples = ExternalBallistics.simulateToRanges(
                M80.refVelocityMmS(), M80.bcMilli(), M80.refVelocityMmS(), M80.rhaRefUm(),
                100_000_000L, 300_000_000L, 600_000_000L, 1_000_000_000L
        );
        assertEquals(4, samples.size());

        // 100m: 771 m/s (-0.08 m)
        assertVelocityWithin(771_000, samples.get(0).velocityMmS(), 5_000, "M80 100m velocity");
        assertDropWithin(-80_000L, samples.get(0).dropUm(), 150_000L, "M80 100m drop");

        // 300m: 644 m/s (-0.76 m)
        assertVelocityWithin(644_000, samples.get(1).velocityMmS(), 5_000, "M80 300m velocity");
        assertDropWithin(-760_000L, samples.get(1).dropUm(), 150_000L, "M80 300m drop");

        // 600m: 479 m/s (-3.73 m)
        assertVelocityWithin(479_000, samples.get(2).velocityMmS(), 5_000, "M80 600m velocity");
        assertDropWithin(-3_730_000L, samples.get(2).dropUm(), 150_000L, "M80 600m drop");

        // 1000m: 323 m/s (-14.38 m)
        assertVelocityWithin(323_000, samples.get(3).velocityMmS(), 5_000, "M80 1000m velocity");
        assertDropWithin(-14_380_000L, samples.get(3).dropUm(), 150_000L, "M80 1000m drop");
    }

    @Test
    void m993GoldenTableRha100_300m() {
        List<ExternalBallistics.RangeSample> samples = ExternalBallistics.simulateToRanges(
                M993.refVelocityMmS(), M993.bcMilli(), M993.refVelocityMmS(), M993.rhaRefUm(),
                100_000_000L, 300_000_000L
        );
        assertEquals(2, samples.size());
        assertRhaWithin(18_200, samples.get(0).rhaUm(), 300, "M993 100m RHA");
        assertRhaWithin(14_200, samples.get(1).rhaUm(), 300, "M993 300m RHA");
    }

    @Test
    void m855InM4A1BarrelScaledGoldenTable100_300m() {
        InternalBallistics.InternalSolution internal = InternalBallistics.solveNominal(M855, 368);
        assertEquals(9_357, internal.barrelScaleBp());
        assertEquals(879_558, internal.muzzleVelocityMmS());

        List<ExternalBallistics.RangeSample> samples = ExternalBallistics.simulateToRanges(
                internal.muzzleVelocityMmS(), M855.bcMilli(), M855.refVelocityMmS(), M855.rhaRefUm(),
                100_000_000L, 300_000_000L
        );
        assertEquals(2, samples.size());
        assertVelocityWithin(789_000, samples.get(0).velocityMmS(), 5_000, "M855 M4A1 100m velocity");
        assertVelocityWithin(625_000, samples.get(1).velocityMmS(), 5_000, "M855 M4A1 300m velocity");
    }

    @Test
    void m903GoldenTableRha100_600_1000m() {
        List<ExternalBallistics.RangeSample> samples = ExternalBallistics.simulateToRanges(
                M903.refVelocityMmS(), M903.bcMilli(), M903.refVelocityMmS(), M903.rhaRefUm(),
                100_000_000L, 600_000_000L, 1_000_000_000L
        );
        assertEquals(3, samples.size());
        assertRhaWithin(38_800, samples.get(0).rhaUm(), 300, "M903 100m RHA");
        assertRhaWithin(25_400, samples.get(1).rhaUm(), 300, "M903 600m RHA");
        assertRhaWithin(17_500, samples.get(2).rhaUm(), 300, "M903 1000m RHA");
    }

    @Test
    void internalBallisticsEnergyImpulseTemperatureAndWorkmanship() {
        InternalBallistics.InternalSolution nominal = InternalBallistics.solveNominal(M80, 508);
        assertEquals(840_000, nominal.muzzleVelocityMmS());
        assertEquals(3_362L, nominal.totalEnergyJ());
        assertEquals(11_425L, nominal.recoilImpulseMNs());
        assertEquals(0, nominal.extraDispersion001Mrad());
        assertTrue(InternalBallistics.isChamberPressureSafe(nominal.effectiveChamberPressurePa(), 450_000_000L));

        // +20K (40°C = 3132): +2.4% -> 10_240 bp
        InternalBallistics.InternalSolution hot = InternalBallistics.solve(M80, 508, 3_132, 8);
        assertEquals(10_240, hot.tempScaleBp());
        assertTrue(hot.muzzleVelocityMmS() > nominal.muzzleVelocityMmS());
        assertTrue(hot.effectiveChamberPressurePa() > nominal.effectiveChamberPressurePa());

        // -20K (0°C = 2732): -2.4% -> 9_760 bp
        InternalBallistics.InternalSolution cold = InternalBallistics.solve(M80, 508, 2_732, 8);
        assertEquals(9_760, cold.tempScaleBp());
        assertTrue(cold.muzzleVelocityMmS() < nominal.muzzleVelocityMmS());

        // Workmanship deficit adds dispersion (~0.5 MOA per deficit) and lowers gas seal
        InternalBallistics.InternalSolution worn = InternalBallistics.solve(M80, 508, MigConstants.AMBIENT_TEMP_01K, 4);
        assertTrue(worn.muzzleVelocityMmS() < nominal.muzzleVelocityMmS());
        assertTrue(worn.extraDispersion001Mrad() >= 58);
    }

    @Test
    void stepTick50msMatchesTwo25msSubsteps() {
        ExternalBallistics.ProjectileState init = new ExternalBallistics.ProjectileState(
                0L, 1_500_000L, 0L,
                840_000, 0, 0,
                M80.bcMilli(), M80.refVelocityMmS(), M80.rhaRefUm(), 0L
        );
        ExternalBallistics.ProjectileState twoSubsteps = ExternalBallistics.stepSubstep25ms(
                ExternalBallistics.stepSubstep25ms(init).current()
        ).current();
        ExternalBallistics.BallisticStepResult oneTick = ExternalBallistics.stepTick50ms(init);

        assertEquals(twoSubsteps, oneTick.current());
        assertEquals(50L, oneTick.current().elapsedMs());
        assertTrue(oneTick.supersonic());
    }

    private static void assertVelocityWithin(int expectedMmS, int actualMmS, int tolMmS, String label) {
        assertTrue(Math.abs(expectedMmS - actualMmS) <= tolMmS,
                label + ": expected " + expectedMmS + "±" + tolMmS + " mm/s, got " + actualMmS);
    }

    private static void assertDropWithin(long expectedUm, long actualUm, long tolUm, String label) {
        assertTrue(Math.abs(expectedUm - actualUm) <= tolUm,
                label + ": expected " + expectedUm + "±" + tolUm + " μm, got " + actualUm);
    }

    private static void assertRhaWithin(int expectedUm, int actualUm, int tolUm, String label) {
        assertTrue(Math.abs(expectedUm - actualUm) <= tolUm,
                label + ": expected " + expectedUm + "±" + tolUm + " μm, got " + actualUm);
    }
}
