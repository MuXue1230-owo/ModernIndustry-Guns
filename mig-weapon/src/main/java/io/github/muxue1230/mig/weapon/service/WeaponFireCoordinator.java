package io.github.muxue1230.mig.weapon.service;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.ballistics.AcousticCalculator;
import io.github.muxue1230.mig.ballistics.ExternalBallistics;
import io.github.muxue1230.mig.ballistics.InternalBallistics;
import io.github.muxue1230.mig.ballistics.TerminalBallistics;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.fsm.WeaponFsmEngine;
import io.github.muxue1230.mig.weapon.lean.LeanKinematics;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Pure Java orchestration service connecting {@link WeaponFsmEngine}, {@link LeanKinematics},
 * {@link InternalBallistics}, {@link ExternalBallistics}, {@link TerminalBallistics},
 * {@link AcousticCalculator}, and network synchronization packets ({@link S2CWeaponSyncPacket},
 * {@link S2CBallisticEventPacket}).
 * <p>
 * Thin NeoForge hooks only need to supply entity/world queries and dispatch the returned
 * projectiles, state updates, and packets.
 */
public final class WeaponFireCoordinator {
    public static final int DEFAULT_BREATH_DISPERSION_BP = 6_000;
    public static final int DEFAULT_BRACE_DISPERSION_BP = 6_500;
    public static final int DEFAULT_BRACE_RECOIL_BP = 7_000;
    public static final int SUPPRESSED_SOUND_THRESHOLD_BP = 8_000;

    private WeaponFireCoordinator() {}

    /**
     * Per-shot ballistic payload preserved for every shot actually discharged within a tick
     * (including multi-shot hyper-bursts and mixed-ammo magazines).
     */
    public record FiredShot(
            ResourceLocation ammoId,
            InternalBallistics.InternalSolution internalSolution,
            List<ExternalBallistics.ProjectileState> projectiles,
            List<S2CBallisticEventPacket> ballisticEvents
    ) {}

    public record FireResolution(
            WeaponFsmEngine.FsmStepResult fsmResult,
            LeanKinematics.LeanPose leanPose,
            @Nullable InternalBallistics.InternalSolution internalSolution,
            List<ExternalBallistics.ProjectileState> spawnedProjectiles,
            List<S2CBallisticEventPacket> ballisticEvents,
            S2CWeaponSyncPacket syncPacket,
            int soundModBp,
            boolean suppressed,
            boolean chamberRuptured,
            int shooterDamageMilliHp,
            List<FiredShot> firedShots
    ) {
        /** Backwards-compatible 8-arg constructor. */
        public FireResolution(
                WeaponFsmEngine.FsmStepResult fsmResult,
                LeanKinematics.LeanPose leanPose,
                @Nullable InternalBallistics.InternalSolution internalSolution,
                List<ExternalBallistics.ProjectileState> spawnedProjectiles,
                List<S2CBallisticEventPacket> ballisticEvents,
                S2CWeaponSyncPacket syncPacket,
                int soundModBp,
                boolean suppressed
        ) {
            this(fsmResult, leanPose, internalSolution, spawnedProjectiles, ballisticEvents,
                    syncPacket, soundModBp, suppressed, false, 0, List.of());
        }

        /** Backwards-compatible 10-arg constructor. */
        public FireResolution(
                WeaponFsmEngine.FsmStepResult fsmResult,
                LeanKinematics.LeanPose leanPose,
                @Nullable InternalBallistics.InternalSolution internalSolution,
                List<ExternalBallistics.ProjectileState> spawnedProjectiles,
                List<S2CBallisticEventPacket> ballisticEvents,
                S2CWeaponSyncPacket syncPacket,
                int soundModBp,
                boolean suppressed,
                boolean chamberRuptured,
                int shooterDamageMilliHp
        ) {
            this(fsmResult, leanPose, internalSolution, spawnedProjectiles, ballisticEvents,
                    syncPacket, soundModBp, suppressed, chamberRuptured, shooterDamageMilliHp, List.of());
        }

        public boolean shotFired() {
            return !firedShots.isEmpty() || fsmResult.shotFired();
        }
    }

    public record TickResolution(
            WeaponFsmEngine.FsmStepResult fsmResult,
            @Nullable InternalBallistics.InternalSolution cookOffInternalSolution,
            List<ExternalBallistics.ProjectileState> cookOffProjectiles,
            List<S2CBallisticEventPacket> ballisticEvents,
            S2CWeaponSyncPacket syncPacket,
            boolean burstShotFired,
            int soundModBp,
            boolean suppressed,
            boolean chamberRuptured,
            int shooterDamageMilliHp,
            List<FiredShot> firedShots
    ) {
        /** Backwards-compatible 5-arg constructor. */
        public TickResolution(
                WeaponFsmEngine.FsmStepResult fsmResult,
                @Nullable InternalBallistics.InternalSolution cookOffInternalSolution,
                List<ExternalBallistics.ProjectileState> cookOffProjectiles,
                List<S2CBallisticEventPacket> ballisticEvents,
                S2CWeaponSyncPacket syncPacket
        ) {
            this(fsmResult, cookOffInternalSolution, cookOffProjectiles, ballisticEvents, syncPacket,
                    false, MigConstants.BP_ONE, false, false, 0, List.of());
        }

        /** Backwards-compatible 8-arg constructor. */
        public TickResolution(
                WeaponFsmEngine.FsmStepResult fsmResult,
                @Nullable InternalBallistics.InternalSolution cookOffInternalSolution,
                List<ExternalBallistics.ProjectileState> cookOffProjectiles,
                List<S2CBallisticEventPacket> ballisticEvents,
                S2CWeaponSyncPacket syncPacket,
                boolean burstShotFired,
                int soundModBp,
                boolean suppressed
        ) {
            this(fsmResult, cookOffInternalSolution, cookOffProjectiles, ballisticEvents, syncPacket,
                    burstShotFired, soundModBp, suppressed, false, 0, List.of());
        }

        /** Backwards-compatible 10-arg constructor. */
        public TickResolution(
                WeaponFsmEngine.FsmStepResult fsmResult,
                @Nullable InternalBallistics.InternalSolution cookOffInternalSolution,
                List<ExternalBallistics.ProjectileState> cookOffProjectiles,
                List<S2CBallisticEventPacket> ballisticEvents,
                S2CWeaponSyncPacket syncPacket,
                boolean burstShotFired,
                int soundModBp,
                boolean suppressed,
                boolean chamberRuptured,
                int shooterDamageMilliHp
        ) {
            this(fsmResult, cookOffInternalSolution, cookOffProjectiles, ballisticEvents, syncPacket,
                    burstShotFired, soundModBp, suppressed, chamberRuptured, shooterDamageMilliHp, List.of());
        }
    }

