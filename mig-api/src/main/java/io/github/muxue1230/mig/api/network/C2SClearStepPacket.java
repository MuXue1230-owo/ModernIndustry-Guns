package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * C2S_CLEAR_STEP (H inspect / rack / U unload chamber).
 */
public record C2SClearStepPacket(int sequence, ClearOp op) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_clear_step");

    public C2SClearStepPacket {
        Objects.requireNonNull(op, "op");
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    public enum ClearOp {
        INSPECT_BEGIN,
        INSPECT_END,
        RACK_OR_CLEAR,
        UNLOAD_CHAMBER
    }
}
