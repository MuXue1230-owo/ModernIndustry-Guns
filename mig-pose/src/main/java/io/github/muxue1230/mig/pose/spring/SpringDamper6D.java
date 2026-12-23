package io.github.muxue1230.mig.pose.spring;

import io.github.muxue1230.mig.pose.hierarchy.Transform6D;

import java.util.Objects;

/**
 * Analytical critically-damped 6-DOF spring-damper ({@code x, y, z, pitch, yaw, roll})
 * for recoil kick, walk bob, bolt snap, and equip sway.
 * <p>
 * Exact closed-form integration guarantees unconditional stability, zero oscillation overshoot
 * from rest displacement, and deterministic convergence to target for any {@code dtSec >= 0}.
 */
public final class SpringDamper6D {
    public static final float DEFAULT_OMEGA_POS = 18.0f;
    public static final float DEFAULT_OMEGA_ROT = 22.0f;

    private float omegaPos;
    private float omegaRot;

    private final float[] pos = new float[6];
    private final float[] vel = new float[6];
    private final float[] target = new float[6];

    public SpringDamper6D() {
        this(DEFAULT_OMEGA_POS, DEFAULT_OMEGA_ROT);
    }

    public SpringDamper6D(float omegaPosRadPerSec, float omegaRotRadPerSec) {
        if (omegaPosRadPerSec <= 0f || omegaRotRadPerSec <= 0f) {
            throw new IllegalArgumentException("Angular frequencies must be > 0");
        }
        this.omegaPos = omegaPosRadPerSec;
        this.omegaRot = omegaRotRadPerSec;
    }

    public float omegaPos() { return omegaPos; }
    public float omegaRot() { return omegaRot; }

    /**
     * Dynamically adjusts spring angular frequencies (recovery stiffness) when switching firearms.
     */
    public void setFrequencies(float omegaPosRadPerSec, float omegaRotRadPerSec) {
        float safePos = Math.max(1.0f, omegaPosRadPerSec);
        float safeRot = Math.max(1.0f, omegaRotRadPerSec);
        if (Math.abs(safePos - this.omegaPos) > 1e-3f) {
            this.omegaPos = safePos;
        }
        if (Math.abs(safeRot - this.omegaRot) > 1e-3f) {
            this.omegaRot = safeRot;
        }
    }

    public void setTarget(Transform6D targetTransform) {
        Objects.requireNonNull(targetTransform, "targetTransform");
        target[0] = targetTransform.x();
        target[1] = targetTransform.y();
        target[2] = targetTransform.z();
        target[3] = targetTransform.pitchDeg();
        target[4] = targetTransform.yawDeg();
        target[5] = targetTransform.rollDeg();
    }

    public void setPosition(Transform6D position) {
        Objects.requireNonNull(position, "position");
        pos[0] = position.x();
        pos[1] = position.y();
        pos[2] = position.z();
        pos[3] = position.pitchDeg();
        pos[4] = position.yawDeg();
        pos[5] = position.rollDeg();
    }

    public void addImpulse(float vx, float vy, float vz, float vPitchDeg, float vYawDeg, float vRollDeg) {
        vel[0] += vx;
        vel[1] += vy;
        vel[2] += vz;
        vel[3] += vPitchDeg;
        vel[4] += vYawDeg;
        vel[5] += vRollDeg;
    }

    public void addImpulse(Transform6D velocityImpulse) {
        Objects.requireNonNull(velocityImpulse, "velocityImpulse");
        addImpulse(
                velocityImpulse.x(),
                velocityImpulse.y(),
                velocityImpulse.z(),
                velocityImpulse.pitchDeg(),
                velocityImpulse.yawDeg(),
                velocityImpulse.rollDeg()
        );
    }

    /**
     * Injects a firing recoil impulse (rearward Z kick, muzzle climb pitch, yaw/roll torque).
     */
    public void addRecoilKick(float kickZ, float pitchKickDeg, float yawKickDeg, float rollKickDeg) {
        addImpulse(0f, kickZ * 0.15f, kickZ, pitchKickDeg, yawKickDeg, rollKickDeg);
    }

