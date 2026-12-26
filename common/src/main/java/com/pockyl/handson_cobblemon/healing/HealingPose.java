package com.pockyl.handson_cobblemon.healing;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.vr.SeenHand;
import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

/**
 * The dealing player seen from outside (other players, or the user's own third-person view): the main arm is held out to
 * the tray a little below the straight line, as one offers, not points, and flicks up at each throw; each ball leaves the
 * fist of the model as drawn. The arm comes in and goes back with the same envelope as the first-person hand.
 */
public final class HealingPose {
    private static final float PX = 1.0F / 16.0F;
    /** The player renderer's own scale of the model. */
    private static final float MODEL_SCALE = 0.9375F;
    /** The ball in the fist: this far down the arm from the shoulder's pivot, in the middle of the arm (pixels). */
    private static final float BALL_DOWN = 11.0F;
    private static final float ARM_MIDDLE = 0.75F;
    /** Held this much below the straight line to the tray (radians). */
    private static final float BELOW = 0.12F;
    /** Never higher than this, never lower than that (radians of the arm's pitch, forward is -pi/2). */
    private static final float HIGHEST = -1.95F;
    private static final float LOWEST = -0.45F;
    private static final float WIDEST = 0.9F;
    private static final float FLICK = 0.35F;
    /** A hand point older than this (ticks) is from a frame the model was not drawn in. */
    private static final float FRESH = 0.25F;

    private static Vec3 lastHand;
    private static float lastHandAt = Float.NaN;
    private static Player lastHandOf;

    /** On a tracked hand (VR) a ball lies on top of the arm's end: so far behind the end and over its middle (blocks). */
    private static final double TRACKED_BEHIND = 0.1;
    private static final double TRACKED_OVER = 0.17;

    private HealingPose() {
    }

    /** Called after the player model posed itself for this frame; {@code ageInTicks} is 0 for the first-person hand. */
    public static void apply(PlayerModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!(entity instanceof Player player) || ageInTicks == 0.0F || !posable(player)) {
            return;
        }
        HealingDeal deal = HealingDeals.ofUser(player.getUUID());
        if (deal == null || SeenHands.areTracked(player) || OtherHands.haveBody(player)) {
            return;
        }
        float partialTick = HealingDeals.partialTick();
        float now = HealingDeals.now(partialTick);
        float up = deal.up(now);
        if (up <= 0.0F) {
            return;
        }
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;
        ModelPart arm = right ? model.rightArm : model.leftArm;
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;

        Vec3 feet = feet(player, partialTick);
        Matrix4f body = body(player, partialTick);
        Vector3f shoulder = body.transformPosition(new Vector3f(arm.x * PX, arm.y * PX, arm.z * PX));
        Vec3 toTray = HealingTray.center(deal).subtract(feet.add(shoulder.x, shoulder.y, shoulder.z));
        Vector3f inModel = new Matrix3f(body).invert().transform(new Vector3f((float) toTray.x, (float) toTray.y, (float) toTray.z));
        inModel.normalize();
        // The arm hangs along +y of its part; pitched by a and turned by b it points along (sin a sin b, cos a, sin a cos b).
        float pitch = -(float) Math.acos(Mth.clamp(inModel.y, -1.0F, 1.0F));
        float yaw = (float) Mth.atan2(-inModel.x, -inModel.z);
        pitch = Mth.clamp(pitch + BELOW, HIGHEST, LOWEST) - FLICK * deal.flick(now);
        yaw = Mth.clamp(yaw, -WIDEST, WIDEST);

        arm.xRot = Mth.lerp(up, arm.xRot, pitch);
        arm.yRot = Mth.lerp(up, arm.yRot, yaw);
        arm.zRot = Mth.lerp(up, arm.zRot, 0.0F);
        sleeve.copyFrom(arm);

        Vector3f ball = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot)
                .transform(new Vector3f(-side * ARM_MIDDLE * PX, BALL_DOWN * PX, 0.0F))
                .add(arm.x * PX, arm.y * PX, arm.z * PX);
        body.transformPosition(ball);
        lastHand = feet.add(ball.x, ball.y, ball.z);
        lastHandAt = now;
        lastHandOf = player;
    }

    /** The centre of the ball in the user's fist this frame, in the world. */
    static Vec3 ballInHand(HealingDeal deal, Player player, float now, float partialTick) {
        SeenHand tracked = SeenHands.hand(player, deal.hand, partialTick).orElse(null);
        if (tracked != null) {
            return tracked.at(0.0F, 0.0F, (float) TRACKED_BEHIND).add(0.0, TRACKED_OVER, 0.0);
        }
        if (lastHandOf == player && Math.abs(now - lastHandAt) < FRESH) {
            return lastHand;
        }
        // The model was not drawn this frame (out of view, riding, swimming): a fist held out before the chest.
        Vec3 look = player.getViewVector(partialTick);
        Vec3 sideways = new Vec3(-look.z, 0.0, look.x).normalize();
        float side = player.getMainArm() == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        return player.getEyePosition(partialTick).add(look.scale(0.5)).add(sideways.scale(0.25 * side)).add(0.0, -0.45, 0.0);
    }

    private static boolean posable(Player player) {
        return !player.isPassenger() && (player.getPose() == Pose.STANDING || player.getPose() == Pose.CROUCHING);
    }

    /** The player's feet as the renderer places the model (a crouching player is drawn a little lower). */
    private static Vec3 feet(Player player, float partialTick) {
        Vec3 feet = player.getPosition(partialTick);
        return player.isCrouching() ? feet.add(0.0, player.getScale() * -2.0 * PX, 0.0) : feet;
    }

    /** From the model's space to the world (without the feet): the living renderer's turn, flip and the player's scale. */
    private static Matrix4f body(Player player, float partialTick) {
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        float scale = player.getScale();
        return new Matrix4f()
                .scale(scale)
                .rotateY((180.0F - bodyYaw) * Mth.DEG_TO_RAD)
                .scale(-MODEL_SCALE, -MODEL_SCALE, MODEL_SCALE)
                .translate(0.0F, -1.501F, 0.0F);
    }
}
