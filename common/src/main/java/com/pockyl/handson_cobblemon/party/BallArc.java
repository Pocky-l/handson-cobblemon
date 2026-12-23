package com.pockyl.handson_cobblemon.party;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;

/**
 * The way of a thrown ball through the world, worked out at once as it is let go: it falls, bounces off walls and ends on top of a
 * block or of water. The same on both sides, so the server finds for itself where a throw ends and is not told.
 */
public final class BallArc {
    /** Blocks a second, each second. */
    static final double GRAVITY = 14.0;
    /** Seconds from one point of the way to the next. */
    static final double STEP = 0.025;
    /** So far over the ground it flies at most, then it falls straight; and so far from the hand it is lost. Cobblemon sends out 12 far. */
    static final double RANGE = 11.0;
    static final double LOST = 12.0;
    private static final int MOST_POINTS = 160;
    /** What is left of its speed off a wall: away from it, and along it. */
    private static final double OFF_WALL = 0.25;
    private static final double ALONG_WALL = 0.6;
    private static final double CLEAR = 0.02;

    private final List<Vec3> points = new ArrayList<>();
    private BlockPos ground;

    private BallArc() {
    }

    /** The way from a hand at {@code from}, thrown at {@code velocity} blocks a second. */
    public static BallArc fly(BlockGetter level, Vec3 from, Vec3 velocity) {
        BallArc arc = new BallArc();
        Vec3 at = from;
        Vec3 speed = velocity;
        arc.points.add(at);
        while (arc.points.size() < MOST_POINTS) {
            if (at.subtract(from).horizontalDistance() > RANGE) {
                speed = new Vec3(0.0, speed.y, 0.0);
            }
            Vec3 next = at.add(speed.scale(STEP));
            speed = speed.add(0.0, -GRAVITY * STEP, 0.0);
            BlockHitResult hit = level.clip(new ClipContext(at, next, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, CollisionContext.empty()));
            if (hit.getType() == HitResult.Type.BLOCK) {
                next = hit.getLocation();
                if (hit.isInside()) {
                    arc.points.add(next);
                    return arc;
                }
                if (hit.getDirection() == Direction.UP) {
                    arc.points.add(next);
                    arc.ground = hit.getBlockPos();
                    return arc;
                }
                Vec3 off = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
                double into = speed.dot(off);
                speed = speed.subtract(off.scale(into)).scale(ALONG_WALL).add(off.scale(Math.abs(into) * OFF_WALL));
                next = next.add(off.scale(CLEAR));
            }
            arc.points.add(next);
            at = next;
            if (at.distanceTo(from) > LOST) {
                return arc;
            }
        }
        return arc;
    }

    /** The block it came to lie on, null when it is lost or stuck. */
    public BlockPos ground() {
        return ground;
    }

    public Vec3 end() {
        return points.getLast();
    }

    public int size() {
        return points.size();
    }

    public Vec3 point(int index) {
        return points.get(index);
    }

    /** How long it flies, seconds. */
    public double seconds() {
        return (points.size() - 1) * STEP;
    }

    /** Where it is so long after it was let go; at its end from then on. */
    public Vec3 at(double seconds) {
        double step = Mth.clamp(seconds / STEP, 0.0, points.size() - 1);
        int index = Math.min((int) step, points.size() - 1);
        return index == points.size() - 1 ? end() : points.get(index).lerp(points.get(index + 1), step - index);
    }
}
