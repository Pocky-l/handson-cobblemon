package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.item.PokedexItem;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.HandsOnConfig;

import java.util.List;

/**
 * The first-person picture of the Pokedex. In the hand, the game draws Cobblemon's half-open model and its displays get
 * the live Pokedex screen on top, each half's panel on that half's face ({@link #inHand}). Taken up, it starts exactly as
 * in the hand and goes back to exactly that: the hand it is held in carries it to the middle in front of the eyes (that
 * hand holds the device's lower outer corner the whole way, out of view while the device is down); whatever the other
 * hand held goes down out of view, and once the device is up that hand comes up to its other corner. Both hands open it
 * flat. The displays keep the same picture all the way, the panels turning with their halves.
 *
 * <p>Up, it lives in the hands ({@link HeldMotion}): it rises a little past its place as it arrives and settles, the halves
 * stop against the hinge with a small rebound, the hands breathe and drift and calm while the player points, and it trails
 * the body's turning and moving. When the cursor goes somewhere on the displays, the device tilts a touch after it, about
 * the point the cursor is on ({@link CursorLean}), on its way up and down too: that point stays where it is seen, the
 * rest shifts, the portrait against its panel too; the world behind stays still.
 */
public final class HeldPokedexRenderer {
    /** The device's width in blocks when up, the middle of its face below the eyes, its distance, its lean back. */
    private static final float HELD_SIZE = 1.05F;
    private static final float HELD_Y = -0.07F;
    private static final float HELD_Z = -0.76F;
    private static final float HELD_TILT = -6.0F;
    /** The way up bends a little upwards rather than running straight from the hand. */
    private static final float ARC = 0.06F;
    /**
     * The steps of the way, as parts of {@link HeldPokedex#phase()}. The holding hand brings the device up; the other
     * hand's item goes down meanwhile; the other hand comes up only as the device arrives; both open it. Putting it away
     * runs the same steps backwards.
     */
    private static final float MOVE_END = 0.58F;
    private static final float AWAY_END = 0.4F;
    private static final float SECOND_START = 0.37F;
    private static final float SECOND_END = 0.74F;
    private static final float OPEN_START = 0.62F;
    /** The game's own arm place for an item in the hand (first person). */
    private static final float ARM_X = 0.56F;
    private static final float ARM_Y = -0.52F;
    private static final float ARM_Z = -0.72F;
    /**
     * Where the game's map hand is moved from the device's lower outer corner (across, up and out of the face, in the
     * face's own frame) so its fingers hold that corner from below and in front.
     */
    private static final float HAND_ACROSS = -0.26F;
    private static final float HAND_UP = 0.531F;
    private static final float HAND_OUT = 0.14F;
    /** The second hand comes up to its corner from below and a little outside, out of view. */
    private static final float SECOND_DROP = 0.5F;
    private static final float SECOND_SIDE = 0.12F;
    /** The device's lower edge, in the model's pixels from its top edge (its frame runs from 3 to 13). */
    private static final float LOWER_EDGE = 13.0F;
    /** The hinge's dark spine, seen through the gap the halves' frames leave there when the device lies open. */
    private static final float SPINE_HALF_WIDTH = 0.7F;
    private static final float SPINE_HEIGHT = 0.5F;
    private static final float SPINE_TOP = 3.0F;
    private static final float SPINE_BOTTOM = 13.0F;
    /** The body texture's darkest shade, at its texel (8, 11) of 32 in every colour of Pokedex. */
    private static final float SPINE_TEXEL_U = 8.5F / 32.0F;
    private static final float SPINE_TEXEL_V = 11.5F / 32.0F;
    /**
     * The frame over the display above and below the blue: each strip goes on with the texels of the frame row next to the
     * display (rows 1 and 10 of the body texture), column by column as the model maps them: its halves' faces (texel 1 +
     * x on the left, 3 + x on the right), the narrow bars beside the hinge (columns 9 and 10), and the slit at the hinge,
     * where the dark spine shows.
     */
    private static final float FRAME_LIFT = 0.03F;
    private static final float FRAME_TOP_ROW = 1.5F;
    private static final float FRAME_BOTTOM_ROW = 10.5F;
    private static final float[] LEFT_FRAME_X = {DisplayLayout.LEFT_DISPLAY_FROM, 2.0F, 3.0F, 4.0F, 5.0F, 6.0F, 6.996F, 7.586F,
            DisplayLayout.HINGE};
    private static final float[] LEFT_FRAME_COLUMN = {2.5F, 3.5F, 4.5F, 5.5F, 6.5F, 7.5F, 9.5F, -1.0F};
    private static final float[] RIGHT_FRAME_X = {DisplayLayout.HINGE, 8.414F, 9.004F, 10.0F, 11.0F, 12.0F, 13.0F,
            DisplayLayout.RIGHT_DISPLAY_TO};
    private static final float[] RIGHT_FRAME_COLUMN = {-1.0F, 10.5F, 12.5F, 13.5F, 14.5F, 15.5F, 16.5F};
    /** The panels lie a hair above the device's face: on it, without fighting the model's own screen under them. */
    private static final float PANEL_LIFT = 0.02F;
    /** The face of Cobblemon's model is one pixel up from its bottom. */
    private static final float FACE = 1.0F;
    /**
     * As it arrives the device rises past its place and settles back ({@link HeldMotion#settle}): this much higher and nearer
     * the eyes (blocks) and leaning this much further back (degrees) at the most.
     */
    private static final float SETTLE_RISE = 0.02F;
    private static final float SETTLE_NEAR = 0.015F;
    private static final float SETTLE_LEAN = 3.0F;
    /** The halves' rebound off the hinge's stop, in degrees at the most. */
    private static final float HINGE_REBOUND = 1.2F;
    /** The breath and drift come in as the device arrives; the trailing behind the body from the first frame of the way. */
    private static final float LIFE_FROM = 0.62F;
    private static final float TRAIL_END = 0.25F;
    /**
     * How far the Pokemon's portrait stands out of the panel behind it, in the screen's pixels: far more than a real screen
     * would let it, so the hands' breath shows it moving against the panel; never more than {@code PORTRAIT_MOST} pixels
     * off its place. It comes in as the device arrives.
     */
    private static final float PORTRAIT_HEIGHT = 150.0F;
    private static final float PORTRAIT_MOST = 3.0F;
    private static final float PORTRAIT_FROM = 0.4F;
    private static final float PORTRAIT_END = 0.8F;

