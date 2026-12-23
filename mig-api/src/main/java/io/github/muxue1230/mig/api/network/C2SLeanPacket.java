package io.github.muxue1230.mig.api.network;

import io.github.muxue1230.mig.api.MigConstants;
import net.minecraft.resources.ResourceLocation;

/**
 * C2S_LEAN (Alt+A/D lean, Z prone/brace, RMB ADS).
 */
public record C2SLeanPacket(
        int leanTargetBp,
        boolean proneOrBrace,
        boolean ads
) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("c2s_lean");

    public C2SLeanPacket {
        if (leanTargetBp < -MigConstants.BP_ONE) leanTargetBp = -MigConstants.BP_ONE;
        if (leanTargetBp > MigConstants.BP_ONE) leanTargetBp = MigConstants.BP_ONE;
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }
}
