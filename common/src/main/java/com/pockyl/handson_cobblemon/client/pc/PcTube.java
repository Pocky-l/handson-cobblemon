package com.pockyl.handson_cobblemon.client.pc;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;

/**
 * A monitor's picture tube (the PC's, the pasture's), drawn on the monitor node's glass (x across with +x the viewer's left, z up, y towards the
 * viewer). Switched on, a dot glows up, stretches into a line, the line opens into a bright picture, and the brightness
 * settles. Switched off, the picture squeezes into a bright line, the line into a dot, and the dot fades. Every step eases in
 * and out, so the picture never jumps. Under it all lies the glass as the switched-off block shows it, lit as the block is,
 * so nothing changes when the station opens or ends. While on, the glass darkens softly towards its edges.
 */
public final class PcTube {
    /** The glass stays dark while the station's camera comes to the monitor. */
    private static final float DARK_END = 0.12F;
    private static final float DOT_END = 0.30F;
    private static final float LINE_END = 0.50F;
    /** From here the picture is whole: it takes clicks. */
    public static final float OPEN_END = 0.80F;
    private static final float SETTLE_END = 1.40F;
    private static final float SQUEEZE_END = 0.22F;
    private static final float SHRINK_END = 0.42F;
    /** Switched off, the dot is gone by then. */
    public static final float OFF_END = 0.65F;

    private static final float LINE_HALF = 0.05F;
    private static final float GLOW = 0.45F;
    private static final float EDGE = 0.45F;
    private static final int CORE = 0xFFF2FAFF;
    private static final int HALO = 0x00BFE6FF;
    /** A north or south face's light in the world: what the block's own glass shows there. */
    public static final int NORTH_SOUTH_SHADE = 0xFFCCCCCC;
    /** An east or west face's light in the world. */
    public static final int EAST_WEST_SHADE = 0xFF999999;
    private static final float BACKING_Y = 0.0F;
    private static final float PICTURE_Y = 0.02F;
    private static final float OVER_Y = 0.03F;
    private static final float GLOW_Y = 0.04F;

    private final float halfWidth;
    private final float halfHeight;
    private final RenderType glass;
    private final float[] glassUv;
    private final int shade;

    /**
     * A tube whose glass faces north or south in the world.
     *
     * @param halfWidth  half the glass's width, node pixels
     * @param halfHeight half the glass's (and the picture's) height, node pixels
     * @param glass      the texture with the switched-off glass
     * @param glassUv    the glass on it, from its left top to its right bottom: u0, v0, u1, v1 (0 to 1)
     */
    public PcTube(float halfWidth, float halfHeight, ResourceLocation glass, float[] glassUv) {
        this(halfWidth, halfHeight, glass, glassUv, NORTH_SOUTH_SHADE);
    }

    /** @param shade the light the world gives the glass's face ({@link #NORTH_SOUTH_SHADE}, {@link #EAST_WEST_SHADE}) */
    public PcTube(float halfWidth, float halfHeight, ResourceLocation glass, float[] glassUv, int shade) {
        this.halfWidth = halfWidth;
        this.halfHeight = halfHeight;
        this.glass = RenderType.text(glass);
        this.glassUv = glassUv;
        this.shade = shade;
    }

    /**
     * Draws the glass. {@code on} is the seconds since the tube was switched on, {@code off} since it was switched off (negative
     * while it is on); {@code picture} is the picture's render type, or null while it has none yet; {@code light} the block's.
     */
    public void draw(PoseStack poseStack, MultiBufferSource buffers, float on, float off, RenderType picture, int light) {
        Matrix4f pose = poseStack.last().pose();
        glass(buffers.getBuffer(glass), pose, light);
        if (off >= 0.0F) {
            drawOff(buffers, pose, off, picture);
        } else if (on >= 0.0F) {
            drawOn(buffers, pose, on, picture);
        }
    }

    private void drawOn(MultiBufferSource buffers, Matrix4f pose, float t, RenderType picture) {
        if (t < DARK_END) {
            return;
        }
        if (t < DOT_END) {
            float u = smooth(DARK_END, DOT_END, t);
            float size = Mth.lerp(u, 0.01F, 0.08F);
            glow(buffers, pose, size, size, u, GLOW * u);
        } else if (t < LINE_END) {
            float u = smooth(DOT_END, LINE_END, t);
            glow(buffers, pose, Mth.lerp(u, 0.08F, halfWidth), Mth.lerp(u, 0.08F, LINE_HALF), 1.0F, GLOW);
        } else if (t < OPEN_END) {
            float u = smooth(LINE_END, OPEN_END, t);
            float half = Mth.lerp(u, LINE_HALF, halfHeight);
            picture(buffers, pose, picture, half);
            over(buffers, pose, half, Mth.lerp(u, 0.85F, 0.35F));
            glow(buffers, pose, halfWidth, LINE_HALF, 1.0F - u, GLOW * (1.0F - u));
        } else {
            float u = smooth(OPEN_END, SETTLE_END, t);
            picture(buffers, pose, picture, halfHeight);
            if (u < 1.0F) {
                over(buffers, pose, halfHeight, 0.35F * (1.0F - u));
            }
            edges(buffers, pose);
        }
    }