    /**
     * Nominal chamber safe pressure baseline (~2.0x max nominal cartridge pressure) in {@code Pa}.
     */
    public static long baseMaxSafePressurePa(WeaponSpec weapon) {
        Objects.requireNonNull(weapon, "weapon");
        return switch (weapon.caliberId().getPath()) {
            case "caliber_12ga" -> 210_000_000L;
            case "caliber_45acp" -> 320_000_000L;
            case "caliber_9x39" -> 550_000_000L;
            case "caliber_9x19" -> 560_000_000L;
            case "caliber_357" -> 600_000_000L;
            case "caliber_57x28" -> 690_000_000L;
            case "caliber_762x39" -> 710_000_000L;
            case "caliber_545x39" -> 760_000_000L;
            case "caliber_762x54r" -> 790_000_000L;
            case "caliber_762x51" -> 830_000_000L;
            case "caliber_127x99" -> 835_000_000L;
            case "caliber_338lm" -> 840_000_000L;
            case "caliber_58x42" -> 850_000_000L;
            case "caliber_556x45" -> 860_000_000L;
            default -> 840_000_000L;
        };
    }

    public static long computeMaxSafePressurePa(
            WeaponSpec weapon,
            WeaponStateData state,
            @Nullable ServicePartsData serviceParts,
            int workmanship
    ) {
        return computeMaxSafePressurePa(weapon, state, serviceParts, workmanship, MigConstants.DEFAULT_HEAT_TREATMENT);
    }

    public static long computeMaxSafePressurePa(
            WeaponSpec weapon,
            WeaponStateData state,
            @Nullable ServicePartsData serviceParts,
            int workmanship,
            int heatTreatment
    ) {
        long baseSafePa = baseMaxSafePressurePa(weapon);
        InstalledServicePart barrel = serviceParts != null ? serviceParts.get(ServicePartSlot.BARREL) : null;
        int effWorkmanship = barrel != null ? Math.min(workmanship, barrel.workmanship()) : workmanship;
        int effHeatTreatment = barrel != null ? barrel.heatTreatment() : heatTreatment;
        int effBarrelWearBp = barrel != null ? Math.max(barrel.wearBp(), state.barrelWearBp()) : state.barrelWearBp();
        return InternalBallistics.effectiveSafePressurePa(baseSafePa, effWorkmanship, effHeatTreatment, effBarrelWearBp);
    }

    public static int computeRuptureDamageMilliHp(long effectivePressurePa, long maxSafePressurePa, long totalEnergyJ) {
        long safeRef = Math.max(1L, maxSafePressurePa);
        long excessPa = Math.max(0L, effectivePressurePa - safeRef);
        long overRatioBp = FixedMath.mulDiv(excessPa, MigConstants.BP_ONE, safeRef);
        long energyBonusMilliHp = Math.min(4_000L, totalEnergyJ / 2L);
        long pressureBonusMilliHp = FixedMath.mulDiv(overRatioBp, 3_000L, MigConstants.BP_ONE);
        long totalMilliHp = 6_000L + energyBonusMilliHp + pressureBonusMilliHp;
        return MigFixedMath.clamp((int) totalMilliHp, 6_000, 16_000);
    }

    /**
     * Resolves a client {@link C2SFirePacket} on the server: solves anti-clipped lean, runs the FSM,
     * solves internal ballistics with attachment modifiers, spawns fixed-point projectile states,
     * and emits sanitized {@link S2CWeaponSyncPacket} + {@link S2CBallisticEventPacket}.
     */
    public static FireResolution resolveFire(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SFirePacket pkt,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            long gameTick,
            int faultRoll10k,
            long dispersionSeed
    ) {
        return resolveFire(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, pkt,
                baseEyeXUm, baseEyeYUm, baseEyeZUm, wallDistanceFromCenterUm,
                ambientTemp01K, workmanship, gameTick, faultRoll10k, dispersionSeed, false
        );
    }

    /**
     * Resolves a client {@link C2SFirePacket} on the server with brace/prone posture, optic zeroing
     * elevation compensation, and attachment sound/velocity/dispersion modifiers.
     */
    public static FireResolution resolveFire(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SFirePacket pkt,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            long gameTick,
            int faultRoll10k,
            long dispersionSeed,
            boolean proneOrBrace
    ) {
        return resolveFire(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, pkt,
                baseEyeXUm, baseEyeYUm, baseEyeZUm, wallDistanceFromCenterUm,
                ambientTemp01K, workmanship, gameTick, faultRoll10k, dispersionSeed, proneOrBrace
        );
    }

