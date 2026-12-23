package io.github.muxue1230.mig.neoforge.network;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.neoforge.client.MigClientState;
import io.github.muxue1230.mig.neoforge.server.MigServerWeaponHandler;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * Registers all 9 MIG C2S and S2C {@link net.minecraft.network.protocol.common.custom.CustomPacketPayload}s.
 */
public final class MigNetworkHandler {
    private MigNetworkHandler() {}

    public static void onRegisterPayloads(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(MigConstants.MOD_ID).versioned("1");

        registrar.playToServer(
                MigPayloads.FirePayload.TYPE,
                MigPayloads.FirePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleFire(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.FireModePayload.TYPE,
                MigPayloads.FireModePayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleFireMode(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.ReloadPayload.TYPE,
                MigPayloads.ReloadPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleReload(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.MagOpPayload.TYPE,
                MigPayloads.MagOpPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleMagOp(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.ClearStepPayload.TYPE,
                MigPayloads.ClearStepPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleClearStep(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.OpticAdjustPayload.TYPE,
                MigPayloads.OpticAdjustPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleOpticAdjust(sp, payload.packet());
                    }
                })
        );
        registrar.playToServer(
                MigPayloads.LeanPayload.TYPE,
                MigPayloads.LeanPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> {
                    if (ctx.player() instanceof ServerPlayer sp) {
                        MigServerWeaponHandler.handleLean(sp, payload.packet());
                    }
                })
        );

        registrar.playToClient(
                MigPayloads.WeaponSyncPayload.TYPE,
                MigPayloads.WeaponSyncPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientBridge.onWeaponSync(payload))
        );
        registrar.playToClient(
                MigPayloads.BallisticEventPayload.TYPE,
                MigPayloads.BallisticEventPayload.STREAM_CODEC,
                (payload, ctx) -> ctx.enqueueWork(() -> ClientBridge.onBallisticEvent(payload))
        );
    }

    private static final class ClientBridge {
        static void onWeaponSync(MigPayloads.WeaponSyncPayload payload) {
            MigClientState.onWeaponSync(payload.packet());
        }

        static void onBallisticEvent(MigPayloads.BallisticEventPayload payload) {
            MigClientState.onBallisticEvent(payload.packet());
        }
    }
}
