package io.github.muxue1230.mig.api.plc;

import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * PLC / automation endpoint contract for MI-Guns industrial facilities and test rigs.
 * Supports exclusive reservation by a PLC controller or operator and telemetry export.
 */
public interface IRwsPlcEndpoint extends DataPointProvider {
    /**
     * Attempts to claim an exclusive reservation on this endpoint for {@code owner}.
     *
     * @param owner    the reserving controller or player UUID
     * @param gameTick current server game tick
     * @return {@code true} if newly reserved or already reserved by {@code owner}; {@code false} if held by another owner
     */
    boolean reserve(UUID owner, long gameTick);

    /**
     * Releases the reservation if currently held by {@code owner}.
     *
     * @param owner the reserving UUID
     * @return {@code true} if released (or was already unreserved by this owner), {@code false} if held by another owner
     */
    boolean release(UUID owner);

    /**
     * @return {@code true} if currently reserved by an active owner
     */
    boolean isReserved();

    /**
     * @return the current reservation owner UUID, or {@code null} if unreserved
     */
    @Nullable UUID owner();

    @Override
    void writeDataPoints(DataPointSink sink);
}
