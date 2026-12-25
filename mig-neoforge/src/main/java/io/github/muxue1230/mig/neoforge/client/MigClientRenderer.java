package io.github.muxue1230.mig.neoforge.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.neoforge.server.MigServerWeaponHandler;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.pose.PoseEvaluator;
import io.github.muxue1230.mig.pose.ads.AdsSolver;
import io.github.muxue1230.mig.pose.hierarchy.BoneNode;
import io.github.muxue1230.mig.pose.hierarchy.PartHierarchy;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.lean.LeanKinematics;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RenderGuiLayerEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Client rendering hooks for:
 * <ul>
 *     <li>3rd-person {@link HumanoidModel.ArmPose} two-handed/pistol pose</li>
 *     <li>1st-person multi-part {@link BakedModel} bone hierarchy via {@link PoseEvaluator}</li>
 *     <li>ADS magnification FOV &amp; anti-clipped {@code 18°} lean camera roll</li>
 *     <li>Stencil eye-relief scope mask + optional config-gated PiP FBO ({@code PAS-13} thermal &amp; reticles)</li>
 *     <li>Client tracer streaks &amp; tactical device beam</li>
 * </ul>
 */
public final class MigClientRenderer {
    private static final ResourceLocation RETICLE_REFLEX = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_reflex.png");
    private static final ResourceLocation RETICLE_HOLO = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_holo.png");
    private static final ResourceLocation RETICLE_PRISM = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_prism.png");
    private static final ResourceLocation RETICLE_LPVO = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_lpvo.png");
    private static final ResourceLocation RETICLE_MIL_DOT = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_mil_dot.png");
    private static final ResourceLocation RETICLE_BDC = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_bdc.png");
    private static final ResourceLocation RETICLE_THERMAL = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "textures/gui/reticle_thermal.png");

    private static final Map<Item, BakedModel> ORIGINAL_WEAPON_MODELS = new ConcurrentHashMap<>();
    private static @Nullable TextureTarget pipFbo;
    private static int pipFboSize;

    private MigClientRenderer() {}

    public static void destroyPipFbo() {
        if (pipFbo != null) {
            pipFbo.destroyBuffers();
            pipFbo = null;
            pipFboSize = 0;
        }
    }

    public static void onModifyBakingResult(ModelEvent.ModifyBakingResult event) {
        ORIGINAL_WEAPON_MODELS.clear();
        Map<ModelResourceLocation, BakedModel> models = event.getModels();
        for (var holder : MigRegistriesNeo.weaponItems()) {
            MigWeaponItem weaponItem = holder.get();
            ResourceLocation key = BuiltInRegistries.ITEM.getKey(weaponItem);
            ModelResourceLocation mrl = ModelResourceLocation.inventory(key);
            BakedModel original = models.get(mrl);
            if (original != null) {
                ORIGINAL_WEAPON_MODELS.put(weaponItem, original);
                models.put(mrl, new BakedModelWrapper<>(original) {
                    @Override
                    public boolean isCustomRenderer() {
                        return true;
                    }
                });
            }
        }
    }

    public static void onRegisterClientExtensions(RegisterClientExtensionsEvent event) {
        MigWeaponItem[] weapons = MigRegistriesNeo.weaponItems().stream()
                .map(holder -> holder.get())
                .toArray(MigWeaponItem[]::new);
        IClientItemExtensions ext = new IClientItemExtensions() {
            private @Nullable MigWeaponRenderer renderer;

            @Override
            public BlockEntityWithoutLevelRenderer getCustomRenderer() {
                if (renderer == null) {
                    renderer = new MigWeaponRenderer(Minecraft.getInstance());
                }
                return renderer;
            }

            @Override
            public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
                if (!(stack.getItem() instanceof MigWeaponItem wi)) {
                    return HumanoidModel.ArmPose.ITEM;
                }
                WeaponSpec spec = MigCanonicalCatalog.findWeapon(wi.weaponId()).orElse(null);
                WeaponStateData state = MigClientState.effectiveState(entity, stack);
                boolean ads = entity == Minecraft.getInstance().player && MigClientState.adsProgress() > 0.25f;
                if (spec != null && spec.barrelMm() <= 160 && !ads) {
                    return HumanoidModel.ArmPose.ITEM;
                }
                return switch (state.fsmState()) {
                    case RELOADING_TAC, RELOADING_DRY, CLEARING_STAGE_1, CLEARING_STAGE_2 -> HumanoidModel.ArmPose.CROSSBOW_CHARGE;
                    default -> HumanoidModel.ArmPose.BOW_AND_ARROW;
                };
            }
        };
        event.registerItem(ext, weapons);
    }

    public static void onRenderHand(RenderHandEvent event) {
        // PoseEvaluator drives BoneNode.RECEIVER (align + lean + spring) inside MigWeaponRenderer.renderByItem;
        // do not apply duplicate receiver transforms here.
    }

    public static void onComputeFov(ViewportEvent.ComputeFov event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem)) return;

        // Avoid PiP double-zoom (mag^2): when PiP scope crop is active on a mounted optic, keep outer world at true 1x FOV.
        if (MigClientConfig.ENABLE_PIP_SCOPE.get()) {
            AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
            if (attach.get(AttachmentSlot.OPTIC) != null) {
                return;
            }
        }
        AdsSolver.AdsResult ads = solveCurrentAds(player, held, (float) event.getFOV());
        if (ads.smoothAds() > 0.005f) {
            event.setFOV(ads.effectiveFovDeg());
        }
    }

    public static void onComputeCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null) return;
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem)) return;

        AdsSolver.AdsResult ads = solveCurrentAds(player, held, 70.0f);
        if (Math.abs(ads.cameraLeanRollDeg()) > 0.05f) {
            event.setRoll(event.getRoll() + ads.cameraLeanRollDeg());
        }
        float recPitch = MigClientState.cameraRecoilPitchDeg();
        float recYaw = MigClientState.cameraRecoilYawDeg();
        if (Math.abs(recPitch) > 0.005f) {
            event.setPitch(event.getPitch() - recPitch);
        }
        if (Math.abs(recYaw) > 0.005f) {
            event.setYaw(event.getYaw() + recYaw);
        }
    }

    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;

        List<MigClientState.TracerSegment> tracers = MigClientState.snapshotActiveTracers();
        boolean drawTacBeam = false;
        boolean tacIsLaser = false;
        Vec3 tacStart = Vec3.ZERO;
        Vec3 tacEnd = Vec3.ZERO;
        if (mc.player != null) {
            ItemStack held = mc.player.getMainHandItem();
            if (held.getItem() instanceof MigWeaponItem) {
                AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
                ResourceLocation underId = attach.get(AttachmentSlot.UNDERBARREL);
                if (attach.tacticalDeviceActive() && underId != null) {
                    boolean isTac = MigCanonicalCatalog.findPart(underId)
                            .map(io.github.muxue1230.mig.api.spec.PartSpec::tacticalDevice)
                            .orElse(false);
                    if (isTac) {
                        drawTacBeam = true;
                        tacIsLaser = underId.getPath().contains("laser");
                        Vec3 eye = mc.player.getEyePosition(event.getPartialTick().getGameTimeDeltaPartialTick(true));
                        Vec3 look = mc.player.getViewVector(event.getPartialTick().getGameTimeDeltaPartialTick(true));
                        tacStart = eye.add(look.scale(0.55)).add(0.0, -0.10, 0.0);
                        tacEnd = eye.add(look.scale(tacIsLaser ? 28.0 : 16.0));
                    }
                }
            }
        }
        if (tracers.isEmpty() && !drawTacBeam) {
            return;
        }

        Vec3 cam = event.getCamera().getPosition();
        PoseStack pose = event.getPoseStack();
        pose.pushPose();
        pose.translate(-cam.x, -cam.y, -cam.z);
        MultiBufferSource.BufferSource buf = mc.renderBuffers().bufferSource();
        VertexConsumer vc = buf.getBuffer(RenderType.lines());
        Matrix4f mat = pose.last().pose();

        for (MigClientState.TracerSegment seg : tracers) {
            float dx = (float) (seg.x2() - seg.x1());
            float dy = (float) (seg.y2() - seg.y1());
            float dz = (float) (seg.z2() - seg.z1());
            float len = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            float nx = dx / len;
            float ny = dy / len;
            float nz = dz / len;
            vc.addVertex(mat, (float) seg.x1(), (float) seg.y1(), (float) seg.z1())
                    .setColor(255, 195, 75, 220)
                    .setNormal(nx, ny, nz);
            vc.addVertex(mat, (float) seg.x2(), (float) seg.y2(), (float) seg.z2())
                    .setColor(255, 110, 25, 255)
                    .setNormal(nx, ny, nz);
        }

        if (drawTacBeam) {
            float dx = (float) (tacEnd.x - tacStart.x);
            float dy = (float) (tacEnd.y - tacStart.y);
            float dz = (float) (tacEnd.z - tacStart.z);
            float len = Math.max(0.001f, (float) Math.sqrt(dx * dx + dy * dy + dz * dz));
            int r = tacIsLaser ? 80 : 255;
            int g = tacIsLaser ? 255 : 248;
            int b = tacIsLaser ? 120 : 220;
            int a0 = tacIsLaser ? 175 : 85;
            vc.addVertex(mat, (float) tacStart.x, (float) tacStart.y, (float) tacStart.z)
                    .setColor(r, g, b, a0)
                    .setNormal(dx / len, dy / len, dz / len);
            vc.addVertex(mat, (float) tacEnd.x, (float) tacEnd.y, (float) tacEnd.z)
                    .setColor(r, g, b, 15)
                    .setNormal(dx / len, dy / len, dz / len);
        }

        buf.endBatch(RenderType.lines());
        pose.popPose();
    }

    public static void onRenderGuiPost(RenderGuiLayerEvent.Post event) {
        if (!VanillaGuiLayers.CROSSHAIR.equals(event.getName())) return;
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.options.hideGui || mc.screen != null || mc.options.getCameraType() != CameraType.FIRST_PERSON) {
            return;
        }
        ItemStack held = player.getMainHandItem();
        if (!(held.getItem() instanceof MigWeaponItem)) {
            if (!MigClientConfig.ENABLE_PIP_SCOPE.get()) {
                destroyPipFbo();
            }
            return;
        }

        AdsSolver.AdsResult ads = solveCurrentAds(player, held, 70.0f);
        if (ads.smoothAds() <= 0.15f) return;

        AttachmentsData attach = held.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ResourceLocation opticId = attach.get(AttachmentSlot.OPTIC);
        OpticSpec optic = opticId != null ? MigCanonicalCatalog.findOptic(opticId).orElse(null) : null;
        if (optic == null) return;

        OpticStateData opticState = held.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT);
        GuiGraphics gg = event.getGuiGraphics();
        int w = mc.getWindow().getGuiScaledWidth();
        int h = mc.getWindow().getGuiScaledHeight();
        int cx = w / 2;
        int cy = h / 2;
        int radius = Math.max(24, Math.round(Math.min(w, h) * ads.stencilMaskRadius()));

        boolean pipActive = false;
        if (MigClientConfig.ENABLE_PIP_SCOPE.get()) {
            ensurePipFbo(MigClientConfig.PIP_RESOLUTION.get());
            pipActive = blitMainCenterToPipFbo(mc, ads.magnification());
        } else {
            destroyPipFbo();
        }

        ResourceLocation reticleTex = selectReticleTexture(optic, ads.thermalActive());
        renderEyeReliefMaskAndReticle(gg, w, h, cx, cy, radius, ads, opticState, reticleTex, pipActive);
    }

    private static void renderEyeReliefMaskAndReticle(
            GuiGraphics gg,
            int w,
            int h,
            int cx,
            int cy,
            int radius,
            AdsSolver.AdsResult ads,
            OpticStateData opticState,
            ResourceLocation reticleTex,
            boolean pipActive
    ) {
        int r2 = radius * radius;
        int outerAlpha = 0xCC050709;
        gg.flush();

        // Stencil is enabled during FMLClientSetupEvent; fall back gracefully if unavailable (e.g. shader FBOs).
        boolean stencilReady = GL11.glGetInteger(GL11.GL_STENCIL_BITS) > 0;
        if (stencilReady) {
            GL11.glEnable(GL11.GL_STENCIL_TEST);
            GL11.glStencilMask(0xFF);
            GL11.glClearStencil(0);
            GL11.glClear(GL11.GL_STENCIL_BUFFER_BIT);
            GL11.glStencilFunc(GL11.GL_ALWAYS, 1, 0xFF);
            GL11.glStencilOp(GL11.GL_KEEP, GL11.GL_KEEP, GL11.GL_REPLACE);

            // Stamp stencil value 1 inside circular scope aperture without writing color
            RenderSystem.colorMask(false, false, false, false);
            for (int dy = -radius; dy <= radius; dy += 2) {
                int y = cy + dy;
                if (y < 0 || y >= h) continue;
                int dx = (int) Math.sqrt(Math.max(0, r2 - dy * dy));
                gg.fill(Math.max(0, cx - dx), y, Math.min(w, cx + dx), Math.min(h, y + 2), 0xFFFFFFFF);
            }
            gg.flush();
            RenderSystem.colorMask(true, true, true, true);

            // Lock stencil writes; draw outer scope housing vignette where stencil != 1
            GL11.glStencilMask(0x00);
            GL11.glStencilFunc(GL11.GL_NOTEQUAL, 1, 0xFF);
            gg.fill(0, 0, w, h, outerAlpha);
            gg.flush();

            // Interior pass: strictly clipped to stencil == 1
            GL11.glStencilFunc(GL11.GL_EQUAL, 1, 0xFF);
        } else {
            // No stencil: the (square) PiP quad must be drawn BEFORE the circular outer mask, otherwise it
            // would paint over the rounded black corners and turn the scope into a square window.
            if (pipActive && pipFbo != null) {
                blitPipTexture(gg, cx - radius, cy - radius, cx + radius, cy + radius, pipFbo.getColorTextureId());
                gg.flush();
            }
            int left = Math.max(0, cx - radius);
            int right = Math.min(w, cx + radius);
            int top = Math.max(0, cy - radius);
            int bottom = Math.min(h, cy + radius);
            gg.fill(0, 0, w, top, outerAlpha);
            gg.fill(0, bottom, w, h, outerAlpha);
            gg.fill(0, top, left, bottom, outerAlpha);
            gg.fill(right, top, w, bottom, outerAlpha);

            for (int dy = -radius; dy <= radius; dy += 2) {
                int y = cy + dy;
                if (y < 0 || y >= h) continue;
                int dx = (int) Math.sqrt(Math.max(0, r2 - dy * dy));
                if (cx - dx > left) {
                    gg.fill(left, y, cx - dx, Math.min(h, y + 2), outerAlpha);
                }
                if (cx + dx < right) {
                    gg.fill(cx + dx, y, right, Math.min(h, y + 2), outerAlpha);
                }
            }
            gg.flush();
        }

        if (stencilReady && pipActive && pipFbo != null) {
            blitPipTexture(gg, cx - radius, cy - radius, cx + radius, cy + radius, pipFbo.getColorTextureId());
            gg.flush();
        }

        if (ads.thermalActive()) {
            gg.fill(cx - radius, cy - radius, cx + radius, cy + radius, 0x3820A040);
            gg.flush();
        }

        // Optic reticle scaled to circular eye-relief aperture and reticleBrightness (0..10)
        int retSize = Math.max(32, Math.round(radius * 1.45f));
        int brightness = Math.max(0, Math.min(10, opticState.reticleBrightness()));
        float brightScale = 0.25f + 0.075f * brightness;
        float alpha = Math.min(1.0f, (0.35f + 0.065f * brightness) * ads.smoothAds());
        RenderSystem.enableBlend();
        if (ads.thermalActive()) {
            RenderSystem.setShaderColor(0.35f * brightScale, 1.0f * brightScale, 0.45f * brightScale, alpha);
        } else {
            RenderSystem.setShaderColor(brightScale, brightScale, brightScale, alpha);
        }
        gg.blit(reticleTex, cx - retSize / 2, cy - retSize / 2, retSize, retSize, 0f, 0f, 64, 64, 64, 64);
        gg.flush();
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        RenderSystem.disableBlend();

        if (stencilReady) {
            GL11.glStencilMask(0xFF);
            GL11.glStencilFunc(GL11.GL_ALWAYS, 0, 0xFF);
            GL11.glDisable(GL11.GL_STENCIL_TEST);
        }
    }

    private static boolean blitMainCenterToPipFbo(Minecraft mc, float magnification) {
        if (pipFbo == null) return false;
        RenderTarget mainTarget = mc.getMainRenderTarget();
        if (mainTarget.width <= 0 || mainTarget.height <= 0) {
            return false;
        }
        float zoom = Math.max(1.0f, magnification);
        int cropSize = Math.max(16, Math.round(Math.min(mainTarget.width, mainTarget.height) / zoom));
        int sx0 = Math.max(0, (mainTarget.width - cropSize) / 2);
        int sy0 = Math.max(0, (mainTarget.height - cropSize) / 2);
        int sx1 = Math.min(mainTarget.width, sx0 + cropSize);
        int sy1 = Math.min(mainTarget.height, sy0 + cropSize);

        GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, mainTarget.frameBufferId);
        GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, pipFbo.frameBufferId);
        GL30.glBlitFramebuffer(sx0, sy0, sx1, sy1, 0, 0, pipFbo.width, pipFbo.height,
                GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        mainTarget.bindWrite(false);
        return true;
    }

    private static void blitPipTexture(GuiGraphics gg, int x0, int y0, int x1, int y1, int texId) {
        RenderSystem.setShader(GameRenderer::getPositionTexShader);
        RenderSystem.setShaderTexture(0, texId);
        RenderSystem.setShaderColor(1.0f, 1.0f, 1.0f, 1.0f);
        Matrix4f mat = gg.pose().last().pose();
        BufferBuilder bb = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        bb.addVertex(mat, x0, y0, 0f).setUv(0f, 1f);
        bb.addVertex(mat, x0, y1, 0f).setUv(0f, 0f);
        bb.addVertex(mat, x1, y1, 0f).setUv(1f, 0f);
        bb.addVertex(mat, x1, y0, 0f).setUv(1f, 1f);
        BufferUploader.drawWithShader(bb.buildOrThrow());
    }

    private static void ensurePipFbo(int size) {
        if (pipFbo == null || pipFboSize != size) {
            if (pipFbo != null) {
                pipFbo.destroyBuffers();
            }
            pipFbo = new TextureTarget(size, size, true, Minecraft.ON_OSX);
            pipFboSize = size;
        }
    }

    private static ResourceLocation selectReticleTexture(OpticSpec optic, boolean thermal) {
        if (thermal || optic.thermal()) return RETICLE_THERMAL;
        String path = optic.id().getPath();
        if (path.contains("su231")) return RETICLE_HOLO;
        if (path.contains("prism")) return RETICLE_PRISM;
        if (path.contains("lpvo")) return RETICLE_LPVO;
        if (path.contains("pso1")) return RETICLE_BDC;
        if (path.contains("sniper") || path.contains("ffp_5_25")) return RETICLE_MIL_DOT;
        return RETICLE_REFLEX;
    }

    private static AdsSolver.AdsInput solveCurrentAdsInput(Player player, ItemStack stack, float baseFov) {
        WeaponSpec weapon = stack.getItem() instanceof MigWeaponItem wi
                ? MigCanonicalCatalog.findWeapon(wi.weaponId()).orElse(null)
                : null;
        AttachmentsData attach = stack.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ResourceLocation opticId = attach.get(AttachmentSlot.OPTIC);
        OpticSpec optic = opticId != null ? MigCanonicalCatalog.findOptic(opticId).orElse(null) : null;
        OpticStateData opticState = stack.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT);

        int yaw001 = (int) Math.round(Math.toRadians(player.getYRot()) * MigConstants.RADIAN_001_MRAD);
        int smoothedLean = MigClientState.smoothedLeanBp();
        long wallDistUm = smoothedLean == 0
                ? 2_000_000L
                : MigServerWeaponHandler.computeSphereWallDistanceUm(
                player.level(), player.getEyePosition(), yaw001, Integer.signum(smoothedLean)
        );
        LeanKinematics.LeanPose lean = LeanKinematics.solveFromCenterWallDistance(
                0L, 0L, 0L, yaw001, smoothedLean, wallDistUm
        );
        return AdsSolver.AdsInput.of(
                weapon, optic, opticState, lean,
                MigClientState.adsProgress(), baseFov, MigClientState.isBreathHoldActive()
        );
    }

    private static AdsSolver.AdsResult solveCurrentAds(Player player, ItemStack stack, float baseFov) {
        AttachmentsData attach = stack.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        int swayModBp = MigCanonicalCatalog.aggregateModifiers(attach).swayModBp();
        return AdsSolver.solve(solveCurrentAdsInput(player, stack, baseFov), swayModBp);
    }

    /**
     * Multi-part {@link BakedModel} renderer transforming {@link PartHierarchy} bones via {@link PoseEvaluator}.
     */
    private static final class MigWeaponRenderer extends BlockEntityWithoutLevelRenderer {
        private final Minecraft mc;

        MigWeaponRenderer(Minecraft mc) {
            super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
            this.mc = mc;
        }

        @Override
        public void renderByItem(
                ItemStack stack,
                ItemDisplayContext displayContext,
                PoseStack poseStack,
                MultiBufferSource buffer,
                int packedLight,
                int packedOverlay
        ) {
            if (!(stack.getItem() instanceof MigWeaponItem weaponItem)) return;
            BakedModel originalModel = ORIGINAL_WEAPON_MODELS.get(weaponItem);
            if (originalModel == null) return;

            WeaponSpec weapon = MigCanonicalCatalog.findWeapon(weaponItem.weaponId()).orElse(null);
            Player player = mc.player;
            AttachmentsData attach = stack.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);

            // Pose solving (incl. lean sphere sweep vs. world collisions) is only consumed in first person;
            // GUI / inventory / ground / third-person contexts draw the static model and skip it entirely.
            PoseEvaluator.EvaluatedPose evaluated = null;
            if (displayContext == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND) {
                WeaponStateData state = player != null
                        ? MigClientState.effectiveState(player, stack)
                        : stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
                int boltBp = player != null ? MigClientState.effectiveBoltOffsetBp(player, stack) : 0;
                ResourceLocation opticId = attach.get(AttachmentSlot.OPTIC);
                OpticSpec fallbackOptic = opticId != null ? MigCanonicalCatalog.findOptic(opticId).orElse(null) : null;
                AdsSolver.AdsInput adsInput = player != null
                        ? solveCurrentAdsInput(player, stack, 70.0f)
                        : AdsSolver.AdsInput.of(
                        weapon, fallbackOptic,
                        stack.getOrDefault(MigRegistriesNeo.OPTIC_STATE.get(), OpticStateData.DEFAULT),
                        LeanKinematics.solveFromCenterWallDistance(0, 0, 0, 0, 0, 2_000_000L),
                        0f, 70f, false
                );
                float norm = MigClientState.stateTimeNorm(weapon, state.fsmState());
                evaluated = PoseEvaluator.evaluate(
                        weapon, state, boltBp,
                        norm, norm,
                        MigClientState.spring(), adsInput
                );
            }

            ItemRenderer itemRenderer = mc.getItemRenderer();
            VertexConsumer vc = ItemRenderer.getFoilBufferDirect(buffer, RenderType.cutout(), true, stack.hasFoil());

            poseStack.pushPose();
            // Receiver bone root
            renderBoneModel(poseStack, vc, packedLight, packedOverlay, itemRenderer, originalModel, stack,
                    evaluated, BoneNode.RECEIVER, displayContext);

            // Attached parts rendered at per-weapon/slot anchors; apply first-person pose bone transforms ONLY in 1st-person
            if (displayContext != ItemDisplayContext.GUI) {
                float[] optOff = anchorOffsetFor(weapon, AttachmentSlot.OPTIC);
                float[] muzOff = anchorOffsetFor(weapon, AttachmentSlot.MUZZLE);
                float[] undOff = anchorOffsetFor(weapon, AttachmentSlot.UNDERBARREL);
                float[] magOff = anchorOffsetFor(weapon, AttachmentSlot.MAGAZINE);
                float[] stkOff = anchorOffsetFor(weapon, AttachmentSlot.STOCK);
                float[] adpOff = anchorOffsetFor(weapon, AttachmentSlot.RAIL_ADAPTER);
                float attScale = weapon != null && weapon.barrelMm() <= 160 ? 0.24f : 0.32f;

                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.OPTIC, attach.get(AttachmentSlot.OPTIC), optOff[0], optOff[1], optOff[2], attScale, displayContext);
                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.MUZZLE, attach.get(AttachmentSlot.MUZZLE), muzOff[0], muzOff[1], muzOff[2], attScale, displayContext);
                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.UNDERBARREL, attach.get(AttachmentSlot.UNDERBARREL), undOff[0], undOff[1], undOff[2], attScale, displayContext);
                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.MAGAZINE, attach.get(AttachmentSlot.MAGAZINE), magOff[0], magOff[1], magOff[2], attScale, displayContext);
                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.RECEIVER, attach.get(AttachmentSlot.STOCK), stkOff[0], stkOff[1], stkOff[2], attScale, displayContext);
                renderAttachmentBone(poseStack, buffer, packedLight, packedOverlay, itemRenderer, evaluated,
                        BoneNode.OPTIC, attach.get(AttachmentSlot.RAIL_ADAPTER), adpOff[0], adpOff[1], adpOff[2], attScale, displayContext);
            }
            poseStack.popPose();
        }

        private static float[] anchorOffsetFor(@Nullable WeaponSpec weapon, AttachmentSlot slot) {
            if (weapon == null) {
                return switch (slot) {
                    case STOCK -> new float[]{0f, 0f, 0.28f};
                    case RAIL_ADAPTER -> new float[]{0f, -0.02f, 0f};
                    default -> new float[]{0f, 0f, 0f};
                };
            }
            String id = weapon.id().getPath();
            boolean isPistol = weapon.barrelMm() <= 165 && !weapon.fireModes().contains(io.github.muxue1230.mig.api.spec.FireMode.AUTO);
            boolean isBullpup = id.contains("bullpup") || id.equals("weapon_pdw_57") || id.equals("weapon_stg77_bullpup")
                    || id.equals("weapon_m95_127") || id.equals("weapon_asvk_127") || id.equals("weapon_psr_338");
            boolean isDovetail = weapon.railStandards().contains(io.github.muxue1230.mig.api.spec.RailStandard.DOVETAIL);
            float barrelExt = Math.max(-0.10f, Math.min(0.28f, (weapon.barrelMm() - 370) / 1500.0f));
            return switch (slot) {
                case OPTIC -> isDovetail ? new float[]{-0.03f, 0.04f, 0.02f}
                        : isPistol ? new float[]{0f, 0.03f, 0.06f}
                        : new float[]{0f, 0.0f, 0f};
                case MUZZLE -> new float[]{0f, 0f, -barrelExt};
                case UNDERBARREL -> isPistol ? new float[]{0f, -0.04f, 0.04f}
                        : new float[]{0f, -0.02f, -barrelExt * 0.4f};
                case MAGAZINE -> id.equals("weapon_pdw_57") ? new float[]{0f, 0.09f, -0.02f}
                        : isBullpup ? new float[]{0f, -0.02f, 0.16f}
                        : isPistol ? new float[]{0f, -0.06f, 0.06f}
                        : new float[]{0f, 0f, 0f};
                case STOCK -> isBullpup ? new float[]{0f, 0f, 0.18f}
                        : isPistol ? new float[]{0f, -0.02f, 0.16f}
                        : new float[]{0f, 0f, 0.30f};
                case RAIL_ADAPTER -> isDovetail ? new float[]{-0.03f, 0.0f, 0.02f} : new float[]{0f, -0.025f, 0f};
            };
        }

        private void renderBoneModel(
                PoseStack poseStack,
                VertexConsumer vc,
                int packedLight,
                int packedOverlay,
                ItemRenderer itemRenderer,
                BakedModel model,
                ItemStack stack,
                @Nullable PoseEvaluator.EvaluatedPose evaluated,
                String boneName,
                ItemDisplayContext ctx
        ) {
            poseStack.pushPose();
            if (evaluated != null && ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND && evaluated.hierarchy().hasBone(boneName)) {
                // Apply PoseEvaluator transforms in camera-aligned space (-Z forward, +X right, +Y up),
                // then orient the flat 2D sprite leaf forward so recoil/ADS/lean operate on true axes.
                poseStack.translate(0.5f, 0.5f, 0.5f);
                evaluated.hierarchy().applyToPoseStack(poseStack, boneName, evaluated.localBoneTransforms());
                poseStack.translate(0.094f, 0.20f, 0.0625f);
                poseStack.scale(0.85f, 0.85f, 0.85f);
                poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(25.0f));
                poseStack.translate(-0.5f, -0.5f, -0.5f);
            }
            itemRenderer.renderModelLists(model, stack, packedLight, packedOverlay, poseStack, vc);
            poseStack.popPose();
        }

        private void renderAttachmentBone(
                PoseStack poseStack,
                MultiBufferSource buffer,
                int packedLight,
                int packedOverlay,
                ItemRenderer itemRenderer,
                @Nullable PoseEvaluator.EvaluatedPose evaluated,
                String boneName,
                @Nullable ResourceLocation partId,
                float offsetX,
                float offsetY,
                float offsetZ,
                float scale,
                ItemDisplayContext ctx
        ) {
            if (partId == null) return;
            Item partItem = MigPlatform.registries().findItem(partId).orElse(null);
            if (partItem == null) return;
            ItemStack partStack = new ItemStack(partItem, 1);
            BakedModel partModel = itemRenderer.getModel(partStack, null, null, 0);
            poseStack.pushPose();
            poseStack.translate(0.5f, 0.5f, 0.5f);
            boolean firstPerson = evaluated != null && ctx == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
            if (firstPerson && evaluated.hierarchy().hasBone(boneName)) {
                evaluated.hierarchy().applyToPoseStack(poseStack, boneName, evaluated.localBoneTransforms());
                poseStack.translate(0.094f, 0.20f, 0.0625f);
            }
            if (offsetX != 0f || offsetY != 0f || offsetZ != 0f) {
                poseStack.translate(offsetX, offsetY, offsetZ);
            }
            if (firstPerson) {
                poseStack.mulPose(Axis.YP.rotationDegrees(-90.0f));
                poseStack.mulPose(Axis.ZP.rotationDegrees(25.0f));
            }
            poseStack.scale(scale, scale, scale);
            poseStack.translate(-0.5f, -0.5f, -0.5f);
            VertexConsumer vc = ItemRenderer.getFoilBufferDirect(buffer, RenderType.cutout(), true, false);
            itemRenderer.renderModelLists(partModel, partStack, packedLight, packedOverlay, poseStack, vc);
            poseStack.popPose();
        }
    }
}
