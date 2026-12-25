package io.github.muxue1230.mig.neoforge.server;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFireModePacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SLeanPacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SOpticAdjustPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.ballistics.SegmentedHitbox;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;
import io.github.muxue1230.mig.neoforge.item.MigAmmoItem;
import io.github.muxue1230.mig.neoforge.item.MigMagazineItem;
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.fsm.WeaponFsmEngine;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-authoritative weapon packet handler &amp; per-tick FSM/thermal coordinator.
 */
public final class MigServerWeaponHandler {
    public static final ResourceKey<DamageType> CHAMBER_RUPTURE_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "chamber_rupture")
    );
    private static final double ACOUSTIC_RADIUS = 256.0;
    /** ±15 degrees lag tolerance for client aim validation in 0.01 mrad. */
    public static final int MAX_AIM_TOLERANCE_001_MRAD = 26_200;
    private static final Map<UUID, PlayerLeanState> PLAYER_LEAN = new ConcurrentHashMap<>();
    private static final Map<UUID, PlayerBurstContext> PLAYER_BURST = new ConcurrentHashMap<>();
    private static final Map<UUID, Integer> PLAYER_LAST_SLOT = new ConcurrentHashMap<>();

    private MigServerWeaponHandler() {}

    public record PlayerLeanState(int leanBp, boolean proneOrBrace, boolean ads) {
        public static final PlayerLeanState DEFAULT = new PlayerLeanState(0, false, false);
    }

    private record PlayerBurstContext(int leanBp, boolean breathHold, ResourceLocation weaponId) {}

    public static void clearPlayerState(UUID playerId) {
        PLAYER_LEAN.remove(playerId);
        PLAYER_BURST.remove(playerId);
        PLAYER_LAST_SLOT.remove(playerId);
    }

    /**
     * Returns the server-validated, sphere-sweep anti-clipped {@link PlayerLeanState} for {@code player}.
     */
    public static PlayerLeanState leanStateFor(ServerPlayer player) {
        PlayerLeanState raw = PLAYER_LEAN.getOrDefault(player.getUUID(), PlayerLeanState.DEFAULT);
        boolean validBrace = raw.proneOrBrace()
                && player.onGround()
                && !player.isSprinting()
                && player.getDeltaMovement().horizontalDistanceSqr() < 0.04;
        if (raw.leanBp() == 0) {
            return validBrace == raw.proneOrBrace() ? raw : new PlayerLeanState(0, validBrace, raw.ads());
        }
        int yaw001 = to001Mrad(player.getYRot());
        long wallDistUm = computeSphereWallDistanceUm(
                player.serverLevel(), player.getEyePosition(), yaw001, Integer.signum(raw.leanBp())
        );
        int clampedLean = SegmentedHitbox.clampLeanBpFromCenterWallDistance(raw.leanBp(), wallDistUm);
        return new PlayerLeanState(clampedLean, validBrace, raw.ads());
    }

    public static void tickServer(MinecraftServer server) {
        MigProjectileTicker.tick(server);
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tickPlayer(player);
        }
    }

    /**
     * Advances the held firearm FSM, burst follow-up shots, wear, and cook-off state for {@code player}.
     */
    public static void tickPlayer(ServerPlayer player) {
        tickPlayerWithRoll(player, player.serverLevel().getRandom().nextInt(10_000));
    }

    /**
     * Deterministic roll overload for repeatable server GameTests.
     */
    public static void tickPlayerWithRoll(ServerPlayer player, int roll10k) {
        int selectedSlot = player.getInventory().selected;
        Integer prevSlot = PLAYER_LAST_SLOT.put(player.getUUID(), selectedSlot);
        if (prevSlot != null && prevSlot != selectedSlot) {
            PLAYER_BURST.remove(player.getUUID());
            if (prevSlot >= 0 && prevSlot < player.getInventory().getContainerSize()) {
                clearDanglingBurst(player.getInventory().getItem(prevSlot));
            }
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) {
            PLAYER_BURST.remove(player.getUUID());
            return;
        }
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        WeaponStateData state = readState(held, spec);
        HiddenFaultData fault = readHiddenFault(held);
        MagazineStateData mag = readMag(held, spec);
        OpticStateData optic = held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT);
        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);

        int yaw001 = to001Mrad(player.getYRot());
        int pitch001 = to001Mrad(-player.getXRot());
        Vec3 eye = player.getEyePosition();
        int workmanship = MigDataComponents.readWorkmanship(held);
        int heatTreatment = MigDataComponents.readHeatTreatment(held);
        PlayerLeanState serverLean = leanStateFor(player);
        PlayerBurstContext burstCtx = PLAYER_BURST.get(player.getUUID());
        if (burstCtx != null && !spec.id().equals(burstCtx.weaponId())) {
            PLAYER_BURST.remove(player.getUUID());
            burstCtx = null;
        }
        // Cancel stale persisted burstRemaining (e.g. switched back to an interrupted burst weapon or picked one up).
        if (state.burstRemaining() > 0 && burstCtx == null) {
            state = new WeaponStateData(
                    state.fsmState(), state.fireMode(), state.chamberedAmmoId(),
                    state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                    state.boltLocked(), state.stateTimerTicks(), state.cookOffTicks(),
                    io.github.muxue1230.mig.api.weapon.FaultType.NONE, 0, state.cycleDebtMticks()
            );
            held.set(MigRegistriesNeo.WEAPON_STATE.get(), state.forServerStorage());
        }
        int burstLeanBp = burstCtx != null ? burstCtx.leanBp() : serverLean.leanBp();
        long burstWallDistUm = computeSphereWallDistanceUm(player.serverLevel(), eye, yaw001, Integer.signum(burstLeanBp));
        boolean burstBreathHold = burstCtx != null && burstCtx.breathHold();
        long gameTick = player.serverLevel().getGameTime();

        WeaponFireCoordinator.TickResolution res = WeaponFireCoordinator.tickWeapon(
                player.getId(), 0, spec, state, fault, mag, optic, attach, serviceParts,
                Math.round(eye.x * 1_000_000.0), Math.round(eye.y * 1_000_000.0), Math.round(eye.z * 1_000_000.0),
                yaw001, pitch001, burstLeanBp, burstWallDistUm,
                MigConstants.AMBIENT_TEMP_01K, workmanship, heatTreatment, gameTick,
                roll10k, burstBreathHold, serverLean.proneOrBrace()
        );
        if (res.fsmResult().state().burstRemaining() <= 0 || res.fsmResult().hiddenFault().isFaulted()) {
            PLAYER_BURST.remove(player.getUUID());
        }

        applyFsmResult(player, held, spec, res.fsmResult(),
                res.burstShotFired() || res.fsmResult().soundClick() || res.chamberRuptured(), true);
        if (res.chamberRuptured()) {
            applyChamberRuptureEffect(player, res.shooterDamageMilliHp());
        }
        if (!res.firedShots().isEmpty()) {
            double effectiveRadius = Math.max(24.0, ACOUSTIC_RADIUS * (res.soundModBp() / (double) MigConstants.BP_ONE));
            for (WeaponFireCoordinator.FiredShot shot : res.firedShots()) {
                if (shot.projectiles().isEmpty()) {
                    continue;
                }
                AmmoSpec ammo = MigCanonicalCatalog.findAmmo(shot.ammoId()).orElse(null);
                if (ammo == null) {
                    continue;
                }
                MigProjectileTicker.spawn(player.serverLevel(), player.getUUID(), ammo, shot.projectiles());
                int v0 = shotEffectiveVelocityMmS(shot);
                broadcastAcousticReport(player, ammo, v0, eye, effectiveRadius, res.suppressed(), res.soundModBp());
                for (S2CBallisticEventPacket ev : shot.ballisticEvents()) {
                    if (ev.eventType() == S2CBallisticEventPacket.EventType.TRACER) {
                        MigPlatform.network().sendToNear(player.serverLevel(), eye.x, eye.y, eye.z, effectiveRadius, ev);
                    }
                }
            }
        }
        if (res.chamberRuptured()
                || res.burstShotFired()
                || res.fsmResult().cookOffFired()
                || !res.firedShots().isEmpty()
                || res.fsmResult().state().fsmState() != state.fsmState()
                || !Objects.equals(res.fsmResult().state().chamberedAmmoId(), state.chamberedAmmoId())
                || res.fsmResult().state().burstRemaining() != state.burstRemaining()
                || gameTick % 10L == 0L) {
            MigPlatform.network().sendToTrackingAndSelf(player, res.syncPacket());
        }
    }

    public static void handleFire(ServerPlayer player, C2SFirePacket pkt) {
        handleFireWithRoll(player, pkt, player.serverLevel().getRandom().nextInt(10_000));
    }

    /**
     * Deterministic roll overload for repeatable server GameTests.
     */
    public static void handleFireWithRoll(ServerPlayer player, C2SFirePacket pkt, int roll10k) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        ServerLevel level = player.serverLevel();
        WeaponStateData state = readState(held, spec);
        HiddenFaultData fault = readHiddenFault(held);
        MagazineStateData mag = readMag(held, spec);
        OpticStateData optic = held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT);
        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);

        // Server-side aim & lean validation
        int serverYaw = to001Mrad(player.getYRot());
        int serverPitch = to001Mrad(-player.getXRot());
        int validatedYaw = clampAngleDelta001Mrad(pkt.yaw001Mrad(), serverYaw, MAX_AIM_TOLERANCE_001_MRAD);
        int validatedPitch = MigFixedMath.clamp(
                pkt.pitch001Mrad(),
                Math.max(-MigTrigLut.QUARTER_TURN + 100, serverPitch - MAX_AIM_TOLERANCE_001_MRAD),
                Math.min(MigTrigLut.QUARTER_TURN - 100, serverPitch + MAX_AIM_TOLERANCE_001_MRAD)
        );
        PlayerLeanState serverLean = leanStateFor(player);
        int validatedLeanBp = MigFixedMath.clamp(pkt.leanBp(), -MigConstants.BP_ONE, MigConstants.BP_ONE);
        C2SFirePacket validatedPkt = new C2SFirePacket(
                pkt.sequence(), validatedYaw, validatedPitch, validatedLeanBp, pkt.breathHold()
        );

        Vec3 eye = player.getEyePosition();
        long wallDistUm = computeSphereWallDistanceUm(level, eye, validatedYaw, Integer.signum(validatedLeanBp));
        int workmanship = MigDataComponents.readWorkmanship(held);
        int heatTreatment = MigDataComponents.readHeatTreatment(held);
        long gameTick = level.getGameTime();
        long seed = gameTick ^ ((long) pkt.sequence() << 16) ^ player.getUUID().getLeastSignificantBits();

        WeaponFireCoordinator.FireResolution res = WeaponFireCoordinator.resolveFire(
                player.getId(), 0, spec, state, fault, mag, optic, attach, serviceParts, validatedPkt,
                Math.round(eye.x * 1_000_000.0), Math.round(eye.y * 1_000_000.0), Math.round(eye.z * 1_000_000.0),
                wallDistUm, MigConstants.AMBIENT_TEMP_01K, workmanship, heatTreatment, gameTick, roll10k, seed,
                serverLean.proneOrBrace()
        );
        if (res.fsmResult().state().burstRemaining() > 0 && !res.fsmResult().hiddenFault().isFaulted()) {
            PLAYER_BURST.put(player.getUUID(), new PlayerBurstContext(validatedLeanBp, pkt.breathHold(), spec.id()));
        } else {
            PLAYER_BURST.remove(player.getUUID());
        }

        applyFsmResult(player, held, spec, res.fsmResult(), true, true);
        if (res.chamberRuptured()) {
            applyChamberRuptureEffect(player, res.shooterDamageMilliHp());
        }

        if (!res.firedShots().isEmpty()) {
            double effectiveAcousticRadius = Math.max(24.0, ACOUSTIC_RADIUS * (res.soundModBp() / (double) MigConstants.BP_ONE));
            for (WeaponFireCoordinator.FiredShot shot : res.firedShots()) {
                if (shot.projectiles().isEmpty()) {
                    continue;
                }
                AmmoSpec ammo = MigCanonicalCatalog.findAmmo(shot.ammoId()).orElse(null);
                if (ammo == null) {
                    continue;
                }
                MigProjectileTicker.spawn(level, player.getUUID(), ammo, shot.projectiles());
                int v0 = shotEffectiveVelocityMmS(shot);
                broadcastAcousticReport(player, ammo, v0, eye, effectiveAcousticRadius, res.suppressed(), res.soundModBp());
                for (S2CBallisticEventPacket ev : shot.ballisticEvents()) {
                    if (ev.eventType() == S2CBallisticEventPacket.EventType.TRACER) {
                        MigPlatform.network().sendToNear(level, eye.x, eye.y, eye.z, effectiveAcousticRadius, ev);
                    }
                }
            }
        }
        MigPlatform.network().sendToTrackingAndSelf(player, res.syncPacket());
    }

    public static void handleFireMode(ServerPlayer player, C2SFireModePacket pkt) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        WeaponFsmEngine.FsmStepResult res = WeaponFsmEngine.handleFireMode(
                spec, readState(held, spec), readHiddenFault(held), readMag(held, spec),
                held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY),
                held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY),
                pkt
        );
        PLAYER_BURST.remove(player.getUUID());
        applyFsmResult(player, held, spec, res, true, true);
        sendSync(player, spec, res);
    }

    public static void handleReload(ServerPlayer player, C2SReloadPacket pkt) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        AttachmentsData heldAttach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
        MagazineStateData currentMag = readMag(held, spec);
        MagazineStateData replacementMag = null;
        int magSlot = -1;
        boolean detachable = spec.slots().contains(AttachmentSlot.MAGAZINE);
        if (pkt.op() != C2SReloadPacket.ReloadOp.BOLT_LOCK) {
            if (detachable) {
                magSlot = findBestMagazineSlot(player.getInventory(), spec, heldAttach);
                if (magSlot >= 0) {
                    ItemStack magStack = player.getInventory().getItem(magSlot);
                    replacementMag = ((MigMagazineItem) magStack.getItem()).getOrCreateState(magStack);
                }
            } else {
                replacementMag = fillFromLooseAmmo(player.getInventory(), spec, currentMag, false);
            }
        }

        WeaponStateData preState = readState(held, spec);
        HiddenFaultData preFault = readHiddenFault(held);
        WeaponFsmState preFsm = preState.fsmState();

        WeaponFsmEngine.FsmStepResult res = WeaponFsmEngine.handleReload(
                spec, preState, preFault, currentMag, replacementMag,
                held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                heldAttach,
                serviceParts,
                pkt, player.serverLevel().getGameTime()
        );

        if (res.ejectedAmmoId() != null
                && !preFault.isFaulted()
                && preFsm != WeaponFsmState.FAULTED
                && preFsm != WeaponFsmState.CLEARING_STAGE_1
                && preFsm != WeaponFsmState.CLEARING_STAGE_2) {
            MigPlatform.registries().findItem(res.ejectedAmmoId()).ifPresent(item ->
                    player.getInventory().placeItemBackInInventory(new ItemStack(item, 1)));
        }

        AttachmentsData updatedAttach = null;
        if (res.actionAccepted() && pkt.op() != C2SReloadPacket.ReloadOp.BOLT_LOCK) {
            boolean enteredReload = res.state().fsmState() == WeaponFsmState.RELOADING_TAC
                    || res.state().fsmState() == WeaponFsmState.RELOADING_DRY;
            if (enteredReload) {
                PLAYER_BURST.remove(player.getUUID());
                if (detachable && magSlot >= 0 && res.magazineInserted()) {
                    ItemStack usedMag = player.getInventory().removeItem(magSlot, 1);
                    if (!usedMag.isEmpty()) {
                        if (res.magazineStripped()) {
                            if (pkt.op() == C2SReloadPacket.ReloadOp.SPEED_RELOAD) {
                                dropMagazine(player, spec, heldAttach, currentMag);
                            } else {
                                returnMagazineToInventory(player, spec, heldAttach, currentMag);
                            }
                        }
                        if (usedMag.getItem() instanceof MigMagazineItem insertedMagItem) {
                            updatedAttach = res.attachments().withSlot(
                                    AttachmentSlot.MAGAZINE,
                                    insertedMagItem.partId(),
                                    readPartMeta(usedMag)
                            );
                        }
                    }
                } else if (!detachable && replacementMag != null) {
                    fillFromLooseAmmo(player.getInventory(), spec, currentMag, true);
                }
            }
        }
        applyFsmResult(player, held, spec, res, true, true);
        if (updatedAttach != null) {
            held.set(MigRegistriesNeo.ATTACHMENTS.get(), updatedAttach);
        }
        sendSync(player, spec, res);
    }

    public static void handleMagOp(ServerPlayer player, C2SMagOpPacket pkt) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        AttachmentsData heldAttach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
        MagazineStateData currentMag = readMag(held, spec);
        MagazineStateData magToInsert = null;
        int magSlot = -1;
        boolean detachable = spec.slots().contains(AttachmentSlot.MAGAZINE);
        boolean hasMountedMag = !detachable || heldAttach.get(AttachmentSlot.MAGAZINE) != null;
        if (detachable && pkt.op() == C2SMagOpPacket.MagOp.STRIP_OR_INSERT && !hasMountedMag) {
            boolean clearingStage2 = readState(held, spec).fsmState() == WeaponFsmState.CLEARING_STAGE_2;
            magSlot = findBestMagazineSlot(player.getInventory(), spec, heldAttach, clearingStage2);
            if (magSlot >= 0) {
                ItemStack magStack = player.getInventory().getItem(magSlot);
                magToInsert = ((MigMagazineItem) magStack.getItem()).getOrCreateState(magStack);
            }
        }

        WeaponFsmEngine.FsmStepResult res = WeaponFsmEngine.handleMagOp(
                spec, readState(held, spec), readHiddenFault(held), currentMag, magToInsert,
                held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                heldAttach,
                serviceParts,
                pkt
        );

        AttachmentsData updatedAttach = null;
        if (res.actionAccepted()) {
            if (res.magazineStripped() && detachable) {
                returnMagazineToInventory(player, spec, heldAttach, currentMag);
                updatedAttach = res.attachments().withSlot(AttachmentSlot.MAGAZINE, null);
                PLAYER_BURST.remove(player.getUUID());
            }
            if (res.magazineInserted() && magSlot >= 0) {
                ItemStack usedMag = player.getInventory().removeItem(magSlot, 1);
                if (usedMag.getItem() instanceof MigMagazineItem insertedMagItem) {
                    updatedAttach = res.attachments().withSlot(
                            AttachmentSlot.MAGAZINE,
                            insertedMagItem.partId(),
                            readPartMeta(usedMag)
                    );
                }
            }
            if (res.magCheck() != null) {
                String bucket = magCheckBucket(detachable && !hasMountedMag, res.magCheck().count(), res.magCheck().capacity());
                player.displayClientMessage(Component.translatable("msg.mig.mag_check." + bucket), true);
            }
        }
        applyFsmResult(player, held, spec, res, true, true);
        if (updatedAttach != null) {
            held.set(MigRegistriesNeo.ATTACHMENTS.get(), updatedAttach);
        }
        sendSync(player, spec, res);
    }

    public static void handleClearStep(ServerPlayer player, C2SClearStepPacket pkt) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        WeaponStateData preState = readState(held, spec);
        HiddenFaultData preFault = readHiddenFault(held);
        WeaponFsmState preFsm = preState.fsmState();

        WeaponFsmEngine.FsmStepResult res = WeaponFsmEngine.handleClearStep(
                spec, preState, preFault, readMag(held, spec),
                held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY),
                held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY),
                pkt
        );
        if (res.ejectedAmmoId() != null
                && !preFault.isFaulted()
                && preFsm != WeaponFsmState.FAULTED
                && preFsm != WeaponFsmState.CLEARING_STAGE_1
                && preFsm != WeaponFsmState.CLEARING_STAGE_2) {
            MigPlatform.registries().findItem(res.ejectedAmmoId()).ifPresent(item ->
                    player.getInventory().placeItemBackInInventory(new ItemStack(item, 1)));
        }
        applyFsmResult(player, held, spec, res, true, true);
        sendSync(player, spec, res);
    }

    public static void handleOpticAdjust(ServerPlayer player, C2SOpticAdjustPacket pkt) {
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem weaponItem)) return;
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
        if (spec == null) return;

        WeaponFsmEngine.FsmStepResult res = WeaponFsmEngine.handleOpticAdjust(
                spec, readState(held, spec), readHiddenFault(held), readMag(held, spec),
                held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY),
                held.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY),
                pkt
        );
        applyFsmResult(player, held, spec, res, true, true);
        sendSync(player, spec, res);
    }

    private static String magCheckBucket(boolean unmounted, int count, int capacity) {
        if (unmounted) return "no_mag";
        if (count <= 0) return "empty";
        if (capacity <= 0) return "half";
        int pct = (count * 100) / capacity;
        if (count >= capacity) return "full";
        if (pct >= 85) return "almost_full";
        if (pct >= 65) return "three_quarter";
        if (pct >= 35) return "half";
        if (pct >= 15) return "quarter";
        return "nearly_empty";
    }

    public static void handleLean(ServerPlayer player, C2SLeanPacket pkt) {
        int clampedLean = MigFixedMath.clamp(pkt.leanTargetBp(), -MigConstants.BP_ONE, MigConstants.BP_ONE);
        PLAYER_LEAN.put(player.getUUID(), new PlayerLeanState(clampedLean, pkt.proneOrBrace(), pkt.ads()));
    }

    private static void applyFsmResult(ServerPlayer player, ItemStack held, WeaponSpec spec, WeaponFsmEngine.FsmStepResult res, boolean playSounds) {
        applyFsmResult(player, held, spec, res, playSounds, false);
    }

    private static void applyFsmResult(
            ServerPlayer player,
            ItemStack held,
            WeaponSpec spec,
            WeaponFsmEngine.FsmStepResult res,
            boolean playSounds,
            boolean updateServiceParts
    ) {
        held.set(MigRegistriesNeo.WEAPON_STATE.get(), res.state().forServerStorage());
        held.set(MigRegistriesNeo.HIDDEN_FAULTS.get(), res.hiddenFault());
        held.set(MigRegistriesNeo.MAGAZINE_STATE.get(), res.magazine());
        held.set(MigRegistriesNeo.OPTIC_STATE.get(), res.opticState());
        held.set(MigRegistriesNeo.ATTACHMENTS.get(), res.attachments());
        if (updateServiceParts) {
            held.set(MigRegistriesNeo.SERVICE_PARTS.get(), res.serviceParts());
        }

        if (playSounds) {
            ServerLevel level = player.serverLevel();
            if (res.soundClick()) {
                SoundEvent ev = res.hiddenFault().isFaulted()
                        ? MigRegistriesNeo.SOUND_FAULT_JAM.get()
                        : MigRegistriesNeo.SOUND_DRY_FIRE.get();
                level.playSound(null, player.blockPosition(), ev, SoundSource.PLAYERS, 0.7f, 1.0f);
            }
            if (res.soundRack()) {
                level.playSound(null, player.blockPosition(), MigRegistriesNeo.SOUND_BOLT_RACK.get(), SoundSource.PLAYERS, 0.8f, 1.0f);
            }
            if (res.magazineStripped()) {
                level.playSound(null, player.blockPosition(), MigRegistriesNeo.SOUND_MAG_OUT.get(), SoundSource.PLAYERS, 0.7f, 1.0f);
            }
            if (res.magazineInserted()) {
                level.playSound(null, player.blockPosition(), MigRegistriesNeo.SOUND_MAG_IN.get(), SoundSource.PLAYERS, 0.7f, 1.0f);
            }
        }
    }

    private static void applyChamberRuptureEffect(ServerPlayer player, int shooterDamageMilliHp) {
        ServerLevel level = player.serverLevel();
        float damage = Math.max(0.5f, shooterDamageMilliHp / 1000.0f);
        ResourceKey<DamageType> dmgKey = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .containsKey(CHAMBER_RUPTURE_DAMAGE_TYPE)
                ? CHAMBER_RUPTURE_DAMAGE_TYPE
                : DamageTypes.EXPLOSION;
        var source = level.damageSources().source(dmgKey);
        int prevInvuln = player.invulnerableTime;
        player.invulnerableTime = 0;
        boolean hurt = player.hurt(source, damage);
        if (!hurt) {
            player.invulnerableTime = prevInvuln;
        }
        level.playSound(null, player.blockPosition(), SoundEvents.GENERIC_EXPLODE.value(),
                SoundSource.PLAYERS, 0.9f, 1.15f);
        Vec3 eye = player.getEyePosition();
        Vec3 muzzle = eye.add(player.getLookAngle().scale(0.45));
        level.sendParticles(ParticleTypes.SMOKE, muzzle.x, muzzle.y, muzzle.z, 12, 0.12, 0.12, 0.12, 0.04);
        level.sendParticles(ParticleTypes.FLAME, muzzle.x, muzzle.y, muzzle.z, 6, 0.08, 0.08, 0.08, 0.03);
    }

    private static void sendSync(ServerPlayer player, WeaponSpec spec, WeaponFsmEngine.FsmStepResult res) {
        S2CWeaponSyncPacket sync = S2CWeaponSyncPacket.fromServerState(
                player.getId(), 0, res.state(), res.magazine().count(), res.boltOffsetBp()
        );
        MigPlatform.network().sendToTrackingAndSelf(player, sync);
    }

    private static void broadcastAcousticReport(
            ServerPlayer shooter,
            AmmoSpec ammo,
            int v0MmS,
            Vec3 muzzle,
            double radius,
            boolean suppressed,
            int soundModBp
    ) {
        ServerLevel level = shooter.serverLevel();
        if (suppressed) {
            float vol = Math.max(0.35f, (soundModBp / (float) MigConstants.BP_ONE) * 1.1f);
            level.playSound(
                    null, muzzle.x, muzzle.y, muzzle.z,
                    MigRegistriesNeo.SOUND_FIRE_SUPPRESSED.get(),
                    SoundSource.PLAYERS,
                    vol,
                    0.95f + level.random.nextFloat() * 0.1f
            );
        }

        long mx = Math.round(muzzle.x * 1_000_000.0);
        long my = Math.round(muzzle.y * 1_000_000.0);
        long mz = Math.round(muzzle.z * 1_000_000.0);

        for (ServerPlayer listener : level.players()) {
            Vec3 pos = listener.getEyePosition();
            if (pos.distanceToSqr(muzzle) > radius * radius) {
                continue;
            }
            List<S2CBallisticEventPacket> packets = WeaponFireCoordinator.buildAcousticPacketsForListener(
                    ammo.id(), v0MmS, mx, my, mz,
                    Math.round(pos.x * 1_000_000.0), Math.round(pos.y * 1_000_000.0), Math.round(pos.z * 1_000_000.0),
                    ammo.tracer()
            );
            for (S2CBallisticEventPacket pkt : packets) {
                if (suppressed && pkt.eventType() == S2CBallisticEventPacket.EventType.MUZZLE_REPORT) {
                    continue;
                }
                S2CBallisticEventPacket bound = new S2CBallisticEventPacket(
                        pkt.eventType(), pkt.ammoId(),
                        pkt.startXUm(), pkt.startYUm(), pkt.startZUm(),
                        pkt.endXUm(), pkt.endYUm(), pkt.endZUm(),
                        pkt.velocityMmS(), pkt.acousticDelayTicks(), pkt.tracer(),
                        shooter.getId()
                );
                MigPlatform.network().sendToPlayer(listener, bound);
            }
        }
    }

    /**
     * Sweeps a {@code 0.22 m} sphere horizontally from {@code eye} along the lean direction
     * against {@link Level#getBlockCollisions} and returns the distance from player center
     * to the nearest obstructing wall in {@code μm} (for {@link SegmentedHitbox#clampLeanBpFromCenterWallDistance}).
     */
    public static long computeSphereWallDistanceUm(Level level, Vec3 eye, int yaw001Mrad, int leanDirectionSign) {
        if (leanDirectionSign == 0) {
            return 2_000_000L;
        }
        double yawRad = yaw001Mrad / (double) MigConstants.RADIAN_001_MRAD;
        double rightX = -Math.cos(yawRad);
        double rightZ = -Math.sin(yawRad);
        double dirSign = leanDirectionSign > 0 ? 1.0 : -1.0;
        double dx = rightX * dirSign;
        double dz = rightZ * dirSign;

        double radius = MigConstants.LEAN_RADIUS_UM * 1e-6;
        double radiusSq = radius * radius;
        double maxTravel = (MigConstants.LEAN_OFFSET_UM + MigConstants.LEAN_CLEARANCE_UM) * 1e-6 + 0.25;

        AABB baseBox = new AABB(
                eye.x - radius, eye.y - radius, eye.z - radius,
                eye.x + radius, eye.y + radius, eye.z + radius
        );
        AABB sweepBounds = baseBox.expandTowards(dx * maxTravel, 0.0, dz * maxTravel);
        Vec3 end = new Vec3(eye.x + dx * maxTravel, eye.y, eye.z + dz * maxTravel);

        double minTravel = maxTravel;
        for (VoxelShape shape : level.getBlockCollisions(null, sweepBounds)) {
            for (AABB blockBox : shape.toAabbs()) {
                if (distanceSqrToBox(blockBox, eye.x, eye.y, eye.z) <= radiusSq) {
                    return MigConstants.LEAN_RADIUS_UM;
                }
                AABB inflated = blockBox.inflate(radius);
                if (!inflated.contains(eye) && inflated.clip(eye, end).isEmpty()) {
                    continue;
                }
                double limit = Math.min(minTravel, maxTravel);
                double prevT = 0.0;
                for (double t = 0.01; t <= limit + 1e-6; t += 0.01) {
                    double ct = Math.min(t, limit);
                    if (distanceSqrToBox(blockBox, eye.x + dx * ct, eye.y, eye.z + dz * ct) <= radiusSq) {
                        double lo = prevT;
                        double hi = ct;
                        for (int iter = 0; iter < 6; iter++) {
                            double mid = 0.5 * (lo + hi);
                            if (distanceSqrToBox(blockBox, eye.x + dx * mid, eye.y, eye.z + dz * mid) <= radiusSq) {
                                hi = mid;
                            } else {
                                lo = mid;
                            }
                        }
                        minTravel = Math.min(minTravel, lo);
                        break;
                    }
                    prevT = ct;
                }
            }
        }
        if (minTravel >= maxTravel) {
            return 2_000_000L;
        }
        return Math.round((minTravel + radius) * 1_000_000.0);
    }

    private static double distanceSqrToBox(AABB box, double x, double y, double z) {
        double cx = Math.max(box.minX, Math.min(box.maxX, x));
        double cy = Math.max(box.minY, Math.min(box.maxY, y));
        double cz = Math.max(box.minZ, Math.min(box.maxZ, z));
        double dx = x - cx;
        double dy = y - cy;
        double dz = z - cz;
        return dx * dx + dy * dy + dz * dz;
    }

    private static int clampAngleDelta001Mrad(int clientAngle, int serverAngle, int maxDelta) {
        int fullTurn = MigTrigLut.FULL_TURN;
        int halfTurn = MigTrigLut.HALF_TURN;
        int diff = (clientAngle - serverAngle) % fullTurn;
        if (diff > halfTurn) diff -= fullTurn;
        if (diff < -halfTurn) diff += fullTurn;
        int clamped = MigFixedMath.clamp(diff, -maxDelta, maxDelta);
        return serverAngle + clamped;
    }

    private static int findBestMagazineSlot(Inventory inv, WeaponSpec spec, AttachmentsData currentAttachments) {
        return findBestMagazineSlot(inv, spec, currentAttachments, false);
    }

    /**
     * @param allowEmpty when true (DOUBLE_FEED clearance stage 2) an empty magazine is an acceptable fallback so the
     *                   weapon can never soft-lock when the stripped magazine was already empty.
     */
    private static int findBestMagazineSlot(Inventory inv, WeaponSpec spec, AttachmentsData currentAttachments, boolean allowEmpty) {
        int bestSlot = -1;
        int bestCount = -1;
        for (int i = 0; i < inv.getContainerSize(); i++) {
            ItemStack st = inv.getItem(i);
            if (st.getItem() instanceof MigMagazineItem magItem && magItem.caliberId().equals(spec.caliberId())) {
                var partSpec = MigCanonicalCatalog.findPart(magItem.partId()).orElse(null);
                if (partSpec != null && !MigCanonicalCatalog.validateAttachment(spec, AttachmentSlot.MAGAZINE, partSpec, currentAttachments).valid()) {
                    continue;
                }
                MagazineStateData data = magItem.getOrCreateState(st);
                if ((allowEmpty || !data.isEmpty()) && data.count() > bestCount) {
                    bestCount = data.count();
                    bestSlot = i;
                }
            }
        }
        return bestSlot;
    }

    private static @Nullable MagazineStateData fillFromLooseAmmo(Inventory inv, WeaponSpec spec, MagazineStateData cur, boolean commit) {
        MagazineStateData working = cur;
        boolean added = false;
        for (int i = 0; i < inv.getContainerSize() && !working.isFull(); i++) {
            ItemStack st = inv.getItem(i);
            if (!(st.getItem() instanceof MigAmmoItem ammoItem)) continue;
            AmmoSpec ammo = MigCanonicalCatalog.findAmmo(ammoItem.ammoId()).orElse(null);
            if (ammo == null || !MagazineOps.isCompatible(working, ammo)) continue;
            int space = working.capacity() - working.count();
            int take = Math.min(space, st.getCount());
            for (int r = 0; r < take; r++) {
                working = MagazineOps.pushRound(working, ammo);
            }
            if (commit) {
                st.shrink(take);
                if (st.isEmpty()) inv.setItem(i, ItemStack.EMPTY);
            }
            added = true;
        }
        return added ? working : null;
    }

    private static ItemStack createMagazineStack(WeaponSpec spec, AttachmentsData attachments, MagazineStateData oldMag) {
        ResourceLocation mountedMagId = attachments.get(AttachmentSlot.MAGAZINE);
        if (mountedMagId == null) {
            return ItemStack.EMPTY;
        }
        var optItem = MigPlatform.registries().findItem(mountedMagId);
        if (optItem.isPresent() && optItem.get() instanceof MigMagazineItem magItem
                && magItem.caliberId().equals(spec.caliberId())
                && magItem.capacity() == oldMag.capacity()) {
            ItemStack st = new ItemStack(magItem, 1);
            st.set(MigRegistriesNeo.MAGAZINE_STATE.get(), oldMag);
            writePartMeta(st, attachments.meta(AttachmentSlot.MAGAZINE));
            return st;
        }
        return ItemStack.EMPTY;
    }

    private static AttachmentsData.PartMeta readPartMeta(ItemStack stack) {
        return new AttachmentsData.PartMeta(
                stack.getOrDefault(MigRegistriesNeo.PART_WEAR.get(), 0),
                MigDataComponents.readWorkmanship(stack),
                MigDataComponents.readHeatTreatment(stack),
                MigDataComponents.readTemperature(stack)
        );
    }

    private static void writePartMeta(ItemStack stack, AttachmentsData.PartMeta meta) {
        if (meta.wearBp() > 0) {
            stack.set(MigRegistriesNeo.PART_WEAR.get(), meta.wearBp());
        }
        MigDataComponents.lookup(MigDataComponents.MI_WORKMANSHIP).ifPresent(t -> stack.set(t, meta.workmanship()));
        MigDataComponents.lookup(MigDataComponents.MI_HEAT_TREATMENT).ifPresent(t -> stack.set(t, meta.heatTreatment()));
        MigDataComponents.lookup(MigDataComponents.MI_TEMPERATURE).ifPresent(t -> stack.set(t, meta.temperature01K()));
    }

    private static void returnMagazineToInventory(ServerPlayer player, WeaponSpec spec, AttachmentsData attachments, MagazineStateData oldMag) {
        ItemStack st = createMagazineStack(spec, attachments, oldMag);
        if (st.isEmpty()) return;
        if (!player.getInventory().add(st) || !st.isEmpty()) {
            player.drop(st, false);
        }
    }

    private static void dropMagazine(ServerPlayer player, WeaponSpec spec, AttachmentsData attachments, MagazineStateData oldMag) {
        ItemStack st = createMagazineStack(spec, attachments, oldMag);
        if (!st.isEmpty()) {
            player.drop(st, false);
        }
    }

    private static WeaponStateData readState(ItemStack stack, WeaponSpec spec) {
        WeaponStateData data = stack.get(MigRegistriesNeo.WEAPON_STATE.get());
        if (data != null) return data;
        var mode = spec.fireModes().isEmpty() ? io.github.muxue1230.mig.api.spec.FireMode.SEMI : spec.fireModes().get(0);
        return new WeaponStateData(
                WeaponFsmState.IDLE,
                mode, null, MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0,
                io.github.muxue1230.mig.api.weapon.FaultType.NONE
        );
    }

    private static HiddenFaultData readHiddenFault(ItemStack stack) {
        return stack.getOrDefault(MigRegistriesNeo.HIDDEN_FAULTS.get(), HiddenFaultData.NONE);
    }

    private static MagazineStateData readMag(ItemStack stack, WeaponSpec spec) {
        MagazineStateData data = stack.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        return data != null ? data : MagazineOps.createEmptyForWeapon(spec);
    }

    private static void clearDanglingBurst(ItemStack stack) {
        if (!(stack.getItem() instanceof MigWeaponItem)) return;
        WeaponStateData st = stack.get(MigRegistriesNeo.WEAPON_STATE.get());
        if (st != null && st.burstRemaining() > 0) {
            WeaponStateData cleared = new WeaponStateData(
                    st.fsmState(), st.fireMode(), st.chamberedAmmoId(),
                    st.barrelTemp01K(), st.barrelWearBp(), st.foulingBp(),
                    st.boltLocked(), st.stateTimerTicks(), st.cookOffTicks(),
                    io.github.muxue1230.mig.api.weapon.FaultType.NONE, 0, st.cycleDebtMticks()
            );
            stack.set(MigRegistriesNeo.WEAPON_STATE.get(), cleared.forServerStorage());
        }
    }

    private static int shotEffectiveVelocityMmS(WeaponFireCoordinator.FiredShot shot) {
        for (S2CBallisticEventPacket ev : shot.ballisticEvents()) {
            if (ev.eventType() == S2CBallisticEventPacket.EventType.MUZZLE_REPORT) {
                return ev.velocityMmS();
            }
        }
        return shot.internalSolution().muzzleVelocityMmS();
    }

    private static int to001Mrad(float deg) {
        return (int) Math.round(Math.toRadians(deg) * MigConstants.RADIAN_001_MRAD);
    }
}
