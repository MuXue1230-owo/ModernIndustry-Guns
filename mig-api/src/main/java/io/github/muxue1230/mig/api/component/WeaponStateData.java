package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Core weapon runtime state stored in {@code mig:weapon_state}.
 * Network synchronization always redacts {@code diagnosticFaultTag} to {@link FaultType#NONE}.
 */
public record WeaponStateData(
        WeaponFsmState fsmState,
        FireMode fireMode,
        @Nullable ResourceLocation chamberedAmmoId,
        int barrelTemp01K,
        int barrelWearBp,
        int foulingBp,
        boolean boltLocked,
        int stateTimerTicks,
        int cookOffTicks,
        FaultType diagnosticFaultTag,
        int burstRemaining,
        int cycleDebtMticks
) {
    public static final WeaponStateData DEFAULT = new WeaponStateData(
            WeaponFsmState.IDLE,
            FireMode.SEMI,
            null,
            MigConstants.AMBIENT_TEMP_01K,
            0,
            0,
            false,
            0,
            0,
            FaultType.NONE,
            0,
            0
    );

    /** Backwards-compatible 10-arg constructor defaulting {@code burstRemaining = 0, cycleDebtMticks = 0}. */
    public WeaponStateData(
            WeaponFsmState fsmState,
            FireMode fireMode,
            @Nullable ResourceLocation chamberedAmmoId,
            int barrelTemp01K,
            int barrelWearBp,
            int foulingBp,
            boolean boltLocked,
            int stateTimerTicks,
            int cookOffTicks,
            FaultType diagnosticFaultTag
    ) {
        this(fsmState, fireMode, chamberedAmmoId, barrelTemp01K, barrelWearBp, foulingBp,
                boltLocked, stateTimerTicks, cookOffTicks, diagnosticFaultTag, 0, 0);
    }

    /** Backwards-compatible 11-arg constructor defaulting {@code cycleDebtMticks = 0}. */
    public WeaponStateData(
            WeaponFsmState fsmState,
            FireMode fireMode,
            @Nullable ResourceLocation chamberedAmmoId,
            int barrelTemp01K,
            int barrelWearBp,
            int foulingBp,
            boolean boltLocked,
            int stateTimerTicks,
            int cookOffTicks,
            FaultType diagnosticFaultTag,
            int burstRemaining
    ) {
        this(fsmState, fireMode, chamberedAmmoId, barrelTemp01K, barrelWearBp, foulingBp,
                boltLocked, stateTimerTicks, cookOffTicks, diagnosticFaultTag, burstRemaining, 0);
    }

    public WeaponStateData {
        Objects.requireNonNull(fsmState, "fsmState");
        Objects.requireNonNull(fireMode, "fireMode");
        Objects.requireNonNull(diagnosticFaultTag, "diagnosticFaultTag");
        if (barrelTemp01K < 0) barrelTemp01K = 0;
        if (barrelWearBp < 0) barrelWearBp = 0;
        if (foulingBp < 0) foulingBp = 0;
        if (stateTimerTicks < 0) stateTimerTicks = 0;
        if (cookOffTicks < 0) cookOffTicks = 0;
        if (burstRemaining < 0) burstRemaining = 0;
        if (cycleDebtMticks < -5_000) cycleDebtMticks = -5_000;
        if (cycleDebtMticks > 5_000) cycleDebtMticks = 5_000;
    }

    public boolean hasChamberedRound() {
        return chamberedAmmoId != null;
    }

    /**
     * Returns a copy for server-side {@code ItemStack} persistence with any diagnostic fault tag
     * stripped to {@link FaultType#NONE}, while preserving server-authoritative {@code cookOffTicks},
     * {@code burstRemaining}, and {@code cycleDebtMticks}.
     */
    public WeaponStateData forServerStorage() {
        return new WeaponStateData(
                fsmState,
                fireMode,
                chamberedAmmoId,
                barrelTemp01K,
                barrelWearBp,
                foulingBp,
                boltLocked,
                stateTimerTicks,
                cookOffTicks,
                FaultType.NONE,
                burstRemaining,
                cycleDebtMticks
        );
    }

    /**
     * Returns a network-safe copy with all hidden fault tags, server cook-off timers, burst state,
     * and fractional-tick cycle accumulator redacted.
     */
    public WeaponStateData sanitizedForSync() {
        return new WeaponStateData(
                fsmState,
                fireMode,
                chamberedAmmoId,
                barrelTemp01K,
                barrelWearBp,
                foulingBp,
                boltLocked,
                stateTimerTicks,
                0,
                FaultType.NONE,
                0,
                0
        );
    }
}
