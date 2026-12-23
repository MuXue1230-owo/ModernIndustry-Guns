package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Ballistic NIJ armor plate item backed by {@code mig:armor_plate}.
 */
public class MigArmorPlateItem extends Item {
    private final ResourceLocation plateId;

    public MigArmorPlateItem(ResourceLocation plateId, Properties properties) {
        super(properties.stacksTo(1));
        this.plateId = plateId;
    }

    public ResourceLocation plateId() {
        return plateId;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plateId).orElse(null);
        ArmorPlateData data = stack.get(MigRegistriesNeo.ARMOR_PLATE.get());
        int integrityBp = data != null ? data.integrityBp() : MigConstants.BP_ONE;
        if (spec != null) {
            tooltip.add(Component.literal(spec.tier().name() + " | NIJ " + spec.level().name()
                            + " | " + String.format("%.1f mm RHA", spec.rhaUm() / 1000.0)
                            + " | " + (integrityBp / 100) + "%")
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
