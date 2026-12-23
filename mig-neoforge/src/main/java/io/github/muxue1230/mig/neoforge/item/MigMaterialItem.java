package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;

/**
 * Industrial firearm/munitions component, replaceable service part, or propellant intermediate item.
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
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(this);
        MigCanonicalCatalog.ServicePartSpec sp = MigCanonicalCatalog.findServicePart(itemId).orElse(null);
        if (sp != null) {
            tooltip.add(Component.literal(tierLabel.toUpperCase() + " | Service: " + sp.slot().id())
                    .withStyle(ChatFormatting.GRAY));
            List<String> mods = new ArrayList<>();
            addPctMod(mods, "Disp", sp.dispersionModBp());
            addPctMod(mods, "Vel", sp.velocityModBp());
            addPctMod(mods, "Rec", sp.recoilModBp());
            addPctMod(mods, "ADS", sp.adsSpeedModBp());
            addPctMod(mods, "Mis", sp.misfireModBp());
            addPctMod(mods, "Stv", sp.stovepipeModBp());
            addPctMod(mods, "FTF", sp.ftfModBp());
            addPctMod(mods, "Dbl", sp.doubleFeedModBp());
            addPctMod(mods, "Wear", sp.wearRateModBp());
            if (!mods.isEmpty()) {
                tooltip.add(Component.literal(String.join(" ", mods)).withStyle(ChatFormatting.DARK_GREEN));
            }
            int wearBp = stack.getOrDefault(MigRegistriesNeo.PART_WEAR.get(), 0);
            int work = MigDataComponents.readWorkmanship(stack);
            int ht = MigDataComponents.readHeatTreatment(stack);
            int temp01K = MigDataComponents.readTemperature(stack);
            String tempPart = temp01K > MigConstants.AMBIENT_TEMP_01K + 50
                    ? " | " + ((temp01K - MigConstants.ZERO_CELSIUS_01K) / 10) + "°C"
                    : "";
            tooltip.add(Component.literal("Wear: " + (wearBp / 100) + "% | W:" + work + " | HT:" + ht + tempPart)
                    .withStyle(ChatFormatting.DARK_GRAY));
        } else {
            tooltip.add(Component.literal(tierLabel.toUpperCase()).withStyle(ChatFormatting.GRAY));
        }
        if (hazardous) {
            tooltip.add(Component.translatable("condition.mig.munitions_safety").withStyle(ChatFormatting.YELLOW));
        }
    }

    private static void addPctMod(List<String> out, String label, int bp) {
        if (bp == MigConstants.BP_ONE) return;
        int pct = (bp - MigConstants.BP_ONE) / 100;
        out.add(label + (pct > 0 ? "+" : "") + pct + "%");
    }
}