    /**
     * Resolves a client {@link C2SFirePacket} on the server with replaceable service-part modifiers,
     * integral suppression, brace/prone posture, optic zeroing, and attachment modifiers.
     */
    public static FireResolution resolveFire(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            @Nullable ServicePartsData serviceParts,
            C2SFirePacket pkt,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            long gameTick,
            int faultRoll10k,
            long dispersionSeed,
            boolean proneOrBrace
    ) {
        return resolveFire(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, serviceParts, pkt,
                baseEyeXUm, baseEyeYUm, baseEyeZUm, wallDistanceFromCenterUm,
                ambientTemp01K, workmanship, MigConstants.DEFAULT_HEAT_TREATMENT,
                gameTick, faultRoll10k, dispersionSeed, proneOrBrace
        );
    }

    /**
     * Resolves a client {@link C2SFirePacket} on the server with replaceable service-part modifiers,
     * receiver {@code mi:heat_treatment}, integral suppression, brace/prone posture, optic zeroing,
     * and attachment modifiers.
     */
    public static FireResolution resolveFire(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            @Nullable ServicePartsData serviceParts,
            C2SFirePacket pkt,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            int heatTreatment,
            long gameTick,
            int faultRoll10k,
            long dispersionSeed,
            boolean proneOrBrace
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(opticState, "opticState");
        Objects.requireNonNull(attachments, "attachments");
        Objects.requireNonNull(pkt, "pkt");
        ServicePartsData safeParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;

        LeanKinematics.LeanPose leanPose = LeanKinematics.solveFromCenterWallDistance(
                baseEyeXUm, baseEyeYUm, baseEyeZUm,
                pkt.yaw001Mrad(), pkt.leanBp(), wallDistanceFromCenterUm
        );

        WeaponFsmEngine.FsmStepResult fsm = WeaponFsmEngine.handleFire(
                weapon, state, fault, mag, opticState, attachments, safeParts, pkt, gameTick, faultRoll10k
        );

        MigCanonicalCatalog.AttachmentModifiers mods = MigCanonicalCatalog.aggregateModifiers(attachments);
        MigCanonicalCatalog.ServicePartEffects spEffects = MigCanonicalCatalog.aggregateServiceParts(safeParts);
        int soundModBp = computeEffectiveSoundModBp(weapon, mods);
        boolean suppressed = soundModBp < SUPPRESSED_SOUND_THRESHOLD_BP;

        InternalBallistics.InternalSolution internal = null;
        List<ExternalBallistics.ProjectileState> projectiles = new ArrayList<>();
        List<S2CBallisticEventPacket> events = new ArrayList<>();
        List<FiredShot> firedShots = new ArrayList<>();
        boolean chamberRuptured = false;
        int shooterDamageMilliHp = 0;

        if (fsm.shotFired() && fsm.firedAmmoId() != null) {
            AmmoSpec ammo = MigCanonicalCatalog.findAmmo(fsm.firedAmmoId()).orElse(null);
            if (ammo != null) {
                int propellantTemp = Math.max(ambientTemp01K, state.barrelTemp01K());
                InternalBallistics.InternalSolution sol = InternalBallistics.solve(ammo, weapon.barrelMm(), propellantTemp, workmanship);
                boolean squibObstructed = fault.faultType() == FaultType.SQUIB_LOAD
                        || fsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD;
                long effectivePressurePa = squibObstructed
                        ? InternalBallistics.squibObstructedPressurePa(sol.effectiveChamberPressurePa())
                        : sol.effectiveChamberPressurePa();
                long maxSafePressurePa = computeMaxSafePressurePa(weapon, state, safeParts, workmanship, heatTreatment);
                if (!InternalBallistics.isChamberPressureSafe(effectivePressurePa, maxSafePressurePa)) {
                    fsm = WeaponFsmEngine.applyChamberRupture(weapon, fsm, gameTick);
                    chamberRuptured = true;
                    shooterDamageMilliHp = computeRuptureDamageMilliHp(effectivePressurePa, maxSafePressurePa, sol.totalEnergyJ());
                    internal = sol;
                } else {
                    List<ExternalBallistics.ProjectileState> shotProjectiles = new ArrayList<>();
                    List<S2CBallisticEventPacket> shotEvents = new ArrayList<>();
                    internal = appendSolvedShotBallistics(
                            entityId, weapon, ammo, sol,
                            leanPose.eyeXUm(), leanPose.eyeYUm(), leanPose.eyeZUm(),
                            pkt.yaw001Mrad(), pkt.pitch001Mrad(),
                            opticState, attachments, mods, spEffects,
                            pkt.breathHold(), proneOrBrace,
                            dispersionSeed, shotProjectiles, shotEvents
                    );
                    projectiles.addAll(shotProjectiles);
                    events.addAll(shotEvents);
                    firedShots.add(new FiredShot(ammo.id(), internal, List.copyOf(shotProjectiles), List.copyOf(shotEvents)));

                    // Multi-shot-per-tick hyper-burst support (e.g. AN-94 1800 RPM 2-round burst)
                    int maxExtra = Math.max(0, weapon.handling().burstCount() - 1);
                    int extra = 0;
                    while (extra < maxExtra
                            && fsm.state().fireMode() == io.github.muxue1230.mig.api.spec.FireMode.BURST
                            && fsm.state().burstRemaining() > 0
                            && fsm.state().fsmState() == WeaponFsmState.READY
                            && !fsm.hiddenFault().isFaulted()) {
                        WeaponStateData burstPreState = fsm.state();
                        HiddenFaultData burstPreFault = fsm.hiddenFault();
                        ServicePartsData burstPreParts = fsm.serviceParts();
                        WeaponFsmEngine.FsmStepResult followFsm = WeaponFsmEngine.handleFire(
                                weapon, burstPreState, burstPreFault, fsm.magazine(),
                                fsm.opticState(), fsm.attachments(), burstPreParts, pkt, gameTick, faultRoll10k
                        );
                        fsm = followFsm;
                        if (!followFsm.shotFired() || followFsm.firedAmmoId() == null) {
                            break;
                        }
                        AmmoSpec followAmmo = MigCanonicalCatalog.findAmmo(followFsm.firedAmmoId()).orElse(null);
                        if (followAmmo == null) {
                            break;
                        }
                        int followPropTemp = Math.max(ambientTemp01K, burstPreState.barrelTemp01K());
                        InternalBallistics.InternalSolution followSol = InternalBallistics.solve(
                                followAmmo, weapon.barrelMm(), followPropTemp, workmanship
                        );
                        boolean followSquib = burstPreFault.faultType() == FaultType.SQUIB_LOAD
                                || followFsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD;
                        long followEffPressure = followSquib
                                ? InternalBallistics.squibObstructedPressurePa(followSol.effectiveChamberPressurePa())
                                : followSol.effectiveChamberPressurePa();
                        long followMaxSafe = computeMaxSafePressurePa(weapon, burstPreState, burstPreParts, workmanship, heatTreatment);
                        if (!InternalBallistics.isChamberPressureSafe(followEffPressure, followMaxSafe)) {
                            fsm = WeaponFsmEngine.applyChamberRupture(weapon, followFsm, gameTick);
                            chamberRuptured = true;
                            shooterDamageMilliHp = computeRuptureDamageMilliHp(followEffPressure, followMaxSafe, followSol.totalEnergyJ());
                            if (firedShots.isEmpty()) {
                                internal = followSol;
                            }
                            break;
                        }
                        extra++;
                        MigCanonicalCatalog.ServicePartEffects followSp = MigCanonicalCatalog.aggregateServiceParts(followFsm.serviceParts());
                        int followPitch = MigFixedMath.clamp(
                                pkt.pitch001Mrad() + weapon.handling().recoilPitch001Mrad() / 3,
                                -MigTrigLut.QUARTER_TURN + 100,
                                MigTrigLut.QUARTER_TURN - 100
                        );
                        List<ExternalBallistics.ProjectileState> followProjectiles = new ArrayList<>();
                        List<S2CBallisticEventPacket> followEvents = new ArrayList<>();
                        internal = appendSolvedShotBallistics(
                                entityId, weapon, followAmmo, followSol,
                                leanPose.eyeXUm(), leanPose.eyeYUm(), leanPose.eyeZUm(),
                                pkt.yaw001Mrad(), followPitch,
                                opticState, attachments, mods, followSp,
                                pkt.breathHold(), proneOrBrace,
                                dispersionSeed ^ (0x9E3779B97F4A7C15L * (extra + 1)), followProjectiles, followEvents
                        );
                        projectiles.addAll(followProjectiles);
                        events.addAll(followEvents);
                        firedShots.add(new FiredShot(followAmmo.id(), internal, List.copyOf(followProjectiles), List.copyOf(followEvents)));
                    }
                }
            }
        }

        S2CWeaponSyncPacket sync = S2CWeaponSyncPacket.fromServerState(
                entityId, handSlot, fsm.state(), fsm.magazine().count(), fsm.boltOffsetBp()
        );
        return new FireResolution(fsm, leanPose, internal, List.copyOf(projectiles), List.copyOf(events),
                sync, soundModBp, suppressed, chamberRuptured, shooterDamageMilliHp, List.copyOf(firedShots));
    }

