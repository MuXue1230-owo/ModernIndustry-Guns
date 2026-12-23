package io.github.muxue1230.mig.weapon.mag;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Objects;

/**
 * Pure integer LIFO magazine operations, caliber compatibility validation, mixed-ammo stacking,
 * and zero-text magazine check fill-level buckets.
 */
public final class MagazineOps {
    private MagazineOps() {}

    public enum MagCheckBucket {
        EMPTY,
        NEAR_EMPTY,
        HALF,
        NEAR_FULL,
        FULL
    }

    public record LoadBatchResult(
            MagazineStateData updated,
            int loadedCount
    ) {}

    public record PopResult(
            MagazineStateData updated,
            @Nullable ResourceLocation poppedAmmoId
    ) {}

    public record MagCheckResult(
            MagCheckBucket bucket,
            int fillBp,
            int count,
            int capacity,
            @Nullable ResourceLocation topAmmoId
    ) {}

    public static MagazineStateData createEmpty(ResourceLocation caliberId, int capacity) {
        return new MagazineStateData(caliberId, capacity, List.of());
    }

    public static MagazineStateData createEmptyForWeapon(WeaponSpec weapon) {
        Objects.requireNonNull(weapon, "weapon");
        return new MagazineStateData(weapon.caliberId(), weapon.capacity(), List.of());
    }

    public static MagazineStateData createFilled(ResourceLocation caliberId, int capacity, ResourceLocation ammoId, int count) {
        Objects.requireNonNull(ammoId, "ammoId");
        MagazineStateData mag = createEmpty(caliberId, capacity);
        int limit = Math.min(Math.max(0, count), capacity);
        for (int i = 0; i < limit; i++) {
            mag = mag.pushRound(ammoId);
        }
        return mag;
    }

    public static boolean isCompatible(MagazineStateData mag, WeaponSpec weapon) {
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(weapon, "weapon");
        return mag.caliberId().equals(weapon.caliberId());
    }

    public static boolean isCompatible(MagazineStateData mag, AmmoSpec ammo) {
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(ammo, "ammo");
        return mag.caliberId().equals(ammo.caliberId());
    }

    /**
     * Pushes a single round onto the LIFO magazine stack after verifying caliber match and capacity.
     */
    public static MagazineStateData pushRound(MagazineStateData mag, AmmoSpec ammo) {
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(ammo, "ammo");
        if (!isCompatible(mag, ammo)) {
            throw new IllegalArgumentException("Caliber mismatch: mag=" + mag.caliberId() + ", ammo=" + ammo.caliberId());
        }
        if (mag.isFull()) {
            throw new IllegalStateException("Magazine is full (" + mag.capacity() + ")");
        }
        return mag.pushRound(ammo.id());
    }

    /**
     * Loads up to {@code requestedCount} identical rounds into {@code mag}.
     */
    public static LoadBatchResult loadRounds(MagazineStateData mag, AmmoSpec ammo, int requestedCount) {
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(ammo, "ammo");
        if (!isCompatible(mag, ammo)) {
            throw new IllegalArgumentException("Caliber mismatch: mag=" + mag.caliberId() + ", ammo=" + ammo.caliberId());
        }
        int remaining = Math.max(0, mag.capacity() - mag.count());
        int toLoad = Math.min(Math.max(0, requestedCount), remaining);
        MagazineStateData current = mag;
        for (int i = 0; i < toLoad; i++) {
            current = current.pushRound(ammo.id());
        }
        return new LoadBatchResult(current, toLoad);
    }

    /**
     * Loads an ordered sequence of rounds (bottom-to-top, last element will feed first in LIFO order),
     * supporting mixed tracer / AP / ball stacking.
     */
    public static LoadBatchResult loadMixedSequence(MagazineStateData mag, List<AmmoSpec> bottomToTop) {
        Objects.requireNonNull(mag, "mag");
        Objects.requireNonNull(bottomToTop, "bottomToTop");
        MagazineStateData current = mag;
        int loaded = 0;
        for (AmmoSpec ammo : bottomToTop) {
            Objects.requireNonNull(ammo, "ammo");
            if (!isCompatible(current, ammo)) {
                throw new IllegalArgumentException("Caliber mismatch in mixed load: mag=" + current.caliberId() + ", ammo=" + ammo.caliberId());
            }
            if (current.isFull()) {
                break;
            }
            current = current.pushRound(ammo.id());
            loaded++;
        }
        return new LoadBatchResult(current, loaded);
    }

    /**
     * Pops the top round (next to feed) from the LIFO stack without throwing on empty magazines.
     */
    public static PopResult popTopRound(MagazineStateData mag) {
        Objects.requireNonNull(mag, "mag");
        if (mag.isEmpty()) {
            return new PopResult(mag, null);
        }
        ResourceLocation top = mag.peekTop();
        return new PopResult(mag.popTop(), top);
    }

    /**
     * Evaluates a tactical magazine check (320ms hold G) returning a zero-text fill bucket and exact integer fill ratio.
     */
    public static MagCheckResult checkMagazine(MagazineStateData mag) {
        Objects.requireNonNull(mag, "mag");
        int count = mag.count();
        int cap = mag.capacity();
        int fillBp = (int) (((long) count * MigConstants.BP_ONE) / cap);
        MagCheckBucket bucket;
        if (count == 0) {
            bucket = MagCheckBucket.EMPTY;
        } else if (count >= cap) {
            bucket = MagCheckBucket.FULL;
        } else if (fillBp <= 2_500) {
            bucket = MagCheckBucket.NEAR_EMPTY;
        } else if (fillBp <= 6_500) {
            bucket = MagCheckBucket.HALF;
        } else {
            bucket = MagCheckBucket.NEAR_FULL;
        }
        return new MagCheckResult(bucket, fillBp, count, cap, mag.peekTop());
    }
}
