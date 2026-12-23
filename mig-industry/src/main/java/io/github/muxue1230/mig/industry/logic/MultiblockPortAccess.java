package io.github.muxue1230.mig.industry.logic;

import io.github.muxue1230.mi.api.fluid.TemperedFluid;
import io.github.muxue1230.mi.api.machine.MaintenanceTarget;
import io.github.muxue1230.mi.api.multiblock.PortInfo;
import io.github.muxue1230.mi.api.multiblock.PortRole;
import io.github.muxue1230.mi.api.multiblock.PortType;
import io.github.muxue1230.mi.api.multiblock.StructureContext;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.platform.MigPlatform;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.Fluid;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Pure {@code mi-api} / Vanilla port-access abstraction for {@code mig-industry} multiblocks.
 * <p>
 * Live mode resolves {@link BlockEntity} instances via {@link StructureContext#level()} and delegates
 * fluid/energy access to {@link MigPlatform#ports()} and item/maintenance access to {@link Container}.
 */
public interface MultiblockPortAccess {
    MultiblockPortAccess LIVE = new MultiblockPortAccess() {};

    default @Nullable Object portHost(StructureContext ctx, BlockPos pos) {
        ServerLevel level = ctx.level();
        return level != null ? level.getBlockEntity(pos) : null;
    }

    default @Nullable Container itemContainer(StructureContext ctx, BlockPos pos) {
        return portHost(ctx, pos) instanceof Container c ? c : null;
    }

    default @Nullable Container maintenanceContainer(StructureContext ctx, BlockPos pos) {
        return portHost(ctx, pos) instanceof Container c ? c : null;
    }

    default long extractEnergy(StructureContext ctx, BlockPos pos, long joules, boolean simulate) {
        Object host = portHost(ctx, pos);
        return host != null ? MigPlatform.ports().extractEnergy(host, joules, simulate) : 0L;
    }

    default TemperedFluid offerFluid(StructureContext ctx, BlockPos pos) {
        Object host = portHost(ctx, pos);
        return host != null ? MigPlatform.ports().offerFluid(host) : TemperedFluid.EMPTY;
    }

    default TemperedFluid takeFluid(StructureContext ctx, BlockPos pos, long amountMb) {
        Object host = portHost(ctx, pos);
        return host != null ? MigPlatform.ports().takeFluid(host, amountMb) : TemperedFluid.EMPTY;
    }

    default long receiveFluid(StructureContext ctx, BlockPos pos, TemperedFluid fluid, boolean simulate) {
        Object host = portHost(ctx, pos);
        return host != null ? MigPlatform.ports().receiveFluid(host, fluid, simulate) : 0L;
    }

    default void autoPushPort(StructureContext ctx, BlockPos pos) {
        Object host = portHost(ctx, pos);
        if (host != null) {
            MigPlatform.ports().autoPush(host);
        }
    }

    default @Nullable ResourceLocation itemId(ItemStack stack) {
        return stack.isEmpty() ? null : MigPlatform.registries().itemId(stack.getItem());
    }

    default @Nullable ResourceLocation fluidId(Fluid fluid) {
        return MigPlatform.registries().fluidId(fluid);
    }

    default Optional<Fluid> findFluid(ResourceLocation id) {
        return MigPlatform.registries().findFluid(id);
    }

    default Optional<net.minecraft.world.item.Item> findItem(ResourceLocation id) {
        return MigPlatform.registries().findItem(id);
    }

    default int readWorkmanship(ItemStack stack) {
        return MigDataComponents.readWorkmanship(stack);
    }

    default int readHeatTreatment(ItemStack stack) {
        return MigDataComponents.readHeatTreatment(stack);
    }

    default @Nullable ResourceLocation readResearchTopic(ItemStack stack) {
        return MigDataComponents.readResearchTopic(stack);
    }

    // ---- Shared multiblock container & port helpers ----

    static List<Container> itemContainers(StructureContext ctx, MultiblockPortAccess access, PortRole role) {
        List<PortInfo> ports = ctx.ports(PortType.ITEM, role);
        List<Container> out = new ArrayList<>(ports.size());
        for (PortInfo info : ports) {
            Container c = access.itemContainer(ctx, info.pos());
            if (c != null) {
                out.add(c);
            }
        }
        return out;
    }

    static List<Container> maintenanceContainers(StructureContext ctx, MultiblockPortAccess access) {
        List<PortInfo> ports = ctx.ports(PortType.MAINTENANCE, PortRole.NONE);
        if (ports.isEmpty()) {
            ports = ctx.ports().stream().filter(p -> PortType.MAINTENANCE.equals(p.type())).toList();
        }
        List<Container> out = new ArrayList<>(ports.size());
        for (PortInfo info : ports) {
            Container c = access.maintenanceContainer(ctx, info.pos());
            if (c != null) {
                out.add(c);
            }
        }
        return out;
    }

    static int countSpares(StructureContext ctx, MultiblockPortAccess access, String part, MaintenanceTarget target) {
        if (ctx == null) {
            return 0;
        }
        int total = 0;
        for (Container c : maintenanceContainers(ctx, access)) {
            int limit = Math.min(4, c.getContainerSize());
            for (int slot = 0; slot < limit; slot++) {
                ItemStack candidate = c.getItem(slot);
                if (target.acceptsSpare(part, candidate)) {
                    total += candidate.getCount();
                }
            }
        }
        return total;
    }

    static boolean drawEnergyFromPorts(StructureContext ctx, MultiblockPortAccess access, long requiredJoules, boolean simulate) {
        if (requiredJoules <= 0L) {
            return true;
        }
        List<PortInfo> energyPorts = ctx.ports(PortType.ENERGY, PortRole.CONSUME);
        if (energyPorts.isEmpty()) {
            energyPorts = ctx.ports().stream().filter(p -> PortType.ENERGY.equals(p.type())).toList();
        }
        long available = 0L;
        for (PortInfo port : energyPorts) {
            available += access.extractEnergy(ctx, port.pos(), requiredJoules - available, true);
            if (available >= requiredJoules) {
                break;
            }
        }
        if (available < requiredJoules) {
            return false;
        }
        if (simulate) {
            return true;
        }
        long remaining = requiredJoules;
        for (PortInfo port : energyPorts) {
            if (remaining <= 0L) {
                break;
            }
            long drawn = access.extractEnergy(ctx, port.pos(), remaining, false);
            remaining -= drawn;
        }
        return remaining <= 0L;
    }

    static long availableEnergy(StructureContext ctx, MultiblockPortAccess access, long maxProbeJoules) {
        List<PortInfo> energyPorts = ctx.ports(PortType.ENERGY, PortRole.CONSUME);
        if (energyPorts.isEmpty()) {
            energyPorts = ctx.ports().stream().filter(p -> PortType.ENERGY.equals(p.type())).toList();
        }
        long total = 0L;
        for (PortInfo port : energyPorts) {
            total += access.extractEnergy(ctx, port.pos(), maxProbeJoules - total, true);
            if (total >= maxProbeJoules) {
                break;
            }
        }
        return total;
    }

    static long availableFluidMb(StructureContext ctx, MultiblockPortAccess access, ResourceLocation fluidId) {
        long total = 0L;
        for (PortInfo port : ctx.ports(PortType.FLUID, PortRole.INPUT)) {
            TemperedFluid offered = access.offerFluid(ctx, port.pos());
            if (!offered.isEmpty() && fluidId.equals(access.fluidId(offered.fluid()))) {
                total += offered.amount();
            }
        }
        return total;
    }

    static @Nullable TemperedFluid consumeFluid(StructureContext ctx, MultiblockPortAccess access, ResourceLocation fluidId, long amountMb) {
        if (amountMb <= 0L) {
            return TemperedFluid.EMPTY;
        }
        if (availableFluidMb(ctx, access, fluidId) < amountMb) {
            return null;
        }
        long remaining = amountMb;
        TemperedFluid accumulated = TemperedFluid.EMPTY;
        for (PortInfo port : ctx.ports(PortType.FLUID, PortRole.INPUT)) {
            if (remaining <= 0L) {
                break;
            }
            TemperedFluid offered = access.offerFluid(ctx, port.pos());
            if (!offered.isEmpty() && fluidId.equals(access.fluidId(offered.fluid()))) {
                long take = Math.min(remaining, offered.amount());
                TemperedFluid taken = access.takeFluid(ctx, port.pos(), take);
                if (!taken.isEmpty()) {
                    accumulated = accumulated.isEmpty() ? taken : accumulated.mix(taken);
                    remaining -= taken.amount();
                }
            }
        }
        return remaining <= 0L ? accumulated : null;
    }

    static boolean canOutputFluid(StructureContext ctx, MultiblockPortAccess access, TemperedFluid fluid) {
        if (fluid.isEmpty()) {
            return true;
        }
        long remaining = fluid.amount();
        for (PortInfo port : ctx.ports(PortType.FLUID, PortRole.OUTPUT)) {
            long accepted = access.receiveFluid(ctx, port.pos(), fluid.withAmount(remaining), true);
            remaining -= accepted;
            if (remaining <= 0L) {
                return true;
            }
        }
        return false;
    }

    static long outputFluid(StructureContext ctx, MultiblockPortAccess access, TemperedFluid fluid) {
        if (fluid.isEmpty()) {
            return 0L;
        }
        long remaining = fluid.amount();
        for (PortInfo port : ctx.ports(PortType.FLUID, PortRole.OUTPUT)) {
            if (remaining <= 0L) {
                break;
            }
            long accepted = access.receiveFluid(ctx, port.pos(), fluid.withAmount(remaining), false);
            remaining -= accepted;
        }
        return fluid.amount() - remaining;
    }

    static void autoPushOutputs(StructureContext ctx, MultiblockPortAccess access, PortType type) {
        for (PortInfo port : ctx.ports(type, PortRole.OUTPUT)) {
            access.autoPushPort(ctx, port.pos());
        }
    }

    static int countItem(List<Container> containers, MultiblockPortAccess access, ResourceLocation itemId) {
        int total = 0;
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack stack = c.getItem(i);
                if (!stack.isEmpty() && itemId.equals(access.itemId(stack))) {
                    total += stack.getCount();
                }
            }
        }
        return total;
    }

    static boolean hasDossier(List<Container> containers, MultiblockPortAccess access, ResourceLocation topicId) {
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack stack = c.getItem(i);
                if (!stack.isEmpty() && topicId.equals(access.readResearchTopic(stack))) {
                    return true;
                }
            }
        }
        return false;
    }

    static boolean consumeItem(List<Container> containers, MultiblockPortAccess access, ResourceLocation itemId, int count) {
        if (count <= 0) {
            return true;
        }
        if (countItem(containers, access, itemId) < count) {
            return false;
        }
        int remaining = count;
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
                ItemStack stack = c.getItem(i);
                if (!stack.isEmpty() && itemId.equals(access.itemId(stack))) {
                    int take = Math.min(remaining, stack.getCount());
                    c.removeItem(i, take);
                    remaining -= take;
                }
            }
        }
        return remaining <= 0;
    }

    static boolean canInsertItem(List<Container> containers, ItemStack template, int count) {
        if (count <= 0) {
            return true;
        }
        int remaining = count;
        int maxStack = Math.max(1, template.getMaxStackSize());
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
                ItemStack slot = c.getItem(i);
                if (slot.isEmpty()) {
                    remaining -= Math.min(remaining, maxStack);
                } else if (ItemStack.isSameItemSameComponents(slot, template) && slot.getCount() < maxStack) {
                    remaining -= Math.min(remaining, maxStack - slot.getCount());
                }
            }
        }
        return remaining <= 0;
    }

    static boolean insertItem(List<Container> containers, ItemStack template, int count) {
        if (count <= 0) {
            return true;
        }
        int remaining = count;
        int maxStack = Math.max(1, template.getMaxStackSize());
        // First merge into matching stacks
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
                ItemStack slot = c.getItem(i);
                if (!slot.isEmpty() && ItemStack.isSameItemSameComponents(slot, template) && slot.getCount() < maxStack) {
                    int add = Math.min(remaining, maxStack - slot.getCount());
                    slot.grow(add);
                    c.setChanged();
                    remaining -= add;
                }
            }
        }
        // Then fill empty slots
        for (Container c : containers) {
            for (int i = 0; i < c.getContainerSize() && remaining > 0; i++) {
                ItemStack slot = c.getItem(i);
                if (slot.isEmpty()) {
                    int add = Math.min(remaining, maxStack);
                    ItemStack copy = template.copyWithCount(add);
                    c.setItem(i, copy);
                    remaining -= add;
                }
            }
        }
        return remaining <= 0;
    }
}
