package io.github.muxue1230.mig.core.data;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.material.MigMaterialSheet;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.io.IOException;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Startup parser for {@code data/mig/mi/engineering/*.json} bindings before registry freeze.
 * Mirrors MI Core {@code MaterialCatalogue} schema and binds every {@code mig} item to a {@link MigMaterialSheet}.
 */
public final class MigEngineeringCatalogue {
    private static final Gson GSON = new Gson();
    private static volatile Snapshot snapshot = Snapshot.EMPTY;

    private MigEngineeringCatalogue() {}

    public static Snapshot get() {
        return snapshot;
    }

    public static Snapshot loadFromPlatform() throws IOException {
        Map<ResourceLocation, String> files = MigPlatform.scanner().scanModData("mi/engineering");
        Snapshot loaded = parseJsonFiles(files);
        snapshot = loaded;
        return loaded;
    }

    public static Snapshot parseJsonFiles(Map<ResourceLocation, String> files) {
        Map<String, MigMaterialSheet> sheetsByKey = new LinkedHashMap<>();
        Map<ResourceLocation, MigMaterialSheet> sheetsByItem = new LinkedHashMap<>();

        for (Map.Entry<ResourceLocation, String> fileEntry : files.entrySet()) {
            JsonObject root = GSON.fromJson(fileEntry.getValue(), JsonObject.class);
            if (root == null) continue;

            for (Map.Entry<String, JsonElement> entry : root.entrySet()) {
                String key = entry.getKey();
                if (!entry.getValue().isJsonObject()) {
                    throw new IllegalArgumentException("Engineering entry '" + key + "' in " + fileEntry.getKey() + " must be a JSON object");
                }
                JsonObject obj = entry.getValue().getAsJsonObject();
                MigMaterialSheet sheet = parseSheet(key, obj, sheetsByKey);
                sheetsByKey.put(key, sheet);

                if (obj.has("items") && obj.get("items").isJsonArray()) {
                    JsonArray items = obj.getAsJsonArray("items");
                    for (JsonElement itemEl : items) {
                        ResourceLocation itemId = resolveItemId(itemEl.getAsString());
                        sheetsByItem.put(itemId, sheet);
                    }
                }
            }
        }

        Snapshot built = new Snapshot(sheetsByKey, sheetsByItem);
        snapshot = built;
        return built;
    }

    private static MigMaterialSheet parseSheet(String key, JsonObject obj, Map<String, MigMaterialSheet> known) {
        String baseMaterial = obj.has("material") ? obj.get("material").getAsString() : null;
        MigMaterialSheet fallback = baseMaterial != null ? known.get(baseMaterial) : null;

        String family = obj.has("family") ? obj.get("family").getAsString()
                : (fallback != null ? fallback.family() : "METAL");
        int density = obj.has("density") ? obj.get("density").getAsInt()
                : (fallback != null ? fallback.density() : 7850);
        int solidusC = obj.has("solidus_c") ? obj.get("solidus_c").getAsInt()
                : (fallback != null ? fallback.solidusC() : 0);
        int boilingC = obj.has("boiling_c") ? obj.get("boiling_c").getAsInt()
                : (fallback != null ? fallback.boilingC() : 0);
        int specificHeat = obj.has("specific_heat") ? obj.get("specific_heat").getAsInt()
                : (fallback != null ? fallback.specificHeat() : 470);
        int hardness = obj.has("hardness") ? obj.get("hardness").getAsInt()
                : (fallback != null ? fallback.hardness() : 5);
        int conductivity = obj.has("conductivity") ? obj.get("conductivity").getAsInt()
                : (fallback != null ? fallback.conductivity() : 20);
        int strengthMpa = obj.has("strength_mpa") ? obj.get("strength_mpa").getAsInt()
                : (fallback != null ? fallback.strengthMpa() : 500);
        int toughness = obj.has("toughness") ? obj.get("toughness").getAsInt()
                : (fallback != null ? fallback.toughness() : 50);

        int thermalMilli;
        if (obj.has("thermal_w_mk")) {
            double wMk = obj.get("thermal_w_mk").getAsDouble();
            if (!Double.isFinite(wMk) || wMk <= 0.0) {
                throw new IllegalArgumentException("thermal_w_mk must be finite > 0 for " + key);
            }
            thermalMilli = (int) Math.round(wMk * 1000.0);
        } else if (fallback != null) {
            thermalMilli = fallback.thermalMilli();
        } else {
            thermalMilli = 25_000;
        }

        return new MigMaterialSheet(
                key,
                family,
                density,
                solidusC,
                boilingC,
                specificHeat,
                hardness,
                conductivity,
                strengthMpa,
                toughness,
                thermalMilli
        );
    }

    public static ResourceLocation resolveItemId(String raw) {
        if (raw.contains(":")) {
            return ResourceLocation.parse(raw);
        }
        return ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, raw);
    }

    public static final class Snapshot {
        public static final Snapshot EMPTY = new Snapshot(Map.of(), Map.of());

        private final Map<String, MigMaterialSheet> byKey;
        private final Map<ResourceLocation, MigMaterialSheet> byItem;
        private final Set<ResourceLocation> boundItems;

        public Snapshot(Map<String, MigMaterialSheet> byKey, Map<ResourceLocation, MigMaterialSheet> byItem) {
            this.byKey = Collections.unmodifiableMap(new LinkedHashMap<>(byKey));
            this.byItem = Collections.unmodifiableMap(new LinkedHashMap<>(byItem));
            this.boundItems = Collections.unmodifiableSet(new LinkedHashSet<>(byItem.keySet()));
        }

        public Optional<MigMaterialSheet> sheetForKey(String key) {
            return Optional.ofNullable(byKey.get(key));
        }

        public Optional<MigMaterialSheet> sheetForItem(ResourceLocation itemId) {
            return Optional.ofNullable(byItem.get(itemId));
        }

        public @Nullable MigMaterialSheet effectiveForItem(ResourceLocation itemId, int workmanship, int treatment) {
            MigMaterialSheet base = byItem.get(itemId);
            return base != null ? base.effective(workmanship, treatment) : null;
        }

        public boolean hasItemBinding(ResourceLocation itemId) {
            return byItem.containsKey(itemId);
        }

        public Set<ResourceLocation> boundItems() {
            return boundItems;
        }

        public Map<String, MigMaterialSheet> allSheets() {
            return byKey;
        }
    }
}