    private static InternalBallistics.InternalSolution appendSolvedShotBallistics(
            int entityId,
            WeaponSpec weapon,
            AmmoSpec ammo,
            InternalBallistics.InternalSolution internal,
            long eyeXUm,
            long eyeYUm,
            long eyeZUm,
            int yaw001Mrad,
            int pitch001Mrad,
            OpticStateData opticState,
            AttachmentsData attachments,
            MigCanonicalCatalog.AttachmentModifiers mods,
            MigCanonicalCatalog.ServicePartEffects spEffects,
            boolean breathHold,
            boolean proneOrBrace,
            long dispersionSeed,
            List<ExternalBallistics.ProjectileState> outProjectiles,
            List<S2CBallisticEventPacket> outEvents
    ) {
        int effectiveV0 = (int) FixedMath.mulDiv(
                FixedMath.mulDiv(internal.muzzleVelocityMmS(), mods.velocityModBp(), MigConstants.BP_ONE),
                spEffects.velocityModBp(),
                MigConstants.BP_ONE
        );
        int totalDispersion = computeTotalDispersion001Mrad(weapon, internal, mods, spEffects, breathHold, proneOrBrace);

        ResourceLocation opticId = attachments.get(AttachmentSlot.OPTIC);
        OpticSpec optic = opticId != null ? MigCanonicalCatalog.findOptic(opticId).orElse(null) : null;
        int zeroOffset001Mrad = computeZeroElevation001Mrad(ammo, effectiveV0, optic, opticState);
        int effectivePitch001Mrad = MigFixedMath.clamp(
                pitch001Mrad + zeroOffset001Mrad,
                -MigTrigLut.QUARTER_TURN + 100,
                MigTrigLut.QUARTER_TURN - 100
        );

        List<ExternalBallistics.ProjectileState> spawned = spawnProjectiles(
                ammo, effectiveV0,
                eyeXUm, eyeYUm, eyeZUm,
                yaw001Mrad, effectivePitch001Mrad,
                totalDispersion, dispersionSeed
        );
        outProjectiles.addAll(spawned);
        outEvents.add(new S2CBallisticEventPacket(
                S2CBallisticEventPacket.EventType.MUZZLE_REPORT,
                ammo.id(),
                eyeXUm, eyeYUm, eyeZUm,
                eyeXUm, eyeYUm, eyeZUm,
                effectiveV0,
                0,
                ammo.tracer(),
                entityId
        ));
        if (ammo.tracer() && !spawned.isEmpty()) {
            ExternalBallistics.ProjectileState p0 = spawned.get(0);
            outEvents.add(new S2CBallisticEventPacket(
                    S2CBallisticEventPacket.EventType.TRACER,
                    ammo.id(),
                    p0.xUm(), p0.yUm(), p0.zUm(),
                    p0.xUm() + (long) p0.vxMmS() * 50L,
                    p0.yUm() + (long) p0.vyMmS() * 50L,
                    p0.zUm() + (long) p0.vzMmS() * 50L,
                    effectiveV0,
                    0,
                    true,
                    entityId
            ));
        }
        return internal;
    }

