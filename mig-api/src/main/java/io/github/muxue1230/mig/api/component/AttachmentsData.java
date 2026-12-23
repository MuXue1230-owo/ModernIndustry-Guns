package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

/**
 * Pure attachment binding payload stored in {@code mig:attachments}.
 */
public record AttachmentsData(
        Map<AttachmentSlot, ResourceLocation> attachedParts,
        boolean tacticalDeviceActive
) {
    public static final AttachmentsData EMPTY = new AttachmentsData(Map.of(), false);

    public AttachmentsData {
        attachedParts = Map.copyOf(attachedParts);
    }

    public @Nullable ResourceLocation get(AttachmentSlot slot) {
        return attachedParts.get(slot);
    }

    public AttachmentsData withSlot(AttachmentSlot slot, @Nullable ResourceLocation partId) {
        EnumMap<AttachmentSlot, ResourceLocation> copy = new EnumMap<>(AttachmentSlot.class);
        copy.putAll(attachedParts);
        if (partId == null) {
            copy.remove(slot);
        } else {
            copy.put(slot, partId);
        }
        return new AttachmentsData(copy, tacticalDeviceActive);
    }

    public AttachmentsData withTacticalDeviceActive(boolean active) {
        return new AttachmentsData(attachedParts, active);
    }
}
