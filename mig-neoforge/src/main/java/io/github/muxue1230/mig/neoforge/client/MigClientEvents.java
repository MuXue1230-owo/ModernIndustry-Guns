package io.github.muxue1230.mig.neoforge.client;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.neoforge.menu.GunsmithBenchMenu;
import io.github.muxue1230.mig.neoforge.menu.MagLoaderMenu;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.common.NeoForge;

/**
 * Isolated client-only event registration entry point (only loaded on {@code Dist.CLIENT}).
 */
public final class MigClientEvents {
    private static final ResourceLocation POSE_LISTENER_ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "pose_tracks");

    private MigClientEvents() {}

    public static void init(IEventBus modBus) {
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
            this.imageHeight = 202;
            this.inventoryLabelY = 108;
        }

        @Override
        protected void init() {
            super.init();
            addBenchButton(84, 17, 29, 13, "Mount", GunsmithBenchMenu.BTN_MOUNT);
            addBenchButton(115, 17, 29, 13, "Unmnt", GunsmithBenchMenu.BTN_UNMOUNT);
            addBenchButton(84, 32, 29, 13, "Barrl", GunsmithBenchMenu.BTN_SWAP_BARREL);
            addBenchButton(115, 32, 29, 13, "Repr", GunsmithBenchMenu.BTN_REPAIR);
            addBenchButton(84, 47, 29, 13, "Clear", GunsmithBenchMenu.BTN_CLEAR_FAULT);
            addBenchButton(115, 47, 29, 13, "Craft", GunsmithBenchMenu.BTN_ASSEMBLE);
            addBenchButton(146, 47, 24, 13, "Part", GunsmithBenchMenu.BTN_SWAP_SERVICE_PART);
            addBenchButton(84, 62, 29, 13, "Dossr", GunsmithBenchMenu.BTN_AUTHOR_DOSSIER);
            addBenchButton(115, 62, 29, 13, "Plate", GunsmithBenchMenu.BTN_INSTALL_PLATE);
            addBenchButton(146, 62, 24, 13, "-Plt", GunsmithBenchMenu.BTN_REMOVE_PLATE);
            // Per-slot unmount row
            addBenchButton(8, 77, 25, 13, "Opt", GunsmithBenchMenu.BTN_UNMOUNT_OPTIC);
            addBenchButton(35, 77, 25, 13, "Muz", GunsmithBenchMenu.BTN_UNMOUNT_MUZZLE);
            addBenchButton(62, 77, 25, 13, "Und", GunsmithBenchMenu.BTN_UNMOUNT_UNDERBARREL);
            addBenchButton(89, 77, 25, 13, "Mag", GunsmithBenchMenu.BTN_UNMOUNT_MAGAZINE);
            addBenchButton(116, 77, 25, 13, "Stk", GunsmithBenchMenu.BTN_UNMOUNT_STOCK);
            addBenchButton(143, 77, 25, 13, "Adp", GunsmithBenchMenu.BTN_UNMOUNT_ADAPTER);
        }

        private void addBenchButton(int relX, int relY, int w, int h, String label, int buttonId) {
            addRenderableWidget(Button.builder(Component.literal(label), b -> sendMenuAction(buttonId))
                    .bounds(leftPos + relX, topPos + relY, w, h)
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
            gg.drawString(font, "Wpn/Chst", 8, 56, 0xFF8FA0B8, false);
            FaultType diag = menu.diagnosedFault();
            boolean hasItem = menu.getSlot(0).hasItem();
            String diagText = !hasItem ? "Diag: --"
                    : (diag == FaultType.NONE ? "Diag: OK" : "Diag: " + diag.name());
            int diagColor = !hasItem ? 0xFF88909C : (diag == FaultType.NONE ? 0xFF60D080 : 0xFFE86050);
            gg.drawString(font, diagText, 8, 66, diagColor, false);
            if (hasItem) {
                String wear = "B:" + fmtWear(menu.serviceWearPercent(ServicePartSlot.BARREL))
                        + " G:" + fmtWear(menu.serviceWearPercent(ServicePartSlot.BOLT_CARRIER))
                        + " T:" + fmtWear(menu.serviceWearPercent(ServicePartSlot.TRIGGER_GROUP))
                        + " S:" + fmtWear(menu.serviceWearPercent(ServicePartSlot.RECOIL_SPRING));
                gg.drawString(font, wear, 8, 94, 0xFFAAB8CC, false);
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
        }

        @Override
        public void render(GuiGraphics gg, int mouseX, int mouseY, float partialTick) {
            super.render(gg, mouseX, mouseY, partialTick);
            renderTooltip(gg, mouseX, mouseY);
        }
    }
}
