package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.RailStandard;
import io.github.muxue1230.mig.core.component.MigDataComponents;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Firearm rail/adapter/muzzle/underbarrel/stock attachment part item.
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
            String rail = spec.railStandard() != RailStandard.NONE ? " | Rail: " + spec.railStandard().id() : "";
            tooltip.add(Component.literal(spec.tier().name() + " | Slot: " + spec.slot().id() + rail)
                    .withStyle(ChatFormatting.GRAY));
            if (spec.providesRail() != RailStandard.NONE) {
                tooltip.add(Component.literal("Provides Rail: " + spec.providesRail().id())
                        .withStyle(ChatFormatting.AQUA));
            }
            if (!spec.compatibleCalibers().isEmpty()) {
                String cals = spec.compatibleCalibers().stream()
                        .map(ResourceLocation::getPath)
                        .collect(Collectors.joining(", "));
                tooltip.add(Component.literal("Cal: " + cals).withStyle(ChatFormatting.DARK_GRAY));
            }
            List<String> mods = new ArrayList<>();
            addPctMod(mods, "Rec", spec.recoilModBp());
            addPctMod(mods, "Disp", spec.dispersionModBp());
            addPctMod(mods, "Vel", spec.velocityModBp());
            addPctMod(mods, "Snd", spec.soundModBp());
            addPctMod(mods, "ADS", spec.adsSpeedModBp());
            addPctMod(mods, "Sway", spec.swayModBp());
            addPctMod(mods, "Heat", spec.heatModBp());
            if (!mods.isEmpty()) {
                tooltip.add(Component.literal(String.join(" ", mods)).withStyle(ChatFormatting.DARK_GREEN));
            }
        }
        int wearBp = stack.getOrDefault(MigRegistriesNeo.PART_WEAR.get(), 0);
        int work = MigDataComponents.readWorkmanship(stack);
        int ht = MigDataComponents.readHeatTreatment(stack);
        if (wearBp > 0 || work < MigConstants.DEFAULT_WORKMANSHIP || ht > 0) {
            tooltip.add(Component.literal("Wear: " + (wearBp / 100) + "% | W:" + work + " | HT:" + ht)
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
    }

    private static void addPctMod(List<String> out, String label, int bp) {
        if (bp == MigConstants.BP_ONE) return;
        int pct = (bp - MigConstants.BP_ONE) / 100;
        out.add(label + (pct > 0 ? "+" : "") + pct + "%");
    }
}
