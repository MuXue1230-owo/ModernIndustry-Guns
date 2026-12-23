package io.github.muxue1230.mig.core.data;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.muxue1230.mig.api.MigConstants;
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
import io.github.muxue1230.mig.api.spec.WeaponHandling;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.core.compliance.TrademarkGuard;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Reloadable datapack registry codecs and snapshot store for:
 * {@code caliber}, {@code ammo}, {@code part}, {@code weapon}, {@code armor_plate}, and {@code block_ballistics}.
 */
public final class MigDatapackReloaders {
    private static final Gson GSON = new Gson();
    private static volatile RegistrySnapshot snapshot = RegistrySnapshot.EMPTY;

    private MigDatapackReloaders() {}

    public static RegistrySnapshot get() {
        return snapshot;
    }

    public static void updateSnapshot(RegistrySnapshot next) {
        snapshot = next;
    }

    public static CaliberSpec parseCaliber(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        String name = o.get("display_name").getAsString();
        TrademarkGuard.assertCompliant("caliber:" + specId, name);
        int boreUm = o.get("bore_um").getAsInt();
        return new CaliberSpec(specId, name, boreUm);
    }

    public static AmmoSpec parseAmmo(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        TechTier tier = TechTier.fromString(o.get("tier").getAsString());
        ResourceLocation caliberId = ResourceLocation.parse(o.get("caliber").getAsString());
        long projMassMg = o.get("proj_mass_mg").getAsLong();
        long propMassMg = o.get("prop_mass_mg").getAsLong();
        int refBarrelMm = o.get("ref_barrel_mm").getAsInt();
        int refVelocityMmS = o.get("ref_velocity_mm_s").getAsInt();
        long chamberPressurePa = o.get("chamber_pressure_pa").getAsLong();
        int bcMilli = o.get("bc_milli").getAsInt();
        int rhaRefUm = o.get("rha_ref_um").getAsInt();
        int pellets = o.has("pellets") ? o.get("pellets").getAsInt() : 1;
        int expansionBp = o.has("expansion_bp") ? o.get("expansion_bp").getAsInt() : MigConstants.BP_ONE;
        int wearBp = o.has("wear_bp") ? o.get("wear_bp").getAsInt() : MigConstants.BP_ONE;
        int foulingBp = o.has("fouling_bp") ? o.get("fouling_bp").getAsInt() : MigConstants.BP_ONE;
        int fragThresholdMmS = o.has("frag_threshold_mm_s") ? o.get("frag_threshold_mm_s").getAsInt() : 0;
        boolean tracer = o.has("tracer") && o.get("tracer").getAsBoolean();
        boolean blackPowder = o.has("black_powder") && o.get("black_powder").getAsBoolean();
        return new AmmoSpec(
                specId, tier, caliberId, projMassMg, propMassMg, refBarrelMm, refVelocityMmS,
                chamberPressurePa, bcMilli, rhaRefUm, pellets, expansionBp, wearBp, foulingBp,
                fragThresholdMmS, tracer, blackPowder
        );
    }

