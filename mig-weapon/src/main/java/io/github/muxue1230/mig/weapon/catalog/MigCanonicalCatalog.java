package io.github.muxue1230.mig.weapon.catalog;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.api.spec.CaliberSpec;
import io.github.muxue1230.mig.api.spec.NijLevel;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.RailStandard;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.TechTier;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.core.data.MigDatapackReloaders;
import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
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
 * falls back to built-in 64-weapon canonical definitions for deterministic defaults and unit tests.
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
    public static final ResourceLocation CALIBER_45ACP = mig("caliber_45acp");
    public static final ResourceLocation CALIBER_545X39 = mig("caliber_545x39");
    public static final ResourceLocation CALIBER_762X54R = mig("caliber_762x54r");
    public static final ResourceLocation CALIBER_57X28 = mig("caliber_57x28");
    public static final ResourceLocation CALIBER_9X39 = mig("caliber_9x39");
    public static final ResourceLocation CALIBER_338LM = mig("caliber_338lm");
    public static final ResourceLocation CALIBER_58X42 = mig("caliber_58x42");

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
    public static final ResourceLocation WEAPON_AK12 = mig("weapon_ak12");
    public static final ResourceLocation WEAPON_AK15 = mig("weapon_ak15");
    public static final ResourceLocation WEAPON_QBZ191 = mig("weapon_qbz191");
    public static final ResourceLocation WEAPON_QBU191 = mig("weapon_qbu191");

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

    // --- Ammunition IDs (47 total in generated catalog; canonical constants below) ---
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

    public static final ResourceLocation AMMO_58X42_DBP10 = mig("ammo_58x42_dbp10");
    public static final ResourceLocation AMMO_58X42_DVC12 = mig("ammo_58x42_dvc12");
    public static final ResourceLocation AMMO_58X42_AP = mig("ammo_58x42_ap");
    public static final ResourceLocation AMMO_58X42_TRACER = mig("ammo_58x42_tracer");

    // --- Canonical Attachment Part IDs (67 non-optic parts + 10 optics = 77 total in generated catalog) ---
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
    public static final ResourceLocation PART_MUZZLE_BRAKE_58 = mig("part_muzzle_brake_58");
    public static final ResourceLocation PART_MAG_58X42_20 = mig("mag_58x42_20");
    public static final ResourceLocation PART_MAG_58X42_30 = mig("mag_58x42_30");
    public static final ResourceLocation PART_MAG_58X42_75_DRUM = mig("mag_58x42_75_drum");

    private static final Map<ResourceLocation, CaliberSpec> BUILTIN_CALIBERS;
    private static final Map<ResourceLocation, AmmoSpec> BUILTIN_AMMOS;
    private static final Map<ResourceLocation, WeaponSpec> BUILTIN_WEAPONS;
    private static final Map<ResourceLocation, OpticSpec> BUILTIN_OPTICS;
    private static final Map<ResourceLocation, PartSpec> BUILTIN_PARTS;
    private static final Map<ResourceLocation, ServicePartSpec> BUILTIN_SERVICE_PARTS;
    private static final Map<ResourceLocation, ArmorPlateSpec> BUILTIN_PLATES;
    private static final List<BlockBallisticsSpec> BUILTIN_BLOCK_BALLISTICS;

    public record ServicePartSpec(
            ResourceLocation id,
            ServicePartSlot slot,
            TechTier tier,
            int dispersionModBp,
            int velocityModBp,
            int recoilModBp,
            int adsSpeedModBp,
            int misfireModBp,
            int stovepipeModBp,
            int fteModBp,
            int ftfModBp,
            int doubleFeedModBp,
            int wearRateModBp
    ) {
        /** Backwards-compatible 12-arg constructor defaulting {@code fteModBp = stovepipeModBp}. */
        public ServicePartSpec(
                ResourceLocation id,
                ServicePartSlot slot,
                TechTier tier,
                int dispersionModBp,
                int velocityModBp,
                int recoilModBp,
                int adsSpeedModBp,
                int misfireModBp,
                int stovepipeModBp,
                int ftfModBp,
                int doubleFeedModBp,
                int wearRateModBp
        ) {
            this(id, slot, tier, dispersionModBp, velocityModBp, recoilModBp, adsSpeedModBp,
                    misfireModBp, stovepipeModBp, stovepipeModBp, ftfModBp, doubleFeedModBp, wearRateModBp);
        }
    }

    public record ServicePartEffects(
            int dispersionModBp,
            int velocityModBp,
            int recoilModBp,
            int adsSpeedModBp,
            int misfireModBp,
            int stovepipeModBp,
            int fteModBp,
            int ftfModBp,
            int doubleFeedModBp,
            int barrelLifeBp,
            int boltLifeBp,
            int triggerLifeBp,
            int springLifeBp
    ) {
        public static final ServicePartEffects IDENTITY = new ServicePartEffects(
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE,
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE,
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE
        );

        /** Backwards-compatible 12-arg constructor defaulting {@code fteModBp = stovepipeModBp}. */
        public ServicePartEffects(
                int dispersionModBp,
                int velocityModBp,
                int recoilModBp,
                int adsSpeedModBp,
                int misfireModBp,
                int stovepipeModBp,
                int ftfModBp,
                int doubleFeedModBp,
                int barrelLifeBp,
                int boltLifeBp,
                int triggerLifeBp,
                int springLifeBp
        ) {
            this(dispersionModBp, velocityModBp, recoilModBp, adsSpeedModBp,
                    misfireModBp, stovepipeModBp, stovepipeModBp, ftfModBp, doubleFeedModBp,
                    barrelLifeBp, boltLifeBp, triggerLifeBp, springLifeBp);
        }
    }

    static {
        BUILTIN_CALIBERS = MigWeaponCatalogGenerated.createCalibers();
        BUILTIN_AMMOS = MigWeaponCatalogGenerated.createAmmos();
        BUILTIN_WEAPONS = MigWeaponCatalogGenerated.createWeapons();
        BUILTIN_OPTICS = MigWeaponCatalogGenerated.createOptics();
        BUILTIN_PARTS = MigWeaponCatalogGenerated.createParts();

        Map<ResourceLocation, ServicePartSpec> sp = new LinkedHashMap<>();
        // Barrels
        putService(sp, "barrel_revolver_r1", ServicePartSlot.BARREL, TechTier.R1, 10_400, 9_850, 10_000, 10_000, 10_000, 10_500, 10_800, 10_000, 10_000, 11_000);
        putService(sp, "barrel_pistol_r1", ServicePartSlot.BARREL, TechTier.R1, 10_350, 9_850, 10_000, 10_000, 10_000, 10_400, 10_800, 10_000, 10_000, 10_800);
        putService(sp, "barrel_shotgun_r1", ServicePartSlot.BARREL, TechTier.R1, 10_200, 9_900, 10_000, 10_000, 10_000, 10_400, 10_800, 10_000, 10_000, 10_500);
        putService(sp, "barrel_shotgun_std", ServicePartSlot.BARREL, TechTier.R2, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "barrel_rifle_r1", ServicePartSlot.BARREL, TechTier.R1, 10_500, 9_850, 10_000, 10_000, 10_000, 10_500, 10_800, 10_000, 10_000, 11_000);
        putService(sp, "barrel_pistol_std", ServicePartSlot.BARREL, TechTier.R2, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "barrel_rifle_std", ServicePartSlot.BARREL, TechTier.R2, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "barrel_pistol_match", ServicePartSlot.BARREL, TechTier.R3, 8_600, 10_200, 9_800, 10_000, 9_500, 9_200, 8_800, 9_500, 9_500, 8_500);
        putService(sp, "barrel_rifle_match", ServicePartSlot.BARREL, TechTier.R3, 8_500, 10_200, 9_800, 10_000, 9_500, 9_200, 8_800, 9_500, 9_500, 8_500);
        putService(sp, "barrel_heavy_match", ServicePartSlot.BARREL, TechTier.R4, 8_200, 10_250, 9_600, 10_200, 9_500, 9_000, 8_500, 9_200, 9_200, 8_000);
        putService(sp, "barrel_magnum_match", ServicePartSlot.BARREL, TechTier.R4, 8_000, 10_250, 9_600, 10_200, 9_500, 9_000, 8_500, 9_200, 9_200, 8_000);
        // Bolt Carrier Groups
        putService(sp, "bolt_carrier_group", ServicePartSlot.BOLT_CARRIER, TechTier.R2, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "bolt_carrier_match", ServicePartSlot.BOLT_CARRIER, TechTier.R3, 9_700, 10_050, 9_500, 9_800, 9_200, 7_500, 7_000, 7_500, 8_000, 8_000);
        // Trigger Groups
        putService(sp, "trigger_assembly", ServicePartSlot.TRIGGER_GROUP, TechTier.R1, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "trigger_match", ServicePartSlot.TRIGGER_GROUP, TechTier.R3, 9_100, 10_000, 9_800, 9_600, 6_500, 10_000, 10_000, 10_000, 10_000, 9_000);
        // Recoil Springs
        putService(sp, "recoil_spring_std", ServicePartSlot.RECOIL_SPRING, TechTier.R1, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000, 10_000);
        putService(sp, "recoil_spring_heavy", ServicePartSlot.RECOIL_SPRING, TechTier.R2, 9_800, 10_000, 8_800, 10_400, 10_000, 9_000, 10_000, 9_000, 7_500, 8_500);
        putService(sp, "recoil_spring_light", ServicePartSlot.RECOIL_SPRING, TechTier.R3, 9_700, 10_000, 10_400, 9_000, 10_000, 10_800, 10_000, 9_200, 11_000, 11_200);
        BUILTIN_SERVICE_PARTS = Collections.unmodifiableMap(sp);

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

    public static Optional<ServicePartSpec> findServicePart(ResourceLocation id) {
        Objects.requireNonNull(id, "id");
        return Optional.ofNullable(BUILTIN_SERVICE_PARTS.get(id));
    }

    public static Map<ResourceLocation, ServicePartSpec> allServiceParts() {
        return BUILTIN_SERVICE_PARTS;
    }

    public static boolean isServicePartCompatible(WeaponSpec weapon, ServicePartSlot slot, ResourceLocation partId) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(slot, "slot");
        Objects.requireNonNull(partId, "partId");
        ServicePartSpec spec = BUILTIN_SERVICE_PARTS.get(partId);
        if (spec == null || spec.slot() != slot) {
            return false;
        }
        if (slot != ServicePartSlot.BARREL) {
            String action = weapon.feedAction();
            boolean isRevolver = action.contains("cylinder");
            boolean isBreakAction = action.contains("break_action");
            boolean isBoltAction = action.contains("bolt") && !action.contains("open_bolt") && !action.contains("delayed");
            boolean isPumpOnly = action.equals("tube_pump");
            if (slot == ServicePartSlot.BOLT_CARRIER) {
                return !isRevolver && !isBreakAction && !isBoltAction && !isPumpOnly;
            }
            if (slot == ServicePartSlot.RECOIL_SPRING) {
                return !isRevolver && !isBreakAction && !isBoltAction && !isPumpOnly;
            }
            return true;
        }
        String p = partId.getPath();
        if (weapon.caliberId().equals(CALIBER_127X99)) {
            return p.equals("barrel_heavy_match");
        }
        if (weapon.caliberId().equals(CALIBER_338LM)) {
            return p.equals("barrel_magnum_match");
        }
        if (weapon.caliberId().equals(CALIBER_357)) {
            return p.equals("barrel_revolver_r1") || p.equals("barrel_pistol_std") || p.equals("barrel_pistol_match");
        }
        if (weapon.caliberId().equals(CALIBER_12GA)) {
            return p.equals("barrel_shotgun_r1") || p.equals("barrel_shotgun_std");
        }
        if (weapon.caliberId().equals(CALIBER_9X19) || weapon.caliberId().equals(CALIBER_45ACP) || weapon.caliberId().equals(CALIBER_57X28)) {
            if (weapon.tier() == TechTier.R1) {
                return p.equals("barrel_pistol_r1") || p.equals("barrel_pistol_std") || p.equals("barrel_pistol_match");
            }
            return p.equals("barrel_pistol_std") || p.equals("barrel_pistol_match");
        }
        if (weapon.tier() == TechTier.R1) {
            return p.equals("barrel_rifle_r1") || p.equals("barrel_rifle_std") || p.equals("barrel_rifle_match");
        }
        return p.equals("barrel_rifle_std") || p.equals("barrel_rifle_match");
    }

    /**
     * Returns the weapon's effective rail standards including any rail provided by an installed {@link AttachmentSlot#RAIL_ADAPTER}.
     */
    public static Set<RailStandard> effectiveRailStandards(WeaponSpec weapon, @Nullable AttachmentsData attachments) {
        EnumSet<RailStandard> rails = EnumSet.noneOf(RailStandard.class);
        rails.addAll(weapon.railStandards());
        if (attachments != null) {
            ResourceLocation adapterId = attachments.get(AttachmentSlot.RAIL_ADAPTER);
            if (adapterId != null) {
                findPart(adapterId).ifPresent(part -> {
                    if (part.providesRail() != RailStandard.NONE) {
                        rails.add(part.providesRail());
                    }
                });
            }
        }
        return rails;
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
        return validateAttachment(weapon, slot, part, null);
    }

    /**
     * Validates mounting {@code part} onto {@code weapon} in {@code slot}, honoring installed rail adapters.
     */
    public static AttachmentValidationResult validateAttachment(
            WeaponSpec weapon,
            AttachmentSlot slot,
            PartSpec part,
            @Nullable AttachmentsData currentAttachments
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
        Set<RailStandard> hostRails = effectiveRailStandards(weapon, currentAttachments);
        if (part.railStandard() != RailStandard.NONE && !hostRails.contains(part.railStandard())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.RAIL_INCOMPATIBLE);
        }
        if (!part.compatibleCalibers().isEmpty() && !part.compatibleCalibers().contains(weapon.caliberId())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.CALIBER_INCOMPATIBLE);
        }
        if (slot == AttachmentSlot.MAGAZINE) {
            String pid = part.id().getPath();
            String action = weapon.feedAction();
            boolean isBeltMag = pid.contains("belt") || pid.equals("mag_m240b_100") || pid.equals("mag_762x54r_100");
            if (isBeltMag && !action.contains("belt")) {
                return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_MISMATCH);
            }
            if (!isBeltMag && action.contains("belt")) {
                return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_MISMATCH);
            }
            boolean isManual = (action.contains("bolt") && !action.contains("open_bolt") && !action.contains("delayed"))
                    || action.contains("cylinder")
                    || action.contains("break_action")
                    || action.equals("tube_pump");
            boolean isHighCapNonBelt = part.capacity() >= 50 || pid.contains("drum");
            boolean isCompactPistol = weapon.barrelMm() <= 165
                    && !weapon.fireModes().contains(io.github.muxue1230.mig.api.spec.FireMode.AUTO);
            if (isHighCapNonBelt && (isManual || isCompactPistol)) {
                return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_MISMATCH);
            }
        }
        return AttachmentValidationResult.OK;
    }

    /**
     * Validates mounting an optic onto a firearm.
     */
    public static AttachmentValidationResult validateOptic(WeaponSpec weapon, OpticSpec optic) {
        return validateOptic(weapon, optic, null);
    }

    /**
     * Validates mounting an optic onto a firearm, honoring installed rail adapters.
     */
    public static AttachmentValidationResult validateOptic(
            WeaponSpec weapon,
            OpticSpec optic,
            @Nullable AttachmentsData currentAttachments
    ) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(optic, "optic");
        if (!weapon.slots().contains(AttachmentSlot.OPTIC)) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.SLOT_UNSUPPORTED);
        }
        Set<RailStandard> hostRails = effectiveRailStandards(weapon, currentAttachments);
        if (optic.railStandard() != RailStandard.NONE && !hostRails.contains(optic.railStandard())) {
            return new AttachmentValidationResult(false, AttachmentCompatibility.RAIL_INCOMPATIBLE);
        }
        return AttachmentValidationResult.OK;
    }

    /**
     * Aggregates dispersion, recoil, velocity, sound, ADS speed, sway, and heat modifiers
     * across all attached parts, including mild wear/workmanship degradation on worn attachments.
     */
    public static AttachmentModifiers aggregateModifiers(@Nullable AttachmentsData attachments) {
        if (attachments == null || attachments.attachedParts().isEmpty()) {
            return AttachmentModifiers.IDENTITY;
        }
        int dispBp = MigConstants.BP_ONE;
        int recoilBp = MigConstants.BP_ONE;
        int velBp = MigConstants.BP_ONE;
        int soundBp = MigConstants.BP_ONE;
        int adsBp = MigConstants.BP_ONE;
        int swayBp = MigConstants.BP_ONE;
        int heatBp = MigConstants.BP_ONE;
        for (Map.Entry<AttachmentSlot, ResourceLocation> entry : attachments.attachedParts().entrySet()) {
            PartSpec part = findPart(entry.getValue()).orElse(null);
            if (part != null) {
                AttachmentsData.PartMeta meta = attachments.meta(entry.getKey());
                int wearPenalty = meta.wearBp() / 10; // up to +10% degradation at 100% wear
                int workPenalty = (MigConstants.MAX_WORKMANSHIP - meta.workmanship()) * 150;
                int pDisp = part.dispersionModBp() < MigConstants.BP_ONE
                        ? Math.min(MigConstants.BP_ONE + 500, part.dispersionModBp() + wearPenalty / 2 + workPenalty / 2)
                        : part.dispersionModBp();
                int pSnd = part.soundModBp() < MigConstants.BP_ONE
                        ? Math.min(MigConstants.BP_ONE, part.soundModBp() + wearPenalty)
                        : part.soundModBp();
                dispBp = (int) (((long) dispBp * pDisp) / MigConstants.BP_ONE);
                recoilBp = (int) (((long) recoilBp * part.recoilModBp()) / MigConstants.BP_ONE);
                velBp = (int) (((long) velBp * part.velocityModBp()) / MigConstants.BP_ONE);
                soundBp = (int) (((long) soundBp * pSnd) / MigConstants.BP_ONE);
                adsBp = (int) (((long) adsBp * part.adsSpeedModBp()) / MigConstants.BP_ONE);
                swayBp = (int) (((long) swayBp * part.swayModBp()) / MigConstants.BP_ONE);
                heatBp = (int) (((long) heatBp * part.heatModBp()) / MigConstants.BP_ONE);
            }
        }
        return new AttachmentModifiers(dispBp, recoilBp, velBp, soundBp, adsBp, swayBp, heatBp);
    }

    /**
     * Aggregates effective ballistic, ergonomic, reliability, and service-life multipliers from
     * installed replaceable service parts ({@link ServicePartSlot}), incorporating {@code mi:workmanship},
     * {@code mi:heat_treatment}, and individual wear.
     */
    public static ServicePartEffects aggregateServiceParts(@Nullable ServicePartsData serviceParts) {
        if (serviceParts == null || serviceParts.parts().isEmpty()) {
            return ServicePartEffects.IDENTITY;
        }
        int dispBp = MigConstants.BP_ONE;
        int velBp = MigConstants.BP_ONE;
        int recoilBp = MigConstants.BP_ONE;
        int adsBp = MigConstants.BP_ONE;
        int misfireBp = MigConstants.BP_ONE;
        int stovepipeBp = MigConstants.BP_ONE;
        int fteBp = MigConstants.BP_ONE;
        int ftfBp = MigConstants.BP_ONE;
        int doubleFeedBp = MigConstants.BP_ONE;
        int barrelLife = MigConstants.BP_ONE;
        int boltLife = MigConstants.BP_ONE;
        int triggerLife = MigConstants.BP_ONE;
        int springLife = MigConstants.BP_ONE;

        for (Map.Entry<ServicePartSlot, InstalledServicePart> entry : serviceParts.parts().entrySet()) {
            ServicePartSlot slot = entry.getKey();
            InstalledServicePart inst = entry.getValue();
            ServicePartSpec spec = BUILTIN_SERVICE_PARTS.get(inst.partId());
            if (spec == null) {
                continue;
            }
            int wear = inst.wearBp();
            int deficit = MigConstants.MAX_WORKMANSHIP - inst.workmanship();
            int lifeFactor = MigMaterialSheet.lifeFactorBp(inst.workmanship(), inst.heatTreatment());
            int effectiveLife = (int) (((long) lifeFactor * MigConstants.BP_ONE) / Math.max(2_500, spec.wearRateModBp()));

            int pDisp = spec.dispersionModBp() + (deficit * 180) + (slot == ServicePartSlot.BARREL ? (wear * 3_500) / MigConstants.BP_ONE : 0);
            int pVel = spec.velocityModBp() - (slot == ServicePartSlot.BARREL ? (wear * 600) / MigConstants.BP_ONE : 0);
            int pRec = spec.recoilModBp() + (slot == ServicePartSlot.RECOIL_SPRING ? (wear * 1_800) / MigConstants.BP_ONE : 0);
            int pMisfire = spec.misfireModBp() + (slot == ServicePartSlot.TRIGGER_GROUP ? (wear * 8_000) / MigConstants.BP_ONE + deficit * 400 : 0);
            int pStove = spec.stovepipeModBp() + (slot == ServicePartSlot.BOLT_CARRIER ? (wear * 8_000) / MigConstants.BP_ONE + deficit * 350 : 0)
                    + (slot == ServicePartSlot.RECOIL_SPRING ? (wear * 4_000) / MigConstants.BP_ONE : 0);
            int pFte = spec.fteModBp()
                    + (slot == ServicePartSlot.BOLT_CARRIER ? (wear * 8_500) / MigConstants.BP_ONE + deficit * 350 : 0)
                    + (slot == ServicePartSlot.BARREL ? (wear * 5_500) / MigConstants.BP_ONE + deficit * 250 : 0);
            int pFtf = spec.ftfModBp() + (slot == ServicePartSlot.BOLT_CARRIER ? (wear * 6_500) / MigConstants.BP_ONE + deficit * 300 : 0);
            int pDbl = spec.doubleFeedModBp() + (slot == ServicePartSlot.RECOIL_SPRING ? (wear * 6_000) / MigConstants.BP_ONE + deficit * 300 : 0);

            dispBp = mulBp(dispBp, Math.max(5_000, pDisp));
            velBp = mulBp(velBp, Math.max(8_000, pVel));
            recoilBp = mulBp(recoilBp, Math.max(5_000, pRec));
            adsBp = mulBp(adsBp, spec.adsSpeedModBp());
            misfireBp = mulBp(misfireBp, Math.max(3_000, pMisfire));
            stovepipeBp = mulBp(stovepipeBp, Math.max(3_000, pStove));
            fteBp = mulBp(fteBp, Math.max(3_000, pFte));
            ftfBp = mulBp(ftfBp, Math.max(3_000, pFtf));
            doubleFeedBp = mulBp(doubleFeedBp, Math.max(3_000, pDbl));

            switch (slot) {
                case BARREL -> barrelLife = effectiveLife;
                case BOLT_CARRIER -> boltLife = effectiveLife;
                case TRIGGER_GROUP -> triggerLife = effectiveLife;
                case RECOIL_SPRING -> springLife = effectiveLife;
            }
        }
        return new ServicePartEffects(
                dispBp, velBp, recoilBp, adsBp,
                misfireBp, stovepipeBp, fteBp, ftfBp, doubleFeedBp,
                Math.max(2_500, barrelLife), Math.max(2_500, boltLife),
                Math.max(2_500, triggerLife), Math.max(2_500, springLife)
        );
    }

    private static int mulBp(int a, int b) {
        return (int) (((long) a * b) / MigConstants.BP_ONE);
    }

    public record AttachmentModifiers(
            int dispersionModBp,
            int recoilModBp,
            int velocityModBp,
            int soundModBp,
            int adsSpeedModBp,
            int swayModBp,
            int heatModBp
    ) {
        public static final AttachmentModifiers IDENTITY = new AttachmentModifiers(
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE,
                MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE
        );

        /** Backwards-compatible 4-arg constructor. */
        public AttachmentModifiers(int dispersionModBp, int recoilModBp, int velocityModBp, int soundModBp) {
            this(dispersionModBp, recoilModBp, velocityModBp, soundModBp,
                    MigConstants.BP_ONE, MigConstants.BP_ONE, MigConstants.BP_ONE);
        }
    }

    private static ResourceLocation mig(String path) {
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, path);
    }

    private static void putService(
            Map<ResourceLocation, ServicePartSpec> map,
            String path,
            ServicePartSlot slot,
            TechTier tier,
            int dispBp,
            int velBp,
            int recBp,
            int adsBp,
            int misfireBp,
            int stovepipeBp,
            int ftfBp,
            int doubleFeedBp,
            int wearRateBp
    ) {
        putService(map, path, slot, tier, dispBp, velBp, recBp, adsBp,
                misfireBp, stovepipeBp, stovepipeBp, ftfBp, doubleFeedBp, wearRateBp);
    }

    private static void putService(
            Map<ResourceLocation, ServicePartSpec> map,
            String path,
            ServicePartSlot slot,
            TechTier tier,
            int dispBp,
            int velBp,
            int recBp,
            int adsBp,
            int misfireBp,
            int stovepipeBp,
            int fteBp,
            int ftfBp,
            int doubleFeedBp,
            int wearRateBp
    ) {
        ResourceLocation id = mig(path);
        map.put(id, new ServicePartSpec(id, slot, tier, dispBp, velBp, recBp, adsBp, misfireBp, stovepipeBp, fteBp, ftfBp, doubleFeedBp, wearRateBp));
    }

    private static void putPlate(Map<ResourceLocation, ArmorPlateSpec> map, ArmorPlateSpec spec) {
        map.put(spec.id(), spec);
    }
}
