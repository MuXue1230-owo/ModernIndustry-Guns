package io.github.muxue1230.mig.industry.machine;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.ballistics.ExternalBallistics;
import io.github.muxue1230.mig.ballistics.InternalBallistics;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.industry.plc.PlcReservationState;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure-integer core logic for {@code mig:ballistic_chronograph}.
 * <p>
 * Measures fired projectiles or batch test runs ({@code velocity_ms}, {@code energy_j},
 * {@code rha_um}, {@code sd_ms}, {@code passed}) and exposes {@link ControlPoint},
 * {@link DataPointProvider}, and {@link IRwsPlcEndpoint}.
 */
public final class BallisticChronographCore implements ControlPoint, DataPointProvider, IRwsPlcEndpoint {
    public static final int MAX_SAMPLES = 32;

    public record Measurement(
            int velocityMs,
            int velocityMmS,
            long energyJ,
            int rhaUm,
            int sdMs,
            boolean passed,
            int sampleCount
    ) {}

    private final PlcReservationState reservation = new PlcReservationState();
    private final int[] sampleVelocitiesMmS = new int[MAX_SAMPLES];

    private String label = "ballistic_chronograph";
    private boolean runEnabled = true;
    private int minPassVelocityMs = 300;
    private int minPassRhaUm = 2_000;
    private int maxSdMs = 15;

    private int sampleHead;
    private int sampleCount;
    private int lastVelocityMmS;
    private int lastVelocityMs;
    private long lastEnergyJ;
    private int lastRhaUm;
    private int lastSdMs;
    private boolean lastPassed;

    /**
     * Records a projectile passing through the chronograph gate with exact measured velocity {@code velocityMmS}.
     */
    public Measurement recordShot(AmmoSpec ammo, int measuredVelocityMmS) {
        Objects.requireNonNull(ammo, "ammo");
        if (!runEnabled || measuredVelocityMmS <= 0) {
            return currentMeasurement();
        }
        long pelletEnergyJ = InternalBallistics.muzzleEnergyJ(ammo.projMassMg(), measuredVelocityMmS);
        long totalEnergyJ = MigFixedMath.mul(pelletEnergyJ, ammo.pellets());
        int rhaUm = ExternalBallistics.instantaneousRhaUm(ammo.rhaRefUm(), measuredVelocityMmS, ammo.refVelocityMmS());

        sampleVelocitiesMmS[sampleHead] = measuredVelocityMmS;
        sampleHead = (sampleHead + 1) % MAX_SAMPLES;
        if (sampleCount < MAX_SAMPLES) {
            sampleCount++;
        }

        lastVelocityMmS = measuredVelocityMmS;
        lastVelocityMs = measuredVelocityMmS / 1_000;
        lastEnergyJ = totalEnergyJ;
        lastRhaUm = rhaUm;
        lastSdMs = computeSampleSdMs();
        lastPassed = lastVelocityMs >= minPassVelocityMs
                && lastRhaUm >= minPassRhaUm
                && lastSdMs <= maxSdMs;
        return currentMeasurement();
    }

    /**
     * Solves and records a standardized test shot via {@link InternalBallistics}.
     */
    public Measurement testBatchShot(AmmoSpec ammo, int barrelMm, int propellantTemp01K, int workmanship) {
        Objects.requireNonNull(ammo, "ammo");
        InternalBallistics.InternalSolution sol = InternalBallistics.solve(ammo, barrelMm, propellantTemp01K, workmanship);
        return recordShot(ammo, sol.muzzleVelocityMmS());
    }

    /**
     * Runs a deterministic multi-shot batch test from a list of barrel/temp/workmanship samples.
     */
    public Measurement testBatch(AmmoSpec ammo, int barrelMm, int propellantTemp01K, List<Integer> workmanshipSamples) {
        Objects.requireNonNull(workmanshipSamples, "workmanshipSamples");
        Measurement latest = currentMeasurement();
        for (int w : workmanshipSamples) {
            latest = testBatchShot(ammo, barrelMm, propellantTemp01K, w);
        }
        return latest;
    }

