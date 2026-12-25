package io.github.muxue1230.mig.neoforge.server;

import io.github.muxue1230.mi.api.unit.FixedMath;
import io.github.muxue1230.mig.api.MigConstants;
import io.github.muxue1230.mig.api.component.ArmorPlateData;
import io.github.muxue1230.mig.api.network.S2CBallisticEventPacket;
import io.github.muxue1230.mig.api.spec.AmmoSpec;
import io.github.muxue1230.mig.api.spec.ArmorPlateSpec;
import io.github.muxue1230.mig.api.spec.BlockBallisticsSpec;
import io.github.muxue1230.mig.ballistics.ExternalBallistics;
import io.github.muxue1230.mig.ballistics.SegmentedHitbox;
import io.github.muxue1230.mig.ballistics.TerminalBallistics;
import io.github.muxue1230.mig.neoforge.blockentity.BallisticChronographBlockEntity;
import io.github.muxue1230.mig.neoforge.item.MigArmorPlateItem;
import io.github.muxue1230.mig.neoforge.registry.MigRegistriesNeo;
import io.github.muxue1230.mig.platform.MigPlatform;
import io.github.muxue1230.mig.weapon.catalog.MigCanonicalCatalog;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Server-side fixed-point external &amp; terminal ballistics simulation ticker.
 */
public final class MigProjectileTicker {
    public static final ResourceKey<DamageType> BULLET_DAMAGE_TYPE = ResourceKey.create(
            Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath(MigConstants.MOD_ID, "bullet")
    );
    private static final int MAX_FLIGHT_TICKS = 120; // 6 seconds
    private static final Map<ResourceKey<Level>, List<ActiveProjectile>> ACTIVE = new ConcurrentHashMap<>();

    private MigProjectileTicker() {}

    public static final class ActiveProjectile {
        final UUID shooterId;
        final AmmoSpec ammo;
        ExternalBallistics.ProjectileState state;
        int ticksAlive;
        int residualRhaUm;

        ActiveProjectile(UUID shooterId, AmmoSpec ammo, ExternalBallistics.ProjectileState state) {
            this.shooterId = shooterId;
            this.ammo = ammo;
            this.state = state;
            this.residualRhaUm = state.instantaneousRhaUm();
        }
    }

    public static void spawn(ServerLevel level, UUID shooterId, AmmoSpec ammo, List<ExternalBallistics.ProjectileState> states) {
        if (states.isEmpty()) return;
        List<ActiveProjectile> list = ACTIVE.computeIfAbsent(level.dimension(), k -> new ArrayList<>());
        for (ExternalBallistics.ProjectileState st : states) {
            list.add(new ActiveProjectile(shooterId, ammo, st));
        }
    }

    public static void clearAll() {
        ACTIVE.clear();
    }

    public static int countForLevel(ServerLevel level) {
        List<ActiveProjectile> list = ACTIVE.get(level.dimension());
        return list != null ? list.size() : 0;
    }

    public static void tick(MinecraftServer server) {
        for (Map.Entry<ResourceKey<Level>, List<ActiveProjectile>> entry : ACTIVE.entrySet()) {
            ServerLevel level = server.getLevel(entry.getKey());
            List<ActiveProjectile> list = entry.getValue();
            if (level == null || list.isEmpty()) {
                list.clear();
                continue;
            }
            Iterator<ActiveProjectile> it = list.iterator();
            while (it.hasNext()) {
                ActiveProjectile proj = it.next();
                if (!stepProjectile(level, proj)) {
                    it.remove();
                }
            }
        }
    }

    /** Upper bound on consecutive block penetrations inside one 50 ms server tick (prevents runaway loops). */
    private static final int MAX_BLOCK_PENETRATIONS_PER_TICK = 8;
    /** Exit offset (m) past the far face of a penetrated block so the next clip does not re-hit it. */
    private static final double PENETRATION_EXIT_EPSILON_M = 0.02;

