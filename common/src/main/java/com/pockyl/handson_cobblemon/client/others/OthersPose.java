package com.pockyl.handson_cobblemon.client.others;

import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import net.minecraft.Util;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.resources.PlayerSkin;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

/**
 * Another player holding the Pokedex up, seen from outside: the hand with the Pokedex brings it up before the chest, the
 * other hand comes to it, both arms forward and a little in, holding the opened device by its sides, its displays tipped
 * to the eyes; the head bows to it a little. The arms follow the look a little, as the device in one's own view follows
 * it, and breathe and bob with the steps together, so the device never parts from the hands. Put away, the same way back.
 */
public final class OthersPose {
    /** The device's size against Cobblemon's in-hand model (one block across): a little wider than the chest opened. */
    static final float SCALE = 0.62F;
    /** Its thickness against its width, as Cobblemon's in-hand model has it. */
    static final float THICKNESS = 0.8F;
    /** How far each half still stands up from flat when opened, as an opened book held in two hands (degrees). */
    static final float OPEN_ANGLE = 8.0F;
    /** The arms' lift forward from hanging (radians), for a look straight ahead. */
    private static final float LIFT = 1.12F;
    /** How much of the look's pitch the arms follow. */
    private static final float FOLLOW_PITCH = 0.45F;
    private static final float PITCH_LIMIT = 0.9F;
    /** From the shoulder to the middle of the palm, along the arm (model pixels). */
    private static final float PALM = 9.0F;
    /** How far the displays are tipped back from upright, towards the eyes (radians). */
    private static final float TILT = 0.62F;
    /**
     * How far the device's middle stands above the palms, up its face (model pixels): the hands hold its lower half, so it
     * shows above them from the front and the side instead of hiding between the arms.
     */
    private static final float RISE = 1.6F;
    /** How much of the way from the look to the device the head turns down. */
    private static final float HEAD_SHARE = 0.3F;
    private static final float BREATH = 0.025F;
    /** A slow turn of the device to and fro while it is read, the head going with it a little (radians). */
    private static final float SWAY = 0.04F;
    private static final float STEP_BOB = 0.07F;

    private static boolean recallKnown = true;

    private OthersPose() {
    }

    /** Called after the player model posed itself for this frame; {@code ageInTicks} is 0 for the first-person hand. */
    public static void apply(PlayerModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!(entity instanceof AbstractClientPlayer player) || ageInTicks == 0.0F) {
            return;
        }
        OthersPokedex.Seen seen = OthersPokedex.of(player);
        if (seen == null) {
            return;
        }
        seen.posed = false;
        if (SeenHands.areTracked(player)) {
            // The VR mod has the arms at the real hands, and the device is drawn at the one that holds it.
            return;
        }
        if (OtherHands.haveBodyInScreen(player)) {
            return;
        }
        float phase = seen.phase(Util.getMillis());
        float allowed = allowed(player);
        if (phase <= 0.0F || allowed <= 0.0F) {
            return;
        }
        float partialTick = Mth.clamp(ageInTicks - player.tickCount, 0.0F, 1.0F);
        HumanoidArm side = seen.offHand ? player.getMainArm().getOpposite() : player.getMainArm();
        float lift = OthersPokedex.part(phase, 0.0F, 0.7F) * allowed;
        float otherHand = OthersPokedex.part(phase, 0.25F, 0.95F) * allowed;
        float bow = OthersPokedex.part(phase, 0.15F, 0.85F) * allowed;

        float sway = SWAY * Mth.sin(ageInTicks * 0.045F) * Mth.sin(ageInTicks * 0.017F + 1.3F);
        float lookYaw = model.head.yRot + sway;
        float lookPitch = model.head.xRot;
        float bob = BREATH * Mth.sin(ageInTicks * 0.067F)
                + STEP_BOB * player.walkAnimation.speed(partialTick) * Mth.cos(player.walkAnimation.position(partialTick) * 1.3324F);
        float pitch = -LIFT + FOLLOW_PITCH * Mth.clamp(lookPitch, -PITCH_LIMIT, PITCH_LIMIT) + bob;
        float palmOut = player.getSkin().model() == PlayerSkin.Model.SLIM ? 0.5F : 1.0F;
        float spread = spread(model.rightArm.x, palmOut, pitch);

        Vector3f right = palm(model.rightArm, pitch, lookYaw - spread, -palmOut);
        Vector3f left = palm(model.leftArm, pitch, lookYaw + spread, palmOut);
        device(seen.device, right, left);

