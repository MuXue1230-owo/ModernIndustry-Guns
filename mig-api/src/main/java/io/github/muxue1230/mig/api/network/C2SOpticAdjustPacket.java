package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * C2S_OPTIC_ADJUST (Alt+Scroll, PageUp/PageDown, Y thermal/reticle, B attachment toggle).
 */
public record C2SOpticAdjustPacket(int sequence, OpticOp op, int delta) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_optic_adjust");

    public C2SOpticAdjustPacket {
        Objects.requireNonNull(op, "op");
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    public enum OpticOp {
        ZOOM_DELTA,
        ZERO_DELTA,
        THERMAL_OR_RETICLE,
        ATTACHMENT_TOGGLE
    }
}
