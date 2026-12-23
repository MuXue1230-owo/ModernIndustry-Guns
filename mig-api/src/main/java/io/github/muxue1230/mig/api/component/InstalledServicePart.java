package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.MigConstants;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Individual replaceable service part state preserving exact wear, {@code mi:workmanship},
 * and {@code mi:heat_treatment} independently from the firearm receiver.
 */
public record InstalledServicePart(
        ResourceLocation partId,
        int wearBp,
        int workmanship,
        int heatTreatment
) {
    public InstalledServicePart {
        Objects.requireNonNull(partId, "partId");
        wearBp = Math.max(0, Math.min(MigConstants.BP_ONE, wearBp));
        workmanship = Math.max(0, Math.min(MigConstants.MAX_WORKMANSHIP, workmanship));
        heatTreatment = Math.max(0, Math.min(MigConstants.MAX_HEAT_TREATMENT, heatTreatment));
    }

    public InstalledServicePart withWearBp(int nextWearBp) {
        return new InstalledServicePart(partId, nextWearBp, workmanship, heatTreatment);
    }

    public boolean isWornOut() {
        return wearBp >= MigConstants.BP_ONE;
    }
}
