package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * C2S_MAG_OP (G / 320ms hold G / Alt+G).
 */
public record C2SMagOpPacket(int sequence, MagOp op) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_mag_op");

    public C2SMagOpPacket {
        Objects.requireNonNull(op, "op");
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    public enum MagOp {
        STRIP_OR_INSERT,
        MAG_CHECK,
        EJECT_MAG
    }
}
