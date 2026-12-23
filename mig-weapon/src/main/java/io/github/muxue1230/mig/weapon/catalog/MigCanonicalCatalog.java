package io.github.muxue1230.mig.weapon.catalog;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.api.spec.CaliberSpec;
import io.github.muxue1230.mig.api.spec.FireMode;
import io.github.muxue1230.mig.api.spec.NijLevel;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.RailStandard;
import io.github.muxue1230.mig.api.spec.TechTier;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.core.data.MigDatapackReloaders;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Canonical pure-Java catalog for all built-in MIG calibers, ammunition types, firearms,
 * rail standards, optics, attachments, NIJ armor plates, and block ballistics.
 * <p>
 * Prefers entries loaded by {@link MigDatapackReloaders#get()} when active and seamlessly
 * falls back to built-in v1.2 canonical definitions for deterministic defaults and unit tests.
 */
public final class MigCanonicalCatalog {
    // --- Caliber IDs ---
    public static final ResourceLocation CALIBER_357 = mig("caliber_357");
    public static final ResourceLocation CALIBER_12GA = mig("caliber_12ga");
    public static final ResourceLocation CALIBER_9X19 = mig("caliber_9x19");
    public static final ResourceLocation CALIBER_762X39 = mig("caliber_762x39");
    public static final ResourceLocation CALIBER_556X45 = mig("caliber_556x45");
    public static final ResourceLocation CALIBER_762X51 = mig("caliber_762x51");
    public static final ResourceLocation CALIBER_127X99 = mig("caliber_127x99");

    // --- Firearm IDs ---
    public static final ResourceLocation WEAPON_M357_SERVICE = mig("weapon_m357_service");
    public static final ResourceLocation WEAPON_M870 = mig("weapon_m870");
    public static final ResourceLocation WEAPON_M24 = mig("weapon_m24");
    public static final ResourceLocation WEAPON_M9 = mig("weapon_m9");
    public static final ResourceLocation WEAPON_K54_9 = mig("weapon_k54_9");
    public static final ResourceLocation WEAPON_AKM = mig("weapon_akm");
    public static final ResourceLocation WEAPON_M17 = mig("weapon_m17");
    public static final ResourceLocation WEAPON_M4A1 = mig("weapon_m4a1");
    public static final ResourceLocation WEAPON_M110 = mig("weapon_m110");
    public static final ResourceLocation WEAPON_M240B = mig("weapon_m240b");
    public static final ResourceLocation WEAPON_M107 = mig("weapon_m107");

    // --- Optic IDs ---
    public static final ResourceLocation OPTIC_M68_CCO = mig("optic_m68_cco");
    public static final ResourceLocation OPTIC_SU231 = mig("optic_su231");
    public static final ResourceLocation OPTIC_PRISM_4X32 = mig("optic_prism_4x32");
    public static final ResourceLocation OPTIC_LPVO_1_8X24 = mig("optic_lpvo_1_8x24");
    public static final ResourceLocation OPTIC_SNIPER_10X42 = mig("optic_sniper_10x42");
    public static final ResourceLocation OPTIC_PAS13 = mig("optic_pas13");

    // --- NIJ Plate IDs ---
    public static final ResourceLocation PLATE_NIJ_IIA = mig("plate_nij_iia");
    public static final ResourceLocation PLATE_NIJ_IIIA = mig("plate_nij_iiia");
    public static final ResourceLocation PLATE_NIJ_III = mig("plate_nij_iii");
    public static final ResourceLocation PLATE_NIJ_IV = mig("plate_nij_iv");

    // --- Ammunition IDs (27) ---
    public static final ResourceLocation AMMO_357_BP = mig("ammo_357_bp");
    public static final ResourceLocation AMMO_357_FMJ = mig("ammo_357_fmj");
    public static final ResourceLocation AMMO_357_JHP = mig("ammo_357_jhp");

    public static final ResourceLocation AMMO_12GA_BUCK00_BP = mig("ammo_12ga_buck00_bp");
    public static final ResourceLocation AMMO_12GA_BUCK00 = mig("ammo_12ga_buck00");
    public static final ResourceLocation AMMO_12GA_SLUG = mig("ammo_12ga_slug");
    public static final ResourceLocation AMMO_12GA_AP20 = mig("ammo_12ga_ap20");

    public static final ResourceLocation AMMO_9X19_FMJ = mig("ammo_9x19_fmj");
    public static final ResourceLocation AMMO_9X19_JHP = mig("ammo_9x19_jhp");
    public static final ResourceLocation AMMO_9X19_SUB = mig("ammo_9x19_sub");
    public static final ResourceLocation AMMO_9X19_AP = mig("ammo_9x19_ap");

    public static final ResourceLocation AMMO_762X39_PS = mig("ammo_762x39_ps");
    public static final ResourceLocation AMMO_762X39_HP = mig("ammo_762x39_hp");
    public static final ResourceLocation AMMO_762X39_AP = mig("ammo_762x39_ap");
    public static final ResourceLocation AMMO_762X39_US = mig("ammo_762x39_us");

    public static final ResourceLocation AMMO_556_M855 = mig("ammo_556_m855");
    public static final ResourceLocation AMMO_556_M855A1 = mig("ammo_556_m855a1");
    public static final ResourceLocation AMMO_556_MK262 = mig("ammo_556_mk262");
    public static final ResourceLocation AMMO_556_M856 = mig("ammo_556_m856");

    public static final ResourceLocation AMMO_762X51_R1 = mig("ammo_762x51_r1");
    public static final ResourceLocation AMMO_762X51_M80 = mig("ammo_762x51_m80");
    public static final ResourceLocation AMMO_762X51_M62 = mig("ammo_762x51_m62");
    public static final ResourceLocation AMMO_762X51_M118 = mig("ammo_762x51_m118");
    public static final ResourceLocation AMMO_762X51_M993 = mig("ammo_762x51_m993");

    public static final ResourceLocation AMMO_127_M33 = mig("ammo_127_m33");
    public static final ResourceLocation AMMO_127_M8_API = mig("ammo_127_m8_api");
    public static final ResourceLocation AMMO_127_M903 = mig("ammo_127_m903");

    // --- Canonical Attachment Part IDs (19 non-optic parts + 6 optics = 25) ---
    public static final ResourceLocation PART_MAG_M9_15 = mig("mag_m9_15");
    public static final ResourceLocation PART_MAG_K54_9_30 = mig("mag_k54_9_30");
    public static final ResourceLocation PART_MAG_AKM_30 = mig("mag_akm_30");
    public static final ResourceLocation PART_MAG_M17_17 = mig("mag_m17_17");
    public static final ResourceLocation PART_MAG_M4A1_30 = mig("mag_m4a1_30");
    public static final ResourceLocation PART_MAG_M110_20 = mig("mag_m110_20");
    public static final ResourceLocation PART_MAG_M240B_100 = mig("mag_m240b_100");
    public static final ResourceLocation PART_MAG_M107_10 = mig("mag_m107_10");
    public static final ResourceLocation PART_RAIL_MIL_STD_1913 = mig("part_rail_mil_std_1913");
    public static final ResourceLocation PART_RAIL_SLOT_RAIL = mig("part_rail_slot_rail");
    public static final ResourceLocation PART_RAIL_DOVETAIL = mig("part_rail_dovetail");
    public static final ResourceLocation PART_MUZZLE_BRAKE_762 = mig("part_muzzle_brake_762");
    public static final ResourceLocation PART_FLASH_HIDER_556 = mig("part_flash_hider_556");
    public static final ResourceLocation PART_SUPPRESSOR_9MM = mig("part_suppressor_9mm");
    public static final ResourceLocation PART_SUPPRESSOR_RIFLE = mig("part_suppressor_rifle");
    public static final ResourceLocation PART_MUZZLE_BRAKE_127 = mig("part_muzzle_brake_127");
    public static final ResourceLocation PART_VERTICAL_FOREGRIP = mig("part_vertical_foregrip");
    public static final ResourceLocation PART_TACTICAL_LIGHT = mig("part_tactical_light");
    public static final ResourceLocation PART_FOLDING_BIPOD = mig("part_folding_bipod");

    private static final Map<ResourceLocation, CaliberSpec> BUILTIN_CALIBERS;
    private static final Map<ResourceLocation, AmmoSpec> BUILTIN_AMMOS;
    private static final Map<ResourceLocation, WeaponSpec> BUILTIN_WEAPONS;
    private static final Map<ResourceLocation, OpticSpec> BUILTIN_OPTICS;
    private static final Map<ResourceLocation, PartSpec> BUILTIN_PARTS;
    private static final Map<ResourceLocation, ArmorPlateSpec> BUILTIN_PLATES;
    private static final List<BlockBallisticsSpec> BUILTIN_BLOCK_BALLISTICS;

    static {
        Map<ResourceLocation, CaliberSpec> cals = new LinkedHashMap<>();
        putCal(cals, CALIBER_357, ".357 Magnum", 9_070);
        putCal(cals, CALIBER_12GA, "12/70 Gauge", 18_530);
        putCal(cals, CALIBER_9X19, "9x19mm NATO", 9_020);
        putCal(cals, CALIBER_762X39, "7.62x39mm", 7_620);
        putCal(cals, CALIBER_556X45, "5.56x45mm NATO", 5_560);
        putCal(cals, CALIBER_762X51, "7.62x51mm NATO", 7_620);
        putCal(cals, CALIBER_127X99, "12.7x99mm NATO", 12_700);
        BUILTIN_CALIBERS = Collections.unmodifiableMap(cals);

        Map<ResourceLocation, AmmoSpec> ammos = new LinkedHashMap<>();
        // .357
        putAmmo(ammos, AMMO_357_BP, TechTier.R1, CALIBER_357, 10_240L, 1_200L, 152, 310_000, 160_000_000L, 145, 2_200, 1, 11_500, 14_000, 35_000, 0, false, true);
        putAmmo(ammos, AMMO_357_FMJ, TechTier.R2, CALIBER_357, 10_240L, 950L, 152, 395_000, 300_000_000L, 155, 3_800, 1, 10_000, 10_000, 10_000, 0, false, false);
        putAmmo(ammos, AMMO_357_JHP, TechTier.R3, CALIBER_357, 8_100L, 1_050L, 152, 440_000, 300_000_000L, 130, 2_600, 1, 15_500, 10_500, 10_000, 0, false, false);
        // 12ga
        putAmmo(ammos, AMMO_12GA_BUCK00_BP, TechTier.R1, CALIBER_12GA, 3_500L, 4_500L, 508, 340_000, 55_000_000L, 55, 1_400, 9, 11_000, 12_000, 40_000, 0, false, true);
        putAmmo(ammos, AMMO_12GA_BUCK00, TechTier.R2, CALIBER_12GA, 3_500L, 2_200L, 508, 400_000, 74_000_000L, 55, 1_800, 9, 11_000, 10_000, 10_000, 0, false, false);
        putAmmo(ammos, AMMO_12GA_SLUG, TechTier.R2, CALIBER_12GA, 28_350L, 2_400L, 508, 480_000, 74_000_000L, 70, 4_500, 1, 14_000, 10_500, 11_000, 0, false, false);
        putAmmo(ammos, AMMO_12GA_AP20, TechTier.R3, CALIBER_12GA, 24_000L, 2_900L, 508, 510_000, 105_000_000L, 110, 8_500, 1, 10_000, 12_500, 10_000, 0, false, false);
        // 9x19
        putAmmo(ammos, AMMO_9X19_FMJ, TechTier.R2, CALIBER_9X19, 8_040L, 380L, 115, 360_000, 235_000_000L, 145, 3_200, 1, 10_000, 10_000, 10_000, 0, false, false);
        putAmmo(ammos, AMMO_9X19_JHP, TechTier.R3, CALIBER_9X19, 8_040L, 390L, 115, 355_000, 235_000_000L, 130, 2_000, 1, 15_000, 10_000, 9_500, 0, false, false);
        putAmmo(ammos, AMMO_9X19_SUB, TechTier.R3, CALIBER_9X19, 9_530L, 310L, 115, 300_000, 210_000_000L, 165, 2_900, 1, 10_500, 9_000, 9_000, 0, false, false);
        putAmmo(ammos, AMMO_9X19_AP, TechTier.R3, CALIBER_9X19, 5_400L, 490L, 115, 460_000, 280_000_000L, 115, 7_200, 1, 8_500, 16_000, 13_000, 0, false, false);
        // 7.62x39
        putAmmo(ammos, AMMO_762X39_PS, TechTier.R2, CALIBER_762X39, 7_970L, 1_600L, 415, 715_000, 355_000_000L, 275, 7_800, 1, 10_000, 10_000, 12_000, 0, false, false);
        putAmmo(ammos, AMMO_762X39_HP, TechTier.R3, CALIBER_762X39, 7_970L, 1_600L, 415, 720_000, 355_000_000L, 250, 5_200, 1, 14_500, 10_000, 11_000, 0, false, false);
        putAmmo(ammos, AMMO_762X39_AP, TechTier.R3, CALIBER_762X39, 7_900L, 1_680L, 415, 730_000, 355_000_000L, 280, 11_500, 1, 8_500, 13_500, 11_500, 0, false, false);
        putAmmo(ammos, AMMO_762X39_US, TechTier.R3, CALIBER_762X39, 12_500L, 750L, 415, 303_000, 220_000_000L, 340, 4_200, 1, 10_000, 8_500, 14_000, 0, false, false);
        // 5.56x45
        putAmmo(ammos, AMMO_556_M855, TechTier.R3, CALIBER_556X45, 4_020L, 1_650L, 508, 940_000, 430_000_000L, 304, 10_500, 1, 10_000, 10_000, 9_000, 760_000, false, false);
        putAmmo(ammos, AMMO_556_M855A1, TechTier.R3, CALIBER_556X45, 4_020L, 1_750L, 508, 960_000, 430_000_000L, 310, 13_200, 1, 10_500, 13_000, 9_500, 650_000, false, false);
        putAmmo(ammos, AMMO_556_MK262, TechTier.R3, CALIBER_556X45, 4_990L, 1_620L, 508, 845_000, 420_000_000L, 372, 8_200, 1, 13_500, 9_500, 8_500, 620_000, false, false);
        putAmmo(ammos, AMMO_556_M856, TechTier.R3, CALIBER_556X45, 4_130L, 1_650L, 508, 900_000, 430_000_000L, 290, 8_500, 1, 10_000, 11_500, 12_000, 780_000, true, false);
        // 7.62x51
        putAmmo(ammos, AMMO_762X51_R1, TechTier.R1, CALIBER_762X51, 9_720L, 2_600L, 610, 620_000, 250_000_000L, 360, 7_000, 1, 11_000, 13_000, 32_000, 0, false, true);
        putAmmo(ammos, AMMO_762X51_M80, TechTier.R2, CALIBER_762X51, 9_530L, 2_850L, 508, 840_000, 415_000_000L, 393, 12_000, 1, 10_000, 10_000, 10_000, 0, false, false);
        putAmmo(ammos, AMMO_762X51_M62, TechTier.R3, CALIBER_762X51, 9_200L, 2_850L, 508, 835_000, 415_000_000L, 375, 10_500, 1, 10_000, 11_500, 12_500, 0, true, false);
        putAmmo(ammos, AMMO_762X51_M118, TechTier.R3, CALIBER_762X51, 11_340L, 2_800L, 610, 790_000, 415_000_000L, 496, 11_200, 1, 12_500, 9_500, 8_500, 0, false, false);
        putAmmo(ammos, AMMO_762X51_M993, TechTier.R4, CALIBER_762X51, 8_200L, 3_050L, 508, 910_000, 415_000_000L, 385, 20_500, 1, 8_000, 14_500, 10_000, 0, false, false);
        // 12.7x99
        putAmmo(ammos, AMMO_127_M33, TechTier.R4, CALIBER_127X99, 42_800L, 15_200L, 737, 855_000, 380_000_000L, 670, 24_000, 1, 10_000, 10_000, 10_000, 0, false, false);
        putAmmo(ammos, AMMO_127_M8_API, TechTier.R4, CALIBER_127X99, 40_300L, 15_200L, 737, 870_000, 380_000_000L, 640, 28_500, 1, 11_000, 12_500, 11_500, 0, false, false);
        putAmmo(ammos, AMMO_127_M903, TechTier.R4, CALIBER_127X99, 23_200L, 16_500L, 737, 1_219_000, 417_000_000L, 520, 42_000, 1, 8_500, 16_000, 11_000, 0, false, false);
        BUILTIN_AMMOS = Collections.unmodifiableMap(ammos);

        Map<ResourceLocation, WeaponSpec> weapons = new LinkedHashMap<>();
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M357_SERVICE, "MI-ARSENAL M357 Service", TechTier.R1, CALIBER_357, 152,
                "cylinder_da_sa", false, List.of(FireMode.SEMI), 180,
                Set.of(), 6, Map.of(FaultType.MISFIRE, 15),
                Set.of(AttachmentSlot.MUZZLE), 95, 380
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M870, "MI-ARSENAL M870", TechTier.R1, CALIBER_12GA, 508,
                "tube_pump", false, List.of(FireMode.PUMP), 75,
                Set.of(RailStandard.MIL_STD_1913, RailStandard.SLOT_RAIL), 8,
                Map.of(FaultType.STOVEPIPE, 12, FaultType.FAILURE_TO_FEED, 10),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.UNDERBARREL), 140, 520
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M24, "MI-ARSENAL M24", TechTier.R1, CALIBER_762X51, 610,
                "internal_box_bolt", false, List.of(FireMode.BOLT), 38,
                Set.of(RailStandard.MIL_STD_1913), 5,
                Map.of(FaultType.STOVEPIPE, 6, FaultType.MISFIRE, 5),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL), 26, 620
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M9, "MI-ARSENAL M9", TechTier.R2, CALIBER_9X19, 125,
                "box_mag_short_recoil", false, List.of(FireMode.SEMI), 400,
                Set.of(RailStandard.MIL_STD_1913), 15,
                Map.of(FaultType.STOVEPIPE, 8, FaultType.FAILURE_TO_FEED, 8),
                Set.of(AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 110, 320
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_K54_9, "MI-ARSENAL K54-9", TechTier.R2, CALIBER_9X19, 225,
                "box_mag_roller_delayed", false, List.of(FireMode.SEMI, FireMode.AUTO), 800,
                Set.of(RailStandard.MIL_STD_1913, RailStandard.SLOT_RAIL), 30,
                Map.of(FaultType.STOVEPIPE, 10, FaultType.DOUBLE_FEED, 8),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 78, 440
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_AKM, "MI-ARSENAL AKM", TechTier.R2, CALIBER_762X39, 415,
                "box_mag_long_stroke", false, List.of(FireMode.SEMI, FireMode.AUTO), 600,
                Set.of(RailStandard.DOVETAIL, RailStandard.SLOT_RAIL), 30,
                Map.of(FaultType.STOVEPIPE, 6, FaultType.FAILURE_TO_FEED, 6, FaultType.DOUBLE_FEED, 5),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 68, 490
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M17, "MI-ARSENAL M17", TechTier.R3, CALIBER_9X19, 119,
                "box_mag_striker", false, List.of(FireMode.SEMI), 420,
                Set.of(RailStandard.MIL_STD_1913), 17,
                Map.of(FaultType.STOVEPIPE, 6, FaultType.FAILURE_TO_FEED, 6),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 98, 330
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M4A1, "MI-ARSENAL M4A1", TechTier.R3, CALIBER_556X45, 368,
                "box_mag_direct_impingement", false, List.of(FireMode.SEMI, FireMode.AUTO), 800,
                Set.of(RailStandard.MIL_STD_1913, RailStandard.SLOT_RAIL), 30,
                Map.of(FaultType.STOVEPIPE, 7, FaultType.DOUBLE_FEED, 9),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 42, 460
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M110, "MI-ARSENAL M110", TechTier.R3, CALIBER_762X51, 508,
                "box_mag_direct_impingement", false, List.of(FireMode.SEMI), 300,
                Set.of(RailStandard.MIL_STD_1913, RailStandard.SLOT_RAIL), 20,
                Map.of(FaultType.STOVEPIPE, 7, FaultType.FAILURE_TO_FEED, 7),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 29, 580
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M240B, "MI-ARSENAL M240B", TechTier.R3, CALIBER_762X51, 550,
                "belt_box_gas_piston", true, List.of(FireMode.AUTO), 650,
                Set.of(RailStandard.MIL_STD_1913), 100,
                Map.of(FaultType.FAILURE_TO_FEED, 8, FaultType.STOVEPIPE, 6),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 64, 820
        ));
        putWeapon(weapons, new WeaponSpec(
                WEAPON_M107, "MI-ARSENAL M107", TechTier.R4, CALIBER_127X99, 737,
                "box_mag_short_recoil", false, List.of(FireMode.SEMI), 120,
                Set.of(RailStandard.MIL_STD_1913), 10,
                Map.of(FaultType.FAILURE_TO_FEED, 8, FaultType.STOVEPIPE, 5),
                Set.of(AttachmentSlot.OPTIC, AttachmentSlot.MUZZLE, AttachmentSlot.UNDERBARREL, AttachmentSlot.MAGAZINE), 28, 1_150
        ));
        BUILTIN_WEAPONS = Collections.unmodifiableMap(weapons);

        Map<ResourceLocation, OpticSpec> optics = new LinkedHashMap<>();
        putOptic(optics, new OpticSpec(OPTIC_M68_CCO, "MI-ARSENAL M68 CCO Reflex", TechTier.R3, RailStandard.MIL_STD_1913, List.of(10_000), 120_000, false, 50, 200, 50));
        putOptic(optics, new OpticSpec(OPTIC_SU231, "MI-ARSENAL SU-231 Holographic", TechTier.R3, RailStandard.MIL_STD_1913, List.of(10_000), 110_000, false, 50, 300, 50));
        putOptic(optics, new OpticSpec(OPTIC_PRISM_4X32, "MI-ARSENAL 4x32 Prism Optic", TechTier.R3, RailStandard.MIL_STD_1913, List.of(40_000), 68_000, false, 100, 600, 100));
        putOptic(optics, new OpticSpec(OPTIC_LPVO_1_8X24, "MI-ARSENAL 1-8x24 LPVO", TechTier.R3, RailStandard.MIL_STD_1913, List.of(10_000, 20_000, 40_000, 60_000, 80_000), 90_000, false, 100, 800, 100));
        putOptic(optics, new OpticSpec(OPTIC_SNIPER_10X42, "MI-ARSENAL 10x42 Mil Sniper Scope", TechTier.R4, RailStandard.MIL_STD_1913, List.of(100_000), 85_000, false, 100, 1_000, 50));
        putOptic(optics, new OpticSpec(OPTIC_PAS13, "MI-ARSENAL PAS-13 Thermal Sight", TechTier.R4, RailStandard.MIL_STD_1913, List.of(20_000, 40_000), 75_000, true, 100, 800, 100));
        BUILTIN_OPTICS = Collections.unmodifiableMap(optics);

        Map<ResourceLocation, PartSpec> parts = new LinkedHashMap<>();
        // 6 Optics as PartSpecs
        putPart(parts, new PartSpec(OPTIC_M68_CCO, "MI-ARSENAL M68 CCO Reflex", TechTier.R3, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 9_400, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(OPTIC_SU231, "MI-ARSENAL SU-231 Holographic", TechTier.R3, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 9_200, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(OPTIC_PRISM_4X32, "MI-ARSENAL 4x32 Prism Optic", TechTier.R3, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 9_000, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(OPTIC_LPVO_1_8X24, "MI-ARSENAL 1-8x24 LPVO", TechTier.R3, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 8_800, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(OPTIC_SNIPER_10X42, "MI-ARSENAL 10x42 Mil Sniper Scope", TechTier.R4, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 8_200, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(OPTIC_PAS13, "MI-ARSENAL PAS-13 Thermal Sight", TechTier.R4, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 8_500, 10_000, 10_000, 10_000, 0));
        // 3 Rails
        putPart(parts, new PartSpec(PART_RAIL_MIL_STD_1913, "MI-ARSENAL MIL-STD-1913 Rail", TechTier.R2, AttachmentSlot.OPTIC, RailStandard.MIL_STD_1913, Set.of(), 9_800, 10_000, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(PART_RAIL_SLOT_RAIL, "MI-ARSENAL Slot-Rail Segment", TechTier.R2, AttachmentSlot.UNDERBARREL, RailStandard.SLOT_RAIL, Set.of(), 9_900, 9_800, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(PART_RAIL_DOVETAIL, "MI-ARSENAL Dovetail Side Mount", TechTier.R2, AttachmentSlot.OPTIC, RailStandard.DOVETAIL, Set.of(CALIBER_762X39), 9_600, 10_000, 10_000, 10_000, 0));
        // 5 Muzzle devices
        putPart(parts, new PartSpec(PART_MUZZLE_BRAKE_762, "MI-ARSENAL 7.62 Muzzle Brake", TechTier.R2, AttachmentSlot.MUZZLE, RailStandard.NONE, Set.of(CALIBER_762X39, CALIBER_762X51), 9_800, 7_800, 10_000, 11_500, 0));
        putPart(parts, new PartSpec(PART_FLASH_HIDER_556, "MI-ARSENAL 5.56 Flash Hider", TechTier.R3, AttachmentSlot.MUZZLE, RailStandard.NONE, Set.of(CALIBER_556X45), 9_400, 9_200, 10_000, 9_800, 0));
        putPart(parts, new PartSpec(PART_SUPPRESSOR_9MM, "MI-ARSENAL 9mm Sound Suppressor", TechTier.R3, AttachmentSlot.MUZZLE, RailStandard.NONE, Set.of(CALIBER_9X19, CALIBER_357), 9_600, 9_000, 10_150, 4_500, 0));
        putPart(parts, new PartSpec(PART_SUPPRESSOR_RIFLE, "MI-ARSENAL Rifle Sound Suppressor", TechTier.R3, AttachmentSlot.MUZZLE, RailStandard.NONE, Set.of(CALIBER_556X45, CALIBER_762X39, CALIBER_762X51), 9_500, 8_800, 10_100, 5_000, 0));
        putPart(parts, new PartSpec(PART_MUZZLE_BRAKE_127, "MI-ARSENAL 12.7mm Tank Brake", TechTier.R4, AttachmentSlot.MUZZLE, RailStandard.NONE, Set.of(CALIBER_127X99), 9_800, 6_500, 10_000, 12_000, 0));
        // 3 Underbarrels
        putPart(parts, new PartSpec(PART_VERTICAL_FOREGRIP, "MI-ARSENAL Vertical Foregrip", TechTier.R2, AttachmentSlot.UNDERBARREL, RailStandard.SLOT_RAIL, Set.of(), 9_600, 8_500, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(PART_TACTICAL_LIGHT, "MI-ARSENAL Tactical Weapon Light", TechTier.R3, AttachmentSlot.UNDERBARREL, RailStandard.MIL_STD_1913, Set.of(), 9_500, 9_800, 10_000, 10_000, 0));
        putPart(parts, new PartSpec(PART_FOLDING_BIPOD, "MI-ARSENAL Folding Bipod", TechTier.R2, AttachmentSlot.UNDERBARREL, RailStandard.MIL_STD_1913, Set.of(), 8_200, 7_500, 10_000, 10_000, 0));
        // 8 Magazines
        putPart(parts, new PartSpec(PART_MAG_M9_15, "MI-ARSENAL M9 15-Round Magazine", TechTier.R2, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_9X19), 10_000, 10_000, 10_000, 10_000, 15));
        putPart(parts, new PartSpec(PART_MAG_K54_9_30, "MI-ARSENAL K54-9 30-Round Magazine", TechTier.R2, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_9X19), 10_000, 10_000, 10_000, 10_000, 30));
        putPart(parts, new PartSpec(PART_MAG_AKM_30, "MI-ARSENAL AKM 30-Round Magazine", TechTier.R2, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_762X39), 10_000, 10_000, 10_000, 10_000, 30));
        putPart(parts, new PartSpec(PART_MAG_M17_17, "MI-ARSENAL M17 17-Round Magazine", TechTier.R3, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_9X19), 10_000, 10_000, 10_000, 10_000, 17));
        putPart(parts, new PartSpec(PART_MAG_M4A1_30, "MI-ARSENAL M4A1 30-Round Magazine", TechTier.R3, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_556X45), 10_000, 10_000, 10_000, 10_000, 30));
        putPart(parts, new PartSpec(PART_MAG_M110_20, "MI-ARSENAL M110 20-Round Magazine", TechTier.R3, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_762X51), 10_000, 10_000, 10_000, 10_000, 20));
        putPart(parts, new PartSpec(PART_MAG_M240B_100, "MI-ARSENAL M240B 100-Round Belt Box", TechTier.R3, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_762X51), 10_000, 10_000, 10_000, 10_000, 100));
        putPart(parts, new PartSpec(PART_MAG_M107_10, "MI-ARSENAL M107 10-Round Magazine", TechTier.R4, AttachmentSlot.MAGAZINE, RailStandard.NONE, Set.of(CALIBER_127X99), 10_000, 10_000, 10_000, 10_000, 10));
        BUILTIN_PARTS = Collections.unmodifiableMap(parts);

        Map<ResourceLocation, ArmorPlateSpec> plates = new LinkedHashMap<>();
        putPlate(plates, new ArmorPlateSpec(PLATE_NIJ_IIA, "MI-ARSENAL NIJ IIA Plate", TechTier.R2, NijLevel.IIA, MigConstants.RHA_NIJ_IIA_UM, MigConstants.BP_ONE, 1_200_000L));
        putPlate(plates, new ArmorPlateSpec(PLATE_NIJ_IIIA, "MI-ARSENAL NIJ IIIA Plate", TechTier.R2, NijLevel.IIIA, MigConstants.RHA_NIJ_IIIA_UM, MigConstants.BP_ONE, 1_600_000L));
        putPlate(plates, new ArmorPlateSpec(PLATE_NIJ_III, "MI-ARSENAL NIJ III Plate", TechTier.R3, NijLevel.III, MigConstants.RHA_NIJ_III_UM, MigConstants.BP_ONE, 2_600_000L));
        putPlate(plates, new ArmorPlateSpec(PLATE_NIJ_IV, "MI-ARSENAL NIJ IV Plate", TechTier.R4, NijLevel.IV, MigConstants.RHA_NIJ_IV_UM, MigConstants.BP_ONE, 3_200_000L));
        BUILTIN_PLATES = Collections.unmodifiableMap(plates);

        BUILTIN_BLOCK_BALLISTICS = List.of(
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "planks"), true, 1_200, 78, false, 1_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "logs"), true, 2_000, 75, false, 1_200),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "dirt"), true, 2_500, 85, false, 500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "sand"), true, 2_500, 85, false, 400),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "glass"), false, 400, 85, true, 3_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "bricks"), false, 6_500, 72, false, 3_000),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "stone_bricks"), true, 6_500, 72, false, 3_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "stone"), false, 6_500, 72, false, 3_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "white_concrete"), false, 8_500, 70, false, 4_000),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "iron_block"), false, 18_000, 65, false, 2_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("mi", "steel_block"), false, 25_000, 65, false, 2_500),
                new BlockBallisticsSpec(ResourceLocation.fromNamespaceAndPath("minecraft", "obsidian"), false, 60_000, 60, false, 1_000)
        );
    }

    private MigCanonicalCatalog() {}

    public enum AttachmentCompatibility {
        COMPATIBLE,
        SLOT_UNSUPPORTED,
        SLOT_MISMATCH,
        RAIL_INCOMPATIBLE,
        CALIBER_INCOMPATIBLE
    }

    public record AttachmentValidationResult(
            boolean valid,
            AttachmentCompatibility reason
    ) {
        public static final AttachmentValidationResult OK = new AttachmentValidationResult(true, AttachmentCompatibility.COMPATIBLE);
    }

    public static Optional<CaliberSpec> findCaliber(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        CaliberSpec loaded = MigDatapackReloaders.get().calibers().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_CALIBERS.get(id));
    }

    public static Optional<AmmoSpec> findAmmo(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        AmmoSpec loaded = MigDatapackReloaders.get().ammos().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_AMMOS.get(id));
    }

    public static Optional<WeaponSpec> findWeapon(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        WeaponSpec loaded = MigDatapackReloaders.get().weapons().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_WEAPONS.get(id));
    }

    public static Optional<OpticSpec> findOptic(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        OpticSpec loaded = MigDatapackReloaders.get().optics().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_OPTICS.get(id));
    }

    public static Optional<PartSpec> findPart(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        PartSpec loaded = MigDatapackReloaders.get().parts().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_PARTS.get(id));
    }

    public static Optional<ArmorPlateSpec> findArmorPlate(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        ArmorPlateSpec loaded = MigDatapackReloaders.get().armorPlates().get(id);
        return Optional.ofNullable(loaded != null ? loaded : BUILTIN_PLATES.get(id));
    }

    public static CaliberSpec requireCaliber(ResourceLocation id) {
        return findCaliber(id).orElseThrow(() -> new IllegalArgumentException("Unknown caliber: " + id));
    }

    public static AmmoSpec requireAmmo(ResourceLocation id) {
        return findAmmo(id).orElseThrow(() -> new IllegalArgumentException("Unknown ammo: " + id));
    }

    public static WeaponSpec requireWeapon(ResourceLocation id) {
        return findWeapon(id).orElseThrow(() -> new IllegalArgumentException("Unknown weapon: " + id));
    }

    public static Map<ResourceLocation, CaliberSpec> allCalibers() {
        Map<ResourceLocation, CaliberSpec> merged = new LinkedHashMap<>(BUILTIN_CALIBERS);
        merged.putAll(MigDatapackReloaders.get().calibers());
        return Collections.unmodifiableMap(merged);
    }

    public static Map<ResourceLocation, AmmoSpec> allAmmos() {
        Map<ResourceLocation, AmmoSpec> merged = new LinkedHashMap<>(BUILTIN_AMMOS);
        merged.putAll(MigDatapackReloaders.get().ammos());
        return Collections.unmodifiableMap(merged);
    }

    public static Map<ResourceLocation, WeaponSpec> allWeapons() {
        Map<ResourceLocation, WeaponSpec> merged = new LinkedHashMap<>(BUILTIN_WEAPONS);
        merged.putAll(MigDatapackReloaders.get().weapons());
        return Collections.unmodifiableMap(merged);
    }

    public static Map<ResourceLocation, OpticSpec> allOptics() {
        Map<ResourceLocation, OpticSpec> merged = new LinkedHashMap<>(BUILTIN_OPTICS);
        merged.putAll(MigDatapackReloaders.get().optics());
        return Collections.unmodifiableMap(merged);
    }

    public static Map<ResourceLocation, PartSpec> allParts() {
        Map<ResourceLocation, PartSpec> merged = new LinkedHashMap<>(BUILTIN_PARTS);
        merged.putAll(MigDatapackReloaders.get().parts());
        return Collections.unmodifiableMap(merged);
    }

    public static Map<ResourceLocation, ArmorPlateSpec> allArmorPlates() {
        Map<ResourceLocation, ArmorPlateSpec> merged = new LinkedHashMap<>(BUILTIN_PLATES);
        merged.putAll(MigDatapackReloaders.get().armorPlates());
        return Collections.unmodifiableMap(merged);
    }

    public static List<BlockBallisticsSpec> allBlockBallistics() {
        List<BlockBallisticsSpec> loaded = MigDatapackReloaders.get().blockBallistics();
        if (loaded.isEmpty()) {
            return BUILTIN_BLOCK_BALLISTICS;
        }
        Map<ResourceLocation, BlockBallisticsSpec> merged = new LinkedHashMap<>();
        for (BlockBallisticsSpec spec : BUILTIN_BLOCK_BALLISTICS) {
            merged.put(spec.id(), spec);
        }
        for (BlockBallisticsSpec spec : loaded) {
            merged.put(spec.id(), spec);
        }
        return new ArrayList<>(merged.values());
    }

    /**
     * Validates mounting {@code part} onto {@code weapon} in {@code slot}, checking slot support,
     * rail standard compatibility, and caliber compatibility.
     */
    public static AttachmentValidationResult validateAttachment(
            WeaponSpec weapon,
            AttachmentSlot slot,
            PartSpec part
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(part, "part");

        if (!weapon.slots().contains(slot)) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_UNSUPPORTED);
        }
        if (part.slot() != slot) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_MISMATCH);
        }
        if (part.railStandard() != RailStandard.NONE && !weapon.railStandards().contains(part.railStandard())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.RAIL_INCOMPATIBLE);
        }
        if (!part.compatibleCalibers().isEmpty() && !part.compatibleCalibers().contains(weapon.caliberId())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.CALIBER_INCOMPATIBLE);
        }
        return AttachmentValidationResult.OK;
    }

    /**
     * Validates mounting an optic onto a firearm.
     */
    public static AttachmentValidationResult validateOptic(WeaponSpec weapon, OpticSpec optic) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(optic, "optic");
        if (!weapon.slots().contains(AttachmentSlot.OPTIC)) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_UNSUPPORTED);
        }
        if (optic.railStandard() != RailStandard.NONE && !weapon.railStandards().contains(optic.railStandard())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.RAIL_INCOMPATIBLE);
        }
        return AttachmentValidationResult.OK;
    }

    /**
     * Aggregates dispersion, recoil, velocity, and sound modifiers (in basis points, {@code 10_000 = 1.0x})
     * across all attached parts on a firearm.
     */
    public static AttachmentModifiers aggregateModifiers(@Nullable AttachmentsData attachments) {
        if (attachments == null || attachments.attachedParts().isEmpty()) {
            return AttachmentModifiers.IDENTITY;
        }
        int dispBp = MigConstants.BP_ONE;
        int recoilBp = MigConstants.BP_ONE;
        int velBp = MigConstants.BP_ONE;
        int soundBp = MigConstants.BP_ONE;
        for (ResourceLocation partId : attachments.attachedParts().values()) {
            PartSpec part = findPart(partId).orElse(null);
            if (part != null) {
                dispBp = (int) (((long) dispBp * part.dispersionModBp()) / MigConstants.BP_ONE);
                recoilBp = (int) (((long) recoilBp * part.recoilModBp()) / MigConstants.BP_ONE);
                velBp = (int) (((long) velBp * part.velocityModBp()) / MigConstants.BP_ONE);
                soundBp = (int) (((long) soundBp * part.soundModBp()) / MigConstants.BP_ONE);
            }
        }
        return new AttachmentModifiers(dispBp, recoilBp, velBp, soundBp);
    }

    public record AttachmentModifiers(
            int dispersionModBp,
            int recoilModBp,
            int velocityModBp,
            int soundModBp
    ) {
        public static final AttachmentModifiers IDENTITY = new AttachmentModifiers(
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE
        );
    }

    private static ResourceLocation mig(String path) {
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
    }

    private static void putCal(Map<ResourceLocation, CaliberSpec> map, ResourceLocation id, String name, int boreUm) {
        map.put(id, new CaliberSpec(id, name, boreUm));
    }

    private static void putAmmo(
            Map<ResourceLocation, AmmoSpec> map,
            ResourceLocation id,
            TechTier tier,
            ResourceLocation caliberId,
            long projMassMg,
            long propMassMg,
            int refBarrelMm,
            int refVelocityMmS,
            long chamberPressurePa,
            int bcMilli,
            int rhaRefUm,
            int pellets,
            int expansionBp,
            int wearBp,
            int foulingBp,
            int fragThresholdMmS,
            boolean tracer,
            boolean blackPowder
    ) {
        map.put(id, new AmmoSpec(
                id, tier, caliberId, projMassMg, propMassMg, refBarrelMm, refVelocityMmS,
                chamberPressurePa, bcMilli, rhaRefUm, pellets, expansionBp, wearBp, foulingBp,
                fragThresholdMmS, tracer, blackPowder
        ));
    }

    private static void putWeapon(Map<ResourceLocation, WeaponSpec> map, WeaponSpec spec) {
        map.put(spec.id(), spec);
    }

    private static void putOptic(Map<ResourceLocation, OpticSpec> map, OpticSpec spec) {
        map.put(spec.id(), spec);
    }

    private static void putPart(Map<ResourceLocation, PartSpec> map, PartSpec spec) {
        map.put(spec.id(), spec);
    }

    private static void putPlate(Map<ResourceLocation, ArmorPlateSpec> map, ArmorPlateSpec spec) {
        map.put(spec.id(), spec);
    }
}
