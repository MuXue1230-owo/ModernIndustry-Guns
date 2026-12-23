package io.github.muxue1230.mig.pose.hierarchy;

import com.mojang.blaze3d.vertex.PoseStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.util.Objects;

/**
 * Immutable 6-DOF local transform ({@code x, y, z} in meters; {@code pitchDeg, yawDeg, rollDeg} in degrees)
 * using Y-X-Z intrinsic Euler convention compatible with Mojang {@link PoseStack} and JOML {@link Matrix4f}.
 */
public record Transform6D(
        float x,
        float y,
        float z,
        float pitchDeg,
        float yawDeg,
        float rollDeg
) {
    public static final Transform6D IDENTITY = new Transform6D(0f, 0f, 0f, 0f, 0f, 0f);

    public static Transform6D ofPosition(float x, float y, float z) {
        return new Transform6D(x, y, z, 0f, 0f, 0f);
    }

    public static Transform6D ofRotation(float pitchDeg, float yawDeg, float rollDeg) {
        return new Transform6D(0f, 0f, 0f, pitchDeg, yawDeg, rollDeg);
    }

    public Transform6D add(Transform6D other) {
        Objects.requireNonNull(other, "other");
        return new Transform6D(
                x + other.x,
                y + other.y,
                z + other.z,
                pitchDeg + other.pitchDeg,
                yawDeg + other.yawDeg,
                rollDeg + other.rollDeg
        );
    }

    public Transform6D subtract(Transform6D other) {
        Objects.requireNonNull(other, "other");
        return new Transform6D(
                x - other.x,
                y - other.y,
                z - other.z,
                pitchDeg - other.pitchDeg,
                yawDeg - other.yawDeg,
                rollDeg - other.rollDeg
        );
    }

    public Transform6D scale(float factor) {
        return new Transform6D(
                x * factor,
                y * factor,
                z * factor,
                pitchDeg * factor,
                yawDeg * factor,
                rollDeg * factor
        );
    }

    public Transform6D lerp(Transform6D target, float alpha) {
        Objects.requireNonNull(target, "target");
        return new Transform6D(
                x + (target.x - x) * alpha,
                y + (target.y - y) * alpha,
                z + (target.z - z) * alpha,
                pitchDeg + (target.pitchDeg - pitchDeg) * alpha,
                yawDeg + (target.yawDeg - yawDeg) * alpha,
                rollDeg + (target.rollDeg - rollDeg) * alpha
        );
    }

    public Quaternionf toQuaternion() {
        return new Quaternionf().rotationYXZ(
                (float) Math.toRadians(yawDeg),
                (float) Math.toRadians(pitchDeg),
                (float) Math.toRadians(rollDeg)
        );
    }

    public Matrix4f toMatrix4f() {
        return applyTo(new Matrix4f());
    }

    public Matrix4f applyTo(Matrix4f target) {
        Objects.requireNonNull(target, "target");
        return target
                .translate(x, y, z)
                .rotateYXZ(
                        (float) Math.toRadians(yawDeg),
                        (float) Math.toRadians(pitchDeg),
                        (float) Math.toRadians(rollDeg)
                );
    }

    public Matrix4f applyAroundPivot(Matrix4f target, float pivotX, float pivotY, float pivotZ) {
        Objects.requireNonNull(target, "target");
        return target
                .translate(pivotX + x, pivotY + y, pivotZ + z)
                .rotateYXZ(
                        (float) Math.toRadians(yawDeg),
                        (float) Math.toRadians(pitchDeg),
                        (float) Math.toRadians(rollDeg)
                )
                .translate(-pivotX, -pivotY, -pivotZ);
    }

    public void applyTo(PoseStack poseStack) {
        Objects.requireNonNull(poseStack, "poseStack");
        poseStack.translate(x, y, z);
        poseStack.mulPose(toQuaternion());
    }

    public void applyAroundPivot(PoseStack poseStack, float pivotX, float pivotY, float pivotZ) {
        Objects.requireNonNull(poseStack, "poseStack");
        poseStack.translate(pivotX + x, pivotY + y, pivotZ + z);
        poseStack.mulPose(toQuaternion());
        poseStack.translate(-pivotX, -pivotY, -pivotZ);
    }
}
