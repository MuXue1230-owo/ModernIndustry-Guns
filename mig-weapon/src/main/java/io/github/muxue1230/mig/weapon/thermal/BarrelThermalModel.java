package io.github.muxue1230.mig.weapon.thermal;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.WeaponStateData;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.WeaponSpec;
import io.github.muxue1230.mig.core.math.MigFixedMath;

import java.util.Objects;

/**
 * Pure integer fixed-point ({@code 0.1 K}) barrel thermodynamics model.
 * <p>
 * Models per-shot propellant heat input ({@code (propMass_mg * q_per_mg) / thermalMass}),
 * per-tick Newton cooling toward {@link MigConstants#AMBIENT_TEMP_01K} ({@code 2932 = 20.0 °C}),
 * closed-bolt cook-off arming/discharge at {@link MigConstants#COOK_OFF_TEMP_01K} ({@code 4432 = 170.0 °C}),
 * and guaranteed open-bolt cook-off immunity (e.g. {@code mig:weapon_m240b}).
 */
public final class BarrelThermalModel {
    /**
     * Absorbed barrel thermal energy per milligram of propellant in milli-Joules ({@code 1_200 mJ/mg}).
     * Exact dimensional conversion to {@code 0.1 K}:
     * {@code delta01K = (propMassMg * Q_ABSORBED_MILLIJ_PER_MG) / (thermalMassJPerK * 100)}.
     */
    public static final long Q_ABSORBED_MILLIJ_PER_MG = 1_200L;

    /**
     * Default Newton cooling rate in basis points per tick ({@code 25 bp = 0.25% / tick}).
     */
    public static final int DEFAULT_COOL_RATE_BP = 25;

    /** Minimum cook-off fuse delay in ticks when barrel is extremely hot. */
    public static final int MIN_COOK_OFF_TICKS = 20;

    /** Maximum cook-off fuse delay in ticks right at the cook-off threshold. */
    public static final int MAX_COOK_OFF_TICKS = 60;

    /** Maximum clamped barrel temperature in {@code 0.1 K} (1200 °C = 14732). */
    public static final int MAX_BARREL_TEMP_01K = 14_732;

    private BarrelThermalModel() {}

    public record ThermalTickResult(
            int nextTemp01K,
            int nextCookOffTicks,
            boolean cookOffDischarged
    ) {}

    /**
     * Computes the temperature rise in {@code 0.1 K} for firing a single cartridge.
     */
    public static int shotHeatDelta01K(long propMassMg, int thermalMassJPerK) {
        if (propMassMg <= 0L) {
            return 0;
        }
        if (thermalMassJPerK <= 0) {
            throw new IllegalArgumentException("thermalMassJPerK must be > 0");
        }
        long delta = FixedMath.mulDiv(propMassMg, Q_ABSORBED_MILLIJ_PER_MG, (long) thermalMassJPerK * 100L);
        return (int) Math.max(1L, delta);
    }

    /**
     * Returns the new barrel temperature in {@code 0.1 K} after firing {@code ammo} in {@code weapon}.
     */
    public static int applyShotHeat(int currentTemp01K, WeaponSpec weapon, AmmoSpec ammo) {
        Objects.requireNonNull(weapon, "weapon");
        Objects.requireNonNull(ammo, "ammo");
        int delta = shotHeatDelta01K(ammo.propMassMg(), weapon.thermalMassJPerK());
        return MigFixedMath.clamp(currentTemp01K + delta, 0, MAX_BARREL_TEMP_01K);
    }

