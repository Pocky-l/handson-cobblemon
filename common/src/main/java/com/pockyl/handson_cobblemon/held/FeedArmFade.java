package com.pockyl.handson_cobblemon.held;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Draws a part of the feeding arm fading out towards the shoulder, as the petting hand is drawn: the hand holding the
 * treat stays solid and from the wrist back the arm turns clear, so an arm held out at the Pokemon does not wall off the
 * view. Each face along the arm is cut into slices and every corner gets the opacity of its place; the whole arm can
 * also be faded in as it comes out from under the item the game held.
 */
final class FeedArmFade implements VertexConsumer {
    /** Along the arm, in model pixels: the shoulder's top is at -2, the elbow at 4, the wrist at 6, the fingertips at 10. */
    static final float SOLID_FROM = 6.0F;
    /** Clear from here back to the shoulder. */
    static final float CLEAR_AT = 1.0F;
    /** Slices of the fade: the opacity between two cuts is linear, so the curve shows no steps. */
    private static final int STEPS = 10;

    private final PoseStack.Pose pose;
    private final VertexConsumer out;
    private final float from;
    private final float to;
    private final float strength;
    private final float shown;
    private final float[] x = new float[4];
    private final float[] y = new float[4];
    private final float[] z = new float[4];
    private final float[] u = new float[4];
    private final float[] v = new float[4];
    private final int[] partner = new int[4];
    private final Vector3f normal = new Vector3f();
    private final Vector3f at = new Vector3f();
    private int color = -1;
    private int overlay = OverlayTexture.NO_OVERLAY;
    private int light;
    private int count;

    private FeedArmFade(PoseStack.Pose pose, VertexConsumer out, float from, float to, float strength, float shown) {
        this.pose = pose;
        this.out = out;
        this.from = from / 16.0F;
        this.to = to / 16.0F;
        this.strength = strength;
        this.shown = shown;
    }

    /**
     * Draws what of {@code part} lies between {@code from} and {@code to} along the arm (model pixels), posed by
     * {@code pose}; {@code strength} from 0 (solid) to 1 (faded from the wrist), {@code shown} the opacity of all of it.
     */
    static void draw(ModelPart part, PoseStack.Pose pose, VertexConsumer out, int light, float from, float to, float strength,
                     float shown) {
        FeedArmFade fade = new FeedArmFade(pose, out, from, to, strength, shown);
        part.visit(new PoseStack(), (partPose, path, index, cube) -> cube.compile(partPose, fade, light, OverlayTexture.NO_OVERLAY, -1));
    }

    /** Opacity at a place along the arm, in blocks: eased at both ends of the fade, so it has no visible start or end. */
    private float opacity(float along) {
        float t = Mth.clamp((along * 16.0F - CLEAR_AT) / (SOLID_FROM - CLEAR_AT), 0.0F, 1.0F);
        return shown * (1.0F - strength * (1.0F - t * t * (3.0F - 2.0F * t)));
    }

    @Override
    public void addVertex(float px, float py, float pz, int argb, float pu, float pv, int packedOverlay, int packedLight,
                          float nx, float ny, float nz) {
        x[count] = px;
        y[count] = py;
        z[count] = pz;
        u[count] = pu;
        v[count] = pv;
        color = argb;
        overlay = packedOverlay;
        light = packedLight;
        normal.set(nx, ny, nz);
        next();
    }

    @Override
    public VertexConsumer addVertex(float px, float py, float pz) {
        x[count] = px;
        y[count] = py;
        z[count] = pz;
        return this;
    }

    @Override
    public VertexConsumer setColor(int red, int green, int blue, int alpha) {
        color = alpha << 24 | red << 16 | green << 8 | blue;
        return this;
    }

    @Override
    public VertexConsumer setUv(float pu, float pv) {
        u[count] = pu;
        v[count] = pv;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int pu, int pv) {
        overlay = pu | pv << 16;
        return this;
    }

    @Override
    public VertexConsumer setUv2(int pu, int pv) {
        light = pu | pv << 16;
        return this;
    }

    /** The last element of an entity vertex: the vertex is complete. */
    @Override
    public VertexConsumer setNormal(float nx, float ny, float nz) {
        normal.set(nx, ny, nz);
        next();
        return this;
    }

    private void next() {
        if (++count == 4) {
            count = 0;
            quad();
        }
    }

    private void quad() {
        float low = Math.min(Math.min(y[0], y[1]), Math.min(y[2], y[3]));
        float high = Math.max(Math.max(y[0], y[1]), Math.max(y[2], y[3]));
        Vector3f posed = pose.transformNormal(normal, new Vector3f());
        if (high - low < 1.0E-5F) {
            // A face across the arm: one of its ends.
            if (low >= from && low < to) {
                cap(low, posed);
            }
            return;
        }
        for (int k = 0; k < 4; k++) {
            int next = (k + 1) & 3;
            int previous = (k + 3) & 3;
            partner[k] = Math.abs(y[next] - y[k]) > Math.abs(y[previous] - y[k]) ? next : previous;
        }
        float start = Math.max(low, from);
        float end = Math.min(high, to);
        for (int step = 0; step <= STEPS && start < end; step++) {
            float cut = (CLEAR_AT + step * (SOLID_FROM - CLEAR_AT) / STEPS) / 16.0F;
            if (cut > start && cut < end) {
                slice(start, cut, low, high, posed);
                start = cut;
            }
        }
        if (start < end) {
            slice(start, end, low, high, posed);
        }
    }

    /** One slice of a face along the arm: each corner slides along its edge to the slice's end on its side. */
    private void slice(float bottom, float top, float low, float high, Vector3f posed) {
        if (opacity(bottom) <= 0.0F && opacity(top) <= 0.0F) {
            return;
        }
        float middle = (low + high) * 0.5F;
        for (int k = 0; k < 4; k++) {
            float place = y[k] < middle ? bottom : top;
            int p = partner[k];
            float t = (place - y[k]) / (y[p] - y[k]);
            emit(Mth.lerp(t, x[k], x[p]), place, Mth.lerp(t, z[k], z[p]), Mth.lerp(t, u[k], u[p]), Mth.lerp(t, v[k], v[p]),
                    opacity(place), posed);
        }
    }

    private void cap(float place, Vector3f posed) {
        float alpha = opacity(place);
        if (alpha <= 0.0F) {
            return;
        }
        for (int k = 0; k < 4; k++) {
            emit(x[k], place, z[k], u[k], v[k], alpha, posed);
        }
    }

    private void emit(float px, float py, float pz, float pu, float pv, float alpha, Vector3f posed) {
        pose.pose().transformPosition(px, py, pz, at);
        int argb = Math.round(alpha * (color >>> 24)) << 24 | color & 0xFFFFFF;
        out.addVertex(at.x, at.y, at.z, argb, pu, pv, overlay, light, posed.x, posed.y, posed.z);
    }
}