    private void drawOff(MultiBufferSource buffers, Matrix4f pose, float t, RenderType picture) {
        if (t < SQUEEZE_END) {
            float u = smooth(0.0F, SQUEEZE_END, t);
            float half = Mth.lerp(u, halfHeight, LINE_HALF);
            picture(buffers, pose, picture, half);
            over(buffers, pose, half, 0.85F * u);
            glow(buffers, pose, halfWidth, half, 0.0F, GLOW * u);
        } else if (t < SHRINK_END) {
            float u = smooth(SQUEEZE_END, SHRINK_END, t);
            glow(buffers, pose, Mth.lerp(u, halfWidth, 0.08F), LINE_HALF, 1.0F, GLOW);
        } else if (t < OFF_END) {
            float fade = 1.0F - smooth(SHRINK_END, OFF_END, t);
            float size = Mth.lerp(fade, 0.03F, 0.08F);
            glow(buffers, pose, size, size, fade, GLOW * fade);
        }
    }

    /** The picture squeezed to {@code half} of height. */
    private void picture(MultiBufferSource buffers, Matrix4f pose, RenderType type, float half) {
        if (type == null) {
            over(buffers, pose, half, 0.85F);
            return;
        }
        VertexConsumer consumer = buffers.getBuffer(type);
        // The picture's left is on +x; the texture's rows run bottom up.
        float[][] corners = {{halfWidth, half, 0.0F, 1.0F}, {-halfWidth, half, 1.0F, 1.0F}, {-halfWidth, -half, 1.0F, 0.0F},
                {halfWidth, -half, 0.0F, 0.0F}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                consumer.addVertex(pose, c[0], PICTURE_Y, c[1]).setColor(0xFFFFFFFF).setUv(c[2], c[3])
                        .setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }

    /** The switched-off glass, its left on +x as the picture's. */
    private void glass(VertexConsumer consumer, Matrix4f pose, int light) {
        float[][] corners = {{halfWidth, halfHeight, glassUv[0], glassUv[1]}, {-halfWidth, halfHeight, glassUv[2], glassUv[1]},
                {-halfWidth, -halfHeight, glassUv[2], glassUv[3]}, {halfWidth, -halfHeight, glassUv[0], glassUv[3]}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                consumer.addVertex(pose, c[0], BACKING_Y, c[1]).setColor(shade).setUv(c[2], c[3]).setLight(light);
            }
        }
    }

    /** White over the picture. */
    private void over(MultiBufferSource buffers, Matrix4f pose, float half, float alpha) {
        VertexConsumer consumer = buffers.getBuffer(RenderType.textBackground());
        int a = (int) (255 * Mth.clamp(alpha, 0.0F, 1.0F));
        rect(consumer, pose, OVER_Y, -halfWidth, -half, halfWidth, half, a << 24 | 0xF2FAFF);
    }

    /** A bright core {@code w x h} (half sizes) in the middle with a soft halo, kept on the glass. */
    private void glow(MultiBufferSource buffers, Matrix4f pose, float w, float h, float core, float halo) {
        VertexConsumer consumer = buffers.getBuffer(RenderType.textBackground());
        if (halo > 0.003F) {
            int inner = (int) (255 * Mth.clamp(halo, 0.0F, 1.0F)) << 24 | (HALO & 0xFFFFFF);
            float ow = Math.min(halfWidth, w + GLOW);
            float oh = Math.min(halfHeight, h + GLOW);
            frame(consumer, pose, GLOW_Y, w, h, ow, oh, inner, HALO);
        }
        if (core > 0.003F) {
            int a = (int) (255 * Mth.clamp(core, 0.0F, 1.0F));
            rect(consumer, pose, GLOW_Y + 0.005F, -w, -h, w, h, a << 24 | (CORE & 0xFFFFFF));
        }
    }

    /** The glass darkening towards its edges, as a curved tube's picture does. */
    private void edges(MultiBufferSource buffers, Matrix4f pose) {
        VertexConsumer consumer = buffers.getBuffer(RenderType.textBackground());
        frame(consumer, pose, OVER_Y, halfWidth - EDGE, halfHeight - EDGE, halfWidth, halfHeight, 0x00000000, 0x30000000);
    }

    /** The ring between an inner and an outer rectangle (half sizes), its colour running from {@code inner} to {@code outer}. */
    private static void frame(VertexConsumer consumer, Matrix4f pose, float y, float iw, float ih, float ow, float oh, int inner,
                              int outer) {
        float[][] in = {{iw, ih}, {-iw, ih}, {-iw, -ih}, {iw, -ih}};
        float[][] out = {{ow, oh}, {-ow, oh}, {-ow, -oh}, {ow, -oh}};
        for (int i = 0; i < 4; i++) {
            int j = (i + 1) % 4;
            quad(consumer, pose, y, new float[][] {in[i], in[j], out[j], out[i]}, new int[] {inner, inner, outer, outer});
        }
    }

    private static void rect(VertexConsumer consumer, Matrix4f pose, float y, float x0, float z0, float x1, float z1, int argb) {
        quad(consumer, pose, y, new float[][] {{x0, z0}, {x1, z0}, {x1, z1}, {x0, z1}}, new int[] {argb, argb, argb, argb});
    }

    /** A flat quad at height {@code y}, from both sides. */
    private static void quad(VertexConsumer consumer, Matrix4f pose, float y, float[][] corners, int[] colors) {
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                int k = side == 0 ? i : 3 - i;
                consumer.addVertex(pose, corners[k][0], y, corners[k][1]).setColor(colors[k]).setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }

    /** 0 at {@code from}, 1 at {@code to}, easing in and out between. */
    private static float smooth(float from, float to, float t) {
        float u = Mth.clamp((t - from) / (to - from), 0.0F, 1.0F);
        return u * u * (3.0F - 2.0F * u);
    }
}
