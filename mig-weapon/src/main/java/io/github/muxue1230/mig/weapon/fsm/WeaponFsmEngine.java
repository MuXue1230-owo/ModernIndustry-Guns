package io.github.muxue1230.mig.weapon.fsm;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFireModePacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SOpticAdjustPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.thermal.BarrelThermalModel;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Server-authoritative 12-state firearm finite state machine and 3-level zero-text malfunction engine.
 * <p>
 * All arithmetic is pure integer fixed-point. Fault identity is stored strictly inside
 * {@link HiddenFaultData} and never exposed in client-synchronized packets or component streams.
 */
public final class WeaponFsmEngine {
    public static final int CLEAR_BIT_BOLT_LOCK = 1;
    public static final int CLEAR_BIT_MAG_STRIPPED = 1 << 1;
    public static final int CLEAR_BIT_RACKED = 1 << 2;

    public static final int TAC_RELOAD_TICKS = 20;
    public static final int DRY_RELOAD_TICKS = 28;
    public static final int CHAMBER_TICKS = 6;

    public static final int MAX_FOULING_BP = 10_000;
    public static final int MAX_WEAR_BP = 10_000;

    private WeaponFsmEngine() {}

    public record FsmStepResult(
            WeaponStateData state,
            HiddenFaultData hiddenFault,
            MagazineStateData magazine,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            boolean actionAccepted,
            boolean shotFired,
            boolean cookOffFired,
            @Nullable ResourceLocation firedAmmoId,
            @Nullable ResourceLocation ejectedAmmoId,
            boolean magazineStripped,
            boolean magazineInserted,
            boolean soundClick,
            boolean soundRack,
            @Nullable MagazineOps.MagCheckResult magCheck,
            int boltOffsetBp
    ) {}

    public static int activeRpmFor(WeaponSpec weapon, WeaponStateData state) {
        if (state.fireMode() == FireMode.BURST && state.burstRemaining() > 0) {
            return weapon.handling().effectiveBurstRpm(weapon.rpm());
        }
        if (state.fireMode() == FireMode.PUMP) {
            return Math.min(weapon.rpm(), 90);
        }
        return weapon.rpm();
    }

    public static int cycleTicksForRpm(int rpm) {
        if (rpm <= 0) {
            return 1;
        }
        // 20 ticks/s * 60 s/min = 1200 ticks/min. Subtract 1 firing tick.
        int totalShotTicks = Math.max(1, (1_200 + rpm / 2) / rpm);
        return Math.max(1, totalShotTicks - 1);
    }

    public static boolean hasLastRoundBoltHoldOpen(WeaponSpec weapon) {
        String id = weapon.id().getPath();
        if (id.equals("weapon_m14_wood") || id.equals("weapon_m14_ebr")) {
            return true;
        }
        String action = weapon.feedAction();
        return !weapon.openBolt()
                && !action.contains("cylinder")
                && !action.contains("break_action")
                && !action.contains("tube_pump")
                && !action.contains("internal_box_bolt")
                && !action.contains("box_mag_bolt")
                && !action.contains("long_stroke");
    }

    public static int computeBoltOffsetBp(WeaponSpec weapon, WeaponStateData state, HiddenFaultData fault) {
        return switch (state.fsmState()) {
            case IDLE, RELOADING_TAC, RELOADING_DRY -> weapon.openBolt() ? MigConstants.BP_ONE : 0;
            case READY -> weapon.openBolt() ? MigConstants.BP_ONE : 0;
            case FIRING -> 8_000;
            case CYCLING -> 5_000;
            case CHAMBERING -> 4_000;
            case BOLT_LOCKED_EMPTY, CLEARING_STAGE_1, CLEARING_STAGE_2 -> MigConstants.BP_ONE;
            case INSPECTING -> 3_500;
            case FAULTED -> switch (fault.faultType()) {
                case NONE -> 0;
                case MISFIRE -> 0;
                case SQUIB_LOAD -> 1_000;
                case FTE -> 2_000;
                case FAILURE_TO_FEED -> 3_000;
                case STOVEPIPE -> 4_500;
                case DOUBLE_FEED -> 6_000;
                case CHAMBER_RUPTURE -> 9_000;
            };
        };
    }

    /**
     * Returns {@code true} when barrel wear or any installed service part has reached 100% ({@code >= 10_000 bp}).
     */
    public static boolean isWornOutLocked(WeaponStateData state, @Nullable ServicePartsData serviceParts) {
        Objects.requireNonNull(state, "state");
        return state.barrelWearBp() >= MAX_WEAR_BP
                || (serviceParts != null && serviceParts.hasWornOutPart());
    }

    /**
     * Transitions an active fire/tick FSM result into a catastrophic {@link FaultType#CHAMBER_RUPTURE} lockout.
     */
    public static FsmStepResult applyChamberRupture(
            WeaponSpec weapon,
            FsmStepResult fsm,
            long gameTick
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(fsm, "fsm");
        WeaponStateData s = fsm.state();
        WeaponStateData rupturedState = new WeaponStateData(
                WeaponFsmState.FAULTED,
                s.fireMode(),
                null,
                s.barrelTemp01K(),
                s.barrelWearBp(),
                s.foulingBp(),
                true,
                0,
                0,
                FaultType.NONE,
                0,
                0
        );
        HiddenFaultData rupturedFault = new HiddenFaultData(FaultType.CHAMBER_RUPTURE, 0, gameTick);
        return buildResult(
                weapon,
                rupturedState,
                rupturedFault,
                fsm.magazine(),
                fsm.opticState(),
                fsm.attachments(),
                fsm.serviceParts(),
                false,
                false,
                false,
                null,
                null,
                fsm.magazineStripped(),
                fsm.magazineInserted(),
                true,
                false,
                fsm.magCheck()
        );
    }

    /**
     * Advances the weapon FSM and barrel thermal state by one server tick (50 ms).
     */
    public static FsmStepResult tick(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            long gameTick
    ) {
        return tick(weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, gameTick);
    }

