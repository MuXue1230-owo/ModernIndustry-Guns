package io.github.muxue1230.mig.core;

import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.network.S2CWeaponSyncPacket;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.TechTier;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.api.weapon.WeaponFsmState;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.core.data.MigDatapackReloaders;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class MigDataAndSyncRedactionTest {
    @Test
    void streamCodecAndPacketRedactHiddenFaults() {
        WeaponStateData serverFaulted = new WeaponStateData(
                WeaponFsmState.FAULTED,
                FireMode.AUTO,
                ResourceLocation.fromNamespaceAndPath("mig", "ammo_556_m855"),
                4500,
                120,
                340,
                true,
                10,
                35,
                FaultType.DOUBLE_FEED,
                2
        );

        // Server storage preserves cookOffTicks & burstRemaining while stripping diagnosticFaultTag
        WeaponStateData stored = serverFaulted.forServerStorage();
        assertEquals(FaultType.NONE, stored.diagnosticFaultTag());
        assertEquals(35, stored.cookOffTicks());
        assertEquals(2, stored.burstRemaining());

        // StreamCodec redaction check
        ByteBuf buf = Unpooled.buffer();
        MigDataComponents.WEAPON_STATE_STREAM_CODEC.encode(buf, serverFaulted);
        WeaponStateData decoded = MigDataComponents.WEAPON_STATE_STREAM_CODEC.decode(buf);
        assertEquals(WeaponFsmState.FAULTED, decoded.fsmState());
        assertEquals(FaultType.NONE, decoded.diagnosticFaultTag());
        assertEquals(0, decoded.cookOffTicks());
        assertEquals(0, decoded.burstRemaining());
        assertEquals(4500, decoded.barrelTemp01K());

        // Packet redaction check
        S2CWeaponSyncPacket packet = S2CWeaponSyncPacket.fromServerState(7, 0, serverFaulted, 29, 5000);
        assertEquals(FaultType.NONE, packet.hiddenFaultRedacted());

        S2CWeaponSyncPacket direct = new S2CWeaponSyncPacket(
                7, 0, WeaponFsmState.FAULTED, FireMode.SEMI, 5000, true, 4500, 10, FaultType.STOVEPIPE
        );
        assertEquals(FaultType.NONE, direct.hiddenFaultRedacted());
    }

    @Test
    void parsesDatapackDefinitions() {
        ResourceLocation calId = ResourceLocation.fromNamespaceAndPath("mig", "caliber_762x51");
        ResourceLocation ammoId = ResourceLocation.fromNamespaceAndPath("mig", "ammo_762x51_m80");
        ResourceLocation weapId = ResourceLocation.fromNamespaceAndPath("mig", "weapon_m240b");
        ResourceLocation plateId = ResourceLocation.fromNamespaceAndPath("mig", "plate_nij_iv");
        ResourceLocation opticId = ResourceLocation.fromNamespaceAndPath("mig", "optic_lpvo_1_8x24");
        ResourceLocation blockId = ResourceLocation.fromNamespaceAndPath("mig", "concrete");

        MigDatapackReloaders.RegistrySnapshot snap = MigDatapackReloaders.loadAll(
                Map.of(calId, """
                        {"display_name": "7.62x51mm NATO", "bore_um": 7620}
                        """),
                Map.of(ammoId, """
                        {
                          "tier": "r2",
                          "caliber": "mig:caliber_762x51",
                          "proj_mass_mg": 9530,
                          "prop_mass_mg": 2850,
                          "ref_barrel_mm": 508,
                          "ref_velocity_mm_s": 840000,
                          "chamber_pressure_pa": 415000000,
                          "bc_milli": 393,
                          "rha_ref_um": 12000
                        }
                        """),
                Map.of(opticId, """
                        {
                          "display_name": "MI-ARSENAL 1-8x24 LPVO",
                          "tier": "r3",
                          "slot": "optic",
                          "rail_standard": "mil_std_1913",
                          "magnification_steps_bp": [10000, 40000, 80000],
                          "eye_relief_um": 90000,
                          "zero_min_m": 100,
                          "zero_max_m": 600,
                          "zero_step_m": 100
                        }
                        """),
                Map.of(weapId, """
                        {
                          "display_name": "MI-ARSENAL M240B",
                          "tier": "r3",
                          "caliber": "mig:caliber_762x51",
                          "barrel_mm": 550,
                          "feed_action": "belt_gas_piston",
                          "open_bolt": true,
                          "fire_modes": ["auto"],
                          "rpm": 650,
                          "rail_standards": ["mil_std_1913"],
                          "capacity": 100,
                          "base_faults_per_10k": {"failure_to_feed": 8, "fte": 6, "stovepipe": 3, "squib_load": 1},
                          "slots": ["optic", "underbarrel", "magazine"]
                        }
                        """),
                Map.of(plateId, """
                        {
                          "display_name": "MI-ARSENAL NIJ IV Plate",
                          "tier": "r4",
                          "nij_level": "iv",
                          "rha_um": 19000,
                          "mass_mg": 3200000
                        }
                        """),
                Map.of(blockId, """
                        {"target": "#minecraft:stone_bricks", "rha_um": 8500, "ricochet_angle_deg": 72}
                        """)
        );

        assertEquals(7620, snap.calibers().get(calId).boreUm());
        assertEquals(TechTier.R2, snap.ammos().get(ammoId).tier());
        assertEquals(3, snap.optics().get(opticId).magnificationStepsBp().size());
        assertTrue(snap.weapons().get(weapId).openBolt());
        assertEquals(6, snap.weapons().get(weapId).baseFaultRatesPer10k().get(FaultType.FTE));
        assertEquals(3, snap.weapons().get(weapId).baseFaultRatesPer10k().get(FaultType.STOVEPIPE));
        assertEquals(1, snap.weapons().get(weapId).baseFaultRatesPer10k().get(FaultType.SQUIB_LOAD));
        assertEquals(19_000, snap.armorPlates().get(plateId).rhaUm());
        assertTrue(snap.blockBallistics().get(0).isTag());
    }

    @Test
    void fteSquibAndRuptureCodecRoundTripAndStrictRedaction() {
        assertNotEquals(FaultType.STOVEPIPE, FaultType.FTE);
        for (FaultType faultType : List.of(FaultType.FTE, FaultType.SQUIB_LOAD, FaultType.CHAMBER_RUPTURE)) {
            assertEquals(faultType, FaultType.fromString(faultType.id()));

            HiddenFaultData original = new HiddenFaultData(faultType, 0, 777L);
            Tag nbt = MigDataComponents.HIDDEN_FAULT_CODEC.encodeStart(NbtOps.INSTANCE, original).getOrThrow();
            HiddenFaultData decodedHidden = MigDataComponents.HIDDEN_FAULT_CODEC.parse(NbtOps.INSTANCE, nbt).getOrThrow();
            assertEquals(original, decodedHidden);

            WeaponStateData serverFaulted = new WeaponStateData(
                    WeaponFsmState.FAULTED,
                    FireMode.AUTO,
                    ResourceLocation.fromNamespaceAndPath("mig", "ammo_556_m855"),
                    4500, 120, 340, true, 10, 35, faultType, 2
            );
            ByteBuf buf = Unpooled.buffer();
            MigDataComponents.WEAPON_STATE_STREAM_CODEC.encode(buf, serverFaulted);
            WeaponStateData decodedState = MigDataComponents.WEAPON_STATE_STREAM_CODEC.decode(buf);
            assertEquals(FaultType.NONE, decodedState.diagnosticFaultTag());

            S2CWeaponSyncPacket packet = S2CWeaponSyncPacket.fromServerState(11, 0, serverFaulted, 12, 2000);
            assertEquals(FaultType.NONE, packet.hiddenFaultRedacted());
        }
    }
}
