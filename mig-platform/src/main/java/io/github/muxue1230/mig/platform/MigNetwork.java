package io.github.muxue1230.mig.platform;

import io.github.muxue1230.mig.api.network.MigPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Loader-agnostic networking SPI for the 9 MIG C2S/S2C packets.
 */
public interface MigNetwork {
    MigNetwork NOOP = new MigNetwork() {};

    default void sendToServer(MigPacket packet) {}

    default void sendToPlayer(ServerPlayer player, MigPacket packet) {}

    default void sendToTrackingAndSelf(Entity entity, MigPacket packet) {}

    default void sendToNear(ServerLevel level, double x, double y, double z, double radius, MigPacket packet) {}
}
