package io.github.muxue1230.mig.api.spec;

import io.github.muxue1230.mig.api.weapon.FaultType;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Pure firearm specification.
 *
 * @param id                    canonical weapon item ID (e.g. mig:weapon_m4a1)
 * @param displayName           display name
 * @param tier                  tech tier
 * @param caliberId             chambered caliber ID
 * @param barrelMm              barrel length in mm
 * @param feedAction            feed/action descriptor (e.g. "box_mag_di", "belt_gas_piston")
 * @param openBolt              true if open-bolt (immune to cook-off)
 * @param fireModes             supported fire modes
 * @param rpm                   cyclic rate of fire (rounds per minute)
 * @param railStandards         supported rail standards
 * @param capacity              standard magazine/cylinder/tube capacity
 * @param baseFaultRatesPer10k  base fault probabilities per 10,000 shots by fault type
 * @param slots                 supported attachment slots
 * @param baseDispersion001Mrad mechanical MOA/dispersion in 0.01 mrad
 * @param thermalMassJPerK      barrel thermal capacity in J/K
 * @param handling              real-world mass, recoil feel, recovery, reload, cooling, fouling &amp; burst profile
 */
public record WeaponSpec(
        ResourceLocation id,
        String displayName,
        TechTier tier,
        ResourceLocation caliberId,
        int barrelMm,
        String feedAction,
        boolean openBolt,
        List<FireMode> fireModes,
        int rpm,
        Set<RailStandard> railStandards,
        int capacity,
        Map<FaultType, Integer> baseFaultRatesPer10k,
        Set<AttachmentSlot> slots,
        int baseDispersion001Mrad,
        int thermalMassJPerK,
        WeaponHandling handling
) {
    /** Backwards-compatible constructor using {@link WeaponHandling#DEFAULT}. */
    public WeaponSpec(
            ResourceLocation id,
            String displayName,
            TechTier tier,
            ResourceLocation caliberId,
            int barrelMm,
            String feedAction,
            boolean openBolt,
            List<FireMode> fireModes,
            int rpm,
            Set<RailStandard> railStandards,
            int capacity,
            Map<FaultType, Integer> baseFaultRatesPer10k,
            Set<AttachmentSlot> slots,
            int baseDispersion001Mrad,
            int thermalMassJPerK
    ) {
        this(
                id, displayName, tier, caliberId, barrelMm, feedAction, openBolt,
                fireModes, rpm, railStandards, capacity, baseFaultRatesPer10k,
                slots, baseDispersion001Mrad, thermalMassJPerK, WeaponHandling.DEFAULT
        );
    }

    public WeaponSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(displayName, "displayName");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(caliberId, "caliberId");
        Objects.requireNonNull(feedAction, "feedAction");
        handling = handling != null ? handling : WeaponHandling.DEFAULT;
        fireModes = List.copyOf(fireModes);
        railStandards = Set.copyOf(railStandards);
        baseFaultRatesPer10k = Map.copyOf(baseFaultRatesPer10k);
        slots = Set.copyOf(slots);
        if (barrelMm <= 0) throw new IllegalArgumentException("barrelMm must be > 0");
        if (rpm <= 0) throw new IllegalArgumentException("rpm must be > 0");
        if (capacity <= 0) throw new IllegalArgumentException("capacity must be > 0");
        if (baseDispersion001Mrad < 0) throw new IllegalArgumentException("baseDispersion001Mrad must be >= 0");
        if (thermalMassJPerK <= 0) throw new IllegalArgumentException("thermalMassJPerK must be > 0");
    }
}
