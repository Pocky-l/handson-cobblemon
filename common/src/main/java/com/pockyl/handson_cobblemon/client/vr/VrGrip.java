package com.pockyl.handson_cobblemon.client.vr;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * How the opened Pokedex lies in a hand (VR), in plain numbers: another player's, seen from outside. One's own hangs in the air
 * ({@link VrAir}), of the same size and bend. Two spaces: the hand's, in metres of the player's (it
 * points along -Z, its back up, the drawn arm a box 0.1 x 0.1 thick that begins at 0 and goes 0.3 back along +Z), and the
 * device's, its model's own: one unit across, its face up (+Y), z from its top edge down, the hinge along z at x 0.5.
 *
 * <p>The hand has the device by its lower edge near the outer corner: the edge goes a little into the front end of the arm at
 * the back of the hand, so the arm's end comes over the frame before and behind it as a thumb and fingers would, and never
 * reaches the displays. The face leans back from the arm and turns a little inwards, so that a controller held at rest before
 * the chest has the displays square to the eyes.
 */
public final class VrGrip {
    /** The device's width in metres of the player's at the size of 1; the displays are three quarters of it. */
    public static final float WIDTH = 0.55F;
    public static final float LEAST_SIZE = 0.7F;
    public static final float MOST_SIZE = 1.6F;
    /** From the way back along the arm the face looks this far up to the back of the hand, degrees. */
    static final float LEAN = 55.0F;
    /** And this far to the hand's inner side, degrees: a hand before the chest points inwards. */
    static final float TURN = 8.0F;
    /** Each half's outer edge stays this far up from flat when open, degrees: both displays look at the eyes, as an open book. */
    public static final float BEND = 6.0F;
    /** Where the right hand has the device, in the model's pixels: across, through the middle of its thickness, its lower edge. */
    private static final float GRIP_X = 14.6F;
    private static final float GRIP_Y = 0.5F;
    private static final float GRIP_Z = 13.0F;
    /** Half the thickness of the drawn arm. */
    static final float HALF_ARM = 0.05F;
    /**
     * How deep the lower edge goes into the arm's front upper edge, a share of the device's width (its frame below the displays
     * is a little more), and how far behind that edge its face is, metres: so much of the hand is seen before the frame, as a
     * thumb laid on it.
     */
    private static final float CLASP = 0.055F;
    private static final float THUMB = 0.009F;

    private VrGrip() {
    }

    /** The point of the device in the hand, in the device's space, its halves turned up by {@code bend} degrees. */
    public static Vector3f held(boolean right, float bend) {
        return onHalf(new Vector3f(right ? GRIP_X : 16.0F - GRIP_X, GRIP_Y, GRIP_Z).div(16.0F), bend);
    }

    /** A point of the device lying flat, where it is with the halves turned up by {@code bend} degrees about the hinge. */
    static Vector3f onHalf(Vector3f flat, float bend) {
        float turn = (float) Math.toRadians(flat.x < 0.5F ? -bend : bend);
        return flat.sub(0.5F, 0.0F, 0.0F).rotateZ(turn).add(0.5F, 0.0F, 0.0F);
    }

    /** The way the face looks and the way its top edge lies, in the hand's space. */
    private static Quaternionf turn(boolean right) {
        return new Quaternionf().rotateY((float) Math.toRadians(right ? -TURN : TURN)).rotateX((float) Math.toRadians(90.0F - LEAN));
    }

    /**
     * The opened device in the hand.
     *
     * @param right whether it is the player's right hand; the left one holds it mirrored
     * @param size  how much bigger than {@link #WIDTH} the player made it
     * @param bend  how far up from flat its halves are now, degrees
     * @return the device's space to the hand's
     */
    public static Matrix4f open(boolean right, float size, float bend) {
        return open(right, WIDTH * size, bend, HALF_ARM);
    }

    /** The same for a device {@code wide} across in an arm of another thickness, {@code halfArm} its half, both in one unit. */
    public static Matrix4f open(boolean right, float wide, float bend, float halfArm) {
        Quaternionf turn = turn(right);
        Vector3f at = new Vector3f(0.0F, -THUMB - wide / 32.0F, CLASP * wide).rotate(turn).add(0.0F, halfArm, 0.0F);
        return pose(at, turn, new Vector3f(wide), held(right, bend));
    }

    /** A pose that puts the device's point {@code pivot} at {@code at}. */
    static Matrix4f pose(Vector3fc at, Quaternionf turn, Vector3fc scale, Vector3fc pivot) {
        return new Matrix4f().translation(at).rotate(turn).scale(scale).translate(-pivot.x(), -pivot.y(), -pivot.z());
    }

    /**
     * On the way from one pose to another: the point in the hand goes straight, the device turns and grows about it.
     *
     * @param share 0 at {@code from}, 1 at {@code to}
     * @param pivot the point of the device in the hand, in its own space
     */
    public static Matrix4f between(Matrix4fc from, Matrix4fc to, float share, Vector3fc pivot) {
        if (share <= 0.0F) {
            return new Matrix4f(from);
        }
        if (share >= 1.0F) {
            return new Matrix4f(to);
        }
        Vector3f at = from.transformPosition(pivot, new Vector3f()).lerp(to.transformPosition(pivot, new Vector3f()), share);
        Quaternionf turn = from.getUnnormalizedRotation(new Quaternionf()).normalize()
                .slerp(to.getUnnormalizedRotation(new Quaternionf()).normalize(), share);
        Vector3f scale = from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()), share);
        return pose(at, turn, scale, pivot);
    }
}
