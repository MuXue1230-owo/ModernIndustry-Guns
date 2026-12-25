package io.github.muxue1230.mig.neoforge.menu;

import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.weapon.FaultType;
import io.github.muxue1230.mig.industry.machine.GunsmithBenchCore;
import io.github.muxue1230.mig.neoforge.blockentity.GunsmithBenchBlockEntity;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

public class GunsmithBenchMenu extends AbstractContainerMenu {
    public static final int BTN_MOUNT = 0;
    public static final int BTN_SWAP_BARREL = 1;
    public static final int BTN_REPAIR = 2;
    public static final int BTN_CLEAR_FAULT = 3;
    public static final int BTN_UNMOUNT = 4;
    public static final int BTN_ASSEMBLE = 5;
    public static final int BTN_AUTHOR_DOSSIER = 6;
    public static final int BTN_INSTALL_PLATE = 7;
    public static final int BTN_REMOVE_PLATE = 8;
    public static final int BTN_SWAP_SERVICE_PART = 9;
    public static final int BTN_UNMOUNT_OPTIC = 10;
    public static final int BTN_UNMOUNT_MUZZLE = 11;
    public static final int BTN_UNMOUNT_UNDERBARREL = 12;
    public static final int BTN_UNMOUNT_MAGAZINE = 13;
    public static final int BTN_UNMOUNT_STOCK = 14;
    public static final int BTN_UNMOUNT_ADAPTER = 15;

    private final Container container;
    private final @Nullable GunsmithBenchBlockEntity blockEntity;
    private int diagnosedFaultOrdinal;
    private final int[] serviceWearPct = new int[]{-1, -1, -1, -1};

    public GunsmithBenchMenu(int containerId, Inventory playerInv, FriendlyByteBuf buf) {
        this(containerId, playerInv,
                playerInv.player.level().getBlockEntity(buf.readBlockPos()) instanceof GunsmithBenchBlockEntity be
                        ? be : null);
    }

