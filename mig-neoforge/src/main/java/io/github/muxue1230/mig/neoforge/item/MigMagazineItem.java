package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.component.MagazineStateData;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.mag.MagazineOps;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Detachable magazine / belt box item holding a LIFO {@link MagazineStateData} component.
 */
public class MigMagazineItem extends Item {
    private final ResourceLocation partId;
    private final ResourceLocation caliberId;
    private final int capacity;

    public MigMagazineItem(ResourceLocation partId, ResourceLocation caliberId, int capacity, Properties properties) {
        super(properties.stacksTo(16));
        this.partId = partId;
        this.caliberId = caliberId;
        this.capacity = capacity;
    }

    public ResourceLocation partId() {
        return partId;
    }

    public ResourceLocation caliberId() {
        return caliberId;
    }

    public int capacity() {
        return capacity;
    }

    public MagazineStateData getOrCreateState(ItemStack stack) {
        MagazineStateData data = stack.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        if (data != null) {
            return data;
        }
        return MagazineOps.createEmpty(caliberId, capacity);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        MagazineStateData data = getOrCreateState(stack);
        tooltip.add(Component.literal("Rounds: " + data.count() + "/" + data.capacity())
                .withStyle(ChatFormatting.GRAY));
    }
}
