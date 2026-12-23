package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

/**
 * C2S_FIRE_MODE (V): Cycles Safe / Semi / Auto fire selector.
 */
public record C2SFireModePacket(int sequence) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_fire_mode");

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
