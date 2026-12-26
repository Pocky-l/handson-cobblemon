package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

/**
 * A player giving by hand seen from outside (the player's own body in third person): the arm with the item is held out
 * where the hand holds it for the Pokemon, the body bending down to a low one as the game's crouch bends it; tossing, the
 * arm is held low before the body, then swings up towards the Pokemon at the release. The feet stay where they are.
 */
public final class FeedPose {
    /** The player model's scale and its offset in the renderer (blocks), to cast a place in the world into model pixels. */
    private static final float MODEL_SCALE = 0.9375F;
    private static final float MODEL_DROP = 1.501F;
    /** The standing shoulder above the feet, and how far below it a palm starts to bend the body (blocks). */
    private static final double SHOULDER = 1.29;
    private static final double BEND_FROM = 0.45;
    private static final double BEND_SPAN = 0.35;

    private FeedPose() {
    }

    /** Called after the player model posed itself for this frame; {@code ageInTicks} is 0 for the first-person hand. */
    public static void apply(PlayerModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!(entity instanceof Player player) || ageInTicks == 0.0F) {
            return;
        }
        FeedGesture gesture = Feeding.of(player);
        Minecraft minecraft = Minecraft.getInstance();
        if (gesture == null || SeenHands.areTracked(player) || OtherHands.haveBody(player) || minecraft.level == null
                || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)) {
            return;
        }
        float partialTick = Mth.clamp(ageInTicks - player.tickCount, 0.0F, 1.0F);
        float now = gesture.time(Feeding.now(partialTick));
        float e = gesture.contact(now);
        if (e <= 0.0F) {
            return;
        }
        FeedSpot.Spot spot = FeedSpot.of(pokemon, player, partialTick);
        boolean right = (gesture.hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        Vec3 target;
        if (gesture.toss) {
            // Low before the body, then up at the mouth as the treat leaves.
            Vec3 feet = player.getPosition(partialTick);
            Vec3 low = feet.add(spot.toward().scale(-0.6)).add(0.0, 0.75, 0.0);
            target = low.lerp(spot.mouth(), release(gesture, now));
        } else {
            target = spot.hold(gesture.kind, right ? 1.0F : -1.0F);
            if (gesture.kind.pressed()) {
                target = target.add(spot.toward().scale(-FeedSpot.HOVER * gesture.press(now)));
            }
        }
        if (!gesture.toss && !player.isCrouching()) {
            double below = player.getPosition(partialTick).y + SHOULDER - target.y;
            bend(model, e * (float) Mth.clamp((below - BEND_FROM) / BEND_SPAN, 0.0, 1.0));
        }
        ModelPart arm = right ? model.rightArm : model.leftArm;
        Vector3f local = toModel(player, partialTick, target);
        Vector3f along = local.sub(arm.x, arm.y, arm.z).normalize();
        float pitch = (float) -Math.acos(Mth.clamp(along.y, -1.0F, 1.0F));
        float yaw = (float) Mth.atan2(-along.x, -along.z);
        arm.xRot = Mth.lerp(e, arm.xRot, pitch);
        arm.yRot = Mth.lerp(e, arm.yRot, yaw);
        arm.zRot = Mth.lerp(e, arm.zRot, 0.0F);
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;
        sleeve.copyFrom(arm);
    }

    /** The game's crouch, {@code amount} of it: the body tips forward from the neck, the shoulders and head come down. */
    private static void bend(PlayerModel<?> model, float amount) {
        if (amount <= 0.0F) {
            return;
        }
        model.body.xRot += 0.5F * amount;
        model.body.y += 3.2F * amount;
        model.head.y += 4.2F * amount;
        model.rightArm.y += 3.2F * amount;
        model.leftArm.y += 3.2F * amount;
        model.rightArm.xRot += 0.4F * amount;
        model.leftArm.xRot += 0.4F * amount;
        model.rightLeg.z += 4.0F * amount;
        model.leftLeg.z += 4.0F * amount;
        model.rightLeg.y += 0.2F * amount;
        model.leftLeg.y += 0.2F * amount;
        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftPants.copyFrom(model.leftLeg);
        model.rightPants.copyFrom(model.rightLeg);
    }

    /** The swing of a release: 0 holding, 1 at its height. */
    private static float release(FeedGesture gesture, float now) {
        float swing = 0.0F;
        for (FeedGesture.Serving serving : gesture.servings) {
            if (serving.isScheduled()) {
                float t = (now - serving.firstBite + 1.0F) / (FeedGesture.FOLLOW_TICKS + 3.0F);
                if (t > 0.0F && t < 1.0F) {
                    swing = Math.max(swing, Mth.sin(t * Mth.PI));
                }
            }
        }
        return swing;
    }

    /** A place in the world in the player model's pixels (x to the model's left, y down, z backwards). */
    private static Vector3f toModel(Player player, float partialTick, Vec3 world) {
        Vec3 feet = player.getPosition(partialTick);
        float bodyYaw = Mth.rotLerp(partialTick, player.yBodyRotO, player.yBodyRot);
        Vector3f offset = new Vector3f((float) (world.x - feet.x), (float) (world.y - feet.y), (float) (world.z - feet.z));
        // Undo the renderer: the turn by (180 - body yaw), the flip of x and y, the scale and the drop.
        offset.rotateY(-(180.0F - bodyYaw) * Mth.DEG_TO_RAD);
        offset.mul(-1.0F, -1.0F, 1.0F).div(MODEL_SCALE);
        offset.add(0.0F, MODEL_DROP, 0.0F);
        return offset.mul(16.0F);
    }
}