    /**
     * Advances Newton cooling by one tick toward {@code ambientTemp01K} with cooling factor {@code kCoolBp / 10_000}.
     */
    public static int coolOneTick(int currentTemp01K, int ambientTemp01K, int kCoolBp) {
        if (kCoolBp <= 0 || currentTemp01K == ambientTemp01K) {
            return currentTemp01K;
        }
        if (currentTemp01K > ambientTemp01K) {
            int diff = currentTemp01K - ambientTemp01K;
            int step = (int) FixedMath.mulDiv(diff, kCoolBp, MigConstants.BP_ONE);
            if (step <= 0) {
                step = 1;
            }
            return Math.max(ambientTemp01K, currentTemp01K - step);
        }
        int diff = ambientTemp01K - currentTemp01K;
        int step = (int) FixedMath.mulDiv(diff, kCoolBp, MigConstants.BP_ONE);
        if (step <= 0) {
            step = 1;
        }
        return Math.min(ambientTemp01K, currentTemp01K + step);
    }

    /**
     * Computes initial cook-off countdown ticks in {@code [20, 60]} when a closed-bolt firearm
     * holds a live chambered round at {@code barrelTemp01K >= 4432}.
     */
    public static int computeCookOffFuseTicks(int barrelTemp01K) {
        if (barrelTemp01K < MigConstants.COOK_OFF_TEMP_01K) {
            return 0;
        }
        int excess = barrelTemp01K - MigConstants.COOK_OFF_TEMP_01K;
        return MigFixedMath.clamp(MAX_COOK_OFF_TICKS - (excess / 25), MIN_COOK_OFF_TICKS, MAX_COOK_OFF_TICKS);
    }

    /**
     * Steps barrel cooling and closed-bolt cook-off countdown for a single server tick.
     * <p>
     * Open-bolt firearms ({@link WeaponSpec#openBolt()} {@code == true}, e.g. {@code mig:weapon_m240b})
     * are strictly immune to cook-off and always return {@code nextCookOffTicks = 0, cookOffDischarged = false}.
     */
    public static ThermalTickResult tick(
            WeaponSpec weapon,
            int currentTemp01K,
            int currentCookOffTicks,
            boolean hasChamberedLiveRound,
            int ambientTemp01K,
            int kCoolBp
    ) {
        Objects.requireNonNull(weapon, "weapon");
        int nextTemp = coolOneTick(currentTemp01K, ambientTemp01K, kCoolBp);

        if (weapon.openBolt() || !hasChamberedLiveRound || nextTemp < MigConstants.COOK_OFF_TEMP_01K) {
            return new ThermalTickResult(nextTemp, 0, false);
        }

        if (currentCookOffTicks <= 0) {
            int armed = computeCookOffFuseTicks(nextTemp);
            return new ThermalTickResult(nextTemp, armed, false);
        }

        if (currentCookOffTicks == 1) {
            return new ThermalTickResult(nextTemp, 0, true);
        }

        return new ThermalTickResult(nextTemp, currentCookOffTicks - 1, false);
    }

    /**
     * Convenience overload using {@link MigConstants#AMBIENT_TEMP_01K} and {@link #DEFAULT_COOL_RATE_BP}.
     */
    public static ThermalTickResult tick(WeaponSpec weapon, WeaponStateData state, boolean hasLiveChamberedRound) {
        return tick(weapon, state, hasLiveChamberedRound, MigConstants.BP_ONE);
    }

    /**
     * Steps barrel cooling scaled by the firearm's {@code heatDissipationBp} and any attached muzzle heat modifier.
     */
    public static ThermalTickResult tick(
            WeaponSpec weapon,
            WeaponStateData state,
            boolean hasLiveChamberedRound,
            int attachmentHeatModBp
    ) {
        Objects.requireNonNull(state, "state");
        int dissBp = weapon.handling().heatDissipationBp();
        int effHeatMod = Math.max(5_000, attachmentHeatModBp);
        int coolBp = (int) Math.max(1L, FixedMath.mulDiv(
                FixedMath.mulDiv(DEFAULT_COOL_RATE_BP, dissBp, MigConstants.BP_ONE),
                MigConstants.BP_ONE,
                effHeatMod
        ));
        return tick(
                weapon,
                state.barrelTemp01K(),
                state.cookOffTicks(),
                hasLiveChamberedRound,
                MigConstants.AMBIENT_TEMP_01K,
                coolBp
        );
    }
}
