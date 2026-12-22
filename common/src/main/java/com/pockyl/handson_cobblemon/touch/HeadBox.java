package com.pockyl.handson_cobblemon.touch;

import net.minecraft.world.phys.Vec3;

/**
 * A Pokemon's head as a real hand meets it: the block of the model the crown lies on, in the head's own frame (x across the
 * head, y up from the crown, z towards the back of the head; blocks). It tells how far a palm is from the fur, and where on
 * the fur a palm that went into the head, as nothing stops a real hand, is drawn.
 *
 * @param halfWidth  half the head's width
 * @param height     from its top down to its chin
 * @param halfLength half its length, front to back
 * @param over       how far its top is above the crown
 * @param behind     how far its middle is behind the crown
 */
public record HeadBox(double halfWidth, double height, double halfLength, double over, double behind) {
    /** A head nothing is known of but its size (crown to face): its sides, in parts of that. */
    private static final double WIDE = 0.9;
    private static final double HIGH = 1.4;
    private static final double LONG = 0.9;
    private static final double BACK = 0.5;
    /** A hand sinks this deep (blocks) into a head of any size: into the neck of one that is flatter than that. */
    private static final double SINKS = 0.3;
    /** Below the chin a hand is farther from the fur than it looks (blocks): a head is stroked, not carried. */
    private static final double UNDER = 0.3;
    /** A palm inside the head comes out at its top rather than at a side as near: this many times. */
    private static final double UP_FIRST = 4.0;
    private static final double EPSILON = 1.0E-4;

    /** The fur under a palm: the point of it and which way it faces, in the head's frame. */
    public record Fur(Vec3 at, Vec3 normal) {
    }

    /** A head of this size (crown to face), when the model shows no block for it. */
    public static HeadBox of(double size) {
        return new HeadBox(size * WIDE, size * HIGH, size * LONG, 0.0, size * BACK);
    }

    /** The same head this many times as big, its crown taken {@code higher} (blocks) than it was. */
    HeadBox scaled(double by, double higher) {
        return new HeadBox(halfWidth * by, height * by, halfLength * by, over * by - higher, behind * by);
    }

    private double bottom() {
        return over - Math.max(height, SINKS);
    }

    /** How far this place is from the fur (blocks); inside the head less than zero, by how deep it is. */
    public double above(Vec3 palm) {
        double x = Math.abs(palm.x) - halfWidth;
        double y = palm.y - over;
        double z = Math.abs(palm.z - behind) - halfLength;
        double under = bottom() - palm.y;
        if (under > 0.0) {
            return UNDER + Math.sqrt(square(Math.max(x, 0.0)) + under * under + square(Math.max(z, 0.0)));
        }
        double outside = Math.sqrt(square(Math.max(x, 0.0)) + square(Math.max(y, 0.0)) + square(Math.max(z, 0.0)));
        return outside > 0.0 ? outside : Math.max(x, Math.max(y, z));
    }

    /**
     * Where on the fur a palm at this place lies. From outside it is the nearest point; from inside it comes out ahead of
     * the palm's nearest face, and the deeper it is the more at the top, without a jump on the way.
     */
    public Fur under(Vec3 palm) {
        double z = palm.z - behind;
        Vec3 nearest = new Vec3(clamp(palm.x, halfWidth), Math.max(Math.min(palm.y, over), bottom()), clamp(z, halfLength));
        Vec3 off = new Vec3(palm.x, palm.y, z).subtract(nearest);
        Vec3 out;
        if (off.lengthSqr() > EPSILON * EPSILON) {
            out = off.normalize();
        } else {
            double up = UP_FIRST / square(over - nearest.y + EPSILON);
            out = new Vec3(side(nearest.x, halfWidth), up, side(nearest.z, halfLength)).normalize();
            double way = Math.min(way(nearest.x, out.x, halfWidth), way(nearest.z, out.z, halfLength));
            nearest = nearest.add(out.scale(Math.min(way, (over - nearest.y) / Math.max(out.y, EPSILON))));
        }
        return new Fur(nearest.add(0.0, 0.0, behind), out);
    }

    /** How much the side near {@code at} draws a palm out: none in the middle of the head, all of it at the side. */
    private static double side(double at, double half) {
        return Math.signum(at) * (1.0 / square(half - Math.abs(at) + EPSILON) - 1.0 / square(half + EPSILON));
    }

    /** How far it is from {@code at} to the side the direction goes to, along the direction. */
    private static double way(double at, double along, double half) {
        return Math.abs(along) < EPSILON ? Double.MAX_VALUE : (Math.signum(along) * half - at) / along;
    }

    private static double clamp(double value, double half) {
        return Math.max(-half, Math.min(half, value));
    }

    private static double square(double value) {
        return value * value;
    }
}
