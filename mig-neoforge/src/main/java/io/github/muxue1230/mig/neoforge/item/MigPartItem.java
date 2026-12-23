package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Firearm rail/muzzle/underbarrel attachment part item.
 */
public class MigPartItem extends Item {
    private final ResourceLocation partId;

    public MigPartItem(ResourceLocation partId, Properties properties) {
        super(properties.stacksTo(16));
        this.partId = partId;
    }

    public ResourceLocation partId() {
        return partId;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        PartSpec spec = MigCanonicalCatalog.findPart(partId).orElse(null);
        if (spec != null) {
            tooltip.add(Component.literal(spec.tier().name() + " | Slot: " + spec.slot().id())
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
