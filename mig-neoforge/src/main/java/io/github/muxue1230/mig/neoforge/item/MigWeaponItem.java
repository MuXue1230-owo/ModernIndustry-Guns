package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.AttachmentsData;
import io.github.muxue1230.mig.api.component.InstalledServicePart;
import io.github.muxue1230.mig.api.component.ServicePartsData;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AttachmentSlot;
import io.github.muxue1230.mig.api.spec.CaliberSpec;
import io.github.muxue1230.mig.api.spec.ServicePartSlot;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Firearm item backed by {@code mig:weapon_state}, {@code mig:attachments}, {@code mig:optic_state},
 * {@code mig:magazine_state}, {@code mig:service_parts}, and server-only {@code mig:hidden_faults}.
 * <p>
 * Strictly obeys the zero-text fault rule: client tooltips NEVER display fault names.
 */
public class MigWeaponItem extends Item {
    private final ResourceLocation weaponId;

    public MigWeaponItem(ResourceLocation weaponId, Properties properties) {
        super(properties.stacksTo(1));
        this.weaponId = weaponId;
    }

    public ResourceLocation weaponId() {
        return weaponId;
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        WeaponStateData state = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        return state.barrelWearBp() > 0;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        WeaponStateData state = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        int remaining = Math.max(0, MigConstants.BP_ONE - state.barrelWearBp());
        return Math.round((remaining * 13.0f) / MigConstants.BP_ONE);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.translatable("tooltip.mig.manufacturer").withStyle(ChatFormatting.GOLD));
        WeaponSpec spec = MigCanonicalCatalog.findWeapon(weaponId).orElse(null);
        if (spec != null) {
            String caliberName = MigCanonicalCatalog.findCaliber(spec.caliberId())
                    .map(CaliberSpec::displayName)
                    .orElse(spec.caliberId().getPath());
            tooltip.add(Component.literal(spec.tier().name() + " | " + caliberName + " | " + spec.rpm() + " RPM")
                    .withStyle(ChatFormatting.GRAY));
            String massKg = String.format(Locale.ROOT, "%.2f kg", spec.handling().massMg() / 1_000_000.0);
            Component tempLabel = Component.translatable("tooltip.mig.temperament." + spec.handling().temperamentTag());
            tooltip.add(Component.literal(massKg + " | " + spec.barrelMm() + " mm | ").append(tempLabel)
                    .withStyle(ChatFormatting.AQUA));
        }
        WeaponStateData state = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        AttachmentsData attach = stack.getOrDefault(MigRegistriesNeo.ATTACHMENTS.get(), AttachmentsData.EMPTY);
        ServicePartsData serviceParts = stack.getOrDefault(MigRegistriesNeo.SERVICE_PARTS.get(), ServicePartsData.EMPTY);
        int tempC = (state.barrelTemp01K() - MigConstants.ZERO_CELSIUS_01K) / 10;
        int wearPct = state.barrelWearBp() / 100;
        var mag = stack.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        boolean detachableMag = spec != null && spec.slots().contains(AttachmentSlot.MAGAZINE);
        Component modeLabel = Component.translatable("tooltip.mig.fire_mode." + state.fireMode().name().toLowerCase(Locale.ROOT));
        String chStr = state.hasChamberedRound() ? "1" : "0";
        if (detachableMag && attach.get(AttachmentSlot.MAGAZINE) == null) {
            tooltip.add(Component.translatable("tooltip.mig.no_mag").withStyle(ChatFormatting.RED));
            tooltip.add(Component.translatable(
                    wearPct > 0 ? "tooltip.mig.status_no_mag_wear" : "tooltip.mig.status_no_mag",
                    modeLabel, chStr, tempC, wearPct
            ).withStyle(ChatFormatting.DARK_GRAY));
        } else {
            int magRounds = mag != null ? mag.count() : 0;
            int magCap = mag != null ? mag.capacity() : (spec != null ? spec.capacity() : 0);
            tooltip.add(Component.translatable(
                    wearPct > 0 ? "tooltip.mig.status_line_wear" : "tooltip.mig.status_line",
                    modeLabel, magRounds, magCap, chStr, tempC, wearPct
            ).withStyle(ChatFormatting.DARK_GRAY));
        }
        if (!attach.attachedParts().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.mig.attachments").withStyle(ChatFormatting.DARK_AQUA));
            for (Map.Entry<AttachmentSlot, ResourceLocation> e : attach.attachedParts().entrySet()) {
                tooltip.add(Component.translatable("tooltip.mig.mounted_prefix",
                        Component.translatable("tooltip.mig.attachment_slot." + e.getKey().id()),
                        Component.translatable("item." + e.getValue().getNamespace() + "." + e.getValue().getPath()))
                        .withStyle(ChatFormatting.GRAY));
            }
        }
        if (!serviceParts.parts().isEmpty()) {
            tooltip.add(Component.translatable("tooltip.mig.service_parts").withStyle(ChatFormatting.DARK_GREEN));
            for (Map.Entry<ServicePartSlot, InstalledServicePart> e : serviceParts.parts().entrySet()) {
                int spWear = e.getValue().wearBp() / 100;
                tooltip.add(Component.translatable("tooltip.mig.mounted_prefix",
                        Component.translatable("tooltip.mig.service_part." + e.getKey().id()),
                        Component.translatable("item." + e.getValue().partId().getNamespace() + "." + e.getValue().partId().getPath())
                                .append(Component.literal(" (" + spWear + "%)")))
                        .withStyle(ChatFormatting.DARK_GRAY));
            }
        }
    }
}
