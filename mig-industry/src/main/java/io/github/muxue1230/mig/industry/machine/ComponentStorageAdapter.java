package io.github.muxue1230.mig.industry.machine;

import com.mojang.serialization.Codec;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.HiddenFaultData;
import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.api.component.OpticStateData;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Pure-Vanilla adapter for reading/writing MIG &amp; MI {@link DataComponentType} payloads on {@link ItemStack}.
 * <p>
 * {@link #LIVE} uses registered {@link DataComponentType} entries via {@link MigDataComponents#lookup(ResourceLocation)}.
 * {@link #forTesting(ItemResolver)} additionally supports {@link DataComponents#CUSTOM_DATA} fallback so JUnit 5
 * unit tests can exercise {@link net.minecraft.world.Container} + {@link ItemStack} workflows without NeoForge registries.
 */
public final class ComponentStorageAdapter {
    public interface ItemResolver {
        ItemResolver LIVE = new ItemResolver() {};

        default @Nullable ResourceLocation itemId(ItemStack stack) {
            return stack.isEmpty() ? null : MigPlatform.registries().itemId(stack.getItem());
        }

        default Optional<Item> findItem(ResourceLocation id) {
            return MigPlatform.registries().findItem(id);
        }
    }

    public static final ComponentStorageAdapter LIVE = new ComponentStorageAdapter(ItemResolver.LIVE, false);

    private final ItemResolver itemResolver;
    private final boolean allowCustomDataFallback;

    private ComponentStorageAdapter(ItemResolver itemResolver, boolean allowCustomDataFallback) {
        this.itemResolver = itemResolver;
        this.allowCustomDataFallback = allowCustomDataFallback;
    }

    public static ComponentStorageAdapter forTesting(ItemResolver itemResolver) {
        return new ComponentStorageAdapter(itemResolver, true);
    }

    public @Nullable ResourceLocation itemId(ItemStack stack) {
        return itemResolver.itemId(stack);
    }

    public Optional<Item> findItem(ResourceLocation id) {
        return itemResolver.findItem(id);
    }

    public WeaponStateData readWeaponState(ItemStack stack) {
        WeaponStateData data = read(stack, MigDataComponents.MIG_WEAPON_STATE, MigDataComponents.WEAPON_STATE_CODEC);
        return data != null ? data : WeaponStateData.DEFAULT;
    }

    public void writeWeaponState(ItemStack stack, WeaponStateData data) {
        write(stack, MigDataComponents.MIG_WEAPON_STATE, MigDataComponents.WEAPON_STATE_CODEC, data);
    }

    public HiddenFaultData readHiddenFault(ItemStack stack) {
        HiddenFaultData data = read(stack, MigDataComponents.MIG_HIDDEN_FAULTS, MigDataComponents.HIDDEN_FAULT_CODEC);
        return data != null ? data : HiddenFaultData.NONE;
    }

    public void writeHiddenFault(ItemStack stack, HiddenFaultData data) {
        write(stack, MigDataComponents.MIG_HIDDEN_FAULTS, MigDataComponents.HIDDEN_FAULT_CODEC, data);
    }

    public @Nullable MagazineStateData readMagazineState(ItemStack stack) {
        return read(stack, MigDataComponents.MIG_MAGAZINE_STATE, MigDataComponents.MAGAZINE_STATE_CODEC);
    }

    public void writeMagazineState(ItemStack stack, MagazineStateData data) {
        write(stack, MigDataComponents.MIG_MAGAZINE_STATE, MigDataComponents.MAGAZINE_STATE_CODEC, data);
    }

    public AttachmentsData readAttachments(ItemStack stack) {
        AttachmentsData data = read(stack, MigDataComponents.MIG_ATTACHMENTS, MigDataComponents.ATTACHMENTS_CODEC);
        return data != null ? data : AttachmentsData.EMPTY;
    }

    public void writeAttachments(ItemStack stack, AttachmentsData data) {
        write(stack, MigDataComponents.MIG_ATTACHMENTS, MigDataComponents.ATTACHMENTS_CODEC, data);
    }

    public OpticStateData readOpticState(ItemStack stack) {
        OpticStateData data = read(stack, MigDataComponents.MIG_OPTIC_STATE, MigDataComponents.OPTIC_STATE_CODEC);
        return data != null ? data : OpticStateData.DEFAULT;
    }

    public void writeOpticState(ItemStack stack, OpticStateData data) {
        write(stack, MigDataComponents.MIG_OPTIC_STATE, MigDataComponents.OPTIC_STATE_CODEC, data);
    }

    public ServicePartsData readServiceParts(ItemStack stack) {
        ServicePartsData data = read(stack, MigDataComponents.MIG_SERVICE_PARTS, MigDataComponents.SERVICE_PARTS_CODEC);
        return data != null ? data : ServicePartsData.EMPTY;
    }

    public void writeServiceParts(ItemStack stack, ServicePartsData data) {
        write(stack, MigDataComponents.MIG_SERVICE_PARTS, MigDataComponents.SERVICE_PARTS_CODEC, data);
    }

    public int readPartWear(ItemStack stack) {
        Integer v = read(stack, MigDataComponents.MIG_PART_WEAR, MigDataComponents.PART_WEAR_CODEC);
        return v != null ? Math.max(0, Math.min(MigConstants.BP_ONE, v)) : 0;
    }

    public void writePartWear(ItemStack stack, int wearBp) {
        write(stack, MigDataComponents.MIG_PART_WEAR, MigDataComponents.PART_WEAR_CODEC,
                Math.max(0, Math.min(MigConstants.BP_ONE, wearBp)));
    }

    public @Nullable ArmorPlateData readArmorPlate(ItemStack stack) {
        return read(stack, MigDataComponents.MIG_ARMOR_PLATE, MigDataComponents.ARMOR_PLATE_CODEC);
    }

    public void writeArmorPlate(ItemStack stack, ArmorPlateData data) {
        write(stack, MigDataComponents.MIG_ARMOR_PLATE, MigDataComponents.ARMOR_PLATE_CODEC, data);
    }

    public void clearArmorPlate(ItemStack stack) {
        clear(stack, MigDataComponents.MIG_ARMOR_PLATE);
    }

    public @Nullable ResourceLocation readResearchTopic(ItemStack stack) {
        return read(stack, MigDataComponents.MI_RESEARCH_TOPIC, ResourceLocation.CODEC);
    }

    public void writeResearchTopic(ItemStack stack, ResourceLocation topicId) {
        write(stack, MigDataComponents.MI_RESEARCH_TOPIC, ResourceLocation.CODEC, topicId);
    }

    public int readWorkmanship(ItemStack stack) {
        Integer v = read(stack, MigDataComponents.MI_WORKMANSHIP, Codec.INT);
        return v != null ? Math.max(0, Math.min(8, v)) : 8;
    }

    public void writeWorkmanship(ItemStack stack, int workmanship) {
        write(stack, MigDataComponents.MI_WORKMANSHIP, Codec.INT, Math.max(0, Math.min(8, workmanship)));
    }

    public int readHeatTreatment(ItemStack stack) {
        Integer v = read(stack, MigDataComponents.MI_HEAT_TREATMENT, Codec.INT);
        return v != null ? Math.max(0, Math.min(3, v)) : 0;
    }

    public void writeHeatTreatment(ItemStack stack, int heatTreatment) {
        write(stack, MigDataComponents.MI_HEAT_TREATMENT, Codec.INT, Math.max(0, Math.min(3, heatTreatment)));
    }

    public int readTemperature(ItemStack stack) {
        Integer v = read(stack, MigDataComponents.MI_TEMPERATURE, Codec.INT);
        return v != null ? v : MigConstants.AMBIENT_TEMP_01K;
    }

    public void writeTemperature(ItemStack stack, int temp01K) {
        write(stack, MigDataComponents.MI_TEMPERATURE, Codec.INT, temp01K);
    }

    private <T> @Nullable T read(ItemStack stack, ResourceLocation id, Codec<T> codec) {
        if (stack.isEmpty()) {
            return null;
        }
        Optional<DataComponentType<T>> type = MigDataComponents.lookup(id);
        if (type.isPresent()) {
            return stack.get(type.get());
        }
        if (allowCustomDataFallback) {
            CustomData custom = stack.get(DataComponents.CUSTOM_DATA);
            if (custom != null) {
                CompoundTag tag = custom.copyTag();
                String key = id.toString();
                if (tag.contains(key)) {
                    return codec.parse(NbtOps.INSTANCE, tag.get(key)).result().orElse(null);
                }
            }
        }
        return null;
    }

    private <T> void write(ItemStack stack, ResourceLocation id, Codec<T> codec, T value) {
        if (stack.isEmpty()) {
            return;
        }
        Optional<DataComponentType<T>> type = MigDataComponents.lookup(id);
        if (type.isPresent()) {
            stack.set(type.get(), value);
            return;
        }
        if (allowCustomDataFallback) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag ->
                    codec.encodeStart(NbtOps.INSTANCE, value).result().ifPresent(el -> tag.put(id.toString(), el))
            );
        }
    }

    private <T> void clear(ItemStack stack, ResourceLocation id) {
        if (stack.isEmpty()) {
            return;
        }
        Optional<DataComponentType<T>> type = MigDataComponents.lookup(id);
        if (type.isPresent()) {
            stack.remove(type.get());
            return;
        }
        if (allowCustomDataFallback) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, tag -> tag.remove(id.toString()));
        }
    }
}
