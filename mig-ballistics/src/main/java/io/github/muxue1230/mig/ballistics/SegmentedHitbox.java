package io.github.muxue1230.mig.ballistics;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.core.math.MigFixedMath;
import io.github.muxue1230.mig.core.math.MigTrigLut;

import java.math.BigInteger;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * Pure integer micrometer segmented biped hitboxes ({@code HEAD / TORSO / LIMB})
 * and anti-clipping lean geometry clamp helpers.
 */
public final class SegmentedHitbox {
    private SegmentedHitbox() {}

    /**
     * Hitbox body zones with canonical damage multipliers in basis points.
     */
    public enum BodyZone {
        HEAD(22_000, 0),
        TORSO(10_000, 1),
        LIMB(6_500, 2);

        private final int damageMultiplierBp;
        private final int tieBreakPriority;

        BodyZone(int damageMultiplierBp, int tieBreakPriority) {
            this.damageMultiplierBp = damageMultiplierBp;
            this.tieBreakPriority = tieBreakPriority;
        }

        /** Damage multiplier in basis points ({@code 10_000 = 1.0x}). */
        public int damageMultiplierBp() {
            return damageMultiplierBp;
        }

        public int tieBreakPriority() {
            return tieBreakPriority;
        }
    }

    /**
     * Axis-aligned bounding box in integer micrometers ({@code μm}).
     */
    public record BoxUm(
            long minXUm, long minYUm, long minZUm,
            long maxXUm, long maxYUm, long maxZUm
    ) {
        public BoxUm {
            if (minXUm > maxXUm || minYUm > maxYUm || minZUm > maxZUm) {
                throw new IllegalArgumentException("Invalid BoxUm bounds: min > max");
            }
        }

        public static BoxUm centered(long cxUm, long minYUm, long czUm, long halfXUm, long maxYUm, long halfZUm) {
            return new BoxUm(
                    cxUm - halfXUm, minYUm, czUm - halfZUm,
                    cxUm + halfXUm, maxYUm, czUm + halfZUm
            );
        }

        public boolean contains(long xUm, long yUm, long zUm) {
            return xUm >= minXUm && xUm <= maxXUm
                    && yUm >= minYUm && yUm <= maxYUm
                    && zUm >= minZUm && zUm <= maxZUm;
        }

        public BoxUm translated(long dxUm, long dyUm, long dzUm) {
            return new BoxUm(
                    minXUm + dxUm, minYUm + dyUm, minZUm + dzUm,
                    maxXUm + dxUm, maxYUm + dyUm, maxZUm + dzUm
            );
        }
    }

    /**
     * Ray-segment intersection result against a {@link BipedHitbox}.
     */
    public record HitResult(
            BodyZone zone,
            int multiplierBp,
            long hitXUm,
            long hitYUm,
            long hitZUm,
            int tBp
    ) {}

