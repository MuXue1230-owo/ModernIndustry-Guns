package io.github.muxue1230.mig.neoforge.item;

import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.CaliberSpec;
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

/**
 * Firearm item backed by {@code mig:weapon_state}, {@code mig:attachments}, {@code mig:optic_state},
 * {@code mig:magazine_state}, and server-only {@code mig:hidden_faults}.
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
        }
        WeaponStateData state = stack.getOrDefault(MigRegistriesNeo.WEAPON_STATE.get(), WeaponStateData.DEFAULT);
        int tempC = (state.barrelTemp01K() - MigConstants.ZERO_CELSIUS_01K) / 10;
        var mag = stack.get(MigRegistriesNeo.MAGAZINE_STATE.get());
        int magRounds = mag != null ? mag.count() : 0;
        int magCap = mag != null ? mag.capacity() : (spec != null ? spec.capacity() : 0);
        tooltip.add(Component.literal(
                state.fireMode().name() + " | Mag: " + magRounds + "/" + magCap
                        + " | Chamber: " + (state.hasChamberedRound() ? "1" : "0")
                        + " | " + tempC + "°C"
        ).withStyle(ChatFormatting.DARK_GRAY));
    }
}
