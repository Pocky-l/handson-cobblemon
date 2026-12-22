package com.pockyl.handson_cobblemon.client.vr;

import org.joml.Matrix4fc;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import com.pockyl.handson_cobblemon.client.DisplayLayout;

/**
 * The device's two displays as one face for a finger (VR): unfolded along the hinge, so that a finger may go over the seam. Each
 * side of the seam belongs to the half that is seen there, as the half is turned. Lengths are metres of the player's: across
 * from the left display's outer edge, down from the top edges, out before the glass. Plain numbers, no Minecraft.
 */
public final class VrGlass {
    /** The picture lies this high over the device's bottom, in its pixels. */
    private static final float GLASS = 1.02F;
    private static final float LEFT = DisplayLayout.LEFT_DISPLAY_FROM;
    private static final float TOP = DisplayLayout.DISPLAY_TOP;

    private VrGlass() {
    }

    /** How wide both displays are together on a device {@code wide} metres wide. */
    public static float width(float wide) {
        return (DisplayLayout.RIGHT_DISPLAY_TO - LEFT) / 16.0F * wide;
    }

    public static float height(float wide) {
        return (DisplayLayout.DISPLAY_BOTTOM - TOP) / 16.0F * wide;
    }

    /**
     * Where a point is to the glass: x across, y down, z before it.
     *
     * @param at   the point in the device's space ({@link VrGrip})
     * @param bend how far up from flat the halves are, degrees
     */
    public static Vector3f unfold(Vector3fc at, float bend, float wide) {
        Vector3f flat = flat(at, bend);
        return new Vector3f(flat.x - LEFT, flat.z - TOP, flat.y - GLASS).mul(wide / 16.0F);
    }

    /** A point of the device's space where it would be with the device lying flat, in the device's pixels. */
    static Vector3f flat(Vector3fc at, float bend) {
        boolean left = at.x() < 0.5F;
        Vector3f flat = flat(new Vector3f(at), left, bend).mul(16.0F);
        // Close over the seam a point is before both halves; each has it only as far as the seam.
        flat.x = left ? Math.min(flat.x, DisplayLayout.HINGE) : Math.max(flat.x, DisplayLayout.HINGE);
        return flat;
    }

    /** The point of the device's space over the glass at {@code across} and {@code down}, {@code before} it. */
    public static Vector3f fold(float across, float down, float before, float bend, float wide) {
        Vector3f flat = new Vector3f(across, before, down).mul(16.0F / wide).add(LEFT, GLASS, TOP).div(16.0F);
        return VrGrip.onHalf(flat, bend);
    }

    /**
     * Where a line meets the glass from its front: x across, y down and the line's length in z, or null when it does not.
     *
     * @param from      in the device's space
     * @param direction in the device's space, a metre of the player's long there
     */
    public static Vector3f meet(Vector3fc from, Vector3fc direction, float bend, float wide) {
        Vector3f best = null;
        for (int half = 0; half < 2; half++) {
            boolean left = half == 0;
            Vector3f origin = flat(new Vector3f(from), left, bend);
            Vector3f way = flat(new Vector3f(direction).add(0.5F, 0.0F, 0.0F), left, bend).sub(0.5F, 0.0F, 0.0F);
            float before = origin.y - GLASS / 16.0F;
            if (before <= 0.0F || way.y > -1.0e-4F) {
                continue;
            }
            float length = -before / way.y;
            float x = (origin.x + way.x * length) * 16.0F;
            float z = (origin.z + way.z * length) * 16.0F;
            if (DisplayLayout.onDisplay(left, x, z) && (best == null || length < best.z)) {
                best = new Vector3f((x - LEFT) * wide / 16.0F, (z - TOP) * wide / 16.0F, length);
            }
        }
        return best;
    }

    /** The Pokedex screen's pixel at a point of the glass. */
    public static Vector2f pixel(float across, float down, float wide) {
        float x = LEFT + across * 16.0F / wide;
        return DisplayLayout.toScreen(x < DisplayLayout.HINGE, x, TOP + down * 16.0F / wide);
    }

    /** The point as if its half lay flat. */
    private static Vector3f flat(Vector3f at, boolean left, float bend) {
        return at.sub(0.5F, 0.0F, 0.0F).rotateZ((float) Math.toRadians(left ? bend : -bend)).add(0.5F, 0.0F, 0.0F);
    }

    /** A point of the hand's space in the device's. */
    static Vector3f toDevice(Matrix4fc device, Vector3fc at) {
        return new Matrix4f(device).invert().transformPosition(at, new Vector3f());
    }
}
