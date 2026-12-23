package io.github.muxue1230.mig.neoforge.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Industrial firearm/munitions component or propellant intermediate item.
 */
public class MigMaterialItem extends Item {
    private final String tierLabel;
    private final boolean hazardous;

    public MigMaterialItem(String tierLabel, boolean hazardous, Properties properties) {
        super(properties);
        this.tierLabel = tierLabel;
        this.hazardous = hazardous;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal(tierLabel.toUpperCase()).withStyle(ChatFormatting.GRAY));
        if (hazardous) {
            tooltip.add(Component.translatable("condition.mig.munitions_safety").withStyle(ChatFormatting.YELLOW));
        }
    }
}
