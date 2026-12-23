package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Weapon optic item (reflex, holographic, prism, LPVO, sniper scope, PAS-13 thermal).
 */
public class MigOpticItem extends Item {
    private final ResourceLocation opticId;

    public MigOpticItem(ResourceLocation opticId, Properties properties) {
        super(properties.stacksTo(1));
        this.opticId = opticId;
    }

    public ResourceLocation opticId() {
        return opticId;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        OpticSpec spec = MigCanonicalCatalog.findOptic(opticId).orElse(null);
        if (spec != null && !spec.magnificationStepsBp().isEmpty()) {
            int minMag = spec.magnificationStepsBp().get(0) / MigConstants.BP_ONE;
            int maxMag = spec.magnificationStepsBp().get(spec.magnificationStepsBp().size() - 1) / MigConstants.BP_ONE;
            String magText = minMag == maxMag ? (minMag + "x") : (minMag + "-" + maxMag + "x");
            tooltip.add(Component.literal(spec.tier().name() + " | " + magText + (spec.thermal() ? " | Thermal" : ""))
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
