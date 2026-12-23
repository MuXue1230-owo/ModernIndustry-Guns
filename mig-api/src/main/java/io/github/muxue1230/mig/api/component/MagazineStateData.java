package io.github.muxue1230.mig.api.component;

import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * LIFO ammunition stack payload stored in {@code mig:magazine_state}.
 * Index {@code rounds.size() - 1} is the top round fed next into the chamber.
 */
public record MagazineStateData(
        ResourceLocation caliberId,
        int capacity,
        List<ResourceLocation> rounds
) {
    public MagazineStateData {
        Objects.requireNonNull(caliberId, "caliberId");
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        rounds = List.copyOf(rounds);
        if (rounds.size() > capacity) {
            throw new IllegalArgumentException("rounds.size() exceeds capacity");
        }
    }

    public int count() {
        return rounds.size();
    }

    public boolean isEmpty() {
        return rounds.isEmpty();
    }

    public boolean isFull() {
        return rounds.size() >= capacity;
    }

    public @Nullable ResourceLocation peekTop() {
        return rounds.isEmpty() ? null : rounds.get(rounds.size() - 1);
    }

    public MagazineStateData pushRound(ResourceLocation ammoId) {
        if (isFull()) throw new IllegalStateException("Magazine is full");
        List<ResourceLocation> next = new ArrayList<>(rounds.size() + 1);
        next.addAll(rounds);
        next.add(Objects.requireNonNull(ammoId, "ammoId"));
        return new MagazineStateData(caliberId, capacity, next);
    }

    public MagazineStateData popTop() {
        if (rounds.isEmpty()) throw new IllegalStateException("Magazine is empty");
        List<ResourceLocation> next = new ArrayList<>(rounds.subList(0, rounds.size() - 1));
        return new MagazineStateData(caliberId, capacity, next);
    }
}
