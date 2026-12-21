package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector2f;

/**
 * The Pokedex lying open on Cobblemon's lectern, at its station: the Pokedex screen the server opened for the lectern is
 * drawn into the held Pokedex's display texture ({@link DisplayTexture}) and shown on the lying device's own two screens,
 * its blue cut along its outline and the device's frame drawn on above and below it, as in the hand.
 *
 * <p>Model pixels are those of Cobblemon's flat Pokedex model, which the lectern draws lying open: x 0 to 16 across (the
 * hinge at 8), z 0 to 16 from the page's top edge down, its face at y 1. The lectern draws it with the item's ground
 * transform, 0.75 of its size across and along; the station's node lies on the face's middle, so its pixels are the
 * model's times that scale, about (8, 8).
 */
public final class LecternDisplay {
    /** The ground transform's scale across and along the face. */
    public static final float GROUND_SCALE = 0.75F;
    /** The panels and the frame over them lie a hair above the face, in the node's pixels. */
    private static final float PANEL_LIFT = 0.02F;
    private static final float FRAME_LIFT = 0.03F;
    /**
     * The frame drawn over the display's rows above and below the blue: the texels of the body texture's frame row next to
     * the display (rows 1 and 10), column by column as the flat model maps them: texel 1 + x on the left half, 3 + x on the
     * right, and the bars along the hinge (columns 9 and 10), which the model draws over its halves' faces there.
     */
    private static final float FRAME_TOP_ROW = 1.5F;
    private static final float FRAME_BOTTOM_ROW = 10.5F;
    private static final float[] LEFT_FRAME_X = {DisplayLayout.LEFT_DISPLAY_FROM, 2.0F, 3.0F, 4.0F, 5.0F, 6.0F, 7.0F,
            DisplayLayout.HINGE};
    private static final float[] LEFT_FRAME_COLUMN = {2.5F, 3.5F, 4.5F, 5.5F, 6.5F, 7.5F, 9.5F};
    private static final float[] RIGHT_FRAME_X = {DisplayLayout.HINGE, 9.0F, 10.0F, 11.0F, 12.0F, 13.0F,
            DisplayLayout.RIGHT_DISPLAY_TO};
    private static final float[] RIGHT_FRAME_COLUMN = {10.5F, 12.5F, 13.5F, 14.5F, 15.5F, 16.5F};

    private static PokedexGUI screen;
    private static boolean drawn;
    private static double mouseX = -1.0;
    private static double mouseY = -1.0;

    private LecternDisplay() {
    }

    /** Lays the screen out at the texture's corner, as in the hand, and shows it on the lectern from the next frame. */
    public static PokedexGUI show(PokedexGUI made) {
        made.init(Minecraft.getInstance(), DisplayLayout.SCREEN_WIDTH, DisplayLayout.SCREEN_HEIGHT);
        screen = made;
        drawn = false;
        mouseX = -1.0;
        mouseY = -1.0;
        return made;
    }

    /** The displays go dark; the screen is let go without its {@code removed} (the station ends what it opened). */
    public static void hide(PokedexGUI shown) {
        if (screen == shown) {
            screen = null;
            drawn = false;
        }
    }

    /** The world was left: the displays go dark (the station was dropped without being closed). */
    public static void forget() {
        screen = null;
        drawn = false;
    }

    /** True once a picture of the shown screen is in the texture. */
    public static boolean ready() {
        return screen != null && drawn && DisplayTexture.ready();
    }

    /** The cursor on the screen in its GUI pixels, or off it (any negative). */
    public static void pointAt(double x, double y) {
        mouseX = x;
        mouseY = y;
    }

    /** Where the cursor is on the screen, GUI pixels (negative off it): for local checks. */
    public static double[] cursor() {
        return new double[] {mouseX, mouseY};
    }

    /**
     * Called before each frame is drawn: the lectern's screen into the display texture. At the station the game's screen is
     * the station's, so the held Pokedex draws nothing into it meanwhile.
     */
    public static void beforeFrame(float partialTick) {
        if (screen == null || Minecraft.getInstance().player == null) {
            return;
        }
        int x = mouseX < 0.0 ? -10000 : Mth.floor(mouseX);
        int y = mouseY < 0.0 ? -10000 : Mth.floor(mouseY);
        DisplayTexture.draw(screen, x, y, partialTick);
        drawn = true;
    }

    /**
     * The screen's pixel under a point of the face given in the node's pixels, or null off the displays. Both halves lie
     * flat on the lectern, so one plane holds them.
     */
    public static Vector2f toScreen(float nodeX, float nodeZ) {
        float x = nodeX / GROUND_SCALE + DisplayLayout.HINGE;
        float z = nodeZ / GROUND_SCALE + DisplayLayout.HINGE;
        boolean left = x < DisplayLayout.HINGE;
        return DisplayLayout.onDisplay(left, x, z) ? DisplayLayout.toScreen(left, x, z) : null;
    }

