package io.github.muxue1230.mig.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFireModePacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SLeanPacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SOpticAdjustPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.neoforge.item.MigWeaponItem;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import org.lwjgl.glfw.GLFW;

/**
 * §7 Zero-conflict keybindings and timed input state machines
 * ({@code 220ms} double-tap {@code R}, {@code 320ms} hold {@code G}, {@code Alt+A/D}, {@code Alt+Scroll}).
 */
public final class MigKeybinds {
    public static final String CATEGORY = "key.categories.mig";

    public static final KeyMapping KEY_FIRE_MODE = new KeyMapping("key.mig.fire_mode", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, CATEGORY);
    public static final KeyMapping KEY_RELOAD = new KeyMapping("key.mig.reload", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, CATEGORY);
    public static final KeyMapping KEY_MAG_OP = new KeyMapping("key.mig.mag_op", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, CATEGORY);
    public static final KeyMapping KEY_INSPECT = new KeyMapping("key.mig.inspect", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, CATEGORY);
    public static final KeyMapping KEY_UNLOAD = new KeyMapping("key.mig.unload", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_U, CATEGORY);
    public static final KeyMapping KEY_OPTIC_MODE = new KeyMapping("key.mig.optic_mode", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Y, CATEGORY);
    public static final KeyMapping KEY_ATTACHMENT_TOGGLE = new KeyMapping("key.mig.attachment_toggle", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, CATEGORY);
    public static final KeyMapping KEY_BRACE = new KeyMapping("key.mig.brace", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_Z, CATEGORY);
    public static final KeyMapping KEY_ZERO_UP = new KeyMapping("key.mig.zero_up", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PAGE_UP, CATEGORY);
    public static final KeyMapping KEY_ZERO_DOWN = new KeyMapping("key.mig.zero_down", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_PAGE_DOWN, CATEGORY);
    public static final KeyMapping KEY_LEAN_LEFT = new KeyMapping("key.mig.lean_left", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    public static final KeyMapping KEY_LEAN_RIGHT = new KeyMapping("key.mig.lean_right", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), CATEGORY);
    public static final KeyMapping KEY_BREATH_HOLD = new KeyMapping("key.mig.breath_hold", KeyConflictContext.IN_GAME, InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_ALT, CATEGORY);

    private static int seqCounter;
    private static boolean lmbHeld;
    private static boolean rDownPrev;
    private static long pendingSingleRMs = -1L;
    private static boolean gDownPrev;
    private static long gPressedAtMs = -1L;
    private static boolean gHoldTriggered;
    private static boolean inspectActive;
    private static int lastHeldSlot = -1;
    private static net.minecraft.world.item.Item lastHeldItem;
    private static boolean prevAltLeanLeft;
    private static boolean prevAltLeanRight;
    private static int lastSentLeanBp;
    private static boolean lastSentAds;
    private static boolean lastSentBrace;

    private MigKeybinds() {}

