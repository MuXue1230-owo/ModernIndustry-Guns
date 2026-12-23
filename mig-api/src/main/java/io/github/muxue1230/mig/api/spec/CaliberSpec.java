package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Pure specification for a firearm caliber.
 *
 * @param id          canonical caliber ID (e.g. mig:caliber_556x45)
 * @param displayName human-readable name
 * @param boreUm      bore diameter in micrometers
 */
public record CaliberSpec(
        ResourceLocation id,
        String displayName,
        int boreUm
) {
    public CaliberSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        if (boreUm <= 0) throw new IllegalArgumentException("boreUm must be > 0");
    }
}