    /** Half of the displays' extent across and along the face, in the node's pixels: for the node's collider. */
    public static float halfWidth() {
        return (DisplayLayout.RIGHT_DISPLAY_TO - DisplayLayout.HINGE) * GROUND_SCALE;
    }

    /**
     * Draws the displays at the node (its origin on the face's middle, its y the face's normal): the two panels lit by
     * themselves at {@code shade} (0 dark, 1 lit), and the device's frame over the rows above and below the blue, lit as
     * the lectern is.
     */
    public static void paint(PoseStack poseStack, MultiBufferSource buffers, int light, float shade, ItemStack pokedex) {
        if (!ready()) {
            return;
        }
        poseStack.pushPose();
        poseStack.scale(GROUND_SCALE, 1.0F, GROUND_SCALE);
        poseStack.translate(-DisplayLayout.HINGE, 0.0F, -DisplayLayout.HINGE);
        int grey = Mth.clamp((int) (255 * shade), 0, 255);
        int color = 0xFF000000 | grey << 16 | grey << 8 | grey;
        VertexConsumer picture = buffers.getBuffer(DisplayTexture.renderType());
        Matrix4f pose = poseStack.last().pose();
        panel(picture, pose, DisplayLayout.LEFT_DISPLAY_FROM, DisplayLayout.HINGE, DisplayLayout.BLUE_LEFT,
                DisplayLayout.LEFT_PANEL_END, color);
        panel(picture, pose, DisplayLayout.HINGE, DisplayLayout.RIGHT_DISPLAY_TO, DisplayLayout.RIGHT_PANEL_START,
                DisplayLayout.BLUE_RIGHT, color);
        PokedexModel.Halves halves = PokedexModel.halves(pokedex);
        if (halves != null) {
            VertexConsumer body = buffers.getBuffer(Sheets.translucentCullBlockSheet());
            frame(poseStack.last(), body, LEFT_FRAME_X, LEFT_FRAME_COLUMN, halves.body(), light);
            frame(poseStack.last(), body, RIGHT_FRAME_X, RIGHT_FRAME_COLUMN, halves.body(), light);
        }
        poseStack.popPose();
    }

    /** One panel from {@code fromX} to {@code toX}, showing the screen's columns {@code screenFrom} to {@code screenTo}. */
    private static void panel(VertexConsumer consumer, Matrix4f pose, float fromX, float toX, float screenFrom, float screenTo,
                              int color) {
        float u0 = screenFrom / DisplayLayout.SCREEN_WIDTH;
        float u1 = screenTo / DisplayLayout.SCREEN_WIDTH;
        // The texture's rows run bottom up.
        float vTop = 1.0F - DisplayLayout.SHOWN_TOP / DisplayLayout.SCREEN_HEIGHT;
        float vBottom = 1.0F - DisplayLayout.SHOWN_BOTTOM / DisplayLayout.SCREEN_HEIGHT;
        float[][] corners = {
                {fromX, DisplayLayout.DISPLAY_TOP, u0, vTop},
                {fromX, DisplayLayout.DISPLAY_BOTTOM, u0, vBottom},
                {toX, DisplayLayout.DISPLAY_BOTTOM, u1, vBottom},
                {toX, DisplayLayout.DISPLAY_TOP, u1, vTop}};
        for (int side = 0; side < 2; side++) {
            for (int i = 0; i < 4; i++) {
                float[] c = corners[side == 0 ? i : 3 - i];
                consumer.addVertex(pose, c[0], PANEL_LIFT, c[1]).setColor(color).setUv(c[2], c[3])
                        .setLight(LightTexture.FULL_BRIGHT);
            }
        }
    }

    private static void frame(PoseStack.Pose pose, VertexConsumer consumer, float[] xs, float[] columns, TextureAtlasSprite body,
                              int light) {
        float top = body.getV(FRAME_TOP_ROW / 32.0F);
        float bottom = body.getV(FRAME_BOTTOM_ROW / 32.0F);
        for (int i = 0; i < columns.length; i++) {
            float u = body.getU(columns[i] / 32.0F);
            strip(pose, consumer, xs[i], xs[i + 1], DisplayLayout.DISPLAY_TOP, DisplayLayout.BLUE_FROM_Z, u, top, light);
            strip(pose, consumer, xs[i], xs[i + 1], DisplayLayout.BLUE_TO_Z, DisplayLayout.DISPLAY_BOTTOM, u, bottom, light);
        }
    }

    private static void strip(PoseStack.Pose pose, VertexConsumer consumer, float fromX, float toX, float top, float bottom,
                              float u, float v, int light) {
        stripVertex(pose, consumer, fromX, top, u, v, light);
        stripVertex(pose, consumer, fromX, bottom, u, v, light);
        stripVertex(pose, consumer, toX, bottom, u, v, light);
        stripVertex(pose, consumer, toX, top, u, v, light);
    }

    private static void stripVertex(PoseStack.Pose pose, VertexConsumer consumer, float x, float z, float u, float v, int light) {
        consumer.addVertex(pose, x, FRAME_LIFT, z).setColor(1.0F, 1.0F, 1.0F, 1.0F).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }
}
