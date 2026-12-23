package io.github.muxue1230.mig.pose.timeline;

import io.github.muxue1230.mig.pose.hierarchy.Transform6D;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Single pose keyframe at {@code normalizedTime ∈ [0, 1]} (and equivalent {@code timeMs} / {@code tick}).
 */
public record PoseKeyframe(
        float normalizedTime,
        float timeMs,
        int tick,
        Map<String, Transform6D> boneTransforms,
        List<String> cues
) {
    public PoseKeyframe {
        if (normalizedTime < 0f) normalizedTime = 0f;
        if (normalizedTime > 1f) normalizedTime = 1f;
        if (timeMs < 0f) timeMs = 0f;
        if (tick < 0) tick = 0;
        Objects.requireNonNull(boneTransforms, "boneTransforms");
        Objects.requireNonNull(cues, "cues");
        boneTransforms = Collections.unmodifiableMap(new LinkedHashMap<>(boneTransforms));
        cues = List.copyOf(cues);
    }

    public static PoseKeyframe ofNormalized(
            float normalizedTime,
            float durationMs,
            Map<String, Transform6D> boneTransforms,
            List<String> cues
    ) {
        float clampedNorm = Math.max(0f, Math.min(1f, normalizedTime));
        float tMs = clampedNorm * Math.max(0f, durationMs);
        int tick = Math.round(tMs / 50.0f);
        return new PoseKeyframe(clampedNorm, tMs, tick, boneTransforms, cues);
    }

    public static PoseKeyframe ofMs(
            float timeMs,
            float durationMs,
            Map<String, Transform6D> boneTransforms,
            List<String> cues
    ) {
        float norm = durationMs > 0f ? Math.max(0f, Math.min(1f, timeMs / durationMs)) : 0f;
        int tick = Math.round(Math.max(0f, timeMs) / 50.0f);
        return new PoseKeyframe(norm, Math.max(0f, timeMs), tick, boneTransforms, cues);
    }
}
