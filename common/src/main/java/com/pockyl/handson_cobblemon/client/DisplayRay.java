package com.pockyl.handson_cobblemon.client;

import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * Where a point of the window falls on a flat face drawn in the world: the ray through the cursor is cast against the
 * face's own plane (z = 0 in its local space), so a tilted, turned or moving face is hit exactly where it is seen.
 */
public final class DisplayRay {
    private DisplayRay() {
    }

    /**
     * The Pokedex screen's pixel under the cursor on the device's two displays, each half's face given as that half is
     * turned (local x across and y up from the device's middle, in blocks, as if the half lay flat). Where both halves are
     * under the cursor, as in the fold of the half-open device, the nearer one is the one seen.
     *
     * @return the pixel, or {@link DisplayLayout#OFF_SCREEN} when the cursor is on neither display
     */
    public static Vector2f onDisplays(Matrix4fc leftToClip, Matrix4fc rightToClip, float ndcX, float ndcY) {
        Hit hit = displayHit(leftToClip, rightToClip, ndcX, ndcY);
        return hit == null ? DisplayLayout.OFF_SCREEN : hit.screen();
    }

    /** The same, as the point of the display that is hit, or null when the cursor is on neither display. */
    public static Hit displayHit(Matrix4fc leftToClip, Matrix4fc rightToClip, float ndcX, float ndcY) {
        Vector3f left = onDisplay(true, hit(leftToClip, ndcX, ndcY));
        Vector3f right = onDisplay(false, hit(rightToClip, ndcX, ndcY));
        boolean isLeft = left != null && (right == null || left.z <= right.z);
        Vector3f at = isLeft ? left : right;
        return at == null ? null : new Hit(isLeft, at.x, at.y);
    }

    /**
     * Where a point of a half's display is seen on the window, in normalized device coordinates (x -1 left to 1 right, y -1
     * bottom to 1 top), through that half's face as it was drawn.
     */
    public static Vector2f seen(Matrix4fc leftToClip, Matrix4fc rightToClip, Hit point) {
        Vector4f clip = (point.left() ? leftToClip : rightToClip).transform(
                new Vector4f(point.x() / 16.0F - 0.5F, 0.5F - point.z() / 16.0F, 0.0F, 1.0F));
        return new Vector2f(clip.x / clip.w, clip.y / clip.w);
    }

    /**
     * A point of the device's displays: on the left or the right half, x across and z down its face in the device's
     * pixels.
     */
    public record Hit(boolean left, float x, float z) {
        /** The Pokedex screen's pixel at this point. */
        public Vector2f screen() {
            return DisplayLayout.toScreen(left, x, z);
        }
    }

    /** A hit on a half's face as the device's x and z in model pixels (z keeps the distance), or null off its display. */
    private static Vector3f onDisplay(boolean left, Vector3f local) {
        if (local == null) {
            return null;
        }
        float deviceX = (local.x + 0.5F) * 16.0F;
        float deviceZ = (0.5F - local.y) * 16.0F;
        return DisplayLayout.onDisplay(left, deviceX, deviceZ) ? new Vector3f(deviceX, deviceZ, local.z) : null;
    }

    /**
     * @param localToClip the face's local space to clip space (projection, model view and the pose it was drawn with)
     * @param ndcX        the cursor in normalized device coordinates, -1 left to 1 right
     * @param ndcY        the cursor in normalized device coordinates, -1 bottom to 1 top
     * @return the local x, y on the plane z = 0 and, as z, how far along the ray from the near to the far plane the hit is
     *         (the same measure for every face, so the nearest of several hits is the one seen); null when the ray runs
     *         along the plane
     */
    public static Vector3f hit(Matrix4fc localToClip, float ndcX, float ndcY) {
        Matrix4f clipToLocal = new Matrix4f(localToClip).invert();
        Vector4f near = clipToLocal.transform(new Vector4f(ndcX, ndcY, -1.0F, 1.0F));
        Vector4f far = clipToLocal.transform(new Vector4f(ndcX, ndcY, 1.0F, 1.0F));
        near.div(near.w);
        far.div(far.w);
        float dz = far.z - near.z;
        if (Math.abs(dz) < 1.0E-7F) {
            return null;
        }
        float t = -near.z / dz;
        return new Vector3f(near.x + (far.x - near.x) * t, near.y + (far.y - near.y) * t, t);
    }
}
