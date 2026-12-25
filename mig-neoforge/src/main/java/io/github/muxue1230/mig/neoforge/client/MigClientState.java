package io.github.muxue1230.mig.neoforge.client;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.WeaponHandling;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.pose.spring.SpringDamper6D;
import io.github.muxue1230.mig.pose.timeline.PoseTrack;
import io.github.muxue1230.mig.pose.timeline.PoseTrackLoader;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import net.minecraft.client.Minecraft;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client-only sanitized weapon synchronization state, 6-DOF recoil/sway spring,
 * ADS/lean interpolators, tracer segments, and delayed acoustic playback queue.
 */
public final class MigClientState {
    private static final long TRACER_LIFETIME_MS = 180L;
    private static final Map<Integer, S2CWeaponSyncPacket> ENTITY_SYNC = new ConcurrentHashMap<>();
    private static final List<DelayedAcoustic> ACOUSTIC_QUEUE = new ArrayList<>();
    private static final List<TracerSegment> ACTIVE_TRACERS = new ArrayList<>();
    private static final SpringDamper6D SPRING = new SpringDamper6D();

    private static float adsProgress;
    private static boolean adsHeld;
    private static boolean braceActive;
    private static boolean breathHoldActive;
    private static int leanTargetBp;
    private static float currentSmoothedLeanBp;
    private static long stateStartMs = System.currentTimeMillis();
    private static WeaponFsmState lastLocalFsm = WeaponFsmState.IDLE;
    private static int lastLocalMagCount = -1;
    private static @Nullable ResourceLocation lastLocalWeaponId;
    private static @Nullable Object lastLevelRef;
    private static int consecutiveBurstShots;
    private static float camRecoilPitchDeg;
    private static float camRecoilYawDeg;
    private static float camRecoilPitchVel;
    private static float camRecoilYawVel;

    private record DelayedAcoustic(int remainingTicks, S2CBallisticEventPacket event) {}

    public record TracerSegment(
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            long expiresAtMs
    ) {}

    private MigClientState() {}

    public static void resetAll() {
        ENTITY_SYNC.clear();
        synchronized (ACOUSTIC_QUEUE) {
            ACOUSTIC_QUEUE.clear();
        }
        synchronized (ACTIVE_TRACERS) {
            ACTIVE_TRACERS.clear();
        }
        adsProgress = 0f;
        adsHeld = false;
        braceActive = false;
        breathHoldActive = false;
        leanTargetBp = 0;
        currentSmoothedLeanBp = 0f;
        lastLocalFsm = WeaponFsmState.IDLE;
        lastLocalMagCount = -1;
        lastLocalWeaponId = null;
        lastLevelRef = null;
        consecutiveBurstShots = 0;
        camRecoilPitchDeg = 0f;
        camRecoilYawDeg = 0f;
        camRecoilPitchVel = 0f;
        camRecoilYawVel = 0f;
        stateStartMs = System.currentTimeMillis();
        MigClientRenderer.destroyPipFbo();
        MigKeybinds.resetClientInputState();
    }

