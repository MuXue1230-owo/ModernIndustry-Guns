package io.github.muxue1230.mig.api.component;

import io.github.muxue1230.mig.api.weapon.FaultType;

import java.util.Objects;

/**
 * Server-only hidden fault record stored in {@code mig:hidden_faults}.
 * Registered with {@code .persistent(...)} ONLY (never network-synchronized).
 */
public record HiddenFaultData(
        FaultType faultType,
        int clearanceMask,
        long originTick
) {
    public static final HiddenFaultData NONE = new HiddenFaultData(FaultType.NONE, 0, 0L);

    public HiddenFaultData {
        Objects.requireNonNull(faultType, "faultType");
    }

    public boolean isFaulted() {
        return faultType != FaultType.NONE;
    }
}
