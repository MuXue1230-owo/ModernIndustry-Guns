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
        int heatTreatment,
        int temperature01K
) {
    /** Backwards-compatible 4-arg constructor defaulting {@code temperature01K} to ambient. */
    public InstalledServicePart(ResourceLocation partId, int wearBp, int workmanship, int heatTreatment) {
        this(partId, wearBp, workmanship, heatTreatment, MigConstants.AMBIENT_TEMP_01K);
    }

    public InstalledServicePart {
        Objects.requireNonNull(partId, "partId");
        wearBp = Math.max(0, Math.min(MigConstants.BP_ONE, wearBp));
        workmanship = Math.max(0, Math.min(MigConstants.MAX_WORKMANSHIP, workmanship));
        heatTreatment = Math.max(0, Math.min(MigConstants.MAX_HEAT_TREATMENT, heatTreatment));
        if (temperature01K < 0) temperature01K = 0;
    }

    public InstalledServicePart withWearBp(int nextWearBp) {
        return new InstalledServicePart(partId, nextWearBp, workmanship, heatTreatment, temperature01K);
    }

    public InstalledServicePart withTemperature01K(int nextTemp01K) {
        return new InstalledServicePart(partId, wearBp, workmanship, heatTreatment, nextTemp01K);
    }

    public boolean isWornOut() {
        return wearBp >= MigConstants.BP_ONE;
    }
}
