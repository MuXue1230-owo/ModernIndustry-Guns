package io.github.muxue1230.mig.api.spec;

import net.minecraft.resources.ResourceLocation;

import java.util.Objects;

/**
 * Pure fixed-point ammunition specification.
 *
 * @param id                canonical ammo item ID (e.g. mig:ammo_762x51_m80)
 * @param tier              tech tier (R1..R4)
 * @param caliberId         caliber ID
 * @param projMassMg        single projectile/pellet mass in mg
 * @param propMassMg        propellant charge mass in mg
 * @param refBarrelMm       reference test barrel length in mm
 * @param refVelocityMmS    muzzle velocity from reference barrel in mm/s
 * @param chamberPressurePa peak chamber pressure in Pa
 * @param bcMilli           G1 ballistic coefficient in milli-units (0.393 -> 393)
 * @param rhaRefUm          reference RHA penetration at muzzle velocity in um
 * @param pellets           projectile count per cartridge (1 for rifle/pistol/slug, 9 for 00 buckshot)
 * @param expansionBp       terminal wound expansion multiplier in basis points (10000 = 1.0x)
 * @param wearBp            barrel wear multiplier in basis points
 * @param foulingBp         chamber/barrel fouling multiplier in basis points
 * @param fragThresholdMmS  fragmentation velocity threshold in mm/s (0 = no frag)
 * @param tracer            true if tracer compound present
 * @param blackPowder       true if black-powder load (increased fouling & smoke)
 */
public record AmmoSpec(
        ResourceLocation id,
        TechTier tier,
        ResourceLocation caliberId,
        long projMassMg,
        long propMassMg,
        int refBarrelMm,
        int refVelocityMmS,
        long chamberPressurePa,
        int bcMilli,
        int rhaRefUm,
        int pellets,
        int expansionBp,
        int wearBp,
        int foulingBp,
        int fragThresholdMmS,
        boolean tracer,
        boolean blackPowder
) {
    public AmmoSpec {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(tier, "tier");
        Objects.requireNonNull(caliberId, "caliberId");
        if (projMassMg <= 0) throw new IllegalArgumentException("projMassMg must be > 0");
        if (propMassMg < 0) throw new IllegalArgumentException("propMassMg must be >= 0");
        if (refBarrelMm <= 0) throw new IllegalArgumentException("refBarrelMm must be > 0");
        if (refVelocityMmS <= 0) throw new IllegalArgumentException("refVelocityMmS must be > 0");
        if (chamberPressurePa <= 0) throw new IllegalArgumentException("chamberPressurePa must be > 0");
        if (bcMilli <= 0) throw new IllegalArgumentException("bcMilli must be > 0");
        if (rhaRefUm < 0) throw new IllegalArgumentException("rhaRefUm must be >= 0");
        if (pellets <= 0) throw new IllegalArgumentException("pellets must be > 0");
        if (expansionBp <= 0) throw new IllegalArgumentException("expansionBp must be > 0");
        if (wearBp < 0) throw new IllegalArgumentException("wearBp must be >= 0");
        if (foulingBp < 0) throw new IllegalArgumentException("foulingBp must be >= 0");
        if (fragThresholdMmS < 0) throw new IllegalArgumentException("fragThresholdMmS must be >= 0");
    }
}