    private static boolean stepProjectile(ServerLevel level, ActiveProjectile proj) {
        if (proj.ticksAlive >= MAX_FLIGHT_TICKS || proj.state.speedMmS() < 20_000) {
            return false;
        }
        proj.ticksAlive++;

        ExternalBallistics.BallisticStepResult step = ExternalBallistics.stepTick50ms(proj.state);
        ExternalBallistics.ProjectileState prev = step.previous();
        ExternalBallistics.ProjectileState cur = step.current();

        Vec3 start = toVec3(prev);
        Vec3 end = toVec3(cur);

        // The tick's flight is marched segment by segment: after each penetrated block the remaining
        // distance is continued from the block's exit face at the attenuated speed (never teleported).
        for (int pen = 0; pen <= MAX_BLOCK_PENETRATIONS_PER_TICK; pen++) {
            Vec3 delta = end.subtract(start);
            double segLen = delta.length();
            Vec3 dir = segLen > 1e-9 ? delta.scale(1.0 / segLen) : new Vec3(0, 0, 1);

            BlockHitResult blockHit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, CollisionContext.empty()));
            boolean miss = blockHit.getType() == HitResult.Type.MISS;
            Vec3 limit = miss ? end : blockHit.getLocation();
            double maxDistSq = start.distanceToSqr(limit);

            // Chronographs only count when the shot actually reaches them (not through solid walls).
            checkChronographs(level, proj, start, limit.add(dir.scale(0.002)), cur.speedMmS());

            EntityHit entityHit = findNearestEntityHit(level, proj, start, end, cur.speedMmS(), maxDistSq);
            if (entityHit != null) {
                sendTracer(level, proj, start, vec3ToUm(entityHit.hit()), cur.speedMmS());
                applyEntityTerminalImpact(level, proj, entityHit);
                return false;
            }

            if (miss) {
                sendTracer(level, proj, start, end, cur.speedMmS());
                proj.state = withPosition(cur, end, cur.vxMmS(), cur.vyMmS(), cur.vzMmS());
                proj.residualRhaUm = Math.min(proj.residualRhaUm, proj.state.instantaneousRhaUm());
                return proj.state.yUm() > level.getMinBuildHeight() * 1_000_000L;
            }

            Vec3 hitLoc = blockHit.getLocation();
            sendTracer(level, proj, start, hitLoc, cur.speedMmS());
            BlockPos hitPos = blockHit.getBlockPos();
            BlockState blockState = level.getBlockState(hitPos);
            BlockBallisticsSpec blockSpec = findBlockSpec(blockState);
            if (blockSpec == null) {
                blockSpec = fallbackBlockSpec(level, hitPos, blockState);
            }
            Vec3 normal = Vec3.atLowerCornerOf(blockHit.getDirection().getNormal());
            double dot = Math.min(1.0, Math.abs(dir.dot(normal)));
            int incidence001Mrad = (int) Math.round(Math.acos(dot) * MigConstants.RADIAN_001_MRAD);
            int pathLengthUm = computeBlockChordLengthUm(level, hitPos, blockState, hitLoc, dir);
            int rha = Math.min(proj.residualRhaUm, cur.instantaneousRhaUm());
            int rollBp = (int) (Math.abs((level.getGameTime() * 1103515245L + hitPos.asLong() + pen) % MigConstants.BP_ONE));

            TerminalBallistics.BlockImpactResult res = TerminalBallistics.evaluateBlockImpact(
                    blockSpec, pathLengthUm, incidence001Mrad, cur.speedMmS(), rha, rollBp
            );
            if (res.shattered() && blockState.getDestroySpeed(level, hitPos) >= 0f) {
                level.destroyBlock(hitPos, false);
            }
            if (isIncendiaryAmmo(proj.ammo) && blockState.isFlammable(level, hitPos, blockHit.getDirection())) {
                BlockPos firePos = hitPos.relative(blockHit.getDirection());
                BlockState fireState = Blocks.FIRE.defaultBlockState();
                if (level.getBlockState(firePos).isAir() && fireState.canSurvive(level, firePos)) {
                    level.setBlockAndUpdate(firePos, fireState);
                }
            }

