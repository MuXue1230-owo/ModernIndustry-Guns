package io.github.muxue1230.mig.industry.machine;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * Pure-Java magazine loading machine core for {@code mig:mag_loader}.
 * <p>
 * Container slots:
 * <ul>
 *     <li>{@link #SLOT_MAG_IN} (0): empty or partial magazine input</li>
 *     <li>{@link #SLOT_AMMO_IN} (1): loose compatible ammunition rounds</li>
 *     <li>{@link #SLOT_MAG_OUT} (2): completed full magazine output</li>
 * </ul>
 * Loads rounds in strict LIFO order via {@link MagazineOps#pushRound(MagazineStateData, AmmoSpec)}
 * onto {@code mig:magazine_state}.
 */
public final class MagLoaderCore {
    public static final ResourceLocation BLOCK_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "mag_loader");

    public static final int SLOT_MAG_IN = 0;
    public static final int SLOT_AMMO_IN = 1;
    public static final int SLOT_MAG_OUT = 2;
    public static final int CONTAINER_SIZE = 3;
    public static final int DEFAULT_TICKS_PER_ROUND = 4;

    private final ComponentStorageAdapter storage;
    private final int ticksPerRound;
    private int progressTicks;
    private int totalRoundsLoaded;

    public MagLoaderCore() {
        this(ComponentStorageAdapter.LIVE, DEFAULT_TICKS_PER_ROUND);
    }

    public MagLoaderCore(ComponentStorageAdapter storage, int ticksPerRound) {
        this.storage = Objects.requireNonNull(storage, "storage");
        this.ticksPerRound = Math.max(1, ticksPerRound);
    }

    public enum StepStatus {
        IDLE,
        LOADING,
        LOADED_ROUND,
        COMPLETED_MAG,
        CALIBER_MISMATCH,
        OUTPUT_FULL
    }

    public StepStatus tick(Container container) {
        Objects.requireNonNull(container, "container");
        if (container.getContainerSize() < CONTAINER_SIZE) {
            throw new IllegalArgumentException("MagLoader container requires at least " + CONTAINER_SIZE + " slots");
        }

        ItemStack magStack = container.getItem(SLOT_MAG_IN);
        if (magStack.isEmpty() || magStack.getCount() != 1) {
            progressTicks = 0;
            return StepStatus.IDLE;
        }

        MagazineStateData magState = resolveOrInitializeMagazineState(magStack);
        if (magState == null) {
            progressTicks = 0;
            return StepStatus.IDLE;
        }

        if (magState.isFull()) {
            return moveCompletedMagToOutput(container, magStack);
        }

        ItemStack ammoStack = container.getItem(SLOT_AMMO_IN);
        if (ammoStack.isEmpty()) {
            progressTicks = 0;
            return StepStatus.IDLE;
        }

        ResourceLocation ammoId = storage.itemId(ammoStack);
        AmmoSpec ammo = ammoId != null ? MigCanonicalCatalog.findAmmo(ammoId).orElse(null) : null;
        if (ammo == null) {
            progressTicks = 0;
            return StepStatus.IDLE;
        }

        if (!MagazineOps.isCompatible(magState, ammo)) {
            progressTicks = 0;
            return StepStatus.CALIBER_MISMATCH;
        }

        progressTicks++;
        if (progressTicks < ticksPerRound) {
            return StepStatus.LOADING;
        }
        progressTicks = 0;

        if (magStack.getCount() != 1) {
            progressTicks = 0;
            return StepStatus.IDLE;
        }
        MagazineStateData updated = MagazineOps.pushRound(magState, ammo);
        storage.writeMagazineState(magStack, updated);
        ammoStack.shrink(1);
        if (ammoStack.isEmpty()) {
            container.setItem(SLOT_AMMO_IN, ItemStack.EMPTY);
        }
        container.setChanged();
        totalRoundsLoaded++;

        if (updated.isFull()) {
            StepStatus moved = moveCompletedMagToOutput(container, magStack);
            return moved == StepStatus.OUTPUT_FULL ? StepStatus.OUTPUT_FULL : StepStatus.COMPLETED_MAG;
        }
        return StepStatus.LOADED_ROUND;
    }

    /**
     * Direct pure-Java LIFO loading helper for deterministic batch or testing calls.
     */
    public MagazineStateData pushRoundDirect(MagazineStateData magState, AmmoSpec ammo) {
        MagazineStateData updated = MagazineOps.pushRound(magState, ammo);
        totalRoundsLoaded++;
        return updated;
    }

    public @Nullable MagazineStateData resolveOrInitializeMagazineState(ItemStack magStack) {
        MagazineStateData existing = storage.readMagazineState(magStack);
        if (existing != null) {
            return existing;
        }
        ResourceLocation partId = storage.itemId(magStack);
        if (partId == null) {
            return null;
        }
        PartSpec part = MigCanonicalCatalog.findPart(partId).orElse(null);
        if (part == null || part.slot() != AttachmentSlot.MAGAZINE || part.capacity() <= 0 || part.compatibleCalibers().isEmpty()) {
            return null;
        }
        ResourceLocation caliberId = part.compatibleCalibers().iterator().next();
        MagazineStateData init = MagazineOps.createEmpty(caliberId, part.capacity());
        if (magStack.getCount() == 1) {
            storage.writeMagazineState(magStack, init);
        }
        return init;
    }

    private StepStatus moveCompletedMagToOutput(Container container, ItemStack magStack) {
        ItemStack out = container.getItem(SLOT_MAG_OUT);
        if (!out.isEmpty()) {
            return StepStatus.OUTPUT_FULL;
        }
        ItemStack moved = magStack.split(1);
        container.setItem(SLOT_MAG_OUT, moved);
        if (magStack.isEmpty()) {
            container.setItem(SLOT_MAG_IN, ItemStack.EMPTY);
        }
        container.setChanged();
        return StepStatus.COMPLETED_MAG;
    }

    public int progressTicks() {
        return progressTicks;
    }

    public int ticksPerRound() {
        return ticksPerRound;
    }

    public int totalRoundsLoaded() {
        return totalRoundsLoaded;
    }

    public void restoreCounters(int progressTicks, int totalRoundsLoaded) {
        this.progressTicks = Math.max(0, progressTicks);
        this.totalRoundsLoaded = Math.max(0, totalRoundsLoaded);
    }
}
