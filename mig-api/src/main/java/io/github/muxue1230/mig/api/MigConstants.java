package io.github.muxue1230.mig.api;

/**
 * Canonical constants and integer fixed-point unit scales for Modern Industry: Guns (mig).
 */
public final class MigConstants {
    public static final String MOD_ID = "mig";
    public static final String API_VERSION = "0.1.0";
    public static final String MANUFACTURER = "MI-ARSENAL";

    // Fixed-point unit scales
    /** Basis points representing 1.0 (100.00%). */
    public static final int BP_ONE = 10_000;
    /** 1 radian in 0.01 mrad units. */
    public static final int RADIAN_001_MRAD = 100_000;
    /** Full circle (2*pi) in 0.01 mrad units. */
    public static final int TWO_PI_001_MRAD = 628_319;
    /** 1 MOA in 0.01 mrad units (~0.29089 mrad). */
    public static final int MOA_001_MRAD = 29;

    // Temperature constants (0.1 K, matching mi-api Temperature)
    public static final int ZERO_CELSIUS_01K = 2732;
    /** 20.0 °C ambient baseline. */
    public static final int AMBIENT_TEMP_01K = 2932;
    /** 35.0 °C max safe munitions storage temperature. */
    public static final int MUNITIONS_MAX_TEMP_01K = 3082;
    /** 170.0 °C closed-bolt chamber cook-off threshold. */
    public static final int COOK_OFF_TEMP_01K = 4432;

    // Nitration reactor thermal zones (0.1 K)
    /** 15.0 °C minimum nitration operating temperature. */
    public static final int NITRATION_MIN_TEMP_01K = 2882;
    /** 30.0 °C upper bound of normal nitration zone. */
    public static final int NITRATION_NORMAL_MAX_01K = 3032;
    /** 45.0 °C upper bound of thermal-drift (4x wear) nitration zone. */
    public static final int NITRATION_DRIFT_MAX_01K = 3182;
    /** 55.0 °C emergency relief dump threshold. */
    public static final int NITRATION_RELIEF_TEMP_01K = 3282;

    // Ballistics environment
    /** Speed of sound at 20°C in mm/s (340.3 m/s). */
    public static final int SPEED_OF_SOUND_MM_S = 340_300;
    /** Standard gravitational acceleration in mm/s^2. */
    public static final int GRAVITY_MM_S2 = 9_807;
    /** Ticks per second. */
    public static final int TICKS_PER_SECOND = 20;

    // Lean & anti-clipping geometry (micrometers)
    /** ±0.42 m lateral lean offset. */
    public static final int LEAN_OFFSET_UM = 420_000;
    /** 0.22 m anti-clipping sphere cast radius. */
    public static final int LEAN_RADIUS_UM = 220_000;
    /** 0.18 m minimum wall clearance. */
    public static final int LEAN_CLEARANCE_UM = 180_000;

    // MI Quality defaults
    public static final int DEFAULT_WORKMANSHIP = 8;
    public static final int MAX_WORKMANSHIP = 8;
    public static final int DEFAULT_HEAT_TREATMENT = 0;
    public static final int MAX_HEAT_TREATMENT = 3;

    // Input timings (ms)
    public static final int DOUBLE_TAP_R_MS = 220;
    public static final int HOLD_G_MS = 320;

    // NIJ Plate RHA equivalents (um)
    public static final int RHA_NIJ_IIA_UM = 2_500;
    public static final int RHA_NIJ_IIIA_UM = 4_800;
    public static final int RHA_NIJ_III_UM = 12_500;
    public static final int RHA_NIJ_IV_UM = 19_000;

    // Vanilla armor RHA equivalents (um)
    public static final int RHA_LEATHER_UM = 500;
    public static final int RHA_GOLD_UM = 1_500;
    public static final int RHA_CHAIN_IRON_UM = 3_500;
    public static final int RHA_DIAMOND_UM = 6_500;
    public static final int RHA_NETHERITE_UM = 9_500;

    private MigConstants() {}
}
