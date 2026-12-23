package io.github.muxue1230.mig.pose.timeline;

import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.pose.hierarchy.BoneNode;
import io.github.muxue1230.mig.pose.hierarchy.PartHierarchy;
import io.github.muxue1230.mig.pose.hierarchy.Transform6D;
import net.minecraft.resources.ResourceLocation;

import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Complete pose definition for a firearm or archetype: {@link PartHierarchy} plus named {@link PoseTrack}s
 * and deterministic fallback tracks for all 12 {@link WeaponFsmState}s.
 */
public final class PoseTimeline {
    public static final ResourceLocation DEFAULT_ID = ResourceLocation.fromNamespaceAndPath("mig", "default_rifle");
    private static final PoseTimeline DEFAULT_TIMELINE = createDefaultTimeline();

    private final ResourceLocation id;
    private final boolean openBolt;
    private final float eyeReliefM;
    private final PartHierarchy hierarchy;
    private final Map<String, PoseTrack> namedTracks;
    private final Map<WeaponFsmState, PoseTrack> stateTracks;

    public PoseTimeline(
            ResourceLocation id,
            boolean openBolt,
            float eyeReliefM,
            PartHierarchy hierarchy,
            Map<String, PoseTrack> namedTracks,
            Map<WeaponFsmState, PoseTrack> stateTracks
    ) {
        this.id = Objects.requireNonNull(id, "id");
        this.openBolt = openBolt;
        this.eyeReliefM = eyeReliefM > 0f ? eyeReliefM : 0.075f;
        this.hierarchy = Objects.requireNonNull(hierarchy, "hierarchy");
        this.namedTracks = Collections.unmodifiableMap(new LinkedHashMap<>(namedTracks));
        EnumMap<WeaponFsmState, PoseTrack> filled = new EnumMap<>(WeaponFsmState.class);
        filled.putAll(stateTracks);
        // Ensure all 12 FSM states always have a valid track
        for (WeaponFsmState state : WeaponFsmState.values()) {
            filled.computeIfAbsent(state, s -> DEFAULT_TIMELINE.trackForState(s));
        }
        this.stateTracks = Collections.unmodifiableMap(filled);
    }

    public static PoseTimeline defaultTimeline() {
        return DEFAULT_TIMELINE;
    }

    public ResourceLocation id() { return id; }
    public boolean openBolt() { return openBolt; }
    public float eyeReliefM() { return eyeReliefM; }
    public PartHierarchy hierarchy() { return hierarchy; }
    public Map<String, PoseTrack> namedTracks() { return namedTracks; }
    public Map<WeaponFsmState, PoseTrack> stateTracks() { return stateTracks; }

    public Optional<PoseTrack> track(String name) {
        return Optional.ofNullable(namedTracks.get(name));
    }

    public PoseTrack trackForState(WeaponFsmState state) {
        Objects.requireNonNull(state, "state");
        return stateTracks.get(state);
    }

    public Map<String, Transform6D> sampleState(WeaponFsmState state, float normalizedTime) {
        return trackForState(state).sample(normalizedTime);
    }

