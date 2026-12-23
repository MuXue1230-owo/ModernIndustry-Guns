package io.github.muxue1230.mig.platform;

import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * Loader-agnostic registry lookup SPI.
 */
public interface MigRegistries {
    MigRegistries DEFAULT = new MigRegistries() {};

    default Optional<Item> findItem(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id);
    }

    default Optional<Block> findBlock(ResourceLocation id) {
        return BuiltInRegistries.BLOCK.getOptional(id);
    }

    default Optional<Fluid> findFluid(ResourceLocation id) {
        return BuiltInRegistries.FLUID.getOptional(id);
    }

    default Optional<DataComponentType<?>> findDataComponentType(ResourceLocation id) {
        return BuiltInRegistries.DATA_COMPONENT_TYPE.getOptional(id);
    }

    default @Nullable ResourceLocation itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item);
    }

    default @Nullable ResourceLocation blockId(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block);
    }

    default @Nullable ResourceLocation fluidId(Fluid fluid) {
        return BuiltInRegistries.FLUID.getKey(fluid);
    }
}
