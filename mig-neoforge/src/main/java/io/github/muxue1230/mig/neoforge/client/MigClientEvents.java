package io.github.muxue1230.mig.neoforge.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.neoforge.item.MigArmorPlateItem;
import io.github.muxue1230.mig.neoforge.menu.GunsmithBenchMenu;
import io.github.muxue1230.mig.neoforge.menu.MagLoaderMenu;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

/**
 * Isolated client-only event registration entry point (only loaded on {@code Dist.CLIENT}).
 */
public final class MigClientEvents {
    private MigClientEvents() {}

    public static void init(IEventBus modBus) {
        modBus.addListener(MigClientEvents::onClientSetup);
        modBus.addListener(MigClientEvents::onRegisterClientReloadListeners);
        modBus.addListener(MigClientEvents::onRegisterMenuScreens);
        modBus.addListener(MigKeybinds::onRegisterKeyMappings);
        modBus.addListener(MigClientRenderer::onRegisterClientExtensions);
        modBus.addListener(MigClientRenderer::onModifyBakingResult);

        NeoForge.EVENT_BUS.addListener(MigKeybinds::onClientTickPre);
        NeoForge.EVENT_BUS.addListener(MigKeybinds::onMouseButtonPre);
        NeoForge.EVENT_BUS.addListener(MigKeybinds::onMouseScroll);
        NeoForge.EVENT_BUS.addListener(MigClientRenderer::onRenderHand);
        NeoForge.EVENT_BUS.addListener(MigClientRenderer::onComputeFov);
        NeoForge.EVENT_BUS.addListener(MigClientRenderer::onComputeCameraAngles);
        NeoForge.EVENT_BUS.addListener(MigClientRenderer::onRenderGuiPost);
        NeoForge.EVENT_BUS.addListener(MigClientRenderer::onRenderLevelStage);
        NeoForge.EVENT_BUS.addListener(MigClientEvents::onClientLogout);
        NeoForge.EVENT_BUS.addListener(MigClientEvents::onItemTooltip);
    }

