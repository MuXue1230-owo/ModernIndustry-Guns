package io.github.muxue1230.mig.neoforge.blockentity;

import io.github.muxue1230.mig.industry.machine.MagLoaderCore;
import io.github.muxue1230.mig.neoforge.item.MigAmmoItem;
import io.github.muxue1230.mig.neoforge.item.MigMagazineItem;
import io.github.muxue1230.mig.neoforge.menu.MagLoaderMenu;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.WorldlyContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Single-block {@code mig:mag_loader} entity automating LIFO {@code mig:magazine_state} loading
 * via {@link MagLoaderCore} and {@link WorldlyContainer} / {@code Capabilities.ItemHandler.BLOCK}.
 */
public class MagLoaderBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    private static final int[] UP_SLOTS = {MagLoaderCore.SLOT_MAG_IN};
    private static final int[] SIDE_SLOTS = {MagLoaderCore.SLOT_MAG_IN, MagLoaderCore.SLOT_AMMO_IN};
    private static final int[] DOWN_SLOTS = {MagLoaderCore.SLOT_MAG_OUT};

    private final MagLoaderCore core = new MagLoaderCore();
    private final NonNullList<ItemStack> items = NonNullList.withSize(MagLoaderCore.CONTAINER_SIZE, ItemStack.EMPTY);

    public MagLoaderBlockEntity(BlockPos pos, BlockState state) {
        super(MigRegistriesNeo.MAG_LOADER_BE.get(), pos, state);
    }

    public MagLoaderCore core() {
        return core;
    }

    public static void serverTick(Level level, BlockPos pos, BlockState state, MagLoaderBlockEntity be) {
        if (level.isClientSide()) return;
        MagLoaderCore.StepStatus status = be.core.tick(be);
        if (status == MagLoaderCore.StepStatus.LOADED_ROUND || status == MagLoaderCore.StepStatus.COMPLETED_MAG) {
            be.setChanged();
        }
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.mig.mag_loader");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new MagLoaderMenu(containerId, playerInventory, this);
    }

    @Override
    public int getContainerSize() {
        return items.size();
    }

    @Override
    public boolean isEmpty() {
        for (ItemStack s : items) {
            if (!s.isEmpty()) return false;
        }
        return true;
    }

    @Override
    public ItemStack getItem(int slot) {
        return items.get(slot);
    }

    @Override
    public ItemStack removeItem(int slot, int amount) {
        ItemStack res = ContainerHelper.removeItem(items, slot, amount);
        if (!res.isEmpty()) setChanged();
        return res;
    }

    @Override
    public ItemStack removeItemNoUpdate(int slot) {
        return ContainerHelper.takeItem(items, slot);
    }

    @Override
    public void setItem(int slot, ItemStack stack) {
        items.set(slot, stack);
        int limit = slot == MagLoaderCore.SLOT_MAG_IN ? 1 : getMaxStackSize(stack);
        if (stack.getCount() > limit) {
            stack.setCount(limit);
        }
        setChanged();
    }

    @Override
    public int getMaxStackSize(ItemStack stack) {
        if (stack.getItem() instanceof MigMagazineItem) {
            return 1;
        }
        return Math.min(getMaxStackSize(), stack.getMaxStackSize());
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        if (slot == MagLoaderCore.SLOT_MAG_IN) {
            return stack.getItem() instanceof MigMagazineItem && items.get(slot).isEmpty();
        }
        if (slot == MagLoaderCore.SLOT_AMMO_IN) return stack.getItem() instanceof MigAmmoItem;
        return false;
    }

    @Override
    public boolean stillValid(Player player) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && player.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) <= 64.0;
    }

    @Override
    public void clearContent() {
        items.clear();
        setChanged();
    }

    @Override
    public int[] getSlotsForFace(Direction side) {
        if (side == Direction.DOWN) return DOWN_SLOTS;
        if (side == Direction.UP) return UP_SLOTS;
        return SIDE_SLOTS;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return canPlaceItem(index, stack);
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
        return index == MagLoaderCore.SLOT_MAG_OUT;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
        tag.putInt("progress_ticks", core.progressTicks());
        tag.putInt("total_rounds_loaded", core.totalRoundsLoaded());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items.clear();
        ContainerHelper.loadAllItems(tag, items, registries);
        core.restoreCounters(tag.getInt("progress_ticks"), tag.getInt("total_rounds_loaded"));
    }
}
