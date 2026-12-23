package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Pure block ballistics behavior specification.
 *
 * @param id               block or tag identifier
 * @param isTag            true if {@code id} refers to a block tag
 * @param rhaUm            RHA equivalent thickness for full 1m block traversal in um
 * @param ricochetAngleDeg minimum incidence angle in degrees where ricochet becomes likely
 * @param shatters         true if fragile block shatters upon impact (e.g. glass)
 * @param spallBp          spall factor in basis points
 */
public record BlockBallisticsSpec(
        ResourceLocation id,
        boolean isTag,
        int rhaUm,
        int ricochetAngleDeg,
        boolean shatters,
        int spallBp
) {
    public BlockBallisticsSpec {
        Objects.requireNonNull(id, "id");
        if (rhaUm < 0) throw new IllegalArgumentException("rhaUm must be >= 0");
        if (ricochetAngleDeg < 0 || ricochetAngleDeg > 90) {
            throw new IllegalArgumentException("ricochetAngleDeg must be in [0, 90]");
        }
        if (spallBp < 0) throw new IllegalArgumentException("spallBp must be >= 0");
    }
}
