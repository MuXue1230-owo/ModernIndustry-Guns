package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * C2S_RELOAD (R / 220ms double-tap R / Alt+R).
 */
public record C2SReloadPacket(int sequence, ReloadOp op) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_reload");

    public C2SReloadPacket {
        Objects.requireNonNull(op, "op");
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    public enum ReloadOp {
        TAC_RELOAD,
        SPEED_RELOAD,
        BOLT_LOCK
    }
}
