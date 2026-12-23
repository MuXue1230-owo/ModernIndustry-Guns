package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Pure NIJ ballistic armor plate specification.
 *
 * @param id            canonical plate item ID (e.g. mig:plate_nij_iii)
 * @param displayName   display name
 * @param tier          tech tier
 * @param level         NIJ rating
 * @param rhaUm         equivalent RHA thickness in um
 * @param maxIntegrityBp maximum plate integrity in bp (10000 = 100%)
 * @param massMg        plate mass in mg
 */
public record ArmorPlateSpec(
        ResourceLocation id,
        String displayName,
        TechTier tier,
        NijLevel level,
        int rhaUm,
        int maxIntegrityBp,
        long massMg
) {
    public ArmorPlateSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(level, "level");
        if (rhaUm <= 0) throw new IllegalArgumentException("rhaUm must be > 0");
        if (maxIntegrityBp <= 0) throw new IllegalArgumentException("maxIntegrityBp must be > 0");
        if (massMg <= 0) throw new IllegalArgumentException("massMg must be > 0");
    }
}
