package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;

/**
 * C2S_FIRE (LMB): Requests weapon discharge.
 *
 * @param sequence   client input sequence number
 * @param yaw001Mrad client aim yaw in 0.01 mrad
 * @param pitch001Mrad client aim pitch in 0.01 mrad
 * @param leanBp     requested lean factor in [-10000, +10000]
 * @param breathHold true if Left Alt breath-hold is active
 */
public record C2SFirePacket(
        int sequence,
        int yaw001Mrad,
        int pitch001Mrad,
        int leanBp,
        boolean breathHold
) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_fire");

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
