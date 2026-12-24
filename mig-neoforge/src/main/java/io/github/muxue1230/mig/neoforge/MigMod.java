package io.github.muxue1230.mig.neoforge;

import io.github.muxue1230.mi.api.MiApi;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.industry.logic.AmmoAssemblyLineLogic;
import io.github.muxue1230.mig.industry.logic.NitrationReactorLogic;
import io.github.muxue1230.mig.industry.logic.RiflingMachineLogic;
import io.github.muxue1230.mig.industry.storage.MunitionsSafetyCondition;
import io.github.muxue1230.mig.neoforge.client.MigClientConfig;
import io.github.muxue1230.mig.neoforge.client.MigClientEvents;
import io.github.muxue1230.mig.neoforge.network.MigNetworkHandler;
import io.github.muxue1230.mig.neoforge.platform.MigPlatformBootstrap;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.neoforge.server.MigProjectileTicker;
import io.github.muxue1230.mig.neoforge.server.MigServerReloadListener;
import io.github.muxue1230.mig.neoforge.server.MigServerWeaponHandler;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.fml.loading.FMLEnvironment;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.items.wrapper.InvWrapper;
import net.neoforged.neoforge.items.wrapper.SidedInvWrapper;

/**
 * Thin NeoForge entry point for {@code Modern Industry: Guns} ({@code mig}).
 */
@Mod(MigConstants.MOD_ID)
public final class MigMod {
    public MigMod(IEventBus modBus, ModContainer container) {
        container.registerConfig(ModConfig.Type.CLIENT, MigClientConfig.SPEC);

        // Install SPIs and load startup data/mig/mi/engineering/*.json before registry freeze
        MigPlatformBootstrap.installAndLoadEngineering();

        // Register DataComponents, Blocks (+ tracked MI controllers), BlockEntities, Items, Sounds, Menus, Tab
        MigRegistriesNeo.register(modBus);

        modBus.addListener(this::onCommonSetup);
        modBus.addListener(this::onRegisterCapabilities);
        modBus.addListener(MigNetworkHandler::onRegisterPayloads);

        NeoForge.EVENT_BUS.addListener(this::onAddReloadListeners);
        NeoForge.EVENT_BUS.addListener(this::onServerTickPost);
        NeoForge.EVENT_BUS.addListener(this::onPlayerLogout);
        NeoForge.EVENT_BUS.addListener(this::onServerStopping);

        if (FMLEnvironment.dist == Dist.CLIENT) {
            MigClientEvents.init(modBus);
        }
    }

    private void onCommonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            MiApi.structures().registerLogicType(RiflingMachineLogic.LOGIC_ID, params -> new RiflingMachineLogic());
            MiApi.structures().bindLogic(RiflingMachineLogic.LOGIC_ID, params -> new RiflingMachineLogic());

            MiApi.structures().registerLogicType(NitrationReactorLogic.LOGIC_ID, params -> new NitrationReactorLogic());
            MiApi.structures().bindLogic(NitrationReactorLogic.LOGIC_ID, params -> new NitrationReactorLogic());

            MiApi.structures().registerLogicType(AmmoAssemblyLineLogic.LOGIC_ID, params -> new AmmoAssemblyLineLogic());
            MiApi.structures().bindLogic(AmmoAssemblyLineLogic.LOGIC_ID, params -> new AmmoAssemblyLineLogic());

            MiApi.storage().registerCondition(new MunitionsSafetyCondition());
        });
    }

    private void onRegisterCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                MigRegistriesNeo.GUNSMITH_BENCH_BE.get(),
                (be, side) -> side == null ? new InvWrapper(be) : new SidedInvWrapper(be, side)
        );
        event.registerBlockEntity(
                Capabilities.ItemHandler.BLOCK,
                MigRegistriesNeo.MAG_LOADER_BE.get(),
                (be, side) -> side == null
                        ? new InvWrapper(be) {
                    @Override
                    public int getSlotLimit(int slot) {
                        return slot == io.github.muxue1230.mig.industry.machine.MagLoaderCore.SLOT_MAG_IN
                                ? 1 : super.getSlotLimit(slot);
                    }
                }
                        : new SidedInvWrapper(be, side) {
                    @Override
                    public int getSlotLimit(int slot) {
                        int[] slots = be.getSlotsForFace(side);
                        if (slot >= 0 && slot < slots.length
                                && slots[slot] == io.github.muxue1230.mig.industry.machine.MagLoaderCore.SLOT_MAG_IN) {
                            return 1;
                        }
                        return super.getSlotLimit(slot);
                    }
                }
        );
    }

    private void onAddReloadListeners(AddReloadListenerEvent event) {
        event.addListener(new MigServerReloadListener());
    }

    private void onServerTickPost(ServerTickEvent.Post event) {
        MigServerWeaponHandler.tickServer(event.getServer());
    }

    private void onPlayerLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        MigServerWeaponHandler.clearPlayerState(event.getEntity().getUUID());
    }

    private void onServerStopping(ServerStoppingEvent event) {
        MigProjectileTicker.clearAll();
    }
}
