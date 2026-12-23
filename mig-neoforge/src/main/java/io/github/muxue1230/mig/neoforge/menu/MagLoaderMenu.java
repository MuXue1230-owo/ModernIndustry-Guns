package io.github.muxue1230.mig.neoforge.menu;

import io.github.muxue1230.mig.industry.machine.MagLoaderCore;
import io.github.muxue1230.mig.neoforge.blockentity.MagLoaderBlockEntity;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class MagLoaderMenu extends AbstractContainerMenu {
    private final Container container;
    private final ContainerData data;

    public MagLoaderMenu(int containerId, Inventory playerInv, FriendlyByteBuf buf) {
        this(containerId, playerInv,
                playerInv.player.level().getBlockEntity(buf.readBlockPos()) instanceof MagLoaderBlockEntity be
                        ? be : null);
    }

    public MagLoaderMenu(int containerId, Inventory playerInv, @Nullable MagLoaderBlockEntity be) {
        super(MigRegistriesNeo.MAG_LOADER_MENU.get(), containerId);
        this.container = be != null ? be : new SimpleContainer(MagLoaderCore.CONTAINER_SIZE);
        this.data = be != null ? new ContainerData() {
            @Override
            public int get(int index) {
                return switch (index) {
                    case 0 -> be.core().progressTicks();
                    case 1 -> be.core().ticksPerRound();
                    default -> 0;
                };
            }

            @Override
            public void set(int index, int value) {
                // Server-authoritative
            }

            @Override
            public int getCount() {
                return 2;
            }
        } : new SimpleContainerData(2);
        addDataSlots(this.data);

        addSlot(new Slot(container, MagLoaderCore.SLOT_MAG_IN, 44, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(MagLoaderCore.SLOT_MAG_IN, stack);
            }

            @Override
            public int getMaxStackSize() {
                return 1;
            }

            @Override
            public int getMaxStackSize(ItemStack stack) {
                return 1;
            }
        });
        addSlot(new Slot(container, MagLoaderCore.SLOT_AMMO_IN, 80, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return container.canPlaceItem(MagLoaderCore.SLOT_AMMO_IN, stack);
            }
        });
        addSlot(new Slot(container, MagLoaderCore.SLOT_MAG_OUT, 116, 35) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });

        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 84 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, 8 + col * 18, 142));
        }
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < MagLoaderCore.CONTAINER_SIZE) {
                if (!moveItemStackTo(stack, MagLoaderCore.CONTAINER_SIZE, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, 0, MagLoaderCore.SLOT_MAG_OUT, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }

    public int progressTicks() {
        return data.get(0);
    }

    public int ticksPerRound() {
        return Math.max(1, data.get(1));
    }

    public int progressPercent() {
        int tpr = ticksPerRound();
        return Math.max(0, Math.min(100, (progressTicks() * 100) / tpr));
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