    /**
     * Advances weapon FSM & barrel cooling by one server tick, firing a cook-off projectile
     * if a closed-bolt chambered round exceeds {@link MigConstants#COOK_OFF_TEMP_01K}.
     */
    public static TickResolution tickWeapon(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            long muzzleXUm,
            long muzzleYUm,
            long muzzleZUm,
            int yaw001Mrad,
            int pitch001Mrad,
            int workmanship,
            long gameTick
    ) {
        return tickWeapon(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY,
                muzzleXUm, muzzleYUm, muzzleZUm, yaw001Mrad, pitch001Mrad,
                MigConstants.AMBIENT_TEMP_01K, workmanship, gameTick, 9_999, false, false
        );
    }

    /**
     * Advances weapon FSM, replaceable service parts, burst follow-up shots, and barrel cooling by one server tick.
     */
    public static TickResolution tickWeapon(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            @Nullable ServicePartsData serviceParts,
            long muzzleXUm,
            long muzzleYUm,
            long muzzleZUm,
            int yaw001Mrad,
            int pitch001Mrad,
            int ambientTemp01K,
            int workmanship,
            long gameTick,
            int faultRoll10k,
            boolean breathHold,
            boolean proneOrBrace
    ) {
        return tickWeapon(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, serviceParts,
                muzzleXUm, muzzleYUm, muzzleZUm, yaw001Mrad, pitch001Mrad,
                0, LeanKinematics.MAX_LEAN_OFFSET_UM,
                ambientTemp01K, workmanship, gameTick, faultRoll10k, breathHold, proneOrBrace
        );
    }

    /**
     * Advances weapon FSM, replaceable service parts, burst follow-up shots (preserving active lean,
     * wall-clearance, and breath-hold), and barrel cooling by one server tick.
     */
    public static TickResolution tickWeapon(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            @Nullable ServicePartsData serviceParts,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int pitch001Mrad,
            int leanBp,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            long gameTick,
            int faultRoll10k,
            boolean breathHold,
            boolean proneOrBrace
    ) {
        return tickWeapon(
                entityId, handSlot, weapon, state, fault, mag, opticState, attachments, serviceParts,
                baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, pitch001Mrad,
                leanBp, wallDistanceFromCenterUm,
                ambientTemp01K, workmanship, MigConstants.DEFAULT_HEAT_TREATMENT,
                gameTick, faultRoll10k, breathHold, proneOrBrace
        );
    }

