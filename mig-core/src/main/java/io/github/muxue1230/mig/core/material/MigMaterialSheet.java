package io.github.muxue1230.mig.core.material;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.math.MigFixedMath;

import java.util.Objects;

/**
 * Fixed-point material sheet implementing exact integer parity with MI Core {@code MaterialCatalogue.Sheet.effective(workmanship, treatment)}.
 */
public record MigMaterialSheet(
        String id,
        String family,
        int density,
        int solidusC,
        int boilingC,
        int specificHeat,
        int hardness,
        int conductivity,
        int strengthMpa,
        int toughness,
        int thermalMilli
) {
    private static final int[] TREATMENT_LIFE_BP = {10_000, 15_000, 8_000, 12_500};

    public MigMaterialSheet {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(family, "family");
        if (density <= 0) throw new IllegalArgumentException("density must be > 0");
        if (specificHeat <= 0) throw new IllegalArgumentException("specificHeat must be > 0");
        hardness = MigFixedMath.clamp(hardness, 0, 10);
        if (conductivity < 0) conductivity = 0;
        if (strengthMpa < 0) strengthMpa = 0;
        toughness = MigFixedMath.clamp(toughness, 0, 100);
        if (thermalMilli < 0) thermalMilli = 0;
    }

    /**
     * Exact integer parity with {@code MaterialCatalogue$Sheet.effective(int workmanship, int treatment)}.
     */
    public MigMaterialSheet effective(int workmanship, int treatment) {
        int w = MigFixedMath.clamp(workmanship, 0, MigConstants.MAX_WORKMANSHIP);
        int t = MigFixedMath.clamp(treatment, 0, MigConstants.MAX_HEAT_TREATMENT);
        if (w == MigConstants.DEFAULT_WORKMANSHIP && t == MigConstants.DEFAULT_HEAT_TREATMENT) {
            return this;
        }
        int deficit = MigConstants.MAX_WORKMANSHIP - w;
        int hardnessShift = switch (t) {
            case 1 -> 2;
            case 2 -> -1;
            case 3 -> 3;
            default -> 0;
        };
        int newHardness = MigFixedMath.clamp(hardness + hardnessShift - (deficit + 1) / 4, 0, 10);
        int newConductivity = reduced(conductivity, 4 * deficit);
        int newStrength = reduced(strengthMpa, 5 * deficit);
        int newToughness = reduced(toughness, 6 * deficit);
        int newThermalMilli = reduced(thermalMilli, 3 * deficit);
        return new MigMaterialSheet(
                id,
                family,
                density,
                solidusC,
                boilingC,
                specificHeat,
                newHardness,
                newConductivity,
                newStrength,
                newToughness,
                newThermalMilli
        );
    }

    /**
     * Matches {@code MiDataComponents.lifeFactor(ItemStack)} in basis points ({@code 10_000 = 1.0x}).
     */
    public static int lifeFactorBp(int workmanship, int treatment) {
        int w = MigFixedMath.clamp(workmanship, 0, MigConstants.MAX_WORKMANSHIP);
        int t = MigFixedMath.clamp(treatment, 0, MigConstants.MAX_HEAT_TREATMENT);
        int serviceFactorBp = ((8 + w) * 10_000) / 16;
        int treatmentBp = TREATMENT_LIFE_BP[t];
        return (serviceFactorBp * treatmentBp) / 10_000;
    }

    private static int reduced(int val, int pct) {
        return (int) ((val * (100L - pct) + 50L) / 100L);
    }
}
