package io.github.muxue1230.mig.pose;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.pose.ads.AdsSolver;
import io.github.muxue1230.mig.pose.hierarchy.BoneNode;
import io.github.muxue1230.mig.pose.hierarchy.PartHierarchy;
import io.github.muxue1230.mig.pose.hierarchy.Transform6D;
import io.github.muxue1230.mig.pose.spring.SpringDamper6D;
import io.github.muxue1230.mig.pose.timeline.PoseCue;
import io.github.muxue1230.mig.pose.timeline.PoseTimeline;
import io.github.muxue1230.mig.pose.timeline.PoseTrack;
import io.github.muxue1230.mig.pose.timeline.PoseTrackLoader;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Combines {@link PartHierarchy}, {@link PoseTimeline}, {@link SpringDamper6D}, and {@link AdsSolver}
 * into evaluated per-bone 1st-person transforms and 3rd-person {@code HumanoidModel} hints.
 */
public final class PoseEvaluator {
    private static final float MAX_BOLT_TRAVEL_M = 0.065f;

    private PoseEvaluator() {}

    public record HumanoidPoseHint(
            float rightArmPitchDeg,
            float rightArmYawDeg,
            float rightArmRollDeg,
            float leftArmPitchDeg,
            float leftArmYawDeg,
            float leftArmRollDeg,
            float headRollDeg,
            float torsoRollDeg,
            float torsoLateralOffsetM,
            boolean twoHanded,
            boolean adsActive
    ) {}

    public record EvaluatedPose(
            PartHierarchy hierarchy,
            Map<String, Transform6D> localBoneTransforms,
            Map<String, PartHierarchy.EvaluatedBone> worldBones,
            AdsSolver.AdsResult adsResult,
            Transform6D springPose,
            HumanoidPoseHint humanoidHint,
            List<PoseCue> triggeredCues
    ) {}

    public static EvaluatedPose evaluate(
            @Nullable WeaponSpec weapon,
            WeaponStateData state,
            int boltOffsetBp,
            float prevStateTimeNorm,
            float currStateTimeNorm,
            SpringDamper6D springDamper,
            AdsSolver.AdsInput adsInput
    ) {
        PoseTimeline timeline = PoseTrackLoader.resolveForWeapon(weapon);
        return evaluate(timeline, weapon, state, boltOffsetBp, prevStateTimeNorm, currStateTimeNorm, springDamper, adsInput);
    }

    public static EvaluatedPose evaluate(
            PoseTimeline timeline,
            @Nullable WeaponSpec weapon,
            WeaponStateData state,
            int boltOffsetBp,
            float prevStateTimeNorm,
            float currStateTimeNorm,
            SpringDamper6D springDamper,
            AdsSolver.AdsInput adsInput
    ) {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(springDamper, "springDamper");
        Objects.requireNonNull(adsInput, "adsInput");

        WeaponFsmState fsmState = state.fsmState();
        PoseTrack track = timeline.trackForState(fsmState);
        Map<String, Transform6D> trackPose = track.sample(currStateTimeNorm);
        List<PoseCue> cues = track.collectCues(prevStateTimeNorm, currStateTimeNorm);

        AdsSolver.AdsResult adsResult = AdsSolver.solve(adsInput);
        Transform6D spring = springDamper.pose().scale(adsResult.swayScale());

        Map<String, Transform6D> localBones = new LinkedHashMap<>(BoneNode.CANONICAL_BONES.size());
        for (BoneNode bone : timeline.hierarchy().bones()) {
            localBones.put(bone.name(), trackPose.getOrDefault(bone.name(), Transform6D.IDENTITY));
        }

        // Compose root receiver transform = track receiver + ADS align + lean + spring
        Transform6D baseReceiver = localBones.getOrDefault(BoneNode.RECEIVER, Transform6D.IDENTITY);
        Transform6D combinedReceiver = baseReceiver
                .add(adsResult.weaponAlignTransform())
                .add(adsResult.weaponLeanTransform())
                .add(spring);
        localBones.put(BoneNode.RECEIVER, combinedReceiver);

        // Ensure authoritative boltOffsetBp is reflected visibly on the bolt bone (zero-text fault cue)
        float clampedBoltRatio = Math.max(0f, Math.min(1f, boltOffsetBp / (float) MigConstants.BP_ONE));
        float boltZ = clampedBoltRatio * MAX_BOLT_TRAVEL_M;
        Transform6D trackBolt = localBones.getOrDefault(BoneNode.BOLT, Transform6D.IDENTITY);
        if (boltZ > trackBolt.z()) {
            localBones.put(BoneNode.BOLT, new Transform6D(
                    trackBolt.x(), trackBolt.y(), boltZ,
                    trackBolt.pitchDeg(), trackBolt.yawDeg(), trackBolt.rollDeg()
            ));
        }

        Map<String, PartHierarchy.EvaluatedBone> worldBones = timeline.hierarchy().evaluate(localBones);
        HumanoidPoseHint humanoidHint = buildHumanoidHint(weapon, fsmState, adsResult, spring);

        return new EvaluatedPose(
                timeline.hierarchy(),
                Collections.unmodifiableMap(localBones),
                worldBones,
                adsResult,
                spring,
                humanoidHint,
                cues
        );
    }

    public static HumanoidPoseHint buildHumanoidHint(
            @Nullable WeaponSpec weapon,
            WeaponFsmState fsmState,
            AdsSolver.AdsResult adsResult,
            Transform6D spring
    ) {
        boolean pistol = weapon != null && weapon.barrelMm() <= 160;
        boolean twoHanded = !pistol || adsResult.smoothAds() > 0.25f;
        boolean adsActive = adsResult.smoothAds() > 0.5f;

        float baseRightPitch = -78.0f - 10.0f * adsResult.smoothAds() + spring.pitchDeg() * 0.5f;
        float baseRightYaw = -8.0f + 6.0f * adsResult.smoothAds();
        float baseLeftPitch = twoHanded ? (-72.0f - 12.0f * adsResult.smoothAds()) : -15.0f;
        float baseLeftYaw = twoHanded ? (28.0f + 8.0f * adsResult.smoothAds()) : 5.0f;

        if (fsmState == WeaponFsmState.RELOADING_TAC || fsmState == WeaponFsmState.RELOADING_DRY) {
            baseLeftPitch = -48.0f;
            baseLeftYaw = 18.0f;
        } else if (fsmState == WeaponFsmState.INSPECTING
                || fsmState == WeaponFsmState.CLEARING_STAGE_1
                || fsmState == WeaponFsmState.CLEARING_STAGE_2) {
            baseRightPitch = -62.0f;
            baseLeftPitch = -68.0f;
        }

        float leanRoll = adsResult.cameraLeanRollDeg();
        return new HumanoidPoseHint(
                baseRightPitch,
                baseRightYaw,
                leanRoll * 0.5f,
                baseLeftPitch,
                baseLeftYaw,
                leanRoll * 0.5f,
                leanRoll,
                leanRoll * 0.65f,
                adsResult.cameraLeanX() * 0.5f,
                twoHanded,
                adsActive
        );
    }
}
