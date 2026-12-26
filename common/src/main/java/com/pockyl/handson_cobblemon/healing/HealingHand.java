package com.pockyl.handson_cobblemon.healing;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.touch.PetBody;
import com.pockyl.handson_cobblemon.touch.PetHand;

/**
 * The dealing hand in first person. It comes up from where the game draws the hand (an item held there dips out of view
 * first), held out under the tray, palm up with a ball on it; a flick of the wrist sends each ball, the next one is
 * already in the palm. The arm keeps its size and comes in from the lower right like the game's hand, so the tray stays
 * in view above it. Petting's helpers place it: the game's resting hand, its lag, the world cast into the hand's space.
 */
public final class HealingHand {
    /** The palm this far before the eyes, on the way to the tray. */
    private static final float REACH = 0.72F;
    /** Moved this much to the hand's side and down from that way, so the tray stays clear above the hand. */
    private static final float OFF_SIDE = 0.26F;
    private static final float OFF_DOWN = -0.24F;
    /** Where the arm comes from, in the hand's space: the shoulder below and beside the eyes. */
    private static final Vector3f SHOULDER = new Vector3f(0.42F, -0.62F, 0.12F);
    /** The palm tips this much towards the tray (the ball sits ready to roll off it), more at the flick. */
    private static final float TILT = 0.25F;
    private static final float FLICK_TILT = 0.55F;
    private static final float FLICK_LIFT = 0.035F;
    private static final float FLICK_PUSH = 0.03F;
    /** The hand arcs up a little on its way out rather than sliding. */
    private static final float ARC = 0.05F;
    /** A ball in the palm: its centre this far off the palm and towards the fingers, in blocks. */
    private static final float BALL_UP = 0.04F;
    private static final float BALL_FORWARD = -0.01F;
    /** A ball coming back ends this far inside the palm: the hand hides it as it arrives. */
    private static final float CAUGHT_IN = 0.03F;
    private static final Vector3f UP = new Vector3f(0.0F, 1.0F, 0.0F);

    private static boolean redrawing;

    private HealingHand() {
    }

    /** The player's main hand deals the balls, or makes room for them, whoever draws it. Not a tracked hand (VR). */
    public static boolean deals() {
        Minecraft minecraft = Minecraft.getInstance();
        HealingDeal deal = minecraft.player == null ? null : HealingDeals.ofUser(minecraft.player.getUUID());
        if (deal == null || deal.palm != null) {
            return false;
        }
        float now = HealingDeals.now(HealingDeals.partialTick());
        return deal.up(now) > 0.0F || deal.itemDown(now) > 0.0F;
    }

    /** Draws the main hand dealing in place of the game's; false when the game draws its own. */
    public static boolean render(AbstractClientPlayer player, float partialTick, float swingProgress, float equippedProgress,
                                 PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        Minecraft minecraft = Minecraft.getInstance();
        HealingDeal deal = player == minecraft.player ? HealingDeals.ofUser(player.getUUID()) : null;
        // The balls of a tracked hand (VR) lie in the real one.
        if (deal == null || deal.palm != null || player.isInvisible() || !OtherHands.mayDraw(InteractionHand.MAIN_HAND)) {
            return false;
        }
        float now = HealingDeals.now(partialTick);
        HealingDeals.check(deal, now);
        float up = deal.up(now);
        if (up <= 0.0F) {
            return false;
        }
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        Matrix4f arm = arm(player, deal, now, partialTick, swingProgress, equippedProgress, up);
        Matrix4f lag = PetHand.lag(player, partialTick);
        Matrix4f unlag = lag.invert(new Matrix4f());
        poseStack.pushPose();
        poseStack.mulPose(new Matrix4f(unlag).mul(arm));
        PetHand.drawArm(minecraft, player, right, 0.0F, poseStack, buffer, packedLight);
        poseStack.popPose();
        // The ball in the palm, after the hand: the part of it over the fingers shows, as held things do.
        Vector3f ball = arm.transformPosition(ballOnArm(side(player)));
        poseStack.pushPose();
        poseStack.mulPose(unlag);
        poseStack.translate(ball.x, ball.y, ball.z);
        poseStack.mulPose(view(minecraft, partialTick).toView());
        HealingTray.drawHeld(deal, now, ball.length(), poseStack, buffer, packedLight);
        poseStack.popPose();
        return true;
    }

    /** How far down the item in the main hand is drawn while the bare hand deals; 0 leaves it to the game. */
    public static float itemDown(AbstractClientPlayer player, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        HealingDeal deal = player == minecraft.player ? HealingDeals.ofUser(player.getUUID()) : null;
        return deal == null || !OtherHands.mayDraw(InteractionHand.MAIN_HAND) ? 0.0F : deal.itemDown(HealingDeals.now(partialTick));
    }

