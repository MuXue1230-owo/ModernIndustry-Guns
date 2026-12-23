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
import io.github.muxue1230.mig.api.spec.PartSpec;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class WeaponFsmAndFaultTest {
    @Test
    void canonicalCatalogHasAllSpecsAndValidatesRails() {
        assertEquals(13, MigCanonicalCatalog.allCalibers().size());
        assertEquals(43, MigCanonicalCatalog.allAmmos().size());
        assertEquals(60, MigCanonicalCatalog.allWeapons().size());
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
                m4a1, state, fault, mag, null, optic, attachments,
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

        // Step 2: G (STRIP_OR_INSERT) -> CLEARING_STAGE_2
        WeaponFsmEngine.FsmStepResult step2 = WeaponFsmEngine.handleMagOp(
                m4a1, step1.state(), step1.hiddenFault(), step1.magazine(), null,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                new C2SMagOpPacket(5, C2SMagOpPacket.MagOp.STRIP_OR_INSERT)
        );
        assertTrue(step2.actionAccepted());
        assertTrue(step2.magazineStripped());
        assertEquals(WeaponFsmState.CLEARING_STAGE_2, step2.state().fsmState());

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
        assertEquals(73, MigCanonicalCatalog.allParts().size());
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

        // 3. AN-94 2-round 1800 RPM hyper-burst fires follow-up round on tick+1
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
        assertEquals(1, a1.fsmResult().state().burstRemaining());
        WeaponFireCoordinator.TickResolution a2 = WeaponFireCoordinator.tickWeapon(
                1, 0, an94, a1.fsmResult().state(), HiddenFaultData.NONE, a1.fsmResult().magazine(),
                OpticStateData.DEFAULT, AttachmentsData.EMPTY, ServicePartsData.EMPTY,
                0, 1_620_000L, 0, 0, 0, MigConstants.AMBIENT_TEMP_01K, 8, 11L, 9_999, false, false
        );
        assertTrue(a2.burstShotFired(), "AN-94 hyper-burst must fire round 2 on tick+1");
        assertEquals(0, a2.fsmResult().state().burstRemaining());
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
}
