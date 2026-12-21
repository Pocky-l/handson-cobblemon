package com.pockyl.handson_cobblemon.touch;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import org.joml.Vector3f;

/**
 * Draws a part of the first-person petting arm fading out towards the shoulder: the hand on the Pokemon stays solid, and
 * from the wrist back the arm turns clear, so the arm reaching out no longer walls off the view. The eyes look almost
 * along the arm, so even the forearm alone hid a fifth of the screen: the fade starts at the wrist, not at the elbow.
 * Each face along the arm is cut into slices across it and every slice corner gets the opacity of its place on the arm;
 * the model's own faces, skin texture and normals are kept, so slim and wide arms and every skin look as they do. Only
 * the faces facing the eyes are drawn, so a clear part shows what is behind the arm, never the arm's far side.
 */
final class PetArmFade implements VertexConsumer {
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

    private PetArmFade(PoseStack.Pose pose, VertexConsumer out, float from, float to, float strength) {
        this.pose = pose;
        this.out = out;
        this.from = from / 16.0F;
        this.to = to / 16.0F;
        this.strength = strength;
    }

    /**
     * Draws what of {@code part} lies between {@code from} and {@code to} along the arm (model pixels), posed by
     * {@code pose}; {@code strength} from 0 (solid, the game's own hand) to 1 (faded), so the fade comes and goes with the
     * reach instead of switching on.
     */
    static void draw(ModelPart part, PoseStack.Pose pose, VertexConsumer out, int light, float from, float to, float strength) {
        PetArmFade fade = new PetArmFade(pose, out, from, to, strength);
        part.visit(new PoseStack(), (partPose, path, index, cube) -> cube.compile(partPose, fade, light, OverlayTexture.NO_OVERLAY, -1));
    }

    /** Opacity at a place along the arm, in blocks: eased at both ends of the fade, so it has no visible start or end. */
    private float opacity(float along) {
        float t = Mth.clamp((along * 16.0F - CLEAR_AT) / (SOLID_FROM - CLEAR_AT), 0.0F, 1.0F);
        return 1.0F - strength * (1.0F - t * t * (3.0F - 2.0F * t));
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
