package io.github.muxue1230.mig.api.network;

import io.github.muxue1230.mig.api.MigConstants;
import net.minecraft.resources.ResourceLocation;

/**
 * Common marker for all 9 loader-agnostic MIG C2S/S2C packet payloads.
 */
public sealed interface MigPacket permits
        C2SFirePacket,
        C2SFireModePacket,
        C2SReloadPacket,
        C2SMagOpPacket,
        C2SClearStepPacket,
        C2SOpticAdjustPacket,
        C2SLeanPacket,
        S2CWeaponSyncPacket,
        S2CBallisticEventPacket {

    ResourceLocation id();

    static ResourceLocation packetId(String path) {
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
    }
}
