package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.MigConstants;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Ballistic armor plate state stored in {@code mig:armor_plate}.
 */
public record ArmorPlateData(
        ResourceLocation plateId,
        int integrityBp
) {
    public ArmorPlateData {
        Objects.requireNonNull(plateId, "plateId");
        if (integrityBp < 0) integrityBp = 0;
        if (integrityBp > MigConstants.BP_ONE) integrityBp = MigConstants.BP_ONE;
    }

    public boolean isIntact() {
        return integrityBp > 0;
    }
}
