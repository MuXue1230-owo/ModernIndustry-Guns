package io.github.muxue1230.mig.pose.timeline;

import io.github.muxue1230.mig.pose.hierarchy.Transform6D;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Keyframe animation track supporting {@code linear} and {@code cubic} (time-scaled Catmull-Rom Hermite)
 * interpolation and sound/eject cue emission by normalized time or tick.
 */
public final class PoseTrack {
    private final String name;
    private final float durationMs;
    private final boolean loop;
    private final InterpolationMode interpolation;
    private final List<PoseKeyframe> keyframes;
    private final Set<String> animatedBones;
    private final List<PoseCue> allCues;

    public PoseTrack(
            String name,
            float durationMs,
            boolean loop,
            InterpolationMode interpolation,
            List<PoseKeyframe> keyframes
    ) {
        this.name = Objects.requireNonNull(name, "name");
        this.durationMs = Math.max(1.0f, durationMs);
        this.loop = loop;
        this.interpolation = Objects.requireNonNull(interpolation, "interpolation");
        Objects.requireNonNull(keyframes, "keyframes");

        List<PoseKeyframe> sorted = new ArrayList<>(keyframes);
        sorted.sort(Comparator.comparingDouble(PoseKeyframe::normalizedTime));
        this.keyframes = List.copyOf(sorted);

        Set<String> bones = new LinkedHashSet<>();
        List<PoseCue> cues = new ArrayList<>();
        for (PoseKeyframe kf : this.keyframes) {
            bones.addAll(kf.boneTransforms().keySet());
            for (String cue : kf.cues()) {
                cues.add(new PoseCue(kf.normalizedTime(), kf.tick(), cue));
            }
        }
        this.animatedBones = Collections.unmodifiableSet(bones);
        this.allCues = List.copyOf(cues);
    }

    public String name() { return name; }
    public float durationMs() { return durationMs; }
    public int durationTicks() { return Math.max(1, Math.round(durationMs / 50.0f)); }
    public boolean loop() { return loop; }
    public InterpolationMode interpolation() { return interpolation; }
    public List<PoseKeyframe> keyframes() { return keyframes; }
    public Set<String> animatedBones() { return animatedBones; }
    public List<PoseCue> cues() { return allCues; }

    public Map<String, Transform6D> sampleAtMs(float timeMs) {
        return sample(timeMs / durationMs);
    }

    public Map<String, Transform6D> sampleAtTick(float tick) {
        return sample((tick * 50.0f) / durationMs);
    }

    /**
     * Evaluates all animated bones at {@code normalizedTime}.
     */
    public Map<String, Transform6D> sample(float normalizedTime) {
        if (keyframes.isEmpty()) {
            return Map.of();
        }
        float t = normalizeTime(normalizedTime);
        if (keyframes.size() == 1) {
            return fillAnimatedBones(keyframes.get(0).boneTransforms());
        }

        if (t <= keyframes.get(0).normalizedTime()) {
            return fillAnimatedBones(keyframes.get(0).boneTransforms());
        }
        int lastIdx = keyframes.size() - 1;
        if (t >= keyframes.get(lastIdx).normalizedTime()) {
            return fillAnimatedBones(keyframes.get(lastIdx).boneTransforms());
        }

        int i1 = 0;
        for (int i = 0; i < lastIdx; i++) {
            if (t >= keyframes.get(i).normalizedTime() && t <= keyframes.get(i + 1).normalizedTime()) {
                i1 = i;
                break;
            }
        }
        int i2 = i1 + 1;

        PoseKeyframe k1 = keyframes.get(i1);
        PoseKeyframe k2 = keyframes.get(i2);
        float dt = k2.normalizedTime() - k1.normalizedTime();
        float u = dt > 1e-6f ? (t - k1.normalizedTime()) / dt : 0f;

        if (interpolation == InterpolationMode.LINEAR) {
            Map<String, Transform6D> out = new LinkedHashMap<>(animatedBones.size());
            for (String bone : animatedBones) {
                Transform6D a = k1.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
                Transform6D b = k2.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
                out.put(bone, a.lerp(b, u));
            }
            return Collections.unmodifiableMap(out);
        }

        // CUBIC Catmull-Rom / time-scaled cubic Hermite interpolation
        PoseKeyframe k0 = pickPrevControl(i1);
        PoseKeyframe k3 = pickNextControl(i2);
        float t0 = (i1 == 0 && loop && keyframes.size() >= 3) ? k0.normalizedTime() - 1.0f : k0.normalizedTime();
        float t1 = k1.normalizedTime();
        float t2 = k2.normalizedTime();
        float t3 = (i2 == lastIdx && loop && keyframes.size() >= 3) ? k3.normalizedTime() + 1.0f : k3.normalizedTime();

        Map<String, Transform6D> out = new LinkedHashMap<>(animatedBones.size());
        for (String bone : animatedBones) {
            Transform6D p0 = k0.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
            Transform6D p1 = k1.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
            Transform6D p2 = k2.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
            Transform6D p3 = k3.boneTransforms().getOrDefault(bone, Transform6D.IDENTITY);
            out.put(bone, evalCubicHermite(p0, p1, p2, p3, t0, t1, t2, t3, u, keyframes.size() == 2));
        }
        return Collections.unmodifiableMap(out);
    }

