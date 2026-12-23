package io.github.muxue1230.mig.weapon;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.C2SFirePacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import io.github.muxue1230.mig.weapon.lean.LeanKinematics;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import io.github.muxue1230.mig.weapon.service.WeaponFireCoordinator;
import io.github.muxue1230.mig.weapon.thermal.BarrelThermalModel;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LameAndThermalTest {
    @Test
    void barrelHeatingAndNewtonCoolingConvergeToAmbient() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        AmmoSpec m855 = MigCanonicalCatalog.requireAmmo(MigCanonicalCatalog.AMMO_556_M855);

        int temp = MigConstants.AMBIENT_TEMP_01K;
        for (int i = 0; i < 40; i++) {
            temp = BarrelThermalModel.applyShotHeat(temp, m4a1, m855);
        }
        assertTrue(temp > MigConstants.COOK_OFF_TEMP_01K,
                "40 rapid 5.56 shots should heat M4A1 barrel past 170C (4432): got " + temp);

        int cooled = temp;
        for (int t = 0; t < 2_000; t++) {
            cooled = BarrelThermalModel.coolOneTick(cooled, MigConstants.AMBIENT_TEMP_01K, BarrelThermalModel.DEFAULT_COOL_RATE_BP);
        }
        assertEquals(MigConstants.AMBIENT_TEMP_01K, cooled);
    }

    @Test
    void closedBoltCooksOffAtCookOffThreshold() {
        WeaponSpec m4a1 = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M4A1);
        assertFalse(m4a1.openBolt());

        MagazineStateData mag = MagazineOps.createEmptyForWeapon(m4a1);
        WeaponStateData hotChambered = new WeaponStateData(
                WeaponFsmState.READY,
                FireMode.SEMI,
                MigCanonicalCatalog.AMMO_556_M855,
                4_650, // > 4432 (170°C)
                0,
                0,
                false,
                0,
                0,
                FaultType.NONE
        );

        WeaponFireCoordinator.TickResolution firstTick = WeaponFireCoordinator.tickWeapon(
                1, 0, m4a1, hotChambered, HiddenFaultData.NONE, mag,
                OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                0L, 1_620_000L, 0L, 0, 0, MigConstants.DEFAULT_WORKMANSHIP, 1L
        );
        int armedTicks = firstTick.fsmResult().state().cookOffTicks();
        assertTrue(armedTicks >= BarrelThermalModel.MIN_COOK_OFF_TICKS
                        && armedTicks <= BarrelThermalModel.MAX_COOK_OFF_TICKS,
                "Cook-off timer must arm in [20, 60], got " + armedTicks);

        WeaponStateData cur = firstTick.fsmResult().state();
        boolean cookedOff = false;
        for (int i = 0; i < 65; i++) {
            WeaponFireCoordinator.TickResolution res = WeaponFireCoordinator.tickWeapon(
                    1, 0, m4a1, cur, HiddenFaultData.NONE, mag,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    0L, 1_620_000L, 0L, 0, 0, MigConstants.DEFAULT_WORKMANSHIP, 2L + i
            );
            cur = res.fsmResult().state();
            if (res.fsmResult().cookOffFired()) {
                cookedOff = true;
                assertFalse(res.cookOffProjectiles().isEmpty());
                assertFalse(res.ballisticEvents().isEmpty());
                assertNull(cur.chamberedAmmoId());
                break;
            }
        }
        assertTrue(cookedOff, "Closed-bolt M4A1 with chambered round >= 4432 (170C) must cook off");
    }

    @Test
    void m240bOpenBoltIsCookOffImmuneAboveThreshold() {
        WeaponSpec m240b = MigCanonicalCatalog.requireWeapon(MigCanonicalCatalog.WEAPON_M240B);
        assertTrue(m240b.openBolt());

        MagazineStateData belt = MagazineOps.createFilled(
                m240b.caliberId(), m240b.capacity(), MigCanonicalCatalog.AMMO_762X51_M80, 60
        );
        WeaponStateData state = new WeaponStateData(
                WeaponFsmState.READY, FireMode.AUTO, null,
                MigConstants.AMBIENT_TEMP_01K, 0, 0, false, 0, 0, FaultType.NONE
        );

        // Fire 50 rounds continuously to push barrel temperature well above 4432 (170°C)
        long tick = 0L;
        for (int shot = 0; shot < 50; shot++) {
            WeaponFireCoordinator.FireResolution fireRes = WeaponFireCoordinator.resolveFire(
                    2, 0, m240b, state, HiddenFaultData.NONE, belt,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    new C2SFirePacket(shot, 0, 0, 0, false),
                    0L, 1_620_000L, 0L, 1_000_000L,
                    MigConstants.AMBIENT_TEMP_01K, MigConstants.DEFAULT_WORKMANSHIP,
                    tick++, 9_999, 100L + shot
            );
            assertTrue(fireRes.shotFired());
            state = fireRes.fsmResult().state();
            belt = fireRes.fsmResult().magazine();
            assertNull(state.chamberedAmmoId(), "Open-bolt M240B leaves chamber empty");

            // Cycle back to READY
            for (int c = 0; c < 4 && state.fsmState() != WeaponFsmState.READY; c++) {
                WeaponFireCoordinator.TickResolution tr = WeaponFireCoordinator.tickWeapon(
                        2, 0, m240b, state, HiddenFaultData.NONE, belt,
                        OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                        0L, 1_620_000L, 0L, 0, 0, MigConstants.DEFAULT_WORKMANSHIP, tick++
                );
                assertFalse(tr.fsmResult().cookOffFired());
                assertEquals(0, tr.fsmResult().state().cookOffTicks());
                state = tr.fsmResult().state();
                belt = tr.fsmResult().magazine();
            }
        }

        assertTrue(state.barrelTemp01K() >= MigConstants.COOK_OFF_TEMP_01K,
                "Expected M240B barrel temp >= 4432 after 50-rd burst, got " + state.barrelTemp01K());

        // Hold idle with hot barrel and live belt for 200 ticks: MUST NEVER cook off
        for (int i = 0; i < 200; i++) {
            WeaponFireCoordinator.TickResolution tr = WeaponFireCoordinator.tickWeapon(
                    2, 0, m240b, state, HiddenFaultData.NONE, belt,
                    OpticStateData.DEFAULT, AttachmentsData.EMPTY,
                    0L, 1_620_000L, 0L, 0, 0, MigConstants.DEFAULT_WORKMANSHIP, tick++
            );
            state = tr.fsmResult().state();
            assertFalse(tr.fsmResult().cookOffFired(), "Open-bolt M240B must never cook off");
            assertEquals(0, state.cookOffTicks(), "Open-bolt M240B must never arm cook-off timer");
        }
    }

    @Test
    void leanAntiClippingClampsOffsetWithRadiusAndClearance() {
        // Full unobstructed lean: ±420_000 μm (±0.42m), ±18° roll
        LeanKinematics.LeanPose fullRight = LeanKinematics.solveFromCenterWallDistance(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 1_000_000L
        );
        assertFalse(fullRight.clipped());
        assertEquals(MigConstants.BP_ONE, fullRight.clampedLeanBp());
        assertEquals(420_000, fullRight.lateralOffsetUm());
        assertEquals(LeanKinematics.MAX_ROLL_001_MRAD, fullRight.roll001Mrad());
        assertEquals(-420_000L, fullRight.eyeXUm()); // yaw=0 looks +Z, right vector is (-1, 0, 0)

        // Wall at 400_000 μm (= 220_000 radius + 180_000 clearance) -> 0 lean allowed
        LeanKinematics.LeanPose blocked = LeanKinematics.solveFromCenterWallDistance(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 400_000L
        );
        assertTrue(blocked.clipped());
        assertEquals(0, blocked.clampedLeanBp());
        assertEquals(0, blocked.lateralOffsetUm());
        assertEquals(0L, blocked.eyeXUm());

        // Wall at 610_000 μm -> 210_000 μm max offset = 5_000 bp (0.21m)
        LeanKinematics.LeanPose partialLeft = LeanKinematics.solveFromCenterWallDistance(
                0L, 1_620_000L, 0L, 0, -MigConstants.BP_ONE, 610_000L
        );
        assertTrue(partialLeft.clipped());
        assertEquals(-5_000, partialLeft.clampedLeanBp());
        assertEquals(-210_000, partialLeft.lateralOffsetUm());
        assertEquals(210_000L, partialLeft.eyeXUm());

        // Sphere-cast overload reserves 180_000 μm clearance
        LeanKinematics.LeanPose sphereClamped = LeanKinematics.solveFromSphereCast(
                0L, 1_620_000L, 0L, 0, MigConstants.BP_ONE, 390_000L
        );
        assertTrue(sphereClamped.clipped());
        assertEquals(5_000, sphereClamped.clampedLeanBp());
        assertEquals(210_000, sphereClamped.lateralOffsetUm());
    }
}
