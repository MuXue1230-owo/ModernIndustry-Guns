package io.github.muxue1230.mig.neoforge.platform;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mi.api.energy.EnergyPort;
import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mi.api.port.FluidEndpoint;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.MigPacket;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.core.data.MigEngineeringCatalogue;
import io.github.muxue1230.mig.neoforge.network.MigPayloads;
import io.github.muxue1230.mig.platform.MigNetwork;
import io.github.muxue1230.mig.platform.MigPhysicsBridge;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.platform.MigPortBridge;
import io.github.muxue1230.mig.platform.MigRegistries;
import io.github.muxue1230.mig.platform.MigResourceScanner;
import io.github.muxue1230.mig.platform.MigStorageBridge;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforgespi.language.IModFileInfo;
import net.neoforged.neoforgespi.locating.IModFile;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

/**
 * Installs NeoForge SPI implementations into {@link MigPlatform} during mod construction
 * without any compile-time dependency on MI Core internals.
 */
public final class MigPlatformBootstrap {
    private static final Logger LOGGER = LoggerFactory.getLogger(MigPlatformBootstrap.class);
    private static volatile boolean installed;

    private MigPlatformBootstrap() {}

    public static void installAndLoadEngineering() {
        if (!installed) {
            boolean isClient = FMLEnvironment.dist == Dist.CLIENT;
            boolean isDedicated = FMLEnvironment.dist == Dist.DEDICATED_SERVER;
            MigPlatform.install(
                    new NeoForgeRegistries(),
                    new NeoForgeNetwork(),
                    new ReflectivePortBridge(),
                    new NeoForgeStorageBridge(),
                    new ReflectivePhysicsBridge(),
                    new NeoForgeModResourceScanner(),
                    isClient,
                    isDedicated,
                    modId -> ModList.get().isLoaded(modId)
            );
            installed = true;
        }
        try {
            MigEngineeringCatalogue.Snapshot snap = MigEngineeringCatalogue.loadFromPlatform();
            LOGGER.info("[mig] Loaded {} engineering material sheets covering {} item bindings",
                    snap.allSheets().size(), snap.boundItems().size());
        } catch (IOException e) {
            throw new IllegalStateException("Failed to load startup data/mig/mi/engineering/*.json", e);
        }
    }

    private static final class NeoForgeRegistries implements MigRegistries {}

    private static final class NeoForgeNetwork implements MigNetwork {
        @Override
        public void sendToServer(MigPacket packet) {
            CustomPacketPayload payload = MigPayloads.toPayload(packet);
            if (payload != null) {
                PacketDistributor.sendToServer(payload);
            }
        }

        @Override
        public void sendToPlayer(ServerPlayer player, MigPacket packet) {
            CustomPacketPayload payload = MigPayloads.toPayload(packet);
            if (payload != null) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        }

        @Override
        public void sendToTrackingAndSelf(Entity entity, MigPacket packet) {
            CustomPacketPayload payload = MigPayloads.toPayload(packet);
            if (payload != null && !entity.level().isClientSide()) {
                PacketDistributor.sendToPlayersTrackingEntityAndSelf(entity, payload);
            }
        }

        @Override
        public void sendToNear(ServerLevel level, double x, double y, double z, double radius, MigPacket packet) {
            CustomPacketPayload payload = MigPayloads.toPayload(packet);
            if (payload != null) {
                PacketDistributor.sendToPlayersNear(level, null, x, y, z, radius, payload);
            }
        }
    }

    private static final class NeoForgeStorageBridge implements MigStorageBridge {
        @Override
        public boolean isStorageInstalled() {
            return MiApi.storage().installed();
        }

        @Override
        public void registerCondition(io.github.muxue1230.mi.api.storage.StorageCondition condition) {
            MiApi.storage().registerCondition(condition);
        }
    }

    /**
     * Checks {@code mi-api} {@link EnergyPort} / {@link FluidEndpoint} first and falls back to cached
     * {@link MethodHandle} access on MI Core port block entities ({@code tank()}, {@code buffer()},
     * {@code available()}, {@code draw(long)}).
     */
    private static final class ReflectivePortBridge implements MigPortBridge {
        private static final MethodHandles.Lookup LOOKUP = MethodHandles.publicLookup();
        private static final MethodHandle NO_HANDLE = MethodHandles.identity(Object.class);

