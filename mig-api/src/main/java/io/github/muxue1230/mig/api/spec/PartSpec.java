package io.github.muxue1230.mig.api.spec;

import io.github.muxue1230.mig.api.MigConstants;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;
import java.util.Set;

/**
 * Pure weapon part / attachment specification (magazines, barrels, muzzle devices, underbarrels,
 * stocks, rail adapters, optics).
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
        int capacity,
        int adsSpeedModBp,
        int swayModBp,
        int heatModBp,
        RailStandard providesRail,
        boolean tacticalDevice
) {
    /** Backwards-compatible constructor for baseline attachments. */
    public PartSpec(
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
        this(
                id, displayName, tier, slot, railStandard, compatibleCalibers,
                dispersionModBp, recoilModBp, velocityModBp, soundModBp, capacity,
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE,
                RailStandard.NONE, false
        );
    }

    public PartSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(railStandard, "railStandard");
        providesRail = providesRail != null ? providesRail : RailStandard.NONE;
        compatibleCalibers = Set.copyOf(compatibleCalibers);
    }
}