    /**
     * Segmented biped hitbox composed of disjoint {@code HEAD}, {@code TORSO}, and {@code LIMB} boxes.
     */
    public record BipedHitbox(
            BoxUm head,
            BoxUm torso,
            List<BoxUm> limbs
    ) {
        public BipedHitbox {
            Objects.requireNonNull(head, "head");
            Objects.requireNonNull(torso, "torso");
            limbs = List.copyOf(limbs);
        }

        /**
         * Builds a segmented biped hitbox at {@code (feetXUm, feetYUm, feetZUm)} with yaw in {@code 0.01 mrad}
         * and lean factor {@code leanBp ∈ [-10_000, +10_000]}.
         */
        public static BipedHitbox forBipedYaw(
                long feetXUm,
                long feetYUm,
                long feetZUm,
                int yaw001Mrad,
                int leanBp,
                boolean crouched
        ) {
            // Minecraft convention: yaw=0 looks +Z (South), right vector is (-cos(yaw), 0, -sin(yaw))
            int rightXMicro = -MigTrigLut.cosMicro(yaw001Mrad);
            int rightZMicro = -MigTrigLut.sinMicro(yaw001Mrad);
            return forBiped(feetXUm, feetYUm, feetZUm, rightXMicro, rightZMicro, leanBp, crouched);
        }

        /**
         * Builds a segmented biped hitbox using an explicit horizontal right unit vector in micro-units ({@code 1_000_000 = 1.0}).
         */
        public static BipedHitbox forBiped(
                long feetXUm,
                long feetYUm,
                long feetZUm,
                int rightXMicro,
                int rightZMicro,
                int leanBp,
                boolean crouched
        ) {
            int offsetUm = leanOffsetUm(leanBp);
            long headShiftX = FixedMath.mulDiv(offsetUm, rightXMicro, MigTrigLut.MICRO_SCALE);
            long headShiftZ = FixedMath.mulDiv(offsetUm, rightZMicro, MigTrigLut.MICRO_SCALE);
            long torsoShiftX = headShiftX / 2L;
            long torsoShiftZ = headShiftZ / 2L;

            long legTop = crouched ? 560_000L : 720_000L;
            long torsoTop = crouched ? 1_140_000L : 1_400_000L;
            long headTop = crouched ? 1_500_000L : 1_800_000L;

            BoxUm headBox = BoxUm.centered(
                    feetXUm + headShiftX, feetYUm + torsoTop, feetZUm + headShiftZ,
                    200_000L, feetYUm + headTop, 200_000L
            );
            BoxUm torsoBox = BoxUm.centered(
                    feetXUm + torsoShiftX, feetYUm + legTop, feetZUm + torsoShiftZ,
                    220_000L, feetYUm + torsoTop, 220_000L
            );
            BoxUm legsBox = BoxUm.centered(
                    feetXUm, feetYUm, feetZUm,
                    260_000L, feetYUm + legTop, 260_000L
            );

            // Disjoint lateral arm boxes offset perpendicular to torso
            long armLatOffset = 290_000L;
            long armShiftX = FixedMath.mulDiv(armLatOffset, rightXMicro, MigTrigLut.MICRO_SCALE);
            long armShiftZ = FixedMath.mulDiv(armLatOffset, rightZMicro, MigTrigLut.MICRO_SCALE);
            long armMinY = feetYUm + legTop + 40_000L;
            long armMaxY = feetYUm + torsoTop - 20_000L;

            BoxUm rightArm = BoxUm.centered(
                    feetXUm + torsoShiftX + armShiftX, armMinY, feetZUm + torsoShiftZ + armShiftZ,
                    70_000L, armMaxY, 70_000L
            );
            BoxUm leftArm = BoxUm.centered(
                    feetXUm + torsoShiftX - armShiftX, armMinY, feetZUm + torsoShiftZ - armShiftZ,
                    70_000L, armMaxY, 70_000L
            );

            return new BipedHitbox(headBox, torsoBox, List.of(legsBox, rightArm, leftArm));
        }

        /**
         * Splits an arbitrary entity AABB (in {@code μm}) into head (top 18%), torso (30%..82%) and
         * limb (bottom 30%) zones, so non-humanoid mobs of any size are hit exactly where they are.
         */
        public static BipedHitbox forAabb(BoxUm aabb) {
            long h = Math.max(1L, aabb.maxYUm() - aabb.minYUm());
            long yLimbTop = aabb.minYUm() + h * 30L / 100L;
            long yTorsoTop = aabb.minYUm() + h * 82L / 100L;
            BoxUm limbs = new BoxUm(aabb.minXUm(), aabb.minYUm(), aabb.minZUm(), aabb.maxXUm(), yLimbTop, aabb.maxZUm());
            BoxUm torso = new BoxUm(aabb.minXUm(), yLimbTop, aabb.minZUm(), aabb.maxXUm(), yTorsoTop, aabb.maxZUm());
            BoxUm head = new BoxUm(aabb.minXUm(), yTorsoTop, aabb.minZUm(), aabb.maxXUm(), aabb.maxYUm(), aabb.maxZUm());
            return new BipedHitbox(head, torso, List.of(limbs));
        }

        /**
         * Intersects a line segment {@code start -> end} (in {@code μm}) against this segmented hitbox,
         * returning the earliest zone hit.
         */
        public Optional<HitResult> intersect(long sxUm, long syUm, long szUm, long exUm, long eyUm, long ezUm) {
            RawHit best = null;
            best = pickEarlier(best, intersectBoxRaw(sxUm, syUm, szUm, exUm, eyUm, ezUm, head, BodyZone.HEAD));
            best = pickEarlier(best, intersectBoxRaw(sxUm, syUm, szUm, exUm, eyUm, ezUm, torso, BodyZone.TORSO));
            for (BoxUm limb : limbs) {
                best = pickEarlier(best, intersectBoxRaw(sxUm, syUm, szUm, exUm, eyUm, ezUm, limb, BodyZone.LIMB));
            }
            if (best == null) {
                return Optional.empty();
            }
            return Optional.of(new HitResult(
                    best.zone,
                    best.zone.damageMultiplierBp(),
                    best.hitXUm,
                    best.hitYUm,
                    best.hitZUm,
                    best.tBp
            ));
        }
    }