        private final Map<Class<?>, MethodHandle> mhEnergyBuffer = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhEnergyDraw = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhEnergySupply = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhFluidTank = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhTankContent = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhTankDrain = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhTankFill = new ConcurrentHashMap<>();
        private final Map<Class<?>, MethodHandle> mhAutoPush = new ConcurrentHashMap<>();

        @Override
        public long extractEnergy(Object portBlockEntity, long joules, boolean simulate) {
            if (portBlockEntity == null || joules <= 0L) {
                return 0L;
            }
            if (portBlockEntity instanceof EnergyPort ep) {
                return ep.extract(joules, simulate);
            }
            try {
                MethodHandle drawMh = resolveOneArg(mhEnergyDraw, portBlockEntity.getClass(), "draw", long.class, long.class);
                if (simulate) {
                    // draw(0L) invokes resetIfNewTick() without consuming stored energy
                    if (drawMh != null) {
                        drawMh.invoke(portBlockEntity, 0L);
                    }
                    Object buf = invokeBuffer(portBlockEntity);
                    if (buf instanceof EnergyPort ep) {
                        return ep.extract(joules, true);
                    }
                    return 0L;
                }
                if (drawMh != null) {
                    return (long) drawMh.invoke(portBlockEntity, joules);
                }
                Object buf = invokeBuffer(portBlockEntity);
                if (buf instanceof EnergyPort ep) {
                    return ep.extract(joules, false);
                }
            } catch (Throwable t) {
                LOGGER.debug("Energy extract reflection fallback failed on {}: {}", portBlockEntity.getClass().getName(), t.toString());
            }
            return 0L;
        }

        @Override
        public long insertEnergy(Object portBlockEntity, long joules, boolean simulate) {
            if (portBlockEntity == null || joules <= 0L) {
                return 0L;
            }
            if (portBlockEntity instanceof EnergyPort ep) {
                return ep.insert(joules, simulate);
            }
            try {
                if (!simulate) {
                    MethodHandle supplyMh = resolveOneArg(mhEnergySupply, portBlockEntity.getClass(), "supply", long.class, long.class, double.class);
                    if (supplyMh != null) {
                        return (long) supplyMh.invoke(portBlockEntity, joules, 1.0);
                    }
                }
                Object buf = invokeBuffer(portBlockEntity);
                if (buf instanceof EnergyPort ep) {
                    return ep.insert(joules, simulate);
                }
            } catch (Throwable t) {
                LOGGER.debug("Energy insert reflection fallback failed on {}: {}", portBlockEntity.getClass().getName(), t.toString());
            }
            return 0L;
        }