    private static void onClientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> {
            // Enable main target stencil outside frame rendering to avoid mid-frame FBO recreation.
            RenderTarget mainRt = Minecraft.getInstance().getMainRenderTarget();
            if (!mainRt.isStencilEnabled()) {
                mainRt.enableStencil();
            }
        });
    }

    private static void onClientLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        MigClientState.resetAll();
    }

    private static void onItemTooltip(ItemTooltipEvent event) {
        ItemStack stack = event.getItemStack();
        if (stack.isEmpty() || stack.getItem() instanceof MigArmorPlateItem) {
            return;
        }
        ArmorPlateData plate = stack.get(MigRegistriesNeo.ARMOR_PLATE.get());
        if (plate == null) {
            return;
        }
        ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plate.plateId()).orElse(null);
        String label = spec != null ? ("NIJ " + spec.level().name()) : plate.plateId().getPath();
        if (plate.isIntact()) {
            int pct = plate.integrityBp() / 100;
            ChatFormatting color = pct >= 50 ? ChatFormatting.AQUA : ChatFormatting.YELLOW;
            event.getToolTip().add(Component.translatable("tooltip.mig.installed_plate", label, pct).withStyle(color));
        } else {
            event.getToolTip().add(Component.translatable("tooltip.mig.installed_plate_broken", label).withStyle(ChatFormatting.RED));
        }
    }

    private static void onRegisterClientReloadListeners(RegisterClientReloadListenersEvent event) {
        event.registerReloadListener(new MigClientReloadListener());
    }

    private static void onRegisterMenuScreens(RegisterMenuScreensEvent event) {
        event.register(MigRegistriesNeo.GUNSMITH_BENCH_MENU.get(), GunsmithBenchScreen::new);
        event.register(MigRegistriesNeo.MAG_LOADER_MENU.get(), MagLoaderScreen::new);
    }

    private static void drawSlotFrames(GuiGraphics gg, int leftPos, int topPos, Iterable<Slot> slots) {
        for (Slot slot : slots) {
            int sx = leftPos + slot.x - 1;
            int sy = topPos + slot.y - 1;
            gg.fill(sx, sy, sx + 18, sy + 18, 0xFF2B313B);
            gg.renderOutline(sx, sy, 18, 18, 0xFF525A66);
        }
    }

    private static final class GunsmithBenchScreen extends AbstractContainerScreen<GunsmithBenchMenu> {
        GunsmithBenchScreen(GunsmithBenchMenu menu, Inventory inv, Component title) {
            super(menu, inv, title);
            this.imageWidth = 176;
            this.imageHeight = 208;
            this.inventoryLabelY = 114;
        }

        @Override
        protected void init() {
            super.init();
            addBenchButton(84, 17, 29, 13, "mount", GunsmithBenchMenu.BTN_MOUNT);
            addBenchButton(115, 17, 29, 13, "unmount", GunsmithBenchMenu.BTN_UNMOUNT);
            addBenchButton(84, 32, 29, 13, "swap_barrel", GunsmithBenchMenu.BTN_SWAP_BARREL);
            addBenchButton(115, 32, 29, 13, "repair", GunsmithBenchMenu.BTN_REPAIR);
            addBenchButton(84, 47, 29, 13, "clear_fault", GunsmithBenchMenu.BTN_CLEAR_FAULT);
            addBenchButton(115, 47, 29, 13, "assemble", GunsmithBenchMenu.BTN_ASSEMBLE);
            addBenchButton(146, 47, 24, 13, "swap_part", GunsmithBenchMenu.BTN_SWAP_SERVICE_PART);
            addBenchButton(84, 62, 29, 13, "author_dossier", GunsmithBenchMenu.BTN_AUTHOR_DOSSIER);
            addBenchButton(115, 62, 29, 13, "install_plate", GunsmithBenchMenu.BTN_INSTALL_PLATE);
            addBenchButton(146, 62, 24, 13, "remove_plate", GunsmithBenchMenu.BTN_REMOVE_PLATE);
            // Per-slot unmount row
            addBenchButton(8, 77, 25, 13, "unmount_optic", GunsmithBenchMenu.BTN_UNMOUNT_OPTIC);
            addBenchButton(35, 77, 25, 13, "unmount_muzzle", GunsmithBenchMenu.BTN_UNMOUNT_MUZZLE);
            addBenchButton(62, 77, 25, 13, "unmount_underbarrel", GunsmithBenchMenu.BTN_UNMOUNT_UNDERBARREL);
            addBenchButton(89, 77, 25, 13, "unmount_magazine", GunsmithBenchMenu.BTN_UNMOUNT_MAGAZINE);
            addBenchButton(116, 77, 25, 13, "unmount_stock", GunsmithBenchMenu.BTN_UNMOUNT_STOCK);
            addBenchButton(143, 77, 25, 13, "unmount_adapter", GunsmithBenchMenu.BTN_UNMOUNT_ADAPTER);
        }

        private void addBenchButton(int relX, int relY, int w, int h, String idKey, int buttonId) {
            addRenderableWidget(Button.builder(Component.translatable("gui.mig.bench.btn." + idKey), b -> sendMenuAction(buttonId))
                    .bounds(leftPos + relX, topPos + relY, w, h)
                    .tooltip(Tooltip.create(Component.translatable("gui.mig.bench.tip." + idKey)))
                    .build());
        }

        private void sendMenuAction(int buttonId) {
            if (minecraft != null && minecraft.gameMode != null) {
                minecraft.gameMode.handleInventoryButtonClick(menu.containerId, buttonId);
            }
        }

        @Override
        protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
            gg.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xCC1E2228);
            gg.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF5A6270);
            drawSlotFrames(gg, leftPos, topPos, menu.slots);
            // Highlight primary Weapon/Chestplate slot (0) and Output slot (8)
            gg.renderOutline(leftPos + 7, topPos + 17, 18, 18, 0xFF8AA0C0);
            gg.renderOutline(leftPos + 149, topPos + 26, 18, 18, 0xFFD0A850);
        }

        @Override
        protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
            gg.drawString(font, title, titleLabelX, titleLabelY, 0xFFE6EBF2, false);
            gg.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFB8C0CC, false);
            gg.drawString(font, Component.translatable("gui.mig.bench.slot.weapon"), 8, 56, 0xFF8FA0B8, false);
            FaultType diag = menu.diagnosedFault();
            boolean hasItem = menu.getSlot(0).hasItem();
            boolean wornOut = hasItem && menu.isWornOutLocked();
            Component diagText = !hasItem ? Component.translatable("gui.mig.bench.status.ready")
                    : (diag != FaultType.NONE
                    ? Component.translatable("gui.mig.bench.status.fail",
                    Component.translatable("gui.mig.fault." + diag.id()))
                    : (wornOut
                    ? Component.translatable("gui.mig.bench.status.worn_out")
                    : Component.translatable("gui.mig.bench.status.ok")));
            int diagColor = !hasItem ? 0xFF88909C
                    : (diag != FaultType.NONE ? 0xFFE86050
                    : (wornOut ? 0xFFE89040 : 0xFF60D080));
            gg.drawString(font, diagText, 8, 92, diagColor, false);
            if (hasItem) {
                Component wear = Component.translatable("gui.mig.bench.wear",
                        fmtWear(menu.serviceWearPercent(ServicePartSlot.BARREL)),
                        fmtWear(menu.serviceWearPercent(ServicePartSlot.BOLT_CARRIER)),
                        fmtWear(menu.serviceWearPercent(ServicePartSlot.TRIGGER_GROUP)),
                        fmtWear(menu.serviceWearPercent(ServicePartSlot.RECOIL_SPRING)));
                gg.drawString(font, wear, 8, 102, 0xFFAAB8CC, false);
            }
        }

        private static String fmtWear(int pct) {
            return pct < 0 ? "--" : (pct + "%");
        }

        @Override
        public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            super.render(gg, mouseX, mouseY, partialTick);
            renderTooltip(gg, mouseX, mouseY);
        }
    }

    private static final class MagLoaderScreen extends AbstractContainerScreen<MagLoaderMenu> {
        MagLoaderScreen(MagLoaderMenu menu, Inventory inv, Component title) {
            super(menu, inv, title);
        }

        @Override
        protected void renderBg(GuiGraphics gg, float partialTick, int mouseX, int mouseY) {
            gg.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xCC1E2228);
            gg.renderOutline(leftPos, topPos, imageWidth, imageHeight, 0xFF5A6270);
            drawSlotFrames(gg, leftPos, topPos, menu.slots);
            // Loading progress bar between ammo input and output
            int barX = leftPos + 44;
            int barY = topPos + 57;
            int barW = 88;
            int barH = 6;
            gg.fill(barX, barY, barX + barW, barY + barH, 0xFF14181E);
            gg.renderOutline(barX, barY, barW, barH, 0xFF4C5562);
            int fillW = (barW - 2) * menu.progressPercent() / 100;
            if (fillW > 0) {
                gg.fill(barX + 1, barY + 1, barX + 1 + fillW, barY + barH - 1, 0xFF55C878);
            }
        }

        @Override
        protected void renderLabels(GuiGraphics gg, int mouseX, int mouseY) {
            super.renderLabels(gg, mouseX, mouseY);
            gg.drawCenteredString(font, Component.translatable("gui.mig.mag_loader.magazine"), 52, 23, 0xFFB8C0CC);
            gg.drawCenteredString(font, Component.translatable("gui.mig.mag_loader.ammo"), 88, 23, 0xFFB8C0CC);
            gg.drawCenteredString(font, Component.translatable("gui.mig.bench.slot.output"), 124, 23, 0xFFB8C0CC);
            if (menu.progressPercent() > 0) {
                gg.drawString(font, Component.translatable("gui.mig.mag_loader.progress", menu.progressPercent()), 44, 66, 0xFF60D080, false);
            }
        }

        @Override
        public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            super.render(gg, mouseX, mouseY, partialTick);
            renderTooltip(gg, mouseX, mouseY);
        }
    }
}
