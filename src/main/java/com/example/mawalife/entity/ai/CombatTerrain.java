package com.example.mawalife.entity.ai;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import com.example.mawalife.entity.WanderingSwordsmanEntity;
import static com.example.mawalife.entity.ai.CombatPolicy.Function.*;
import static com.example.mawalife.entity.ai.CombatPolicy.flag;

/** Bounded local terrain sensing. No chunk requests and no custom global pathfinder. */
public final class CombatTerrain {
    public record Observation(Vec3 destination, boolean supported, boolean clear, boolean hazard,
                              double drop, double rise, double roughness) {}
    private final WanderingSwordsmanEntity mob;
    private final CombatPolicy.Context policy = new CombatPolicy.Context();
    public CombatTerrain(WanderingSwordsmanEntity mob) { this.mob = mob; }

    @Nullable
    public Vec3 choose(Vec3 desired, @Nullable LivingEntity enemy, double reach, boolean retreat) {
        Vec3 delta = desired.subtract(mob.position()).multiply(1, 0, 1);
        if (delta.lengthSqr() < .01) return null;
        Vec3 selected = null;
        double best = -1000000;
        for (int index = 0; index < 9; index++) {
            policy.run(TERRAIN_CANDIDATE, delta.x, delta.z, index);
            var point = mob.position().add(policy.number(0), 0, policy.number(1));
            Observation sample = observe(mob.position(), point);
            double distance = enemy == null ? 0 : horizontalDistance(sample.destination(), enemy.position());
            policy.run(TERRAIN_SCORE, flag(sample.supported()), flag(sample.clear()), flag(sample.hazard()),
                    sample.drop(), sample.rise(), sample.roughness(), horizontalDistance(sample.destination(), desired),
                    distance, enemy == null ? 0 : horizontalDistance(mob.position(), enemy.position()), reach,
                    flag(retreat), flag(enemy != null), flag(false), best);
            if (policy.test(1)) { best = policy.number(0); selected = sample.destination(); }
        }
        return selected;
    }

    public boolean canBurst(Vec3 direction, double distance) {
        if (direction.lengthSqr() < .001) return false;
        Vec3 offset = direction.normalize().scale(distance);
        Observation sample = observe(mob.position(), mob.position().add(offset));
        boolean sweptClear = mob.level().noCollision(mob, mob.getBoundingBox().expandTowards(offset));
        policy.run(TERRAIN_SCORE, flag(sample.supported()), flag(sample.clear() && sweptClear), flag(sample.hazard()),
                sample.drop(), sample.rise(), sample.roughness(), 0, 0, 0, 0, flag(false), flag(false), flag(true), -1000000);
        return policy.test(1);
    }

    public boolean canWalkTo(Vec3 destination) {
        var sample = observe(mob.position(), destination);
        policy.run(TERRAIN_ROUTE_SAFE, flag(sample.supported()), flag(sample.clear()), flag(sample.hazard()), sample.drop(), sample.rise());
        return policy.test(0);
    }

    public boolean pathSafe(Path path) {
        if (path == null) return false;
        Vec3 previous = mob.position();
        int end = Math.min(path.getNodeCount(), path.getNextNodeIndex() + 12);
        for (int i = path.getNextNodeIndex(); i < end; i++) {
            var node = path.getNode(i);
            var sample = observe(previous, new Vec3(node.x + .5, node.y, node.z + .5));
            policy.run(TERRAIN_ROUTE_SAFE, flag(sample.supported()), flag(sample.clear()), flag(sample.hazard()), sample.drop(), sample.rise());
            if (!policy.test(0)) return false;
            previous = sample.destination();
        }
        return true;
    }

    public Observation observe(Vec3 start, Vec3 destination) {
        double distance = horizontalDistance(start, destination);
        if (distance > 8) return new Observation(destination, false, false, false, 0, 0, 0);
        int samples = Math.max(1, (int)Math.ceil(distance / .35));
        double y = start.y, drop = 0, rise = 0, roughness = 0;
        boolean clear = true, hazard = false;
        double half = mob.getBbWidth() * .5 - .02;
        double[][] footprint = {{0,0},{-half,-half},{-half,half},{half,-half},{half,half}};
        for (int step = 1; step <= samples; step++) {
            double t = (double)step / samples;
            double x = start.x + (destination.x - start.x) * t;
            double z = start.z + (destination.z - start.z) * t;
            double floor = Double.NEGATIVE_INFINITY;
            double lowest = Double.POSITIVE_INFINITY;
            for (double[] corner : footprint) {
                double support = support(x + corner[0], y, z + corner[1]);
                if (!Double.isFinite(support)) return new Observation(new Vec3(x,y,z), false, clear, hazard, drop, rise, roughness);
                floor = Math.max(floor, support); lowest = Math.min(lowest, support);
                hazard |= hazardous(x + corner[0], support, z + corner[1]);
            }
            double change = floor - y;
            rise = Math.max(rise, Math.max(change, floor - lowest));
            drop = Math.max(drop, Math.max(-change, floor - lowest));
            roughness += Math.abs(change);
            var body = mob.getBoundingBox().move(x - mob.getX(), floor - mob.getY() + .001, z - mob.getZ());
            clear &= mob.level().noCollision(mob, body);
            y = floor;
        }
        return new Observation(new Vec3(destination.x,y,destination.z), true, clear, hazard, drop, rise, roughness);
    }

    private double support(double x, double feetY, double z) {
        // The sensor measures up to three blocks down; Lisp decides acceptable changes.
        for (int y = (int)Math.floor(feetY + 1); y >= (int)Math.floor(feetY - 3); y--) {
            var pos = BlockPos.containing(x,y,z);
            if (!mob.level().hasChunkAt(pos)) return Double.NaN;
            var shape = mob.level().getBlockState(pos).getCollisionShape(mob.level(), pos);
            double top = Double.NEGATIVE_INFINITY;
            for (var box : shape.toAabbs()) if (x >= pos.getX() + box.minX && x < pos.getX() + box.maxX
                    && z >= pos.getZ() + box.minZ && z < pos.getZ() + box.maxZ) {
                double value = y + box.maxY;
                if (value <= feetY + 1.05) top = Math.max(top,value);
            }
            if (Double.isFinite(top)) return top;
        }
        return Double.NaN;
    }

    private boolean hazardous(double x, double y, double z) {
        for (double offset : new double[]{-.01,.01,1.0}) {
            var pos = BlockPos.containing(x,y+offset,z);
            var block = mob.level().getBlockState(pos);
            if (!block.getFluidState().isEmpty() || block.is(BlockTags.FIRE)
                    || block.is(Blocks.CACTUS) || block.is(Blocks.MAGMA_BLOCK)
                    || block.is(Blocks.SWEET_BERRY_BUSH) || block.is(Blocks.POWDER_SNOW)
                    || block.is(Blocks.CAMPFIRE) || block.is(Blocks.SOUL_CAMPFIRE)) return true;
        }
        return false;
    }
    private static double horizontalDistance(Vec3 a, Vec3 b) { return Math.hypot(a.x-b.x,a.z-b.z); }
}