    /**
     * Returns cues whose normalized time falls inside {@code (prevNormTime, currNormTime]} (handling loop wrap).
     */
    public List<PoseCue> collectCues(float prevNormTime, float currNormTime) {
        if (allCues.isEmpty()) {
            return List.of();
        }
        float prev = normalizeTime(prevNormTime);
        float curr = normalizeTime(currNormTime);
        List<PoseCue> fired = new ArrayList<>();
        if (curr >= prev) {
            for (PoseCue cue : allCues) {
                if (cue.normalizedTime() > prev && cue.normalizedTime() <= curr) {
                    fired.add(cue);
                }
            }
        } else if (loop) {
            for (PoseCue cue : allCues) {
                if (cue.normalizedTime() > prev || cue.normalizedTime() <= curr) {
                    fired.add(cue);
                }
            }
        }
        return List.copyOf(fired);
    }

    /**
     * Returns cues whose tick falls inside {@code (prevTick, currTick]}.
     */
    public List<PoseCue> collectCuesByTick(int prevTick, int currTick) {
        if (allCues.isEmpty() || currTick <= prevTick) {
            return List.of();
        }
        List<PoseCue> fired = new ArrayList<>();
        for (PoseCue cue : allCues) {
            if (cue.tick() > prevTick && cue.tick() <= currTick) {
                fired.add(cue);
            }
        }
        return List.copyOf(fired);
    }

    private float normalizeTime(float normalizedTime) {
        if (loop) {
            float mod = normalizedTime % 1.0f;
            return mod < 0f ? mod + 1.0f : mod;
        }
        return Math.max(0f, Math.min(1f, normalizedTime));
    }

    private PoseKeyframe pickPrevControl(int i1) {
        if (i1 > 0) {
            return keyframes.get(i1 - 1);
        }
        if (loop && keyframes.size() >= 3) {
            return keyframes.get(keyframes.size() - 2);
        }
        return keyframes.get(0);
    }

    private PoseKeyframe pickNextControl(int i2) {
        int last = keyframes.size() - 1;
        if (i2 < last) {
            return keyframes.get(i2 + 1);
        }
        if (loop && keyframes.size() >= 3) {
            return keyframes.get(1);
        }
        return keyframes.get(last);
    }

    private Map<String, Transform6D> fillAnimatedBones(Map<String, Transform6D> base) {
        Map<String, Transform6D> out = new LinkedHashMap<>(animatedBones.size());
        for (String bone : animatedBones) {
            out.put(bone, base.getOrDefault(bone, Transform6D.IDENTITY));
        }
        return Collections.unmodifiableMap(out);
    }

    private static Transform6D evalCubicHermite(
            Transform6D p0, Transform6D p1, Transform6D p2, Transform6D p3,
            float t0, float t1, float t2, float t3,
            float u, boolean twoPointEase
    ) {
        return new Transform6D(
                hermiteScalar(p0.x(), p1.x(), p2.x(), p3.x(), t0, t1, t2, t3, u, twoPointEase),
                hermiteScalar(p0.y(), p1.y(), p2.y(), p3.y(), t0, t1, t2, t3, u, twoPointEase),
                hermiteScalar(p0.z(), p1.z(), p2.z(), p3.z(), t0, t1, t2, t3, u, twoPointEase),
                hermiteScalar(p0.pitchDeg(), p1.pitchDeg(), p2.pitchDeg(), p3.pitchDeg(), t0, t1, t2, t3, u, twoPointEase),
                hermiteScalar(p0.yawDeg(), p1.yawDeg(), p2.yawDeg(), p3.yawDeg(), t0, t1, t2, t3, u, twoPointEase),
                hermiteScalar(p0.rollDeg(), p1.rollDeg(), p2.rollDeg(), p3.rollDeg(), t0, t1, t2, t3, u, twoPointEase)
        );
    }

    private static float hermiteScalar(
            float y0, float y1, float y2, float y3,
            float t0, float t1, float t2, float t3,
            float u, boolean twoPointEase
    ) {
        float dt12 = t2 - t1;
        if (dt12 <= 1e-6f) {
            return y1;
        }
        float m1;
        float m2;
        if (twoPointEase) {
            // Smooth ease-in-out cubic Hermite for 2-keyframe tracks (e.g. ADS blend)
            m1 = 0f;
            m2 = 0f;
        } else {
            float dt02 = t2 - t0;
            float dt13 = t3 - t1;
            m1 = dt02 > 1e-6f ? ((y2 - y0) / dt02) * dt12 : 0f;
            m2 = dt13 > 1e-6f ? ((y3 - y1) / dt13) * dt12 : 0f;
        }

        float u2 = u * u;
        float u3 = u2 * u;
        float h00 = 2f * u3 - 3f * u2 + 1f;
        float h10 = u3 - 2f * u2 + u;
        float h01 = -2f * u3 + 3f * u2;
        float h11 = u3 - u2;
        return h00 * y1 + h10 * m1 + h01 * y2 + h11 * m2;
    }
}