    /**
     * Maps canonical track names from {@code assets/mig/mig/pose/*.json} (and explicit state names)
     * to all 12 {@link WeaponFsmState}s, using built-in fallbacks where absent.
     */
    public static Map<WeaponFsmState, PoseTrack> bindStateTracks(
            Map<String, PoseTrack> namedTracks,
            Map<WeaponFsmState, PoseTrack> fallbacks
    ) {
        EnumMap<WeaponFsmState, PoseTrack> bound = new EnumMap<>(WeaponFsmState.class);
        putIfPresent(bound, WeaponFsmState.IDLE, namedTracks, fallbacks, "idle");
        putIfPresent(bound, WeaponFsmState.READY, namedTracks, fallbacks, "ready", "idle");
        putIfPresent(bound, WeaponFsmState.FIRING, namedTracks, fallbacks, "firing", "fire");
        putIfPresent(bound, WeaponFsmState.CYCLING, namedTracks, fallbacks, "cycling", "fire");
        putIfPresent(bound, WeaponFsmState.BOLT_LOCKED_EMPTY, namedTracks, fallbacks, "bolt_locked_empty");
        putIfPresent(bound, WeaponFsmState.RELOADING_TAC, namedTracks, fallbacks, "reloading_tac", "reload_tac");
        putIfPresent(bound, WeaponFsmState.RELOADING_DRY, namedTracks, fallbacks, "reloading_dry", "reload_dry");
        putIfPresent(bound, WeaponFsmState.CHAMBERING, namedTracks, fallbacks, "chambering", "fault_clear");
        putIfPresent(bound, WeaponFsmState.FAULTED, namedTracks, fallbacks, "faulted");
        putIfPresent(bound, WeaponFsmState.CLEARING_STAGE_1, namedTracks, fallbacks, "clearing_stage_1", "fault_clear");
        putIfPresent(bound, WeaponFsmState.CLEARING_STAGE_2, namedTracks, fallbacks, "clearing_stage_2", "fault_clear");
        putIfPresent(bound, WeaponFsmState.INSPECTING, namedTracks, fallbacks, "inspecting", "inspect");
        return bound;
    }

    private static void putIfPresent(
            EnumMap<WeaponFsmState, PoseTrack> out,
            WeaponFsmState state,
            Map<String, PoseTrack> named,
            Map<WeaponFsmState, PoseTrack> fallbacks,
            String... keys
    ) {
        for (String k : keys) {
            PoseTrack t = named.get(k);
            if (t != null) {
                out.put(state, t);
                return;
            }
        }
        PoseTrack fb = fallbacks.get(state);
        if (fb != null) {
            out.put(state, fb);
        }
    }

