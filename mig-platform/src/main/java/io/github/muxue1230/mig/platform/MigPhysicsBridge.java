package io.github.muxue1230.mig.platform;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Soft-bridge SPI for optional {@code mi-p-api} ({@code mi_physics}) integration.
 * Operates cleanly with zero {@code NoClassDefFoundError} when {@code mi_physics} is absent.
 */
public interface MigPhysicsBridge {
    MigPhysicsBridge DEFAULT = new MigPhysicsBridge() {};

    default boolean isMiPhysicsLoaded() {
        return false;
    }

    default @Nullable String readServicePart(ItemStack stack) {
        return null;
    }

    default @Nullable String readServiceState(ItemStack stack) {
        return null;
    }

    default void bindPlcEndpoint(Object host, IRwsPlcEndpoint endpoint) {}

    default void publishQualityTelemetry(DataPointSink sink, int workmanship, int hardness, boolean pass) {
        sink.put("quality_workmanship", workmanship);
        sink.put("quality_hardness", hardness);
        sink.put("quality_pass", pass);
    }
}