    /**
     * Intersects a line segment {@code start -> end} against a single {@link BoxUm}.
     */
    public static Optional<HitResult> intersectBox(
            long sxUm, long syUm, long szUm,
            long exUm, long eyUm, long ezUm,
            BoxUm box,
            BodyZone zone
    ) {
        Objects.requireNonNull(box, "box");
        Objects.requireNonNull(zone, "zone");
        RawHit hit = intersectBoxRaw(sxUm, syUm, szUm, exUm, eyUm, ezUm, box, zone);
        if (hit == null) {
            return Optional.empty();
        }
        return Optional.of(new HitResult(zone, zone.damageMultiplierBp(), hit.hitXUm, hit.hitYUm, hit.hitZUm, hit.tBp));
    }

    /**
     * Computes lateral lean offset in {@code μm} for a lean factor {@code leanBp ∈ [-10_000, +10_000]}.
     */
    public static int leanOffsetUm(int leanBp) {
        int clamped = MigFixedMath.clamp(leanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        return (int) FixedMath.mulDiv(MigConstants.LEAN_OFFSET_UM, clamped, MigConstants.BP_ONE);
    }

    /**
     * Clamps {@code targetLeanBp ∈ [-10_000, +10_000]} against the distance from player center to an obstructing wall
     * along the lean direction, enforcing {@code LEAN_RADIUS_UM (220_000) + LEAN_CLEARANCE_UM (180_000)}.
     */
    public static int clampLeanBpFromCenterWallDistance(int targetLeanBp, long wallDistanceFromCenterUm) {
        int clampedTarget = MigFixedMath.clamp(targetLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        if (clampedTarget == 0) {
            return 0;
        }
        long reservedUm = (long) MigConstants.LEAN_RADIUS_UM + MigConstants.LEAN_CLEARANCE_UM;
        long maxOffsetUm = Math.max(0L, wallDistanceFromCenterUm - reservedUm);
        int maxAbsBp = MigFixedMath.clamp(
                (int) FixedMath.mulDiv(maxOffsetUm, MigConstants.BP_ONE, MigConstants.LEAN_OFFSET_UM),
                0,
                MigConstants.BP_ONE
        );
        return clampedTarget > 0 ? Math.min(clampedTarget, maxAbsBp) : Math.max(clampedTarget, -maxAbsBp);
    }

    /**
     * Clamps {@code targetLeanBp ∈ [-10_000, +10_000]} against free sphere-cast travel distance
     * (with sphere radius {@code LEAN_RADIUS_UM = 220_000}), reserving {@code LEAN_CLEARANCE_UM = 180_000}.
     */
    public static int clampLeanBpFromSphereCast(int targetLeanBp, long sphereTravelUm) {
        int clampedTarget = MigFixedMath.clamp(targetLeanBp, -MigConstants.BP_ONE, MigConstants.BP_ONE);
        if (clampedTarget == 0) {
            return 0;
        }
        long maxOffsetUm = Math.max(0L, sphereTravelUm - MigConstants.LEAN_CLEARANCE_UM);
        int maxAbsBp = MigFixedMath.clamp(
                (int) FixedMath.mulDiv(maxOffsetUm, MigConstants.BP_ONE, MigConstants.LEAN_OFFSET_UM),
                0,
                MigConstants.BP_ONE
        );
        return clampedTarget > 0 ? Math.min(clampedTarget, maxAbsBp) : Math.max(clampedTarget, -maxAbsBp);
    }

    private record RawHit(BodyZone zone, long hitXUm, long hitYUm, long hitZUm, int tBp, long tNum, long tDen) {}

    private static RawHit pickEarlier(RawHit a, RawHit b) {
        if (a == null) return b;
        if (b == null) return a;
        int cmp = compareRational(b.tNum, b.tDen, a.tNum, a.tDen);
        if (cmp < 0) return b;
        if (cmp == 0 && b.zone.tieBreakPriority() < a.zone.tieBreakPriority()) return b;
        return a;
    }

    private static RawHit intersectBoxRaw(
            long sx, long sy, long sz,
            long ex, long ey, long ez,
            BoxUm box,
            BodyZone zone
    ) {
        long tEnterNum = 0L;
        long tEnterDen = 1L;
        long tExitNum = 1L;
        long tExitDen = 1L;

        long[] starts = {sx, sy, sz};
        long[] ends = {ex, ey, ez};
        long[] mins = {box.minXUm(), box.minYUm(), box.minZUm()};
        long[] maxs = {box.maxXUm(), box.maxYUm(), box.maxZUm()};

        for (int axis = 0; axis < 3; axis++) {
            long s = starts[axis];
            long d = ends[axis] - s;
            long min = mins[axis];
            long max = maxs[axis];
            if (d == 0L) {
                if (s < min || s > max) {
                    return null;
                }
            } else {
                long eNum;
                long xNum;
                long den;
                if (d > 0L) {
                    eNum = min - s;
                    xNum = max - s;
                    den = d;
                } else {
                    eNum = s - max;
                    xNum = s - min;
                    den = -d;
                }
                if (compareRational(eNum, den, tEnterNum, tEnterDen) > 0) {
                    tEnterNum = eNum;
                    tEnterDen = den;
                }
                if (compareRational(xNum, den, tExitNum, tExitDen) < 0) {
                    tExitNum = xNum;
                    tExitDen = den;
                }
                if (compareRational(tEnterNum, tEnterDen, tExitNum, tExitDen) > 0) {
                    return null;
                }
            }
        }

        long dx = ex - sx;
        long dy = ey - sy;
        long dz = ez - sz;
        long hx = sx + FixedMath.mulDiv(dx, tEnterNum, tEnterDen);
        long hy = sy + FixedMath.mulDiv(dy, tEnterNum, tEnterDen);
        long hz = sz + FixedMath.mulDiv(dz, tEnterNum, tEnterDen);
        int tBp = MigFixedMath.clamp((int) FixedMath.mulDiv(MigConstants.BP_ONE, tEnterNum, tEnterDen), 0, MigConstants.BP_ONE);
        return new RawHit(zone, hx, hy, hz, tBp, tEnterNum, tEnterDen);
    }

    /**
     * Exact rational comparison {@code (n1 / d1) <=> (n2 / d2)} for {@code d1 > 0, d2 > 0}.
     */
    private static int compareRational(long n1, long d1, long n2, long d2) {
        // Fast path when values fit in 31 bits without overflow
        if (Math.abs(n1) <= 1_000_000_000L && d1 <= 1_000_000_000L
                && Math.abs(n2) <= 1_000_000_000L && d2 <= 1_000_000_000L) {
            return Long.compare(n1 * d2, n2 * d1);
        }
        return BigInteger.valueOf(n1).multiply(BigInteger.valueOf(d2))
                .compareTo(BigInteger.valueOf(n2).multiply(BigInteger.valueOf(d1)));
    }
}
