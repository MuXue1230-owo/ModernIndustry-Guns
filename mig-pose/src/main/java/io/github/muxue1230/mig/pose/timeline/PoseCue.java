package io.github.muxue1230.mig.pose.timeline;

import java.util.Objects;

/**
 * Sound or brass-ejection cue triggered along a {@link PoseTrack}.
 */
public record PoseCue(
        float normalizedTime,
        int tick,
        String cue
) {
    public PoseCue {
        Objects.requireNonNull(cue, "cue");
        if (normalizedTime < 0f) normalizedTime = 0f;
        if (normalizedTime > 1f) normalizedTime = 1f;
        if (tick < 0) tick = 0;
    }
}
