package io.github.muxue1230.mig.industry.storage;

import io.github.muxue1230.mi.api.storage.StorageCondition;
import io.github.muxue1230.mi.api.storage.StorageEnvironment;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * {@code MI: Storage} condition ({@code mig:munitions_safety}) protecting {@code #mig:munitions_hazardous}
 * items (smokeless propellants, primers, nitro-compounds, live ammunition).
 * <p>
 * Requires {@code mi_storage:sealed} and storage temperature {@code <= 3082} ({@code 35.0°C}).
 */
public final class MunitionsSafetyCondition implements StorageCondition {
    public static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "munitions_safety");
    public static final ResourceLocation TRAIT_SEALED = ResourceLocation.fromNamespaceAndPath("mi_storage", "sealed");
    public static final TagKey<Item> HAZARDOUS_TAG = TagKey.create(
            Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "munitions_hazardous")
    );

    private static final Set<String> CANONICAL_HAZARDOUS_PATHS = Set.of(
            "black_powder",
            "primer_percussion",
            "primer_boxer",
            "nitrocellulose",
            "smokeless_propellant",
            "progressive_propellant",
            "tracer_compound",
            "incendiary_compound"
    );

    @Override
    public ResourceLocation id() {
        return ID;
    }

    @Override
    public boolean appliesTo(ItemStack stack) {
        if (stack == null || stack.isEmpty()) {
            return false;
        }
        if (stack.is(HAZARDOUS_TAG)) {
            return true;
        }
        ResourceLocation itemId = MigPlatform.registries().itemId(stack.getItem());
        if (itemId == null || !MigConstants.MOD_ID.equals(itemId.getNamespace())) {
            return false;
        }
        String path = itemId.getPath();
        return path.startsWith("ammo_") || CANONICAL_HAZARDOUS_PATHS.contains(path);
    }

    @Override
    public boolean test(StorageEnvironment environment, ItemStack stack) {
        if (environment == null) {
            return false;
        }
        return environment.has(TRAIT_SEALED) && environment.temperature() <= MigConstants.MUNITIONS_MAX_TEMP_01K;
    }
}
