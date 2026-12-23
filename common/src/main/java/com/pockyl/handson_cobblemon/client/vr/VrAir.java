package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Where the opened Pokedex stands in the world (VR): it hangs in the air by itself, goes rigidly with the hand that took it from
 * where that hand has it, and stays where it is let go of. A second hand on it sizes it ({@link VrBothHands}); when the first one
 * then lets go, the second has it alone, which is how it is handed over. Plain numbers, no client.
 */
public final class VrAir {
    /** The point of the device its place is told by: its middle. */
    static final Vector3fc MIDDLE = new Vector3f(0.5F, 0.5F / 16.0F, 0.5F);
    /** Where it comes up: so far before the eyes, and so far under their height, metres of the player's. */
    static final float AHEAD = 0.55F;
    static final float BELOW = 0.17F;
    /** Never nearer to the eyes than this, however near a wall is. */
    static final float NEAREST = 0.32F;
    /** Its middle stays this far before a wall. */
    static final float OFF_WALL = 0.12F;

    /** Left this far from the eyes, blocks, it is given up: out of reach of the arms and of the beams. */
    public static final double LEFT_BEHIND = 5.0;

    /** A hand as it is now: where in the world, and its turn. */
    public record Hand(Vec3 at, Quaternionfc turn) {
    }

    private Vec3 at = Vec3.ZERO;
    private final Quaternionf turn = new Quaternionf();
    private float size = 1.0F;
    /** The hand that carries it, -1 for none. */
    private int carrier = -1;
    /** Its middle and its turn in that hand, metres of the player's. */
    private final Vector3f inHand = new Vector3f();
    private final Quaternionf turnInHand = new Quaternionf();
    private VrBothHands both;

    /** Hangs it somewhere, out of every hand. */
    public void hang(Vec3 middle, Quaternionfc turned, float sized) {
        at = middle;
        turn.set(turned);
        size = VrBothHands.clampSize(sized);
        carrier = -1;
        both = null;
    }

    /** The way straight ahead on the level of a head that looks along {@code forward}: straight up or down, the way its top is turned. */
    public static Vec3 level(Vec3 forward, Vec3 up) {
        Vec3 flat = new Vec3(forward.x, 0.0, forward.z);
        if (flat.lengthSqr() < 0.04) {
            flat = new Vec3(up.x, 0.0, up.z).scale(forward.y > 0.0 ? -1.0 : 1.0);
        }
        return flat.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : flat.normalize();
    }

    /** The place it comes up at before the eyes. */
    public static Vec3 before(Vec3 eyes, Vec3 level, float scale) {
        return eyes.add(level.scale(AHEAD * scale)).add(0.0, -BELOW * scale, 0.0);
    }

    /** That place brought nearer when something stands {@code free} blocks before the eyes on the way to it. */
    public static Vec3 nearer(Vec3 eyes, Vec3 place, double free, float scale) {
        Vec3 way = place.subtract(eyes);
        double length = way.length();
        double most = Math.max(free - OFF_WALL * scale, NEAREST * scale);
        return length <= most ? place : eyes.add(way.scale(most / length));
    }

    /** Its turn at {@code place} with its face square to the eyes and its top edge up. */
    public static Quaternionf facing(Vec3 place, Vec3 eyes, Vec3 level) {
        Vector3f face = eyes.subtract(place).toVector3f().normalize();
        Vector3f right = level.toVector3f().cross(0.0F, 1.0F, 0.0F);
        right.fma(-right.dot(face), face).normalize();
        Vector3f down = right.cross(face, new Vector3f());
        return new Quaternionf().setFromNormalized(new Matrix3f(right, face, down));
    }

    /**
     * A hand takes it. The other hand has it already: both carry it now, or, when they are too near each other for that, it goes over
     * to this one.
     *
     * @param other the other hand; needed only while that one has it
     */
    public void take(int hand, Hand by, Hand other, float scale) {
        if (carrier == hand || both != null) {
            return;
        }
        if (carrier >= 0 && other != null) {
            Vector3f held = new Matrix4f(inFirst()).invert().transformPosition(new Vector3f());
            both = VrBothHands.take(inFirst(), held, other.turn(), apart(other, by, scale), by.turn());
            if (both != null) {
                return;
            }
        }
        grab(hand, by, scale);
    }

    private void grab(int hand, Hand by, float scale) {
        carrier = hand;
        both = null;
        Quaternionf back = new Quaternionf(by.turn()).conjugate();
        back.transform(at.subtract(by.at()).scale(1.0 / scale).toVector3f(), inHand);
        back.mul(turn, turnInHand).normalize();
    }

    /** A hand lets go: it stays where it is, or with the other hand when that one has it too. */
    public void letGo(int hand, Hand other, float scale) {
        if (both != null) {
            if (hand != carrier) {
                both = null;
            } else if (other != null) {
                grab(1 - hand, other, scale);
            } else {
                carrier = -1;
                both = null;
            }
        } else if (carrier == hand) {
            carrier = -1;
        }
    }

    /** Once a frame: where the hands have it now. A hand that is not known just now leaves it where it was. */
    public void carry(Hand main, Hand off, float scale) {
        Hand first = carrier == 0 ? main : off;
        if (carrier < 0 || first == null) {
            return;
        }
        if (both != null) {
            Hand second = carrier == 0 ? off : main;
            if (second == null) {
                return;
            }
            VrBothHands.Carried carried = both.carry(first.turn(), apart(first, second, scale), second.turn());
            size = carried.size();
            carried.inFirstHand().transformPosition(MIDDLE, inHand);
            carried.inFirstHand().getUnnormalizedRotation(turnInHand).normalize();
        }
        at = first.at().add(new Vec3(new Quaternionf(first.turn()).transform(new Vector3f(inHand))).scale(scale));
        new Quaternionf(first.turn()).mul(turnInHand, turn).normalize();
    }

    private Matrix4f inFirst() {
        return VrGrip.pose(inHand, turnInHand, new Vector3f(VrGrip.WIDTH * size), MIDDLE);
    }

    private static Vector3f apart(Hand from, Hand to, float scale) {
        return to.at().subtract(from.at()).scale(1.0 / scale).toVector3f();
    }

    public boolean isHeldBy(int hand) {
        return carrier >= 0 && (both != null || carrier == hand);
    }

    public boolean isHeld() {
        return carrier >= 0;
    }

    /** Whether the player walked off from it; never while a hand has it. */
    public boolean isLeftBehind(Vec3 eyes, float scale) {
        return !isHeld() && eyes.distanceTo(at) > LEFT_BEHIND * Math.max(scale, 1.0F);
    }

    public boolean isInBothHands() {
        return both != null;
    }

    /** The hand that had it first of those that have it, -1 for none. */
    public int carrier() {
        return carrier;
    }

    /** Its middle in the world. */
    public Vec3 at() {
        return at;
    }

    public float size() {
        return size;
    }

    /** The device's space to metres of the player's round {@link #at}, turned as the world is. */
    public Matrix4f matrix() {
        return VrGrip.pose(new Vector3f(), turn, new Vector3f(VrGrip.WIDTH * size), MIDDLE);
    }
}