    /**
     * Advances weapon FSM, replaceable service parts, receiver {@code mi:heat_treatment},
     * burst follow-up shots (preserving active lean, wall-clearance, and breath-hold),
     * and barrel cooling by one server tick.
     */
    public static TickResolution tickWeapon(
            int entityId,
            int handSlot,
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            @Nullable ServicePartsData serviceParts,
            long baseEyeXUm,
            long baseEyeYUm,
            long baseEyeZUm,
            int yaw001Mrad,
            int pitch001Mrad,
            int leanBp,
            long wallDistanceFromCenterUm,
            int ambientTemp01K,
            int workmanship,
            int heatTreatment,
            long gameTick,
            int faultRoll10k,
            boolean breathHold,
            boolean proneOrBrace
    ) {
        Objects.requireNonNull(weapon, "weapon");
        ServicePartsData safeParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;
        MigCanonicalCatalog.AttachmentModifiers mods = MigCanonicalCatalog.aggregateModifiers(attachments);
        MigCanonicalCatalog.ServicePartEffects spEffects = MigCanonicalCatalog.aggregateServiceParts(safeParts);
        int soundModBp = computeEffectiveSoundModBp(weapon, mods);
        boolean suppressed = soundModBp < SUPPRESSED_SOUND_THRESHOLD_BP;

        WeaponFsmEngine.FsmStepResult fsm = WeaponFsmEngine.tick(
                weapon, state, fault, mag, opticState, attachments, safeParts, gameTick
        );

        InternalBallistics.InternalSolution solution = null;
        List<ExternalBallistics.ProjectileState> projectiles = new ArrayList<>();
        List<S2CBallisticEventPacket> events = new ArrayList<>();
        List<FiredShot> firedShots = new ArrayList<>();
        boolean burstShotFired = false;
        boolean chamberRuptured = false;
        int shooterDamageMilliHp = 0;

        if (fsm.cookOffFired() && fsm.firedAmmoId() != null) {
            AmmoSpec ammo = MigCanonicalCatalog.findAmmo(fsm.firedAmmoId()).orElse(null);
            if (ammo != null) {
                solution = InternalBallistics.solve(ammo, weapon.barrelMm(), state.barrelTemp01K(), workmanship);
                boolean squibObstructed = fault.faultType() == FaultType.SQUIB_LOAD
                        || fsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD;
                long effectivePressurePa = squibObstructed
                        ? InternalBallistics.squibObstructedPressurePa(solution.effectiveChamberPressurePa())
                        : solution.effectiveChamberPressurePa();
                long maxSafePressurePa = computeMaxSafePressurePa(weapon, state, safeParts, workmanship, heatTreatment);
                if (!InternalBallistics.isChamberPressureSafe(effectivePressurePa, maxSafePressurePa)) {
                    fsm = WeaponFsmEngine.applyChamberRupture(weapon, fsm, gameTick);
                    chamberRuptured = true;
                    shooterDamageMilliHp = computeRuptureDamageMilliHp(effectivePressurePa, maxSafePressurePa, solution.totalEnergyJ());
                } else {
                    List<ExternalBallistics.ProjectileState> cookProjectiles = spawnProjectiles(
                            ammo, solution.muzzleVelocityMmS(),
                            baseEyeXUm, baseEyeYUm, baseEyeZUm,
                            yaw001Mrad, pitch001Mrad,
                            weapon.baseDispersion001Mrad() * 2, gameTick
                    );
                    List<S2CBallisticEventPacket> cookEvents = List.of(new S2CBallisticEventPacket(
                            S2CBallisticEventPacket.EventType.MUZZLE_REPORT,
                            ammo.id(),
                            baseEyeXUm, baseEyeYUm, baseEyeZUm,
                            baseEyeXUm, baseEyeYUm, baseEyeZUm,
                            solution.muzzleVelocityMmS(),
                            0,
                            ammo.tracer(),
                            entityId
                    ));
                    projectiles.addAll(cookProjectiles);
                    events.addAll(cookEvents);
                    firedShots.add(new FiredShot(ammo.id(), solution, cookProjectiles, cookEvents));
                }
            }
        } else if (fsm.state().burstRemaining() > 0
                && fsm.state().fsmState() == WeaponFsmState.READY
                && (!fsm.hiddenFault().isFaulted() || fsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD)) {
            LeanKinematics.LeanPose leanPose = LeanKinematics.solveFromCenterWallDistance(
                    baseEyeXUm, baseEyeYUm, baseEyeZUm, yaw001Mrad, leanBp, wallDistanceFromCenterUm
            );
            C2SFirePacket followPkt = new C2SFirePacket(0, yaw001Mrad, pitch001Mrad, leanBp, breathHold);
            int maxBurst = Math.max(1, weapon.handling().burstCount());
            int firedInTick = 0;
            while (firedInTick < maxBurst
                    && fsm.state().burstRemaining() > 0
                    && fsm.state().fsmState() == WeaponFsmState.READY
                    && (!fsm.hiddenFault().isFaulted() || fsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD)) {
                WeaponStateData burstPreState = fsm.state();
                HiddenFaultData burstPreFault = fsm.hiddenFault();
                ServicePartsData burstPreParts = fsm.serviceParts();
                WeaponFsmEngine.FsmStepResult burstFsm = WeaponFsmEngine.handleFire(
                        weapon, burstPreState, burstPreFault, fsm.magazine(),
                        fsm.opticState(), fsm.attachments(), burstPreParts, followPkt, gameTick, faultRoll10k
                );
                fsm = burstFsm;
                if (!burstFsm.shotFired() || burstFsm.firedAmmoId() == null) {
                    break;
                }
                AmmoSpec burstAmmo = MigCanonicalCatalog.findAmmo(burstFsm.firedAmmoId()).orElse(null);
                if (burstAmmo == null) {
                    break;
                }
                int propTemp = Math.max(ambientTemp01K, burstPreState.barrelTemp01K());
                InternalBallistics.InternalSolution sol = InternalBallistics.solve(
                        burstAmmo, weapon.barrelMm(), propTemp, workmanship
                );
                boolean burstSquib = burstPreFault.faultType() == FaultType.SQUIB_LOAD
                        || burstFsm.hiddenFault().faultType() == FaultType.SQUIB_LOAD;
                long effPressure = burstSquib
                        ? InternalBallistics.squibObstructedPressurePa(sol.effectiveChamberPressurePa())
                        : sol.effectiveChamberPressurePa();
                long maxSafe = computeMaxSafePressurePa(weapon, burstPreState, burstPreParts, workmanship, heatTreatment);
                if (!InternalBallistics.isChamberPressureSafe(effPressure, maxSafe)) {
                    fsm = WeaponFsmEngine.applyChamberRupture(weapon, burstFsm, gameTick);
                    chamberRuptured = true;
                    shooterDamageMilliHp = computeRuptureDamageMilliHp(effPressure, maxSafe, sol.totalEnergyJ());
                    if (firedShots.isEmpty()) {
                        solution = sol;
                    }
                    break;
                }
                burstShotFired = true;
                firedInTick++;
                MigCanonicalCatalog.ServicePartEffects burstSp = MigCanonicalCatalog.aggregateServiceParts(burstFsm.serviceParts());
                List<ExternalBallistics.ProjectileState> shotProjectiles = new ArrayList<>();
                List<S2CBallisticEventPacket> shotEvents = new ArrayList<>();
                solution = appendSolvedShotBallistics(
                        entityId, weapon, burstAmmo, sol,
                        leanPose.eyeXUm(), leanPose.eyeYUm(), leanPose.eyeZUm(),
                        yaw001Mrad, pitch001Mrad,
                        opticState, attachments, mods, burstSp,
                        breathHold, proneOrBrace,
                        gameTick ^ ((long) entityId << 16) ^ (firedInTick * 0x9E3779B97F4A7C15L),
                        shotProjectiles, shotEvents
                );
                projectiles.addAll(shotProjectiles);
                events.addAll(shotEvents);
                firedShots.add(new FiredShot(burstAmmo.id(), solution, List.copyOf(shotProjectiles), List.copyOf(shotEvents)));
            }
        }

        S2CWeaponSyncPacket sync = S2CWeaponSyncPacket.fromServerState(
                entityId, handSlot, fsm.state(), fsm.magazine().count(), fsm.boltOffsetBp()
        );
        return new TickResolution(fsm, solution, List.copyOf(projectiles), List.copyOf(events),
                sync, burstShotFired, soundModBp, suppressed, chamberRuptured, shooterDamageMilliHp, List.copyOf(firedShots));
    }