    private static final HeldMotion MOTION = new HeldMotion();
    private static long lastFrameNanos;

    /** Draws one hand the way the game draws a hand holding a map, in the current pose. */
    @FunctionalInterface
    public interface MapHand {
        void draw(PoseStack poseStack, HumanoidArm side);
    }

    /** Draws a hand with whatever it holds, the way the game draws it, lowered by {@code away}: 0 up, 1 out of view. */
    @FunctionalInterface
    public interface HeldItem {
        void draw(PoseStack poseStack, InteractionHand hand, float away);
    }

    private HeldPokedexRenderer() {
    }

    public static void render(float partialTick, PoseStack poseStack, MultiBufferSource.BufferSource buffer, LocalPlayer player,
                              int packedLight, MapHand hand, HeldItem heldItem) {
        ItemStack stack = HeldPokedex.heldStack();
        PokedexModel.Halves halves = PokedexModel.halves(stack);
        BakedModel model = stack.getItem() instanceof PokedexItem pokedex ? PokedexModel.model(pokedex) : null;
        if (halves == null || model == null) {
            return;
        }

        // The same slight lag behind the view as the game's own hands; on the way up it settles with an overshoot.
        float bobX = Mth.lerp(partialTick, player.xBobO, player.xBob);
        float bobY = Mth.lerp(partialTick, player.yBobO, player.yBob);
        float lagPitch = (player.getViewXRot(partialTick) - bobX) * 0.1F;
        float lagYaw = (player.getViewYRot(partialTick) - bobY) * 0.1F;

        HeldPokedex.frame();
        float phase = HeldPokedex.phase();
        live(player, lagPitch, lagYaw);
        PoseStack still = new PoseStack();
        still.mulPose(poseStack.last().pose());
        // The player's measure of the hands' life: none leaves the game's own lag behind the view.
        float motion = HandsOnConfig.number(HandsOnConfig.POKEDEX_MOTION);
        float trail = HeldPokedex.part(phase, 0.0F, TRAIL_END) * motion;
        poseStack.mulPose(Axis.XP.rotationDegrees(Mth.lerp(trail, lagPitch, MOTION.lagPitch())));
        poseStack.mulPose(Axis.YP.rotationDegrees(Mth.lerp(trail, lagYaw, MOTION.lagYaw())));
        poseStack.translate(MOTION.trailX() * trail, MOTION.trailY() * trail, MOTION.trailZ() * trail);

        float move = HeldPokedex.part(phase, 0.0F, MOVE_END);
        float away = HeldPokedex.part(phase, 0.0F, AWAY_END);
        float second = HeldPokedex.part(phase, SECOND_START, SECOND_END);
        // What plays only on the way up fades out evenly when it is put away before it has finished.
        float wayUp = HeldPokedex.isOpening() ? phase : HeldPokedex.loweredFrom();
        float fade = HeldPokedex.isOpening() ? 1.0F : wayUp > 0.0F ? phase / wayUp : 0.0F;
        float settle = HeldMotion.settle(wayUp) * fade;
        float unfolded = PokedexModel.HALF_OPEN * HeldMotion.unfold(phase, OPEN_START)
                - HINGE_REBOUND * HeldMotion.hingeRebound(wayUp) * fade;
        float halfTurn = PokedexModel.HALF_OPEN - unfolded;
        float life = HeldPokedex.part(phase, LIFE_FROM, 1.0F) * motion;

        InteractionHand heldHand = HeldPokedex.heldHand();
        InteractionHand otherHand = heldHand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        HumanoidArm holding = heldHand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();

        if (away < 1.0F) {
            heldItem.draw(poseStack, otherHand, away);
        }
        Matrix4f device = devicePose(holding, model, move, settle, life, true);
        Matrix4f rest = devicePose(holding, model, 1.0F, 0.0F, 0.0F, false);
        portrait(poseStack, device, rest, HeldPokedex.part(phase, PORTRAIT_FROM, PORTRAIT_END));
        // The cursor's measure for the tilt: the displays as they lie up and still, without the trail behind the view.
        still.mulPose(rest);
        HeldPokedex.restAt(faceToClip(still, 0.0F));
        if (!player.isInvisible()) {
            drawHand(poseStack, hand, device, holding, halfTurn, 0.0F);
            if (second > 0.0F) {
                drawHand(poseStack, hand, device, holding.getOpposite(), halfTurn, 1.0F - second);
            }
        }

        poseStack.pushPose();
        poseStack.mulPose(device);
        VertexConsumer consumer = buffer.getBuffer(Sheets.translucentCullBlockSheet());
        half(poseStack, consumer, halves.left(), unfolded, packedLight);
        half(poseStack, consumer, halves.right(), -unfolded, packedLight);
        spine(poseStack.last(), consumer, halves.body(), packedLight);

        HeldPokedex.drawnAt(faceToClip(poseStack, -halfTurn), faceToClip(poseStack, halfTurn));
        panels(poseStack, buffer, halfTurn);
        frame(poseStack, consumer, halfTurn, halves.body(), packedLight);
        poseStack.popPose();
    }

