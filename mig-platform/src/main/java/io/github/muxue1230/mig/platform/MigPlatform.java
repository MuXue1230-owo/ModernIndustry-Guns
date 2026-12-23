package io.github.muxue1230.mig.platform;

import java.util.Objects;
import java.util.function.Predicate;

/**
 * Service locator / platform entrypoint installed by {@code mig-neoforge} at mod construction.
 * Pure unit tests can run against the default no-op / BuiltInRegistries implementations.
 */
public final class MigPlatform {
    private static volatile MigRegistries registries = MigRegistries.DEFAULT;
    private static volatile MigNetwork network = MigNetwork.NOOP;
    private static volatile MigPortBridge ports = MigPortBridge.DEFAULT;
    private static volatile MigStorageBridge storage = MigStorageBridge.DEFAULT;
    private static volatile MigPhysicsBridge physics = MigPhysicsBridge.DEFAULT;
    private static volatile MigResourceScanner scanner = MigResourceScanner.EMPTY;
    private static volatile boolean clientEnvironment = false;
    private static volatile boolean dedicatedServer = false;
    private static volatile Predicate<String> modLoadedCheck = modId -> false;

    private MigPlatform() {}

    public static void install(
            MigRegistries registriesImpl,
            MigNetwork networkImpl,
            MigPortBridge portsImpl,
            MigStorageBridge storageImpl,
            MigPhysicsBridge physicsImpl,
            MigResourceScanner scannerImpl,
            boolean isClient,
            boolean isDedicatedServer,
            Predicate<String> modLoadedPredicate
    ) {
        registries = Objects.requireNonNull(registriesImpl, "registriesImpl");
        network = Objects.requireNonNull(networkImpl, "networkImpl");
        ports = Objects.requireNonNull(portsImpl, "portsImpl");
        storage = Objects.requireNonNull(storageImpl, "storageImpl");
        physics = Objects.requireNonNull(physicsImpl, "physicsImpl");
        scanner = Objects.requireNonNull(scannerImpl, "scannerImpl");
        clientEnvironment = isClient;
        dedicatedServer = isDedicatedServer;
        modLoadedCheck = Objects.requireNonNull(modLoadedPredicate, "modLoadedPredicate");
    }

    public static MigRegistries registries() {
        return registries;
    }

    public static MigNetwork network() {
        return network;
    }

    public static MigPortBridge ports() {
        return ports;
    }

    public static MigStorageBridge storage() {
        return storage;
    }

    public static MigPhysicsBridge physics() {
        return physics;
    }

    public static MigResourceScanner scanner() {
        return scanner;
    }

    public static boolean isClient() {
        return clientEnvironment;
    }

    public static boolean isDedicatedServer() {
        return dedicatedServer;
    }

    public static boolean isModLoaded(String modId) {
        return modLoadedCheck.test(modId);
    }
}
