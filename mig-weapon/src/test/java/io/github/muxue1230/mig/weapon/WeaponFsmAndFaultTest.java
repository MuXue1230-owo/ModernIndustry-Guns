package io.github.muxue1230.mig.weapon;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SClearStepPacket;
import io.github.muxue1230.mig.api.network.C2SFireModePacket;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.network.C2SMagOpPacket;
import io.github.muxue1230.mig.api.network.C2SOpticAdjustPacket;
import io.github.muxue1230.mig.api.network.C2SReloadPacket;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.RailStandard;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.ballistics.InternalBallistics;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.fsm.WeaponFsmEngine;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WeaponFsmAndFaultTest {
    @Test
    void canonicalCatalogHasAllSpecsAndValidatesRails() {
        assertEquals(14, MigCanonicalCatalog.allCalibers().size());
        assertEquals(47, MigCanonicalCatalog.allAmmos().size());
        assertEquals(64, MigCanonicalCatalog.allWeapons().size());
        assertEquals(10, MigCanonicalCatalog.allOptics().size());
        assertEquals(4, MigCanonicalCatalog.allArmorPlates().size());
        assertFalse(MigCanonicalCatalog.allBlockBallistics().isEmpty());

        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        WeaponSpec akm = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_AKM);
        WeaponSpec m9 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M9);

        assertTrue(MigCanonicalCatalog.validateOptic(
                m4a1, MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_LPVO_1_8X24).orElseThrow()
        ).valid());
        assertEquals(
                MigCanonicalCatalog.AttachmentCompatibility.RAIL_INCOMPATIBLE,
                MigCanonicalCatalog.validateOptic(
                        akm, MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_M68_CCO).orElseThrow()
                ).reason()
        );
        assertTrue(MigCanonicalCatalog.validateAttachment(
                akm, AttachmentSlot.OPTIC,
                MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_RAIL_DOVETAIL).orElseThrow()
        ).valid());
        assertEquals(
                MigCanonicalCatalog.AttachmentCompatibility.CALIBER_INCOMPATIBLE,
                MigCanonicalCatalog.validateAttachment(
                        m9, AttachmentSlot.MUZZLE,
                        MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_FLASH_HIDER_556).orElseThrow()
                ).reason()
        );
    }

    @Test
    void allTwelveFsmStatesAreReachable() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        Set<WeaponFsmState> visited = EnumSet.noneOf(WeaponFsmState.class);

        // 1. IDLE
        WeaponStateData state = WeaponStateData.DEFAULT;
        HiddenFaultData fault = HiddenFaultData.NONE;
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 2);
        OpticStateData optic = OpticStateData.DEFAULT;
        AttachmentsData attachments = AttachmentsData.EMPTY;
        visited.add(state.fsmState());

        // 2. CHAMBERING via RACK_OR_CLEAR from IDLE
        WeaponFsmEngine.FsmStepResult r = WeaponFsmEngine.handleClearStep(
                m4a1, state, fault, mag, optic, attachments,
                new C2SClearStepPacket(1, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        state = r.state();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.CHAMBERING, state.fsmState());

        // 3. READY after CHAMBERING ticks finish
        for (int i = 0; i < WeaponFsmEngine.CHAMBER_TICKS; i++) {
            r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, i);
            state = r.state();
            mag = r.magazine();
        }
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.READY, state.fsmState());
        assertEquals(1, mag.count());

        // 4. INSPECTING via INSPECT_BEGIN / INSPECT_END
        r = WeaponFsmEngine.handleClearStep(
                m4a1, state, fault, mag, optic, attachments,
                new C2SClearStepPacket(2, C2SClearStepPacket.ClearOp.INSPECT_BEGIN)
        );
        state = r.state();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.INSPECTING, state.fsmState());
        r = WeaponFsmEngine.handleClearStep(
                m4a1, state, fault, mag, optic, attachments,
                new C2SClearStepPacket(3, C2SClearStepPacket.ClearOp.INSPECT_END)
        );
        state = r.state();
        assertEquals(WeaponFsmState.READY, state.fsmState());

        // 5. RELOADING_TAC from READY with round in chamber
        MagazineStateData freshMag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 1);
        r = WeaponFsmEngine.handleReload(
                m4a1, state, fault, mag, freshMag, optic, attachments,
                new C2SReloadPacket(4, C2SReloadPacket.ReloadOp.TAC_RELOAD), 10L
        );
        state = r.state();
        mag = r.magazine();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.RELOADING_TAC, state.fsmState());
        for (int i = 0; i < WeaponFsmEngine.TAC_RELOAD_TICKS; i++) {
            r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, 11L + i);
            state = r.state();
            mag = r.magazine();
        }
        assertEquals(WeaponFsmState.READY, state.fsmState());

        // 6. FIRING & 7. CYCLING
        r = WeaponFsmEngine.handleFire(
                m4a1, state, fault, mag, optic, attachments,
                new C2SFirePacket(5, 0, 0, 0, false), 40L, 9_999
        );
        state = r.state();
        visited.add(state.fsmState());
        assertTrue(r.shotFired());
        assertEquals(WeaponFsmState.FIRING, state.fsmState());

        r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, 41L);
        state = r.state();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.CYCLING, state.fsmState());

        for (int i = 0; i < 5; i++) {
            r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, 42L + i);
            state = r.state();
            mag = r.magazine();
        }
        assertEquals(WeaponFsmState.READY, state.fsmState());
        assertTrue(mag.isEmpty());

        // 8. BOLT_LOCKED_EMPTY after firing final round with empty mag
        r = WeaponFsmEngine.handleFire(
                m4a1, state, fault, mag, optic, attachments,
                new C2SFirePacket(6, 0, 0, 0, false), 50L, 9_999
        );
        state = r.state();
        for (int i = 0; i < 5; i++) {
            r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, 51L + i);
            state = r.state();
        }
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.BOLT_LOCKED_EMPTY, state.fsmState());

        // 9. RELOADING_DRY from BOLT_LOCKED_EMPTY
        MagazineStateData reloadMag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        r = WeaponFsmEngine.handleReload(
                m4a1, state, fault, mag, reloadMag, optic, attachments,
                new C2SReloadPacket(7, C2SReloadPacket.ReloadOp.SPEED_RELOAD), 60L
        );
        state = r.state();
        mag = r.magazine();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.RELOADING_DRY, state.fsmState());
        for (int i = 0; i < WeaponFsmEngine.DRY_RELOAD_TICKS + WeaponFsmEngine.CHAMBER_TICKS; i++) {
            r = WeaponFsmEngine.tick(m4a1, state, fault, mag, optic, attachments, 61L + i);
            state = r.state();
            mag = r.magazine();
        }
        assertEquals(WeaponFsmState.READY, state.fsmState());

        // 10. FAULTED, 11. CLEARING_STAGE_1, 12. CLEARING_STAGE_2 (via DOUBLE_FEED roll = 10)
        // M4A1 base faults: STOVEPIPE: 7, DOUBLE_FEED: 9 -> roll 10 hits DOUBLE_FEED
        r = WeaponFsmEngine.handleFire(
                m4a1, state, fault, mag, optic, attachments,
                new C2SFirePacket(8, 0, 0, 0, false), 100L, 10
        );
        state = r.state();
        fault = r.hiddenFault();
        mag = r.magazine();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.FAULTED, state.fsmState());
        assertEquals(FaultType.DOUBLE_FEED, fault.faultType());

        r = WeaponFsmEngine.handleReload(
                m4a1, state, fault, mag, null, optic, attachments,
                new C2SReloadPacket(9, C2SReloadPacket.ReloadOp.BOLT_LOCK), 101L
        );
        state = r.state();
        fault = r.hiddenFault();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.CLEARING_STAGE_1, state.fsmState());

        r = WeaponFsmEngine.handleMagOp(
                m4a1, state, fault, mag, null, optic,
                attachments.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30),
                new C2SMagOpPacket(10, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        state = r.state();
        fault = r.hiddenFault();
        visited.add(state.fsmState());
        assertEquals(WeaponFsmState.CLEARING_STAGE_2, state.fsmState());

        assertEquals(EnumSet.allOf(WeaponFsmState.class), visited,
                "All 12 WeaponFsmState values must be reachable");
    }

    @Test
    void doubleFeedRejectsPlainGAndSingleRAndClearsOnlyViaFourStepSequence() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 25);
        WeaponStateData state = new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        HiddenFaultData fault = new HiddenFaultData(FaultType.DOUBLE_FEED, 0, 500L);

        // Plain G MUST FAIL
        WeaponFsmEngine.FsmStepResult plainG = WeaponFsmEngine.handleMagOp(
                m4a1, state, fault, mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SMagOpPacket(1, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        assertFalse(plainG.actionAccepted());
        assertEquals(WeaponFsmState.FAULTED, plainG.state().fsmState());
        assertEquals(0, plainG.hiddenFault().clearanceMask());

        // Single R (TAC_RELOAD) MUST FAIL
        WeaponFsmEngine.FsmStepResult singleR = WeaponFsmEngine.handleReload(
                m4a1, state, fault, mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.TAC_RELOAD), 501L
        );
        assertFalse(singleR.actionAccepted());
        assertEquals(WeaponFsmState.FAULTED, singleR.state().fsmState());
        assertEquals(0, singleR.hiddenFault().clearanceMask());

        // Single RACK_OR_CLEAR MUST FAIL
        WeaponFsmEngine.FsmStepResult singleRack = WeaponFsmEngine.handleClearStep(
                m4a1, state, fault, mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SClearStepPacket(3, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertFalse(singleRack.actionAccepted());
        assertEquals(WeaponFsmState.FAULTED, singleRack.state().fsmState());
        assertEquals(0, singleRack.hiddenFault().clearanceMask());

        // Step 1: Alt+R (BOLT_LOCK) -> CLEARING_STAGE_1
        WeaponFsmEngine.FsmStepResult step1 = WeaponFsmEngine.handleReload(
                m4a1, state, fault, mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(4, C2SReloadPacket.ReloadOp.BOLT_LOCK), 502L
        );
        assertTrue(step1.actionAccepted());
        assertEquals(WeaponFsmState.CLEARING_STAGE_1, step1.state().fsmState());
        assertTrue(step1.state().boltLocked());

        // Step 2: G (STRIP_OR_INSERT) -> CLEARING_STAGE_2 (mount real mag first; anti-dupe!)
        AttachmentsData withMag = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);
        WeaponFsmEngine.FsmStepResult step2 = WeaponFsmEngine.handleMagOp(
                m4a1, step1.state(), step1.hiddenFault(), step1.magazine(), null,
                OpticStateData.DEFAULT, withMag,
                new C2SMagOpPacket(5, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        assertTrue(step2.actionAccepted());
        assertTrue(step2.magazineStripped());
        assertEquals(WeaponFsmState.CLEARING_STAGE_2, step2.state().fsmState());
        assertNull(step2.attachments().get(AttachmentSlot.MAGAZINE));

        // Premature G before RACK_OR_CLEAR MUST FAIL
        WeaponFsmEngine.FsmStepResult prematureG = WeaponFsmEngine.handleMagOp(
                m4a1, step2.state(), step2.hiddenFault(), step2.magazine(), mag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SMagOpPacket(6, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        assertFalse(prematureG.actionAccepted());
        assertEquals(WeaponFsmState.CLEARING_STAGE_2, prematureG.state().fsmState());

        // Step 3: R (RACK_OR_CLEAR) -> clears chamber, stays CLEARING_STAGE_2
        WeaponFsmEngine.FsmStepResult step3 = WeaponFsmEngine.handleClearStep(
                m4a1, step2.state(), step2.hiddenFault(), step2.magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SClearStepPacket(7, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(step3.actionAccepted());
        assertEquals(WeaponFsmState.CLEARING_STAGE_2, step3.state().fsmState());
        assertNull(step3.state().chamberedAmmoId());

        // Step 4: G (STRIP_OR_INSERT) -> READY with HiddenFaultData.NONE
        WeaponFsmEngine.FsmStepResult step4 = WeaponFsmEngine.handleMagOp(
                m4a1, step3.state(), step3.hiddenFault(), step3.magazine(), mag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SMagOpPacket(8, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        assertTrue(step4.actionAccepted());
        assertTrue(step4.magazineInserted());
        assertEquals(WeaponFsmState.READY, step4.state().fsmState());
        assertEquals(HiddenFaultData.NONE, step4.hiddenFault());
        assertFalse(step4.state().boltLocked());
        assertTrue(step4.state().hasChamberedRound());
    }

    @Test
    void levelOneAndTwoFaultsClearViaExpectedOperations() {
        WeaponSpec m9 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M9);
        MagazineStateData mag = MagazineOps.createFilled(m9.caliberId(), 15, MigCanonicalCatalog.AMMO_9X19_FMJ, 10);

        // Level 1 MISFIRE cleared by R (TAC_RELOAD)
        WeaponStateData misfireState = new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_9X19_FMJ,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        WeaponFsmEngine.FsmStepResult clearedL1 = WeaponFsmEngine.handleReload(
                m9, misfireState, new HiddenFaultData(FaultType.MISFIRE, 0, 10L),
                mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(1, C2SReloadPacket.ReloadOp.TAC_RELOAD), 11L
        );
        assertTrue(clearedL1.actionAccepted());
        assertEquals(WeaponFsmState.READY, clearedL1.state().fsmState());
        assertEquals(HiddenFaultData.NONE, clearedL1.hiddenFault());
        assertEquals(9, clearedL1.magazine().count());

        // Level 2 STOVEPIPE fails plain R, clears via Alt+R (BOLT_LOCK) or RACK_OR_CLEAR
        WeaponFsmEngine.FsmStepResult failR = WeaponFsmEngine.handleReload(
                m9, misfireState, new HiddenFaultData(FaultType.STOVEPIPE, 0, 20L),
                mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.TAC_RELOAD), 21L
        );
        assertFalse(failR.actionAccepted());
        assertEquals(WeaponFsmState.FAULTED, failR.state().fsmState());

        WeaponFsmEngine.FsmStepResult clearedL2 = WeaponFsmEngine.handleReload(
                m9, misfireState, new HiddenFaultData(FaultType.STOVEPIPE, 0, 20L),
                mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(3, C2SReloadPacket.ReloadOp.BOLT_LOCK), 22L
        );
        assertTrue(clearedL2.actionAccepted());
        assertEquals(WeaponFsmState.READY, clearedL2.state().fsmState());
        assertEquals(HiddenFaultData.NONE, clearedL2.hiddenFault());

        WeaponFsmEngine.FsmStepResult clearedFtf = WeaponFsmEngine.handleClearStep(
                m9, misfireState, new HiddenFaultData(FaultType.FAILURE_TO_FEED, 0, 30L),
                mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SClearStepPacket(4, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(clearedFtf.actionAccepted());
        assertEquals(WeaponFsmState.READY, clearedFtf.state().fsmState());
        assertEquals(HiddenFaultData.NONE, clearedFtf.hiddenFault());
    }

    @Test
    void hiddenFaultsStrictlyRedactedInSyncPacketAndStreamCodec() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 20);
        WeaponStateData ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                3200, 15, 30, false, 0, 25, FaultType.DOUBLE_FEED
        );

        // 1. S2CWeaponSyncPacket redaction via WeaponFireCoordinator
        WeaponFireCoordinator.FireResolution res = WeaponFireCoordinator.resolveFire(
                42, 0, m4a1, ready, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SFirePacket(1, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 1_000_000L,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP,
                100L, 10, 123L
        );
        assertEquals(WeaponFsmState.FAULTED, res.fsmResult().state().fsmState());
        assertEquals(FaultType.DOUBLE_FEED, res.fsmResult().hiddenFault().faultType());
        assertEquals(WeaponFsmState.FAULTED, res.syncPacket().fsmState());
        assertEquals(FaultType.NONE, res.syncPacket().hiddenFaultRedacted());
        assertTrue(res.syncPacket().boltOffsetBp() > 0);

        // 2. MigDataComponents.WEAPON_STATE_STREAM_CODEC redaction (ItemStack component stream boundary)
        ByteBuf buf = Unpooled.buffer();
        MigDataComponents.WEAPON_STATE_STREAM_CODEC.encode(buf, ready);
        WeaponStateData decoded = MigDataComponents.WEAPON_STATE_STREAM_CODEC.decode(buf);
        assertEquals(FaultType.NONE, decoded.diagnosticFaultTag());
        assertEquals(0, decoded.cookOffTicks());
        assertEquals(3200, decoded.barrelTemp01K());

        // 3. HiddenFaultData MUST NOT have any StreamCodec in MigDataComponents
        for (Field f : MigDataComponents.class.getDeclaredFields()) {
            if (StreamCodec.class.isAssignableFrom(f.getType())) {
                Type generic = f.getGenericType();
                if (generic instanceof ParameterizedType pt) {
                    for (Type arg : pt.getActualTypeArguments()) {
                        assertNotEquals(HiddenFaultData.class, arg,
                                "HiddenFaultData must NEVER have a network StreamCodec: " + f.getName());
                    }
                }
            }
        }
    }

    @Test
    void magazineOpsLifoMixedStackingAndBuckets() {
        AmmoSpec m855 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_556_M855);
        AmmoSpec m856 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_556_M856);
        AmmoSpec m80 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_762X51_M80);

        MagazineStateData mag = MagazineOps.createEmpty(MigCanonicalCatalog.CALIBER_556X45, 10);
        assertEquals(MagazineOps.MagCheckBucket.EMPTY, MagazineOps.checkMagazine(mag).bucket());
        assertThrows(IllegalArgumentException.class, () -> MagazineOps.pushRound(mag, m80));

        // Load 4 ball then 1 tracer on top (LIFO: tracer feeds first)
        MagazineOps.LoadBatchResult batch = MagazineOps.loadMixedSequence(mag, List.of(m855, m855, m855, m855, m856));
        assertEquals(5, batch.loadedCount());
        assertEquals(MagazineOps.MagCheckBucket.HALF, MagazineOps.checkMagazine(batch.updated()).bucket());

        MagazineOps.PopResult firstOut = MagazineOps.popTopRound(batch.updated());
        assertEquals(m856.id(), firstOut.poppedAmmoId());
        MagazineOps.PopResult secondOut = MagazineOps.popTopRound(firstOut.updated());
        assertEquals(m855.id(), secondOut.poppedAmmoId());
    }

    @Test
    void opticAdjustAndSelectorCycleWorkCleanly() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        AttachmentsData att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.OPTIC, MigCanonicalCatalog.OPTIC_LPVO_1_8X24);
        OpticStateData optic = OpticStateData.DEFAULT;
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 5);
        WeaponStateData ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );

        WeaponFsmEngine.FsmStepResult zoomed = WeaponFsmEngine.handleOpticAdjust(
                m4a1, ready, HiddenFaultData.NONE, mag, optic, att,
                new C2SOpticAdjustPacket(1, C2SOpticAdjustPacket.OpticOp.ZOOM_DELTA, 1)
        );
        assertEquals(1, zoomed.opticState().zoomIndex());

        WeaponFsmEngine.FsmStepResult zeroed = WeaponFsmEngine.handleOpticAdjust(
                m4a1, ready, HiddenFaultData.NONE, mag, zoomed.opticState(), att,
                new C2SOpticAdjustPacket(2, C2SOpticAdjustPacket.OpticOp.ZERO_DELTA, 2)
        );
        assertEquals(300, zeroed.opticState().zeroDistanceM());

        WeaponFsmEngine.FsmStepResult modeAuto = WeaponFsmEngine.handleFireMode(
                m4a1, ready, HiddenFaultData.NONE, mag, zeroed.opticState(), att,
                new C2SFireModePacket(3)
        );
        assertEquals(FireMode.AUTO, modeAuto.state().fireMode());
        WeaponFsmEngine.FsmStepResult modeSafe = WeaponFsmEngine.handleFireMode(
                m4a1, modeAuto.state(), HiddenFaultData.NONE, mag, zeroed.opticState(), att,
                new C2SFireModePacket(4)
        );
        assertEquals(FireMode.SAFE, modeSafe.state().fireMode());
        assertEquals(WeaponFsmState.IDLE, modeSafe.state().fsmState());
    }

    @Test
    void builtinPartsAndWeaponsMatchAll25CanonicalIds() {
        List<String> expectedPartPaths = List.of(
                "mag_m9_15", "mag_k54_9_30", "mag_akm_30", "mag_m17_17",
                "mag_m4a1_30", "mag_m110_20", "mag_m240b_100", "mag_m107_10",
                "part_rail_mil_std_1913", "part_rail_slot_rail", "part_rail_dovetail",
                "part_muzzle_brake_762", "part_flash_hider_556", "part_suppressor_9mm",
                "part_suppressor_rifle", "part_muzzle_brake_127",
                "part_vertical_foregrip", "part_tactical_light", "part_folding_bipod",
                "optic_m68_cco", "optic_su231", "optic_prism_4x32",
                "optic_lpvo_1_8x24", "optic_sniper_10x42", "optic_pas13"
        );
        assertEquals(77, MigCanonicalCatalog.allParts().size());
        for (String path : expectedPartPaths) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
            assertTrue(MigCanonicalCatalog.findPart(id).isPresent(), "Missing canonical part: " + id);
        }

        List<String> phantomPartPaths = List.of(
                "mag_k54_30", "belt_m240b_100", "suppressor_9mm", "suppressor_556", "suppressor_762",
                "brake_127", "foregrip_slot", "foregrip_1913", "bipod_1913", "optic_dovetail_1x"
        );
        for (String path : phantomPartPaths) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
            assertTrue(MigCanonicalCatalog.findPart(id).isEmpty(), "Phantom part must not exist: " + id);
        }

        PartSpec rifleSup = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_SUPPRESSOR_RIFLE).orElseThrow();
        assertEquals(5_000, rifleSup.soundModBp());
        assertEquals(8_800, rifleSup.recoilModBp());
        assertEquals(10_100, rifleSup.velocityModBp());

        WeaponSpec m240b = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M240B);
        assertEquals("belt_box_gas_piston", m240b.feedAction());
        assertEquals(64, m240b.baseDispersion001Mrad());
        assertEquals(820, m240b.thermalMassJPerK());

        WeaponSpec m357 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M357_SERVICE);
        assertEquals(Set.of(AttachmentSlot.MUZZLE), m357.slots());
        assertEquals(95, m357.baseDispersion001Mrad());
    }

    @Test
    void safeAndSpeedReloadPreserveChamberedRoundWithZeroLoss() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData oldMag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 5);
        MagazineStateData newMag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855A1, 30);

        // 1. SAFE (IDLE) + TAC_RELOAD preserves chambered round and returns to IDLE
        WeaponStateData safeChambered = new WeaponStateData(
                WeaponFsmState.IDLE, FireMode.SAFE, MigCanonicalCatalog.AMMO_556_M856,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        WeaponFsmEngine.FsmStepResult tacInSafe = WeaponFsmEngine.handleReload(
                m4a1, safeChambered, HiddenFaultData.NONE, oldMag, newMag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(1, C2SReloadPacket.ReloadOp.TAC_RELOAD), 10L
        );
        assertTrue(tacInSafe.actionAccepted());
        assertEquals(WeaponFsmState.RELOADING_TAC, tacInSafe.state().fsmState());
        assertEquals(MigCanonicalCatalog.AMMO_556_M856, tacInSafe.state().chamberedAmmoId());

        WeaponStateData cur = tacInSafe.state();
        MagazineStateData curMag = tacInSafe.magazine();
        for (int i = 0; i < WeaponFsmEngine.TAC_RELOAD_TICKS; i++) {
            WeaponFsmEngine.FsmStepResult step = WeaponFsmEngine.tick(
                    m4a1, cur, HiddenFaultData.NONE, curMag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, 11L + i
            );
            cur = step.state();
            curMag = step.magazine();
        }
        assertEquals(WeaponFsmState.IDLE, cur.fsmState());
        assertEquals(MigCanonicalCatalog.AMMO_556_M856, cur.chamberedAmmoId());
        assertEquals(30, curMag.count());

        // 2. READY + SPEED_RELOAD with chambered round also preserves chambered round without overwriting
        WeaponStateData readyChambered = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M856,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        WeaponFsmEngine.FsmStepResult speedWithRound = WeaponFsmEngine.handleReload(
                m4a1, readyChambered, HiddenFaultData.NONE, oldMag, newMag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(2, C2SReloadPacket.ReloadOp.SPEED_RELOAD), 50L
        );
        assertTrue(speedWithRound.actionAccepted());
        assertEquals(WeaponFsmState.RELOADING_TAC, speedWithRound.state().fsmState());
        assertEquals(MigCanonicalCatalog.AMMO_556_M856, speedWithRound.state().chamberedAmmoId());
        cur = speedWithRound.state();
        curMag = speedWithRound.magazine();
        for (int i = 0; i < WeaponFsmEngine.TAC_RELOAD_TICKS; i++) {
            WeaponFsmEngine.FsmStepResult step = WeaponFsmEngine.tick(
                    m4a1, cur, HiddenFaultData.NONE, curMag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, 51L + i
            );
            cur = step.state();
            curMag = step.magazine();
        }
        assertEquals(WeaponFsmState.READY, cur.fsmState());
        assertEquals(MigCanonicalCatalog.AMMO_556_M856, cur.chamberedAmmoId());
        assertEquals(30, curMag.count());

        // 3. RACK_OR_CLEAR in SAFE (IDLE) with chambered round ejects the live round cleanly
        WeaponFsmEngine.FsmStepResult rackInSafe = WeaponFsmEngine.handleClearStep(
                m4a1, safeChambered, HiddenFaultData.NONE, oldMag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SClearStepPacket(3, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(rackInSafe.actionAccepted());
        assertEquals(MigCanonicalCatalog.AMMO_556_M856, rackInSafe.ejectedAmmoId());
    }

    @Test
    void internalMagWeaponsRejectMagStripAndEjectWhileAllowingMagCheck() {
        for (ResourceLocation weaponId : List.of(
                MigCanonicalCatalog.WEAPON_M357_SERVICE,
                MigCanonicalCatalog.WEAPON_M870,
                MigCanonicalCatalog.WEAPON_M24
        )) {
            WeaponSpec spec = MigCanonicalCatalog.requireWeapon(weaponId);
            MagazineStateData mag = MagazineOps.createEmptyForWeapon(spec);
            WeaponStateData idle = new WeaponStateData(
                    WeaponFsmState.IDLE, spec.fireModes().get(0), null,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            );

            WeaponFsmEngine.FsmStepResult strip = WeaponFsmEngine.handleMagOp(
                    spec, idle, HiddenFaultData.NONE, mag, null,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    new C2SMagOpPacket(1, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
            );
            assertFalse(strip.actionAccepted(), weaponId + " must reject STRIP_OR_INSERT");
            assertFalse(strip.magazineStripped());

            WeaponFsmEngine.FsmStepResult eject = WeaponFsmEngine.handleMagOp(
                    spec, idle, HiddenFaultData.NONE, mag, null,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    new C2SMagOpPacket(2, C2SMagOpPacket.MagOp.EJECT_MAG)
            );
            assertFalse(eject.actionAccepted(), weaponId + " must reject EJECT_MAG");
            assertFalse(eject.magazineStripped());

            WeaponFsmEngine.FsmStepResult check = WeaponFsmEngine.handleMagOp(
                    spec, idle, HiddenFaultData.NONE, mag, null,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    new C2SMagOpPacket(3, C2SMagOpPacket.MagOp.MAG_CHECK)
            );
            assertTrue(check.actionAccepted(), weaponId + " should allow MAG_CHECK");
            assertNotNull(check.magCheck());
        }
    }

    @Test
    void fireCoordinatorAppliesSuppressorSoundOpticZeroingAndBraceModifiers() {
        WeaponSpec m110 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M110);
        MagazineStateData mag = MagazineOps.createFilled(m110.caliberId(), 20, MigCanonicalCatalog.AMMO_762X51_M80, 10);
        WeaponStateData ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_762X51_M80,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );

        AttachmentsData suppressedAtt = AttachmentsData.EMPTY
                .withSlot(AttachmentSlot.MUZZLE, MigCanonicalCatalog.PART_SUPPRESSOR_RIFLE)
                .withSlot(AttachmentSlot.OPTIC, MigCanonicalCatalog.OPTIC_SNIPER_10X42);

        OpticStateData zero100 = new OpticStateData(0, 100, 5, false);
        OpticStateData zero800 = new OpticStateData(0, 800, 5, false);

        WeaponFireCoordinator.FireResolution res100 = WeaponFireCoordinator.resolveFire(
                1, 0, m110, ready, HiddenFaultData.NONE, mag, zero100, suppressedAtt,
                new C2SFirePacket(1, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 1_000_000L,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP,
                100L, 9_999, 42L, false
        );
        WeaponFireCoordinator.FireResolution res800 = WeaponFireCoordinator.resolveFire(
                1, 0, m110, ready, HiddenFaultData.NONE, mag, zero800, suppressedAtt,
                new C2SFirePacket(2, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 1_000_000L,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP,
                101L, 9_999, 42L, true
        );
        WeaponFireCoordinator.FireResolution resUnsuppressed = WeaponFireCoordinator.resolveFire(
                1, 0, m110, ready, HiddenFaultData.NONE, mag, zero100, AttachmentsData.EMPTY,
                new C2SFirePacket(3, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 1_000_000L,
                MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP,
                102L, 9_999, 42L, false
        );

        assertTrue(res100.suppressed());
        assertEquals(5_000, res100.soundModBp());
        assertFalse(resUnsuppressed.suppressed());
        assertEquals(MigConstants.BP_ONE, resUnsuppressed.soundModBp());

        assertFalse(res100.spawnedProjectiles().isEmpty());
        assertFalse(res800.spawnedProjectiles().isEmpty());
        assertTrue(res800.spawnedProjectiles().get(0).vyMmS() > res100.spawnedProjectiles().get(0).vyMmS(),
                "800m optic zero must apply higher upward ballistic elevation than 100m zero");

        MigCanonicalCatalog.AttachmentModifiers mods = MigCanonicalCatalog.aggregateModifiers(suppressedAtt);
        InternalBallistics.InternalSolution sol = res100.internalSolution();
        assertNotNull(sol);
        int unbracedDisp = WeaponFireCoordinator.computeTotalDispersion001Mrad(m110, sol, mods, false, false);
        int bracedDisp = WeaponFireCoordinator.computeTotalDispersion001Mrad(m110, sol, mods, false, true);
        assertTrue(bracedDisp < unbracedDisp, "proneOrBrace must reduce total dispersion");
        int unbracedRecoil = WeaponFireCoordinator.computeEffectiveRecoilBp(mods, false);
        int bracedRecoil = WeaponFireCoordinator.computeEffectiveRecoilBp(mods, true);
        assertTrue(bracedRecoil < unbracedRecoil, "proneOrBrace must reduce effective recoil");
    }

    @Test
    void burstHyperBurstIntegralSuppressionAdaptersAndServicePartScalingWork() {
        // 1. Distinct handling & temperament profiles across >= 50 firearms
        assertTrue(MigCanonicalCatalog.allWeapons().size() >= 50);
        Set<String> temperaments = new java.util.HashSet<>();
        for (WeaponSpec w : MigCanonicalCatalog.allWeapons().values()) {
            assertTrue(w.handling().massMg() > 0, "Zero mass on " + w.id());
            assertTrue(w.handling().adsTimeTicks() >= 2, "Invalid ADS ticks on " + w.id());
            temperaments.add(w.handling().temperamentTag());
        }
        assertTrue(temperaments.size() >= 50, "Expected >= 50 distinct temperament tags");

        // 2. M16A4 3-round burst queues 2 follow-ups and stops after round 3
        WeaponSpec m16 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m16a4"));
        WeaponStateData m16Ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData m16Mag = MagazineOps.createFilled(m16.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 5);
        WeaponFireCoordinator.FireResolution f1 = WeaponFireCoordinator.resolveFire(
                1, 0, m16, m16Ready, HiddenFaultData.NONE, m16Mag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                0, 1_620_000L, 0, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 1L, 9_999, 1L, false
        );
        assertTrue(f1.shotFired());
        assertEquals(2, f1.fsmResult().state().burstRemaining());
        int shots = 1;
        WeaponStateData st = f1.fsmResult().state();
        MagazineStateData mg = f1.fsmResult().magazine();
        for (int t = 2; t <= 12; t++) {
            WeaponFireCoordinator.TickResolution tr = WeaponFireCoordinator.tickWeapon(
                    1, 0, m16, st, HiddenFaultData.NONE, mg, OpticStateData.DEFAULT,
                    AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                    0, 1_620_000L, 0, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, t, 9_999, false, false
            );
            st = tr.fsmResult().state();
            mg = tr.fsmResult().magazine();
            if (tr.burstShotFired()) shots++;
        }
        assertEquals(3, shots, "M16A4 BURST must fire exactly 3 rounds per trigger pull");
        assertEquals(0, st.burstRemaining());

        // 3. AN-94 2-round 1800 RPM hyper-burst discharges both rounds on tick 0
        WeaponSpec an94 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_an94_hb"));
        ResourceLocation ammo545 = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps");
        WeaponStateData anReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData anMag = MagazineOps.createFilled(an94.caliberId(), 30, ammo545, 5);
        WeaponFireCoordinator.FireResolution a1 = WeaponFireCoordinator.resolveFire(
                1, 0, an94, anReady, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                0, 1_620_000L, 0, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 10L, 9_999, 1L, false
        );
        assertEquals(2, a1.spawnedProjectiles().size(), "AN-94 1800 RPM hyper-burst must fire 2 rounds in tick 0");
        assertEquals(0, a1.fsmResult().state().burstRemaining());
        assertEquals(4, a1.fsmResult().magazine().count());
        assertTrue(an94.handling().firstShotRecoilBp() < MigConstants.BP_ONE, "AN-94 must have delayed flat first-shot recoil");

        // 4. Integral suppression on VSS-9x39 & AS-9x39
        WeaponSpec vss = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_vss_9x39"));
        WeaponSpec asVal = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_as_9x39"));
        assertTrue(WeaponFireCoordinator.computeEffectiveSoundModBp(vss, MigCanonicalCatalog.AttachmentModifiers.IDENTITY)
                < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP);
        assertTrue(WeaponFireCoordinator.computeEffectiveSoundModBp(asVal, MigCanonicalCatalog.AttachmentModifiers.IDENTITY)
                < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP);

        // 5. Rail adapter unlocks 1913 optics on AKM
        WeaponSpec akm = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_AKM);
        var lpvo = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_LPVO_1_8X24).orElseThrow();
        assertFalse(MigCanonicalCatalog.validateOptic(akm, lpvo, AttachmentsData.EMPTY).valid());
        AttachmentsData withAdapter = AttachmentsData.EMPTY.withSlot(
                AttachmentSlot.RAIL_ADAPTER, ResourceLocation.fromNamespaceAndPath("mig", "part_adapter_dovetail_1913")
        );
        assertTrue(MigCanonicalCatalog.validateOptic(akm, lpvo, withAdapter).valid());

        // 6. Service-part effects degrade with wear and improve with match parts
        ServicePartsData matchParts = ServicePartsData.EMPTY
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.BARREL,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "barrel_rifle_match"), 0, 8, 2))
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.TRIGGER_GROUP,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "trigger_match"), 0, 8, 1));
        ServicePartsData wornParts = ServicePartsData.EMPTY
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.BARREL,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "barrel_rifle_match"), 9_000, 3, 0))
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.TRIGGER_GROUP,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "trigger_match"), 9_000, 3, 0));
        MigCanonicalCatalog.ServicePartEffects matchEff = MigCanonicalCatalog.aggregateServiceParts(matchParts);
        MigCanonicalCatalog.ServicePartEffects wornEff = MigCanonicalCatalog.aggregateServiceParts(wornParts);
        assertTrue(matchEff.dispersionModBp() < wornEff.dispersionModBp());
        assertTrue(matchEff.velocityModBp() > wornEff.velocityModBp());
        assertTrue(matchEff.misfireModBp() < wornEff.misfireModBp());

        // 7. Fouling sensitivity differs (AKM long-stroke < M4A1 DI)
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        assertTrue(akm.handling().foulingSensitivityBp() < m4a1.handling().foulingSensitivityBp());

        // 8. Every magazine-slot weapon has a matching (caliber, capacity) magazine item in catalog
        for (WeaponSpec w : MigCanonicalCatalog.allWeapons().values()) {
            if (w.slots().contains(AttachmentSlot.MAGAZINE)) {
                boolean foundMag = MigCanonicalCatalog.allParts().values().stream().anyMatch(p ->
                        p.slot() == AttachmentSlot.MAGAZINE
                                && p.capacity() == w.capacity()
                                && p.compatibleCalibers().contains(w.caliberId()));
                assertTrue(foundMag, "Missing matching magazine item for " + w.id()
                        + " (" + w.caliberId() + ", cap=" + w.capacity() + ")");
            }
        }

        // 9. Universal clamp adapter unlocks 1913 optics on bare-receiver weapons; native slot_rail grips fit AKs/PKM
        PartSpec clamp = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_adapter_clamp_1913")).orElseThrow();
        PartSpec grip = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_VERTICAL_FOREGRIP).orElseThrow();
        for (String bareId : List.of("weapon_m1911a1", "weapon_b35_hp", "weapon_pm9", "weapon_m3_grease",
                "weapon_pps43_9", "weapon_s686_db", "weapon_m91_30", "weapon_k98_sport")) {
            WeaponSpec bare = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", bareId));
            assertFalse(MigCanonicalCatalog.validateOptic(bare, lpvo, AttachmentsData.EMPTY).valid(),
                    bareId + " without adapter must reject 1913 optic");
            assertTrue(MigCanonicalCatalog.validateAttachment(bare, AttachmentSlot.RAIL_ADAPTER, clamp, AttachmentsData.EMPTY).valid(),
                    bareId + " must accept clamp adapter");
            AttachmentsData clamped = AttachmentsData.EMPTY.withSlot(AttachmentSlot.RAIL_ADAPTER, clamp.id());
            assertTrue(MigCanonicalCatalog.validateOptic(bare, lpvo, clamped).valid(),
                    bareId + " with clamp adapter must accept 1913 optic");
        }
        for (String akId : List.of("weapon_aks74u", "weapon_an94_hb", "weapon_pkm_762r")) {
            WeaponSpec w = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", akId));
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.UNDERBARREL, grip, AttachmentsData.EMPTY).valid(),
                    akId + " must accept slot_rail grip natively");
        }

        // 10. Action-appropriate service-part compatibility (no BCG/recoil spring in revolvers/break-actions, no recoil spring in bolts/pumps)
        ResourceLocation bcg = ResourceLocation.fromNamespaceAndPath("mig", "bolt_carrier_match");
        ResourceLocation spring = ResourceLocation.fromNamespaceAndPath("mig", "recoil_spring_light");
        ResourceLocation trigger = ResourceLocation.fromNamespaceAndPath("mig", "trigger_match");
        WeaponSpec m357 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M357_SERVICE);
        WeaponSpec s686 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_s686_db"));
        WeaponSpec m24 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M24);
        WeaponSpec m870 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M870);
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(m357, io.github.muxue1230.mig.api.spec.ServicePartSlot.BOLT_CARRIER, bcg));
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(m357, io.github.muxue1230.mig.api.spec.ServicePartSlot.RECOIL_SPRING, spring));
        assertTrue(MigCanonicalCatalog.isServicePartCompatible(m357, io.github.muxue1230.mig.api.spec.ServicePartSlot.TRIGGER_GROUP, trigger));
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(s686, io.github.muxue1230.mig.api.spec.ServicePartSlot.BOLT_CARRIER, bcg));
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(s686, io.github.muxue1230.mig.api.spec.ServicePartSlot.RECOIL_SPRING, spring));
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(m24, io.github.muxue1230.mig.api.spec.ServicePartSlot.RECOIL_SPRING, spring));
        assertFalse(MigCanonicalCatalog.isServicePartCompatible(m870, io.github.muxue1230.mig.api.spec.ServicePartSlot.RECOIL_SPRING, spring));
        assertTrue(MigCanonicalCatalog.isServicePartCompatible(m4a1, io.github.muxue1230.mig.api.spec.ServicePartSlot.BOLT_CARRIER, bcg));
        assertTrue(MigCanonicalCatalog.isServicePartCompatible(m4a1, io.github.muxue1230.mig.api.spec.ServicePartSlot.RECOIL_SPRING, spring));

        // 11. High-RPM burst/auto cycling: M93R (1100 RPM burst) and V45-CRB (1200 RPM burst & auto) fire next round on tick+1
        WeaponSpec m93r = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m93r_burst"));
        WeaponStateData m93Ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, MigCanonicalCatalog.AMMO_9X19_FMJ,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData m93Mag = MagazineOps.createFilled(m93r.caliberId(), 20, MigCanonicalCatalog.AMMO_9X19_FMJ, 10);
        WeaponFireCoordinator.FireResolution r1 = WeaponFireCoordinator.resolveFire(
                1, 0, m93r, m93Ready, HiddenFaultData.NONE, m93Mag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                0, 1_620_000L, 0, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 20L, 9_999, 1L, false
        );
        WeaponFireCoordinator.TickResolution r2 = WeaponFireCoordinator.tickWeapon(
                1, 0, m93r, r1.fsmResult().state(), HiddenFaultData.NONE, r1.fsmResult().magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                0, 1_620_000L, 0, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, 21L, 9_999, false, false
        );
        assertTrue(r2.burstShotFired(), "M93R 1100 RPM burst must fire round 2 on tick+1");
        WeaponFireCoordinator.TickResolution r3 = WeaponFireCoordinator.tickWeapon(
                1, 0, m93r, r2.fsmResult().state(), HiddenFaultData.NONE, r2.fsmResult().magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                0, 1_620_000L, 0, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, 22L, 9_999, false, false
        );
        assertTrue(r3.burstShotFired(), "M93R 1100 RPM burst must fire round 3 on tick+2");
        assertEquals(0, r3.fsmResult().state().burstRemaining());

        WeaponSpec v45 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_v45_crb"));
        ResourceLocation ammo45 = ResourceLocation.fromNamespaceAndPath("mig", "ammo_45acp_fmj");
        WeaponStateData v45Auto = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, ammo45,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData v45Mag = MagazineOps.createFilled(v45.caliberId(), 25, ammo45, 5);
        WeaponFireCoordinator.FireResolution v1 = WeaponFireCoordinator.resolveFire(
                1, 0, v45, v45Auto, HiddenFaultData.NONE, v45Mag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                0, 1_620_000L, 0, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 30L, 9_999, 1L, false
        );
        WeaponFireCoordinator.TickResolution v2 = WeaponFireCoordinator.tickWeapon(
                1, 0, v45, v1.fsmResult().state(), HiddenFaultData.NONE, v1.fsmResult().magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                0, 1_620_000L, 0, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, 31L, 9_999, false, false
        );
        assertEquals(WeaponFsmState.READY, v2.fsmResult().state().fsmState(),
                "V45-CRB 1200 RPM AUTO must cycle back to READY on tick+1");
    }

    @Test
    void bresenhamRpmAccumulatorMatchesAuthenticCyclicRatesAcross360To1200() {
        for (var spec : List.of(
                new Object[]{"weapon_m3_grease", "ammo_45acp_fmj", 450},
                new Object[]{"weapon_akm", "ammo_762x39_ps", 600},
                new Object[]{"weapon_ak74m", "ammo_545x39_ps", 650},
                new Object[]{"weapon_m240b", "ammo_762x51_m80", 650},
                new Object[]{"weapon_m4a1", "ammo_556_m855", 800},
                new Object[]{"weapon_v45_crb", "ammo_45acp_fmj", 1_200}
        )) {
            WeaponSpec w = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", (String) spec[0]));
            ResourceLocation ammoId = ResourceLocation.fromNamespaceAndPath("mig", (String) spec[1]);
            int expectedRpm = (int) spec[2];
            int totalTicks = 120; // 6 seconds -> expected shots = expectedRpm / 10
            WeaponStateData st = new WeaponStateData(
                    WeaponFsmState.READY, FireMode.AUTO, w.openBolt() ? null : ammoId,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            );
            MagazineStateData mag = MagazineOps.createFilled(w.caliberId(), 200, ammoId, 200);
            int fired = 0;
            for (int t = 0; t < totalTicks; t++) {
                if (st.fsmState() == WeaponFsmState.READY) {
                    var res = WeaponFsmEngine.handleFire(w, st, HiddenFaultData.NONE, mag,
                            OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                            new C2SFirePacket(t, 0, 0, 0, false), t, 9_999);
                    if (res.shotFired()) {
                        fired++;
                    }
                    st = res.state();
                    mag = res.magazine();
                }
                var tr = WeaponFsmEngine.tick(w, st, HiddenFaultData.NONE, mag,
                        OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY, t);
                st = tr.state();
                mag = tr.magazine();
            }
            int expectedShots = expectedRpm / 10;
            assertTrue(Math.abs(fired - expectedShots) <= 2,
                    w.id() + " expected ~" + expectedShots + " shots in 120 ticks (" + expectedRpm + " RPM), got " + fired);
        }

        // S12-D PUMP mode cycles significantly slower than SEMI mode
        WeaponSpec s12d = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_s12_d"));
        WeaponStateData pumpState = new WeaponStateData(WeaponFsmState.READY, FireMode.PUMP, null, MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE);
        WeaponStateData semiState = new WeaponStateData(WeaponFsmState.READY, FireMode.SEMI, null, MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE);
        assertTrue(WeaponFsmEngine.activeRpmFor(s12d, pumpState) < WeaponFsmEngine.activeRpmFor(s12d, semiState));
    }

    @Test
    void servicePartsPreservedAcrossAllNonFireTransitionsAndNoPhantomMagDupe() {
        WeaponSpec m4 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        ServicePartsData customParts = ServicePartsData.EMPTY
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.BARREL,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "barrel_rifle_match"), 1_234, 8, 2, 3_400))
                .withPart(io.github.muxue1230.mig.api.spec.ServicePartSlot.TRIGGER_GROUP,
                        new InstalledServicePart(ResourceLocation.fromNamespaceAndPath("mig", "trigger_match"), 567, 7, 1, 2_950));
        WeaponStateData ready = new WeaponStateData(WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 1_234, 0, false, 0, 0, FaultType.NONE);
        MagazineStateData mag = MagazineOps.createFilled(m4.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 20);
        AttachmentsData withMag = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);

        // Non-fire transitions preserve ServicePartsData
        var modeRes = WeaponFsmEngine.handleFireMode(m4, ready, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, withMag, customParts, new C2SFireModePacket(1));
        assertEquals(customParts, modeRes.serviceParts());
        var magChk = WeaponFsmEngine.handleMagOp(m4, ready, HiddenFaultData.NONE, mag, null, OpticStateData.DEFAULT, withMag, customParts, new C2SMagOpPacket(2, C2SMagOpPacket.MagOp.MAG_CHECK));
        assertEquals(customParts, magChk.serviceParts());
        var clrRes = WeaponFsmEngine.handleClearStep(m4, ready, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, withMag, customParts, new C2SClearStepPacket(3, C2SClearStepPacket.ClearOp.INSPECT_BEGIN));
        assertEquals(customParts, clrRes.serviceParts());
        var optRes = WeaponFsmEngine.handleOpticAdjust(m4, ready, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, withMag, customParts, new C2SOpticAdjustPacket(4, C2SOpticAdjustPacket.OpticOp.ATTACHMENT_TOGGLE, 1));
        assertEquals(customParts, optRes.serviceParts());

        // Reload with no spare mag rejected; SPEED_RELOAD ~35% faster than TAC_RELOAD
        var fakeReload = WeaponFsmEngine.handleReload(m4, ready, HiddenFaultData.NONE, mag, null, OpticStateData.DEFAULT, withMag, customParts, new C2SReloadPacket(5, C2SReloadPacket.ReloadOp.TAC_RELOAD), 10L);
        assertFalse(fakeReload.actionAccepted());
        assertEquals(customParts, fakeReload.serviceParts());

        var tacReload = WeaponFsmEngine.handleReload(m4, ready, HiddenFaultData.NONE, mag, mag, OpticStateData.DEFAULT, withMag, customParts, new C2SReloadPacket(6, C2SReloadPacket.ReloadOp.TAC_RELOAD), 10L);
        var spdReload = WeaponFsmEngine.handleReload(m4, ready, HiddenFaultData.NONE, mag, mag, OpticStateData.DEFAULT, withMag, customParts, new C2SReloadPacket(7, C2SReloadPacket.ReloadOp.SPEED_RELOAD), 10L);
        assertTrue(tacReload.actionAccepted() && spdReload.actionAccepted());
        assertEquals(customParts, tacReload.serviceParts());
        assertTrue(spdReload.state().stateTimerTicks() < tacReload.state().stateTimerTicks(), "SPEED_RELOAD must be faster than TAC_RELOAD");

        // Anti-dupe: unmounted EJECT_MAG & STRIP_OR_INSERT fail; inserting over mounted empty drum fails
        var unmountedEject = WeaponFsmEngine.handleMagOp(m4, ready, HiddenFaultData.NONE, mag, null, OpticStateData.DEFAULT, AttachmentsData.EMPTY, customParts, new C2SMagOpPacket(8, C2SMagOpPacket.MagOp.EJECT_MAG));
        assertFalse(unmountedEject.actionAccepted());
        assertFalse(unmountedEject.magazineStripped());
        var overwriteMounted = WeaponFsmEngine.handleMagOp(m4, ready, HiddenFaultData.NONE, MagazineOps.createEmpty(m4.caliberId(), 60), mag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, ResourceLocation.fromNamespaceAndPath("mig", "mag_556_60_drum")), customParts,
                new C2SMagOpPacket(9, C2SMagOpPacket.MagOp.STRIP_OR_INSERT));
        assertFalse(overwriteMounted.actionAccepted(), "STRIP_OR_INSERT must never overwrite/destroy a mounted empty drum");

        // First reload with unmounted mag sets magazineStripped == false, magazineInserted == true
        var firstReload = WeaponFsmEngine.handleReload(m4, ready, HiddenFaultData.NONE, MagazineOps.createEmpty(m4.caliberId(), 30), mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, customParts, new C2SReloadPacket(10, C2SReloadPacket.ReloadOp.TAC_RELOAD), 10L);
        assertTrue(firstReload.actionAccepted());
        assertFalse(firstReload.magazineStripped());
        assertTrue(firstReload.magazineInserted());

        // LRBHO flags
        assertFalse(WeaponFsmEngine.hasLastRoundBoltHoldOpen(MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_s686_db"))));
        assertFalse(WeaponFsmEngine.hasLastRoundBoltHoldOpen(MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_sv98_bolt"))));
        assertFalse(WeaponFsmEngine.hasLastRoundBoltHoldOpen(MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m249_saw"))));
        assertTrue(WeaponFsmEngine.hasLastRoundBoltHoldOpen(MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m14_wood"))));
        assertTrue(WeaponFsmEngine.hasLastRoundBoltHoldOpen(MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m14_ebr"))));

        // Magazine class compatibility (no belt box on bolt gun, no 50-rd drum on compact pistol)
        WeaponSpec sv98 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_sv98_bolt"));
        PartSpec belt762r = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_762x54r_100")).orElseThrow();
        assertFalse(MigCanonicalCatalog.validateAttachment(sv98, AttachmentSlot.MAGAZINE, belt762r).valid());
        WeaponSpec m9 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M9);
        PartSpec drum9 = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_9x19_50_drum")).orElseThrow();
        assertFalse(MigCanonicalCatalog.validateAttachment(m9, AttachmentSlot.MAGAZINE, drum9).valid());
        WeaponSpec f57 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_f57_pistol"));
        PartSpec mag57_50 = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_57_50")).orElseThrow();
        assertFalse(MigCanonicalCatalog.validateAttachment(f57, AttachmentSlot.MAGAZINE, mag57_50).valid());
    }

    @Test
    void burstFollowUpPreservesLeanAndBreathHoldAndPow142ScalesAboveVRef() {
        WeaponSpec m16 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m16a4"));
        WeaponStateData st = new WeaponStateData(WeaponFsmState.READY, FireMode.BURST, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE);
        MagazineStateData mag = MagazineOps.createFilled(m16.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        var f1 = WeaponFireCoordinator.resolveFire(
                1, 0, m16, st, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                new C2SFirePacket(1, 0, 0, MigConstants.BP_ONE, true),
                0L, 1_620_000L, 0L, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 10L, 9_999, 1L, false
        );
        long firstX = f1.spawnedProjectiles().get(0).xUm();
        assertTrue(firstX != 0L, "Initial lean shot must offset muzzle X");

        st = f1.fsmResult().state();
        mag = f1.fsmResult().magazine();
        long followX = 0L;
        for (int t = 11; t <= 16; t++) {
            var tr = WeaponFireCoordinator.tickWeapon(
                    1, 0, m16, st, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                    0L, 1_620_000L, 0L, 0, 0, MigConstants.BP_ONE, 2_000_000L,
                    MigConstants.AMBIENT_TEMP_01K, 8, t, 9_999, true, false
            );
            st = tr.fsmResult().state();
            mag = tr.fsmResult().magazine();
            if (tr.burstShotFired()) {
                followX = tr.cookOffProjectiles().get(0).xUm();
                break;
            }
        }
        assertEquals(firstX, followX, "Burst follow-up shot must preserve active lean offset");

        // ExternalBallistics.pow142Bp scales strictly above 10_000 bp when v > vRef
        assertTrue(io.github.muxue1230.mig.ballistics.ExternalBallistics.pow142Bp(1_100, 1_000) > 10_000);
        assertEquals(14_513, io.github.muxue1230.mig.ballistics.ExternalBallistics.pow142Bp(1_300, 1_000));
        assertEquals(14_513, io.github.muxue1230.mig.ballistics.ExternalBallistics.pow142Bp(1_600, 1_000));

        // AN-94 1800 RPM hyper-burst fires 2 rounds same-tick, then recovers at base 600 RPM (2 ticks, NOT 1 tick)
        WeaponSpec an94 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_an94_hb"));
        ResourceLocation ammo545 = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps");
        WeaponStateData anBurstReady = new WeaponStateData(WeaponFsmState.READY, FireMode.BURST, ammo545,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE);
        MagazineStateData anMag = MagazineOps.createFilled(an94.caliberId(), 30, ammo545, 10);
        var anRes = WeaponFireCoordinator.resolveFire(
                1, 0, an94, anBurstReady, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                new C2SFirePacket(1, 0, 0, 0, false), 0L, 1_620_000L, 0L, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 20L, 9_999, 1L, false
        );
        assertEquals(2, anRes.spawnedProjectiles().size());
        assertEquals(0, anRes.fsmResult().state().burstRemaining());
        assertEquals(600, WeaponFsmEngine.activeRpmFor(an94, anRes.fsmResult().state()),
                "Post-burst AN-94 recovery must use base 600 RPM, not 1800 RPM burst rate");
        var anTick1 = WeaponFsmEngine.tick(an94, anRes.fsmResult().state(), HiddenFaultData.NONE, anRes.fsmResult().magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY, 21L);
        assertEquals(WeaponFsmState.CYCLING, anTick1.state().fsmState(),
                "AN-94 must cycle for a second tick (600 RPM recovery) after 2-round hyper-burst");

        // MigDatapackReloaders.parseAll does NOT mutate global snapshot
        var before = io.github.muxue1230.mig.core.data.MigDatapackReloaders.get();
        var parsed = io.github.muxue1230.mig.core.data.MigDatapackReloaders.parseAll(
                java.util.Map.of(ResourceLocation.fromNamespaceAndPath("mig", "caliber_test"), "{\"display_name\":\"Test\",\"bore_um\":9000}"),
                java.util.Map.of(), java.util.Map.of(), java.util.Map.of(), java.util.Map.of(), java.util.Map.of());
        assertTrue(parsed.calibers().containsKey(ResourceLocation.fromNamespaceAndPath("mig", "caliber_test")));
        assertSame(before, io.github.muxue1230.mig.core.data.MigDatapackReloaders.get());
    }

    @Test
    void fourModernRiflesAnd58x42CaliberSpecsCompatibilityAndBallistics() {
        // 1. weapon_iar_416 remains singular (no duplicate 5.56x45 419mm short-stroke variant)
        long iarCount = MigCanonicalCatalog.allWeapons().values().stream()
                .filter(w -> w.id().getPath().contains("416") || w.id().equals(ResourceLocation.fromNamespaceAndPath("mig", "weapon_iar_416")))
                .count();
        assertEquals(1L, iarCount, "weapon_iar_416 must remain singular with no duplicate variant");

        WeaponSpec ak12 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_AK12);
        WeaponSpec ak15 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_AK15);
        WeaponSpec qbz191 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_QBZ191);
        WeaponSpec qbu191 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_QBU191);

        // 2. Caliber, barrel, fire modes, RPM, and burst configuration
        assertEquals(MigCanonicalCatalog.CALIBER_545X39, ak12.caliberId());
        assertEquals(415, ak12.barrelMm());
        assertEquals(List.of(FireMode.SEMI, FireMode.BURST, FireMode.AUTO), ak12.fireModes());
        assertEquals(680, ak12.rpm());
        assertEquals(2, ak12.handling().burstCount());
        assertEquals(680, ak12.handling().burstRpm());

        assertEquals(MigCanonicalCatalog.CALIBER_762X39, ak15.caliberId());
        assertEquals(415, ak15.barrelMm());
        assertEquals(List.of(FireMode.SEMI, FireMode.BURST, FireMode.AUTO), ak15.fireModes());
        assertEquals(650, ak15.rpm());
        assertEquals(2, ak15.handling().burstCount());
        assertEquals(650, ak15.handling().burstRpm());

        assertEquals(MigCanonicalCatalog.CALIBER_58X42, qbz191.caliberId());
        assertEquals(368, qbz191.barrelMm());
        assertEquals(List.of(FireMode.SEMI, FireMode.AUTO), qbz191.fireModes());
        assertEquals(750, qbz191.rpm());
        assertEquals(30, qbz191.capacity());

        assertEquals(MigCanonicalCatalog.CALIBER_58X42, qbu191.caliberId());
        assertEquals(508, qbu191.barrelMm());
        assertEquals(List.of(FireMode.SEMI, FireMode.AUTO), qbu191.fireModes());
        assertEquals(700, qbu191.rpm());
        assertEquals(20, qbu191.capacity());

        // 3. Ballistic muzzle velocities & 5.8x42 caliber/ammo monotonicity
        AmmoSpec ps545 = MigCanonicalCatalog.requireAmmo(ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps"));
        AmmoSpec ps762 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_762X39_PS);
        AmmoSpec dbp10 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_58X42_DBP10);
        AmmoSpec dvc12 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_58X42_DVC12);
        AmmoSpec ap58 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_58X42_AP);
        AmmoSpec tracer58 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_58X42_TRACER);

        assertEquals(900_000, InternalBallistics.solveNominal(ps545, ak12.barrelMm()).muzzleVelocityMmS());
        assertEquals(715_000, InternalBallistics.solveNominal(ps762, ak15.barrelMm()).muzzleVelocityMmS());
        int qbzV0 = InternalBallistics.solveNominal(dbp10, qbz191.barrelMm()).muzzleVelocityMmS();
        assertTrue(qbzV0 >= 880_000 && qbzV0 <= 890_000, "QBZ-191 368mm DBP10 velocity expected ~884 m/s, got " + qbzV0);
        assertEquals(945_000, InternalBallistics.solveNominal(dbp10, qbu191.barrelMm()).muzzleVelocityMmS());
        assertTrue(ap58.rhaRefUm() > dbp10.rhaRefUm() && dbp10.rhaRefUm() > dvc12.rhaRefUm() && dvc12.rhaRefUm() > tracer58.rhaRefUm());
        assertTrue(tracer58.tracer() && !dbp10.tracer());

        // 4. AK-12 (2-rd 680 RPM) and AK-15 (2-rd 650 RPM) burst discharge exactly 2 rounds per pull
        for (Object[] cfg : List.of(
                new Object[]{ak12, ps545.id()},
                new Object[]{ak15, ps762.id()}
        )) {
            WeaponSpec w = (WeaponSpec) cfg[0];
            ResourceLocation ammoId = (ResourceLocation) cfg[1];
            WeaponStateData ready = new WeaponStateData(
                    WeaponFsmState.READY, FireMode.BURST, ammoId,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            );
            MagazineStateData mag = MagazineOps.createFilled(w.caliberId(), 30, ammoId, 10);
            WeaponFireCoordinator.FireResolution f1 = WeaponFireCoordinator.resolveFire(
                    1, 0, w, ready, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT,
                    AttachmentsData.EMPTY, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                    0L, 1_620_000L, 0L, 2_000_000L, MigConstants.AMBIENT_TEMP_01K, 8, 1L, 9_999, 1L, false
            );
            assertTrue(f1.shotFired());
            assertEquals(1, f1.fsmResult().state().burstRemaining());
            int shots = 1;
            WeaponStateData st = f1.fsmResult().state();
            MagazineStateData mg = f1.fsmResult().magazine();
            for (int t = 2; t <= 8; t++) {
                WeaponFireCoordinator.TickResolution tr = WeaponFireCoordinator.tickWeapon(
                        1, 0, w, st, HiddenFaultData.NONE, mg, OpticStateData.DEFAULT,
                        AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                        0L, 1_620_000L, 0L, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, t, 9_999, false, false
                );
                st = tr.fsmResult().state();
                mg = tr.fsmResult().magazine();
                if (tr.burstShotFired()) {
                    shots++;
                }
            }
            assertEquals(2, shots, w.id() + " BURST must fire exactly 2 rounds per trigger pull");
            assertEquals(0, st.burstRemaining());
        }

        // 5. Magazine/drum cross-fit, muzzle devices, underbarrels, stocks, optics, adapters
        PartSpec mag58_20 = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_MAG_58X42_20).orElseThrow();
        PartSpec mag58_30 = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_MAG_58X42_30).orElseThrow();
        PartSpec mag58_75 = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_MAG_58X42_75_DRUM).orElseThrow();
        PartSpec mag545_30 = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_545_30")).orElseThrow();
        PartSpec mag545_45 = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_545_45")).orElseThrow();
        PartSpec magAkm30 = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_MAG_AKM_30).orElseThrow();
        PartSpec mag762Drum = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "mag_762x39_75_drum")).orElseThrow();

        for (PartSpec mag58 : List.of(mag58_20, mag58_30, mag58_75)) {
            assertTrue(MigCanonicalCatalog.validateAttachment(qbz191, AttachmentSlot.MAGAZINE, mag58).valid());
            assertTrue(MigCanonicalCatalog.validateAttachment(qbu191, AttachmentSlot.MAGAZINE, mag58).valid());
            assertEquals(MigCanonicalCatalog.AttachmentCompatibility.CALIBER_INCOMPATIBLE,
                    MigCanonicalCatalog.validateAttachment(ak12, AttachmentSlot.MAGAZINE, mag58).reason());
            assertEquals(MigCanonicalCatalog.AttachmentCompatibility.CALIBER_INCOMPATIBLE,
                    MigCanonicalCatalog.validateAttachment(ak15, AttachmentSlot.MAGAZINE, mag58).reason());
        }
        assertTrue(MigCanonicalCatalog.validateAttachment(ak12, AttachmentSlot.MAGAZINE, mag545_30).valid());
        assertTrue(MigCanonicalCatalog.validateAttachment(ak12, AttachmentSlot.MAGAZINE, mag545_45).valid());
        assertTrue(MigCanonicalCatalog.validateAttachment(ak15, AttachmentSlot.MAGAZINE, magAkm30).valid());
        assertTrue(MigCanonicalCatalog.validateAttachment(ak15, AttachmentSlot.MAGAZINE, mag762Drum).valid());

        PartSpec brake58 = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_MUZZLE_BRAKE_58).orElseThrow();
        PartSpec supRifle = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_SUPPRESSOR_RIFLE).orElseThrow();
        assertTrue(MigCanonicalCatalog.validateAttachment(qbz191, AttachmentSlot.MUZZLE, brake58).valid());
        assertTrue(MigCanonicalCatalog.validateAttachment(qbu191, AttachmentSlot.MUZZLE, brake58).valid());
        assertEquals(MigCanonicalCatalog.AttachmentCompatibility.CALIBER_INCOMPATIBLE,
                MigCanonicalCatalog.validateAttachment(ak12, AttachmentSlot.MUZZLE, brake58).reason());
        assertEquals(MigCanonicalCatalog.AttachmentCompatibility.CALIBER_INCOMPATIBLE,
                MigCanonicalCatalog.validateAttachment(ak15, AttachmentSlot.MUZZLE, brake58).reason());

        PartSpec foldingBipod = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_FOLDING_BIPOD).orElseThrow();
        PartSpec heavyBipod = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_heavy_bipod")).orElseThrow();
        PartSpec vfg = MigCanonicalCatalog.findPart(MigCanonicalCatalog.PART_VERTICAL_FOREGRIP).orElseThrow();
        PartSpec slotAdapter = MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_adapter_slot_1913")).orElseThrow();
        OpticSpec lpvo = MigCanonicalCatalog.findOptic(MigCanonicalCatalog.OPTIC_LPVO_1_8X24).orElseThrow();
        OpticSpec ffp = MigCanonicalCatalog.findOptic(ResourceLocation.fromNamespaceAndPath("mig", "optic_ffp_5_25x56")).orElseThrow();
        List<PartSpec> allStocks = List.of(
                MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_stock_collapsible")).orElseThrow(),
                MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_stock_skeleton")).orElseThrow(),
                MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_stock_recoil_pad")).orElseThrow(),
                MigCanonicalCatalog.findPart(ResourceLocation.fromNamespaceAndPath("mig", "part_stock_precision")).orElseThrow()
        );

        for (WeaponSpec w : List.of(ak12, ak15, qbz191, qbu191)) {
            assertEquals(Set.of(RailStandard.MIL_STD_1913, RailStandard.SLOT_RAIL), w.railStandards());
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.MUZZLE, supRifle).valid(), w.id() + " suppressor");
            assertTrue(WeaponFireCoordinator.computeEffectiveSoundModBp(w,
                    MigCanonicalCatalog.aggregateModifiers(AttachmentsData.EMPTY.withSlot(AttachmentSlot.MUZZLE, supRifle.id())))
                    < WeaponFireCoordinator.SUPPRESSED_SOUND_THRESHOLD_BP);
            assertTrue(MigCanonicalCatalog.validateOptic(w, lpvo).valid(), w.id() + " lpvo");
            assertTrue(MigCanonicalCatalog.validateOptic(w, ffp).valid(), w.id() + " ffp");
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.UNDERBARREL, foldingBipod).valid(), w.id() + " folding bipod");
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.UNDERBARREL, heavyBipod).valid(), w.id() + " heavy bipod");
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.UNDERBARREL, vfg).valid(), w.id() + " vertical foregrip");
            assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.RAIL_ADAPTER, slotAdapter).valid(), w.id() + " slot adapter");
            for (PartSpec stock : allStocks) {
                assertTrue(MigCanonicalCatalog.validateAttachment(w, AttachmentSlot.STOCK, stock).valid(), w.id() + " stock " + stock.id());
            }

            // 6. Rifle service parts compatibility (accepts R2/R3 rifle parts; rejects pistol/shotgun/heavy barrels)
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BARREL, mig("barrel_rifle_std")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BARREL, mig("barrel_rifle_match")));
            assertFalse(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BARREL, mig("barrel_pistol_match")));
            assertFalse(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BARREL, mig("barrel_heavy_match")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BOLT_CARRIER, mig("bolt_carrier_group")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.BOLT_CARRIER, mig("bolt_carrier_match")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.TRIGGER_GROUP, mig("trigger_assembly")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.TRIGGER_GROUP, mig("trigger_match")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.RECOIL_SPRING, mig("recoil_spring_std")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.RECOIL_SPRING, mig("recoil_spring_heavy")));
            assertTrue(MigCanonicalCatalog.isServicePartCompatible(w, ServicePartSlot.RECOIL_SPRING, mig("recoil_spring_light")));
        }
    }

    private static ResourceLocation mig(String path) {
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
    }

    @Test
    void faultClearanceDiscardsRoundsAndPreventsOpenBoltDuplication() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        WeaponSpec m240b = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M240B);
        MagazineStateData m4Mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        AttachmentsData m4Att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);

        // Closed-bolt simple faults (MISFIRE, STOVEPIPE, FAILURE_TO_FEED, FTE) discard the dud/jammed round
        for (FaultType ft : List.of(FaultType.MISFIRE, FaultType.STOVEPIPE, FaultType.FAILURE_TO_FEED, FaultType.FTE)) {
            WeaponStateData faulted = new WeaponStateData(
                    WeaponFsmState.FAULTED, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            );
            HiddenFaultData hf = new HiddenFaultData(ft, 0, 100L);

            // UNLOAD_CHAMBER must be rejected while faulted
            var unloadRejected = WeaponFsmEngine.handleClearStep(
                    m4a1, faulted, hf, m4Mag, OpticStateData.DEFAULT, m4Att,
                    new C2SClearStepPacket(1, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER)
            );
            assertFalse(unloadRejected.actionAccepted(), ft + " must reject UNLOAD_CHAMBER");
            assertNull(unloadRejected.ejectedAmmoId());

            var cleared = WeaponFsmEngine.handleClearStep(
                    m4a1, faulted, hf, m4Mag, OpticStateData.DEFAULT, m4Att,
                    new C2SClearStepPacket(2, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
            );
            assertTrue(cleared.actionAccepted(), ft + " must clear via RACK_OR_CLEAR");
            assertEquals(HiddenFaultData.NONE, cleared.hiddenFault());
            assertNull(cleared.ejectedAmmoId(), ft + " clearance must discard round without returning ammo");
        }

        // Closed-bolt MISFIRE via TAC_RELOAD (R) also discards dud round
        WeaponStateData misfireState = new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var misfireTapRack = WeaponFsmEngine.handleReload(
                m4a1, misfireState, new HiddenFaultData(FaultType.MISFIRE, 0, 105L),
                m4Mag, null, OpticStateData.DEFAULT, m4Att,
                new C2SReloadPacket(3, C2SReloadPacket.ReloadOp.TAC_RELOAD), 106L
        );
        assertTrue(misfireTapRack.actionAccepted());
        assertNull(misfireTapRack.ejectedAmmoId(), "MISFIRE tap-rack must discard dud round");

        // DOUBLE_FEED Step 3 rack (via RACK_OR_CLEAR and via TAC_RELOAD) discards jammed round
        WeaponStateData stage2 = new WeaponStateData(
                WeaponFsmState.CLEARING_STAGE_2, FireMode.AUTO, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, true, 0, 0, FaultType.NONE
        );
        HiddenFaultData dfMask = new HiddenFaultData(
                FaultType.DOUBLE_FEED,
                WeaponFsmEngine.CLEAR_BIT_BOLT_LOCK | WeaponFsmEngine.CLEAR_BIT_MAG_STRIPPED,
                110L
        );
        var dfRack = WeaponFsmEngine.handleClearStep(
                m4a1, stage2, dfMask, MagazineOps.createEmptyForWeapon(m4a1), OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SClearStepPacket(4, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(dfRack.actionAccepted());
        assertNull(dfRack.state().chamberedAmmoId());
        assertNull(dfRack.ejectedAmmoId(), "DOUBLE_FEED Step 3 RACK_OR_CLEAR must discard jammed round");

        var dfReloadRack = WeaponFsmEngine.handleReload(
                m4a1, stage2, dfMask, MagazineOps.createEmptyForWeapon(m4a1), null, OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SReloadPacket(5, C2SReloadPacket.ReloadOp.TAC_RELOAD), 111L
        );
        assertTrue(dfReloadRack.actionAccepted());
        assertNull(dfReloadRack.ejectedAmmoId(), "DOUBLE_FEED Step 3 reload-rack must discard jammed round");

        // Open-bolt M240B faults: MISFIRE, STOVEPIPE, FAILURE_TO_FEED, FTE never duplicate rounds
        MagazineStateData beltMag = MagazineOps.createFilled(m240b.caliberId(), 100, MigCanonicalCatalog.AMMO_762X51_M80, 20);
        AttachmentsData beltAtt = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M240B_100);
        WeaponStateData openReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );

        // Open-bolt MISFIRE: round popped from belt into chamber during fault, discarded on clear
        WeaponStateData openMisfireState = new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.AUTO, MigCanonicalCatalog.AMMO_762X51_M80,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var openMisfireClear = WeaponFsmEngine.handleClearStep(
                m240b, openMisfireState, new HiddenFaultData(FaultType.MISFIRE, 0, 120L),
                beltMag, OpticStateData.DEFAULT, beltAtt,
                new C2SClearStepPacket(6, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(openMisfireClear.actionAccepted());
        assertNull(openMisfireClear.ejectedAmmoId(), "Open-bolt MISFIRE clear must discard dud round");
        assertNull(openMisfireClear.state().chamberedAmmoId(), "Open-bolt must remain empty-chambered after clear");
        assertEquals(20, openMisfireClear.magazine().count(), "Open-bolt clear must not touch remaining belt count");

        // Open-bolt FTE (roll 10: failure_to_feed=8, fte=6 -> 10 hits FTE): round fired, chamber null, clear yields null
        var openFteFire = WeaponFsmEngine.handleFire(
                m240b, openReady, HiddenFaultData.NONE, beltMag, OpticStateData.DEFAULT, beltAtt,
                new C2SFirePacket(7, 0, 0, 0, false), 130L, 10
        );
        assertTrue(openFteFire.shotFired());
        assertEquals(FaultType.FTE, openFteFire.hiddenFault().faultType());
        assertNull(openFteFire.state().chamberedAmmoId());
        assertEquals(19, openFteFire.magazine().count());

        var openFteClear = WeaponFsmEngine.handleReload(
                m240b, openFteFire.state(), openFteFire.hiddenFault(), openFteFire.magazine(), null,
                OpticStateData.DEFAULT, beltAtt, new C2SReloadPacket(8, C2SReloadPacket.ReloadOp.BOLT_LOCK), 131L
        );
        assertTrue(openFteClear.actionAccepted());
        assertNull(openFteClear.ejectedAmmoId(), "Open-bolt FTE clear must never duplicate a round");
        assertEquals(19, openFteClear.magazine().count());

        // Intentional UNLOAD_CHAMBER (U) on unfaulted live chamber still returns 1 live round
        WeaponStateData unfaultedLive = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var unloaded = WeaponFsmEngine.handleClearStep(
                m4a1, unfaultedLive, HiddenFaultData.NONE, m4Mag, OpticStateData.DEFAULT, m4Att,
                new C2SClearStepPacket(9, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER)
        );
        assertTrue(unloaded.actionAccepted());
        assertEquals(MigCanonicalCatalog.AMMO_556_M855, unloaded.ejectedAmmoId(),
                "Intentional UNLOAD on unfaulted live chamber must return live round");
        assertNull(unloaded.state().chamberedAmmoId());
    }

    @Test
    void overpressureChamberRuptureAndSquibLoadLifecycle() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        AttachmentsData att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);

        // 1. Direct overpressure: degraded barrel (workmanship=0, annealed ht=2, wear=9_500) + extreme temp (8_500 0.1 K)
        ServicePartsData degradedParts = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(mig("barrel_rifle_std"), 9_500, 0, 2)
        );
        WeaponStateData hotOverpressureState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                8_500, 9_500, 0, false, 0, 0, FaultType.NONE
        );
        WeaponFireCoordinator.FireResolution overpressureRes = WeaponFireCoordinator.resolveFire(
                1, 0, m4a1, hotOverpressureState, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT,
                att, degradedParts, new C2SFirePacket(1, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 0, 200L, 9_999, 1L, false
        );
        assertTrue(overpressureRes.chamberRuptured(), "Unsafe chamber pressure must trigger CHAMBER_RUPTURE");
        assertFalse(overpressureRes.shotFired());
        assertTrue(overpressureRes.spawnedProjectiles().isEmpty());
        assertTrue(overpressureRes.shooterDamageMilliHp() >= 6_000);
        assertEquals(FaultType.CHAMBER_RUPTURE, overpressureRes.fsmResult().hiddenFault().faultType());
        assertEquals(WeaponFsmState.FAULTED, overpressureRes.fsmResult().state().fsmState());
        assertTrue(overpressureRes.fsmResult().state().boltLocked());
        assertEquals(9_000, overpressureRes.fsmResult().boltOffsetBp());

        // Ruptured weapon blocks field fire, reload, bolt-lock, rack-clear, unload, and mag ops
        WeaponStateData rupturedState = overpressureRes.fsmResult().state();
        HiddenFaultData rupturedFault = overpressureRes.fsmResult().hiddenFault();
        assertFalse(WeaponFsmEngine.handleFire(m4a1, rupturedState, rupturedFault, mag, OpticStateData.DEFAULT, att,
                degradedParts, new C2SFirePacket(2, 0, 0, 0, false), 201L, 9_999).actionAccepted());
        assertFalse(WeaponFsmEngine.handleReload(m4a1, rupturedState, rupturedFault, mag, mag, OpticStateData.DEFAULT, att,
                degradedParts, new C2SReloadPacket(3, C2SReloadPacket.ReloadOp.BOLT_LOCK), 202L).actionAccepted());
        assertFalse(WeaponFsmEngine.handleClearStep(m4a1, rupturedState, rupturedFault, mag, OpticStateData.DEFAULT, att,
                degradedParts, new C2SClearStepPacket(4, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)).actionAccepted());
        assertFalse(WeaponFsmEngine.handleClearStep(m4a1, rupturedState, rupturedFault, mag, OpticStateData.DEFAULT, att,
                degradedParts, new C2SClearStepPacket(5, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER)).actionAccepted());
        assertFalse(WeaponFsmEngine.handleMagOp(m4a1, rupturedState, rupturedFault, mag, null, OpticStateData.DEFAULT, att,
                degradedParts, new C2SMagOpPacket(6, C2SMagOpPacket.MagOp.EJECT_MAG)).actionAccepted());

        // 2. Same-weapon black-powder squib induction + follow-up CHAMBER_RUPTURE on M357 + ammo_357_bp (including ht=1)
        WeaponSpec m357 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M357_SERVICE);
        MagazineStateData bpMag = MagazineOps.createFilled(m357.caliberId(), 6, MigCanonicalCatalog.AMMO_357_BP, 5);
        WeaponStateData bpReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_357_BP,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        ServicePartsData m357Ht1Parts = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(mig("barrel_pistol_match"), 0, 8, 1)
        );
        var squibInduce = WeaponFireCoordinator.resolveFire(
                2, 0, m357, bpReady, HiddenFaultData.NONE, bpMag, OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, m357Ht1Parts, new C2SFirePacket(7, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 210L, 55, 1L, false
        );
        assertFalse(squibInduce.chamberRuptured());
        assertFalse(squibInduce.shotFired());
        assertEquals(FaultType.SQUIB_LOAD, squibInduce.fsmResult().hiddenFault().faultType());

        var m357SameWeaponRupture = WeaponFireCoordinator.resolveFire(
                2, 0, m357, squibInduce.fsmResult().state(), squibInduce.fsmResult().hiddenFault(),
                squibInduce.fsmResult().magazine(), OpticStateData.DEFAULT,
                AttachmentsData.EMPTY, m357Ht1Parts, new C2SFirePacket(8, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 211L, 0, 1L, false
        );
        assertTrue(m357SameWeaponRupture.chamberRuptured(),
                "Same-weapon M357 + ammo_357_bp follow-up with ht=1 barrel must rupture on uncleared SQUIB_LOAD");
        assertTrue(m357SameWeaponRupture.shooterDamageMilliHp() >= 6_000);
        assertEquals(FaultType.CHAMBER_RUPTURE, m357SameWeaponRupture.fsmResult().hiddenFault().faultType());

        // 2b. Same-weapon low-pressure black-powder squib follow-up CHAMBER_RUPTURE on M870 + ammo_12ga_buck00_bp (ht=1)
        WeaponSpec m870 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M870);
        MagazineStateData m870Mag = MagazineOps.createFilled(m870.caliberId(), 8, MigCanonicalCatalog.AMMO_12GA_BUCK00_BP, 5);
        WeaponStateData m870SquibReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.PUMP, MigCanonicalCatalog.AMMO_12GA_BUCK00_BP,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        ServicePartsData m870Ht1Parts = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(mig("barrel_shotgun_std"), 0, 8, 1)
        );
        var m870SameWeaponRupture = WeaponFireCoordinator.resolveFire(
                2, 0, m870, m870SquibReady, new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 215L),
                m870Mag, OpticStateData.DEFAULT, AttachmentsData.EMPTY, m870Ht1Parts,
                new C2SFirePacket(9, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 216L, 0, 1L, false
        );
        assertTrue(m870SameWeaponRupture.chamberRuptured(),
                "Same-weapon M870 + ammo_12ga_buck00_bp (55 MPa) with ht=1 barrel must rupture on uncleared SQUIB_LOAD");
        assertEquals(FaultType.CHAMBER_RUPTURE, m870SameWeaponRupture.fsmResult().hiddenFault().faultType());

        // Mag reload alone MUST NOT clear SQUIB_LOAD
        var reloadWhileSquib = WeaponFsmEngine.handleReload(
                m4a1,
                new WeaponStateData(WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                        MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE),
                new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 220L),
                mag, mag, OpticStateData.DEFAULT, att,
                new C2SReloadPacket(8, C2SReloadPacket.ReloadOp.TAC_RELOAD), 221L
        );
        assertTrue(reloadWhileSquib.actionAccepted());
        assertEquals(FaultType.SQUIB_LOAD, reloadWhileSquib.hiddenFault().faultType());

        // Firing again with uncleared SQUIB_LOAD triggers CHAMBER_RUPTURE even with faultRoll10k = 0
        WeaponStateData m4SquibReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var squibRupture = WeaponFireCoordinator.resolveFire(
                3, 0, m4a1, m4SquibReady, new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 220L),
                mag, OpticStateData.DEFAULT, att, ServicePartsData.EMPTY,
                new C2SFirePacket(9, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 225L, 0, 1L, false
        );
        assertTrue(squibRupture.chamberRuptured(), "Firing into uncleared SQUIB_LOAD must rupture even at faultRoll10k=0");
        assertTrue(squibRupture.shooterDamageMilliHp() >= 6_000);
        assertEquals(FaultType.CHAMBER_RUPTURE, squibRupture.fsmResult().hiddenFault().faultType());
        assertTrue(squibRupture.spawnedProjectiles().isEmpty());

        // Clearing SQUIB_LOAD via RACK_OR_CLEAR (or BOLT_LOCK) avoids rupture and allows safe firing
        var squibCleared = WeaponFsmEngine.handleClearStep(
                m4a1, m4SquibReady, new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 220L),
                mag, OpticStateData.DEFAULT, att,
                new C2SClearStepPacket(10, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(squibCleared.actionAccepted());
        assertEquals(HiddenFaultData.NONE, squibCleared.hiddenFault());
        assertNull(squibCleared.ejectedAmmoId());

        var safeAfterClear = WeaponFireCoordinator.resolveFire(
                3, 0, m4a1, squibCleared.state(), squibCleared.hiddenFault(),
                squibCleared.magazine(), OpticStateData.DEFAULT, att, ServicePartsData.EMPTY,
                new C2SFirePacket(11, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 226L, 9_999, 1L, false
        );
        assertFalse(safeAfterClear.chamberRuptured());
        assertTrue(safeAfterClear.shotFired());
        assertEquals(1, safeAfterClear.spawnedProjectiles().size());
    }

    @Test
    void independentFteFaultHasDedicatedThermalAndExtractorTriggers() {
        WeaponSpec m240b = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M240B);
        WeaponSpec m870 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M870);
        assertNotEquals(FaultType.STOVEPIPE, FaultType.FTE);
        assertTrue(m240b.baseFaultRatesPer10k().getOrDefault(FaultType.FTE, 0) > 0);
        assertTrue(m870.baseFaultRatesPer10k().getOrDefault(FaultType.FTE, 0) > 0);

        // Distinct bolt offset cue for FTE (2_000) vs STOVEPIPE (4_500)
        WeaponStateData faulted = new WeaponStateData(
                WeaponFsmState.FAULTED, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        assertEquals(2_000, WeaponFsmEngine.computeBoltOffsetBp(m240b, faulted, new HiddenFaultData(FaultType.FTE, 0, 1L)));
        assertEquals(4_500, WeaponFsmEngine.computeBoltOffsetBp(m240b, faulted, new HiddenFaultData(FaultType.STOVEPIPE, 0, 1L)));

        // Thermal chamber-grip + worn bolt_carrier extractor triggers FTE at a roll where cold/mint fires cleanly
        MagazineStateData beltMag = MagazineOps.createFilled(m240b.caliberId(), 100, MigCanonicalCatalog.AMMO_762X51_M80, 20);
        AttachmentsData beltAtt = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M240B_100);
        WeaponStateData coldMint = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var coldRes = WeaponFsmEngine.handleFire(
                m240b, coldMint, HiddenFaultData.NONE, beltMag, OpticStateData.DEFAULT, beltAtt,
                ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false), 300L, 15
        );
        assertFalse(coldRes.hiddenFault().isFaulted(), "Cold/mint M240B must fire cleanly at roll=15");

        ServicePartsData wornExtractor = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BOLT_CARRIER,
                new InstalledServicePart(mig("bolt_carrier_group"), 9_500, 6, 0)
        );
        WeaponStateData hotChamber = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                5_500, 0, 0, false, 0, 0, FaultType.NONE
        );
        var hotRes = WeaponFsmEngine.handleFire(
                m240b, hotChamber, HiddenFaultData.NONE, beltMag, OpticStateData.DEFAULT, beltAtt,
                wornExtractor, new C2SFirePacket(2, 0, 0, 0, false), 301L, 15
        );
        assertEquals(FaultType.FTE, hotRes.hiddenFault().faultType(),
                "Hot chamber + worn bolt carrier must scale FTE trigger independently at roll=15");

        // FTE is Level 2: rejects plain R, clears via Alt+R (BOLT_LOCK) without returning ammo
        var plainR = WeaponFsmEngine.handleReload(
                m240b, hotRes.state(), hotRes.hiddenFault(), hotRes.magazine(), null,
                OpticStateData.DEFAULT, beltAtt, wornExtractor,
                new C2SReloadPacket(3, C2SReloadPacket.ReloadOp.TAC_RELOAD), 302L
        );
        assertFalse(plainR.actionAccepted());
        var altR = WeaponFsmEngine.handleReload(
                m240b, hotRes.state(), hotRes.hiddenFault(), hotRes.magazine(), null,
                OpticStateData.DEFAULT, beltAtt, wornExtractor,
                new C2SReloadPacket(4, C2SReloadPacket.ReloadOp.BOLT_LOCK), 303L
        );
        assertTrue(altR.actionAccepted());
        assertEquals(HiddenFaultData.NONE, altR.hiddenFault());
        assertNull(altR.ejectedAmmoId());
    }

    @Test
    void wearSeizureAt10000BpLocksFiringPreservingItemAndAllowsUnload() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        AttachmentsData att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);

        // 9_999 bp barrel wear still fires
        WeaponStateData nearLimit = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 9_999, 0, false, 0, 0, FaultType.NONE
        );
        assertFalse(WeaponFsmEngine.isWornOutLocked(nearLimit, ServicePartsData.EMPTY));
        assertTrue(WeaponFsmEngine.handleFire(m4a1, nearLimit, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, att,
                ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false), 400L, 9_999).shotFired());

        // 10_000 bp barrel wear locks firing while preserving chambered round, magazine, and UNLOAD_CHAMBER
        WeaponStateData wornBarrel = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 10_000, 0, false, 0, 0, FaultType.NONE
        );
        assertTrue(WeaponFsmEngine.isWornOutLocked(wornBarrel, ServicePartsData.EMPTY));
        var lockedFire = WeaponFireCoordinator.resolveFire(
                1, 0, m4a1, wornBarrel, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, att, ServicePartsData.EMPTY,
                new C2SFirePacket(2, 0, 0, 0, false), 0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, 401L, 9_999, 1L, false
        );
        assertFalse(lockedFire.fsmResult().actionAccepted());
        assertFalse(lockedFire.shotFired());
        assertTrue(lockedFire.fsmResult().soundClick());
        assertTrue(lockedFire.spawnedProjectiles().isEmpty());
        assertEquals(MigCanonicalCatalog.AMMO_556_M855, lockedFire.fsmResult().state().chamberedAmmoId());
        assertEquals(10, lockedFire.fsmResult().magazine().count());

        var unloadWorn = WeaponFsmEngine.handleClearStep(
                m4a1, wornBarrel, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, att, ServicePartsData.EMPTY,
                new C2SClearStepPacket(3, C2SClearStepPacket.ClearOp.UNLOAD_CHAMBER)
        );
        assertTrue(unloadWorn.actionAccepted());
        assertEquals(MigCanonicalCatalog.AMMO_556_M855, unloadWorn.ejectedAmmoId());

        // Each of the 4 ServicePartSlots at 10_000 bp individually locks firing
        WeaponStateData mintState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        for (var entry : List.of(
                Map.entry(ServicePartSlot.BARREL, "barrel_rifle_std"),
                Map.entry(ServicePartSlot.BOLT_CARRIER, "bolt_carrier_group"),
                Map.entry(ServicePartSlot.TRIGGER_GROUP, "trigger_assembly"),
                Map.entry(ServicePartSlot.RECOIL_SPRING, "recoil_spring_std")
        )) {
            ServicePartsData wornPart = ServicePartsData.EMPTY.withPart(
                    entry.getKey(),
                    new InstalledServicePart(mig(entry.getValue()), MigConstants.BP_ONE, 8, 0)
            );
            assertTrue(WeaponFsmEngine.isWornOutLocked(mintState, wornPart),
                    entry.getKey() + " at 10_000 bp must lock firing");
            var res = WeaponFsmEngine.handleFire(
                    m4a1, mintState, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, att, wornPart,
                    new C2SFirePacket(4, 0, 0, 0, false), 410L, 9_999
            );
            assertFalse(res.actionAccepted(), entry.getKey() + " at 10_000 bp must block handleFire");
            assertFalse(res.shotFired());
            assertTrue(res.soundClick());
        }
    }

    @Test
    void hyperBurstAndTickBurstFollowUpPreserveShotOneOnShotTwoFailure() {
        WeaponSpec an94 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_an94_hb"));
        ResourceLocation ammo545Ps = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_ps");
        ResourceLocation ammo545Bp = ResourceLocation.fromNamespaceAndPath("mig", "ammo_545x39_bp");
        AttachmentsData anAtt = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, mig("mag_545_30"));

        // 1. Real AN-94 mixed-ammo hyper-burst preserves per-shot ammoId in firing order
        MagazineStateData mixedMag = MagazineOps.loadMixedSequence(
                MagazineOps.createEmpty(an94.caliberId(), 30),
                List.of(MigCanonicalCatalog.requireAmmo(ammo545Bp))
        ).updated();
        WeaponStateData mixedReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        var mixedRes = WeaponFireCoordinator.resolveFire(
                1, 0, an94, mixedReady, HiddenFaultData.NONE, mixedMag, OpticStateData.DEFAULT,
                anAtt, ServicePartsData.EMPTY, new C2SFirePacket(1, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 10L, 9_999, 1L, false
        );
        assertEquals(2, mixedRes.firedShots().size());
        assertEquals(ammo545Ps, mixedRes.firedShots().get(0).ammoId());
        assertEquals(ammo545Bp, mixedRes.firedShots().get(1).ammoId());
        assertEquals(2, mixedRes.spawnedProjectiles().size());

        // 2. Real AN-94 hyper-burst: Shot 1 fires cleanly, Shot 2 heats over degraded barrel safe pressure -> CHAMBER_RUPTURE
        //    Shot 1 MUST remain in firedShots & spawnedProjectiles while Shot 2 rupture state is preserved.
        ServicePartsData degradedBarrel = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL,
                new InstalledServicePart(mig("barrel_rifle_std"), 9_500, 0, 2)
        );
        WeaponStateData edgeTempReady = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                MigConstants.AMBIENT_TEMP_01K, 9_500, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData anMag = MagazineOps.createFilled(an94.caliberId(), 30, ammo545Ps, 10);
        var anRuptureShot2 = WeaponFireCoordinator.resolveFire(
                1, 0, an94, edgeTempReady, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                anAtt, degradedBarrel, new C2SFirePacket(2, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 0, 2, 20L, 9_999, 1L, false
        );
        assertTrue(anRuptureShot2.shotFired(), "Shot 1 fired, so shotFired() must remain true");
        assertEquals(1, anRuptureShot2.firedShots().size(), "Shot 1 payload must not be dropped when Shot 2 ruptures");
        assertEquals(1, anRuptureShot2.spawnedProjectiles().size());
        assertEquals(ammo545Ps, anRuptureShot2.firedShots().get(0).ammoId());
        assertEquals(anRuptureShot2.firedShots().get(0).internalSolution(), anRuptureShot2.internalSolution(),
                "internalSolution() must stay Shot 1's fired solution when Shot 2 ruptures");
        assertTrue(anRuptureShot2.chamberRuptured(), "Shot 2 must report CHAMBER_RUPTURE");
        assertTrue(anRuptureShot2.shooterDamageMilliHp() >= 6_000);
        assertEquals(FaultType.CHAMBER_RUPTURE, anRuptureShot2.fsmResult().hiddenFault().faultType());
        assertEquals(WeaponFsmState.FAULTED, anRuptureShot2.fsmResult().state().fsmState());
        assertTrue(anRuptureShot2.fsmResult().state().boltLocked());
        assertEquals(9, anRuptureShot2.fsmResult().magazine().count());

        // 3. Real AN-94 hyper-burst: Shot 1 pushes barrelWearBp 9_999 -> 10_000, Shot 2 hits wear lockout; Shot 1 preserved
        WeaponStateData nearSeizure = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                MigConstants.AMBIENT_TEMP_01K, 9_999, 0, false, 0, 0, FaultType.NONE
        );
        var wearLockShot2 = WeaponFireCoordinator.resolveFire(
                1, 0, an94, nearSeizure, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                anAtt, ServicePartsData.EMPTY, new C2SFirePacket(3, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 25L, 9_999, 1L, false
        );
        assertTrue(wearLockShot2.shotFired());
        assertEquals(1, wearLockShot2.firedShots().size());
        assertEquals(1, wearLockShot2.spawnedProjectiles().size());
        assertEquals(10_000, wearLockShot2.fsmResult().state().barrelWearBp());
        assertEquals(0, wearLockShot2.fsmResult().state().burstRemaining());
        assertTrue(wearLockShot2.fsmResult().soundClick());

        // 4. tickWeapon burst follow-up hitting CHAMBER_RUPTURE on Shot 2 preserves Shot 1
        WeaponStateData tickEdgeState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                MigConstants.AMBIENT_TEMP_01K, 9_500, 0, false, 0, 0, FaultType.NONE, 2, 0
        );
        var tickRuptureShot2 = WeaponFireCoordinator.tickWeapon(
                1, 0, an94, tickEdgeState, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                anAtt, degradedBarrel, 0L, 1_620_000L, 0L, 0, 0, 0, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 0, 2, 30L, 9_999, false, false
        );
        assertTrue(tickRuptureShot2.burstShotFired());
        assertEquals(1, tickRuptureShot2.firedShots().size());
        assertEquals(1, tickRuptureShot2.cookOffProjectiles().size());
        assertEquals(tickRuptureShot2.firedShots().get(0).internalSolution(), tickRuptureShot2.cookOffInternalSolution(),
                "cookOffInternalSolution() must stay Shot 1's fired solution when Shot 2 ruptures");
        assertTrue(tickRuptureShot2.chamberRuptured());
        assertEquals(FaultType.CHAMBER_RUPTURE, tickRuptureShot2.fsmResult().hiddenFault().faultType());
        assertTrue(tickRuptureShot2.fsmResult().state().boltLocked());

        // 5. Hyper-burst (resolveFire & tickWeapon) hitting MISFIRE and SQUIB_LOAD on Shot 2 preserves Shot 1
        for (FaultType shot2Fault : List.of(FaultType.MISFIRE, FaultType.SQUIB_LOAD)) {
            WeaponSpec faultHyper = new WeaponSpec(
                    an94.id(), an94.displayName(), an94.tier(), an94.caliberId(), an94.barrelMm(),
                    an94.feedAction(), false, an94.fireModes(), an94.rpm(), an94.railStandards(), an94.capacity(),
                    Map.of(shot2Fault, 4_000), an94.slots(), an94.baseDispersion001Mrad(), an94.thermalMassJPerK(),
                    an94.handling()
            );
            WeaponStateData cleanBurst = new WeaponStateData(
                    WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
            );
            // Roll 4_400: Shot 1 (fouling=0, wear=0) -> threshold 4_400 (fires cleanly); Shot 2 (fouling=5, wear=2) -> threshold 4_401 (faults!)
            var rf = WeaponFireCoordinator.resolveFire(
                    1, 0, faultHyper, cleanBurst, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                    anAtt, ServicePartsData.EMPTY, new C2SFirePacket(4, 0, 0, 0, false),
                    0L, 1_620_000L, 0L, 2_000_000L,
                    MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 40L, 4_400, 1L, false
            );
            assertTrue(rf.shotFired(), "resolveFire Shot 1 must count as fired when Shot 2 hits " + shot2Fault);
            assertEquals(1, rf.firedShots().size(), "resolveFire must keep Shot 1 when Shot 2 hits " + shot2Fault);
            assertEquals(1, rf.spawnedProjectiles().size());
            assertEquals(shot2Fault, rf.fsmResult().hiddenFault().faultType());
            assertFalse(rf.chamberRuptured());

            WeaponStateData tickCleanBurst = new WeaponStateData(
                    WeaponFsmState.READY, FireMode.BURST, ammo545Ps,
                    MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE, 2, 0
            );
            var tf = WeaponFireCoordinator.tickWeapon(
                    1, 0, faultHyper, tickCleanBurst, HiddenFaultData.NONE, anMag, OpticStateData.DEFAULT,
                    anAtt, ServicePartsData.EMPTY, 0L, 1_620_000L, 0L, 0, 0, 0, 2_000_000L,
                    MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 50L, 4_400, false, false
            );
            assertTrue(tf.burstShotFired(), "tickWeapon Shot 1 must remain flagged when Shot 2 hits " + shot2Fault);
            assertEquals(1, tf.firedShots().size(), "tickWeapon must keep Shot 1 when Shot 2 hits " + shot2Fault);
            assertEquals(1, tf.cookOffProjectiles().size());
            assertEquals(shot2Fault, tf.fsmResult().hiddenFault().faultType());
            assertFalse(tf.chamberRuptured());
        }
    }

    @Test
    void safePressureWearSyncHeatTreatmentCookOffLockoutAndOpenBoltSquib() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        MagazineStateData mag = MagazineOps.createFilled(m4a1.caliberId(), 30, MigCanonicalCatalog.AMMO_556_M855, 10);
        AttachmentsData att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M4A1_30);

        // 1. computeMaxSafePressurePa honors receiver mi:heat_treatment when barrel == null
        WeaponStateData mintState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        long safeHt0 = WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, mintState, ServicePartsData.EMPTY, 8, 0);
        long safeHt1 = WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, mintState, ServicePartsData.EMPTY, 8, 1);
        long safeHt2 = WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, mintState, ServicePartsData.EMPTY, 8, 2);
        long safeHt3 = WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, mintState, ServicePartsData.EMPTY, 8, 3);
        assertTrue(safeHt1 > safeHt3 && safeHt3 > safeHt0 && safeHt0 > safeHt2,
                "Receiver heat treatment must scale safe pressure when no barrel service part is installed");

        // 2. computeMaxSafePressurePa uses max(barrel.wearBp, state.barrelWearBp)
        WeaponStateData wornState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 8_000, 0, false, 0, 0, FaultType.NONE
        );
        ServicePartsData freshBarrel = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_rifle_std"), 1_000, 8, 0)
        );
        ServicePartsData wornBarrelPart = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_rifle_std"), 8_000, 8, 0)
        );
        assertEquals(
                WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, mintState, wornBarrelPart, 8, 0),
                WeaponFireCoordinator.computeMaxSafePressurePa(m4a1, wornState, freshBarrel, 8, 0),
                "computeMaxSafePressurePa must use max(barrel.wearBp, state.barrelWearBp)"
        );

        // 3. applyShotWear never lowers a higher SERVICE_PARTS.BARREL.wearBp(), and keeps both in sync
        WeaponStateData lowStateWear = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                MigConstants.AMBIENT_TEMP_01K, 1_000, 0, false, 0, 0, FaultType.NONE
        );
        var shotRes = WeaponFsmEngine.handleFire(
                m4a1, lowStateWear, HiddenFaultData.NONE, mag, OpticStateData.DEFAULT, att,
                wornBarrelPart, new C2SFirePacket(1, 0, 0, 0, false), 100L, 9_999
        );
        assertTrue(shotRes.shotFired());
        int postBarrelWear = shotRes.serviceParts().get(ServicePartSlot.BARREL).wearBp();
        assertTrue(postBarrelWear > 8_000, "applyShotWear must never lower higher installed barrel wear, got " + postBarrelWear);
        assertEquals(postBarrelWear, shotRes.state().barrelWearBp(), "state.barrelWearBp and BARREL part wear must stay synced");

        // 4. rollMalfunction uses max(barrel.wearBp, state.barrelWearBp) when state wear is lower
        WeaponSpec m240b = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M240B);
        MagazineStateData belt = MagazineOps.createFilled(m240b.caliberId(), 100, MigCanonicalCatalog.AMMO_762X51_M80, 10);
        AttachmentsData beltAtt = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, MigCanonicalCatalog.PART_MAG_M240B_100);
        WeaponStateData m240ZeroStateWear = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        // Fresh barrel_heavy_match: FTF=7, FTE=5 (cursor=12). Worn barrel (8_000 bp, state=0): conditionScaleBp=14_000 -> FTF=10, FTE=10 (cursor=20).
        ServicePartsData m240FreshPart = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_heavy_match"), 0, 8, 0));
        ServicePartsData m240WornPart = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_heavy_match"), 8_000, 8, 0));
        var m240FreshBarrel = WeaponFsmEngine.handleFire(
                m240b, m240ZeroStateWear, HiddenFaultData.NONE, belt, OpticStateData.DEFAULT, beltAtt,
                m240FreshPart, new C2SFirePacket(2, 0, 0, 0, false), 101L, 12
        );
        assertEquals(FaultType.NONE, m240FreshBarrel.hiddenFault().faultType());
        var m240WornBarrel = WeaponFsmEngine.handleFire(
                m240b, m240ZeroStateWear, HiddenFaultData.NONE, belt, OpticStateData.DEFAULT, beltAtt,
                m240WornPart, new C2SFirePacket(3, 0, 0, 0, false), 102L, 12
        );
        assertEquals(FaultType.FTE, m240WornBarrel.hiddenFault().faultType(),
                "rollMalfunction must reflect higher installed BARREL wear even when state.barrelWearBp() == 0");
        // Verify conditionScaleBp itself (FTF is unaffected by barrel ftfModBp): roll=9 misses FTF (7) when fresh, hits FTF (10) when barrel=8_000
        var m240FreshRoll9 = WeaponFsmEngine.handleFire(
                m240b, m240ZeroStateWear, HiddenFaultData.NONE, belt, OpticStateData.DEFAULT, beltAtt,
                m240FreshPart, new C2SFirePacket(3, 0, 0, 0, false), 103L, 9
        );
        var m240WornRoll9 = WeaponFsmEngine.handleFire(
                m240b, m240ZeroStateWear, HiddenFaultData.NONE, belt, OpticStateData.DEFAULT, beltAtt,
                m240WornPart, new C2SFirePacket(3, 0, 0, 0, false), 104L, 9
        );
        assertNotEquals(FaultType.FAILURE_TO_FEED, m240FreshRoll9.hiddenFault().faultType());
        assertEquals(FaultType.FAILURE_TO_FEED, m240WornRoll9.hiddenFault().faultType(),
                "conditionScaleBp in rollMalfunction must include higher installed BARREL wear");

        // 5. 10_000 bp wear blocks cook-off discharge (both barrelWearBp and SERVICE_PARTS.BARREL, even with cookOffTicks == 1)
        WeaponStateData hotWornBarrel = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                5_000, 10_000, 0, false, 0, 1, FaultType.NONE
        );
        var blockedCook1 = WeaponFsmEngine.tick(m4a1, hotWornBarrel, HiddenFaultData.NONE, mag,
                OpticStateData.DEFAULT, att, ServicePartsData.EMPTY, 200L);
        assertFalse(blockedCook1.cookOffFired(), "10_000 bp barrelWearBp must block cook-off discharge");
        assertEquals(0, blockedCook1.state().cookOffTicks());
        assertTrue(blockedCook1.state().barrelTemp01K() < 5_000, "Barrel must still cool while wear-locked");

        WeaponStateData hotWornPartState = new WeaponStateData(
                WeaponFsmState.READY, FireMode.SEMI, MigCanonicalCatalog.AMMO_556_M855,
                5_000, 0, 0, false, 0, 1, FaultType.NONE
        );
        ServicePartsData seizedBarrel = ServicePartsData.EMPTY.withPart(
                ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_rifle_std"), MigConstants.BP_ONE, 8, 0)
        );
        var blockedCook2 = WeaponFsmEngine.tick(m4a1, hotWornPartState, HiddenFaultData.NONE, mag,
                OpticStateData.DEFAULT, att, seizedBarrel, 201L);
        assertFalse(blockedCook2.cookOffFired(), "10_000 bp SERVICE_PARTS.BARREL must block cook-off discharge");
        assertEquals(0, blockedCook2.state().cookOffTicks());

        // 6. Open-bolt SQUIB_LOAD on weapon_m3_grease + ammo_45acp_bp (induction, empty-mag clear -> BOLT_LOCKED_EMPTY, follow-up rupture)
        WeaponSpec m3 = MigCanonicalCatalog.requireWeapon(ResourceLocation.fromNamespaceAndPath("mig", "weapon_m3_grease"));
        ResourceLocation ammo45Bp = ResourceLocation.fromNamespaceAndPath("mig", "ammo_45acp_bp");
        AttachmentsData m3Att = AttachmentsData.EMPTY.withSlot(AttachmentSlot.MAGAZINE, mig("mag_45acp_30"));
        WeaponStateData m3Ready = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );
        MagazineStateData m3OneRound = MagazineOps.createFilled(m3.caliberId(), 30, ammo45Bp, 1);
        // M3 FTF=14, FTE=8, ammo_45acp_bp blackPowder (+2 SQUIB_LOAD), fouling=34_000 -> FTF=47, FTE=27 (cursor=74), SQUIB_LOAD=6 (cursor=80)
        var m3Squib = WeaponFireCoordinator.resolveFire(
                1, 0, m3, m3Ready, HiddenFaultData.NONE, m3OneRound, OpticStateData.DEFAULT,
                m3Att, ServicePartsData.EMPTY, new C2SFirePacket(5, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 300L, 75, 1L, false
        );
        assertEquals(FaultType.SQUIB_LOAD, m3Squib.fsmResult().hiddenFault().faultType());
        assertFalse(m3Squib.shotFired());
        assertEquals(WeaponFsmState.BOLT_LOCKED_EMPTY, m3Squib.fsmResult().state().fsmState());
        assertTrue(m3Squib.fsmResult().state().boltLocked());

        // Clearing open-bolt SQUIB_LOAD on empty mag keeps BOLT_LOCKED_EMPTY & boltLocked = true
        var m3ClearedEmpty = WeaponFsmEngine.handleClearStep(
                m3, m3Squib.fsmResult().state(), m3Squib.fsmResult().hiddenFault(),
                m3Squib.fsmResult().magazine(), OpticStateData.DEFAULT, m3Att, ServicePartsData.EMPTY,
                new C2SClearStepPacket(6, C2SClearStepPacket.ClearOp.RACK_OR_CLEAR)
        );
        assertTrue(m3ClearedEmpty.actionAccepted());
        assertEquals(HiddenFaultData.NONE, m3ClearedEmpty.hiddenFault());
        assertEquals(WeaponFsmState.BOLT_LOCKED_EMPTY, m3ClearedEmpty.state().fsmState());
        assertTrue(m3ClearedEmpty.state().boltLocked());
        assertNull(m3ClearedEmpty.ejectedAmmoId());

        // Firing into uncleared open-bolt SQUIB_LOAD with ammo_45acp_bp ruptures
        MagazineStateData m3FiveRounds = MagazineOps.createFilled(m3.caliberId(), 30, ammo45Bp, 5);
        var m3Rupture = WeaponFireCoordinator.resolveFire(
                1, 0, m3, m3Ready, new HiddenFaultData(FaultType.SQUIB_LOAD, 0, 300L), m3FiveRounds,
                OpticStateData.DEFAULT, m3Att, ServicePartsData.EMPTY, new C2SFirePacket(7, 0, 0, 0, false),
                0L, 1_620_000L, 0L, 2_000_000L,
                MigConstants.AMBIENT_TEMP_01K, 8, MigConstants.DEFAULT_HEAT_TREATMENT, 301L, 9_999, 1L, false
        );
        assertTrue(m3Rupture.chamberRuptured());
        assertEquals(FaultType.CHAMBER_RUPTURE, m3Rupture.fsmResult().hiddenFault().faultType());

        // 7. BARREL wear scales FTE (not STOVEPIPE), RECOIL_SPRING wear scales STOVEPIPE (not FTE)
        MigCanonicalCatalog.ServicePartEffects wornBarrelEff = MigCanonicalCatalog.aggregateServiceParts(
                ServicePartsData.EMPTY.withPart(ServicePartSlot.BARREL, new InstalledServicePart(mig("barrel_rifle_std"), 8_000, 8, 0))
        );
        assertTrue(wornBarrelEff.fteModBp() > MigConstants.BP_ONE, "BARREL wear must scale FTE");
        assertEquals(MigConstants.BP_ONE, wornBarrelEff.stovepipeModBp(), "BARREL wear must not scale STOVEPIPE");

        MigCanonicalCatalog.ServicePartEffects wornSpringEff = MigCanonicalCatalog.aggregateServiceParts(
                ServicePartsData.EMPTY.withPart(ServicePartSlot.RECOIL_SPRING, new InstalledServicePart(mig("recoil_spring_std"), 8_000, 8, 0))
        );
        assertTrue(wornSpringEff.stovepipeModBp() > MigConstants.BP_ONE, "RECOIL_SPRING wear must scale STOVEPIPE");
        assertEquals(MigConstants.BP_ONE, wornSpringEff.fteModBp(), "RECOIL_SPRING wear must not scale FTE");
    }
}