    public static PartSpec parsePart(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        String name = o.get("display_name").getAsString();
        TrademarkGuard.assertCompliant("part:" + specId, name);
        TechTier tier = TechTier.fromString(o.get("tier").getAsString());
        AttachmentSlot slot = AttachmentSlot.fromString(o.get("slot").getAsString());
        RailStandard rail = o.has("rail_standard") ? RailStandard.fromString(o.get("rail_standard").getAsString()) : RailStandard.NONE;
        Set<ResourceLocation> calibers = new LinkedHashSet<>();
        if (o.has("compatible_calibers")) {
            for (JsonElement el : o.getAsJsonArray("compatible_calibers")) {
                calibers.add(ResourceLocation.parse(el.getAsString()));
            }
        }
        int dispBp = o.has("dispersion_mod_bp") ? o.get("dispersion_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int recBp = o.has("recoil_mod_bp") ? o.get("recoil_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int velBp = o.has("velocity_mod_bp") ? o.get("velocity_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int sndBp = o.has("sound_mod_bp") ? o.get("sound_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int cap = o.has("capacity") ? o.get("capacity").getAsInt() : 0;
        int adsModBp = o.has("ads_speed_mod_bp") ? o.get("ads_speed_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int swayModBp = o.has("sway_mod_bp") ? o.get("sway_mod_bp").getAsInt() : MigConstants.BP_ONE;
        int heatModBp = o.has("heat_mod_bp") ? o.get("heat_mod_bp").getAsInt() : MigConstants.BP_ONE;
        RailStandard providesRail = o.has("provides_rail")
                ? RailStandard.fromString(o.get("provides_rail").getAsString())
                : RailStandard.NONE;
        boolean tacticalDevice = o.has("tactical_device") && o.get("tactical_device").getAsBoolean();
        return new PartSpec(specId, name, tier, slot, rail, calibers, dispBp, recBp, velBp, sndBp, cap,
                adsModBp, swayModBp, heatModBp, providesRail, tacticalDevice);
    }

    public static Optional<OpticSpec> parseOpticIfPresent(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        if (!o.has("magnification_steps_bp")) {
            return Optional.empty();
        }
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        String name = o.get("display_name").getAsString();
        TrademarkGuard.assertCompliant("optic:" + specId, name);
        TechTier tier = TechTier.fromString(o.get("tier").getAsString());
        RailStandard rail = RailStandard.fromString(o.get("rail_standard").getAsString());
        List<Integer> mags = new ArrayList<>();
        for (JsonElement el : o.getAsJsonArray("magnification_steps_bp")) {
            mags.add(el.getAsInt());
        }
        int eyeReliefUm = o.has("eye_relief_um") ? o.get("eye_relief_um").getAsInt() : 70_000;
        boolean thermal = o.has("thermal") && o.get("thermal").getAsBoolean();
        int zeroMin = o.has("zero_min_m") ? o.get("zero_min_m").getAsInt() : 100;
        int zeroMax = o.has("zero_max_m") ? o.get("zero_max_m").getAsInt() : 100;
        int zeroStep = o.has("zero_step_m") ? o.get("zero_step_m").getAsInt() : 50;
        return Optional.of(new OpticSpec(specId, name, tier, rail, mags, eyeReliefUm, thermal, zeroMin, zeroMax, zeroStep));
    }

    public static WeaponSpec parseWeapon(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        String name = o.get("display_name").getAsString();
        TrademarkGuard.assertCompliant("weapon:" + specId, name);
        TechTier tier = TechTier.fromString(o.get("tier").getAsString());
        ResourceLocation caliberId = ResourceLocation.parse(o.get("caliber").getAsString());
        int barrelMm = o.get("barrel_mm").getAsInt();
        String feedAction = o.get("feed_action").getAsString();
        boolean openBolt = o.has("open_bolt") && o.get("open_bolt").getAsBoolean();

        List<FireMode> fireModes = new ArrayList<>();
        for (JsonElement el : o.getAsJsonArray("fire_modes")) {
            fireModes.add(FireMode.fromString(el.getAsString()));
        }
        int rpm = o.get("rpm").getAsInt();

        Set<RailStandard> rails = EnumSet.noneOf(RailStandard.class);
        if (o.has("rail_standards")) {
            for (JsonElement el : o.getAsJsonArray("rail_standards")) {
                rails.add(RailStandard.fromString(el.getAsString()));
            }
        }

        int capacity = o.get("capacity").getAsInt();
        Map<FaultType, Integer> faults = new EnumMap<>(FaultType.class);
        if (o.has("base_faults_per_10k") && o.get("base_faults_per_10k").isJsonObject()) {
            JsonObject fObj = o.getAsJsonObject("base_faults_per_10k");
            for (Map.Entry<String, JsonElement> e : fObj.entrySet()) {
                faults.put(FaultType.fromString(e.getKey()), e.getValue().getAsInt());
            }
        }

        Set<AttachmentSlot> slots = EnumSet.noneOf(AttachmentSlot.class);
        if (o.has("slots")) {
            for (JsonElement el : o.getAsJsonArray("slots")) {
                slots.add(AttachmentSlot.fromString(el.getAsString()));
            }
        }

        int baseDispersion = o.has("base_dispersion_001_mrad") ? o.get("base_dispersion_001_mrad").getAsInt() : 58;
        int thermalMass = o.has("thermal_mass_j_per_k") ? o.get("thermal_mass_j_per_k").getAsInt() : 450;
        WeaponHandling handling = parseHandling(o);

        return new WeaponSpec(
                specId, name, tier, caliberId, barrelMm, feedAction, openBolt,
                fireModes, rpm, rails, capacity, faults, slots, baseDispersion, thermalMass, handling
        );
    }

    private static WeaponHandling parseHandling(JsonObject root) {
        if (!root.has("handling") || !root.get("handling").isJsonObject()) {
            return WeaponHandling.DEFAULT;
        }
        JsonObject h = root.getAsJsonObject("handling");
        WeaponHandling d = WeaponHandling.DEFAULT;
        return new WeaponHandling(
                h.has("mass_mg") ? h.get("mass_mg").getAsInt() : d.massMg(),
                h.has("recoil_pitch_001_mrad") ? h.get("recoil_pitch_001_mrad").getAsInt() : d.recoilPitch001Mrad(),
                h.has("recoil_yaw_001_mrad") ? h.get("recoil_yaw_001_mrad").getAsInt() : d.recoilYaw001Mrad(),
                h.has("recoil_bias_bp") ? h.get("recoil_bias_bp").getAsInt() : d.recoilBiasBp(),
                h.has("recoil_kick_z_mm") ? h.get("recoil_kick_z_mm").getAsInt() : d.recoilKickZMm(),
                h.has("first_shot_recoil_bp") ? h.get("first_shot_recoil_bp").getAsInt() : d.firstShotRecoilBp(),
                h.has("recovery_omega_x10") ? h.get("recovery_omega_x10").getAsInt() : d.recoveryOmegaX10(),
                h.has("ads_time_ticks") ? h.get("ads_time_ticks").getAsInt() : d.adsTimeTicks(),
                h.has("tac_reload_ticks") ? h.get("tac_reload_ticks").getAsInt() : d.tacReloadTicks(),
                h.has("dry_reload_ticks") ? h.get("dry_reload_ticks").getAsInt() : d.dryReloadTicks(),
                h.has("chamber_ticks") ? h.get("chamber_ticks").getAsInt() : d.chamberTicks(),
                h.has("heat_dissipation_bp") ? h.get("heat_dissipation_bp").getAsInt() : d.heatDissipationBp(),
                h.has("fouling_sensitivity_bp") ? h.get("fouling_sensitivity_bp").getAsInt() : d.foulingSensitivityBp(),
                h.has("base_sound_mod_bp") ? h.get("base_sound_mod_bp").getAsInt() : d.baseSoundModBp(),
                h.has("burst_count") ? h.get("burst_count").getAsInt() : d.burstCount(),
                h.has("burst_rpm") ? h.get("burst_rpm").getAsInt() : d.burstRpm(),
                h.has("ergonomic_sway_bp") ? h.get("ergonomic_sway_bp").getAsInt() : d.ergonomicSwayBp(),
                h.has("temperament_tag") ? h.get("temperament_tag").getAsString() : d.temperamentTag()
        );
    }

    public static ArmorPlateSpec parseArmorPlate(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        ResourceLocation specId = o.has("id") ? ResourceLocation.parse(o.get("id").getAsString()) : id;
        String name = o.get("display_name").getAsString();
        TrademarkGuard.assertCompliant("armor_plate:" + specId, name);
        TechTier tier = TechTier.fromString(o.get("tier").getAsString());
        NijLevel level = NijLevel.fromString(o.get("nij_level").getAsString());
        int rhaUm = o.get("rha_um").getAsInt();
        int maxIntegrityBp = o.has("max_integrity_bp") ? o.get("max_integrity_bp").getAsInt() : MigConstants.BP_ONE;
        long massMg = o.get("mass_mg").getAsLong();
        return new ArmorPlateSpec(specId, name, tier, level, rhaUm, maxIntegrityBp, massMg);
    }

    public static BlockBallisticsSpec parseBlockBallistics(ResourceLocation id, String json) {
        JsonObject o = GSON.fromJson(json, JsonObject.class);
        String target = o.has("target") ? o.get("target").getAsString() : id.toString();
        boolean isTag = target.startsWith("#");
        ResourceLocation targetId = ResourceLocation.parse(isTag ? target.substring(1) : target);
        int rhaUm = o.get("rha_um").getAsInt();
        int ricochetDeg = o.has("ricochet_angle_deg") ? o.get("ricochet_angle_deg").getAsInt() : 70;
        boolean shatters = o.has("shatters") && o.get("shatters").getAsBoolean();
        int spallBp = o.has("spall_bp") ? o.get("spall_bp").getAsInt() : 0;
        return new BlockBallisticsSpec(targetId, isTag, rhaUm, ricochetDeg, shatters, spallBp);
    }

    /**
     * Parses all datapack JSON inputs into an immutable {@link RegistrySnapshot} without mutating
     * the live global snapshot. Safe to invoke on background reload preparation threads.
     */
    public static RegistrySnapshot parseAll(
            Map<ResourceLocation, String> caliberJson,
            Map<ResourceLocation, String> ammoJson,
            Map<ResourceLocation, String> partJson,
            Map<ResourceLocation, String> weaponJson,
            Map<ResourceLocation, String> armorPlateJson,
            Map<ResourceLocation, String> blockBallisticsJson
    ) {
        Map<ResourceLocation, CaliberSpec> calibers = new LinkedHashMap<>();
        caliberJson.forEach((id, s) -> {
            CaliberSpec spec = parseCaliber(id, s);
            calibers.put(spec.id(), spec);
        });

        Map<ResourceLocation, AmmoSpec> ammos = new LinkedHashMap<>();
        ammoJson.forEach((id, s) -> {
            AmmoSpec spec = parseAmmo(id, s);
            ammos.put(spec.id(), spec);
        });

        Map<ResourceLocation, PartSpec> parts = new LinkedHashMap<>();
        Map<ResourceLocation, OpticSpec> optics = new LinkedHashMap<>();
        partJson.forEach((id, s) -> {
            PartSpec spec = parsePart(id, s);
            parts.put(spec.id(), spec);
            parseOpticIfPresent(id, s).ifPresent(opt -> optics.put(opt.id(), opt));
        });

        Map<ResourceLocation, WeaponSpec> weapons = new LinkedHashMap<>();
        weaponJson.forEach((id, s) -> {
            WeaponSpec spec = parseWeapon(id, s);
            weapons.put(spec.id(), spec);
        });

        Map<ResourceLocation, ArmorPlateSpec> plates = new LinkedHashMap<>();
        armorPlateJson.forEach((id, s) -> {
            ArmorPlateSpec spec = parseArmorPlate(id, s);
            plates.put(spec.id(), spec);
        });

        List<BlockBallisticsSpec> blocks = new ArrayList<>();
        blockBallisticsJson.forEach((id, s) -> blocks.add(parseBlockBallistics(id, s)));

        return new RegistrySnapshot(calibers, ammos, parts, optics, weapons, plates, blocks);
    }

    public static RegistrySnapshot loadAll(
            Map<ResourceLocation, String> caliberJson,
            Map<ResourceLocation, String> ammoJson,
            Map<ResourceLocation, String> partJson,
            Map<ResourceLocation, String> weaponJson,
            Map<ResourceLocation, String> armorPlateJson,
            Map<ResourceLocation, String> blockBallisticsJson
    ) {
        RegistrySnapshot next = parseAll(caliberJson, ammoJson, partJson, weaponJson, armorPlateJson, blockBallisticsJson);
        snapshot = next;
        return next;
    }

    public static final class RegistrySnapshot {
        public static final RegistrySnapshot EMPTY = new RegistrySnapshot(
                Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), Map.of(), List.of()
        );

        private final Map<ResourceLocation, CaliberSpec> calibers;
        private final Map<ResourceLocation, AmmoSpec> ammos;
        private final Map<ResourceLocation, PartSpec> parts;
        private final Map<ResourceLocation, OpticSpec> optics;
        private final Map<ResourceLocation, WeaponSpec> weapons;
        private final Map<ResourceLocation, ArmorPlateSpec> armorPlates;
        private final List<BlockBallisticsSpec> blockBallistics;

        public RegistrySnapshot(
                Map<ResourceLocation, CaliberSpec> calibers,
                Map<ResourceLocation, AmmoSpec> ammos,
                Map<ResourceLocation, PartSpec> parts,
                Map<ResourceLocation, OpticSpec> optics,
                Map<ResourceLocation, WeaponSpec> weapons,
                Map<ResourceLocation, ArmorPlateSpec> armorPlates,
                List<BlockBallisticsSpec> blockBallistics
        ) {
            this.calibers = Collections.unmodifiableMap(new LinkedHashMap<>(calibers));
            this.ammos = Collections.unmodifiableMap(new LinkedHashMap<>(ammos));
            this.parts = Collections.unmodifiableMap(new LinkedHashMap<>(parts));
            this.optics = Collections.unmodifiableMap(new LinkedHashMap<>(optics));
            this.weapons = Collections.unmodifiableMap(new LinkedHashMap<>(weapons));
            this.armorPlates = Collections.unmodifiableMap(new LinkedHashMap<>(armorPlates));
            this.blockBallistics = List.copyOf(blockBallistics);
        }

        public Map<ResourceLocation, CaliberSpec> calibers() { return calibers; }
        public Map<ResourceLocation, AmmoSpec> ammos() { return ammos; }
        public Map<ResourceLocation, PartSpec> parts() { return parts; }
        public Map<ResourceLocation, OpticSpec> optics() { return optics; }
        public Map<ResourceLocation, WeaponSpec> weapons() { return weapons; }
        public Map<ResourceLocation, ArmorPlateSpec> armorPlates() { return armorPlates; }
        public List<BlockBallisticsSpec> blockBallistics() { return blockBallistics; }
    }
}
