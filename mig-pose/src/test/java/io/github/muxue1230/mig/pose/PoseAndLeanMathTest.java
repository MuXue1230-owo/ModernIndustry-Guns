package io.github.muxue1230.mig.pose;

import com.mojang.blaze3d.vertex.PoseStack;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.pose.ads.AdsSolver;
import io.github.muxue1230.mig.pose.hierarchy.BoneNode;
import io.github.muxue1230.mig.pose.hierarchy.PartHierarchy;
import io.github.muxue1230.mig.pose.hierarchy.Transform6D;
import io.github.muxue1230.mig.pose.spring.SpringDamper6D;
import io.github.muxue1230.mig.pose.timeline.InterpolationMode;
import io.github.muxue1230.mig.pose.timeline.PoseCue;
import io.github.muxue1230.mig.pose.timeline.PoseKeyframe;
import io.github.muxue1230.mig.pose.timeline.PoseTimeline;
import io.github.muxue1230.mig.pose.timeline.PoseTrack;
import io.github.muxue1230.mig.pose.timeline.PoseTrackLoader;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.lean.LeanKinematics;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PoseAndLeanMathTest {

    @Test
    void leanKinematicsAndAdsSolverEnforceOffsetRollAndAntiClippingClamp() {
        // Clear space (wall 1.0 m away): full ±0.42 m lateral offset and ±18 deg roll
        LeanKinematics.LeanPose fullRight = AdsSolver.solveLeanFromWallDistance(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 1_000_000L
        );
        assertFalse(fullRight.clipped());
        assertEquals(420_000, fullRight.lateralOffsetUm());

        LeanKinematics.LeanPose fullLeft = AdsSolver.solveLeanFromWallDistance(
                0L, 1_620_000L, 0L, 0, -MigConstants.BP_ONE, 1_000_000L
        );
        assertFalse(fullLeft.clipped());
        assertEquals(-420_000, fullLeft.lateralOffsetUm());

        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        OpticSpec lpvo = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_LPVO_1_8X24).orElseThrow();

        AdsSolver.AdsResult rightAds = AdsSolver.solve(AdsSolver.AdsInput.of(
                m4a1, lpvo, OpticStateData.DEFAULT, fullRight, 1.0f, 70.0f, false
        ));
        assertEquals(0.42f, rightAds.cameraLeanX(), 1e-4f);
        assertEquals(18.0f, rightAds.cameraLeanRollDeg(), 1e-3f);
        assertTrue(rightAds.weaponLeanTransform().rollDeg() > 0f);

        AdsSolver.AdsResult leftAds = AdsSolver.solve(AdsSolver.AdsInput.of(
                m4a1, lpvo, OpticStateData.DEFAULT, fullLeft, 1.0f, 70.0f, false
        ));
        assertEquals(-0.42f, leftAds.cameraLeanX(), 1e-4f);
        assertEquals(-18.0f, leftAds.cameraLeanRollDeg(), 1e-3f);

        // Anti-clipping check: 0.22 m capsule radius + 0.18 m clearance = 0.40 m reserve.
        // Wall at 0.61 m from center -> max offset = 0.61 - 0.40 = 0.21 m (50% lean = 5000 bp, 9 deg roll).
        LeanKinematics.LeanPose clampedWall = AdsSolver.solveLeanFromWallDistance(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 610_000L
        );
        assertTrue(clampedWall.clipped());
        assertEquals(5_000, clampedWall.clampedLeanBp());
        assertEquals(210_000, clampedWall.lateralOffsetUm());

        AdsSolver.AdsResult clampedAds = AdsSolver.solve(AdsSolver.AdsInput.of(
                m4a1, lpvo, OpticStateData.DEFAULT, clampedWall, 1.0f, 70.0f, false
        ));
        assertEquals(0.21f, clampedAds.cameraLeanX(), 1e-4f);
        assertEquals(9.0f, clampedAds.cameraLeanRollDeg(), 1e-3f);

        // Sphere-cast check: 0.22m radius sphere travels 0.30m -> 0.30 - 0.18 clearance = 0.12m max offset
        // Integer bp floor: (120_000 * 10_000) / 420_000 = 2_857 bp -> -119_994 um (strictly <= 0.12m safe cap)
        LeanKinematics.LeanPose sphereClamped = AdsSolver.solveLeanFromSphereCast(
                0L, 1_620_000L, 0L, 0, -MigConstants.BP_ONE, 300_000L
        );
        assertTrue(sphereClamped.clipped());
        assertEquals(-2_857, sphereClamped.clampedLeanBp());
        assertEquals(-119_994, sphereClamped.lateralOffsetUm());
        assertTrue(Math.abs(sphereClamped.lateralOffsetUm()) <= 120_000);

        // Wall closer than 0.40 m -> zero lean permitted
        LeanKinematics.LeanPose blocked = AdsSolver.solveLeanFromWallDistance(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 390_000L
        );
        assertTrue(blocked.clipped());
        assertEquals(0, blocked.clampedLeanBp());
        assertEquals(0, blocked.lateralOffsetUm());
    }

    @Test
    void springDamper6DConvergesDeterministicallyWithoutOscillationOvershoot() {
        // 1. Release from displacement with zero initial velocity: strictly monotonic decay, never crosses zero
        SpringDamper6D dispSpring = new SpringDamper6D(18.0f, 22.0f);
        dispSpring.setPosition(new Transform6D(0.05f, -0.04f, 0.08f, 4.5f, -3.0f, 6.0f));
        float prevZ = dispSpring.pose().z();
        float prevPitch = dispSpring.pose().pitchDeg();
        for (int i = 0; i < 60; i++) {
            dispSpring.step(1.0f / 60.0f);
            Transform6D p = dispSpring.pose();
            assertTrue(p.z() >= -1e-6f && p.z() <= prevZ + 1e-6f, "Z overshot or increased: " + p.z());
            assertTrue(p.pitchDeg() >= -1e-5f && p.pitchDeg() <= prevPitch + 1e-5f, "Pitch overshot: " + p.pitchDeg());
            assertTrue(p.x() >= -1e-6f);
            assertTrue(p.y() <= 1e-6f);
            assertTrue(p.yawDeg() <= 1e-5f);
            assertTrue(p.rollDeg() >= -1e-5f);
            prevZ = p.z();
            prevPitch = p.pitchDeg();
        }
        assertTrue(dispSpring.isSettled(1e-4f, 1e-3f), "Spring should settle cleanly within 1 second");

        // 2. Impulse injection (recoil kick) rises to single peak and settles cleanly to zero without ringing
        SpringDamper6D impulseA = new SpringDamper6D(18.0f, 22.0f);
        SpringDamper6D impulseB = new SpringDamper6D(18.0f, 22.0f);
        impulseA.addRecoilKick(0.45f, 35.0f, 4.0f, -8.0f);
        impulseB.addRecoilKick(0.45f, 35.0f, 4.0f, -8.0f);

        float maxZ = 0f;
        float minZAfterKick = Float.POSITIVE_INFINITY;
        for (int i = 0; i < 90; i++) {
            impulseA.step(1.0f / 60.0f);
            impulseB.step(1.0f / 60.0f);
            Transform6D pa = impulseA.pose();
            Transform6D pb = impulseB.pose();
            assertEquals(pa, pb, "SpringDamper6D must be deterministic");
            maxZ = Math.max(maxZ, pa.z());
            minZAfterKick = Math.min(minZAfterKick, pa.z());
            assertTrue(pa.z() >= -1e-6f, "Critically-damped impulse must not cross zero: " + pa.z());
            assertTrue(pa.pitchDeg() >= -1e-5f, "Pitch must not ring negative: " + pa.pitchDeg());
        }
        assertTrue(maxZ > 0.005f, "Recoil impulse should produce measurable rearward kick");
        assertTrue(minZAfterKick >= -1e-6f);
        assertTrue(impulseA.isSettled(1e-4f, 1e-3f));
    }

    @Test
    void adsSolverAlignsEyeReliefScalesFovAndReducesBreathHoldSway() {
        WeaponSpec m110 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M110);
        OpticSpec sniper10x = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_SNIPER_10X42).orElseThrow();
        OpticSpec lpvo = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_LPVO_1_8X24).orElseThrow();
        LeanKinematics.LeanPose noLean = AdsSolver.solveLeanFromWallDistance(0L, 1_620_000L, 0L, 0, 0, 2_000_000L);

        // 10x42 scope: eyeReliefUm = 85_000 (0.085m), magnification = 10x
        OpticStateData state10x = new OpticStateData(0, 300, 5, false);
        AdsSolver.AdsResult res10x = AdsSolver.solve(AdsSolver.AdsInput.of(
                m110, sniper10x, state10x, noLean, 1.0f, 70.0f, false
        ));
        assertEquals(0.085f, res10x.eyeReliefM(), 1e-5f);
        assertEquals(10.0f, res10x.magnification(), 1e-4f);
        assertEquals(10.0f, res10x.effectiveMagnification(), 1e-4f);

        // Reticle datum (0, 0.09, 0) + weaponAlignTransform = (0, 0, -0.085)
        Transform6D align = res10x.weaponAlignTransform();
        assertEquals(0.0f, align.x() + AdsSolver.DEFAULT_RETICLE_DATUM_X, 1e-5f);
        assertEquals(0.0f, align.y() + AdsSolver.DEFAULT_RETICLE_DATUM_Y, 1e-5f);
        assertEquals(-0.085f, align.z() + AdsSolver.DEFAULT_RETICLE_DATUM_Z, 1e-5f);

        // Verify pinhole FOV scaling: 2 * atan(tan(35 deg) / 10) ≈ 8.005 deg
        float expected10xFov = (float) Math.toDegrees(2.0 * Math.atan(Math.tan(Math.toRadians(35.0)) / 10.0));
        assertEquals(expected10xFov, res10x.effectiveFovDeg(), 1e-3f);
        assertEquals(expected10xFov, res10x.scopeFovDeg(), 1e-3f);

        // LPVO zoomIndex=4 -> 8x (80_000 bp)
        OpticStateData lpvo8x = new OpticStateData(4, 100, 5, false);
        AdsSolver.AdsResult resLpvo8x = AdsSolver.solve(AdsSolver.AdsInput.of(
                m110, lpvo, lpvo8x, noLean, 1.0f, 70.0f, false
        ));
        assertEquals(8.0f, resLpvo8x.magnification(), 1e-4f);
        assertTrue(resLpvo8x.effectiveFovDeg() < 12.0f && resLpvo8x.effectiveFovDeg() > 8.0f);

        // Breath-hold sway reduction
        AdsSolver.AdsResult resBreathHold = AdsSolver.solve(AdsSolver.AdsInput.of(
                m110, sniper10x, state10x, noLean, 1.0f, 70.0f, true
        ));
        assertTrue(resBreathHold.swayScale() < res10x.swayScale());
        assertTrue(res10x.swayScale() < 1.0f);

        // Stencil mask radius shrinks when eye relief deviates from d_eye and is 0 at hipfire
        AdsSolver.AdsResult hipfire = AdsSolver.solve(AdsSolver.AdsInput.of(
                m110, sniper10x, state10x, noLean, 0.0f, 70.0f, false
        ));
        assertEquals(0.0f, hipfire.stencilMaskRadius(), 1e-6f);
        assertTrue(res10x.stencilMaskRadius() > 0.2f);

        AdsSolver.AdsResult mismatchedRelief = AdsSolver.solve(new AdsSolver.AdsInput(
                m110, sniper10x, state10x, noLean, 1.0f, 70.0f, false,
                0f, 0.09f, 0f, 0.16f, -0.10f, -0.25f, 0.030f
        ));
        assertTrue(mismatchedRelief.stencilMaskRadius() < res10x.stencilMaskRadius());
    }

    @Test
    void partHierarchyComposesParentChildTransformsAndMatchesPoseStack() {
        PartHierarchy hierarchy = PartHierarchy.defaultWeaponHierarchy();
        assertEquals(11, hierarchy.bones().size());
        for (String bone : BoneNode.CANONICAL_BONES) {
            assertTrue(hierarchy.hasBone(bone), "Missing canonical bone: " + bone);
        }

        // Rotate receiver +90 deg yaw around (0,0,0), translate bolt +0.05m along Z, translate charging_handle +0.02m along Z
        Map<String, Transform6D> locals = Map.of(
                BoneNode.RECEIVER, new Transform6D(0f, 0.5f, 0f, 0f, 90f, 0f),
                BoneNode.BOLT, Transform6D.ofPosition(0f, 0f, 0.05f),
                BoneNode.CHARGING_HANDLE, Transform6D.ofPosition(0f, 0f, 0.02f)
        );
        Map<String, PartHierarchy.EvaluatedBone> evaluated = hierarchy.evaluate(locals);

        PartHierarchy.EvaluatedBone ch = evaluated.get(BoneNode.CHARGING_HANDLE);
        // Charging handle rest pivot = (0.02, 0.06, 0.06).
        // Local sum in receiver frame before receiver rotation: (0.02, 0.06, 0.06 + 0.05 + 0.02) = (0.02, 0.06, 0.13).
        // Rotate +90 deg yaw (Y axis: x' = z, z' = -x) then + (0, 0.5, 0) => (0.13, 0.56, -0.02).
        Vector3f chPivot = ch.worldPivot();
        assertEquals(0.13f, chPivot.x, 1e-4f);
        assertEquals(0.56f, chPivot.y, 1e-4f);
        assertEquals(-0.02f, chPivot.z, 1e-4f);

        // Verify PoseStack matches evaluated Matrix4f bit-for-near-bit
        PoseStack poseStack = new PoseStack();
        poseStack.pushPose();
        hierarchy.applyToPoseStack(poseStack, BoneNode.CHARGING_HANDLE, locals);
        Matrix4f poseMat = poseStack.last().pose();
        Matrix4f evalMat = ch.worldMatrix();
        for (int c = 0; c < 4; c++) {
            for (int r = 0; r < 4; r++) {
                assertEquals(evalMat.get(c, r), poseMat.get(c, r), 1e-5f);
            }
        }
        poseStack.popPose();
    }

    @Test
    void poseTimelineParsesJsonInterpolatesLinearAndCubicAndEmitsCues() {
        String samplePoseJson = """
                {
                  "id": "mig:weapon_m4a1",
                  "open_bolt": false,
                  "eye_relief_m": 0.075,
                  "bones": [
                    {"name": "receiver", "parent": null, "pivot": [0.0, 0.0, 0.0]},
                    {"name": "barrel", "parent": "receiver", "pivot": [0.0, 0.04, -0.35]},
                    {"name": "bolt", "parent": "receiver", "pivot": [0.0, 0.05, 0.02]},
                    {"name": "charging_handle", "parent": "bolt", "pivot": [0.02, 0.06, 0.06]},
                    {"name": "trigger", "parent": "receiver", "pivot": [0.0, -0.04, 0.05]},
                    {"name": "magazine", "parent": "receiver", "pivot": [0.0, -0.08, -0.05]},
                    {"name": "optic", "parent": "receiver", "pivot": [0.0, 0.09, 0.0]},
                    {"name": "muzzle", "parent": "barrel", "pivot": [0.0, 0.04, -0.55]},
                    {"name": "underbarrel", "parent": "barrel", "pivot": [0.0, -0.02, -0.25]},
                    {"name": "hand_r", "parent": "receiver", "pivot": [0.04, -0.09, 0.14]},
                    {"name": "hand_l", "parent": "receiver", "pivot": [-0.05, -0.06, -0.20]}
                  ],
                  "animations": {
                    "idle": {
                      "duration_ms": 1200,
                      "loop": true,
                      "interpolation": "cubic",
                      "keyframes": [
                        {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}},
                        {"t_ms": 600, "receiver": {"pos": [0.0, -0.010, 0.0], "rot": [2.0, 0.0, 0.0]}},
                        {"t_ms": 1200, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}}
                      ]
                    },
                    "fire": {
                      "duration_ms": 120,
                      "loop": false,
                      "interpolation": "linear",
                      "keyframes": [
                        {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}},
                        {"t_ms": 60, "receiver": {"pos": [0.0, 0.02, 0.04], "rot": [4.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.06]}, "cue": "eject_brass"},
                        {"t_ms": 120, "receiver": {"pos": [0.0, 0.0, 0.0], "rot": [0.0, 0.0, 0.0]}, "bolt": {"pos": [0.0, 0.0, 0.0]}}
                      ]
                    }
                  }
                }
                """;

        Map<ResourceLocation, PoseTimeline> loaded = PoseTrackLoader.loadAll(Map.of(
                MigCanonicalCatalog.WEAPON_M4A1, samplePoseJson
        ));
        PoseTimeline timeline = loaded.get(MigCanonicalCatalog.WEAPON_M4A1);
        assertNotNull(timeline);

        // Built-in fallbacks fill all 12 WeaponFsmStates even when JSON only defines a subset
        for (WeaponFsmState state : WeaponFsmState.values()) {
            assertNotNull(timeline.trackForState(state), "Missing track for state " + state);
        }

        // Linear track midpoint check (t = 30 ms = halfway from 0 to 60 ms)
        PoseTrack fireTrack = timeline.trackForState(WeaponFsmState.FIRING);
        assertEquals(InterpolationMode.LINEAR, fireTrack.interpolation());
        Transform6D fireMid = fireTrack.sampleAtMs(30.0f).get(BoneNode.BOLT);
        assertEquals(0.03f, fireMid.z(), 1e-5f);

        // Cue emission by normalized time and tick
        List<PoseCue> normCues = fireTrack.collectCues(0.1f, 0.6f);
        assertEquals(1, normCues.size());
        assertEquals("eject_brass", normCues.get(0).cue());
        List<PoseCue> tickCues = fireTrack.collectCuesByTick(0, 1);
        assertEquals(1, tickCues.size());
        assertEquals("eject_brass", tickCues.get(0).cue());

        // Cubic track exact knot check + smooth midpoint check
        PoseTrack idleTrack = timeline.trackForState(WeaponFsmState.IDLE);
        assertEquals(InterpolationMode.CUBIC, idleTrack.interpolation());
        assertEquals(-0.010f, idleTrack.sample(0.5f).get(BoneNode.RECEIVER).y(), 1e-5f);
        float quarterY = idleTrack.sample(0.25f).get(BoneNode.RECEIVER).y();
        assertTrue(quarterY < 0f && quarterY > -0.010f);

        // 2-keyframe cubic ease check
        PoseTrack easeTrack = new PoseTrack("ease", 200f, false, InterpolationMode.CUBIC, List.of(
                PoseKeyframe.ofMs(0f, 200f, Map.of(BoneNode.RECEIVER, Transform6D.IDENTITY), List.of()),
                PoseKeyframe.ofMs(200f, 200f, Map.of(BoneNode.RECEIVER, Transform6D.ofPosition(0f, 0f, 1.0f)), List.of())
        ));
        assertEquals(0.5f, easeTrack.sample(0.5f).get(BoneNode.RECEIVER).z(), 1e-5f);
        // Hermite ease-in-out at u=0.25 is 3*(0.25^2) - 2*(0.25^3) = 0.15625 (less than linear 0.25)
        assertEquals(0.15625f, easeTrack.sample(0.25f).get(BoneNode.RECEIVER).z(), 1e-5f);

        // Reset snapshot so other tests aren't polluted
        PoseTrackLoader.updateSnapshot(Map.of());
    }

    @Test
    void poseEvaluatorIntegratesAllSubsystemsAndProducesHumanoidHints() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        WeaponSpec m9 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M9);
        OpticSpec optic = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_M68_CCO).orElseThrow();
        LeanKinematics.LeanPose lean = AdsSolver.solveLeanFromWallDistance(0L, 1_620_000L, 0L, 0, 5_000, 2_000_000L);

        SpringDamper6D spring = new SpringDamper6D();
        spring.addRecoilKick(0.12f, 8.0f, 0f, 0f);
        spring.step(1.0f / 60.0f);

        WeaponStateData faultedState = new WeaponStateData(
                WeaponFsmState.FAULTED,
                m4a1.fireModes().get(0),
                MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K,
                0, 0, false, 0, 0,
                io.github.muxue1230.mig.api.weapon.FaultType.NONE
        );

        PoseEvaluator.EvaluatedPose eval = PoseEvaluator.evaluate(
                m4a1, faultedState, 6_000, 0.0f, 0.25f, spring,
                AdsSolver.AdsInput.of(m4a1, optic, OpticStateData.DEFAULT, lean, 1.0f, 70.0f, false)
        );
        assertEquals(11, eval.worldBones().size());
        assertTrue(eval.localBoneTransforms().get(BoneNode.BOLT).z() > 0.035f);
        assertTrue(eval.humanoidHint().twoHanded());
        assertTrue(eval.humanoidHint().adsActive());
        assertEquals(9.0f, eval.humanoidHint().headRollDeg(), 1e-3f);

        // Pistol hipfire is one-handed; pistol ADS becomes two-handed
        WeaponStateData m9Ready = new WeaponStateData(
                WeaponFsmState.READY,
                m9.fireModes().get(0),
                MigCanonicalCatalog.AMMO_9X19_FMJ,
                MigConstants.AMBIENT_TEMP_01K,
                0, 0, false, 0, 0,
                io.github.muxue1230.mig.api.weapon.FaultType.NONE
        );
        PoseEvaluator.EvaluatedPose pistolHip = PoseEvaluator.evaluate(
                m9, m9Ready, 0, 0.0f, 0.0f, new SpringDamper6D(),
                AdsSolver.AdsInput.of(m9, null, OpticStateData.DEFAULT, lean, 0.0f, 70.0f, false)
        );
        assertFalse(pistolHip.humanoidHint().twoHanded());
        assertFalse(pistolHip.humanoidHint().adsActive());
    }

    @Test
    void poseEvaluatorSingleSourceOfTruthHandlesNullAndNonNullOpticWithoutDoubleApplication() {
        WeaponSpec m110 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M110);
        OpticSpec thermalOptic = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_PAS13).orElseThrow();
        OpticStateData opticState = new OpticStateData(1, 400, 7, true);
        LeanKinematics.LeanPose lean = AdsSolver.solveLeanFromWallDistance(0L, 1_620_000L, 0L, 0, 5_000, 2_000_000L);

        SpringDamper6D spring = new SpringDamper6D();
        spring.addRecoilKick(0.18f, 10.0f, 2.0f, -3.0f);
        spring.step(1.0f / 60.0f);

        WeaponStateData readyState = new WeaponStateData(
                WeaponFsmState.READY,
                m110.fireModes().get(0),
                MigCanonicalCatalog.AMMO_762X51_M80,
                MigConstants.AMBIENT_TEMP_01K,
                0, 0, false, 0, 0,
                io.github.muxue1230.mig.api.weapon.FaultType.NONE
        );

        PoseEvaluator.EvaluatedPose withoutOptic = PoseEvaluator.evaluate(
                m110, readyState, 0, 0.0f, 0.0f, spring,
                AdsSolver.AdsInput.of(m110, null, OpticStateData.DEFAULT, lean, 1.0f, 70.0f, false)
        );
        PoseEvaluator.EvaluatedPose withOptic = PoseEvaluator.evaluate(
                m110, readyState, 0, 0.0f, 0.0f, spring,
                AdsSolver.AdsInput.of(m110, thermalOptic, opticState, lean, 1.0f, 70.0f, false)
        );

        assertEquals(AdsSolver.DEFAULT_EYE_RELIEF_M, withoutOptic.adsResult().eyeReliefM(), 1e-5f);
        assertEquals(0.0f, withoutOptic.adsResult().stencilMaskRadius(), 1e-6f);
        assertFalse(withoutOptic.adsResult().thermalActive());

        assertEquals(thermalOptic.eyeReliefUm() * 1e-6f, withOptic.adsResult().eyeReliefM(), 1e-5f);
        assertTrue(withOptic.adsResult().stencilMaskRadius() > 0.2f);
        assertTrue(withOptic.adsResult().thermalActive());
        assertNotEquals(withoutOptic.adsResult().weaponAlignTransform(), withOptic.adsResult().weaponAlignTransform());

        // Single source of truth: RECEIVER holds base + weaponAlign + weaponLean + spring;
        // child attachment bones stay at their track local transform (IDENTITY for default READY at t=0)
        // and inherit RECEIVER exactly once in worldBones / applyToPoseStack.
        Transform6D expectedReceiver = PoseTimeline.defaultTimeline().trackForState(WeaponFsmState.READY)
                .sample(0.0f).getOrDefault(BoneNode.RECEIVER, Transform6D.IDENTITY)
                .add(withOptic.adsResult().weaponAlignTransform())
                .add(withOptic.adsResult().weaponLeanTransform())
                .add(withOptic.springPose());
        Transform6D actualReceiver = withOptic.localBoneTransforms().get(BoneNode.RECEIVER);
        assertEquals(expectedReceiver.x(), actualReceiver.x(), 1e-6f);
        assertEquals(expectedReceiver.y(), actualReceiver.y(), 1e-6f);
        assertEquals(expectedReceiver.z(), actualReceiver.z(), 1e-6f);
        assertEquals(expectedReceiver.pitchDeg(), actualReceiver.pitchDeg(), 1e-5f);
        assertEquals(expectedReceiver.yawDeg(), actualReceiver.yawDeg(), 1e-5f);
        assertEquals(expectedReceiver.rollDeg(), actualReceiver.rollDeg(), 1e-5f);

        for (String childBone : List.of(BoneNode.OPTIC, BoneNode.MUZZLE, BoneNode.UNDERBARREL, BoneNode.MAGAZINE)) {
            assertEquals(Transform6D.IDENTITY, withOptic.localBoneTransforms().get(childBone),
                    "Child bone " + childBone + " must not duplicate receiver transform");

            PoseStack stack = new PoseStack();
            stack.pushPose();
            withOptic.hierarchy().applyToPoseStack(stack, childBone, withOptic.localBoneTransforms());
            Matrix4f poseMat = stack.last().pose();
            Matrix4f evalMat = withOptic.worldBones().get(childBone).worldMatrix();
            for (int c = 0; c < 4; c++) {
                for (int r = 0; r < 4; r++) {
                    assertEquals(evalMat.get(c, r), poseMat.get(c, r), 1e-5f);
                }
            }
            stack.popPose();
        }
    }

    @Test
    void poseTrackLoaderParseAllDoesNotMutateActiveSnapshotUntilApplySnapshot() {
        PoseTrackLoader.applySnapshot(PoseTrackLoader.Snapshot.EMPTY);
        try {
            WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
            String customPoseJson = """
                    {
                      "id": "mig:weapon_m4a1",
                      "eye_relief_m": 0.088,
                      "animations": {
                        "idle": {
                          "duration_ms": 500,
                          "loop": true,
                          "interpolation": "linear",
                          "keyframes": [
                            {"t_ms": 0, "receiver": {"pos": [0.0, 0.0, 0.0]}},
                            {"t_ms": 500, "receiver": {"pos": [0.0, 0.02, 0.0]}}
                          ]
                        }
                      }
                    }
                    """;

            PoseTrackLoader.Snapshot prepared = PoseTrackLoader.parseAll(Map.of(
                    MigCanonicalCatalog.WEAPON_M4A1, customPoseJson
            ));

            // parseAll must NOT mutate the live snapshot
            assertEquals(1, prepared.size());
            assertTrue(PoseTrackLoader.get().isEmpty(), "parseAll must not mutate active snapshot");
            assertTrue(PoseTrackLoader.find(MigCanonicalCatalog.WEAPON_M4A1).isEmpty());
            assertEquals(PoseTimeline.defaultTimeline(), PoseTrackLoader.resolveForWeapon(m4a1));

            // applySnapshot swaps the live snapshot cleanly
            PoseTrackLoader.applySnapshot(prepared);
            assertEquals(1, PoseTrackLoader.get().size());
            PoseTimeline active = PoseTrackLoader.find(MigCanonicalCatalog.WEAPON_M4A1).orElseThrow();
            assertEquals(0.088f, active.eyeReliefM(), 1e-6f);
            assertEquals(active, PoseTrackLoader.resolveForWeapon(m4a1));
        } finally {
            PoseTrackLoader.applySnapshot(PoseTrackLoader.Snapshot.EMPTY);
        }
    }

    @Test
    void springFrequenciesErgonomicSwayAndPoseArchetypesDifferByWeapon() {
        SpringDamper6D spring = new SpringDamper6D(12.0f, 12.0f);
        spring.setFrequencies(24.0f, 28.0f);
        assertEquals(24.0f, spring.omegaPos(), 1e-4f);
        assertEquals(28.0f, spring.omegaRot(), 1e-4f);

        WeaponSpec m9 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M9);
        WeaponSpec m107 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M107);
        WeaponSpec k54 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_K54_9);
        WeaponSpec m870 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M870);
        WeaponSpec m40 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m40a5_bolt"));
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);

        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_pistol"), PoseTrackLoader.archetypeForWeapon(m9));
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_smg"), PoseTrackLoader.archetypeForWeapon(k54));
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_shotgun"), PoseTrackLoader.archetypeForWeapon(m870));
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_sniper"), PoseTrackLoader.archetypeForWeapon(m40));
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_heavy"), PoseTrackLoader.archetypeForWeapon(m107));
        assertEquals(ResourceLocation.fromNamespaceAndPath("mig", "default_rifle"), PoseTrackLoader.archetypeForWeapon(m4a1));

        LeanKinematics.LeanPose noLean = AdsSolver.solveLeanFromWallDistance(0L, 1_620_000L, 0L, 0, 0, 2_000_000L);
        AdsSolver.AdsResult pistolAds = AdsSolver.solve(AdsSolver.AdsInput.of(m9, null, OpticStateData.DEFAULT, noLean, 1.0f, 70.0f, false));
        AdsSolver.AdsResult amrAds = AdsSolver.solve(AdsSolver.AdsInput.of(m107, null, OpticStateData.DEFAULT, noLean, 1.0f, 70.0f, false));
        assertTrue(amrAds.swayScale() > pistolAds.swayScale(), "Heavy anti-materiel rifle must sway more than pistol");

        AdsSolver.AdsResult gripped = AdsSolver.solve(AdsSolver.AdsInput.of(m107, null, OpticStateData.DEFAULT, noLean, 1.0f, 70.0f, false), 8_500);
        assertTrue(gripped.swayScale() < amrAds.swayScale(), "Sway-reducing attachment must lower AdsSolver swayScale");
    }
}