            S2CBallisticEventPacket.EventType evType = switch (res.outcome()) {
                case RICOCHET -> S2CBallisticEventPacket.EventType.RICOCHET;
                case PENETRATED -> S2CBallisticEventPacket.EventType.PENETRATION;
                case STOPPED_BLUNT -> S2CBallisticEventPacket.EventType.IMPACT;
            };
            MigPlatform.network().sendToNear(level, hitLoc.x, hitLoc.y, hitLoc.z, 96.0, new S2CBallisticEventPacket(
                    evType, proj.ammo.id(),
                    Math.round(hitLoc.x * 1_000_000.0), Math.round(hitLoc.y * 1_000_000.0), Math.round(hitLoc.z * 1_000_000.0),
                    Math.round(hitLoc.x * 1_000_000.0), Math.round(hitLoc.y * 1_000_000.0), Math.round(hitLoc.z * 1_000_000.0),
                    res.residualVelocityMmS(), 0, proj.ammo.tracer()
            ));

            if (!res.penetrated() || res.residualVelocityMmS() <= 30_000) {
                return false;
            }

            // Attenuate velocity & residual RHA, then continue from the exit face with the remaining distance.
            int vNow = Math.max(1, cur.speedMmS());
            int nvx = (int) FixedMath.mulDiv(cur.vxMmS(), res.residualVelocityMmS(), vNow);
            int nvy = (int) FixedMath.mulDiv(cur.vyMmS(), res.residualVelocityMmS(), vNow);
            int nvz = (int) FixedMath.mulDiv(cur.vzMmS(), res.residualVelocityMmS(), vNow);
            double speedRatio = res.residualVelocityMmS() / (double) vNow;

            double chordM = pathLengthUm * 1e-6;
            double remainingM = end.distanceTo(hitLoc) - chordM - PENETRATION_EXIT_EPSILON_M;
            Vec3 exit = hitLoc.add(dir.scale(chordM + PENETRATION_EXIT_EPSILON_M));

