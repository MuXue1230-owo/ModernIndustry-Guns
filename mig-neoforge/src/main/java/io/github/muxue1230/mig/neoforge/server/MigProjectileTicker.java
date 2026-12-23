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
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ArmorMaterials;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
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

    private static boolean stepProjectile(ServerLevel level, ActiveProjectile proj) {
        if (proj.ticksAlive >= MAX_FLIGHT_TICKS || proj.state.speedMmS() < 20_000) {
            return false;
        }
        proj.ticksAlive++;

        ExternalBallistics.BallisticStepResult step = ExternalBallistics.stepTick50ms(proj.state);
        ExternalBallistics.ProjectileState prev = step.previous();
        ExternalBallistics.ProjectileState curr = step.current();

        Vec3 start = toVec3(prev);
        Vec3 end = toVec3(curr);

        // Check chronograph gates along ray
        checkChronographs(level, proj, start, end, curr.speedMmS());

        // Block raycast
        BlockHitResult blockHit = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty()));
        double maxDistSq = blockHit.getType() == HitResult.Type.MISS
                ? start.distanceToSqr(end)
                : start.distanceToSqr(blockHit.getLocation());

        // Entity hit check (nearest before block)
        EntityHit entityHit = findNearestEntityHit(level, proj, prev, curr, maxDistSq);
        if (entityHit != null) {
            if (proj.ammo.tracer()) {
                MigPlatform.network().sendToNear(level, start.x, start.y, start.z, 96.0, new S2CBallisticEventPacket(
                        S2CBallisticEventPacket.EventType.TRACER, proj.ammo.id(),
                        prev.xUm(), prev.yUm(), prev.zUm(),
                        entityHit.hit().hitXUm(), entityHit.hit().hitYUm(), entityHit.hit().hitZUm(),
                        curr.speedMmS(), 0, true
                ));
            }
            applyEntityTerminalImpact(level, proj, entityHit);
            return false;
        }

        if (blockHit.getType() != HitResult.Type.MISS) {
            Vec3 hitLoc = blockHit.getLocation();
            if (proj.ammo.tracer()) {
                MigPlatform.network().sendToNear(level, start.x, start.y, start.z, 96.0, new S2CBallisticEventPacket(
                        S2CBallisticEventPacket.EventType.TRACER, proj.ammo.id(),
                        prev.xUm(), prev.yUm(), prev.zUm(),
                        Math.round(hitLoc.x * 1_000_000.0), Math.round(hitLoc.y * 1_000_000.0), Math.round(hitLoc.z * 1_000_000.0),
                        curr.speedMmS(), 0, true
                ));
            }
            BlockPos hitPos = blockHit.getBlockPos();
            BlockState blockState = level.getBlockState(hitPos);
            BlockBallisticsSpec blockSpec = findBlockSpec(blockState);
            if (blockSpec != null) {
                Vec3 dir = end.subtract(start).normalize();
                Vec3 normal = Vec3.atLowerCornerOf(blockHit.getDirection().getNormal());
                double dot = Math.min(1.0, Math.abs(dir.dot(normal)));
                int incidence001Mrad = (int) Math.round(Math.acos(dot) * MigConstants.RADIAN_001_MRAD);
                int pathLengthUm = computeBlockChordLengthUm(level, hitPos, blockState, hitLoc, dir);
                int rha = Math.min(proj.residualRhaUm, curr.instantaneousRhaUm());
                int rollBp = (int) (Math.abs((level.getGameTime() * 1103515245L + hitPos.asLong()) % MigConstants.BP_ONE));

                TerminalBallistics.BlockImpactResult res = TerminalBallistics.evaluateBlockImpact(
                        blockSpec, pathLengthUm, incidence001Mrad, curr.speedMmS(), rha, rollBp
                );
                if (res.shattered() && blockState.getDestroySpeed(level, hitPos) >= 0f) {
                    level.destroyBlock(hitPos, false);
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
                // Attenuate velocity & residual RHA after block penetration
                int vNow = Math.max(1, curr.speedMmS());
                int nvx = (int) FixedMath.mulDiv(curr.vxMmS(), res.residualVelocityMmS(), vNow);
                int nvy = (int) FixedMath.mulDiv(curr.vyMmS(), res.residualVelocityMmS(), vNow);
                int nvz = (int) FixedMath.mulDiv(curr.vzMmS(), res.residualVelocityMmS(), vNow);
                proj.residualRhaUm = Math.min(res.residualRhaUm(),
                        ExternalBallistics.instantaneousRhaUm(proj.ammo.rhaRefUm(), res.residualVelocityMmS(), proj.ammo.refVelocityMmS()));
                proj.state = new ExternalBallistics.ProjectileState(
                        curr.xUm(), curr.yUm(), curr.zUm(),
                        nvx, nvy, nvz,
                        curr.bcMilli(), curr.vRefMmS(), curr.rhaRefUm(), curr.elapsedMs()
                );
                return true;
            }
            return false;
        }

        if (proj.ammo.tracer()) {
            MigPlatform.network().sendToNear(level, start.x, start.y, start.z, 96.0, new S2CBallisticEventPacket(
                    S2CBallisticEventPacket.EventType.TRACER, proj.ammo.id(),
                    prev.xUm(), prev.yUm(), prev.zUm(),
                    curr.xUm(), curr.yUm(), curr.zUm(),
                    curr.speedMmS(), 0, true
            ));
        }

        proj.state = curr;
        proj.residualRhaUm = Math.min(proj.residualRhaUm, curr.instantaneousRhaUm());
        return proj.state.yUm() > level.getMinBuildHeight() * 1_000_000L;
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

    private static @Nullable EntityHit findNearestEntityHit(
            ServerLevel level,
            ActiveProjectile proj,
            ExternalBallistics.ProjectileState prev,
            ExternalBallistics.ProjectileState curr,
            double maxDistSq
    ) {
        Vec3 start = toVec3(prev);
        Vec3 end = toVec3(curr);
        Vec3 dir = end.subtract(start);
        double dirLen = dir.length();
        Vec3 normDir = dirLen > 1e-9 ? dir.scale(1.0 / dirLen) : new Vec3(0, 0, 1);

        AABB search = new AABB(start, end).inflate(1.5);
        List<Entity> candidates = level.getEntities((Entity) null, search, e ->
                e instanceof LivingEntity le && le.isAlive() && (!le.getUUID().equals(proj.shooterId) || proj.ticksAlive > 1));
        EntityHit best = null;
        int bestTBp = Integer.MAX_VALUE;
        for (Entity e : candidates) {
            LivingEntity le = (LivingEntity) e;
            long fx = Math.round(le.getX() * 1_000_000.0);
            long fy = Math.round(le.getY() * 1_000_000.0);
            long fz = Math.round(le.getZ() * 1_000_000.0);
            int yaw001Mrad = (int) Math.round(Math.toRadians(le.getYRot()) * MigConstants.RADIAN_001_MRAD);

            MigServerWeaponHandler.PlayerLeanState leanState = le instanceof ServerPlayer sp
                    ? MigServerWeaponHandler.leanStateFor(sp)
                    : MigServerWeaponHandler.PlayerLeanState.DEFAULT;
            boolean crouched = le.isCrouching() || leanState.proneOrBrace();

            SegmentedHitbox.BipedHitbox hb = SegmentedHitbox.BipedHitbox.forBipedYaw(
                    fx, fy, fz, yaw001Mrad, leanState.leanBp(), crouched
            );
            var res = hb.intersect(prev.xUm(), prev.yUm(), prev.zUm(), curr.xUm(), curr.yUm(), curr.zUm());
            if (res.isPresent()) {
                SegmentedHitbox.HitResult hr = res.get();
                Vec3 hitVec = new Vec3(hr.hitXUm() * 1e-6, hr.hitYUm() * 1e-6, hr.hitZUm() * 1e-6);
                if (start.distanceToSqr(hitVec) <= maxDistSq && hr.tBp() < bestTBp) {
                    bestTBp = hr.tBp();
                    int incidence001Mrad = computeEntityIncidence001Mrad(hb, hr, normDir);
                    best = new EntityHit(le, hr, curr.speedMmS(), incidence001Mrad);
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
            long joules = FixedMath.mulDiv(proj.ammo.projMassMg(), (long) eh.speedMmS() * eh.speedMmS(), 2_000_000_000_000L);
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
        var source = shooter != null
                ? level.damageSources().source(net.minecraft.world.damagesource.DamageTypes.ARROW, null, shooter)
                : level.damageSources().source(net.minecraft.world.damagesource.DamageTypes.ARROW);
        int prevInvuln = target.invulnerableTime;
        target.invulnerableTime = 0;
        try {
            target.hurt(source, damage);
        } finally {
            target.invulnerableTime = prevInvuln;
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
        if (zone == SegmentedHitbox.BodyZone.TORSO) {
            ArmorPlateData plateData = armor.get(MigRegistriesNeo.ARMOR_PLATE.get());
            if (plateData != null && plateData.isIntact()) {
                ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plateData.plateId()).orElse(null);
                if (spec != null) {
                    return TerminalBallistics.nijPlateEffectiveRhaUm(spec, plateData.integrityBp());
                }
            }
            if (armor.getItem() instanceof MigArmorPlateItem plateItem) {
                ArmorPlateSpec spec = MigCanonicalCatalog.findArmorPlate(plateItem.plateId()).orElse(null);
                if (spec != null) {
                    return spec.rhaUm();
                }
            }
        }
        if (armor.getItem() instanceof ArmorItem armorItem) {
            var mat = armorItem.getMaterial();
            if (mat.equals(ArmorMaterials.NETHERITE)) return MigConstants.RHA_NETHERITE_UM;
            if (mat.equals(ArmorMaterials.DIAMOND)) return MigConstants.RHA_DIAMOND_UM;
            if (mat.equals(ArmorMaterials.IRON) || mat.equals(ArmorMaterials.CHAIN)) return MigConstants.RHA_CHAIN_IRON_UM;
            if (mat.equals(ArmorMaterials.GOLD)) return MigConstants.RHA_GOLD_UM;
            if (mat.equals(ArmorMaterials.LEATHER)) return MigConstants.RHA_LEATHER_UM;
        }
        return 0;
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

    private static Vec3 toVec3(ExternalBallistics.ProjectileState s) {
        return new Vec3(s.xUm() * 1e-6, s.yUm() * 1e-6, s.zUm() * 1e-6);
    }
}
