package io.github.muxue1230.mig.core;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.compliance.TrademarkGuard;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class TrademarkGuardTest {
    @Test
    void allowsMiArsenalAndCleanTerminology() {
        assertTrue(TrademarkGuard.findViolations(MigConstants.MANUFACTURER + " M4A1 Carbine 5.56x45mm").isEmpty());
        assertTrue(TrademarkGuard.findViolations("MI-ARSENAL Bolt-Action Sniper Rifle 7.62x51mm").isEmpty());
        assertTrue(TrademarkGuard.findViolations("Roller-delayed blowback submachine gun K54-9").isEmpty());
        assertDoesNotThrow(() -> TrademarkGuard.assertCompliant("test", "MI-ARSENAL 4x32 Prism Optic"));
    }

    @Test
    void rejectsProhibitedPrivateTrademarks() {
        assertFalse(TrademarkGuard.findViolations("Gl" + "ock 19").isEmpty());
        assertFalse(TrademarkGuard.findViolations("M-" + "LOK handguard").isEmpty());
        assertFalse(TrademarkGuard.findViolations("Tri" + "jicon AC" + "OG 4x32").isEmpty());
        assertFalse(TrademarkGuard.findViolations("FN " + "M240B").isEmpty());
        assertThrows(IllegalArgumentException.class,
                () -> TrademarkGuard.assertCompliant("weapon", "Bar" + "rett M107"));
        assertFalse(TrademarkGuard.findViolations("optic_vu" + "du_5_25x56").isEmpty());
        assertFalse(TrademarkGuard.findViolations("R" + "MR mini").isEmpty());
        assertFalse(TrademarkGuard.findViolations("U" + "SP-45").isEmpty());
        assertFalse(TrademarkGuard.findViolations("smg_vec" + "tor").isEmpty());
        assertFalse(TrademarkGuard.findViolations("kr" + "ink_bouncy").isEmpty());
        assertFalse(TrademarkGuard.findViolations("Sig Sau" + "er P").isEmpty());
        assertTrue(TrademarkGuard.findViolations("Forward unit vector in micro-units").isEmpty());
        assertTrue(TrademarkGuard.findViolations("MI-ARSENAL MRDS-1 Mini Reflex").isEmpty());
    }
}