    public Measurement currentMeasurement() {
        return new Measurement(
                lastVelocityMs,
                lastVelocityMmS,
                lastEnergyJ,
                lastRhaUm,
                lastSdMs,
                lastPassed,
                sampleCount
        );
    }

    public void resetBatch() {
        Arrays.fill(sampleVelocitiesMmS, 0);
        sampleHead = 0;
        sampleCount = 0;
        lastVelocityMmS = 0;
        lastVelocityMs = 0;
        lastEnergyJ = 0L;
        lastRhaUm = 0;
        lastSdMs = 0;
        lastPassed = false;
    }

    private int computeSampleSdMs() {
        if (sampleCount <= 1) {
            return 0;
        }
        long sum = 0L;
        for (int i = 0; i < sampleCount; i++) {
            sum += sampleVelocitiesMmS[i];
        }
        long meanMmS = sum / sampleCount;
        long sumSqDiff = 0L;
        for (int i = 0; i < sampleCount; i++) {
            long diff = sampleVelocitiesMmS[i] - meanMmS;
            sumSqDiff = MigFixedMath.add(sumSqDiff, MigFixedMath.mul(diff, diff));
        }
        long varianceMmS2 = sumSqDiff / sampleCount;
        long sdMmS = MigFixedMath.isqrt(varianceMmS2);
        return (int) (sdMmS / 1_000L);
    }

    public int velocityMs() { return lastVelocityMs; }
    public int velocityMmS() { return lastVelocityMmS; }
    public long energyJ() { return lastEnergyJ; }
    public int rhaUm() { return lastRhaUm; }
    public int sdMs() { return lastSdMs; }
    public boolean passed() { return lastPassed; }
    public int sampleCount() { return sampleCount; }

    public void setPassCriteria(int minVelocityMs, int minRhaUm, int maxSdMs) {
        this.minPassVelocityMs = Math.max(0, minVelocityMs);
        this.minPassRhaUm = Math.max(0, minRhaUm);
        this.maxSdMs = Math.max(0, maxSdMs);
    }

