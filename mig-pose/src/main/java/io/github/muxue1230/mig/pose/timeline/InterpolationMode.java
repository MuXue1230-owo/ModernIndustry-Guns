package io.github.muxue1230.mig.pose.timeline;

/**
 * Keyframe interpolation mode for {@link PoseTrack}.
 */
public enum InterpolationMode {
    LINEAR,
    CUBIC;

    public static InterpolationMode fromString(String value) {
        if (value == null || value.isBlank()) {
            return LINEAR;
        }
        return switch (value.trim().toLowerCase()) {
            case "linear" -> LINEAR;
            case "cubic", "catmull_rom", "hermite" -> CUBIC;
            default -> throw new IllegalArgumentException("Unknown InterpolationMode: " + value);
        };
    }
}