    public static void onWeaponSync(S2CWeaponSyncPacket pkt) {
        ENTITY_SYNC.put(pkt.entityId(), pkt);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && pkt.entityId() == mc.player.getId()) {
            ItemStack held = mc.player.getMainHandItem();
            WeaponSpec spec = heldWeaponSpec(mc.player);
            if (spec != null) {
                if (!spec.id().equals(lastLocalWeaponId)) {
                    lastLocalWeaponId = spec.id();
                    lastLocalMagCount = pkt.magRoundCount();
                    consecutiveBurstShots = 0;
                }
                float omega = spec.handling().recoveryOmegaX10() / 10.0f;
                SPRING.setFrequencies(omega * 0.85f, omega);
            }
            boolean firedRound = pkt.fsmState() == WeaponFsmState.FIRING
                    && (lastLocalFsm != WeaponFsmState.FIRING
                    || (lastLocalMagCount >= 0 && pkt.magRoundCount() < lastLocalMagCount));
            if (firedRound) {
                applyPerWeaponRecoilKick(held, spec);
                consecutiveBurstShots++;
            } else if (pkt.fsmState() != lastLocalFsm && pkt.fsmState() == WeaponFsmState.CHAMBERING) {
                float boltScale = spec != null ? Math.max(0.7f, spec.handling().massMg() / 4_000_000.0f) : 1.0f;
                SPRING.addBoltSnap(0.024f * boltScale, 1.15f * boltScale);
            }
            if (pkt.fsmState() == WeaponFsmState.READY
                    || pkt.fsmState() == WeaponFsmState.IDLE
                    || pkt.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY
                    || pkt.fsmState() == WeaponFsmState.FAULTED) {
                consecutiveBurstShots = 0;
            }
            if (pkt.fsmState() != lastLocalFsm || firedRound) {
                lastLocalFsm = pkt.fsmState();
                stateStartMs = System.currentTimeMillis();
            }
            lastLocalMagCount = pkt.magRoundCount();
        }
    }

    private static void applyPerWeaponRecoilKick(ItemStack held, @Nullable WeaponSpec spec) {
        if (spec == null) {
            SPRING.addRecoilKick(0.055f, 4.2f, (float) ((Math.random() - 0.5) * 1.4), (float) ((Math.random() - 0.5) * 1.6));
            return;
        }
        WeaponHandling h = spec.handling();
        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
        MigCanonicalCatalog.AttachmentModifiers mods = MigCanonicalCatalog.aggregateModifiers(attach);
        MigCanonicalCatalog.ServicePartEffects sp = MigCanonicalCatalog.aggregateServiceParts(serviceParts);

        float recoilScale = WeaponFireCoordinator.computeEffectiveRecoilBp(mods, sp, braceActive) / (float) MigConstants.BP_ONE;
        float firstShotScale = consecutiveBurstShots == 0 ? (h.firstShotRecoilBp() / (float) MigConstants.BP_ONE) : 1.0f;
        float kickZ = (h.recoilKickZMm() / 500.0f) * recoilScale * firstShotScale;
        float pitchDeg = (h.recoilPitch001Mrad() / 85.0f) * recoilScale * firstShotScale;
        float bias = h.recoilBiasBp() / (float) MigConstants.BP_ONE;
        float yawMag = (h.recoilYaw001Mrad() / 100.0f) * recoilScale * firstShotScale;
        float yawDeg = ((float) ((Math.random() - 0.5) * 2.0) + bias) * yawMag;
        float rollDeg = ((float) ((Math.random() - 0.5) * 1.2) + bias * 0.45f) * yawMag;
        SPRING.addRecoilKick(kickZ, pitchDeg, yawDeg, rollDeg);

        // Camera recoil kick + muzzle climb tied to weapon impulse and bore-axis torque
        float camClimb = Math.min(3.5f, (h.recoilPitch001Mrad() / 320.0f) * recoilScale * firstShotScale);
        float camYaw = Math.max(-1.8f, Math.min(1.8f, (((float) (Math.random() - 0.5) * 1.4f) + bias * 0.7f) * (h.recoilYaw001Mrad() / 220.0f) * recoilScale * firstShotScale));
        camRecoilPitchVel += camClimb * 12.0f;
        camRecoilYawVel += camYaw * 10.0f;
    }

    public static void onBallisticEvent(S2CBallisticEventPacket pkt) {
        if (pkt.eventType() == S2CBallisticEventPacket.EventType.TRACER) {
            long expires = System.currentTimeMillis() + TRACER_LIFETIME_MS;
            synchronized (ACTIVE_TRACERS) {
                ACTIVE_TRACERS.add(new TracerSegment(
                        pkt.startXUm() * 1e-6, pkt.startYUm() * 1e-6, pkt.startZUm() * 1e-6,
                        pkt.endXUm() * 1e-6, pkt.endYUm() * 1e-6, pkt.endZUm() * 1e-6,
                        expires
                ));
            }
            return;
        }
        if (pkt.eventType() == S2CBallisticEventPacket.EventType.IMPACT
                || pkt.eventType() == S2CBallisticEventPacket.EventType.PENETRATION
                || pkt.eventType() == S2CBallisticEventPacket.EventType.RICOCHET) {
            playImpactVisualAndSound(pkt);
            return;
        }
        if (pkt.acousticDelayTicks() <= 0) {
            playAcousticNow(pkt);
        } else {
            synchronized (ACOUSTIC_QUEUE) {
                ACOUSTIC_QUEUE.add(new DelayedAcoustic(pkt.acousticDelayTicks(), pkt));
            }
        }
    }

    public static void tickClient() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            if (lastLevelRef != null || !ENTITY_SYNC.isEmpty() || !ACTIVE_TRACERS.isEmpty() || !ACOUSTIC_QUEUE.isEmpty()) {
                resetAll();
            }
            return;
        }
        if (mc.level != lastLevelRef) {
            resetAll();
            lastLevelRef = mc.level;
        }

        // Damped camera recoil recovery
        float dt = 0.05f;
        float k = 68.0f;
        float c = 14.5f;
        float accP = -k * camRecoilPitchDeg - c * camRecoilPitchVel;
        float accY = -k * camRecoilYawDeg - c * camRecoilYawVel;
        camRecoilPitchVel += accP * dt;
        camRecoilYawVel += accY * dt;
        camRecoilPitchDeg += camRecoilPitchVel * dt;
        camRecoilYawDeg += camRecoilYawVel * dt;
        if (Math.abs(camRecoilPitchDeg) < 0.002f && Math.abs(camRecoilPitchVel) < 0.002f) {
            camRecoilPitchDeg = 0f;
            camRecoilPitchVel = 0f;
        }
        if (Math.abs(camRecoilYawDeg) < 0.002f && Math.abs(camRecoilYawVel) < 0.002f) {
            camRecoilYawDeg = 0f;
            camRecoilYawVel = 0f;
        }

        long now = System.currentTimeMillis();
        synchronized (ACTIVE_TRACERS) {
            ACTIVE_TRACERS.removeIf(t -> t.expiresAtMs() <= now);
        }

        // Advance ADS and lean smoothers (1/20s tick) driven by real weapon/attachment ADS speed
        float adsAlpha = 0.42f;
        if (mc.player != null) {
            ItemStack held = mc.player.getMainHandItem();
            WeaponSpec spec = heldWeaponSpec(mc.player);
            if (spec != null) {
                AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
                ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
                int adsTicks = WeaponFireCoordinator.computeEffectiveAdsTicks(
                        spec,
                        MigCanonicalCatalog.aggregateModifiers(attach),
                        MigCanonicalCatalog.aggregateServiceParts(serviceParts)
                );
                adsAlpha = Math.max(0.08f, Math.min(0.85f, 2.2f / adsTicks));
            }
        }
        float targetAds = adsHeld ? 1.0f : 0.0f;
        adsProgress += (targetAds - adsProgress) * adsAlpha;
        if (Math.abs(targetAds - adsProgress) < 0.005f) adsProgress = targetAds;

        currentSmoothedLeanBp += (leanTargetBp - currentSmoothedLeanBp) * 0.38f;
        if (Math.abs(leanTargetBp - currentSmoothedLeanBp) < 15.0f) currentSmoothedLeanBp = leanTargetBp;

        SPRING.step(0.05f);

        if (mc.player != null) {
            float speed = (float) mc.player.getDeltaMovement().horizontalDistance();
            if (speed > 0.02f && mc.player.onGround()) {
                float phase = (mc.player.tickCount * 0.55f);
                SPRING.addWalkBob(phase, Math.min(1.5f, speed * 6.0f), adsHeld ? 0.25f : 0.7f);
            }
        }

        // Process delayed acoustic events without mutating while iterating
        List<S2CBallisticEventPacket> due = new ArrayList<>();
        synchronized (ACOUSTIC_QUEUE) {
            List<DelayedAcoustic> nextQueue = new ArrayList<>(ACOUSTIC_QUEUE.size());
            for (DelayedAcoustic da : ACOUSTIC_QUEUE) {
                int next = da.remainingTicks - 1;
                if (next <= 0) {
                    due.add(da.event);
                } else {
                    nextQueue.add(new DelayedAcoustic(next, da.event));
                }
            }
            ACOUSTIC_QUEUE.clear();
            ACOUSTIC_QUEUE.addAll(nextQueue);
        }
        for (S2CBallisticEventPacket ev : due) {
            playAcousticNow(ev);
        }
    }

    public static List<TracerSegment> snapshotActiveTracers() {
        long now = System.currentTimeMillis();
        synchronized (ACTIVE_TRACERS) {
            List<TracerSegment> out = new ArrayList<>(ACTIVE_TRACERS.size());
            for (TracerSegment seg : ACTIVE_TRACERS) {
                if (seg.expiresAtMs() > now) {
                    out.add(seg);
                }
            }
            return out;
        }
    }

    private static void playImpactVisualAndSound(S2CBallisticEventPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double x = pkt.startXUm() * 1e-6;
        double y = pkt.startYUm() * 1e-6;
        double z = pkt.startZUm() * 1e-6;

        mc.level.addParticle(ParticleTypes.SMOKE, x, y, z, 0.0, 0.02, 0.0);
        if (pkt.eventType() == S2CBallisticEventPacket.EventType.RICOCHET) {
            mc.level.addParticle(ParticleTypes.CRIT, x, y, z,
                    (mc.level.random.nextDouble() - 0.5) * 0.25,
                    mc.level.random.nextDouble() * 0.2,
                    (mc.level.random.nextDouble() - 0.5) * 0.25);
            mc.level.playLocalSound(x, y, z, MigRegistriesNeo.SOUND_FAULT_JAM.get(),
                    SoundSource.PLAYERS, 0.65f, 1.35f + mc.level.random.nextFloat() * 0.2f, false);
        } else if (pkt.eventType() == S2CBallisticEventPacket.EventType.PENETRATION) {
            mc.level.addParticle(ParticleTypes.CRIT, x, y, z, 0.0, 0.05, 0.0);
            mc.level.playLocalSound(x, y, z, SoundEvents.WOOD_HIT,
                    SoundSource.BLOCKS, 0.5f, 1.2f, false);
        } else {
            mc.level.playLocalSound(x, y, z, SoundEvents.STONE_HIT,
                    SoundSource.BLOCKS, 0.45f, 1.1f, false);
        }
    }

    private static void playAcousticNow(S2CBallisticEventPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        double mx = pkt.startXUm() * 1e-6;
        double my = pkt.startYUm() * 1e-6;
        double mz = pkt.startZUm() * 1e-6;
        SoundEvent sound = switch (pkt.eventType()) {
            case SUPERSONIC_CRACK -> MigRegistriesNeo.SOUND_SUPERSONIC_CRACK.get();
            case MUZZLE_REPORT -> selectMuzzleSound(mc, mx, my, mz, pkt);
            case RICOCHET -> MigRegistriesNeo.SOUND_FAULT_JAM.get();
            default -> null;
        };
        if (sound == null) return;

        double playX = mx;
        double playY = my;
        double playZ = mz;
        float vol;
        float pitch = 0.95f + mc.level.random.nextFloat() * 0.1f;

        if (pkt.eventType() == S2CBallisticEventPacket.EventType.SUPERSONIC_CRACK) {
            // Mach cone snaps near the listener (end pos), not at the distant shooter's muzzle.
            double lx = pkt.endXUm() * 1e-6;
            double ly = pkt.endYUm() * 1e-6;
            double lz = pkt.endZUm() * 1e-6;
            double dx = lx - mx;
            double dy = ly - my;
            double dz = lz - mz;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (dist < 4.0) {
                return;
            }
            playX = lx;
            playY = ly;
            playZ = lz;
            vol = Math.max(0.28f, 0.85f - (float) (dist / 360.0));
        } else if (pkt.eventType() == S2CBallisticEventPacket.EventType.MUZZLE_REPORT && mc.player != null) {
            Vec3 eye = mc.player.getEyePosition();
            double dx = mx - eye.x;
            double dy = my - eye.y;
            double dz = mz - eye.z;
            double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (sound == MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get()) {
                vol = 0.65f;
            } else if (dist <= 16.0) {
                vol = 1.6f;
            } else {
                // Project distant gunshots onto a 4m directional sphere so OpenAL preserves stereo
                // direction without cutting off delayed acoustic reports beyond 25.6 blocks.
                double inv = 4.0 / dist;
                playX = eye.x + dx * inv;
                playY = eye.y + dy * inv;
                playZ = eye.z + dz * inv;
                vol = Math.max(0.14f, 1.0f - (float) (dist / 270.0));
                pitch = Math.max(0.72f, pitch - (float) (dist / 1200.0));
            }
        } else {
            vol = 0.75f;
        }
        mc.level.playLocalSound(playX, playY, playZ, sound, SoundSource.PLAYERS, vol, pitch, false);
    }

    private static SoundEvent selectMuzzleSound(Minecraft mc, double x, double y, double z, S2CBallisticEventPacket pkt) {
        WeaponSpec shooterSpec = null;
        ResourceLocation expectedCaliber = pkt.ammoId() != null
                ? MigCanonicalCatalog.findAmmo(pkt.ammoId()).map(io.github.muxue1230.mig.api.spec.AmmoSpec::caliberId).orElse(null)
                : null;
        if (mc.level != null && pkt.shooterEntityId() >= 0) {
            Entity shooter = mc.level.getEntity(pkt.shooterEntityId());
            if (shooter instanceof Player p) {
                ItemStack held = p.getMainHandItem();
                if (held.getItem() instanceof MigWeaponItem wi) {
                    WeaponSpec candidate = MigCanonicalCatalog.findWeapon(wi.weaponId()).orElse(null);
                    if (candidate != null && (expectedCaliber == null || expectedCaliber.equals(candidate.caliberId()))) {
                        shooterSpec = candidate;
                        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
                        MigCanonicalCatalog.AttachmentModifiers mods = MigCanonicalCatalog.aggregateModifiers(attach);
                        int effectiveSoundBp = WeaponFireCoordinator.computeEffectiveSoundModBp(shooterSpec, mods);
                        if (effectiveSoundBp < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP) {
                            return MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get();
                        }
                    }
                }
            }
        }
        if (shooterSpec != null) {
            String cal = shooterSpec.caliberId().getPath();
            String action = shooterSpec.feedAction();
            if (cal.equals("caliber_127x99")) return MigRegistriesNeo.SOUND_FIRE_HEAVY.get();
            if (cal.equals("caliber_12ga")) return MigRegistriesNeo.SOUND_FIRE_SHOTGUN.get();
            if (cal.equals("caliber_338lm") || (action.contains("bolt") && (cal.equals("caliber_762x54r") || cal.equals("caliber_762x51")))) {
                return MigRegistriesNeo.SOUND_FIRE_SNIPER.get();
            }
            if (shooterSpec.id().equals(MigCanonicalCatalog.WEAPON_QBU191)) {
                return MigRegistriesNeo.SOUND_FIRE_DMR.get();
            }
            if (cal.equals("caliber_762x51") || cal.equals("caliber_762x54r")) {
                return shooterSpec.rpm() <= 360 && !shooterSpec.openBolt()
                        ? MigRegistriesNeo.SOUND_FIRE_DMR.get()
                        : MigRegistriesNeo.SOUND_FIRE_BATTLE_RIFLE.get();
            }
            if (cal.equals("caliber_9x19") || cal.equals("caliber_45acp") || cal.equals("caliber_57x28") || cal.equals("caliber_357")) {
                if (action.contains("cylinder")) {
                    return MigRegistriesNeo.SOUND_FIRE_PISTOL.get();
                }
                boolean isSmg = shooterSpec.openBolt()
                        || shooterSpec.barrelMm() >= 190
                        || (shooterSpec.fireModes().contains(io.github.muxue1230.mig.api.spec.FireMode.AUTO)
                        && !cal.equals("caliber_357"));
                return isSmg
                        ? MigRegistriesNeo.SOUND_FIRE_SMG.get()
                        : MigRegistriesNeo.SOUND_FIRE_PISTOL.get();
            }
            if (cal.equals("caliber_9x39")) {
                return MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get();
            }
        }
        if (pkt.ammoId() != null) {
            String path = pkt.ammoId().getPath();
            if (path.contains("127")) return MigRegistriesNeo.SOUND_FIRE_HEAVY.get();
            if (path.contains("338")) return MigRegistriesNeo.SOUND_FIRE_SNIPER.get();
            if (path.contains("12ga")) return MigRegistriesNeo.SOUND_FIRE_SHOTGUN.get();
            if (path.contains("9x39")) return MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get();
            if (path.contains("762x51") || path.contains("762x54r")) return MigRegistriesNeo.SOUND_FIRE_BATTLE_RIFLE.get();
            if (path.contains("9x19") || path.contains("45acp") || path.contains("57x28") || path.contains("357")) {
                return MigRegistriesNeo.SOUND_FIRE_PISTOL.get();
            }
        }
        return MigRegistriesNeo.SOUND_FIRE_RIFLE.get();
    }

    public static @Nullable S2CWeaponSyncPacket syncFor(int entityId) {
        return ENTITY_SYNC.get(entityId);
    }

    public static WeaponStateData effectiveState(Entity entity, ItemStack stack) {
        S2CWeaponSyncPacket sync = ENTITY_SYNC.get(entity.getId());
        WeaponStateData itemState = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        if (sync == null) return itemState;
        return new WeaponStateData(
                sync.fsmState(),
                sync.fireMode(),
                sync.chamberHasVisualRound() ? itemState.chamberedAmmoId() : null,
                sync.barrelTemp01K(),
                itemState.barrelWearBp(),
                itemState.foulingBp(),
                sync.boltOffsetBp() >= MigConstants.BP_ONE,
                itemState.stateTimerTicks(),
                0,
                io.github.muxue1230.mig.api.weapon.FaultType.NONE
        );
    }

    public static int effectiveBoltOffsetBp(Entity entity, ItemStack stack) {
        S2CWeaponSyncPacket sync = ENTITY_SYNC.get(entity.getId());
        if (sync != null) return sync.boltOffsetBp();
        WeaponStateData st = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        return st.boltLocked() ? MigConstants.BP_ONE : 0;
    }

    public static SpringDamper6D spring() { return SPRING; }
    public static float adsProgress() { return adsProgress; }
    public static boolean isAdsHeld() { return adsHeld; }
    public static void setAdsHeld(boolean ads) { adsHeld = ads; }
    public static boolean isBraceActive() { return braceActive; }
    public static void setBraceActive(boolean active) { braceActive = active; }
    public static void toggleBrace() { braceActive = !braceActive; }
    public static float cameraRecoilPitchDeg() { return camRecoilPitchDeg; }
    public static float cameraRecoilYawDeg() { return camRecoilYawDeg; }
    public static boolean isBreathHoldActive() { return breathHoldActive; }
    public static void setBreathHoldActive(boolean hold) { breathHoldActive = hold; }
    public static int leanTargetBp() { return leanTargetBp; }
    public static void setLeanTargetBp(int bp) { leanTargetBp = Math.max(-MigConstants.BP_ONE, Math.min(MigConstants.BP_ONE, bp)); }
    public static int smoothedLeanBp() { return Math.round(currentSmoothedLeanBp); }

    public static float stateTimeNorm() {
        Minecraft mc = Minecraft.getInstance();
        WeaponSpec weapon = mc.player != null ? heldWeaponSpec(mc.player) : null;
        return stateTimeNorm(weapon, lastLocalFsm);
    }

    public static float stateTimeNorm(@Nullable WeaponSpec weapon, WeaponFsmState fsmState) {
        PoseTrack track = PoseTrackLoader.resolveForWeapon(weapon).trackForState(fsmState);
        float durationMs = track.durationMs();
        if (durationMs <= 1.0f) {
            return 1.0f;
        }
        long elapsed = Math.max(0L, System.currentTimeMillis() - stateStartMs);
        if (track.loop()) {
            return (elapsed % Math.max(1L, (long) durationMs)) / durationMs;
        }
        return Math.min(1.0f, elapsed / durationMs);
    }

    public static @Nullable WeaponSpec heldWeaponSpec(Player player) {
        ItemStack stack = player.getMainHandItem();
        if (stack.getItem() instanceof MigWeaponItem wi) {
            return MigCanonicalCatalog.findWeapon(wi.weaponId()).orElse(null);
        }
        return null;
    }
}