    /**
     * Builds a listener-specific {@link S2CBallisticEventPacket} with separated supersonic crack
     * and delayed acoustic muzzle report ticks.
     */
    public static List<S2CBallisticEventPacket> buildAcousticPacketsForListener(
            @Nullable ResourceLocation ammoId,
            int projectileVelocityMmS,
            long muzzleXUm,
            long muzzleYUm,
            long muzzleZUm,
            long listenerXUm,
            long listenerYUm,
            long listenerZUm,
            boolean tracer
    ) {
        AcousticCalculator.AcousticReport report = AcousticCalculator.evaluate(
                projectileVelocityMmS, muzzleXUm, muzzleYUm, muzzleZUm,
                listenerXUm, listenerYUm, listenerZUm
        );
        List<S2CBallisticEventPacket> out = new ArrayList<>(2);
        if (report.supersonicCrack()) {
            out.add(new S2CBallisticEventPacket(
                    S2CBallisticEventPacket.EventType.SUPERSONIC_CRACK,
                    ammoId,
                    muzzleXUm, muzzleYUm, muzzleZUm,
                    listenerXUm, listenerYUm, listenerZUm,
                    projectileVelocityMmS,
                    report.supersonicCrackDelayTicks(),
                    tracer
            ));
        }
        out.add(new S2CBallisticEventPacket(
                S2CBallisticEventPacket.EventType.MUZZLE_REPORT,
                ammoId,
                muzzleXUm, muzzleYUm, muzzleZUm,
                listenerXUm, listenerYUm, listenerZUm,
                projectileVelocityMmS,
                report.muzzleReportDelayTicks(),
                tracer
        ));
        return out;
    }

    /**
     * Evaluates a projectile step against a block and emits the matching {@link S2CBallisticEventPacket}.
     */
    public static S2CBallisticEventPacket toBlockBallisticEvent(
            AmmoSpec ammo,
            long hitXUm,
            long hitYUm,
            long hitZUm,
            BlockBallisticsSpec blockSpec,
            int pathLengthUm,
            int incidence001Mrad,
            int impactVelocityMmS,
            int impactRhaUm,
            int rollBp
    ) {
        TerminalBallistics.BlockImpactResult res = TerminalBallistics.evaluateBlockImpact(
                blockSpec, pathLengthUm, incidence001Mrad, impactVelocityMmS, impactRhaUm, rollBp
        );
        S2CBallisticEventPacket.EventType eventType = switch (res.outcome()) {
            case RICOCHET -> S2CBallisticEventPacket.EventType.RICOCHET;
            case PENETRATED -> S2CBallisticEventPacket.EventType.PENETRATION;
            case STOPPED_BLUNT -> S2CBallisticEventPacket.EventType.IMPACT;
        };
        return new S2CBallisticEventPacket(
                eventType,
                ammo.id(),
                hitXUm, hitYUm, hitZUm,
                hitXUm, hitYUm, hitZUm,
                res.residualVelocityMmS(),
                0,
                ammo.tracer()
        );
    }

    /**
     * Computes pure integer fixed-point elevation compensation in {@code 0.01 mrad} for the configured
     * optic zero distance using {@link ExternalBallistics#simulateToRanges}.
     */
    public static int computeZeroElevation001Mrad(
            AmmoSpec ammo,
            int muzzleVelocityMmS,
            @Nullable OpticSpec optic,
            OpticStateData opticState
    ) {
        Objects.requireNonNull(ammo, "ammo");
        Objects.requireNonNull(opticState, "opticState");
        if (muzzleVelocityMmS <= 0) {
            return 0;
        }
        int zeroM = opticState.zeroDistanceM();
        if (optic != null) {
            zeroM = MigFixedMath.clamp(zeroM, optic.zeroMinM(), optic.zeroMaxM());
        } else {
            zeroM = MigFixedMath.clamp(zeroM, 0, 1_000);
        }
        if (zeroM <= 0) {
            return 0;
        }
        long zeroRangeUm = (long) zeroM * 1_000_000L;
        List<ExternalBallistics.RangeSample> samples = ExternalBallistics.simulateToRanges(
                muzzleVelocityMmS, ammo.bcMilli(), ammo.refVelocityMmS(), ammo.rhaRefUm(), zeroRangeUm
        );
        long dropUm;
        if (!samples.isEmpty()) {
            dropUm = -samples.get(0).dropUm();
        } else {
            long tMs = FixedMath.mulDiv(zeroM, 1_000_000L, muzzleVelocityMmS);
            dropUm = FixedMath.mulDiv((long) MigConstants.GRAVITY_MM_S2 * tMs, tMs, 2_000L);
        }
        if (dropUm <= 0L) {
            return 0;
        }
        return MigTrigLut.atan2_001Mrad(dropUm, zeroRangeUm);
    }

    public static int computeTotalDispersion001Mrad(
            WeaponSpec weapon,
            InternalBallistics.InternalSolution internal,
            MigCanonicalCatalog.AttachmentModifiers mods,
            boolean breathHold
    ) {
        return computeTotalDispersion001Mrad(weapon, internal, mods, breathHold, false);
    }

    public static int computeEffectiveSoundModBp(
            WeaponSpec weapon,
            MigCanonicalCatalog.AttachmentModifiers mods
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(mods, "mods");
        return (int) FixedMath.mulDiv(weapon.handling().baseSoundModBp(), mods.soundModBp(), MigConstants.BP_ONE);
    }

