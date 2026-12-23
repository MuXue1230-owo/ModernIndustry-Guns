package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.spec.OpticSpec;
import io.github.muxue1230.mig.api.spec.PartSpec;
import io.github.muxue1230.mig.api.spec.RailStandard;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.ArrayList;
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
            String rail = spec.railStandard() != RailStandard.NONE ? " | Rail: " + spec.railStandard().id() : "";
            tooltip.add(Component.literal(spec.tier().name() + " | " + magText + (spec.thermal() ? " | Thermal" : "") + rail)
                    .withStyle(ChatFormatting.GRAY));
            tooltip.add(Component.literal("Zero: " + spec.zeroMinM() + "-" + spec.zeroMaxM() + "m (step " + spec.zeroStepM() + "m)")
                    .withStyle(ChatFormatting.DARK_GRAY));
        }
        PartSpec part = MigCanonicalCatalog.findPart(opticId).orElse(null);
        if (part != null) {
            List<String> mods = new ArrayList<>();
            addPctMod(mods, "Disp", part.dispersionModBp());
            addPctMod(mods, "ADS", part.adsSpeedModBp());
            addPctMod(mods, "Sway", part.swayModBp());
            if (!mods.isEmpty()) {
                tooltip.add(Component.literal(String.join(" ", mods)).withStyle(ChatFormatting.DARK_GREEN));
            }
        }
    }

    private static void addPctMod(List<String> out, String label, int bp) {
        if (bp == MigConstants.BP_ONE) return;
        int pct = (bp - MigConstants.BP_ONE) / 100;
        out.add(label + (pct > 0 ? "+" : "") + pct + "%");
    }
}
