package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Objects;

/**
 * Pure optic specification.
 *
 * @param id                  canonical optic item ID
 * @param displayName         display name
 * @param tier                tech tier
 * @param railStandard        required mounting rail standard
 * @param magnificationStepsBp magnification steps in bp (10000 = 1x, 40000 = 4x, 80000 = 8x)
 * @param eyeReliefUm         nominal eye relief in micrometers
 * @param thermal             true if thermal imaging capable (e.g. PAS-13)
 * @param zeroMinM            minimum zeroing distance in meters
 * @param zeroMaxM            maximum zeroing distance in meters
 * @param zeroStepM           zeroing adjustment increment in meters
 */
public record OpticSpec(
        ResourceLocation id,
        String displayName,
        TechTier tier,
        RailStandard railStandard,
        List<Integer> magnificationStepsBp,
        int eyeReliefUm,
        boolean thermal,
        int zeroMinM,
        int zeroMaxM,
        int zeroStepM
) {
    public OpticSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(railStandard, "railStandard");
        magnificationStepsBp = List.copyOf(magnificationStepsBp);
        if (magnificationStepsBp.isEmpty()) throw new IllegalArgumentException("magnificationStepsBp must not be empty");
        if (eyeReliefUm <= 0) throw new IllegalArgumentException("eyeReliefUm must be > 0");
        if (zeroMinM < 0 || zeroMaxM < zeroMinM || zeroStepM <= 0) {
            throw new IllegalArgumentException("Invalid zeroing bounds");
        }
    }
}
