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
        boolean tracer,
        int shooterEntityId
) implements MigPacket {
    public static final ResourceLocation ID = MigPacket.packetId("s2c_ballistic_event");

    /** Backwards-compatible 11-arg constructor defaulting {@code shooterEntityId = -1}. */
    public S2CBallisticEventPacket(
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
    ) {
        this(eventType, ammoId, startXUm, startYUm, startZUm, endXUm, endYUm, endZUm,
                velocityMmS, acousticDelayTicks, tracer, -1);
    }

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