    // ---- ControlPoint & DataLabeled ----

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String label) {
        this.label = (label == null || label.isBlank()) ? "ballistic_chronograph" : label;
    }

    @Override
    public double readControl(String field) {
        String key = field == null ? "" : field.trim().toUpperCase();
        return switch (key) {
            case "", "VELOCITY_MS" -> lastVelocityMs;
            case "VELOCITY_MM_S" -> lastVelocityMmS;
            case "ENERGY_J" -> lastEnergyJ;
            case "RHA_UM" -> lastRhaUm;
            case "SD_MS" -> lastSdMs;
            case "PASSED" -> lastPassed ? 1.0 : 0.0;
            case "RUN" -> runEnabled ? 1.0 : 0.0;
            case "MIN_VELOCITY_MS" -> minPassVelocityMs;
            case "MIN_RHA_UM" -> minPassRhaUm;
            case "MAX_SD_MS" -> maxSdMs;
            default -> Double.NaN;
        };
    }

    @Override
    public boolean writeControl(String field, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return false;
        }
        String key = field == null ? "" : field.trim().toUpperCase();
        return switch (key) {
            case "RUN" -> {
                runEnabled = value >= 0.5;
                yield true;
            }
            case "MIN_VELOCITY_MS" -> {
                minPassVelocityMs = Math.max(0, (int) Math.round(value));
                yield true;
            }
            case "MIN_RHA_UM" -> {
                minPassRhaUm = Math.max(0, (int) Math.round(value));
                yield true;
            }
            case "MAX_SD_MS" -> {
                maxSdMs = Math.max(0, (int) Math.round(value));
                yield true;
            }
            case "RESET" -> {
                if (value >= 0.5) {
                    resetBatch();
                }
                yield true;
            }
            default -> false;
        };
    }

    // ---- IRwsPlcEndpoint & DataPointProvider ----

    @Override
    public boolean reserve(UUID owner, long gameTick) {
        return reservation.reserve(owner, gameTick);
    }

    @Override
    public boolean release(UUID owner) {
        return reservation.release(owner);
    }

    @Override
    public boolean isReserved() {
        return reservation.isReserved();
    }

    @Override
    public @Nullable UUID owner() {
        return reservation.owner();
    }

    @Override
    public void writeDataPoints(DataPointSink sink) {
        reservation.writeDataPoints(sink);
        sink.put("velocity_ms", lastVelocityMs);
        sink.put("velocity_mm_s", lastVelocityMmS);
        sink.put("energy_j", lastEnergyJ);
        sink.put("rha_um", lastRhaUm);
        sink.put("sd_ms", lastSdMs);
        sink.put("passed", lastPassed);
        sink.put("sample_count", sampleCount);
        sink.put("run", runEnabled);
    }

    public void save(CompoundTag tag) {
        reservation.save(tag);
        tag.putString("label", label);
        tag.putBoolean("run_enabled", runEnabled);
        tag.putInt("min_velocity_ms", minPassVelocityMs);
        tag.putInt("min_rha_um", minPassRhaUm);
        tag.putInt("max_sd_ms", maxSdMs);
        tag.putInt("last_velocity_mm_s", lastVelocityMmS);
        tag.putInt("last_velocity_ms", lastVelocityMs);
        tag.putLong("last_energy_j", lastEnergyJ);
        tag.putInt("last_rha_um", lastRhaUm);
        tag.putInt("last_sd_ms", lastSdMs);
        tag.putBoolean("last_passed", lastPassed);
        tag.putInt("sample_head", sampleHead);
        tag.putInt("sample_count", sampleCount);
        tag.putIntArray("sample_velocities_mm_s", sampleVelocitiesMmS);
    }

    public void load(CompoundTag tag) {
        reservation.load(tag);
        if (tag.contains("label")) {
            setLabel(tag.getString("label"));
        }
        runEnabled = !tag.contains("run_enabled") || tag.getBoolean("run_enabled");
        if (tag.contains("min_velocity_ms")) minPassVelocityMs = Math.max(0, tag.getInt("min_velocity_ms"));
        if (tag.contains("min_rha_um")) minPassRhaUm = Math.max(0, tag.getInt("min_rha_um"));
        if (tag.contains("max_sd_ms")) maxSdMs = Math.max(0, tag.getInt("max_sd_ms"));
        lastVelocityMmS = Math.max(0, tag.getInt("last_velocity_mm_s"));
        lastVelocityMs = Math.max(0, tag.getInt("last_velocity_ms"));
        lastEnergyJ = Math.max(0L, tag.getLong("last_energy_j"));
        lastRhaUm = Math.max(0, tag.getInt("last_rha_um"));
        lastSdMs = Math.max(0, tag.getInt("last_sd_ms"));
        lastPassed = tag.getBoolean("last_passed");
        Arrays.fill(sampleVelocitiesMmS, 0);
        sampleCount = MigFixedMath.clamp(tag.getInt("sample_count"), 0, MAX_SAMPLES);
        sampleHead = Math.floorMod(tag.getInt("sample_head"), MAX_SAMPLES);
        if (sampleCount < MAX_SAMPLES && sampleHead > sampleCount) {
            sampleHead = sampleCount;
        }
        int[] loadedSamples = tag.getIntArray("sample_velocities_mm_s");
        int copyLen = Math.min(loadedSamples.length, MAX_SAMPLES);
        for (int i = 0; i < copyLen; i++) {
            sampleVelocitiesMmS[i] = Math.max(0, loadedSamples[i]);
        }
    }
}