    /**
     * Injects a cyclical walk-bob velocity impulse.
     */
    public void addWalkBob(float phaseRad, float speedNorm, float intensity) {
        float clampedSpeed = Math.max(0f, Math.min(2f, speedNorm));
        float amp = clampedSpeed * intensity;
        float vx = (float) Math.cos(phaseRad) * amp * 0.04f;
        float vy = (float) Math.abs(Math.sin(phaseRad)) * -amp * 0.05f;
        float vRoll = (float) Math.cos(phaseRad) * amp * 2.5f;
        addImpulse(vx, vy, 0f, 0f, 0f, vRoll);
    }

    /**
     * Injects a crisp bolt-snap impulse (chambering / bolt release).
     */
    public void addBoltSnap(float boltKickZ, float rollKickDeg) {
        addImpulse(0f, -Math.abs(boltKickZ) * 0.1f, boltKickZ, -1.5f, 0f, rollKickDeg);
    }

    /**
     * Injects an equip/aiming sway impulse.
     */
    public void addEquipSway(float swayYawDeg, float swayPitchDeg, float dropY) {
        addImpulse(0f, dropY, 0f, swayPitchDeg, swayYawDeg, swayYawDeg * 0.4f);
    }

    /**
     * Advances all 6 critically-damped channels analytically by {@code dtSec} seconds.
     */
    public void step(float dtSec) {
        if (dtSec <= 0f || Float.isNaN(dtSec)) {
            return;
        }
        float dt = Math.min(dtSec, 1.0f);
        stepChannel(0, omegaPos, dt);
        stepChannel(1, omegaPos, dt);
        stepChannel(2, omegaPos, dt);
        stepChannel(3, omegaRot, dt);
        stepChannel(4, omegaRot, dt);
        stepChannel(5, omegaRot, dt);
    }

    private void stepChannel(int i, float omega, float dt) {
        float d = pos[i] - target[i];
        float v = vel[i];
        float e = (float) Math.exp(-omega * dt);
        float c = v + omega * d;
        float nextPos = target[i] + e * (d + c * dt);
        float nextVel = e * (v - c * omega * dt);
        if (Math.abs(nextPos - target[i]) < 1e-7f && Math.abs(nextVel) < 1e-7f) {
            pos[i] = target[i];
            vel[i] = 0f;
        } else {
            pos[i] = nextPos;
            vel[i] = nextVel;
        }
    }

    public void reset() {
        for (int i = 0; i < 6; i++) {
            pos[i] = 0f;
            vel[i] = 0f;
            target[i] = 0f;
        }
    }

    public Transform6D pose() {
        return new Transform6D(pos[0], pos[1], pos[2], pos[3], pos[4], pos[5]);
    }

    public Transform6D velocity() {
        return new Transform6D(vel[0], vel[1], vel[2], vel[3], vel[4], vel[5]);
    }

    public Transform6D target() {
        return new Transform6D(target[0], target[1], target[2], target[3], target[4], target[5]);
    }

    public boolean isSettled(float posEps, float rotEps) {
        return Math.abs(pos[0] - target[0]) <= posEps
                && Math.abs(pos[1] - target[1]) <= posEps
                && Math.abs(pos[2] - target[2]) <= posEps
                && Math.abs(pos[3] - target[3]) <= rotEps
                && Math.abs(pos[4] - target[4]) <= rotEps
                && Math.abs(pos[5] - target[5]) <= rotEps
                && Math.abs(vel[0]) <= posEps
                && Math.abs(vel[1]) <= posEps
                && Math.abs(vel[2]) <= posEps
                && Math.abs(vel[3]) <= rotEps
                && Math.abs(vel[4]) <= rotEps
                && Math.abs(vel[5]) <= rotEps;
    }
}
