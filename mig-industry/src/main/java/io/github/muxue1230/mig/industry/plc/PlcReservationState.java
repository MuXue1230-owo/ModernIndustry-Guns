package io.github.muxue1230.mig.industry.plc;

import io.github.muxue1230.mi.api.machine.DataPointSink;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;
import java.util.UUID;

/**
 * Reusable pure-integer reservation state backing {@link io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint}.
 */
public final class PlcReservationState {
    private static final String TAG_OWNER = "plc_owner";
    private static final String TAG_TICK = "plc_reserved_tick";

    private @Nullable UUID owner;
    private long reservedTick;

    public boolean reserve(UUID requester, long gameTick) {
        Objects.requireNonNull(requester, "requester");
        if (owner == null || owner.equals(requester)) {
            owner = requester;
            reservedTick = gameTick;
            return true;
        }
        return false;
    }

    public boolean release(UUID requester) {
        Objects.requireNonNull(requester, "requester");
        if (owner == null) {
            return true;
        }
        if (owner.equals(requester)) {
            owner = null;
            reservedTick = 0L;
            return true;
        }
        return false;
    }

    public boolean isReserved() {
        return owner != null;
    }

    public @Nullable UUID owner() {
        return owner;
    }

    public long reservedTick() {
        return reservedTick;
    }

    public long ownerHash() {
        if (owner == null) {
            return 0L;
        }
        return owner.getMostSignificantBits() ^ owner.getLeastSignificantBits();
    }

    public void writeDataPoints(DataPointSink sink) {
        sink.put("reserved", isReserved());
        sink.put("owner_hash", ownerHash());
    }

    public void save(CompoundTag tag) {
        if (owner != null) {
            tag.putUUID(TAG_OWNER, owner);
            tag.putLong(TAG_TICK, reservedTick);
        } else {
            tag.remove(TAG_OWNER);
            tag.remove(TAG_TICK);
        }
    }

    public void load(CompoundTag tag) {
        if (tag.hasUUID(TAG_OWNER)) {
            owner = tag.getUUID(TAG_OWNER);
            reservedTick = tag.getLong(TAG_TICK);
        } else {
            owner = null;
            reservedTick = 0L;
        }
    }
}