    public static void resetClientInputState() {
        lmbHeld = false;
        rDownPrev = false;
        pendingSingleRMs = -1L;
        gDownPrev = false;
        gPressedAtMs = -1L;
        gHoldTriggered = false;
        inspectActive = false;
        lastHeldSlot = -1;
        lastHeldItem = null;
        if (prevAltLeanLeft || prevAltLeanRight) {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.options != null) {
                if (prevAltLeanLeft) mc.options.keyLeft.setDown(false);
                if (prevAltLeanRight) mc.options.keyRight.setDown(false);
            }
        }
        prevAltLeanLeft = false;
        prevAltLeanRight = false;
        lastSentLeanBp = 0;
        lastSentAds = false;
        lastSentBrace = false;
    }

    public static void onRegisterKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(KEY_FIRE_MODE);
        event.register(KEY_RELOAD);
        event.register(KEY_MAG_OP);
        event.register(KEY_INSPECT);
        event.register(KEY_UNLOAD);
        event.register(KEY_OPTIC_MODE);
        event.register(KEY_ATTACHMENT_TOGGLE);
        event.register(KEY_BRACE);
        event.register(KEY_ZERO_UP);
        event.register(KEY_ZERO_DOWN);
        event.register(KEY_LEAN_LEFT);
        event.register(KEY_LEAN_RIGHT);
        event.register(KEY_BREATH_HOLD);
    }

    public static void onMouseButtonPre(InputEvent.MouseButton.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof MigWeaponItem)) return;

        if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
            boolean pressed = event.getAction() == GLFW.GLFW_PRESS;
            boolean released = event.getAction() == GLFW.GLFW_RELEASE;
            if (pressed) {
                lmbHeld = true;
                sendFire(mc.player);
            } else if (released) {
                lmbHeld = false;
            }
            event.setCanceled(true);
        } else if (event.getButton() == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
            boolean pressed = event.getAction() == GLFW.GLFW_PRESS;
            boolean released = event.getAction() == GLFW.GLFW_RELEASE;
            if (pressed) {
                MigClientState.setAdsHeld(true);
            } else if (released) {
                MigClientState.setAdsHeld(false);
            }
            event.setCanceled(true);
        }
    }

    public static void onMouseScroll(InputEvent.MouseScrollingEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.screen != null) return;
        if (!(mc.player.getMainHandItem().getItem() instanceof MigWeaponItem)) return;

        if (Screen.hasAltDown() && event.getScrollDeltaY() != 0.0) {
            int delta = event.getScrollDeltaY() > 0.0 ? 1 : -1;
            MigPlatform.network().sendToServer(new C2SOpticAdjustPacket(
                    ++seqCounter, C2SOpticAdjustPacket.OpticOp.ZOOM_DELTA, delta
            ));
            event.setCanceled(true);
        }
    }

    public static void onClientTickPre(ClientTickEvent.Pre event) {
        MigClientState.tickClient();

        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (player == null || mc.screen != null) {
            lmbHeld = false;
            rDownPrev = false;
            pendingSingleRMs = -1L;
            gDownPrev = false;
            gPressedAtMs = -1L;
            gHoldTriggered = false;
            MigClientState.setAdsHeld(false);
            MigClientState.setBreathHoldActive(false);
            if (prevAltLeanLeft || prevAltLeanRight) {
                prevAltLeanLeft = false;
                prevAltLeanRight = false;
                mc.options.keyLeft.setDown(false);
                mc.options.keyRight.setDown(false);
            }
            return;
        }
        ItemStack held = player.getMainHandItem();
        int curSlot = player.getInventory().selected;
        if (curSlot != lastHeldSlot || held.getItem() != lastHeldItem) {
            lastHeldSlot = curSlot;
            lastHeldItem = held.getItem();
            pendingSingleRMs = -1L;
            gPressedAtMs = -1L;
            gHoldTriggered = false;
            rDownPrev = false;
            gDownPrev = false;
            inspectActive = false;
            lmbHeld = false;
        }
        if (!(held.getItem() instanceof MigWeaponItem)) {
            lmbHeld = false;
            MigClientState.setAdsHeld(false);
            MigClientState.setBreathHoldActive(false);
            MigClientState.setBraceActive(false);
            MigClientState.setLeanTargetBp(0);
            if (prevAltLeanLeft || prevAltLeanRight) {
                long win = mc.getWindow().getWindow();
                if (prevAltLeanLeft) mc.options.keyLeft.setDown(InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A));
                if (prevAltLeanRight) mc.options.keyRight.setDown(InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D));
                prevAltLeanLeft = false;
                prevAltLeanRight = false;
            }
            if (lastSentLeanBp != 0 || lastSentAds || lastSentBrace) {
                lastSentLeanBp = 0;
                lastSentAds = false;
                lastSentBrace = false;
                MigPlatform.network().sendToServer(new C2SLeanPacket(0, false, false));
            }
            inspectActive = false;
            return;
        }

        long now = System.currentTimeMillis();
        long win = mc.getWindow().getWindow();
        boolean altDown = InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_ALT)
                || InputConstants.isKeyDown(win, GLFW.GLFW_KEY_RIGHT_ALT);

        // Breath-hold (respects rebound KEY_BREATH_HOLD; falls back to Left Alt only when unbound)
        MigClientState.setBreathHoldActive(KEY_BREATH_HOLD.isUnbound()
                ? InputConstants.isKeyDown(win, GLFW.GLFW_KEY_LEFT_ALT)
                : KEY_BREATH_HOLD.isDown());

        // Continuous automatic fire while LMB held in AUTO (do not block on RTT waiting for READY; server enforces cyclic rate)
        WeaponSpec spec = MigClientState.heldWeaponSpec(player);
        WeaponStateData state = MigClientState.effectiveState(player, held);
        boolean autoEligible = state.fsmState() == WeaponFsmState.READY
                || state.fsmState() == WeaponFsmState.FIRING
                || state.fsmState() == WeaponFsmState.CYCLING
                || state.fsmState() == WeaponFsmState.CHAMBERING;
        if (lmbHeld && spec != null && state.fireMode() == FireMode.AUTO && autoEligible) {
            sendFire(player);
        }

        // V: Fire mode
        while (KEY_FIRE_MODE.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SFireModePacket(++seqCounter));
        }

        // B: Attachment / Tac-light / Bipod toggle
        while (KEY_ATTACHMENT_TOGGLE.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SOpticAdjustPacket(
                    ++seqCounter, C2SOpticAdjustPacket.OpticOp.ATTACHMENT_TOGGLE, 1
            ));
        }

        // Y: Thermal / Reticle mode
        while (KEY_OPTIC_MODE.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SOpticAdjustPacket(
                    ++seqCounter, C2SOpticAdjustPacket.OpticOp.THERMAL_OR_RETICLE, 1
            ));
        }

        // PageUp / PageDown: Elevation zeroing
        while (KEY_ZERO_UP.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SOpticAdjustPacket(
                    ++seqCounter, C2SOpticAdjustPacket.OpticOp.ZERO_DELTA, 1
            ));
        }
        while (KEY_ZERO_DOWN.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SOpticAdjustPacket(
                    ++seqCounter, C2SOpticAdjustPacket.OpticOp.ZERO_DELTA, -1
            ));
        }

        // H: Inspect begin/end
        while (KEY_INSPECT.consumeClick()) {
            inspectActive = !inspectActive;
            MigPlatform.network().sendToServer(new C2SClearStepPacket(
                    ++seqCounter,
                    inspectActive ? C2SClearStepPacket.ClearOp.INSPECT_BEGIN : C2SClearStepPacket.ClearOp.INSPECT_END
            ));
        }

        // U: Unload chamber
        while (KEY_UNLOAD.consumeClick()) {
            MigPlatform.network().sendToServer(new C2SClearStepPacket(++seqCounter, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER));
        }

        // Z: Prone / Brace (must be grounded and not sprinting)
        while (KEY_BRACE.consumeClick()) {
            if (MigClientState.isBraceActive()) {
                MigClientState.setBraceActive(false);
            } else if (player.onGround() && !player.isSprinting() && player.getDeltaMovement().horizontalDistanceSqr() < 0.04) {
                MigClientState.setBraceActive(true);
            }
        }
        if (MigClientState.isBraceActive() && (!player.onGround() || player.isSprinting() || player.getDeltaMovement().horizontalDistanceSqr() >= 0.09)) {
            MigClientState.setBraceActive(false);
        }

        // Registered KEY_RELOAD / 220ms double-tap / Alt+KEY_RELOAD
        boolean rDown = KEY_RELOAD.isDown();
        while (KEY_RELOAD.consumeClick()) {
            // Drain click counter so edge detection below drives timed tap/double-tap cleanly
        }
        if (rDown && !rDownPrev) {
            if (altDown) {
                pendingSingleRMs = -1L;
                MigPlatform.network().sendToServer(new C2SReloadPacket(++seqCounter, C2SReloadPacket.ReloadOp.BOLT_LOCK));
            } else if (state.fsmState() == WeaponFsmState.FAULTED) {
                // Plain R sends TAC_RELOAD (clears Level 1 MISFIRE and fails Level 2/3)
                pendingSingleRMs = -1L;
                MigPlatform.network().sendToServer(new C2SReloadPacket(++seqCounter, C2SReloadPacket.ReloadOp.TAC_RELOAD));
            } else if (state.fsmState() == WeaponFsmState.CLEARING_STAGE_2) {
                // Stage 3 of DOUBLE_FEED clearance
                pendingSingleRMs = -1L;
                MigPlatform.network().sendToServer(new C2SClearStepPacket(++seqCounter, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR));
            } else if (pendingSingleRMs >= 0 && (now - pendingSingleRMs) <= MigConstants.DOUBLE_TAP_R_MS) {
                pendingSingleRMs = -1L;
                MigPlatform.network().sendToServer(new C2SReloadPacket(++seqCounter, C2SReloadPacket.ReloadOp.SPEED_RELOAD));
            } else {
                pendingSingleRMs = now;
            }
        }
        if (pendingSingleRMs >= 0 && (now - pendingSingleRMs) > MigConstants.DOUBLE_TAP_R_MS) {
            pendingSingleRMs = -1L;
            MigPlatform.network().sendToServer(new C2SReloadPacket(++seqCounter, C2SReloadPacket.ReloadOp.TAC_RELOAD));
        }
        rDownPrev = rDown;

        // Registered KEY_MAG_OP / 320ms hold / Alt+KEY_MAG_OP
        boolean gDown = KEY_MAG_OP.isDown();
        while (KEY_MAG_OP.consumeClick()) {
            // Drain click counter so hold/tap detection below handles timing cleanly
        }
        if (gDown && !gDownPrev) {
            if (altDown) {
                gPressedAtMs = -1L;
                gHoldTriggered = true;
                MigPlatform.network().sendToServer(new C2SMagOpPacket(++seqCounter, C2SMagOpPacket.MagOp.EJECT_MAG));
            } else {
                gPressedAtMs = now;
                gHoldTriggered = false;
            }
        } else if (gDown && !gHoldTriggered && gPressedAtMs >= 0 && (now - gPressedAtMs) >= MigConstants.HOLD_G_MS) {
            gHoldTriggered = true;
            MigPlatform.network().sendToServer(new C2SMagOpPacket(++seqCounter, C2SMagOpPacket.MagOp.MAG_CHECK));
        } else if (!gDown && gDownPrev) {
            if (!gHoldTriggered && gPressedAtMs >= 0) {
                MigPlatform.network().sendToServer(new C2SMagOpPacket(++seqCounter, C2SMagOpPacket.MagOp.STRIP_OR_INSERT));
            }
            gPressedAtMs = -1L;
            gHoldTriggered = false;
        }
        gDownPrev = gDown;

        // Alt+A / Alt+D (or explicit lean bindings): Lean ±10000 bp (±0.42m), suppressing vanilla strafe only while active
        boolean altLeanLeft = altDown && InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A);
        boolean altLeanRight = altDown && InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D);
        if (altLeanLeft) {
            mc.options.keyLeft.setDown(false);
            while (mc.options.keyLeft.consumeClick()) {}
        } else if (prevAltLeanLeft) {
            mc.options.keyLeft.setDown(InputConstants.isKeyDown(win, GLFW.GLFW_KEY_A));
        }
        if (altLeanRight) {
            mc.options.keyRight.setDown(false);
            while (mc.options.keyRight.consumeClick()) {}
        } else if (prevAltLeanRight) {
            mc.options.keyRight.setDown(InputConstants.isKeyDown(win, GLFW.GLFW_KEY_D));
        }
        prevAltLeanLeft = altLeanLeft;
        prevAltLeanRight = altLeanRight;
        boolean leanLeft = altLeanLeft || KEY_LEAN_LEFT.isDown();
        boolean leanRight = altLeanRight || KEY_LEAN_RIGHT.isDown();
        int targetLean = (leanRight ? MigConstants.BP_ONE : 0) - (leanLeft ? MigConstants.BP_ONE : 0);
        MigClientState.setLeanTargetBp(targetLean);

        boolean ads = MigClientState.isAdsHeld();
        boolean brace = MigClientState.isBraceActive();
        if (targetLean != lastSentLeanBp || ads != lastSentAds || brace != lastSentBrace) {
            lastSentLeanBp = targetLean;
            lastSentAds = ads;
            lastSentBrace = brace;
            MigPlatform.network().sendToServer(new C2SLeanPacket(targetLean, brace, ads));
        }
    }

    private static void sendFire(Player player) {
        int yaw001 = (int) Math.round(Math.toRadians(player.getYRot()) * MigConstants.RADIAN_001_MRAD);
        int pitch001 = (int) Math.round(Math.toRadians(-player.getXRot()) * MigConstants.RADIAN_001_MRAD);
        MigPlatform.network().sendToServer(new C2SFirePacket(
                ++seqCounter,
                yaw001,
                pitch001,
                MigClientState.smoothedLeanBp(),
                MigClientState.isBreathHoldActive()
        ));
    }
}