    private static PoseTimeline createDefaultTimeline() {
        Map<String, PoseTrack> named = new LinkedHashMap<>();
        EnumMap<WeaponFsmState, PoseTrack> states = new EnumMap<>(WeaponFsmState.class);

        PoseTrack idle = new PoseTrack("idle", 1200f, true, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 1200f, Map.of(BoneNode.RECEIVER, Transform6D.IDENTITY), List.of()),
                PoseKeyframe.ofMs(600f, 1200f, Map.of(BoneNode.RECEIVER, new Transform6D(0f, -0.004f, 0f, 0.4f, 0f, 0f)), List.of()),
                PoseKeyframe.ofMs(1200f, 1200f, Map.of(BoneNode.RECEIVER, Transform6D.IDENTITY), List.of())
        ));
        PoseTrack ready = new PoseTrack("ready", 800f, true, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 800f, Map.of(BoneNode.RECEIVER, Transform6D.ofPosition(0f, 0f, -0.01f)), List.of()),
                PoseKeyframe.ofMs(400f, 800f, Map.of(BoneNode.RECEIVER, new Transform6D(0f, -0.002f, -0.01f, 0.15f, 0f, 0f)), List.of()),
                PoseKeyframe.ofMs(800f, 800f, Map.of(BoneNode.RECEIVER, Transform6D.ofPosition(0f, 0f, -0.01f)), List.of())
        ));
        PoseTrack ads = new PoseTrack("ads", 180f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 180f, Map.of(BoneNode.RECEIVER, Transform6D.ofPosition(0.16f, -0.10f, -0.25f)), List.of()),
                PoseKeyframe.ofMs(180f, 180f, Map.of(BoneNode.RECEIVER, Transform6D.ofPosition(0.0f, 0.0f, -0.18f)), List.of())
        ));
        PoseTrack firing = new PoseTrack("fire", 120f, false, InterpolationMode.LINEAR, List.of(
                PoseKeyframe.ofMs(0f, 120f, Map.of(
                        BoneNode.RECEIVER, Transform6D.IDENTITY,
                        BoneNode.BOLT, Transform6D.IDENTITY,
                        BoneNode.TRIGGER, Transform6D.IDENTITY
                ), List.of()),
                PoseKeyframe.ofMs(35f, 120f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(0f, 0.012f, 0.038f, 3.2f, 0f, 0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.065f),
                        BoneNode.TRIGGER, Transform6D.ofRotation(-14f, 0f, 0f)
                ), List.of("eject_brass")),
                PoseKeyframe.ofMs(120f, 120f, Map.of(
                        BoneNode.RECEIVER, Transform6D.IDENTITY,
                        BoneNode.BOLT, Transform6D.IDENTITY,
                        BoneNode.TRIGGER, Transform6D.IDENTITY
                ), List.of())
        ));
        PoseTrack cycling = new PoseTrack("cycling", 100f, false, InterpolationMode.LINEAR, List.of(
                PoseKeyframe.ofMs(0f, 100f, Map.of(BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f)), List.of()),
                PoseKeyframe.ofMs(100f, 100f, Map.of(BoneNode.BOLT, Transform6D.IDENTITY), List.of())
        ));
        PoseTrack boltLocked = new PoseTrack("bolt_locked_empty", 200f, false, InterpolationMode.LINEAR, List.of(
                PoseKeyframe.ofMs(0f, 200f, Map.of(
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.065f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.020f)
                ), List.of())
        ));
        PoseTrack reloadTac = new PoseTrack("reload_tac", 1600f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 1600f, Map.of(BoneNode.MAGAZINE, Transform6D.IDENTITY), List.of()),
                PoseKeyframe.ofMs(450f, 1600f, Map.of(BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.28f, 0.04f)), List.of("sound:mig:weapon.mag_out")),
                PoseKeyframe.ofMs(1150f, 1600f, Map.of(BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.28f, 0.04f)), List.of()),
                PoseKeyframe.ofMs(1500f, 1600f, Map.of(BoneNode.MAGAZINE, Transform6D.IDENTITY), List.of("sound:mig:weapon.mag_in")),
                PoseKeyframe.ofMs(1600f, 1600f, Map.of(BoneNode.MAGAZINE, Transform6D.IDENTITY), List.of())
        ));
        PoseTrack reloadDry = new PoseTrack("reload_dry", 2100f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 2100f, Map.of(
                        BoneNode.MAGAZINE, Transform6D.IDENTITY,
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f)
                ), List.of()),
                PoseKeyframe.ofMs(400f, 2100f, Map.of(
                        BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.32f, 0.06f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f)
                ), List.of("sound:mig:weapon.mag_out")),
                PoseKeyframe.ofMs(1350f, 2100f, Map.of(
                        BoneNode.MAGAZINE, Transform6D.IDENTITY,
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f)
                ), List.of("sound:mig:weapon.mag_in")),
                PoseKeyframe.ofMs(1750f, 2100f, Map.of(
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.060f)
                ), List.of()),
                PoseKeyframe.ofMs(2100f, 2100f, Map.of(
                        BoneNode.BOLT, Transform6D.IDENTITY,
                        BoneNode.CHARGING_HANDLE, Transform6D.IDENTITY
                ), List.of("sound:mig:weapon.bolt_rack"))
        ));
        PoseTrack chambering = new PoseTrack("chambering", 300f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 300f, Map.of(
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.060f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.055f)
                ), List.of()),
                PoseKeyframe.ofMs(300f, 300f, Map.of(
                        BoneNode.BOLT, Transform6D.IDENTITY,
                        BoneNode.CHARGING_HANDLE, Transform6D.IDENTITY
                ), List.of("sound:mig:weapon.bolt_rack"))
        ));
        PoseTrack faulted = new PoseTrack("faulted", 600f, true, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 600f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.015f, -0.005f, 0f, 2.0f, -6.0f, -8.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.030f)
                ), List.of()),
                PoseKeyframe.ofMs(300f, 600f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.015f, -0.008f, 0f, 2.5f, -6.0f, -8.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.030f)
                ), List.of()),
                PoseKeyframe.ofMs(600f, 600f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.015f, -0.005f, 0f, 2.0f, -6.0f, -8.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.030f)
                ), List.of())
        ));
        PoseTrack clearingStage1 = new PoseTrack("clearing_stage_1", 500f, false, InterpolationMode.LINEAR, List.of(
                PoseKeyframe.ofMs(0f, 500f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.025f, 0.01f, -0.02f, 4.0f, -15.0f, -12.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.065f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.065f)
                ), List.of("sound:mig:weapon.bolt_rack"))
        ));
        PoseTrack clearingStage2 = new PoseTrack("clearing_stage_2", 900f, false, InterpolationMode.LINEAR, List.of(
                PoseKeyframe.ofMs(0f, 900f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.025f, 0.01f, -0.02f, 4.0f, -15.0f, -12.0f),
                        BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.30f, 0.04f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.065f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.075f)
                ), List.of()),
                PoseKeyframe.ofMs(300f, 900f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.025f, 0.01f, -0.02f, 4.0f, -15.0f, -12.0f),
                        BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.30f, 0.04f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.075f),
                        BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.075f)
                ), List.of("sound:mig:weapon.bolt_rack")),
                PoseKeyframe.ofMs(900f, 900f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.025f, 0.01f, -0.02f, 4.0f, -15.0f, -12.0f),
                        BoneNode.MAGAZINE, Transform6D.ofPosition(0f, -0.30f, 0.04f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.065f),
                        BoneNode.CHARGING_HANDLE, Transform6D.IDENTITY
                ), List.of())
        ));
        PoseTrack inspecting = new PoseTrack("inspect", 1400f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 1400f, Map.of(BoneNode.RECEIVER, Transform6D.IDENTITY, BoneNode.BOLT, Transform6D.IDENTITY), List.of()),
                PoseKeyframe.ofMs(450f, 1400f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.04f, 0.02f, -0.05f, 5.0f, -24.0f, -18.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.035f)
                ), List.of()),
                PoseKeyframe.ofMs(1000f, 1400f, Map.of(
                        BoneNode.RECEIVER, new Transform6D(-0.04f, 0.02f, -0.05f, 5.0f, -24.0f, -18.0f),
                        BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.035f)
                ), List.of()),
                PoseKeyframe.ofMs(1400f, 1400f, Map.of(BoneNode.RECEIVER, Transform6D.IDENTITY, BoneNode.BOLT, Transform6D.IDENTITY), List.of())
        ));

        named.put("idle", idle);
        named.put("ready", ready);
        named.put("ads", ads);
        named.put("fire", firing);
        named.put("cycling", cycling);
        named.put("bolt_locked_empty", boltLocked);
        named.put("reload_tac", reloadTac);
        named.put("reload_dry", reloadDry);
        named.put("chambering", chambering);
        named.put("faulted", faulted);
        named.put("clearing_stage_1", clearingStage1);
        named.put("clearing_stage_2", clearingStage2);
        named.put("inspect", inspecting);
        named.put("fault_clear", clearingStage2);

        states.put(WeaponFsmState.IDLE, idle);
        states.put(WeaponFsmState.READY, ready);
        states.put(WeaponFsmState.FIRING, firing);
        states.put(WeaponFsmState.CYCLING, cycling);
        states.put(WeaponFsmState.BOLT_LOCKED_EMPTY, boltLocked);
        states.put(WeaponFsmState.RELOADING_TAC, reloadTac);
        states.put(WeaponFsmState.RELOADING_DRY, reloadDry);
        states.put(WeaponFsmState.CHAMBERING, chambering);
        states.put(WeaponFsmState.FAULTED, faulted);
        states.put(WeaponFsmState.CLEARING_STAGE_1, clearingStage1);
        states.put(WeaponFsmState.CLEARING_STAGE_2, clearingStage2);
        states.put(WeaponFsmState.INSPECTING, inspecting);

        return new PoseTimeline(DEFAULT_ID, false, 0.075f, PartHierarchy.defaultWeaponHierarchy(), named, states);
    }
}
