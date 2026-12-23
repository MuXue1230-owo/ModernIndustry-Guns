package io.github.muxue1230.mig.api.network;

import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * S2C_WEAPON_SYNC: Sanitized weapon visual/state synchronization packet.
 * Strictly redacts {@code hiddenFaultRedacted} to {@link FaultType#NONE} so fault identity is never sent to clients.
 */
public record S2CWeaponSyncPacket(
        int entityId,
        int handSlot,
        WeaponFsmState fsmState,
        FireMode fireMode,
        int boltOffsetBp,
        boolean chamberHasVisualRound,
        int barrelTemp01K,
        int magRoundCount,
        FaultType hiddenFaultRedacted
) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("s2c_weapon_sync");

    public S2CWeaponSyncPacket {
        Objects.requireNonNull(fsmState, "fsmState");
        Objects.requireNonNull(fireMode, "fireMode");
        // Hard security invariant: fault identity is NEVER sent to clients
        hiddenFaultRedacted = FaultType.NONE;
    }

    public static S2CWeaponSyncPacket fromServerState(
            int entityId,
            int handSlot,
            WeaponStateData state,
            int magRoundCount,
            int boltOffsetBp
    ) {
        WeaponStateData clean = state.sanitizedForSync();
        return new S2CWeaponSyncPacket(
                entityId,
                handSlot,
                clean.fsmState(),
                clean.fireMode(),
                boltOffsetBp,
                clean.hasChamberedRound(),
                clean.barrelTemp01K(),
                magRoundCount,
                FaultType.NONE
        );
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
