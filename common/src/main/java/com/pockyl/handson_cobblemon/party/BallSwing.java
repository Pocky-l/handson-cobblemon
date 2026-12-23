package com.pockyl.handson_cobblemon.party;

import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * How fast and which way a hand that lets go was thrown: the quickest stretch of its last moments. Fingers open a little after the
 * swing is at its quickest, when the hand is slowing down already and turns to the ground. No client.
 */
public final class BallSwing {
    /** The speed is taken over this long, ticks. */
    private static final float STRETCH = 2.0F;
    /** A stretch that ended this long before the hand opened still counts, ticks. */
    private static final float LATE = 3.0F;
    private static final float LOOK_STEP = 0.5F;
    private static final float KEPT = STRETCH + LATE + 1.0F;

    private final Deque<Point> way = new ArrayDeque<>();

    private record Point(Vec3 at, float time) {
    }

    /** The hand this frame, from the player's feet so that walking throws nothing, in blocks at the player's size. */
    public void feed(Vec3 at, float time) {
        if (!way.isEmpty() && time <= way.peekLast().time()) {
            return;
        }
        way.addLast(new Point(at, time));
        while (way.size() > 2 && way.peekFirst().time() < time - KEPT) {
            way.removeFirst();
        }
    }

    /** Another ball: what the hand did before is nothing to it. */
    public void clear() {
        way.clear();
    }

    /** The throw's speed and way in blocks a second, as of the last place it was fed. */
    public Vec3 speed() {
        Vec3 best = Vec3.ZERO;
        if (way.isEmpty()) {
            return best;
        }
        float now = way.peekLast().time();
        float first = way.peekFirst().time();
        for (float end = now; end >= now - LATE && end - STRETCH >= first; end -= LOOK_STEP) {
            Vec3 speed = at(end).subtract(at(end - STRETCH)).scale(20.0F / STRETCH);
            if (speed.lengthSqr() > best.lengthSqr()) {
                best = speed;
            }
        }
        return best;
    }

    /** How fast the hand is right now, blocks a second. */
    public double now() {
        if (way.size() < 2) {
            return 0.0;
        }
        float end = way.peekLast().time();
        float begin = Math.max(end - STRETCH, way.peekFirst().time());
        return at(end).distanceTo(at(begin)) * 20.0 / (end - begin);
    }

    private Vec3 at(float time) {
        Point before = null;
        for (Point point : way) {
            if (point.time() >= time) {
                return before == null ? point.at()
                        : before.at().lerp(point.at(), (time - before.time()) / (point.time() - before.time()));
            }
            before = point;
        }
        return before.at();
    }
}
