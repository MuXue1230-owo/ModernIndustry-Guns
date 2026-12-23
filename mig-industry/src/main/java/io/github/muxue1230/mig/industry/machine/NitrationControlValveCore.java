package io.github.muxue1230.mig.industry.machine;

import io.github.muxue1230.mi.api.control.ControlPoint;
import io.github.muxue1230.mi.api.machine.DataPointProvider;
import io.github.muxue1230.mi.api.machine.DataPointSink;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.plc.IRwsPlcEndpoint;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.industry.plc.PlcReservationState;
import net.minecraft.nbt.CompoundTag;
import org.jetbrains.annotations.Nullable;

import java.util.UUID;

/**
 * Standalone {@link ControlPoint}, {@link DataPointProvider}, and {@link IRwsPlcEndpoint} core logic
 * for {@code mig:nitration_control_valve} ({@code cooling_valve_bp} in {@code 0..10_000}).
 */
public final class NitrationControlValveCore implements ControlPoint, DataPointProvider, IRwsPlcEndpoint {
    private final PlcReservationState reservation = new PlcReservationState();

    private String label = "nitration_control_valve";
    private int coolingValveBp = 5_000;
    private boolean runEnabled = true;

    public int coolingValveBp() {
        return coolingValveBp;
    }

    public void setCoolingValveBp(int coolingValveBp) {
        this.coolingValveBp = MigFixedMath.clamp(coolingValveBp, 0, MigConstants.BP_ONE);
    }

    public int effectiveFlowBp() {
        return runEnabled ? coolingValveBp : 0;
    }

    public boolean isRunEnabled() {
        return runEnabled;
    }

    public void setRunEnabled(boolean runEnabled) {
        this.runEnabled = runEnabled;
    }

    // ---- ControlPoint & DataLabeled ----

    @Override
    public String label() {
        return label;
    }

    @Override
    public void setLabel(String label) {
        this.label = (label == null || label.isBlank()) ? "nitration_control_valve" : label;
    }

    @Override
    public double readControl(String field) {
        String key = field == null ? "" : field.trim().toUpperCase();
        return switch (key) {
            case "" -> effectiveFlowBp();
            case "COOLING_VALVE_BP", "VALVE", "COOLING" -> coolingValveBp;
            case "RUN" -> runEnabled ? 1.0 : 0.0;
            case "RESERVED" -> isReserved() ? 1.0 : 0.0;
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
            case "", "COOLING_VALVE_BP", "VALVE", "COOLING" -> {
                setCoolingValveBp((int) Math.round(value));
                yield true;
            }
            case "RUN" -> {
                runEnabled = value >= 0.5;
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
        sink.put("cooling_valve_bp", coolingValveBp);
        sink.put("effective_flow_bp", effectiveFlowBp());
        sink.put("run", runEnabled);
    }

    public void save(CompoundTag tag) {
        reservation.save(tag);
        tag.putString("label", label);
        tag.putInt("cooling_valve_bp", coolingValveBp);
        tag.putBoolean("run_enabled", runEnabled);
    }

    public void load(CompoundTag tag) {
        reservation.load(tag);
        if (tag.contains("label")) {
            setLabel(tag.getString("label"));
        }
        if (tag.contains("cooling_valve_bp")) {
            setCoolingValveBp(tag.getInt("cooling_valve_bp"));
        }
        runEnabled = !tag.contains("run_enabled") || tag.getBoolean("run_enabled");
    }
}
