package io.github.muxue1230.mig.pose.hierarchy;

import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Named pivot node inside a {@link PartHierarchy}.
 */
public record BoneNode(
        String name,
        @Nullable String parent,
        float pivotX,
        float pivotY,
        float pivotZ
) {
    public static final String RECEIVER = "receiver";
    public static final String BOLT = "bolt";
    public static final String CHARGING_HANDLE = "charging_handle";
    public static final String TRIGGER = "trigger";
    public static final String MAGAZINE = "magazine";
    public static final String BARREL = "barrel";
    public static final String OPTIC = "optic";
    public static final String MUZZLE = "muzzle";
    public static final String UNDERBARREL = "underbarrel";
    public static final String HAND_L = "hand_l";
    public static final String HAND_R = "hand_r";

    public static final List<String> CANONICAL_BONES = List.of(
            RECEIVER,
            BOLT,
            CHARGING_HANDLE,
            TRIGGER,
            MAGAZINE,
            BARREL,
            OPTIC,
            MUZZLE,
            UNDERBARREL,
            HAND_L,
            HAND_R
    );

    public BoneNode {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("BoneNode name must not be blank");
        }
        if (parent != null && parent.isBlank()) {
            parent = null;
        }
    }
}