    /**
     * Advances the weapon FSM, burst cycling, and barrel thermal state (honoring cooling &amp; suppressor modifiers).
     */
    public static FsmStepResult tick(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            long gameTick
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(opticState, "opticState");
        Objects.requireNonNull(attachments, "attachments");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;

        MigCanonicalCatalog.AttachmentModifiers attMods = MigCanonicalCatalog.aggregateModifiers(attachments);
        MigCanonicalCatalog.ServicePartEffects spEffects = MigCanonicalCatalog.aggregateServiceParts(serviceParts);

        boolean wornOutLocked = isWornOutLocked(state, serviceParts);
        boolean liveChambered = !weapon.openBolt() && state.hasChamberedRound() && !fault.isFaulted() && !wornOutLocked;
        BarrelThermalModel.ThermalTickResult thermal = BarrelThermalModel.tick(weapon, state, liveChambered, attMods.heatModBp());

        WeaponStateData curState = new WeaponStateData(
                state.fsmState(),
                state.fireMode(),
                state.chamberedAmmoId(),
                thermal.nextTemp01K(),
                state.barrelWearBp(),
                state.foulingBp(),
                state.boltLocked(),
                state.stateTimerTicks(),
                thermal.nextCookOffTicks(),
                FaultType.NONE,
                state.burstRemaining(),
                state.cycleDebtMticks()
        );

        boolean shotFired = false;
        boolean cookOffFired = false;
        ResourceLocation firedAmmoId = null;

        if (!wornOutLocked && thermal.cookOffDischarged() && curState.hasChamberedRound()) {
            ResourceLocation ammoId = curState.chamberedAmmoId();
            AmmoSpec ammo = ammoId != null ? MigCanonicalCatalog.findAmmo(ammoId).orElse(null) : null;
            int heatedTemp = ammo != null
                    ? BarrelThermalModel.applyShotHeat(curState.barrelTemp01K(), weapon, ammo)
                    : curState.barrelTemp01K();
            WearUpdate wu = applyShotWear(curState.barrelWearBp(), serviceParts, ammo, spEffects);
            int nextFouling = incrementFoulingBp(curState.foulingBp(), ammo);
            curState = new WeaponStateData(
                    WeaponFsmState.FIRING,
                    curState.fireMode(),
                    null,
                    heatedTemp,
                    wu.barrelWearBp(),
                    nextFouling,
                    false,
                    1,
                    0,
                    FaultType.NONE,
                    0,
                    0
            );
            shotFired = true;
            cookOffFired = true;
            firedAmmoId = ammoId;
            return buildResult(weapon, curState, fault, mag, opticState, attachments, wu.serviceParts(),
                    true, shotFired, cookOffFired, firedAmmoId, null, false, false, false, false, null);
        }

        MagazineStateData curMag = mag;
        if (curState.stateTimerTicks() > 0) {
            int nextTimer = curState.stateTimerTicks() - 1;
            if (nextTimer > 0) {
                curState = withTimer(curState, curState.fsmState(), nextTimer);
            } else {
                switch (curState.fsmState()) {
                    case FIRING -> {
                        int activeRpm = activeRpmFor(weapon, curState);
                        int periodMticks = Math.max(1, 1_200_000 / Math.max(1, activeRpm));
                        int effMticks = Math.max(1, periodMticks + curState.cycleDebtMticks());
                        int waitTicks = Math.max(1, (effMticks + 500) / 1_000);
                        int nextDebt = effMticks - waitTicks * 1_000;
                        if (waitTicks <= 1) {
                            if (weapon.openBolt()) {
                                WeaponFsmState nextState = (!curMag.isEmpty() && curState.fireMode() != FireMode.SAFE)
                                        ? WeaponFsmState.READY
                                        : (curMag.isEmpty() ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE);
                                int nextBurst = nextState == WeaponFsmState.READY ? curState.burstRemaining() : 0;
                                curState = new WeaponStateData(
                                        nextState, curState.fireMode(), null,
                                        curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                        nextState == WeaponFsmState.BOLT_LOCKED_EMPTY, 0, 0, FaultType.NONE,
                                        nextBurst, nextState == WeaponFsmState.READY ? nextDebt : 0
                                );
                            } else if (!curMag.isEmpty()) {
                                MagazineOps.PopResult pop = MagazineOps.popTopRound(curMag);
                                curMag = pop.updated();
                                WeaponFsmState nextState = curState.fireMode() == FireMode.SAFE
                                        ? WeaponFsmState.IDLE
                                        : WeaponFsmState.READY;
                                int nextBurst = nextState == WeaponFsmState.READY ? curState.burstRemaining() : 0;
                                curState = new WeaponStateData(
                                        nextState, curState.fireMode(), pop.poppedAmmoId(),
                                        curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                        false, 0, 0, FaultType.NONE,
                                        nextBurst, nextState == WeaponFsmState.READY ? nextDebt : 0
                                );
                            } else {
                                boolean lockOpen = hasLastRoundBoltHoldOpen(weapon);
                                WeaponFsmState nextState = lockOpen ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE;
                                curState = new WeaponStateData(
                                        nextState, curState.fireMode(), null,
                                        curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                        lockOpen, 0, 0, FaultType.NONE, 0, 0
                                );
                            }
                        } else {
                            curState = new WeaponStateData(
                                    WeaponFsmState.CYCLING, curState.fireMode(), curState.chamberedAmmoId(),
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    curState.boltLocked(), waitTicks - 1, curState.cookOffTicks(), FaultType.NONE,
                                    curState.burstRemaining(), nextDebt
                            );
                        }
                    }
                    case CYCLING -> {
                        if (weapon.openBolt()) {
                            WeaponFsmState nextState = (!curMag.isEmpty() && curState.fireMode() != FireMode.SAFE)
                                    ? WeaponFsmState.READY
                                    : (curMag.isEmpty() ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE);
                            int nextBurst = nextState == WeaponFsmState.READY ? curState.burstRemaining() : 0;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), null,
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    nextState == WeaponFsmState.BOLT_LOCKED_EMPTY, 0, 0, FaultType.NONE,
                                    nextBurst, nextState == WeaponFsmState.READY ? curState.cycleDebtMticks() : 0
                            );
                        } else if (!curMag.isEmpty()) {
                            MagazineOps.PopResult pop = MagazineOps.popTopRound(curMag);
                            curMag = pop.updated();
                            WeaponFsmState nextState = curState.fireMode() == FireMode.SAFE
                                    ? WeaponFsmState.IDLE
                                    : WeaponFsmState.READY;
                            int nextBurst = nextState == WeaponFsmState.READY ? curState.burstRemaining() : 0;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), pop.poppedAmmoId(),
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    false, 0, 0, FaultType.NONE,
                                    nextBurst, nextState == WeaponFsmState.READY ? curState.cycleDebtMticks() : 0
                            );
                        } else {
                            boolean lockOpen = hasLastRoundBoltHoldOpen(weapon);
                            WeaponFsmState nextState = lockOpen ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), null,
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    lockOpen, 0, 0, FaultType.NONE, 0, 0
                            );
                        }
                    }
                    case RELOADING_TAC -> {
                        WeaponFsmState nextState = (curState.hasChamberedRound() || (weapon.openBolt() && !curMag.isEmpty()))
                                && curState.fireMode() != FireMode.SAFE
                                ? WeaponFsmState.READY
                                : WeaponFsmState.IDLE;
                        curState = withTimer(curState, nextState, 0);
                    }
                    case RELOADING_DRY -> curState = new WeaponStateData(
                            WeaponFsmState.CHAMBERING, curState.fireMode(), curState.chamberedAmmoId(),
                            curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                            false, weapon.handling().chamberTicks(), 0, FaultType.NONE, 0
                    );
                    case CHAMBERING -> {
                        if (weapon.openBolt()) {
                            WeaponFsmState nextState = (!curMag.isEmpty() && curState.fireMode() != FireMode.SAFE)
                                    ? WeaponFsmState.READY
                                    : WeaponFsmState.IDLE;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), null,
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    false, 0, 0, FaultType.NONE, 0
                            );
                        } else if (curState.hasChamberedRound()) {
                            WeaponFsmState nextState = curState.fireMode() == FireMode.SAFE
                                    ? WeaponFsmState.IDLE
                                    : WeaponFsmState.READY;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), curState.chamberedAmmoId(),
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    false, 0, curState.cookOffTicks(), FaultType.NONE, 0
                            );
                        } else if (!curMag.isEmpty()) {
                            MagazineOps.PopResult pop = MagazineOps.popTopRound(curMag);
                            curMag = pop.updated();
                            WeaponFsmState nextState = curState.fireMode() == FireMode.SAFE
                                    ? WeaponFsmState.IDLE
                                    : WeaponFsmState.READY;
                            curState = new WeaponStateData(
                                    nextState, curState.fireMode(), pop.poppedAmmoId(),
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    false, 0, 0, FaultType.NONE, 0
                            );
                        } else {
                            curState = new WeaponStateData(
                                    WeaponFsmState.IDLE, curState.fireMode(), null,
                                    curState.barrelTemp01K(), curState.barrelWearBp(), curState.foulingBp(),
                                    false, 0, 0, FaultType.NONE, 0
                            );
                        }
                    }
                    default -> curState = withTimer(curState, curState.fsmState(), 0);
                }
            }
        }

        return buildResult(weapon, curState, fault, curMag, opticState, attachments, serviceParts,
                true, false, false, null, null, false, false, false, false, null);
    }

    /**
     * Processes {@link C2SFirePacket} (LMB).
     */
    public static FsmStepResult handleFire(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SFirePacket pkt,
            long gameTick,
            int faultRoll10k
    ) {
        return handleFire(weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, pkt, gameTick, faultRoll10k);
    }

    /**
     * Processes {@link C2SFirePacket} (LMB) with replaceable service-part reliability &amp; wear tracking.
     */
    public static FsmStepResult handleFire(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SFirePacket pkt,
            long gameTick,
            int faultRoll10k
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;
        MigCanonicalCatalog.ServicePartEffects spEffects = MigCanonicalCatalog.aggregateServiceParts(serviceParts);

        if (fault.faultType() == FaultType.CHAMBER_RUPTURE || isWornOutLocked(state, serviceParts)) {
            return buildResult(weapon, withBurst(state, 0), fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, true, false, null);
        }

        boolean squibActive = fault.faultType() == FaultType.SQUIB_LOAD;

        if ((!squibActive && (fault.isFaulted() || state.fsmState() == WeaponFsmState.FAULTED))
                || state.fsmState() == WeaponFsmState.CLEARING_STAGE_1
                || state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
            return buildResult(weapon, withBurst(state, 0), fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, true, false, null);
        }

        boolean readyToFire = state.fsmState() == WeaponFsmState.READY
                || (squibActive && state.fsmState() == WeaponFsmState.FAULTED);
        if (state.fireMode() == FireMode.SAFE || !readyToFire) {
            boolean busy = state.fsmState() == WeaponFsmState.FIRING
                    || state.fsmState() == WeaponFsmState.CYCLING
                    || state.fsmState() == WeaponFsmState.CHAMBERING
                    || state.fsmState() == WeaponFsmState.RELOADING_TAC
                    || state.fsmState() == WeaponFsmState.RELOADING_DRY;
            return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, !busy, false, null);
        }

        int nextBurstRemaining = 0;
        if (state.fireMode() == FireMode.BURST) {
            if (state.burstRemaining() > 0) {
                nextBurstRemaining = state.burstRemaining() - 1;
            } else if (weapon.handling().burstCount() > 1) {
                nextBurstRemaining = weapon.handling().burstCount() - 1;
            }
        }

        if (weapon.openBolt()) {
            if (mag.isEmpty()) {
                WeaponStateData emptyState = new WeaponStateData(
                        WeaponFsmState.BOLT_LOCKED_EMPTY, state.fireMode(), null,
                        state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                        true, 0, 0, FaultType.NONE, 0
                );
                return buildResult(weapon, emptyState, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, true, false, null);
            }
            MagazineOps.PopResult pop = MagazineOps.popTopRound(mag);
            MagazineStateData nextMag = pop.updated();
            ResourceLocation ammoId = pop.poppedAmmoId();
            AmmoSpec ammo = ammoId != null ? MigCanonicalCatalog.findAmmo(ammoId).orElse(null) : null;
            FaultType induced = squibActive
                    ? FaultType.NONE
                    : rollMalfunction(weapon, state, ammo, serviceParts, spEffects, faultRoll10k);
            if (induced == FaultType.MISFIRE) {
                WeaponStateData faultedState = new WeaponStateData(
                        WeaponFsmState.FAULTED, state.fireMode(), ammoId,
                        state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                        false, 0, 0, FaultType.NONE, 0
                );
                HiddenFaultData nextFault = new HiddenFaultData(FaultType.MISFIRE, 0, gameTick);
                return buildResult(weapon, faultedState, nextFault, nextMag, opticState, attachments, serviceParts,
                        true, false, false, null, null, false, false, true, false, null);
            }
            if (induced == FaultType.SQUIB_LOAD) {
                boolean magEmpty = nextMag.isEmpty();
                WeaponFsmState nextFsm = magEmpty
                        ? WeaponFsmState.BOLT_LOCKED_EMPTY
                        : (state.fireMode() != FireMode.SAFE ? WeaponFsmState.READY : WeaponFsmState.IDLE);
                WeaponStateData squibState = new WeaponStateData(
                        nextFsm, state.fireMode(), null,
                        state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                        magEmpty, 0, 0, FaultType.NONE, 0, 0
                );
                HiddenFaultData nextFault = new HiddenFaultData(FaultType.SQUIB_LOAD, 0, gameTick);
                return buildResult(weapon, squibState, nextFault, nextMag, opticState, attachments, serviceParts,
                        true, false, false, null, null, false, false, true, false, null);
            }
            if (induced != FaultType.NONE) {
                int heatedTemp = ammo != null ? BarrelThermalModel.applyShotHeat(state.barrelTemp01K(), weapon, ammo) : state.barrelTemp01K();
                WearUpdate wu = applyShotWear(state.barrelWearBp(), serviceParts, ammo, spEffects);
                // The round was already fired (shotFired/firedAmmoId); it must NOT stay chambered, otherwise
                // clearSimpleFault would hand a brand-new live round back to the player (duplication).
                WeaponStateData faultedState = new WeaponStateData(
                        WeaponFsmState.FAULTED, state.fireMode(), null,
                        heatedTemp, wu.barrelWearBp(), incrementFoulingBp(state.foulingBp(), ammo),
                        false, 0, 0, FaultType.NONE, 0
                );
                HiddenFaultData nextFault = new HiddenFaultData(induced, 0, gameTick);
                return buildResult(weapon, faultedState, nextFault, nextMag, opticState, attachments, wu.serviceParts(),
                        true, true, false, ammoId, null, false, false, false, false, null);
            }

            int heatedTemp = ammo != null ? BarrelThermalModel.applyShotHeat(state.barrelTemp01K(), weapon, ammo) : state.barrelTemp01K();
            WearUpdate wu = applyShotWear(state.barrelWearBp(), serviceParts, ammo, spEffects);
            int remainingBurst = nextMag.isEmpty() ? 0 : nextBurstRemaining;
            int keepDebt = (state.fireMode() == FireMode.AUTO || (state.fireMode() == FireMode.BURST && remainingBurst > 0))
                    ? state.cycleDebtMticks()
                    : 0;
            WeaponStateData firingState = new WeaponStateData(
                    WeaponFsmState.FIRING, state.fireMode(), null,
                    heatedTemp, wu.barrelWearBp(), incrementFoulingBp(state.foulingBp(), ammo),
                    false, 1, 0, FaultType.NONE, remainingBurst, keepDebt
            );
            HiddenFaultData outFault = squibActive ? fault : HiddenFaultData.NONE;
            return buildResult(weapon, firingState, outFault, nextMag, opticState, attachments, wu.serviceParts(),
                    true, true, false, ammoId, null, false, false, false, false, null);
        }

        // Closed-bolt weapon
        if (!state.hasChamberedRound()) {
            WeaponStateData idle = new WeaponStateData(
                    WeaponFsmState.IDLE, state.fireMode(), null,
                    state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                    false, 0, 0, FaultType.NONE, 0
            );
            return buildResult(weapon, idle, fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, true, false, null);
        }

        ResourceLocation ammoId = state.chamberedAmmoId();
        AmmoSpec ammo = ammoId != null ? MigCanonicalCatalog.findAmmo(ammoId).orElse(null) : null;
        FaultType induced = squibActive
                ? FaultType.NONE
                : rollMalfunction(weapon, state, ammo, serviceParts, spEffects, faultRoll10k);
        if (induced == FaultType.MISFIRE) {
            WeaponStateData faultedState = new WeaponStateData(
                    WeaponFsmState.FAULTED, state.fireMode(), ammoId,
                    state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                    false, 0, 0, FaultType.NONE, 0
            );
            HiddenFaultData nextFault = new HiddenFaultData(FaultType.MISFIRE, 0, gameTick);
            return buildResult(weapon, faultedState, nextFault, mag, opticState, attachments, serviceParts,
                    true, false, false, null, null, false, false, true, false, null);
        }
        if (induced == FaultType.SQUIB_LOAD) {
            MagazineStateData nextMag = mag;
            ResourceLocation nextChamber = null;
            WeaponFsmState nextFsm = WeaponFsmState.IDLE;
            if (!nextMag.isEmpty()) {
                MagazineOps.PopResult pop = MagazineOps.popTopRound(nextMag);
                nextMag = pop.updated();
                nextChamber = pop.poppedAmmoId();
                if (state.fireMode() != FireMode.SAFE) {
                    nextFsm = WeaponFsmState.READY;
                }
            }
            WeaponStateData squibState = new WeaponStateData(
                    nextFsm, state.fireMode(), nextChamber,
                    state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                    false, 0, 0, FaultType.NONE, 0, 0
            );
            HiddenFaultData nextFault = new HiddenFaultData(FaultType.SQUIB_LOAD, 0, gameTick);
            return buildResult(weapon, squibState, nextFault, nextMag, opticState, attachments, serviceParts,
                    true, false, false, null, null, false, false, true, false, null);
        }

        int heatedTemp = ammo != null ? BarrelThermalModel.applyShotHeat(state.barrelTemp01K(), weapon, ammo) : state.barrelTemp01K();
        WearUpdate wu = applyShotWear(state.barrelWearBp(), serviceParts, ammo, spEffects);
        int nextFouling = incrementFoulingBp(state.foulingBp(), ammo);

        if (induced != FaultType.NONE) {
            MagazineStateData nextMag = mag;
            ResourceLocation jammedRound = null;
            if (induced == FaultType.DOUBLE_FEED && !mag.isEmpty()) {
                MagazineOps.PopResult pop = MagazineOps.popTopRound(mag);
                nextMag = pop.updated();
                jammedRound = pop.poppedAmmoId();
            }
            WeaponStateData faultedState = new WeaponStateData(
                    WeaponFsmState.FAULTED, state.fireMode(), jammedRound,
                    heatedTemp, wu.barrelWearBp(), nextFouling,
                    false, 0, 0, FaultType.NONE, 0
            );
            HiddenFaultData nextFault = new HiddenFaultData(induced, 0, gameTick);
            return buildResult(weapon, faultedState, nextFault, nextMag, opticState, attachments, wu.serviceParts(),
                    true, true, false, ammoId, null, false, false, false, false, null);
        }

        int remainingBurst = mag.isEmpty() ? 0 : nextBurstRemaining;
        if (state.fireMode() == FireMode.BURST
                && remainingBurst > 0
                && weapon.handling().effectiveBurstRpm(weapon.rpm()) > 1_200
                && !mag.isEmpty()) {
            // Hyper-burst (>1200 RPM, e.g. AN-94 1800 RPM): chamber follow-up immediately for same-tick discharge.
            MagazineOps.PopResult pop = MagazineOps.popTopRound(mag);
            WeaponStateData hyperReady = new WeaponStateData(
                    WeaponFsmState.READY, state.fireMode(), pop.poppedAmmoId(),
                    heatedTemp, wu.barrelWearBp(), nextFouling,
                    false, 0, 0, FaultType.NONE, remainingBurst, 0
            );
            HiddenFaultData outFault = squibActive ? fault : HiddenFaultData.NONE;
            return buildResult(weapon, hyperReady, outFault, pop.updated(), opticState, attachments, wu.serviceParts(),
                    true, true, false, ammoId, null, false, false, false, false, null);
        }

        int keepDebt = (state.fireMode() == FireMode.AUTO || (state.fireMode() == FireMode.BURST && remainingBurst > 0))
                ? state.cycleDebtMticks()
                : 0;
        WeaponStateData firingState = new WeaponStateData(
                WeaponFsmState.FIRING, state.fireMode(), null,
                heatedTemp, wu.barrelWearBp(), nextFouling,
                false, 1, 0, FaultType.NONE, remainingBurst, keepDebt
        );
        HiddenFaultData outFault = squibActive ? fault : HiddenFaultData.NONE;
        return buildResult(weapon, firingState, outFault, mag, opticState, attachments, wu.serviceParts(),
                true, true, false, ammoId, null, false, false, false, false, null);
    }

    /**
     * Processes {@link C2SFireModePacket} (V): Cycles Safe / supported FireModes.
     */
    public static FsmStepResult handleFireMode(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SFireModePacket pkt
    ) {
        return handleFireMode(weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, pkt);
    }

    public static FsmStepResult handleFireMode(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SFireModePacket pkt
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;

        List<FireMode> cycle = new ArrayList<>(weapon.fireModes().size() + 1);
        cycle.addAll(weapon.fireModes());
        if (!cycle.contains(FireMode.SAFE)) {
            cycle.add(FireMode.SAFE);
        }
        int idx = cycle.indexOf(state.fireMode());
        FireMode nextMode = cycle.get((idx + 1) % cycle.size());

        WeaponFsmState nextFsm = state.fsmState();
        if (nextMode == FireMode.SAFE && nextFsm == WeaponFsmState.READY) {
            nextFsm = WeaponFsmState.IDLE;
        } else if (nextMode != FireMode.SAFE && nextFsm == WeaponFsmState.IDLE) {
            boolean ready = (!weapon.openBolt() && state.hasChamberedRound()) || (weapon.openBolt() && !mag.isEmpty());
            if (ready && (!fault.isFaulted() || fault.faultType() == FaultType.SQUIB_LOAD)) {
                nextFsm = WeaponFsmState.READY;
            }
        }

        WeaponStateData nextState = new WeaponStateData(
                nextFsm, nextMode, state.chamberedAmmoId(),
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                state.boltLocked(), state.stateTimerTicks(), state.cookOffTicks(), FaultType.NONE, 0, 0
        );
        return buildResult(weapon, nextState, fault, mag, opticState, attachments, serviceParts,
                true, false, false, null, null, false, false, true, false, null);
    }

    /**
     * Processes {@link C2SReloadPacket} (R / 220ms double-tap R / Alt+R).
     */
    public static FsmStepResult handleReload(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            @Nullable MagazineStateData replacementMag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SReloadPacket pkt,
            long gameTick
    ) {
        return handleReload(weapon, state, fault, mag, replacementMag, opticState, attachments, ServicePartsData.EMPTY, pkt, gameTick);
    }

    public static FsmStepResult handleReload(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            @Nullable MagazineStateData replacementMag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SReloadPacket pkt,
            long gameTick
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;
        boolean usesDetachableMag = weapon.slots().contains(AttachmentSlot.MAGAZINE);
        boolean hasMountedMag = !usesDetachableMag || attachments.get(AttachmentSlot.MAGAZINE) != null;

        if (fault.faultType() == FaultType.CHAMBER_RUPTURE) {
            return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, true, false, null);
        }

        if (replacementMag != null && !MagazineOps.isCompatible(replacementMag, weapon)) {
            return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                    false, false, false, null, null, false, false, true, false, null);
        }

        switch (pkt.op()) {
            case BOLT_LOCK -> {
                if (fault.faultType() == FaultType.SQUIB_LOAD) {
                    return clearSimpleFault(weapon, state, mag, opticState, attachments, serviceParts);
                }
                if (state.fsmState() == WeaponFsmState.FAULTED) {
                    if (fault.faultType() == FaultType.DOUBLE_FEED) {
                        // Step 1 of 4-step DOUBLE_FEED clearance: Alt+R locks bolt -> CLEARING_STAGE_1
                        WeaponStateData stage1 = new WeaponStateData(
                                WeaponFsmState.CLEARING_STAGE_1, state.fireMode(), state.chamberedAmmoId(),
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                true, 0, 0, FaultType.NONE, 0, 0
                        );
                        HiddenFaultData nextFault = new HiddenFaultData(
                                FaultType.DOUBLE_FEED,
                                fault.clearanceMask() | CLEAR_BIT_BOLT_LOCK,
                                fault.originTick()
                        );
                        return buildResult(weapon, stage1, nextFault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, false, false, true, null);
                    }
                    if (fault.faultType() == FaultType.FAILURE_TO_FEED
                            || fault.faultType() == FaultType.STOVEPIPE
                            || fault.faultType() == FaultType.FTE) {
                        // Level 2 fault clear via Alt+R
                        return clearSimpleFault(weapon, state, mag, opticState, attachments, serviceParts);
                    }
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.IDLE
                        || state.fsmState() == WeaponFsmState.READY
                        || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY) {
                    if (!state.boltLocked()) {
                        WeaponStateData locked = new WeaponStateData(
                                WeaponFsmState.BOLT_LOCKED_EMPTY, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                true, 0, 0, FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, locked, fault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, state.chamberedAmmoId(), false, false, false, true, null);
                    } else if (!mag.isEmpty()) {
                        WeaponStateData chambering = new WeaponStateData(
                                WeaponFsmState.CHAMBERING, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                false, weapon.handling().chamberTicks(), 0, FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, chambering, fault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, false, false, true, null);
                    } else {
                        WeaponStateData idle = new WeaponStateData(
                                WeaponFsmState.IDLE, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                false, 0, 0, FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, idle, fault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, false, false, true, null);
                    }
                }
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
            case TAC_RELOAD, SPEED_RELOAD -> {
                if (state.fsmState() == WeaponFsmState.FAULTED) {
                    if (fault.faultType() == FaultType.MISFIRE) {
                        // Level 1 tap-rack (R) clears MISFIRE
                        return clearSimpleFault(weapon, state, mag, opticState, attachments, serviceParts);
                    }
                    // CRITICAL RULE: Single R MUST FAIL on DOUBLE_FEED (and Level 2 without clear op)
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
                    if ((fault.clearanceMask() & CLEAR_BIT_MAG_STRIPPED) != 0
                            && (fault.clearanceMask() & CLEAR_BIT_RACKED) == 0) {
                        WeaponStateData clearedChamber = new WeaponStateData(
                                WeaponFsmState.CLEARING_STAGE_2, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                true, 0, 0, FaultType.NONE, 0, 0
                        );
                        HiddenFaultData nextFault = new HiddenFaultData(
                                fault.faultType(),
                                fault.clearanceMask() | CLEAR_BIT_RACKED,
                                fault.originTick()
                        );
                        return buildResult(weapon, clearedChamber, nextFault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, false, false, true, null);
                    }
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_1) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.READY
                        || state.fsmState() == WeaponFsmState.IDLE
                        || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY) {
                    if (replacementMag == null) {
                        // Never perform a fake reload with no spare magazine or no loose ammo to load.
                        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                false, false, false, null, null, false, false, true, false, null);
                    }
                    MagazineStateData targetMag = replacementMag != null ? replacementMag : mag;
                    boolean tactical = !weapon.openBolt() && state.hasChamberedRound();
                    WeaponFsmState reloadState = tactical ? WeaponFsmState.RELOADING_TAC : WeaponFsmState.RELOADING_DRY;
                    int reloadTicks = tactical
                            ? weapon.handling().tacReloadTicks()
                            : weapon.handling().dryReloadTicks();
                    if (pkt.op() == C2SReloadPacket.ReloadOp.SPEED_RELOAD) {
                        reloadTicks = Math.max(1, (reloadTicks * 65 + 50) / 100);
                    }
                    boolean detachableMagInserted = replacementMag != null && usesDetachableMag;
                    boolean detachableMagStripped = detachableMagInserted && hasMountedMag;
                    WeaponStateData reloading = new WeaponStateData(
                            reloadState, state.fireMode(), state.chamberedAmmoId(),
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            false, reloadTicks, state.cookOffTicks(), FaultType.NONE, 0, 0
                    );
                    return buildResult(weapon, reloading, fault, targetMag, opticState, attachments, serviceParts,
                            true, false, false, null, null, detachableMagStripped, detachableMagInserted, false, true, null);
                }
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
        }
        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                false, false, false, null, null, false, false, false, false, null);
    }

    /**
     * Processes {@link C2SMagOpPacket} (G / 320ms hold G / Alt+G).
     */
    public static FsmStepResult handleMagOp(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            @Nullable MagazineStateData magToInsert,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SMagOpPacket pkt
    ) {
        return handleMagOp(weapon, state, fault, mag, magToInsert, opticState, attachments, ServicePartsData.EMPTY, pkt);
    }

    public static FsmStepResult handleMagOp(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            @Nullable MagazineStateData magToInsert,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SMagOpPacket pkt
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;
        boolean usesDetachableMag = weapon.slots().contains(AttachmentSlot.MAGAZINE);
        boolean hasMountedMag = !usesDetachableMag || attachments.get(AttachmentSlot.MAGAZINE) != null;

        switch (pkt.op()) {
            case MAG_CHECK -> {
                MagazineOps.MagCheckResult check = MagazineOps.checkMagazine(mag);
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        true, false, false, null, null, false, false, false, false, check);
            }
            case STRIP_OR_INSERT -> {
                if (!usesDetachableMag) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, false, false, null);
                }
                if (fault.faultType() == FaultType.CHAMBER_RUPTURE || state.fsmState() == WeaponFsmState.FAULTED) {
                    // CRITICAL RULE: Plain G MUST FAIL when FAULTED (especially DOUBLE_FEED / CHAMBER_RUPTURE)
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_1) {
                    if (!hasMountedMag) {
                        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                false, false, false, null, null, false, false, true, false, null);
                    }
                    // Step 2 of DOUBLE_FEED clearance: G strips magazine -> CLEARING_STAGE_2
                    MagazineStateData emptyMag = MagazineOps.createEmptyForWeapon(weapon);
                    AttachmentsData strippedAtt = attachments.withSlot(AttachmentSlot.MAGAZINE, null);
                    WeaponStateData stage2 = new WeaponStateData(
                            WeaponFsmState.CLEARING_STAGE_2, state.fireMode(), state.chamberedAmmoId(),
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            true, 0, 0, FaultType.NONE, 0, 0
                    );
                    HiddenFaultData nextFault = new HiddenFaultData(
                            fault.faultType(),
                            fault.clearanceMask() | CLEAR_BIT_MAG_STRIPPED,
                            fault.originTick()
                    );
                    return buildResult(weapon, stage2, nextFault, emptyMag, opticState, strippedAtt, serviceParts,
                            true, false, false, null, null, true, false, false, true, null);
                }

                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
                    // Step 4 of DOUBLE_FEED clearance: G inserts a real mag ONLY after RACK_OR_CLEAR
                    if ((fault.clearanceMask() & CLEAR_BIT_RACKED) == 0 || magToInsert == null || hasMountedMag) {
                        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                false, false, false, null, null, false, false, true, false, null);
                    }
                    if (!MagazineOps.isCompatible(magToInsert, weapon)) {
                        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                false, false, false, null, null, false, false, true, false, null);
                    }
                    return finishDoubleFeedClearance(weapon, state, magToInsert, opticState, attachments, serviceParts);
                }

                if (state.fsmState() == WeaponFsmState.IDLE
                        || state.fsmState() == WeaponFsmState.READY
                        || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY) {
                    if (magToInsert != null) {
                        if (hasMountedMag || !MagazineOps.isCompatible(magToInsert, weapon)) {
                            // Never overwrite/destroy an already-mounted drum, belt box, or empty magazine.
                            return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                    false, false, false, null, null, false, false, true, false, null);
                        }
                        WeaponFsmState nextFsm = state.fsmState();
                        boolean nextBoltLocked = state.boltLocked();
                        if (weapon.openBolt() && !magToInsert.isEmpty() && state.fireMode() != FireMode.SAFE) {
                            nextFsm = WeaponFsmState.READY;
                            nextBoltLocked = false;
                        }
                        WeaponStateData updated = new WeaponStateData(
                                nextFsm, state.fireMode(), state.chamberedAmmoId(),
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                nextBoltLocked, 0, state.cookOffTicks(), FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, updated, fault, magToInsert, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, true, false, true, null);
                    } else {
                        if (!hasMountedMag) {
                            // Never conjure a phantom magazine when none is mounted.
                            return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                    false, false, false, null, null, false, false, true, false, null);
                        }
                        MagazineStateData emptyMag = MagazineOps.createEmptyForWeapon(weapon);
                        AttachmentsData strippedAtt = attachments.withSlot(AttachmentSlot.MAGAZINE, null);
                        WeaponFsmState nextFsm = (weapon.openBolt() && state.fsmState() == WeaponFsmState.READY)
                                ? WeaponFsmState.IDLE
                                : state.fsmState();
                        WeaponStateData updated = new WeaponStateData(
                                nextFsm, state.fireMode(), state.chamberedAmmoId(),
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                state.boltLocked(), 0, state.cookOffTicks(), FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, updated, fault, emptyMag, opticState, strippedAtt, serviceParts,
                                true, false, false, null, null, true, false, false, true, null);
                    }
                }
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
            case EJECT_MAG -> {
                if (!usesDetachableMag) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, false, false, null);
                }
                if (fault.faultType() == FaultType.CHAMBER_RUPTURE || state.fsmState() == WeaponFsmState.FAULTED) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }
                if (!hasMountedMag) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }
                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_1) {
                    MagazineStateData emptyMag = MagazineOps.createEmptyForWeapon(weapon);
                    AttachmentsData strippedAtt = attachments.withSlot(AttachmentSlot.MAGAZINE, null);
                    WeaponStateData stage2 = new WeaponStateData(
                            WeaponFsmState.CLEARING_STAGE_2, state.fireMode(), state.chamberedAmmoId(),
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            true, 0, 0, FaultType.NONE, 0, 0
                    );
                    HiddenFaultData nextFault = new HiddenFaultData(
                            fault.faultType(),
                            fault.clearanceMask() | CLEAR_BIT_MAG_STRIPPED,
                            fault.originTick()
                    );
                    return buildResult(weapon, stage2, nextFault, emptyMag, opticState, strippedAtt, serviceParts,
                            true, false, false, null, null, true, false, false, true, null);
                }
                if (state.fsmState() == WeaponFsmState.IDLE
                        || state.fsmState() == WeaponFsmState.READY
                        || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY) {
                    MagazineStateData emptyMag = MagazineOps.createEmptyForWeapon(weapon);
                    AttachmentsData strippedAtt = attachments.withSlot(AttachmentSlot.MAGAZINE, null);
                    WeaponFsmState nextFsm = (weapon.openBolt() && state.fsmState() == WeaponFsmState.READY)
                            ? WeaponFsmState.IDLE
                            : state.fsmState();
                    WeaponStateData updated = new WeaponStateData(
                            nextFsm, state.fireMode(), state.chamberedAmmoId(),
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            state.boltLocked(), 0, state.cookOffTicks(), FaultType.NONE, 0, 0
                    );
                    return buildResult(weapon, updated, fault, emptyMag, opticState, strippedAtt, serviceParts,
                            true, false, false, null, null, true, false, false, true, null);
                }
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
        }
        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                false, false, false, null, null, false, false, false, false, null);
    }

    /**
     * Processes {@link C2SClearStepPacket} (H inspect / R rack-clear / U unload chamber).
     */
    public static FsmStepResult handleClearStep(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SClearStepPacket pkt
    ) {
        return handleClearStep(weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, pkt);
    }

    public static FsmStepResult handleClearStep(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SClearStepPacket pkt
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;

        switch (pkt.op()) {
            case INSPECT_BEGIN -> {
                if (state.fsmState() == WeaponFsmState.IDLE
                        || state.fsmState() == WeaponFsmState.READY
                        || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY
                        || state.fsmState() == WeaponFsmState.FAULTED) {
                    WeaponStateData inspecting = withTimer(state, WeaponFsmState.INSPECTING, 0);
                    return buildResult(weapon, inspecting, fault, mag, opticState, attachments, serviceParts,
                            true, false, false, null, null, false, false, false, false, null);
                }
                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
            case INSPECT_END -> {
                if (state.fsmState() != WeaponFsmState.INSPECTING) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, false, false, null);
                }
                WeaponFsmState returnState;
                if (fault.isFaulted() && fault.faultType() != FaultType.SQUIB_LOAD) {
                    returnState = WeaponFsmState.FAULTED;
                } else if (state.boltLocked()) {
                    returnState = WeaponFsmState.BOLT_LOCKED_EMPTY;
                } else if (state.fireMode() != FireMode.SAFE
                        && ((!weapon.openBolt() && state.hasChamberedRound()) || (weapon.openBolt() && !mag.isEmpty()))) {
                    returnState = WeaponFsmState.READY;
                } else {
                    returnState = WeaponFsmState.IDLE;
                }
                WeaponStateData restored = withTimer(state, returnState, 0);
                return buildResult(weapon, restored, fault, mag, opticState, attachments, serviceParts,
                        true, false, false, null, null, false, false, false, false, null);
            }
            case RACK_OR_CLEAR -> {
                if (fault.faultType() == FaultType.CHAMBER_RUPTURE) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }
                if (fault.faultType() == FaultType.SQUIB_LOAD) {
                    return clearSimpleFault(weapon, state, mag, opticState, attachments, serviceParts);
                }
                if (state.fsmState() == WeaponFsmState.FAULTED) {
                    if (fault.faultType() == FaultType.DOUBLE_FEED) {
                        // CRITICAL RULE: Single RACK_OR_CLEAR MUST FAIL on DOUBLE_FEED
                        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                                false, false, false, null, null, false, false, true, false, null);
                    }
                    // Level 1 (MISFIRE) or Level 2 (FAILURE_TO_FEED / STOVEPIPE / FTE) clears via RACK_OR_CLEAR
                    return clearSimpleFault(weapon, state, mag, opticState, attachments, serviceParts);
                }

                if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
                    if ((fault.clearanceMask() & CLEAR_BIT_MAG_STRIPPED) != 0
                            && (fault.clearanceMask() & CLEAR_BIT_RACKED) == 0) {
                        // Step 3 of DOUBLE_FEED clearance: rack/clear jammed rounds (discard, never return to inventory)
                        WeaponStateData racked = new WeaponStateData(
                                WeaponFsmState.CLEARING_STAGE_2, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                true, 0, 0, FaultType.NONE, 0, 0
                        );
                        HiddenFaultData nextFault = new HiddenFaultData(
                                fault.faultType(),
                                fault.clearanceMask() | CLEAR_BIT_RACKED,
                                fault.originTick()
                        );
                        return buildResult(weapon, racked, nextFault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, null, false, false, false, true, null);
                    }
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }

                if (state.fsmState() == WeaponFsmState.IDLE || state.fsmState() == WeaponFsmState.BOLT_LOCKED_EMPTY) {
                    ResourceLocation ejected = state.chamberedAmmoId();
                    if (!mag.isEmpty()) {
                        WeaponStateData chambering = new WeaponStateData(
                                WeaponFsmState.CHAMBERING, state.fireMode(), null,
                                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                                false, weapon.handling().chamberTicks(), 0, FaultType.NONE, 0, 0
                        );
                        return buildResult(weapon, chambering, fault, mag, opticState, attachments, serviceParts,
                                true, false, false, null, ejected, false, false, false, true, null);
                    }
                    WeaponStateData idle = new WeaponStateData(
                            WeaponFsmState.IDLE, state.fireMode(), null,
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            false, 0, 0, FaultType.NONE, 0, 0
                    );
                    return buildResult(weapon, idle, fault, mag, opticState, attachments, serviceParts,
                            true, false, false, null, ejected, false, false, false, true, null);
                }

                if (state.fsmState() == WeaponFsmState.READY) {
                    ResourceLocation ejected = state.chamberedAmmoId();
                    WeaponFsmState nextFsm = !mag.isEmpty() ? WeaponFsmState.CHAMBERING : WeaponFsmState.IDLE;
                    int timer = !mag.isEmpty() ? weapon.handling().chamberTicks() : 0;
                    WeaponStateData next = new WeaponStateData(
                            nextFsm, state.fireMode(), null,
                            state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                            false, timer, 0, FaultType.NONE, 0, 0
                    );
                    return buildResult(weapon, next, fault, mag, opticState, attachments, serviceParts,
                            true, false, false, null, ejected, false, false, false, true, null);
                }

                return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                        false, false, false, null, null, false, false, false, false, null);
            }
            case UNLOAD_CHAMBER -> {
                if (fault.isFaulted() || state.fsmState() == WeaponFsmState.FAULTED
                        || state.fsmState() == WeaponFsmState.CLEARING_STAGE_1
                        || state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, true, false, null);
                }
                if (!state.hasChamberedRound()) {
                    return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                            false, false, false, null, null, false, false, false, false, null);
                }
                ResourceLocation ejected = state.chamberedAmmoId();
                WeaponFsmState nextFsm = state.boltLocked() ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE;
                WeaponStateData unloaded = new WeaponStateData(
                        nextFsm, state.fireMode(), null,
                        state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                        state.boltLocked(), 0, 0, FaultType.NONE, 0, 0
                );
                return buildResult(weapon, unloaded, fault, mag, opticState, attachments, serviceParts,
                        true, false, false, null, ejected, false, false, false, true, null);
            }
        }
        return buildResult(weapon, state, fault, mag, opticState, attachments, serviceParts,
                false, false, false, null, null, false, false, false, false, null);
    }

    /**
     * Processes {@link C2SOpticAdjustPacket} (Alt+Scroll, PageUp/PageDown, Y thermal/reticle, B attachment toggle).
     */
    public static FsmStepResult handleOpticAdjust(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            C2SOpticAdjustPacket pkt
    ) {
        return handleOpticAdjust(weapon, state, fault, mag, opticState, attachments, ServicePartsData.EMPTY, pkt);
    }

    public static FsmStepResult handleOpticAdjust(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            C2SOpticAdjustPacket pkt
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(fault, "fault");
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(opticState, "opticState");
        Objects.requireNonNull(attachments, "attachments");
        Objects.requireNonNull(pkt, "pkt");
        serviceParts = serviceParts != null ? serviceParts : ServicePartsData.EMPTY;

        ResourceLocation opticId = attachments.get(AttachmentSlot.OPTIC);
        OpticSpec optic = opticId != null ? MigCanonicalCatalog.findOptic(opticId).orElse(null) : null;

        OpticStateData nextOptic = opticState;
        AttachmentsData nextAttachments = attachments;
        boolean accepted = false;

        switch (pkt.op()) {
            case ZOOM_DELTA -> {
                if (optic != null && optic.magnificationStepsBp().size() > 1) {
                    int maxIdx = optic.magnificationStepsBp().size() - 1;
                    int nextIdx = MigFixedMath.clamp(opticState.zoomIndex() + Integer.signum(pkt.delta()), 0, maxIdx);
                    nextOptic = new OpticStateData(nextIdx, opticState.zeroDistanceM(), opticState.reticleBrightness(), opticState.thermalActive());
                    accepted = true;
                }
            }
            case ZERO_DELTA -> {
                int minM = optic != null ? optic.zeroMinM() : 50;
                int maxM = optic != null ? optic.zeroMaxM() : 300;
                int stepM = optic != null ? optic.zeroStepM() : 50;
                int nextZero = MigFixedMath.clamp(opticState.zeroDistanceM() + pkt.delta() * stepM, minM, maxM);
                nextOptic = new OpticStateData(opticState.zoomIndex(), nextZero, opticState.reticleBrightness(), opticState.thermalActive());
                accepted = true;
            }
            case THERMAL_OR_RETICLE -> {
                if (optic != null && optic.thermal()) {
                    nextOptic = new OpticStateData(opticState.zoomIndex(), opticState.zeroDistanceM(), opticState.reticleBrightness(), !opticState.thermalActive());
                } else {
                    int nextBrightness = (opticState.reticleBrightness() + 2) % 11;
                    nextOptic = new OpticStateData(opticState.zoomIndex(), opticState.zeroDistanceM(), nextBrightness, false);
                }
                accepted = true;
            }
            case ATTACHMENT_TOGGLE -> {
                nextAttachments = attachments.withTacticalDeviceActive(!attachments.tacticalDeviceActive());
                accepted = true;
            }
        }

        return buildResult(weapon, state, fault, mag, nextOptic, nextAttachments, serviceParts,
                accepted, false, false, null, null, false, false, false, false, null);
    }

    private static FsmStepResult clearSimpleFault(
            WeaponSpec weapon,
            WeaponStateData state,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts
    ) {
        // Dud/jammed/squib round is discarded on fault clearance, never returned as usable live ammo.
        MagazineStateData nextMag = mag;
        ResourceLocation nextChamber = null;
        WeaponFsmState nextFsm;
        boolean boltLocked = false;

        if (weapon.openBolt()) {
            if (!nextMag.isEmpty() && state.fireMode() != FireMode.SAFE) {
                nextFsm = WeaponFsmState.READY;
            } else if (nextMag.isEmpty()) {
                boltLocked = true;
                nextFsm = WeaponFsmState.BOLT_LOCKED_EMPTY;
            } else {
                nextFsm = WeaponFsmState.IDLE;
            }
        } else if (!nextMag.isEmpty()) {
            MagazineOps.PopResult pop = MagazineOps.popTopRound(nextMag);
            nextMag = pop.updated();
            nextChamber = pop.poppedAmmoId();
            nextFsm = state.fireMode() == FireMode.SAFE ? WeaponFsmState.IDLE : WeaponFsmState.READY;
        } else {
            boltLocked = hasLastRoundBoltHoldOpen(weapon);
            nextFsm = boltLocked ? WeaponFsmState.BOLT_LOCKED_EMPTY : WeaponFsmState.IDLE;
        }

        WeaponStateData cleared = new WeaponStateData(
                nextFsm, state.fireMode(), nextChamber,
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                boltLocked, 0, 0, FaultType.NONE, 0, 0
        );
        return buildResult(weapon, cleared, HiddenFaultData.NONE, nextMag, opticState, attachments, serviceParts,
                true, false, false, null, null, false, false, false, true, null);
    }

    private static FsmStepResult finishDoubleFeedClearance(
            WeaponSpec weapon,
            WeaponStateData state,
            MagazineStateData insertedMag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts
    ) {
        MagazineStateData nextMag = insertedMag;
        ResourceLocation nextChamber = null;
        WeaponFsmState nextFsm;
        boolean boltLocked = false;

        if (weapon.openBolt()) {
            if (!nextMag.isEmpty() && state.fireMode() != FireMode.SAFE) {
                nextFsm = WeaponFsmState.READY;
            } else if (nextMag.isEmpty()) {
                boltLocked = true;
                nextFsm = WeaponFsmState.BOLT_LOCKED_EMPTY;
            } else {
                nextFsm = WeaponFsmState.IDLE;
            }
        } else if (!nextMag.isEmpty()) {
            MagazineOps.PopResult pop = MagazineOps.popTopRound(nextMag);
            nextMag = pop.updated();
            nextChamber = pop.poppedAmmoId();
            nextFsm = state.fireMode() == FireMode.SAFE ? WeaponFsmState.IDLE : WeaponFsmState.READY;
        } else {
            nextFsm = WeaponFsmState.IDLE;
        }

        WeaponStateData ready = new WeaponStateData(
                nextFsm, state.fireMode(), nextChamber,
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                boltLocked, 0, 0, FaultType.NONE, 0, 0
        );
        return buildResult(weapon, ready, HiddenFaultData.NONE, nextMag, opticState, attachments, serviceParts,
                true, false, false, null, null, false, true, false, true, null);
    }

    private record WearUpdate(int barrelWearBp, ServicePartsData serviceParts) {}

    private static FaultType rollMalfunction(
            WeaponSpec weapon,
            WeaponStateData state,
            @Nullable AmmoSpec ammo,
            ServicePartsData serviceParts,
            MigCanonicalCatalog.ServicePartEffects spEffects,
            int roll10k
    ) {
        int clampedRoll = MigFixedMath.clamp(roll10k, 0, 9_999);
        int foulingScaled = (int) (((long) state.foulingBp() * weapon.handling().foulingSensitivityBp()) / MigConstants.BP_ONE);
        InstalledServicePart barrel = serviceParts.get(ServicePartSlot.BARREL);
        int effBarrelWearBp = barrel != null ? Math.max(barrel.wearBp(), state.barrelWearBp()) : state.barrelWearBp();
        int conditionScaleBp = MigConstants.BP_ONE + (foulingScaled / 2) + (effBarrelWearBp / 2);
        int ammoFoulingBp = ammo != null ? ammo.foulingBp() : MigConstants.BP_ONE;

        int cursor = 0;
        for (FaultType type : List.of(
                FaultType.MISFIRE,
                FaultType.STOVEPIPE,
                FaultType.FAILURE_TO_FEED,
                FaultType.FTE,
                FaultType.DOUBLE_FEED,
                FaultType.SQUIB_LOAD
        )) {
            int baseRate = weapon.baseFaultRatesPer10k().getOrDefault(type, 0);
            if (type == FaultType.SQUIB_LOAD && ammo != null && ammo.blackPowder()) {
                baseRate += 2;
            }
            if (baseRate <= 0) {
                continue;
            }
            int partModBp = switch (type) {
                case MISFIRE -> spEffects.misfireModBp();
                case STOVEPIPE -> spEffects.stovepipeModBp();
                case FTE -> spEffects.fteModBp();
                case FAILURE_TO_FEED -> spEffects.ftfModBp();
                case DOUBLE_FEED -> spEffects.doubleFeedModBp();
                case SQUIB_LOAD, CHAMBER_RUPTURE, NONE -> MigConstants.BP_ONE;
            };
            long scaled = (((long) baseRate * conditionScaleBp) / MigConstants.BP_ONE)
                    * ammoFoulingBp / MigConstants.BP_ONE
                    * partModBp / MigConstants.BP_ONE;
            if (type == FaultType.FTE) {
                int chamberHeatScaleBp = state.barrelTemp01K() >= 3_732
                        ? MigConstants.BP_ONE + Math.min(8_000, (state.barrelTemp01K() - 3_732) * 2)
                        : MigConstants.BP_ONE;
                scaled = (scaled * chamberHeatScaleBp) / MigConstants.BP_ONE;
            }
            cursor += (int) Math.max(0L, scaled);
            if (clampedRoll < cursor) {
                return type;
            }
        }
        return FaultType.NONE;
    }

    private static WearUpdate applyShotWear(
            int currentBarrelWearBp,
            ServicePartsData serviceParts,
            @Nullable AmmoSpec ammo,
            MigCanonicalCatalog.ServicePartEffects spEffects
    ) {
        int ammoWear = ammo != null ? ammo.wearBp() : MigConstants.BP_ONE;
        int pressureScaleBp = ammo != null
                ? (int) Math.max(6_000L, Math.min(20_000L, (ammo.chamberPressurePa() * MigConstants.BP_ONE) / 380_000_000L))
                : MigConstants.BP_ONE;
        int barrelDelta = scaledWearDelta(2, ammoWear, spEffects.barrelLifeBp());
        InstalledServicePart existingBarrel = serviceParts.get(ServicePartSlot.BARREL);
        int baseBarrelWear = existingBarrel != null
                ? Math.max(existingBarrel.wearBp(), currentBarrelWearBp)
                : currentBarrelWearBp;
        int nextBarrelWear = Math.min(MAX_WEAR_BP, baseBarrelWear + barrelDelta);

        ServicePartsData nextParts = serviceParts;
        if (existingBarrel != null) {
            nextParts = nextParts.withWear(ServicePartSlot.BARREL, nextBarrelWear);
        }
        InstalledServicePart bcg = nextParts.get(ServicePartSlot.BOLT_CARRIER);
        if (bcg != null) {
            nextParts = nextParts.withWear(ServicePartSlot.BOLT_CARRIER,
                    Math.min(MAX_WEAR_BP, bcg.wearBp() + scaledWearDelta(2, pressureScaleBp, spEffects.boltLifeBp())));
        }
        InstalledServicePart trg = nextParts.get(ServicePartSlot.TRIGGER_GROUP);
        if (trg != null) {
            nextParts = nextParts.withWear(ServicePartSlot.TRIGGER_GROUP,
                    Math.min(MAX_WEAR_BP, trg.wearBp() + scaledWearDelta(1, MigConstants.BP_ONE, spEffects.triggerLifeBp())));
        }
        InstalledServicePart spr = nextParts.get(ServicePartSlot.RECOIL_SPRING);
        if (spr != null) {
            nextParts = nextParts.withWear(ServicePartSlot.RECOIL_SPRING,
                    Math.min(MAX_WEAR_BP, spr.wearBp() + scaledWearDelta(2, pressureScaleBp, spEffects.springLifeBp())));
        }
        return new WearUpdate(nextBarrelWear, nextParts);
    }

    private static int scaledWearDelta(int baseBp, int stressBp, int lifeBp) {
        long safeLife = Math.max(2_500L, lifeBp);
        long delta = ((long) baseBp * stressBp) / safeLife;
        return (int) Math.max(1L, delta);
    }

    private static int incrementFoulingBp(int currentFoulingBp, @Nullable AmmoSpec ammo) {
        int ammoFouling = ammo != null ? ammo.foulingBp() : MigConstants.BP_ONE;
        int delta = Math.max(1, (5 * ammoFouling) / MigConstants.BP_ONE);
        return Math.min(MAX_FOULING_BP, currentFoulingBp + delta);
    }

    private static WeaponStateData withBurst(WeaponStateData state, int burstRemaining) {
        return new WeaponStateData(
                state.fsmState(), state.fireMode(), state.chamberedAmmoId(),
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                state.boltLocked(), state.stateTimerTicks(), state.cookOffTicks(),
                FaultType.NONE, burstRemaining, state.cycleDebtMticks()
        );
    }

    private static WeaponStateData withTimer(WeaponStateData state, WeaponFsmState nextFsm, int timer) {
        return new WeaponStateData(
                nextFsm, state.fireMode(), state.chamberedAmmoId(),
                state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                state.boltLocked(), timer, state.cookOffTicks(),
                FaultType.NONE, state.burstRemaining(), state.cycleDebtMticks()
        );
    }

    private static FsmStepResult buildResult(
            WeaponSpec weapon,
            WeaponStateData state,
            HiddenFaultData fault,
            MagazineStateData mag,
            OpticStateData opticState,
            AttachmentsData attachments,
            ServicePartsData serviceParts,
            boolean actionAccepted,
            boolean shotFired,
            boolean cookOffFired,
            @Nullable ResourceLocation firedAmmoId,
            @Nullable ResourceLocation ejectedAmmoId,
            boolean magazineStripped,
            boolean magazineInserted,
            boolean soundClick,
            boolean soundRack,
            @Nullable MagazineOps.MagCheckResult magCheck
    ) {
        int boltOffsetBp = computeBoltOffsetBp(weapon, state, fault);
        return new FsmStepResult(
                new WeaponStateData(
                        state.fsmState(), state.fireMode(), state.chamberedAmmoId(),
                        state.barrelTemp01K(), state.barrelWearBp(), state.foulingBp(),
                        state.boltLocked(), state.stateTimerTicks(), state.cookOffTicks(),
                        FaultType.NONE, state.burstRemaining(), state.cycleDebtMticks()
                ),
                fault,
                mag,
                opticState,
                attachments,
                serviceParts != null ? serviceParts : ServicePartsData.EMPTY,
                actionAccepted,
                shotFired,
                cookOffFired,
                firedAmmoId,
                ejectedAmmoId,
                magazineStripped,
                magazineInserted,
                soundClick,
                soundRack,
                magCheck,
                boltOffsetBp
        );
    }
}