    /**
     * Feeds the device's life one frame: the time since the last drawn frame, whether the player points, the view's lag and
     * the body's movement in the view's frame.
     */
    private static void live(LocalPlayer player, float lagPitch, float lagYaw) {
        long now = Util.getNanos();
        float seconds = lastFrameNanos == 0L ? -1.0F : (now - lastFrameNanos) / 1.0E9F;
        lastFrameNanos = now;
        Vector3f moved = new Vector3f((float) (player.getX() - player.xo), (float) (player.getY() - player.yo),
                (float) (player.getZ() - player.zo)).mul(20.0F);
        Minecraft.getInstance().gameRenderer.getMainCamera().rotation().conjugate(new Quaternionf()).transform(moved);
        MOTION.update(seconds, HeldPokedex.pointing(), lagPitch, lagYaw, moved.x, moved.y, moved.z);
    }

    /**
     * The portrait's shift against the panel: a thing standing out of the right display is seen moved away from the eye as
     * the device tilts to it, against where it is seen with the device held still in its place ({@code rest}).
     */
    private static void portrait(PoseStack poseStack, Matrix4f device, Matrix4f rest, float weight) {
        Matrix4f now = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(poseStack.last().pose()).mul(device);
        Vector2f seen = sightOnFace(now);
        Vector2f still = sightOnFace(rest);
        HeldPokedex.portraitShift(soft(-PORTRAIT_HEIGHT * (seen.x - still.x)) * weight,
                soft(-PORTRAIT_HEIGHT * (seen.y - still.y)) * weight);
    }