        boolean rightLeads = side == HumanoidArm.RIGHT;
        hold(model.rightArm, rightLeads ? lift : otherHand, pitch, lookYaw - spread);
        hold(model.leftArm, rightLeads ? otherHand : lift, pitch, lookYaw + spread);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);

        Vector3f middle = new Vector3f(right).add(left).mul(0.5F);
        float eyeY = model.head.y - 3.5F;
        float toDevice = (float) Mth.atan2(middle.y - eyeY, model.head.z - middle.z);
        model.head.xRot = Mth.lerp(bow * HEAD_SHARE, lookPitch, toDevice);
        model.head.yRot += 0.5F * sway * bow;
        model.hat.copyFrom(model.head);

        seen.side = side;
        seen.lift = lift;
        seen.otherHand = otherHand;
        seen.open = OthersPokedex.part(phase, 0.45F, 1.0F) * allowed;
        seen.posed = true;
    }

    /**
     * How far the arms turn in so the palms meet the device's sides: solves {@code shoulder + palm offset turned by the
     * spread + the arm's reach sideways = the device's side} for the right arm (the left one mirrors it).
     */
    private static float spread(float shoulderX, float palmOut, float pitch) {
        float reach = PALM * Mth.sin(-pitch);
        float grip = -(halfWidth() - 0.3F) - shoulderX;
        float radius = Mth.sqrt(reach * reach + palmOut * palmOut);
        float offset = (float) Mth.atan2(-palmOut, reach);
        return (float) Math.asin(Mth.clamp(grip / radius, -1.0F, 1.0F)) - offset;
    }

    /** Half the opened device's width (model pixels). */
    static float halfWidth() {
        return 8.0F * SCALE * Mth.cos(OPEN_ANGLE * Mth.DEG_TO_RAD);
    }

    /** The middle of the palm of an arm turned so, in model pixels. */
    private static Vector3f palm(ModelPart arm, float xRot, float yRot, float palmX) {
        Vector3f palm = new Vector3f(palmX, PALM, 0.0F).rotateX(xRot).rotateY(yRot);
        return palm.add(arm.x, arm.y, arm.z);
    }

    private static void hold(ModelPart arm, float weight, float xRot, float yRot) {
        arm.xRot = Mth.lerp(weight, arm.xRot, xRot);
        arm.yRot = Mth.lerp(weight, arm.yRot, yRot);
        arm.zRot = Mth.lerp(weight, arm.zRot, 0.0F);
    }

    /**
     * The device up, between the palms: its middle between them, its width from one to the other, its displays tipped to
     * the eyes. Written as the item is drawn: in model blocks, before the model's own shift by half a block.
     */
    private static void device(Matrix4f into, Vector3f right, Vector3f left) {
        Vector3f across = new Vector3f(left).sub(right).normalize();
        Vector3f up = new Vector3f(0.0F, -1.0F, 0.0F);
        Vector3f toHolder = new Vector3f(up).cross(across).normalize();
        Vector3f face = new Vector3f(toHolder).mul(Mth.cos(TILT)).add(new Vector3f(up).mul(Mth.sin(TILT)));
        Vector3f x = new Vector3f(across).negate();
        Vector3f z = new Vector3f(x).cross(face).normalize();
        face = new Vector3f(z).cross(x).normalize();
        Vector3f middle = new Vector3f(right).add(left).mul(0.5F).sub(new Vector3f(z).mul(RISE)).div(16.0F);
        Matrix4f turn = new Matrix4f(new Matrix3f(x.x, x.y, x.z, face.x, face.y, face.z, z.x, z.y, z.z));
        Vector3f size = new Vector3f(SCALE, SCALE * THICKNESS, SCALE);
        // The model's middle is half a block above its bottom; the device's own middle is half its thickness above it.
        Vector3f lift = turn.transformDirection(new Vector3f(0.0F, 0.5F - 1.0F / 32.0F, 0.0F).mul(size));
        into.identity().translate(middle.add(lift)).mul(turn).scale(size);
    }

    /** 1 when nothing else poses the arms; 0 swimming, sleeping, gliding or using an item; eased out by Cobblemon's recall. */
    private static float allowed(AbstractClientPlayer player) {
        if (player.isSleeping() || player.isFallFlying() || player.isVisuallySwimming() || player.isAutoSpinAttack()
                || player.isUsingItem()) {
            return 0.0F;
        }
        if (recallKnown) {
            try {
                return 1.0F - RecallArmAnimationTracker.INSTANCE.raiseFactor(player.getUUID());
            } catch (LinkageError absent) {
                recallKnown = false;
            }
        }
        return 1.0F;
    }
}
