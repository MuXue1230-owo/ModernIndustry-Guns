package io.github.muxue1230.mig.neoforge.client;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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

    private record DelayedAcoustic(int remainingTicks, S2CBallisticEventPacket event) {}

    public record TracerSegment(
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            long expiresAtMs
    ) {}

    private MigClientState() {}

    public static void onWeaponSync(S2CWeaponSyncPacket pkt) {
        ENTITY_SYNC.put(pkt.entityId(), pkt);
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && pkt.entityId() == mc.player.getId()) {
            if (pkt.fsmState() != lastLocalFsm) {
                if (pkt.fsmState() == WeaponFsmState.FIRING) {
                    SPRING.addRecoilKick(0.055f, 4.2f, (float) ((Math.random() - 0.5) * 1.4), (float) ((Math.random() - 0.5) * 1.6));
                } else if (pkt.fsmState() == WeaponFsmState.CHAMBERING) {
                    SPRING.addBoltSnap(0.025f, 1.2f);
                }
                lastLocalFsm = pkt.fsmState();
                stateStartMs = System.currentTimeMillis();
            }
        }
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
            ENTITY_SYNC.clear();
            synchronized (ACOUSTIC_QUEUE) {
                ACOUSTIC_QUEUE.clear();
            }
            synchronized (ACTIVE_TRACERS) {
                ACTIVE_TRACERS.clear();
            }
            MigClientRenderer.destroyPipFbo();
            return;
        }

        long now = System.currentTimeMillis();
        synchronized (ACTIVE_TRACERS) {
            ACTIVE_TRACERS.removeIf(t -> t.expiresAtMs() <= now);
        }

        // Advance ADS and lean smoothers (1/20s tick)
        float targetAds = adsHeld ? 1.0f : 0.0f;
        adsProgress += (targetAds - adsProgress) * 0.42f;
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
        double x = pkt.startXUm() * 1e-6;
        double y = pkt.startYUm() * 1e-6;
        double z = pkt.startZUm() * 1e-6;
        SoundEvent sound = switch (pkt.eventType()) {
            case SUPERSONIC_CRACK -> MigRegistriesNeo.SOUND_SUPERSONIC_CRACK.get();
            case MUZZLE_REPORT -> selectMuzzleSound(mc, x, y, z, pkt);
            case RICOCHET -> MigRegistriesNeo.SOUND_FAULT_JAM.get();
            default -> null;
        };
        if (sound != null) {
            float vol = pkt.eventType() == S2CBallisticEventPacket.EventType.SUPERSONIC_CRACK ? 0.75f : 1.6f;
            if (sound == MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get()) {
                vol = 0.65f;
            }
            mc.level.playLocalSound(x, y, z, sound, SoundSource.PLAYERS, vol, 0.95f + mc.level.random.nextFloat() * 0.1f, false);
        }
    }

    private static SoundEvent selectMuzzleSound(Minecraft mc, double x, double y, double z, S2CBallisticEventPacket pkt) {
        if (mc.level != null) {
            for (Player p : mc.level.players()) {
                if (p.getEyePosition().distanceToSqr(x, y, z) <= 4.0) {
                    ItemStack held = p.getMainHandItem();
                    if (held.getItem() instanceof MigWeaponItem) {
                        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
                        if (MigCanonicalCatalog.aggregateModifiers(attach).soundModBp() < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP) {
                            return MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get();
                        }
                    }
                }
            }
        }
        if (pkt.ammoId() != null) {
            String path = pkt.ammoId().getPath();
            if (path.contains("127")) return MigRegistriesNeo.SOUND_FIRE_HEAVY.get();
            if (path.contains("12ga")) return MigRegistriesNeo.SOUND_FIRE_SHOTGUN.get();
            if (path.contains("9x19") || path.contains("357")) return MigRegistriesNeo.SOUND_FIRE_PISTOL.get();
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
    public static void toggleBrace() { braceActive = !braceActive; }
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
