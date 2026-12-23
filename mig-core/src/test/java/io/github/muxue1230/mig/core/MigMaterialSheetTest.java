package io.github.muxue1230.mig.core;

import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class MigMaterialSheetTest {
    private static final MigMaterialSheet ALLOY_STEEL = new MigMaterialSheet(
            "mig:alloy_steel_barrel",
            "METAL",
            7850,
            1450,
            2860,
            470,
            7,
            35,
            740,
            70,
            35_000
    );

    @Test
    void defaultWorkmanshipAndNoTreatmentShortCircuits() {
        assertSame(ALLOY_STEEL, ALLOY_STEEL.effective(8, 0));
    }

    @Test
    void effectiveMatchesMiCoreIntegerParity() {
        // workmanship = 4 -> deficit = 4
        // treatment = 1 (quenched_tempered: +2 hardness, 1.5x life)
        // hardness = clamp(7 + 2 - (4 + 1)/4, 0, 10) = clamp(9 - 1, 0, 10) = 8
        // conductivity = (35 * (100 - 16) + 50) / 100 = (35 * 84 + 50) / 100 = 2990 / 100 = 29
        // strength = (740 * (100 - 20) + 50) / 100 = (740 * 80 + 50) / 100 = 592
        // toughness = (70 * (100 - 24) + 50) / 100 = (70 * 76 + 50) / 100 = 5370 / 100 = 53
        // thermalMilli = (35000 * (100 - 12) + 50) / 100 = 30800
        MigMaterialSheet eff = ALLOY_STEEL.effective(4, 1);
        assertEquals(8, eff.hardness());
        assertEquals(29, eff.conductivity());
        assertEquals(592, eff.strengthMpa());
        assertEquals(53, eff.toughness());
        assertEquals(30_800, eff.thermalMilli());

        // Life factor: serviceFactor = (8 + 4) * 10000 / 16 = 7500; treatment = 15000 -> 11250
        assertEquals(11_250, MigMaterialSheet.lifeFactorBp(4, 1));
        assertEquals(10_000, MigMaterialSheet.lifeFactorBp(8, 0));
        assertEquals(8_000, MigMaterialSheet.lifeFactorBp(8, 2));
        assertEquals(12_500, MigMaterialSheet.lifeFactorBp(8, 3));
    }

    @Test
    void clampsOutOfRangeInputs() {
        MigMaterialSheet worst = ALLOY_STEEL.effective(-5, 99);
        assertEquals(ALLOY_STEEL.effective(0, 3), worst);
    }
}