    public static int computeEffectiveAdsTicks(
            WeaponSpec weapon,
            MigCanonicalCatalog.AttachmentModifiers mods,
            MigCanonicalCatalog.ServicePartEffects spEffects
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(mods, "mods");
        Objects.requireNonNull(spEffects, "spEffects");
        long scaled = FixedMath.mulDiv(weapon.handling().adsTimeTicks(), mods.adsSpeedModBp(), MigConstants.BP_ONE);
        scaled = FixedMath.mulDiv(scaled, spEffects.adsSpeedModBp(), MigConstants.BP_ONE);
        return (int) Math.max(2L, Math.min(40L, scaled));
    }

    public static int computeTotalDispersion001Mrad(
            WeaponSpec weapon,
            InternalBallistics.InternalSolution internal,
            MigCanonicalCatalog.AttachmentModifiers mods,
            boolean breathHold,
            boolean proneOrBrace
    ) {
        return computeTotalDispersion001Mrad(
                weapon, internal, mods, MigCanonicalCatalog.ServicePartEffects.IDENTITY, breathHold, proneOrBrace
        );
    }

    public static int computeTotalDispersion001Mrad(
            WeaponSpec weapon,
            InternalBallistics.InternalSolution internal,
            MigCanonicalCatalog.AttachmentModifiers mods,
            MigCanonicalCatalog.ServicePartEffects spEffects,
            boolean breathHold,
            boolean proneOrBrace
    ) {
        long base = (long) weapon.baseDispersion001Mrad() + internal.extraDispersion001Mrad();
        long afterMods = FixedMath.mulDiv(base, mods.dispersionModBp(), MigConstants.BP_ONE);
        afterMods = FixedMath.mulDiv(afterMods, spEffects.dispersionModBp(), MigConstants.BP_ONE);
        if (breathHold) {
            afterMods = FixedMath.mulDiv(afterMods, DEFAULT_BREATH_DISPERSION_BP, MigConstants.BP_ONE);
        }
        if (proneOrBrace) {
            afterMods = FixedMath.mulDiv(afterMods, DEFAULT_BRACE_DISPERSION_BP, MigConstants.BP_ONE);
        }
        return (int) Math.max(0L, afterMods);
    }

    public static int computeEffectiveRecoilBp(
            MigCanonicalCatalog.AttachmentModifiers mods,
            boolean proneOrBrace
    ) {
        return computeEffectiveRecoilBp(mods, MigCanonicalCatalog.ServicePartEffects.IDENTITY, proneOrBrace);
    }

    public static int computeEffectiveRecoilBp(
            MigCanonicalCatalog.AttachmentModifiers mods,
            MigCanonicalCatalog.ServicePartEffects spEffects,
            boolean proneOrBrace
    ) {
        Objects.requireNonNull(mods, "mods");
        Objects.requireNonNull(spEffects, "spEffects");
        long recoilBp = FixedMath.mulDiv(mods.recoilModBp(), spEffects.recoilModBp(), MigConstants.BP_ONE);
        if (proneOrBrace) {
            recoilBp = FixedMath.mulDiv(recoilBp, DEFAULT_BRACE_RECOIL_BP, MigConstants.BP_ONE);
        }
        return (int) Math.max(0L, recoilBp);
    }

    private static List<ExternalBallistics.ProjectileState> spawnProjectiles(
            AmmoSpec ammo,
            int muzzleVelocityMmS,
            long xUm,
            long yUm,
            long zUm,
            int yaw001Mrad,
            int pitch001Mrad,
            int dispersion001Mrad,
            long seed
    ) {
        int count = ammo.pellets();
        List<ExternalBallistics.ProjectileState> list = new ArrayList<>(count);
        long rng = seed ^ 0x9E3779B97F4A7C15L;
        for (int i = 0; i < count; i++) {
            rng = mix64(rng + i);
            int dYaw = dispersion001Mrad > 0
                    ? (int) ((rng % (2L * dispersion001Mrad + 1L)) - dispersion001Mrad)
                    : 0;
            rng = mix64(rng);
            int dPitch = dispersion001Mrad > 0
                    ? (int) ((rng % (2L * dispersion001Mrad + 1L)) - dispersion001Mrad)
                    : 0;

            int effYaw = yaw001Mrad + dYaw;
            int effPitch = MigFixedMath.clamp(pitch001Mrad + dPitch, -MigTrigLut.QUARTER_TURN + 100, MigTrigLut.QUARTER_TURN - 100);

            int cosPitch = MigTrigLut.cosMicro(effPitch);
            int sinPitch = MigTrigLut.sinMicro(effPitch);
            int sinYaw = MigTrigLut.sinMicro(effYaw);
            int cosYaw = MigTrigLut.cosMicro(effYaw);

            // Forward unit vector in micro-units: (-sin(yaw)*cos(pitch), sin(pitch), cos(yaw)*cos(pitch))
            long horizScale = FixedMath.mulDiv(muzzleVelocityMmS, cosPitch, MigTrigLut.MICRO_SCALE);
            int vx = (int) FixedMath.mulDiv(horizScale, -sinYaw, MigTrigLut.MICRO_SCALE);
            int vy = (int) FixedMath.mulDiv(muzzleVelocityMmS, sinPitch, MigTrigLut.MICRO_SCALE);
            int vz = (int) FixedMath.mulDiv(horizScale, cosYaw, MigTrigLut.MICRO_SCALE);

            list.add(new ExternalBallistics.ProjectileState(
                    xUm, yUm, zUm,
                    vx, vy, vz,
                    ammo.bcMilli(), ammo.refVelocityMmS(), ammo.rhaRefUm(), 0L
            ));
        }
        return List.copyOf(list);
    }

    private static long mix64(long z) {
        z = (z ^ (z >>> 30)) * 0xBF58476D1CE4E5B9L;
        z = (z ^ (z >>> 27)) * 0x94D049BB133111EBL;
        return z ^ (z >>> 31);
    }
}
