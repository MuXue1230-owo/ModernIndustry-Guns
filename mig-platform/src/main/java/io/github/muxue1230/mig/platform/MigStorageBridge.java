package io.github.muxue1230.mig.platform;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.storage.StorageCondition;

/**
 * Loader-agnostic bridge for {@code MI: Storage} environmental condition registration.
 */
public interface MigStorageBridge {
    MigStorageBridge DEFAULT = new MigStorageBridge() {};

    default boolean isStorageInstalled() {
        return MiApi.storage().installed();
    }

    default void registerCondition(StorageCondition condition) {
        MiApi.storage().registerCondition(condition);
    }
}
