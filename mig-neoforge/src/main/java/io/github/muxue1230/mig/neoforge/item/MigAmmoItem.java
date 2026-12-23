package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.CaliberSpec;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;

/**
 * Ammunition cartridge item backed by {@link AmmoSpec}.
 */
public class MigAmmoItem extends Item {
    private final ResourceLocation ammoId;

    public MigAmmoItem(ResourceLocation ammoId, Properties properties) {
        super(properties.stacksTo(64));
        this.ammoId = ammoId;
    }

    public ResourceLocation ammoId() {
        return ammoId;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        AmmoSpec spec = MigCanonicalCatalog.findAmmo(ammoId).orElse(null);
        if (spec != null) {
            String cal = MigCanonicalCatalog.findCaliber(spec.caliberId())
                    .map(CaliberSpec::displayName)
                    .orElse(spec.caliberId().getPath());
            int vMs = spec.refVelocityMmS() / 1_000;
            String rhaMm = String.format("%.1f mm RHA", spec.rhaRefUm() / 1000.0);
            tooltip.add(Component.literal(spec.tier().name() + " | " + cal + " | " + vMs + " m/s | " + rhaMm)
                    .withStyle(ChatFormatting.GRAY));
        }
    }
}