    /** The game's hand is being drawn again by this mod with the item lowered: no second look at it. */
    public static boolean redrawing() {
        return redrawing;
    }

    public static void redraw(Runnable draw) {
        redrawing = true;
        try {
            draw.run();
        } finally {
            redrawing = false;
        }
    }

    /** The centre of the ball resting in the palm, in the world, this frame. */
    static Vec3 ballInPalm(Player player, HealingDeal deal, float now, float partialTick, boolean catching) {
        Minecraft minecraft = Minecraft.getInstance();
        float swing = player.swingingArm == InteractionHand.MAIN_HAND ? player.getAttackAnim(partialTick) : 0.0F;
        Matrix4f arm = arm(player, deal, now, partialTick, swing, 0.0F, deal.up(now));
        Vector3f onArm = ballOnArm(side(player));
        if (catching) {
            onArm.x -= side(player) * (BALL_UP + CAUGHT_IN);
        }
        Vector3f inHand = arm.transformPosition(onArm);
        PetHand.View view = view(minecraft, partialTick);
        Vector3f inView = new Vector3f(inHand.x / view.widen(), inHand.y / view.widen(), inHand.z);
        view.toView().conjugate(new Quaternionf()).transform(inView);
        return view.eye().add(inView.x, inView.y, inView.z);
    }

    private static Vector3f ballOnArm(float side) {
        return new Vector3f(side * (PetBody.PALM_SIDE + BALL_UP), PetBody.PALM_DOWN + BALL_FORWARD, 0.0F);
    }

    /** The arm in the hand's space (without the game's lag of the hands), blended from the resting hand by {@code up}. */
    private static Matrix4f arm(Player player, HealingDeal deal, float now, float partialTick, float swingProgress,
                                float equippedProgress, float up) {
        float side = side(player);
        Vector3f palmOnArm = new Vector3f(side * PetBody.PALM_SIDE, PetBody.PALM_DOWN, 0.0F);
        // With an item in the hand the bare hand comes up from below the view, where the item went down.
        Matrix4f rest = PetHand.restingArm(side, swingProgress * (1.0F - up), deal.dip ? 1.0F : equippedProgress);
        Matrix4f out = dealing(view(Minecraft.getInstance(), partialTick), deal, side, deal.flick(now), palmOnArm);
        Vector3f fromPalm = rest.transformPosition(new Vector3f(palmOnArm));
        Vector3f toPalm = out.transformPosition(new Vector3f(palmOnArm));
        Vector3f palm = fromPalm.lerp(toPalm, up).fma(ARC * Mth.sin(up * Mth.PI), UP);
        Quaternionf turn = rest.getNormalizedRotation(new Quaternionf()).slerp(out.getNormalizedRotation(new Quaternionf()), up);
        return new Matrix4f().translation(palm).rotate(turn).translate(palmOnArm.negate(new Vector3f()));
    }

    /** The hand held out under the tray, palm up and tipped towards it, the arm from the shoulder below the view. */
    private static Matrix4f dealing(PetHand.View view, HealingDeal deal, float side, float flick, Vector3f palmOnArm) {
        Vector3f toward = view.hand(HealingTray.center(deal)).normalize();
        Vector3f palm = toward.mul(REACH, new Vector3f()).add(side * OFF_SIDE, OFF_DOWN, 0.0F);
        palm.fma(flick * FLICK_LIFT, UP).fma(flick * FLICK_PUSH, toward);
        Vector3f shoulder = new Vector3f(side * SHOULDER.x, SHOULDER.y, SHOULDER.z);
        Vector3f along = palm.sub(shoulder, new Vector3f()).normalize();
        Vector3f facing = new Vector3f(UP).fma(TILT + flick * FLICK_TILT, toward);
        facing.fma(-facing.dot(along), along).normalize();
        // The arm model's inner face is +x on the right arm and -x on the left one: that face is the palm, turned up.
        Vector3f x = facing.mul(side, new Vector3f());
        Vector3f z = x.cross(along, new Vector3f());
        Matrix3f turn = new Matrix3f(x, along, z);
        return new Matrix4f().translation(palm).mul(new Matrix4f().set(turn)).translate(palmOnArm.negate(new Vector3f()));
    }

    private static PetHand.View view(Minecraft minecraft, float partialTick) {
        Camera camera = minecraft.gameRenderer.getMainCamera();
        return PetHand.View.of(minecraft, camera.getPosition(), camera.rotation(), partialTick);
    }

    private static float side(Player player) {
        return player.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
    }
}
