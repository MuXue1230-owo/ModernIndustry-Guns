package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.Set;

/**
 * Pure weapon part / attachment specification (magazines, barrels, muzzle devices, underbarrels, optics).
 */
public record PartSpec(
        ResourceLocation id,
        String displayName,
        TechTier tier,
        AttachmentSlot slot,
        RailStandard railStandard,
        Set<ResourceLocation> compatibleCalibers,
        int dispersionModBp,
        int recoilModBp,
        int velocityModBp,
        int soundModBp,
        int capacity
) {
    public PartSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(railStandard, "railStandard");
        compatibleCalibers = Set.copyOf(compatibleCalibers);
    }
}
