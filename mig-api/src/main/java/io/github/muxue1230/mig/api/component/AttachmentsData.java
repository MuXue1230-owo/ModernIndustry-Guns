package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Attachment binding payload stored in {@code mig:attachments}.
 * Preserves per-attachment {@code mi:workmanship}, {@code mi:heat_treatment},
 * {@code mi:temperature}, and wear across mount/unmount round-trips.
 */
public record AttachmentsData(
        Map<AttachmentSlot, ResourceLocation> attachedParts,
        boolean tacticalDeviceActive,
        Map<AttachmentSlot, PartMeta> partMeta
) {
    public static final AttachmentsData EMPTY = new AttachmentsData(Map.of(), false, Map.of());

    public record PartMeta(
            int wearBp,
            int workmanship,
            int heatTreatment,
            int temperature01K
    ) {
        public static final PartMeta DEFAULT = new PartMeta(
                0,
                MigConstants.DEFAULT_WORKMANSHIP,
                MigConstants.DEFAULT_HEAT_TREATMENT,
                MigConstants.AMBIENT_TEMP_01K
        );

        public PartMeta {
            wearBp = Math.max(0, Math.min(MigConstants.BP_ONE, wearBp));
            workmanship = Math.max(0, Math.min(MigConstants.MAX_WORKMANSHIP, workmanship));
            heatTreatment = Math.max(0, Math.min(MigConstants.MAX_HEAT_TREATMENT, heatTreatment));
            if (temperature01K < 0) temperature01K = 0;
        }
    }

    /** Backwards-compatible 2-arg constructor. */
    public AttachmentsData(Map<AttachmentSlot, ResourceLocation> attachedParts, boolean tacticalDeviceActive) {
        this(attachedParts, tacticalDeviceActive, Map.of());
    }

    public AttachmentsData {
        attachedParts = Map.copyOf(attachedParts);
        partMeta = Map.copyOf(partMeta);
    }

    public @Nullable ResourceLocation get(AttachmentSlot slot) {
        return attachedParts.get(slot);
    }

    public PartMeta meta(AttachmentSlot slot) {
        return partMeta.getOrDefault(slot, PartMeta.DEFAULT);
    }

    public AttachmentsData withSlot(AttachmentSlot slot, @Nullable ResourceLocation partId) {
        return withSlot(slot, partId, null);
    }

    public AttachmentsData withSlot(AttachmentSlot slot, @Nullable ResourceLocation partId, @Nullable PartMeta meta) {
        EnumMap<AttachmentSlot, ResourceLocation> copy = new EnumMap<>(AttachmentSlot.class);
        copy.putAll(attachedParts);
        EnumMap<AttachmentSlot, PartMeta> metaCopy = new EnumMap<>(AttachmentSlot.class);
        metaCopy.putAll(partMeta);
        if (partId == null) {
            copy.remove(slot);
            metaCopy.remove(slot);
        } else {
            copy.put(slot, partId);
            if (meta != null) {
                metaCopy.put(slot, meta);
            } else {
                metaCopy.remove(slot);
            }
        }
        return new AttachmentsData(copy, tacticalDeviceActive, metaCopy);
    }

    public AttachmentsData withTacticalDeviceActive(boolean active) {
        return new AttachmentsData(attachedParts, active, partMeta);
    }
}