    /**
     * Where the eye is from the middle of the right display, in the device's own frame: across (to the right) and down the
     * face, each per unit out of the face.
     */
    private static Vector2f sightOnFace(Matrix4f deviceToEye) {
        Vector3f middle = deviceToEye.transformPosition(
                new Vector3f((DisplayLayout.HINGE + DisplayLayout.RIGHT_DISPLAY_TO) / 32.0F, FACE / 16.0F, 0.5F));
        Vector3f toEye = new Matrix4f(deviceToEye).invert().transformDirection(middle.negate());
        return new Vector2f(toEye.x / toEye.y, toEye.z / toEye.y);
    }

    private static float soft(float shift) {
        return PORTRAIT_MOST * (float) Math.tanh(shift / PORTRAIT_MOST);
    }

    /**
     * The displays of the Pokedex the game is drawing in a hand, first person: on the model as it lies there, its pose
     * taken the same way the game takes it ({@code poseStack} is the hand's, before the model's own transform).
     */
    public static void inHand(LivingEntity player, ItemStack stack, boolean leftHand, PoseStack poseStack,
                              MultiBufferSource buffer, int packedLight) {
        if (!PokedexDisplay.shows(player, stack)) {
            return;
        }
        BakedModel model = PokedexModel.model((PokedexItem) stack.getItem());
        if (model == null) {
            return;
        }
        poseStack.pushPose();
        model.getTransforms().getTransform(leftHand ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND)
                .apply(leftHand, poseStack);
        poseStack.translate(-0.5F, -0.5F, -0.5F);
        panels(poseStack, buffer, PokedexModel.HALF_OPEN);
        PokedexModel.Halves halves = PokedexModel.halves(stack);
        if (halves != null) {
            frame(poseStack, buffer.getBuffer(Sheets.translucentCullBlockSheet()), PokedexModel.HALF_OPEN, halves.body(), packedLight);
        }
        poseStack.popPose();
    }

    /** Whether Cobblemon's model of this Pokedex is known, so that the device can be drawn here. */
    public static boolean knows(ItemStack stack) {
        return PokedexModel.halves(stack) != null;
    }

    /** The model's own space where the game puts it into a right hand in first person: the pose before it is the hand's. */
    public static void toRightHand(ItemStack stack, PoseStack poseStack) {
        BakedModel model = stack.getItem() instanceof PokedexItem pokedex ? PokedexModel.model(pokedex) : null;
        if (model != null) {
            model.getTransforms().getTransform(ItemDisplayContext.FIRST_PERSON_RIGHT_HAND).apply(false, poseStack);
        }
        poseStack.translate(-0.5F, -0.5F, -0.5F);
    }

    /**
     * The whole device with nothing of the hands or the view, for a tracked hand (VR).
     *
     * @param poseStack the model's own space
     * @param halfTurn  how far each half is turned up from flat, degrees ({@link PokedexModel#HALF_OPEN} as it lies in the hand)
     * @param live      whether its displays show the live screen, else the model's own
     */
    public static void device(PoseStack poseStack, MultiBufferSource buffer, ItemStack stack, float halfTurn, boolean live,
                              int packedLight) {
        PokedexModel.Halves halves = PokedexModel.halves(stack);
        if (halves == null) {
            return;
        }
        float unfolded = PokedexModel.HALF_OPEN - halfTurn;
        VertexConsumer body = buffer.getBuffer(Sheets.translucentCullBlockSheet());
        half(poseStack, body, halves.left(), unfolded, packedLight);
        half(poseStack, body, halves.right(), -unfolded, packedLight);
        if (unfolded > 0.0F) {
            spine(poseStack.last(), body, halves.body(), packedLight);
        }
        if (live) {
            panels(poseStack, buffer, halfTurn);
            frame(poseStack, buffer.getBuffer(Sheets.translucentCullBlockSheet()), halfTurn, halves.body(), packedLight);
        }
    }

