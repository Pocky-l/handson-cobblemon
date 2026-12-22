package com.pockyl.handson_cobblemon.client.vr;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The device carried by both hands (VR): the first goes on holding it where it did, the second has the point of the frame it
 * took. The line between the two carries the device, its turn about that line is the mean of both hands', and pulling the hands
 * apart or together makes the device bigger or smaller. Everything is in metres of the player's, turned as the world is, from the
 * first hand's place. Plain numbers, no Minecraft.
 */
public final class VrBothHands {
    /** Nearer to each other than this share of the device's width the hands would turn it wildly. */
    private static final float LEAST_APART = 0.3F;

    private final Vector3f held;
    private final Vector3f taken;
    private final Vector3f apart;
    /** From the first hand to the device's point in it, in the hand's own space. */
    private final Vector3f inHand;
    private final Quaternionf byFirst;
    private final Quaternionf bySecond;

    private VrBothHands(Vector3f held, Vector3f taken, Vector3f inHand, Quaternionf byFirst, Quaternionf bySecond) {
        this.held = held;
        this.taken = taken;
        this.apart = new Vector3f(taken).sub(held);
        this.inHand = inHand;
        this.byFirst = byFirst;
        this.bySecond = bySecond;
    }

    /**
     * The second hand takes hold.
     *
     * @param device the device in the first hand's space
     * @param held   the point of the device in the first hand, in the device's space
     * @param second the second hand's place from the first's
     * @return null when the hands are too near each other for it
     */
    public static VrBothHands take(Matrix4fc device, Vector3fc held, Quaternionfc firstTurn, Vector3fc second, Quaternionfc secondTurn) {
        Vector3f inFirst = new Quaternionf(firstTurn).conjugate().transform(second, new Vector3f());
        Vector3f taken = VrGlass.toDevice(device, inFirst);
        if (taken.distance(held) < LEAST_APART) {
            return null;
        }
        Quaternionf inHand = device.getUnnormalizedRotation(new Quaternionf()).normalize();
        Quaternionf inWorld = new Quaternionf(firstTurn).mul(inHand);
        return new VrBothHands(new Vector3f(held), taken, device.transformPosition(held, new Vector3f()), inHand,
                new Quaternionf(secondTurn).conjugate().mul(inWorld));
    }

    /** The device as the hands are now. */
    public record Carried(Matrix4f inFirstHand, float size) {
    }

    /**
     * @param second the second hand's place from the first's
     * @return the device in the first hand's space, and how much bigger than {@link VrGrip#WIDTH} it is
     */
    public Carried carry(Quaternionfc firstTurn, Vector3fc second, Quaternionfc secondTurn) {
        Vector3f from = new Quaternionf(firstTurn).transform(inHand, new Vector3f());
        Vector3f way = new Vector3f(second).sub(from);
        float wide = clampSize(way.length() / apart.length() / VrGrip.WIDTH) * VrGrip.WIDTH;
        Quaternionf turn = along(new Quaternionf(firstTurn).mul(byFirst), way)
                .slerp(along(new Quaternionf(secondTurn).mul(bySecond), way), 0.5F);
        Quaternionf inFirst = new Quaternionf(firstTurn).conjugate().mul(turn);
        return new Carried(VrGrip.pose(inHand, inFirst, new Vector3f(wide), held), wide / VrGrip.WIDTH);
    }

    /** The point of the frame the second hand has, in the device's space. */
    public Vector3f taken() {
        return new Vector3f(taken);
    }

    static float clampSize(float size) {
        return Math.max(VrGrip.LEAST_SIZE, Math.min(VrGrip.MOST_SIZE, size));
    }

    /** The turn changed by the least that brings the line between the hands' points onto {@code way}. */
    private Quaternionf along(Quaternionf turn, Vector3f way) {
        Vector3f now = turn.transform(apart, new Vector3f());
        return new Quaternionf().rotationTo(now, way).mul(turn);
    }
}
