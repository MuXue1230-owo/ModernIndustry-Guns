package io.github.muxue1230.mig.api.network;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * S2C_BALLISTIC_EVENT: Ballistic visual & delayed acoustic event.
 * Positions are integer micrometers; velocity is mm/s; acoustic delay is in server ticks.
 */
public record S2CBallisticEventPacket(
        EventType eventType,
        @Nullable ResourceLocation ammoId,
        long startXUm,
        long startYUm,
        long startZUm,
        long endXUm,
        long endYUm,
        long endZUm,
        int velocityMmS,
        int acousticDelayTicks,
        boolean tracer
) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("s2c_ballistic_event");

    public S2CBallisticEventPacket {
        Objects.requireNonNull(eventType, "eventType");
        if (acousticDelayTicks < 0) acousticDelayTicks = 0;
    }

    @Override
    public ResourceLocation id() {
        return ID;
    }

    public enum EventType {
        MUZZLE_REPORT,
        SUPERSONIC_CRACK,
        TRACER,
        IMPACT,
        RICOCHET,
        PENETRATION
    }
}