    /**
     * One half's display plane, local to clip space, as {@link DisplayRay} takes it: x across and y up the face from its
     * middle (as if the half lay flat), z = 0 on the panel.
     */
    private static Matrix4f faceToClip(PoseStack poseStack, float halfTurn) {
        poseStack.pushPose();
        hinge(poseStack, halfTurn);
        poseStack.translate(0.5F, (FACE + PANEL_LIFT) / 16.0F, 0.5F);
        poseStack.mulPose(Axis.XP.rotationDegrees(-90.0F));
        Matrix4f matrix = new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix())
                .mul(poseStack.last().pose());
        poseStack.popPose();
        return matrix;
    }

    /**
     * The device model's own space on its way from where the game draws it in the hand (the arm place, then the model's
     * first-person transform) to the middle in front of the eyes, its face turned to them; {@code settle} is its rise past
     * that place as it arrives, {@code life} how much the hands' breath and drift move it, {@code lean} whether it tilts
     * after the cursor.
     */
    private static Matrix4f devicePose(HumanoidArm arm, BakedModel model, float move, float settle, float life, boolean lean) {
        boolean left = arm == HumanoidArm.LEFT;
        PoseStack inHand = new PoseStack();
        inHand.translate((left ? -1.0F : 1.0F) * ARM_X, ARM_Y, ARM_Z);
        ItemTransform transform = model.getTransforms().getTransform(
                left ? ItemDisplayContext.FIRST_PERSON_LEFT_HAND : ItemDisplayContext.FIRST_PERSON_RIGHT_HAND);
        transform.apply(left, inHand);
        Matrix4f start = inHand.last().pose();

        Vector3f from = start.getTranslation(new Vector3f());
        Vector3f to = new Vector3f(0.0F, HELD_Y, HELD_Z).mul(HandsOnConfig.number(HandsOnConfig.POKEDEX_DISTANCE));
        Vector3f at = from.lerp(to, move, new Vector3f()).add(0.0F, ARC * Mth.sin(move * Mth.PI), 0.0F)
                .add(MOTION.across() * life, SETTLE_RISE * settle + MOTION.rise() * life, SETTLE_NEAR * settle);
        Quaternionf turn = start.getUnnormalizedRotation(new Quaternionf())
                .slerp(new Quaternionf().rotationX((HELD_TILT + 90.0F) * Mth.DEG_TO_RAD), move);
        Vector3f size = start.getScale(new Vector3f()).lerp(new Vector3f(HELD_SIZE), move);
        // The hands hold the lower edge: the device leans back, rolls and turns about its middle.
        float edge = (LOWER_EDGE / 16.0F - 0.5F) * size.z;
        Matrix4f pose = new Matrix4f().translation(at).rotate(turn)
                .translate(0.0F, 0.0F, edge)
                .rotateX(-(SETTLE_LEAN * settle + MOTION.lean() * life) * Mth.DEG_TO_RAD)
                .rotateY(MOTION.roll() * life * Mth.DEG_TO_RAD)
                .rotateZ(MOTION.turn() * life * Mth.DEG_TO_RAD)
                .translate(0.0F, 0.0F, -edge);
        // In the hand the model turns about its middle; up, about the middle of its face.
        pose.scale(size).translate(-0.5F, Mth.lerp(move, -0.5F, -FACE / 16.0F), -0.5F);
        float cursorTurn = lean ? HeldPokedex.deviceTurn() : 0.0F;
        float cursorLean = lean ? HeldPokedex.deviceLean() : 0.0F;
        if (cursorTurn != 0.0F || cursorLean != 0.0F) {
            // About the point under the cursor: it stays where it is seen, the side the cursor went to goes away from the eye.
            float x = HeldPokedex.pivotX() / 16.0F;
            float y = (FACE + PANEL_LIFT) / 16.0F;
            float z = HeldPokedex.pivotZ() / 16.0F;
            pose.translate(x, y, z).rotateZ(-cursorTurn * Mth.DEG_TO_RAD).rotateX(cursorLean * Mth.DEG_TO_RAD).translate(-x, -y, -z);
        }
        return pose;
    }

    /**
     * One hand holding the lower outer corner of its half of the device from below, as the game's hands hold a map. It
     * goes wherever that corner goes, also while the half turns flat; {@code away} keeps it that far below, out of view.
     */
    private static void drawHand(PoseStack poseStack, MapHand hand, Matrix4f device, HumanoidArm side, float halfTurn,
                                 float away) {
        float sign = side == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        float turn = sign * halfTurn * Mth.DEG_TO_RAD;
        float across = sign * 0.5F;
        float up = FACE / 16.0F;
        Vector3f corner = device.transformPosition(new Vector3f(
                0.5F + across * Mth.cos(turn) - up * Mth.sin(turn),
                across * Mth.sin(turn) + up * Mth.cos(turn),
                LOWER_EDGE / 16.0F));
        Quaternionf face = device.getUnnormalizedRotation(new Quaternionf()).rotateX(-Mth.HALF_PI);
        poseStack.pushPose();
        poseStack.translate(corner.x + sign * SECOND_SIDE * away, corner.y - SECOND_DROP * away, corner.z);
        poseStack.mulPose(face);
        poseStack.translate(sign * HAND_ACROSS, HAND_UP, HAND_OUT);
        poseStack.mulPose(Axis.YP.rotationDegrees(90.0F));
        hand.draw(poseStack, side);
        poseStack.popPose();
    }

    /** One half of the model, turned further about the hinge (its bottom edge in the middle) by {@code degrees}. */
    private static void half(PoseStack poseStack, VertexConsumer consumer, List<BakedQuad> quads, float degrees, int packedLight) {
        poseStack.pushPose();
        hinge(poseStack, degrees);
        PoseStack.Pose pose = poseStack.last();
        for (BakedQuad quad : quads) {
            consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, packedLight, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }

    private static void hinge(PoseStack poseStack, float degrees) {
        poseStack.translate(0.5F, 0.0F, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(degrees));
        poseStack.translate(-0.5F, 0.0F, 0.0F);
    }

    /**
     * A bar along the hinge, below the face, seen through the slits the halves' frames leave at the hinge above and below
     * the displays once the device lies flat: the darkest shade of the device's own body, lit like the device.
     */
    private static void spine(PoseStack.Pose pose, VertexConsumer consumer, TextureAtlasSprite body, int packedLight) {
        float from = (DisplayLayout.HINGE - SPINE_HALF_WIDTH) / 16.0F;
        float to = (DisplayLayout.HINGE + SPINE_HALF_WIDTH) / 16.0F;
        float y = SPINE_HEIGHT / 16.0F;
        float top = SPINE_TOP / 16.0F;
        float bottom = SPINE_BOTTOM / 16.0F;
        float u = body.getU(SPINE_TEXEL_U);
        float v = body.getV(SPINE_TEXEL_V);
        spineVertex(consumer, pose, from, y, top, u, v, packedLight);
        spineVertex(consumer, pose, from, y, bottom, u, v, packedLight);
        spineVertex(consumer, pose, to, y, bottom, u, v, packedLight);
        spineVertex(consumer, pose, to, y, top, u, v, packedLight);
    }

    private static void spineVertex(VertexConsumer consumer, PoseStack.Pose pose, float x, float y, float z, float u, float v,
                                    int packedLight) {
        consumer.addVertex(pose, x, y, z).setColor(1.0F, 1.0F, 1.0F, 1.0F).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY)
                .setLight(packedLight).setNormal(pose, 0.0F, 1.0F, 0.0F);
    }

    /**
     * The two panels of the Pokedex screen on the two halves' displays, each on its half's face as that half is turned
     * ({@code halfTurn} up from flat, the outer edges up); they shine on their own. Each runs to the hinge: where the
     * halves meet at an angle, the faces cross a little inside the fold and each panel goes on under the other half, as
     * the model's own faces do.
     */
    private static void panels(PoseStack poseStack, MultiBufferSource buffer, float halfTurn) {
        if (!DisplayTexture.ready()) {
            return;
        }
        VertexConsumer consumer = buffer.getBuffer(DisplayTexture.renderType());
        poseStack.pushPose();
        hinge(poseStack, -halfTurn);
        panel(consumer, poseStack.last().pose(), DisplayLayout.LEFT_DISPLAY_FROM, DisplayLayout.HINGE,
                DisplayLayout.BLUE_LEFT, DisplayLayout.LEFT_PANEL_END);
        poseStack.popPose();
        poseStack.pushPose();
        hinge(poseStack, halfTurn);
        panel(consumer, poseStack.last().pose(), DisplayLayout.HINGE, DisplayLayout.RIGHT_DISPLAY_TO,
                DisplayLayout.RIGHT_PANEL_START, DisplayLayout.BLUE_RIGHT);
        poseStack.popPose();
    }

    /**
     * One panel on the face (model pixels x across, z from the top edge down), showing the screen's columns
     * {@code screenFrom} to {@code screenTo}; the texture's rows run bottom up.
     */
    private static void panel(VertexConsumer consumer, Matrix4f pose, float fromX, float toX, float screenFrom, float screenTo) {
        float y = (FACE + PANEL_LIFT) / 16.0F;
        float top = DisplayLayout.DISPLAY_TOP / 16.0F;
        float bottom = DisplayLayout.DISPLAY_BOTTOM / 16.0F;
        float u0 = screenFrom / DisplayLayout.SCREEN_WIDTH;
        float u1 = screenTo / DisplayLayout.SCREEN_WIDTH;
        // Below the texture's last row the clamped edge repeats it, the outline colour like the rows above it.
        float vTop = 1.0F - DisplayLayout.SHOWN_TOP / DisplayLayout.SCREEN_HEIGHT;
        float vBottom = 1.0F - DisplayLayout.SHOWN_BOTTOM / DisplayLayout.SCREEN_HEIGHT;
        vertex(consumer, pose, fromX / 16.0F, y, top, u0, vTop);
        vertex(consumer, pose, fromX / 16.0F, y, bottom, u0, vBottom);
        vertex(consumer, pose, toX / 16.0F, y, bottom, u1, vBottom);
        vertex(consumer, pose, toX / 16.0F, y, top, u1, vTop);
    }

    /**
     * The device's frame drawn on over the display's rows above and below the blue, each half turned as its panel: the
     * display is a little taller than the blue, and the frame, not a band of the blue's outline colour, takes the rest.
     */
    private static void frame(PoseStack poseStack, VertexConsumer consumer, float halfTurn, TextureAtlasSprite body,
                              int packedLight) {
        if (!DisplayTexture.ready()) {
            return;
        }
        poseStack.pushPose();
        hinge(poseStack, -halfTurn);
        frameHalf(poseStack.last(), consumer, LEFT_FRAME_X, LEFT_FRAME_COLUMN, body, packedLight);
        poseStack.popPose();
        poseStack.pushPose();
        hinge(poseStack, halfTurn);
        frameHalf(poseStack.last(), consumer, RIGHT_FRAME_X, RIGHT_FRAME_COLUMN, body, packedLight);
        poseStack.popPose();
    }

    private static void frameHalf(PoseStack.Pose pose, VertexConsumer consumer, float[] xs, float[] columns,
                                  TextureAtlasSprite body, int packedLight) {
        float y = (FACE + FRAME_LIFT) / 16.0F;
        for (int i = 0; i < columns.length; i++) {
            float from = xs[i] / 16.0F;
            float to = xs[i + 1] / 16.0F;
            boolean slit = columns[i] < 0.0F;
            float u = body.getU(slit ? SPINE_TEXEL_U : columns[i] / 32.0F);
            float top = body.getV(slit ? SPINE_TEXEL_V : FRAME_TOP_ROW / 32.0F);
            float bottom = body.getV(slit ? SPINE_TEXEL_V : FRAME_BOTTOM_ROW / 32.0F);
            frameStrip(pose, consumer, from, to, y, DisplayLayout.DISPLAY_TOP, DisplayLayout.BLUE_FROM_Z, u, top, packedLight);
            frameStrip(pose, consumer, from, to, y, DisplayLayout.BLUE_TO_Z, DisplayLayout.DISPLAY_BOTTOM, u, bottom, packedLight);
        }
    }

    private static void frameStrip(PoseStack.Pose pose, VertexConsumer consumer, float from, float to, float y, float top,
                                   float bottom, float u, float v, int packedLight) {
        spineVertex(consumer, pose, from, y, top / 16.0F, u, v, packedLight);
        spineVertex(consumer, pose, from, y, bottom / 16.0F, u, v, packedLight);
        spineVertex(consumer, pose, to, y, bottom / 16.0F, u, v, packedLight);
        spineVertex(consumer, pose, to, y, top / 16.0F, u, v, packedLight);
    }

    private static void vertex(VertexConsumer consumer, Matrix4f pose, float x, float y, float z, float u, float v) {
        consumer.addVertex(pose, x, y, z).setColor(1.0F, 1.0F, 1.0F, 1.0F).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
    }
}
