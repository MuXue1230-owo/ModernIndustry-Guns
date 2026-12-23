package io.github.muxue1230.mig.platform;

import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.port.FluidEndpoint;

/**
 * Loader-agnostic multiblock port bridge operating strictly on {@code mi-api} {@link TemperedFluid} and {@code long} joules.
 * <p>
 * The NeoForge implementation checks {@link EnergyPort} / {@link FluidEndpoint} first and falls back to
 * cached {@code MethodHandle} access on MI Core's port block entities without any compile-time dependency on MI Core.
 */
public interface MigPortBridge {
    MigPortBridge DEFAULT = new MigPortBridge() {};

    default long extractEnergy(Object portBlockEntity, long joules, boolean simulate) {
        if (portBlockEntity instanceof EnergyPort ep) {
            return ep.extract(joules, simulate);
        }
        return 0L;
    }

    default long insertEnergy(Object portBlockEntity, long joules, boolean simulate) {
        if (portBlockEntity instanceof EnergyPort ep) {
            return ep.insert(joules, simulate);
        }
        return 0L;
    }

    default TemperedFluid offerFluid(Object portBlockEntity) {
        if (portBlockEntity instanceof FluidEndpoint fe) {
            return fe.offer();
        }
        return TemperedFluid.EMPTY;
    }

    default TemperedFluid takeFluid(Object portBlockEntity, long amountMb) {
        if (portBlockEntity instanceof FluidEndpoint fe) {
            return fe.take(amountMb);
        }
        return TemperedFluid.EMPTY;
    }

    default long receiveFluid(Object portBlockEntity, TemperedFluid fluid, boolean simulate) {
        if (portBlockEntity instanceof FluidEndpoint fe) {
            return fe.receive(fluid, simulate);
        }
        return 0L;
    }

    /**
     * Triggers auto-push on an output port block entity to adjacent inventories, pipes, or formed input ports.
     * No-op when unsupported (e.g., pure-Java unit test doubles).
     */
    default void autoPush(Object portBlockEntity) {}
}