            ExternalBallistics.ProjectileState attenuated = withPosition(cur, exit, nvx, nvy, nvz);
            proj.state = attenuated;
            proj.residualRhaUm = Math.min(res.residualRhaUm(),
                    ExternalBallistics.instantaneousRhaUm(proj.ammo.rhaRefUm(), res.residualVelocityMmS(), proj.ammo.refVelocityMmS()));
            if (remainingM <= 0.0) {
                return true;
            }
            start = exit;
            end = exit.add(dir.scale(remainingM * speedRatio));
            cur = attenuated;
        }
        proj.state = cur;
        return proj.state.yUm() > level.getMinBuildHeight() * 1_000_000L;
    }

    private static ExternalBallistics.ProjectileState withPosition(
            ExternalBallistics.ProjectileState s, Vec3 pos, int vx, int vy, int vz
    ) {
        return new ExternalBallistics.ProjectileState(
                Math.round(pos.x * 1_000_000.0), Math.round(pos.y * 1_000_000.0), Math.round(pos.z * 1_000_000.0),
                vx, vy, vz,
                s.bcMilli(), s.vRefMmS(), s.rhaRefUm(), s.elapsedMs()
        );
    }

    private static Vec3 vec3ToUm(SegmentedHitbox.HitResult hr) {
        return new Vec3(hr.hitXUm() * 1e-6, hr.hitYUm() * 1e-6, hr.hitZUm() * 1e-6);
    }

    private static void sendTracer(ServerLevel level, ActiveProjectile proj, Vec3 from, Vec3 to, int speedMmS) {
        if (!proj.ammo.tracer()) {
            return;
        }
        MigPlatform.network().sendToNear(level, from.x, from.y, from.z, 96.0, new S2CBallisticEventPacket(
                S2CBallisticEventPacket.EventType.TRACER, proj.ammo.id(),
                Math.round(from.x * 1_000_000.0), Math.round(from.y * 1_000_000.0), Math.round(from.z * 1_000_000.0),
                Math.round(to.x * 1_000_000.0), Math.round(to.y * 1_000_000.0), Math.round(to.z * 1_000_000.0),
                speedMmS, 0, true
        ));
    }

    private static int computeBlockChordLengthUm(
            ServerLevel level,
            BlockPos pos,
            BlockState state,
            Vec3 hitLoc,
            Vec3 dir
    ) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty()) {
            return 250_000;
        }
        Vec3 rayStart = hitLoc.subtract(dir.scale(0.01));
        double totalM = 0.0;
        for (AABB localBox : shape.toAabbs()) {
            AABB worldBox = localBox.move(pos);
            double span = rayBoxChordMeters(rayStart, dir, worldBox);
            if (span > 0.0) {
                totalM += span;
            }
        }
        if (totalM <= 0.0) {
            return 250_000;
        }
        return (int) Math.max(50_000L, Math.min(1_750_000L, Math.round(totalM * 1_000_000.0)));
    }

    private static double rayBoxChordMeters(Vec3 origin, Vec3 dir, AABB box) {
        double tMin = 0.0;
        double tMax = 2.0;

        double[] orig = {origin.x, origin.y, origin.z};
        double[] d = {dir.x, dir.y, dir.z};
        double[] mins = {box.minX, box.minY, box.minZ};
        double[] maxs = {box.maxX, box.maxY, box.maxZ};

        for (int i = 0; i < 3; i++) {
            if (Math.abs(d[i]) < 1e-9) {
                if (orig[i] < mins[i] || orig[i] > maxs[i]) {
                    return 0.0;
                }
            } else {
                double inv = 1.0 / d[i];
                double t1 = (mins[i] - orig[i]) * inv;
                double t2 = (maxs[i] - orig[i]) * inv;
                if (t1 > t2) {
                    double tmp = t1;
                    t1 = t2;
                    t2 = tmp;
                }
                tMin = Math.max(tMin, t1);
                tMax = Math.min(tMax, t2);
                if (tMin > tMax) {
                    return 0.0;
                }
            }
        }
        return Math.max(0.0, tMax - tMin);
    }

    private static void checkChronographs(ServerLevel level, ActiveProjectile proj, Vec3 start, Vec3 end, int speedMmS) {
        AABB segBox = new AABB(start, end).inflate(0.5);
        BlockPos min = BlockPos.containing(segBox.minX, segBox.minY, segBox.minZ);
        BlockPos max = BlockPos.containing(segBox.maxX, segBox.maxY, segBox.maxZ);
        for (BlockPos p : BlockPos.betweenClosed(min, max)) {
            if (level.getBlockState(p).is(MigRegistriesNeo.BALLISTIC_CHRONOGRAPH.get())
                    && level.getBlockEntity(p) instanceof BallisticChronographBlockEntity chrono) {
                if (new AABB(p).clip(start, end).isPresent()) {
                    chrono.recordProjectilePass(proj.ammo, speedMmS);
                }
            }
        }
    }

    private record EntityHit(LivingEntity target, SegmentedHitbox.HitResult hit, int speedMmS, int incidence001Mrad) {}

    private static boolean usesHumanoidHitbox(LivingEntity le) {
        boolean humanoid = le instanceof Player
                || le instanceof net.minecraft.world.entity.monster.Zombie
                || le instanceof net.minecraft.world.entity.monster.AbstractSkeleton
                || le instanceof net.minecraft.world.entity.npc.AbstractVillager
                || le instanceof net.minecraft.world.entity.monster.AbstractIllager
                || le instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin
                || le instanceof net.minecraft.world.entity.monster.Witch;
        if (!humanoid) {
            return false;
        }
        double h = le.getBoundingBox().getYsize();
        // Standing (1.80m) and crouching/sneaking (1.50m) players keep lean-aware biped hitboxes;
        // swimming/crawling/elytra (~0.60m) and baby humanoids (~0.98m) fall back to their true AABB.
        double minH = (le instanceof Player) ? 1.40 : 1.55;
        return h >= minH && h <= 2.05;
    }

    private static @Nullable EntityHit findNearestEntityHit(
            ServerLevel level,
            ActiveProjectile proj,
            Vec3 start,
            Vec3 end,
            int speedMmS,
            double maxDistSq
    ) {
        Vec3 dir = end.subtract(start);
        double dirLen = dir.length();
        Vec3 normDir = dirLen > 1e-9 ? dir.scale(1.0 / dirLen) : new Vec3(0, 0, 1);
        long sx = Math.round(start.x * 1_000_000.0);
        long sy = Math.round(start.y * 1_000_000.0);
        long sz = Math.round(start.z * 1_000_000.0);
        long ex = Math.round(end.x * 1_000_000.0);
        long ey = Math.round(end.y * 1_000_000.0);
        long ez = Math.round(end.z * 1_000_000.0);

        AABB search = new AABB(start, end).inflate(1.5);
        List<Entity> candidates = level.getEntities((Entity) null, search, e ->
                e instanceof LivingEntity le && le.isAlive() && (!le.getUUID().equals(proj.shooterId) || proj.ticksAlive > 1));
        EntityHit best = null;
        int bestTBp = Integer.MAX_VALUE;
        for (Entity e : candidates) {
            LivingEntity le = (LivingEntity) e;
            SegmentedHitbox.BipedHitbox hb;
            if (usesHumanoidHitbox(le)) {
                long fx = Math.round(le.getX() * 1_000_000.0);
                long fy = Math.round(le.getY() * 1_000_000.0);
                long fz = Math.round(le.getZ() * 1_000_000.0);
                int yaw001Mrad = (int) Math.round(Math.toRadians(le.getYRot()) * MigConstants.RADIAN_001_MRAD);
                MigServerWeaponHandler.PlayerLeanState leanState = le instanceof ServerPlayer sp
                        ? MigServerWeaponHandler.leanStateFor(sp)
                        : MigServerWeaponHandler.PlayerLeanState.DEFAULT;
                boolean crouched = le.isCrouching() || leanState.proneOrBrace();
                hb = SegmentedHitbox.BipedHitbox.forBipedYaw(fx, fy, fz, yaw001Mrad, leanState.leanBp(), crouched);
            } else {
                AABB bb = le.getBoundingBox();
                hb = SegmentedHitbox.BipedHitbox.forAabb(new SegmentedHitbox.BoxUm(
                        Math.round(bb.minX * 1_000_000.0), Math.round(bb.minY * 1_000_000.0), Math.round(bb.minZ * 1_000_000.0),
                        Math.round(bb.maxX * 1_000_000.0), Math.round(bb.maxY * 1_000_000.0), Math.round(bb.maxZ * 1_000_000.0)));
            }
            var res = hb.intersect(sx, sy, sz, ex, ey, ez);
            if (res.isPresent()) {
                SegmentedHitbox.HitResult hr = res.get();
                Vec3 hitVec = new Vec3(hr.hitXUm() * 1e-6, hr.hitYUm() * 1e-6, hr.hitZUm() * 1e-6);
                if (start.distanceToSqr(hitVec) <= maxDistSq && hr.tBp() < bestTBp) {
                    bestTBp = hr.tBp();
                    int incidence001Mrad = computeEntityIncidence001Mrad(hb, hr, normDir);
                    best = new EntityHit(le, hr, speedMmS, incidence001Mrad);
                }
            }
        }
        return best;
    }

    private static int computeEntityIncidence001Mrad(
            SegmentedHitbox.BipedHitbox hb,
            SegmentedHitbox.HitResult hr,
            Vec3 rayDir
    ) {
        SegmentedHitbox.BoxUm struckBox = switch (hr.zone()) {
            case HEAD -> hb.head();
            case TORSO -> hb.torso();
            case LIMB -> {
                SegmentedHitbox.BoxUm found = hb.torso();
                for (SegmentedHitbox.BoxUm limb : hb.limbs()) {
                    if (limb.contains(hr.hitXUm(), hr.hitYUm(), hr.hitZUm())) {
                        found = limb;
                        break;
                    }
                }
                yield found;
            }
        };
        double cx = 0.5 * (struckBox.minXUm() + struckBox.maxXUm());
        double cy = 0.5 * (struckBox.minYUm() + struckBox.maxYUm());
        double cz = 0.5 * (struckBox.minZUm() + struckBox.maxZUm());
        double hx = Math.max(1.0, 0.5 * (struckBox.maxXUm() - struckBox.minXUm()));
        double hy = Math.max(1.0, 0.5 * (struckBox.maxYUm() - struckBox.minYUm()));
        double hz = Math.max(1.0, 0.5 * (struckBox.maxZUm() - struckBox.minZUm()));

        double dx = Math.abs(hr.hitXUm() - cx) / hx;
        double dy = Math.abs(hr.hitYUm() - cy) / hy;
        double dz = Math.abs(hr.hitZUm() - cz) / hz;

        double normalDot;
        if (dx >= dy && dx >= dz) {
            normalDot = Math.abs(rayDir.x);
        } else if (dy >= dx && dy >= dz) {
            normalDot = Math.abs(rayDir.y);
        } else {
            normalDot = Math.abs(rayDir.z);
        }
        double clampedDot = Math.min(1.0, Math.max(0.0, normalDot));
        return (int) Math.round(Math.acos(clampedDot) * MigConstants.RADIAN_001_MRAD);
    }

    private static void applyEntityTerminalImpact(ServerLevel level, ActiveProjectile proj, EntityHit eh) {
        LivingEntity target = eh.target();
        int baseArmorUm = resolveTargetArmorRhaUm(target, eh.hit().zone());
        int rollBp = (int) (Math.abs((level.getGameTime() * 1664525L + target.getId()) % MigConstants.BP_ONE));

        int instantRhaUm = proj.state.instantaneousRhaUm();
        AmmoSpec impactAmmo = proj.residualRhaUm < instantRhaUm
                ? new AmmoSpec(
                proj.ammo.id(), proj.ammo.tier(), proj.ammo.caliberId(),
                proj.ammo.projMassMg(), proj.ammo.propMassMg(), proj.ammo.refBarrelMm(),
                Math.max(1, eh.speedMmS()), proj.ammo.chamberPressurePa(), proj.ammo.bcMilli(),
                Math.max(0, proj.residualRhaUm), proj.ammo.pellets(), proj.ammo.expansionBp(),
                proj.ammo.wearBp(), proj.ammo.foulingBp(), proj.ammo.fragThresholdMmS(),
                proj.ammo.tracer(), proj.ammo.blackPowder())
                : proj.ammo;

        TerminalBallistics.TerminalImpactResult res = TerminalBallistics.evaluateImpact(
                impactAmmo, eh.speedMmS(), baseArmorUm, eh.incidence001Mrad(), rollBp
        );

        float damage;
        if (res.penetrated()) {
            // Use post-armor residual velocity so defeated armor still absorbs kinetic energy.
            int dmgVelMmS = res.residualVelocityMmS();
            long joules = FixedMath.mulDiv(proj.ammo.projMassMg(), (long) dmgVelMmS * dmgVelMmS, 2_000_000_000_000L);
            float baseDmg = Math.max(2.0f, (float) Math.sqrt(Math.max(1L, joules)) * 0.35f);
            float zoneScale = eh.hit().multiplierBp() / (float) MigConstants.BP_ONE;
            float expScale = res.effectiveExpansionBp() / (float) MigConstants.BP_ONE;
            damage = baseDmg * zoneScale * expScale;
        } else {
            damage = Math.max(0.5f, res.bluntImpulseMNs() / 2_000.0f);
        }

        if (eh.hit().zone() == SegmentedHitbox.BodyZone.TORSO && baseArmorUm > 0) {
            damagePlateOnTarget(target, res.armorDamageBp());
        }

        Player shooter = level.getPlayerByUUID(proj.shooterId);
        // TerminalBallistics already resolved vanilla armor + NIJ plate RHA; use mig:bullet (bypasses_armor)
        // when present so armor points are not double-applied on top of ballistic attenuation.
        ResourceKey<DamageType> dmgKey = level.registryAccess()
                .registryOrThrow(Registries.DAMAGE_TYPE)
                .containsKey(BULLET_DAMAGE_TYPE)
                ? BULLET_DAMAGE_TYPE
                : net.minecraft.world.damagesource.DamageTypes.ARROW;
        var source = shooter != null
                ? level.damageSources().source(dmgKey, null, shooter)
                : level.damageSources().source(dmgKey);
        // Gunfire ignores the victim's hurt-immunity window (multi-pellet / full-auto), but we must not
        // wipe the window afterwards: vanilla keeps its normal post-hit invulnerability against other sources.
        int prevInvuln = target.invulnerableTime;
        target.invulnerableTime = 0;
        boolean hurt = target.hurt(source, damage);
        if (!hurt) {
            target.invulnerableTime = prevInvuln;
        } else if (isIncendiaryAmmo(proj.ammo) && !res.ricocheted()) {
            target.setRemainingFireTicks(Math.max(target.getRemainingFireTicks(), 80));
        }

        S2CBallisticEventPacket.EventType evType = switch (res.outcome()) {
            case RICOCHET -> S2CBallisticEventPacket.EventType.RICOCHET;
            case PENETRATED -> S2CBallisticEventPacket.EventType.PENETRATION;
            case STOPPED_BLUNT -> S2CBallisticEventPacket.EventType.IMPACT;
        };
        MigPlatform.network().sendToNear(level, target.getX(), target.getY() + 1.0, target.getZ(), 96.0,
                new S2CBallisticEventPacket(
                        evType, proj.ammo.id(),
                        eh.hit().hitXUm(), eh.hit().hitYUm(), eh.hit().hitZUm(),
                        eh.hit().hitXUm(), eh.hit().hitYUm(), eh.hit().hitZUm(),
                        res.residualVelocityMmS(), 0, proj.ammo.tracer()
                ));
    }

    private static int resolveTargetArmorRhaUm(LivingEntity target, SegmentedHitbox.BodyZone zone) {
        EquipmentSlot slot = switch (zone) {
            case HEAD -> EquipmentSlot.HEAD;
            case TORSO -> EquipmentSlot.CHEST;
            case LIMB -> EquipmentSlot.LEGS;
        };
        ItemStack armor = target.getItemBySlot(slot);
        if (armor.isEmpty()) {
            return 0;
        }
        int vanillaRha = 0;
        if (armor.getItem() instanceof ArmorItem armorItem) {
            var mat = armorItem.getMaterial();
            if (mat.equals(ArmorMaterials.NETHERITE)) vanillaRha = MigConstants.RHA_NETHERITE_UM;
            else if (mat.equals(ArmorMaterials.DIAMOND)) vanillaRha = MigConstants.RHA_DIAMOND_UM;
            else if (mat.equals(ArmorMaterials.IRON) || mat.equals(ArmorMaterials.CHAIN)) vanillaRha = MigConstants.RHA_CHAIN_IRON_UM;
            else if (mat.equals(ArmorMaterials.GOLD)) vanillaRha = MigConstants.RHA_GOLD_UM;
            else if (mat.equals(ArmorMaterials.LEATHER)) vanillaRha = MigConstants.RHA_LEATHER_UM;
        }
        int plateRha = 0;
        if (zone == SegmentedHitbox.BodyZone.TORSO) {
            ArmorPlateData plateData = armor.get(MigRegistriesNeo.ARMOR_PLATE.get());
            if (plateData != null && plateData.isIntact()) {
                ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plateData.plateId()).orElse(null);
                if (spec != null) {
                    plateRha = TerminalBallistics.nijPlateEffectiveRhaUm(spec, plateData.integrityBp());
                }
            } else if (armor.getItem() instanceof MigArmorPlateItem plateItem) {
                ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plateItem.plateId()).orElse(null);
                if (spec != null) {
                    plateRha = spec.rhaUm();
                }
            }
        }
        // A low-tier or damaged insert must never downgrade the host chestplate's base RHA.
        return Math.max(vanillaRha, plateRha);
    }

    private static void damagePlateOnTarget(LivingEntity target, int damageBp) {
        if (damageBp <= 0) return;
        ItemStack chest = target.getItemBySlot(EquipmentSlot.CHEST);
        ArmorPlateData plate = chest.get(MigRegistriesNeo.ARMOR_PLATE.get());
        if (plate != null) {
            int next = Math.max(0, plate.integrityBp() - damageBp);
            chest.set(MigRegistriesNeo.ARMOR_PLATE.get(), new ArmorPlateData(plate.plateId(), next));
        }
    }

    private static @Nullable BlockBallisticsSpec findBlockSpec(BlockState state) {
        if (state.isAir()) return null;
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        for (BlockBallisticsSpec spec : MigCanonicalCatalog.allBlockBallistics()) {
            if (spec.isTag()) {
                TagKey<net.minecraft.world.level.block.Block> tag = TagKey.create(Registries.BLOCK, spec.id());
                if (state.is(tag)) return spec;
            } else if (spec.id().equals(blockId)) {
                return spec;
            }
        }
        return null;
    }

    /**
     * Hardness-derived ballistic fallback for blocks not explicitly listed in {@code block_ballistics}
     * (e.g. leaves, wool, glass panes, cobblestone, terracotta), so soft blocks never act as
     * infinite-RHA shields and every solid hit emits impact effects.
     */
    private static BlockBallisticsSpec fallbackBlockSpec(ServerLevel level, BlockPos pos, BlockState state) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0f) {
            return new BlockBallisticsSpec(blockId, false, 1_000_000, 60, false, 1_000);
        }
        if (blockId.getPath().contains("glass")) {
            return new BlockBallisticsSpec(blockId, false, 400, 85, true, 2_500);
        }
        if (hardness <= 0.35f) {
            return new BlockBallisticsSpec(blockId, false, 300, 88, false, 200);
        }
        if (hardness <= 1.0f) {
            return new BlockBallisticsSpec(blockId, false, Math.max(300, Math.round(hardness * 2_000.0f)), 84, false, 500);
        }
        if (hardness <= 3.0f) {
            return new BlockBallisticsSpec(blockId, false, Math.round(hardness * 4_500.0f), 72, false, 3_000);
        }
        if (hardness <= 10.0f) {
            return new BlockBallisticsSpec(blockId, false, Math.round(hardness * 4_000.0f), 65, false, 3_500);
        }
        int rha = (int) Math.min(200_000L, Math.round(hardness * 1_200.0));
        return new BlockBallisticsSpec(blockId, false, rha, 60, false, 1_000);
    }

    private static boolean isIncendiaryAmmo(AmmoSpec ammo) {
        return ammo.id().getPath().contains("_api");
    }

    private static Vec3 toVec3(ExternalBallistics.ProjectileState s) {
        return new Vec3(s.xUm() * 1e-6, s.yUm() * 1e-6, s.zUm() * 1e-6);
    }
}