        @Override
        public TemperedFluid offerFluid(Object portBlockEntity) {
            if (portBlockEntity == null) {
                return TemperedFluid.EMPTY;
            }
            // Prefer tank().content() so INPUT fluid ports (not just OUTPUT ports) can be inspected cleanly
            try {
                Object tank = invokeTank(portBlockEntity);
                if (tank != null) {
                    MethodHandle contentMh = resolveTankContent(tank.getClass());
                    if (contentMh != null) {
                        return (TemperedFluid) contentMh.invoke(tank);
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("Fluid offer reflection fallback failed: {}", t.toString());
            }
            if (portBlockEntity instanceof FluidEndpoint fe) {
                return fe.offer();
            }
            return TemperedFluid.EMPTY;
        }

        @Override
        public TemperedFluid takeFluid(Object portBlockEntity, long amountMb) {
            if (portBlockEntity == null || amountMb <= 0L) {
                return TemperedFluid.EMPTY;
            }
            // Prefer tank().drain(...) so INPUT fluid ports (not just OUTPUT ports) can be drained cleanly
            try {
                Object tank = invokeTank(portBlockEntity);
                if (tank != null) {
                    MethodHandle contentMh = resolveTankContent(tank.getClass());
                    MethodHandle drainMh = resolveTankDrain(tank.getClass());
                    if (contentMh != null && drainMh != null) {
                        TemperedFluid content = (TemperedFluid) contentMh.invoke(tank);
                        if (!content.isEmpty()) {
                            return (TemperedFluid) drainMh.invoke(tank, content.fluid(), amountMb, false);
                        }
                        return TemperedFluid.EMPTY;
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("Fluid tank drain fallback failed: {}", t.toString());
            }
            if (portBlockEntity instanceof FluidEndpoint fe) {
                return fe.take(amountMb);
            }
            return TemperedFluid.EMPTY;
        }

        @Override
        public long receiveFluid(Object portBlockEntity, TemperedFluid fluid, boolean simulate) {
            if (portBlockEntity == null || fluid == null || fluid.isEmpty()) {
                return 0L;
            }
            // Prefer tank().fill(...) so OUTPUT fluid ports (not just INPUT ports) can be filled cleanly
            try {
                Object tank = invokeTank(portBlockEntity);
                if (tank != null) {
                    MethodHandle fillMh = resolveOneArg(mhTankFill, tank.getClass(), "fill", long.class, TemperedFluid.class, boolean.class);
                    if (fillMh != null) {
                        return (long) fillMh.invoke(tank, fluid, simulate);
                    }
                }
            } catch (Throwable t) {
                LOGGER.debug("Fluid tank fill fallback failed: {}", t.toString());
            }
            if (portBlockEntity instanceof FluidEndpoint fe) {
                return fe.receive(fluid, simulate);
            }
            return 0L;
        }

        @Override
        public void autoPush(Object portBlockEntity) {
            if (portBlockEntity == null) {
                return;
            }
            try {
                MethodHandle mh = resolveNoArg(mhAutoPush, portBlockEntity.getClass(), "autoPush", void.class);
                if (mh != null) {
                    mh.invoke(portBlockEntity);
                }
            } catch (Throwable t) {
                LOGGER.debug("Port autoPush reflection fallback failed on {}: {}", portBlockEntity.getClass().getName(), t.toString());
            }
        }

        private @Nullable Object invokeBuffer(Object target) throws Throwable {
            MethodHandle mh = resolveBuffer(target.getClass());
            return mh != null ? mh.invoke(target) : null;
        }

        private @Nullable Object invokeTank(Object target) throws Throwable {
            MethodHandle mh = resolveTank(target.getClass());
            return mh != null ? mh.invoke(target) : null;
        }

        private @Nullable MethodHandle resolveBuffer(Class<?> cls) {
            MethodHandle cached = mhEnergyBuffer.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                var m = cls.getMethod("buffer");
                MethodHandle mh = LOOKUP.unreflect(m);
                mhEnergyBuffer.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                mhEnergyBuffer.put(cls, NO_HANDLE);
                return null;
            }
        }

        private @Nullable MethodHandle resolveTank(Class<?> cls) {
            MethodHandle cached = mhFluidTank.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                var m = cls.getMethod("tank");
                MethodHandle mh = LOOKUP.unreflect(m);
                mhFluidTank.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                mhFluidTank.put(cls, NO_HANDLE);
                return null;
            }
        }

        private @Nullable MethodHandle resolveTankContent(Class<?> cls) {
            MethodHandle cached = mhTankContent.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                MethodHandle mh = LOOKUP.findVirtual(cls, "content", MethodType.methodType(TemperedFluid.class));
                mhTankContent.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                mhTankContent.put(cls, NO_HANDLE);
                return null;
            }
        }

        private @Nullable MethodHandle resolveTankDrain(Class<?> cls) {
            MethodHandle cached = mhTankDrain.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                MethodHandle mh = LOOKUP.findVirtual(cls, "drain",
                        MethodType.methodType(TemperedFluid.class, Fluid.class, long.class, boolean.class));
                mhTankDrain.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                mhTankDrain.put(cls, NO_HANDLE);
                return null;
            }
        }

