package io.github.muxue1230.mig.api.spec;

import io.github.muxue1230.mig.api.MigConstants;

import java.util.Objects;

/**
 * Pure integer fixed-point handling, recoil feel, thermodynamics, reliability temperament,
 * and burst profile for a firearm.
 *
 * @param massMg               unloaded weapon mass in milligrams
 * @param recoilPitch001Mrad   per-shot vertical muzzle climb impulse in 0.01 mrad
 * @param recoilYaw001Mrad     per-shot horizontal recoil amplitude in 0.01 mrad
 * @param recoilBiasBp         directional horizontal recoil drift (-10000..+10000; + = pull right)
 * @param recoilKickZMm        rearward shoulder/slide impulse travel in mm
 * @param firstShotRecoilBp    first-shot recoil multiplier in basis points (10000 = 1.0x)
 * @param recoveryOmegaX10     critically-damped spring recovery frequency * 10 (e.g. 240 = 24.0 rad/s)
 * @param adsTimeTicks         ADS transition ticks (20 ticks = 1.0 s)
 * @param tacReloadTicks       tactical reload ticks (chambered round retained)
 * @param dryReloadTicks       dry reload ticks (empty chamber)
 * @param chamberTicks         bolt rack / chambering ticks
 * @param heatDissipationBp    barrel cooling rate multiplier in bp (10000 = 1.0x)
 * @param foulingSensitivityBp fouling multiplier sensitivity in bp (AKM long-stroke ~4500, DI ~13500)
 * @param baseSoundModBp       intrinsic muzzle report multiplier in bp (10000 = normal, <8000 = integral suppressed)
 * @param burstCount           rounds per BURST pull (0 or 1 if weapon does not use burst)
 * @param burstRpm             burst cyclic rate in RPM (0 = use WeaponSpec.rpm())
 * @param ergonomicSwayBp      hipfire/ADS idle sway multiplier in bp (10000 = 1.0x)
 * @param temperamentTag       canonical feel/temperament descriptor
 */
public record WeaponHandling(
        int massMg,
        int recoilPitch001Mrad,
        int recoilYaw001Mrad,
        int recoilBiasBp,
        int recoilKickZMm,
        int firstShotRecoilBp,
        int recoveryOmegaX10,
        int adsTimeTicks,
        int tacReloadTicks,
        int dryReloadTicks,
        int chamberTicks,
        int heatDissipationBp,
        int foulingSensitivityBp,
        int baseSoundModBp,
        int burstCount,
        int burstRpm,
        int ergonomicSwayBp,
        String temperamentTag
) {
    public static final WeaponHandling DEFAULT = new WeaponHandling(
            3_200_000,
            420,
            160,
            500,
            38,
            11_000,
            180,
            6,
            20,
            28,
            6,
            MigConstants.BP_ONE,
            MigConstants.BP_ONE,
            MigConstants.BP_ONE,
            0,
            0,
            MigConstants.BP_ONE,
            "balanced"
    );

    public WeaponHandling {
        Objects.requireNonNull(temperamentTag, "temperamentTag");
        if (massMg <= 0) throw new IllegalArgumentException("massMg must be > 0");
        if (recoilPitch001Mrad < 0) throw new IllegalArgumentException("recoilPitch001Mrad must be >= 0");
        if (recoilYaw001Mrad < 0) throw new IllegalArgumentException("recoilYaw001Mrad must be >= 0");
        if (recoilBiasBp < -MigConstants.BP_ONE || recoilBiasBp > MigConstants.BP_ONE) {
            throw new IllegalArgumentException("recoilBiasBp out of range [-10000, 10000]: " + recoilBiasBp);
        }
        if (recoilKickZMm < 0) throw new IllegalArgumentException("recoilKickZMm must be >= 0");
        if (firstShotRecoilBp <= 0) throw new IllegalArgumentException("firstShotRecoilBp must be > 0");
        if (recoveryOmegaX10 <= 0) throw new IllegalArgumentException("recoveryOmegaX10 must be > 0");
        if (adsTimeTicks <= 0) throw new IllegalArgumentException("adsTimeTicks must be > 0");
        if (tacReloadTicks <= 0) throw new IllegalArgumentException("tacReloadTicks must be > 0");
        if (dryReloadTicks <= 0) throw new IllegalArgumentException("dryReloadTicks must be > 0");
        if (chamberTicks <= 0) throw new IllegalArgumentException("chamberTicks must be > 0");
        if (heatDissipationBp <= 0) throw new IllegalArgumentException("heatDissipationBp must be > 0");
        if (foulingSensitivityBp < 0) throw new IllegalArgumentException("foulingSensitivityBp must be >= 0");
        if (baseSoundModBp <= 0) throw new IllegalArgumentException("baseSoundModBp must be > 0");
        if (burstCount < 0) throw new IllegalArgumentException("burstCount must be >= 0");
        if (burstRpm < 0) throw new IllegalArgumentException("burstRpm must be >= 0");
        if (ergonomicSwayBp <= 0) throw new IllegalArgumentException("ergonomicSwayBp must be > 0");
    }

    public boolean isIntegrallySuppressed() {
        return baseSoundModBp < 8_000;
    }

    public int effectiveBurstRpm(int baseRpm) {
        return burstRpm > 0 ? burstRpm : baseRpm;
    }
}
