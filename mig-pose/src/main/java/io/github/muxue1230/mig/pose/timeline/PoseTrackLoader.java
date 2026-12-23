package io.github.muxue1230.mig.pose.timeline;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.pose.hierarchy.BoneNode;
import io.github.muxue1230.mig.pose.hierarchy.PartHierarchy;
import io.github.muxue1230.mig.pose.hierarchy.Transform6D;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Parser and reloadable snapshot holder for {@code assets/mig/mig/pose/*.json}.
 */
public final class PoseTrackLoader {
    private static final Gson GSON = new Gson();
    private static final Set<String> KEYFRAME_META_KEYS = Set.of("t_ms", "t_norm", "t_ticks", "cue", "cues");
    private static volatile Snapshot snapshot = Snapshot.EMPTY;

    public record Snapshot(Map<ResourceLocation, PoseTimeline> timelines) {
        public static final Snapshot EMPTY = new Snapshot(Map.of());

        public Snapshot {
            Objects.requireNonNull(timelines, "timelines");
            timelines = Collections.unmodifiableMap(new LinkedHashMap<>(timelines));
        }

        public int size() {
            return timelines.size();
        }

        public Optional<PoseTimeline> find(ResourceLocation id) {
            Objects.requireNonNull(id, "id");
            return Optional.ofNullable(timelines.get(id));
        }

        public PoseTimeline resolveForWeapon(@Nullable WeaponSpec weapon) {
            if (weapon == null) {
                return PoseTimeline.defaultTimeline();
            }
            PoseTimeline exact = timelines.get(weapon.id());
            if (exact != null) {
                return exact;
            }
            ResourceLocation archetypeId = archetypeForWeapon(weapon);
            PoseTimeline archetype = timelines.get(archetypeId);
            if (archetype != null) {
                return archetype;
            }
            return PoseTimeline.defaultTimeline();
        }
    }

    private PoseTrackLoader() {}

    public static Snapshot currentSnapshot() {
        return snapshot;
    }

    public static Map<ResourceLocation, PoseTimeline> get() {
        return snapshot.timelines();
    }

    public static void updateSnapshot(Map<ResourceLocation, PoseTimeline> loaded) {
        Objects.requireNonNull(loaded, "loaded");
        applySnapshot(new Snapshot(loaded));
    }

    /**
     * Purely parses all pose timeline JSONs into an immutable {@link Snapshot} without
     * mutating the active live snapshot (safe to run on async resource reload worker threads).
     */
    public static Snapshot parseAll(Map<ResourceLocation, String> rawJsonById) {
        Objects.requireNonNull(rawJsonById, "rawJsonById");
        Map<ResourceLocation, PoseTimeline> loaded = new LinkedHashMap<>();
        rawJsonById.forEach((id, json) -> {
            PoseTimeline timeline = parseTimeline(id, json);
            loaded.put(timeline.id(), timeline);
        });
        return new Snapshot(loaded);
    }

    /**
     * Atomically swaps the live snapshot (intended for the main thread's reload {@code apply()}).
     */
    public static void applySnapshot(Snapshot prepared) {
        Objects.requireNonNull(prepared, "prepared");
        snapshot = prepared;
    }

    public static Map<ResourceLocation, PoseTimeline> loadAll(Map<ResourceLocation, String> poseJsonById) {
        Snapshot prepared = parseAll(poseJsonById);
        applySnapshot(prepared);
        return prepared.timelines();
    }

    public static Optional<PoseTimeline> find(ResourceLocation id) {
        return snapshot.find(id);
    }

    /**
     * Resolves a {@link PoseTimeline} for {@code weapon} in priority order:
     * exact weapon ID -> weapon archetype -> built-in default timeline.
     */
    public static PoseTimeline resolveForWeapon(@Nullable WeaponSpec weapon) {
        return snapshot.resolveForWeapon(weapon);
    }

    public static ResourceLocation archetypeForWeapon(WeaponSpec weapon) {
        String action = weapon.feedAction();
        String cal = weapon.caliberId().getPath();
        if (action.contains("tube_pump") || cal.equals("caliber_12ga")) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_shotgun");
        }
        if (cal.equals("caliber_127x99") || weapon.openBolt()) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_heavy");
        }
        if (action.contains("bolt") && (cal.equals("caliber_338lm") || cal.equals("caliber_762x54r") || cal.equals("caliber_762x51"))) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_sniper");
        }
        if (weapon.barrelMm() >= 600) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_heavy");
        }
        if (weapon.barrelMm() <= 165) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_pistol");
        }
        if (weapon.barrelMm() <= 270 && (cal.equals("caliber_9x19") || cal.equals("caliber_45acp") || cal.equals("caliber_57x28"))) {
            return ResourceLocation.fromNamespaceAndPath("mig", "default_smg");
        }
        return ResourceLocation.fromNamespaceAndPath("mig", "default_rifle");
    }

    public static PoseTimeline parseTimeline(ResourceLocation resourceId, String json) {
        Objects.requireNonNull(resourceId, "resourceId");
        Objects.requireNonNull(json, "json");
        JsonObject root = GSON.fromJson(json, JsonObject.class);
        if (root == null) {
            throw new IllegalArgumentException("Empty pose JSON for " + resourceId);
        }

        ResourceLocation id = root.has("id")
                ? ResourceLocation.parse(root.get("id").getAsString())
                : resourceId;
        boolean openBolt = root.has("open_bolt") && root.get("open_bolt").getAsBoolean();
        float eyeReliefM = root.has("eye_relief_m") ? root.get("eye_relief_m").getAsFloat() : 0.075f;

        PartHierarchy hierarchy = PartHierarchy.defaultWeaponHierarchy();
        if (root.has("bones") && root.get("bones").isJsonArray()) {
            List<BoneNode> nodes = new ArrayList<>();
            for (JsonElement el : root.getAsJsonArray("bones")) {
                JsonObject bObj = el.getAsJsonObject();
                String name = bObj.get("name").getAsString();
                String parent = (bObj.has("parent") && !bObj.get("parent").isJsonNull())
                        ? bObj.get("parent").getAsString()
                        : null;
                float[] pivot = readVec3(bObj.get("pivot"));
                nodes.add(new BoneNode(name, parent, pivot[0], pivot[1], pivot[2]));
            }
            if (!nodes.isEmpty()) {
                hierarchy = PartHierarchy.of(nodes);
            }
        }

        Map<String, PoseTrack> namedTracks = new LinkedHashMap<>();
        if (root.has("animations") && root.get("animations").isJsonObject()) {
            JsonObject anims = root.getAsJsonObject("animations");
            for (Map.Entry<String, JsonElement> entry : anims.entrySet()) {
                String trackName = entry.getKey();
                JsonObject trackObj = entry.getValue().getAsJsonObject();
                namedTracks.put(trackName, parseTrack(trackName, trackObj));
            }
        }

        Map<WeaponFsmState, PoseTrack> stateTracks = PoseTimeline.bindStateTracks(
                namedTracks,
                PoseTimeline.defaultTimeline().stateTracks()
        );
        return new PoseTimeline(id, openBolt, eyeReliefM, hierarchy, namedTracks, stateTracks);
    }

    public static PoseTrack parseTrack(String name, JsonObject trackObj) {
        float durationMs;
        if (trackObj.has("duration_ms")) {
            durationMs = trackObj.get("duration_ms").getAsFloat();
        } else if (trackObj.has("duration_ticks")) {
            durationMs = trackObj.get("duration_ticks").getAsFloat() * 50.0f;
        } else {
            durationMs = 1000.0f;
        }
        boolean loop = trackObj.has("loop") && trackObj.get("loop").getAsBoolean();
        InterpolationMode mode = trackObj.has("interpolation")
                ? InterpolationMode.fromString(trackObj.get("interpolation").getAsString())
                : InterpolationMode.LINEAR;

        List<PoseKeyframe> keyframes = new ArrayList<>();
        if (trackObj.has("keyframes") && trackObj.get("keyframes").isJsonArray()) {
            for (JsonElement kfEl : trackObj.getAsJsonArray("keyframes")) {
                JsonObject kfObj = kfEl.getAsJsonObject();
                float normTime;
                float tMs;
                if (kfObj.has("t_ms")) {
                    tMs = kfObj.get("t_ms").getAsFloat();
                    normTime = durationMs > 0f ? Math.max(0f, Math.min(1f, tMs / durationMs)) : 0f;
                } else if (kfObj.has("t_ticks")) {
                    tMs = kfObj.get("t_ticks").getAsFloat() * 50.0f;
                    normTime = durationMs > 0f ? Math.max(0f, Math.min(1f, tMs / durationMs)) : 0f;
                } else if (kfObj.has("t_norm")) {
                    normTime = Math.max(0f, Math.min(1f, kfObj.get("t_norm").getAsFloat()));
                    tMs = normTime * durationMs;
                } else {
                    normTime = 0f;
                    tMs = 0f;
                }
                int tick = Math.round(tMs / 50.0f);

                List<String> cues = new ArrayList<>();
                if (kfObj.has("cue") && !kfObj.get("cue").isJsonNull()) {
                    cues.add(kfObj.get("cue").getAsString());
                }
                if (kfObj.has("cues") && kfObj.get("cues").isJsonArray()) {
                    for (JsonElement cEl : kfObj.getAsJsonArray("cues")) {
                        cues.add(cEl.getAsString());
                    }
                }

                Map<String, Transform6D> boneTransforms = new LinkedHashMap<>();
                for (Map.Entry<String, JsonElement> bEntry : kfObj.entrySet()) {
                    String key = bEntry.getKey();
                    if (KEYFRAME_META_KEYS.contains(key) || !bEntry.getValue().isJsonObject()) {
                        continue;
                    }
                    JsonObject trObj = bEntry.getValue().getAsJsonObject();
                    float[] pos = trObj.has("pos") ? readVec3(trObj.get("pos")) : new float[]{0f, 0f, 0f};
                    float[] rot = trObj.has("rot") ? readVec3(trObj.get("rot")) : new float[]{0f, 0f, 0f};
                    boneTransforms.put(key, new Transform6D(pos[0], pos[1], pos[2], rot[0], rot[1], rot[2]));
                }
                keyframes.add(new PoseKeyframe(normTime, tMs, tick, boneTransforms, cues));
            }
        }
        return new PoseTrack(name, durationMs, loop, mode, keyframes);
    }

    private static float[] readVec3(@Nullable JsonElement el) {
        if (el == null || !el.isJsonArray()) {
            return new float[]{0f, 0f, 0f};
        }
        JsonArray arr = el.getAsJsonArray();
        float x = arr.size() > 0 ? arr.get(0).getAsFloat() : 0f;
        float y = arr.size() > 1 ? arr.get(1).getAsFloat() : 0f;
        float z = arr.size() > 2 ? arr.get(2).getAsFloat() : 0f;
        return new float[]{x, y, z};
    }
}
