package io.github.muxue1230.mig.neoforge.network;

import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFireModePacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SLeanPacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SOpticAdjustPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.network.MigPacket;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * NeoForge {@link CustomPacketPayload} wrappers and {@link StreamCodec} definitions for all 9 MIG packets.
 */
public final class MigPayloads {
    private MigPayloads() {}

    public static @Nullable CustomPacketPayload toPayload(MigPacket packet) {
        return switch (packet) {
            case C2SFirePacket p -> new FirePayload(p);
            case C2SFireModePacket p -> new FireModePayload(p);
            case C2SReloadPacket p -> new ReloadPayload(p);
            case C2SMagOpPacket p -> new MagOpPayload(p);
            case C2SClearStepPacket p -> new ClearStepPayload(p);
            case C2SOpticAdjustPacket p -> new OpticAdjustPayload(p);
            case C2SLeanPacket p -> new LeanPayload(p);
            case S2CWeaponSyncPacket p -> new WeaponSyncPayload(p);
            case S2CBallisticEventPacket p -> new BallisticEventPayload(p);
        };
    }

    public record FirePayload(C2SFirePacket packet) implements CustomPacketPayload {
        public static final Type<FirePayload> TYPE = new Type<>(C2SFirePacket.ID);
        public static final StreamCodec<ByteBuf, FirePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                ByteBufCodecs.VAR_INT, p -> p.packet.yaw001Mrad(),
                ByteBufCodecs.VAR_INT, p -> p.packet.pitch001Mrad(),
                ByteBufCodecs.VAR_INT, p -> p.packet.leanBp(),
                ByteBufCodecs.BOOL, p -> p.packet.breathHold(),
                (seq, yaw, pitch, lean, breath) -> new FirePayload(new C2SFirePacket(seq, yaw, pitch, lean, breath))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record FireModePayload(C2SFireModePacket packet) implements CustomPacketPayload {
        public static final Type<FireModePayload> TYPE = new Type<>(C2SFireModePacket.ID);
        public static final StreamCodec<ByteBuf, FireModePayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                seq -> new FireModePayload(new C2SFireModePacket(seq))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ReloadPayload(C2SReloadPacket packet) implements CustomPacketPayload {
        public static final Type<ReloadPayload> TYPE = new Type<>(C2SReloadPacket.ID);
        private static final StreamCodec<ByteBuf, C2SReloadPacket.ReloadOp> OP_CODEC =
                ByteBufCodecs.idMapper(i -> C2SReloadPacket.ReloadOp.values()[i], Enum::ordinal);
        public static final StreamCodec<ByteBuf, ReloadPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                OP_CODEC, p -> p.packet.op(),
                (seq, op) -> new ReloadPayload(new C2SReloadPacket(seq, op))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record MagOpPayload(C2SMagOpPacket packet) implements CustomPacketPayload {
        public static final Type<MagOpPayload> TYPE = new Type<>(C2SMagOpPacket.ID);
        private static final StreamCodec<ByteBuf, C2SMagOpPacket.MagOp> OP_CODEC =
                ByteBufCodecs.idMapper(i -> C2SMagOpPacket.MagOp.values()[i], Enum::ordinal);
        public static final StreamCodec<ByteBuf, MagOpPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                OP_CODEC, p -> p.packet.op(),
                (seq, op) -> new MagOpPayload(new C2SMagOpPacket(seq, op))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record ClearStepPayload(C2SClearStepPacket packet) implements CustomPacketPayload {
        public static final Type<ClearStepPayload> TYPE = new Type<>(C2SClearStepPacket.ID);
        private static final StreamCodec<ByteBuf, C2SClearStepPacket.ClearOp> OP_CODEC =
                ByteBufCodecs.idMapper(i -> C2SClearStepPacket.ClearOp.values()[i], Enum::ordinal);
        public static final StreamCodec<ByteBuf, ClearStepPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                OP_CODEC, p -> p.packet.op(),
                (seq, op) -> new ClearStepPayload(new C2SClearStepPacket(seq, op))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record OpticAdjustPayload(C2SOpticAdjustPacket packet) implements CustomPacketPayload {
        public static final Type<OpticAdjustPayload> TYPE = new Type<>(C2SOpticAdjustPacket.ID);
        private static final StreamCodec<ByteBuf, C2SOpticAdjustPacket.OpticOp> OP_CODEC =
                ByteBufCodecs.idMapper(i -> C2SOpticAdjustPacket.OpticOp.values()[i], Enum::ordinal);
        public static final StreamCodec<ByteBuf, OpticAdjustPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.sequence(),
                OP_CODEC, p -> p.packet.op(),
                ByteBufCodecs.VAR_INT, p -> p.packet.delta(),
                (seq, op, delta) -> new OpticAdjustPayload(new C2SOpticAdjustPacket(seq, op, delta))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record LeanPayload(C2SLeanPacket packet) implements CustomPacketPayload {
        public static final Type<LeanPayload> TYPE = new Type<>(C2SLeanPacket.ID);
        public static final StreamCodec<ByteBuf, LeanPayload> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, p -> p.packet.leanTargetBp(),
                ByteBufCodecs.BOOL, p -> p.packet.proneOrBrace(),
                ByteBufCodecs.BOOL, p -> p.packet.ads(),
                (lean, brace, ads) -> new LeanPayload(new C2SLeanPacket(lean, brace, ads))
        );

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record WeaponSyncPayload(S2CWeaponSyncPacket packet) implements CustomPacketPayload {
        public static final Type<WeaponSyncPayload> TYPE = new Type<>(S2CWeaponSyncPacket.ID);
        private static final StreamCodec<ByteBuf, WeaponFsmState> FSM_CODEC =
                ByteBufCodecs.idMapper(i -> WeaponFsmState.values()[i], Enum::ordinal);
        private static final StreamCodec<ByteBuf, FireMode> MODE_CODEC =
                ByteBufCodecs.idMapper(i -> FireMode.values()[i], Enum::ordinal);
        public static final StreamCodec<ByteBuf, WeaponSyncPayload> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public WeaponSyncPayload decode(ByteBuf buf) {
                int entityId = ByteBufCodecs.VAR_INT.decode(buf);
                int handSlot = ByteBufCodecs.VAR_INT.decode(buf);
                WeaponFsmState fsm = FSM_CODEC.decode(buf);
                FireMode mode = MODE_CODEC.decode(buf);
                int boltOffsetBp = ByteBufCodecs.VAR_INT.decode(buf);
                boolean chamberRound = ByteBufCodecs.BOOL.decode(buf);
                int barrelTemp = ByteBufCodecs.VAR_INT.decode(buf);
                int magCount = ByteBufCodecs.VAR_INT.decode(buf);
                return new WeaponSyncPayload(new S2CWeaponSyncPacket(
                        entityId, handSlot, fsm, mode, boltOffsetBp, chamberRound, barrelTemp, magCount, FaultType.NONE
                ));
            }

            @Override
            public void encode(ByteBuf buf, WeaponSyncPayload value) {
                S2CWeaponSyncPacket p = value.packet;
                ByteBufCodecs.VAR_INT.encode(buf, p.entityId());
                ByteBufCodecs.VAR_INT.encode(buf, p.handSlot());
                FSM_CODEC.encode(buf, p.fsmState());
                MODE_CODEC.encode(buf, p.fireMode());
                ByteBufCodecs.VAR_INT.encode(buf, p.boltOffsetBp());
                ByteBufCodecs.BOOL.encode(buf, p.chamberHasVisualRound());
                ByteBufCodecs.VAR_INT.encode(buf, p.barrelTemp01K());
                ByteBufCodecs.VAR_INT.encode(buf, p.magRoundCount());
                // Strictly never write hiddenFaultRedacted over network
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public record BallisticEventPayload(S2CBallisticEventPacket packet) implements CustomPacketPayload {
        public static final Type<BallisticEventPayload> TYPE = new Type<>(S2CBallisticEventPacket.ID);
        private static final StreamCodec<ByteBuf, S2CBallisticEventPacket.EventType> EVENT_CODEC =
                ByteBufCodecs.idMapper(i -> S2CBallisticEventPacket.EventType.values()[i], Enum::ordinal);
        private static final StreamCodec<ByteBuf, Optional<ResourceLocation>> OPT_RL =
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC);

        public static final StreamCodec<ByteBuf, BallisticEventPayload> STREAM_CODEC = new StreamCodec<>() {
            @Override
            public BallisticEventPayload decode(ByteBuf buf) {
                S2CBallisticEventPacket.EventType ev = EVENT_CODEC.decode(buf);
                ResourceLocation ammoId = OPT_RL.decode(buf).orElse(null);
                long sx = ByteBufCodecs.VAR_LONG.decode(buf);
                long sy = ByteBufCodecs.VAR_LONG.decode(buf);
                long sz = ByteBufCodecs.VAR_LONG.decode(buf);
                long ex = ByteBufCodecs.VAR_LONG.decode(buf);
                long ey = ByteBufCodecs.VAR_LONG.decode(buf);
                long ez = ByteBufCodecs.VAR_LONG.decode(buf);
                int vel = ByteBufCodecs.VAR_INT.decode(buf);
                int delay = ByteBufCodecs.VAR_INT.decode(buf);
                boolean tracer = ByteBufCodecs.BOOL.decode(buf);
                int shooterId = ByteBufCodecs.VAR_INT.decode(buf);
                return new BallisticEventPayload(new S2CBallisticEventPacket(
                        ev, ammoId, sx, sy, sz, ex, ey, ez, vel, delay, tracer, shooterId
                ));
            }

            @Override
            public void encode(ByteBuf buf, BallisticEventPayload value) {
                S2CBallisticEventPacket p = value.packet;
                EVENT_CODEC.encode(buf, p.eventType());
                OPT_RL.encode(buf, Optional.ofNullable(p.ammoId()));
                ByteBufCodecs.VAR_LONG.encode(buf, p.startXUm());
                ByteBufCodecs.VAR_LONG.encode(buf, p.startYUm());
                ByteBufCodecs.VAR_LONG.encode(buf, p.startZUm());
                ByteBufCodecs.VAR_LONG.encode(buf, p.endXUm());
                ByteBufCodecs.VAR_LONG.encode(buf, p.endYUm());
                ByteBufCodecs.VAR_LONG.encode(buf, p.endZUm());
                ByteBufCodecs.VAR_INT.encode(buf, p.velocityMmS());
                ByteBufCodecs.VAR_INT.encode(buf, p.acousticDelayTicks());
                ByteBufCodecs.BOOL.encode(buf, p.tracer());
                ByteBufCodecs.VAR_INT.encode(buf, p.shooterEntityId());
            }
        };

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }
}
