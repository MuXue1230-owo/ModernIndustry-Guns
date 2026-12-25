package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Installed replaceable service parts stored in {@code mig:service_parts}.
 * Swapping any slot preserves receiver {@code mi:workmanship}/{@code mi:heat_treatment},
 * attachments, optic zeroing, magazine contents, and all other service slots.
 */
public record ServicePartsData(
        Map<ServicePartSlot, InstalledServicePart> parts
) {
    public static final ServicePartsData EMPTY = new ServicePartsData(Map.of());

    public ServicePartsData {
        parts = Map.copyOf(parts);
    }

    public @Nullable InstalledServicePart get(ServicePartSlot slot) {
        return parts.get(slot);
    }

    public ServicePartsData withPart(ServicePartSlot slot, @Nullable InstalledServicePart part) {
        EnumMap<ServicePartSlot, InstalledServicePart> copy = new EnumMap<>(ServicePartSlot.class);
        copy.putAll(parts);
        if (part == null) {
            copy.remove(slot);
        } else {
            copy.put(slot, part);
        }
        return new ServicePartsData(copy);
    }

    public ServicePartsData withWear(ServicePartSlot slot, int wearBp) {
        InstalledServicePart cur = parts.get(slot);
        if (cur == null) {
            return this;
        }
        return withPart(slot, cur.withWearBp(wearBp));
    }

    public int wearBp(ServicePartSlot slot) {
        InstalledServicePart cur = parts.get(slot);
        return cur != null ? cur.wearBp() : 0;
    }

    public boolean hasWornOutPart() {
        for (InstalledServicePart part : parts.values()) {
            if (part.isWornOut()) {
                return true;
            }
        }
        return false;
    }
}
