package io.github.muxue1230.mig.neoforge.blockentity;

import io.github.muxue1230.mig.industry.machine.GunsmithBenchCore;
import io.github.muxue1230.mig.neoforge.menu.GunsmithBenchMenu;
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
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * Single-block {@code mig:gunsmith_bench} entity backing {@link GunsmithBenchCore} and {@link WorldlyContainer}.
 */
public class GunsmithBenchBlockEntity extends BlockEntity implements WorldlyContainer, MenuProvider {
    private static final int[] INPUT_SLOTS = {
            GunsmithBenchCore.SLOT_WEAPON,
            GunsmithBenchCore.SLOT_PART,
            GunsmithBenchCore.SLOT_AUX_1,
            GunsmithBenchCore.SLOT_AUX_2,
            GunsmithBenchCore.SLOT_AUX_3,
            GunsmithBenchCore.SLOT_AUX_4,
            GunsmithBenchCore.SLOT_AUX_5,
            GunsmithBenchCore.SLOT_AUX_6
    };
    private static final int[] OUTPUT_SLOTS = {GunsmithBenchCore.SLOT_OUTPUT};
    private static final int[] ALL_SLOTS = {0, 1, 2, 3, 4, 5, 6, 7, 8};

    private final GunsmithBenchCore core = new GunsmithBenchCore();
    private final NonNullList<ItemStack> items = NonNullList.withSize(GunsmithBenchCore.CONTAINER_SIZE, ItemStack.EMPTY);

    public GunsmithBenchBlockEntity(BlockPos pos, BlockState state) {
        super(MigRegistriesNeo.GUNSMITH_BENCH_BE.get(), pos, state);
    }

    public GunsmithBenchCore core() {
        return core;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.mig.gunsmith_bench");
    }

    @Override
    public @Nullable AbstractContainerMenu createMenu(int containerId, Inventory playerInventory, Player player) {
        return new GunsmithBenchMenu(containerId, playerInventory, this);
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
        if (stack.getCount() > getMaxStackSize()) {
            stack.setCount(getMaxStackSize());
        }
        setChanged();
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
        if (side == Direction.DOWN) return OUTPUT_SLOTS;
        if (side == Direction.UP) return INPUT_SLOTS;
        return ALL_SLOTS;
    }

    @Override
    public boolean canPlaceItem(int slot, ItemStack stack) {
        return slot >= 0 && slot < GunsmithBenchCore.SLOT_OUTPUT;
    }

    @Override
    public boolean canPlaceItemThroughFace(int index, ItemStack stack, @Nullable Direction direction) {
        return index != GunsmithBenchCore.SLOT_OUTPUT;
    }

    @Override
    public boolean canTakeItemThroughFace(int index, ItemStack stack, Direction direction) {
        return index == GunsmithBenchCore.SLOT_OUTPUT;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ContainerHelper.saveAllItems(tag, items, registries);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        items.clear();
        ContainerHelper.loadAllItems(tag, items, registries);
    }
}