    public GunsmithBenchMenu(int containerId, Inventory playerInv, @Nullable GunsmithBenchBlockEntity be) {
        super(MigRegistriesNeo.GUNSMITH_BENCH_MENU.get(), containerId);
        this.blockEntity = be;
        this.container = be != null ? be : new SimpleContainer(GunsmithBenchCore.CONTAINER_SIZE);

        // Input slots 0..7 in 2 rows of 4
        for (int i = 0; i < 8; i++) {
            int col = i % 4;
            int row = i / 4;
            addSlot(new Slot(container, i, 8 + col * 18, 18 + row * 18));
        }
        // Output slot 8
        addSlot(new Slot(container, GunsmithBenchCore.SLOT_OUTPUT, 150, 27) {
            @Override
            public boolean mayPlace(ItemStack stack) {
                return false;
            }
        });

        // Player inventory (shifted down for 9-slot + service-part/per-slot unmount buttons + Diag/Wear lines)
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                addSlot(new Slot(playerInv, col + row * 9 + 9, 8 + col * 18, 126 + row * 18));
            }
        }
        for (int col = 0; col < 9; col++) {
            addSlot(new Slot(playerInv, col, 8 + col * 18, 184));
        }

        // Server-side fault diagnostic status synced only while viewing the bench menu
        addDataSlot(new DataSlot() {
            @Override
            public int get() {
                if (blockEntity == null) return diagnosedFaultOrdinal;
                GunsmithBenchCore.FaultDiagnostic diag = blockEntity.core().inspectFault(
                        blockEntity.getItem(GunsmithBenchCore.SLOT_WEAPON)
                );
                return diag.faulted() ? diag.faultType().ordinal() : 0;
            }

            @Override
            public void set(int value) {
                diagnosedFaultOrdinal = value;
            }
        });

        ServicePartSlot[] spSlots = ServicePartSlot.values();
        for (int i = 0; i < spSlots.length; i++) {
            final int idx = i;
            final ServicePartSlot spSlot = spSlots[i];
            addDataSlot(new DataSlot() {
                @Override
                public int get() {
                    if (blockEntity == null) return serviceWearPct[idx];
                    ItemStack w = blockEntity.getItem(GunsmithBenchCore.SLOT_WEAPON);
                    if (w.isEmpty()) return -1;
                    ServicePartsData sp = w.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
                    var inst = sp.get(spSlot);
                    if (spSlot == ServicePartSlot.BARREL) {
                        WeaponStateData st = w.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
                        int bp = inst != null ? Math.max(inst.wearBp(), st.barrelWearBp()) : st.barrelWearBp();
                        return bp / 100;
                    }
                    if (inst != null) return inst.wearBp() / 100;
                    return -1;
                }

                @Override
                public void set(int value) {
                    serviceWearPct[idx] = value;
                }
            });
        }
    }

    public int serviceWearPercent(ServicePartSlot slot) {
        return serviceWearPct[slot.ordinal()];
    }

    public boolean isWornOutLocked() {
        for (ServicePartSlot slot : ServicePartSlot.values()) {
            if (serviceWearPercent(slot) >= 100) {
                return true;
            }
        }
        return false;
    }

    public FaultType diagnosedFault() {
        FaultType[] values = FaultType.values();
        int idx = Math.max(0, Math.min(values.length - 1, diagnosedFaultOrdinal));
        return values[idx];
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (blockEntity == null || player.level().isClientSide()) {
            return false;
        }
        GunsmithBenchCore core = blockEntity.core();
        GunsmithBenchCore.OperationResult res = switch (id) {
            case BTN_MOUNT -> core.mountAttachment(blockEntity);
            case BTN_SWAP_BARREL -> core.swapBarrel(blockEntity);
            case BTN_REPAIR -> core.repairAndClean(blockEntity);
            case BTN_CLEAR_FAULT -> core.clearFault(blockEntity);
            case BTN_UNMOUNT -> unmountFirstOccupied(core);
            case BTN_ASSEMBLE -> assembleMatchingWeapon(core);
            case BTN_AUTHOR_DOSSIER -> authorMatchingDossier(core);
            case BTN_INSTALL_PLATE -> core.installArmorPlate(blockEntity);
            case BTN_REMOVE_PLATE -> core.removeArmorPlate(blockEntity);
            case BTN_SWAP_SERVICE_PART -> core.swapServicePart(blockEntity);
            case BTN_UNMOUNT_OPTIC -> core.unmountAttachment(blockEntity, AttachmentSlot.OPTIC);
            case BTN_UNMOUNT_MUZZLE -> core.unmountAttachment(blockEntity, AttachmentSlot.MUZZLE);
            case BTN_UNMOUNT_UNDERBARREL -> core.unmountAttachment(blockEntity, AttachmentSlot.UNDERBARREL);
            case BTN_UNMOUNT_MAGAZINE -> core.unmountAttachment(blockEntity, AttachmentSlot.MAGAZINE);
            case BTN_UNMOUNT_STOCK -> core.unmountAttachment(blockEntity, AttachmentSlot.STOCK);
            case BTN_UNMOUNT_ADAPTER -> core.unmountAttachment(blockEntity, AttachmentSlot.RAIL_ADAPTER);
            default -> GunsmithBenchCore.OperationResult.fail("invalid_button");
        };
        if (res.success()) {
            broadcastChanges();
            return true;
        }
        return false;
    }

    private GunsmithBenchCore.OperationResult unmountFirstOccupied(GunsmithBenchCore core) {
        if (blockEntity == null) return GunsmithBenchCore.OperationResult.fail("no_be");
        for (AttachmentSlot slot : AttachmentSlot.values()) {
            GunsmithBenchCore.OperationResult res = core.unmountAttachment(blockEntity, slot);
            if (res.success()) {
                return res;
            }
        }
        return GunsmithBenchCore.OperationResult.fail("slot_empty");
    }

    private GunsmithBenchCore.OperationResult assembleMatchingWeapon(GunsmithBenchCore core) {
        if (blockEntity == null) return GunsmithBenchCore.OperationResult.fail("no_be");
        // Try most-specific recipes first (more distinct items, higher total count) so subsets never shadow supersets.
        var sorted = new java.util.ArrayList<>(GunsmithBenchCore.WEAPON_RECIPES.values());
        sorted.sort((a, b) -> {
            int cmp = Integer.compare(b.inputs().size(), a.inputs().size());
            if (cmp != 0) return cmp;
            int sumA = a.inputs().stream().mapToInt(GunsmithBenchCore.ItemReq::count).sum();
            int sumB = b.inputs().stream().mapToInt(GunsmithBenchCore.ItemReq::count).sum();
            return Integer.compare(sumB, sumA);
        });
        for (GunsmithBenchCore.BenchRecipe recipe : sorted) {
            GunsmithBenchCore.OperationResult res = core.assembleWeapon(blockEntity, recipe.outputWeaponId());
            if (res.success()) {
                return res;
            }
        }
        return GunsmithBenchCore.OperationResult.fail("missing_ingredients");
    }

    private GunsmithBenchCore.OperationResult authorMatchingDossier(GunsmithBenchCore core) {
        if (blockEntity == null) return GunsmithBenchCore.OperationResult.fail("no_be");
        for (ResourceLocation topicId : GunsmithBenchCore.DOSSIER_AUTHORING_REQS.keySet()) {
            GunsmithBenchCore.OperationResult res = core.authorDossier(blockEntity, topicId);
            if (res.success()) {
                return res;
            }
        }
        return GunsmithBenchCore.OperationResult.fail("missing_ingredients");
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack copy = ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (slot.hasItem()) {
            ItemStack stack = slot.getItem();
            copy = stack.copy();
            if (index < GunsmithBenchCore.CONTAINER_SIZE) {
                if (!moveItemStackTo(stack, GunsmithBenchCore.CONTAINER_SIZE, slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, 0, GunsmithBenchCore.SLOT_OUTPUT, false)) {
                return ItemStack.EMPTY;
            }
            if (stack.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
        }
        return copy;
    }

    @Override
    public boolean stillValid(Player player) {
        return container.stillValid(player);
    }
}