        private @Nullable MethodHandle resolveNoArg(Map<Class<?>, MethodHandle> cache, Class<?> cls, String name, Class<?> ret) {
            MethodHandle cached = cache.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                MethodHandle mh = LOOKUP.findVirtual(cls, name, MethodType.methodType(ret));
                cache.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                cache.put(cls, NO_HANDLE);
                return null;
            }
        }

        private @Nullable MethodHandle resolveOneArg(Map<Class<?>, MethodHandle> cache, Class<?> cls, String name, Class<?> ret, Class<?>... params) {
            MethodHandle cached = cache.get(cls);
            if (cached != null) return cached == NO_HANDLE ? null : cached;
            try {
                MethodHandle mh = LOOKUP.findVirtual(cls, name, MethodType.methodType(ret, params));
                cache.put(cls, mh);
                return mh;
            } catch (Throwable t) {
                cache.put(cls, NO_HANDLE);
                return null;
            }
        }
    }

    /**
     * Soft-bridge for optional {@code mi_physics} ({@code mi-p-api}).
     */
    private static final class ReflectivePhysicsBridge implements MigPhysicsBridge {
        @Override
        public boolean isMiPhysicsLoaded() {
            return ModList.get().isLoaded("mi_physics");
        }

        @Override
        public @Nullable String readServicePart(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            Optional<DataComponentType<?>> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(MigDataComponents.MI_SERVICE_PART);
            if (type.isEmpty()) return null;
            Object val = stack.get(type.get());
            return val != null ? val.toString() : null;
        }

        @Override
        public @Nullable String readServiceState(ItemStack stack) {
            if (stack == null || stack.isEmpty()) return null;
            Optional<DataComponentType<?>> type = BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(MigDataComponents.MI_SERVICE_STATE);
            if (type.isEmpty()) return null;
            Object val = stack.get(type.get());
            return val != null ? val.toString() : null;
        }

        @Override
        public void bindPlcEndpoint(Object host, IRwsPlcEndpoint endpoint) {
            // When mi_physics is present, any optional external registry hooks can be probed reflectively;
            // native DataPointProvider + IRwsPlcEndpoint already operate cleanly without mi_physics.
            if (!isMiPhysicsLoaded()) {
                return;
            }
            try {
                Class<?> apiCls = Class.forName("io.github.muxue1230.mip.api.MiPhysicsApi");
                LOGGER.debug("Detected MiPhysicsApi ({}); endpoint {} bound natively", apiCls.getName(), endpoint.getClass().getSimpleName());
            } catch (ClassNotFoundException ignored) {
                // Optional mod present without this optional helper class
            }
        }

        @Override
        public void publishQualityTelemetry(DataPointSink sink, int workmanship, int hardness, boolean pass) {
            sink.put("quality_workmanship", workmanship);
            sink.put("quality_hardness", hardness);
            sink.put("quality_pass", pass);
        }
    }

    private static final class NeoForgeModResourceScanner implements MigResourceScanner {
        @Override
        public Map<ResourceLocation, String> scanModData(String subPath) throws IOException {
            Map<ResourceLocation, String> out = new LinkedHashMap<>();
            IModFileInfo modFileInfo = ModList.get().getModFileById(MigConstants.MOD_ID);
            if (modFileInfo == null) {
                return out;
            }
            IModFile modFile = modFileInfo.getFile();
            String[] segments = ("data/" + MigConstants.MOD_ID + "/" + subPath).split("/");
            Path root = modFile.findResource(segments);
            if (root == null || !Files.exists(root)) {
                return out;
            }
            try (Stream<Path> walk = Files.walk(root)) {
                for (Path p : walk.filter(Files::isRegularFile).sorted().toList()) {
                    String name = p.getFileName().toString();
                    if (!name.endsWith(".json")) {
                        continue;
                    }
                    String rel = root.relativize(p).toString().replace('\\', '/');
                    if (rel.endsWith(".json")) {
                        rel = rel.substring(0, rel.length() - 5);
                    }
                    ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, rel);
                    out.put(id, Files.readString(p, StandardCharsets.UTF_8));
                }
            }
            return out;
        }
    }
}
