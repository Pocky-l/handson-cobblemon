package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A petting player seen from outside, in a stance by the Pokemon's size ({@link PetBody.Stance}): by a small one at the
 * feet it sits down on the ground, legs out in a V round the Pokemon, bends forward and strokes its head, the other
 * hand on its thigh; by a middle one it steps up and bows a little, head tilted, the other hand on its front leg; to a big one
 * or one up high it stands on its toes, leans its cheek in and lays both hands on it, swaying a little. The stance
 * settles and lets go on its own envelope, so the player stays seated across quick clicks; the stroking arm follows the
 * hand's envelope, at its real length with the palm flat on the spot. The whole-model turn is the renderer's
 * ({@link PetReaction}).
 */
public final class PetPose {
    /** The model in pixels: the neck at the top of the body, the shoulder pivots below it, the legs' pivots at the hips. */
    private static final float BODY = 12.0F;
    private static final float NECK_TO_SHOULDER = 2.0F;
    /** How far the head tilts towards the Pokemon (radians) and how far the seated legs part at least and at most. */
    private static final float HEAD_TILT = 0.22F;
    /** Sitting or kneeling, the head bows at most this far (radians). */
    private static final float HEAD_DOWN = 0.45F;
    private static final float MIN_SPREAD = 0.35F;
    private static final float MAX_SPREAD = 0.95F;
    /** Room between a seated leg and the Pokemon between them (blocks). */
    private static final double LEG_ROOM = 0.06;
    /** The slow sway reaching up (radians, radians a tick). */
    private static final float SWAY = 0.035F;
    private static final float SWAY_SPEED = 0.09F;
    /** How far the shoulder comes forward or draws back with the stroke at most (pixels). */
    private static final float SHOULDER_SHIFT = 3.0F;
    /** The game lowers a sneaking player's model this much (pixels): settled, the stance stands on its own. */
    private static final float CROUCH_DROP = 2.0F;

    /**
     * Models posed for a petting player in their last setupAnim. The game never sets the head's and body's roll or their
     * depth itself, and one model draws every player of its skin shape: posed values would stay on the next player
     * drawn, and the head's tilt, added each frame, would turn it upside down.
     */
    private static final Set<PlayerModel<?>> POSED = Collections.newSetFromMap(new WeakHashMap<>());

    private PetPose() {
    }

    /** Called before the player model poses itself: takes off what the last petting pose left that the game keeps. */
    public static void reset(PlayerModel<?> model) {
        if (POSED.remove(model)) {
            model.head.zRot = 0.0F;
            model.head.z = 0.0F;
            model.body.zRot = 0.0F;
            model.body.z = 0.0F;
        }
    }

    /** Called after the player model posed itself for this frame; {@code ageInTicks} is 0 for the first-person hand. */
    public static void apply(PlayerModel<?> model, LivingEntity entity, float ageInTicks) {
        if (!(entity instanceof Player player) || ageInTicks == 0.0F) {
            return;
        }
        PetGesture gesture = Petting.of(player);
        Minecraft minecraft = Minecraft.getInstance();
        if (gesture == null || gesture.isByPalm() || SeenHands.areTracked(player) || OtherHands.haveBody(player) || minecraft.level == null
                || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)) {
            return;
        }
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        float now = Petting.now(partialTick);
        PetFrame frame = PetFrame.of(gesture, pokemon, player, now, partialTick);
        float w = gesture.settled(now);
        float e = frame.contact;
        if (w <= 0.0F && e <= 0.0F) {
            return;
        }
        POSED.add(model);
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;
        PetBody.Stance stance = gesture.stance;
        PetBody body = PetBody.pose(player, partialTick, frame.rest, right, stance, w);
        double scale = player.getScale();
        float yaw = body.baseYaw + body.turn * w;
        // Seated or stepping, the model is a little forward of the player's feet (PetBody.scoot, moved by PetReaction).
        Vec3 feet = player.getPosition(partialTick).add(body.forward.scale(body.scoot));
        float crouch = player.isCrouching() ? 1.0F : 0.0F;
        Parts vanilla = new Parts(model);

        float lean = body.lean * w;
        float risePx = (float) (body.rise * 16.0 / scale);
        ModelPart mainLeg = right ? model.rightLeg : model.leftLeg;
        ModelPart offLeg = right ? model.leftLeg : model.rightLeg;
        float dropPx;
        if (stance == PetBody.Stance.SIT) {
            float pitch = PetBody.sitLeg(w);
            dropPx = PetBody.sitDrop(w);
            float spread = spread(feet, yaw, pokemon, partialTick) * pitch / PetBody.SIT_LEG;
            seat(mainLeg, pitch, side * spread, dropPx, w);
            seat(offLeg, pitch, -side * spread, dropPx, w);
        } else if (stance == PetBody.Stance.KNEEL || body.scoot > 0.0) {
            // Stepped up to it: an easy stride, the leg on the reaching side back (the step is settled in already).
            dropPx = (float) (body.drop * 16.0 / scale);
            stride(mainLeg, offLeg, PetBody.stride(body.scoot, scale), dropPx, w);
        } else {
            dropPx = 0.0F;
            for (ModelPart leg : new ModelPart[]{mainLeg, offLeg}) {
                leg.xRot = Mth.lerp(w, leg.xRot, 0.0F);
                leg.yRot = Mth.lerp(w, leg.yRot, 0.0F);
                leg.zRot = Mth.lerp(w, leg.zRot, 0.0F);
                leg.z = 0.0F;
                leg.y = BODY - risePx;
            }
        }
        bend(model, lean, dropPx - risePx);
        if (crouch > 0.0F) {
            vanilla.blendInto(model, w);
        }
        if (stance == PetBody.Stance.REACH) {
            model.body.zRot += side * SWAY * w * Mth.sin(now * SWAY_SPEED);
        }
        model.head.yRot -= body.turn * w * Mth.DEG_TO_RAD;
        model.head.zRot += side * HEAD_TILT * w;
        if (stance != PetBody.Stance.REACH) {
            // Looking down at it rather than hanging the head over it: the face and the Pokemon stay seen from the side.
            model.head.xRot = Mth.lerp(w, model.head.xRot, Math.min(model.head.xRot, HEAD_DOWN));
        }

        Frame at = new Frame(feet, yaw, scale, CROUCH_DROP * crouch * (1.0F - w));
        ModelPart mainArm = right ? model.rightArm : model.leftArm;
        ModelPart offArm = right ? model.leftArm : model.rightArm;
        // Resting places: the thighs when seated, the front knee when kneeling, the Pokemon's side when reaching up.
        if (stance == PetBody.Stance.SIT) {
            restOn(offArm, at, onLeg(at, offLeg, 7.0F), -side, scale, w);
            restOn(mainArm, at, onLeg(at, mainLeg, 7.0F), side, scale, w);
        } else if (stance == PetBody.Stance.KNEEL) {
            restOn(offArm, at, onLeg(at, offLeg, 6.0F), -side, scale, w);
        } else {
            Vec3 off = PetSpot.beside(pokemon, partialTick, frame.palm, at.right.scale(-side * 0.22).add(0.0, -0.18, 0.0));
            aim(offArm, at, off, PetSpot.outward(pokemon, partialTick, off), -side, scale, w);
        }
        aim(mainArm, at, frame.palm, frame.normal, side, scale, e);

        model.hat.copyFrom(model.head);
        model.jacket.copyFrom(model.body);
        model.rightSleeve.copyFrom(model.rightArm);
        model.leftSleeve.copyFrom(model.leftArm);
        model.rightPants.copyFrom(model.rightLeg);
        model.leftPants.copyFrom(model.leftLeg);
    }

    /**
     * How far apart the seated legs go (radians each): wide enough that a leg passes beside the Pokemon between them,
     * from where the player sits.
     */
    private static float spread(Vec3 feet, float yaw, PokemonEntity pokemon, float partialTick) {
        Vec3 centre = pokemon.getPosition(partialTick);
        float rad = yaw * Mth.DEG_TO_RAD;
        double ahead = (centre.x - feet.x) * -Mth.sin(rad) + (centre.z - feet.z) * Mth.cos(rad);
        double half = pokemon.getBbWidth() * 0.5 + LEG_ROOM;
        // Past its near side, not its middle: the legs must clear the whole of it.
        float wanted = (float) Math.atan2(half, Math.max(ahead - half, 0.1));
        return Mth.clamp(wanted, MIN_SPREAD, MAX_SPREAD);
    }

    /** A seated leg: forward flat on the ground, turned out, its hip at the lowered hips. */
    private static void seat(ModelPart leg, float pitch, float out, float dropPx, float w) {
        leg.xRot = Mth.lerp(w, leg.xRot, 0.0F) + pitch;
        leg.yRot = Mth.lerp(w, leg.yRot, 0.0F) + out;
        leg.zRot = Mth.lerp(w, leg.zRot, 0.0F);
        leg.z = Mth.lerp(w, leg.z, 0.0F);
        leg.y = BODY + dropPx;
    }

    /** The step: the leg on the reaching side back, the other forward, {@code angle} each, both feet on the ground. */
    private static void stride(ModelPart back, ModelPart front, float angle, float dropPx, float w) {
        back.xRot = Mth.lerp(w, back.xRot, angle);
        front.xRot = Mth.lerp(w, front.xRot, -angle);
        for (ModelPart leg : new ModelPart[]{back, front}) {
            leg.yRot = Mth.lerp(w, leg.yRot, 0.0F);
            leg.zRot = Mth.lerp(w, leg.zRot, 0.0F);
            leg.z = Mth.lerp(w, leg.z, 0.0F);
            leg.y = BODY + dropPx;
        }
    }

    /**
     * Bends the body about the hips (the game's own sneak tilts it about the neck and slides it back instead) with the
     * hips {@code dropPx} lower (negative: raised on the toes).
     */
    private static void bend(PlayerModel<?> model, float lean, float dropPx) {
        float cos = Mth.cos(lean);
        float sin = Mth.sin(lean);
        float neckY = BODY * (1.0F - cos) + dropPx;
        float neckZ = -BODY * sin;
        model.body.xRot = lean;
        model.body.y = neckY;
        model.body.z = neckZ;
        model.head.y = neckY;
        model.head.z = neckZ;
        for (ModelPart arm : new ModelPart[]{model.rightArm, model.leftArm}) {
            arm.y = neckY + NECK_TO_SHOULDER * cos;
            arm.z = neckZ + NECK_TO_SHOULDER * sin;
        }
    }

    /** A point on top of a leg, {@code along} pixels from its hip, in the world: where a resting hand lies. */
    private static Vec3 onLeg(Frame at, ModelPart leg, float along) {
        Vector3f down = new Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot).transform(new Vector3f(0.0F, 1.0F, 0.0F));
        Vector3f top = new Quaternionf().rotationZYX(leg.zRot, leg.yRot, leg.xRot).transform(new Vector3f(0.0F, 0.0F, 1.0F));
        // The leg's upper face, two pixels from its axis: after the leg turns forward, its back face looks up.
        Vector3f point = new Vector3f(leg.x, leg.y, leg.z).fma(along, down).fma(2.2F, top.y < 0.0F ? top : top.negate());
        return at.world(point);
    }

    /** Lays a hand flat on a resting place facing up, blended in by {@code w}. */
    private static void restOn(ModelPart arm, Frame at, Vec3 place, float side, double scale, float w) {
        aim(arm, at, place, new Vec3(0.0, 1.0, 0.0), side, scale, w);
    }

    /**
     * Turns the arm so the middle of its palm lies on {@code palm} with the palm (the arm's inner face) flat towards the
     * surface. The model's arm only turns about its pivot, so the angles come from the whole rotation, not from a
     * direction alone, and blend from the arm's current pose by {@code e}. The pivot is taken from the model as drawn.
     */
    private static void aim(ModelPart arm, Frame at, Vec3 palm, Vec3 normal, float side, double scale, float e) {
        if (e <= 0.0F) {
            return;
        }
        Vec3 shoulder = at.world(new Vector3f(arm.x, arm.y, arm.z));
        Vector3f reach = at.toModel(palm.subtract(shoulder));
        if (reach.lengthSquared() < 1.0E-8F) {
            return;
        }
        Vector3f into = at.toModel(normal.scale(-1.0)).normalize();
        Vector3f along = new Vector3f(reach).normalize();
        Vector3f facing = new Vector3f();
        // The palm sits a pixel off the arm's axis on the inner face: aim the axis so the palm, not the axis, lands.
        for (int i = 0; i < 2; i++) {
            facing.set(into).fma(-into.dot(along), along);
            if (facing.lengthSquared() < 1.0E-6F) {
                facing.set(0.0F, 1.0F, 0.0F).fma(-along.y, along);
            }
            facing.normalize();
            along.set(reach).fma((float) (-PetBody.PALM_SIDE * scale), facing).normalize();
        }
        Vector3f x = facing.mul(side, new Vector3f());
        Vector3f z = x.cross(along, new Vector3f());
        Quaternionf aimed = new Matrix3f(x, along, z).getNormalizedRotation(new Quaternionf());
        Quaternionf rest = new Quaternionf().rotationZYX(arm.zRot, arm.yRot, arm.xRot);
        Vector3f angles = new Matrix4f().rotation(rest.slerp(aimed, Math.min(e, 1.0F))).getEulerAnglesZYX(new Vector3f());
        arm.xRot = angles.x;
        arm.yRot = angles.y;
        arm.zRot = angles.z;
        // The body stands for the middle of the stroke: the shoulder comes forward or draws back for the rest of it.
        float shift = Mth.clamp((float) ((reach.length() - PetBody.ARM * scale) * 16.0 / scale), -SHOULDER_SHIFT,
                SHOULDER_SHIFT) * Math.min(e, 1.0F);
        reach.normalize(shift);
        arm.x += reach.x;
        arm.y += reach.y;
        arm.z += reach.z;
    }

    /**
     * The model's space in the world: x to its left, y down, z backwards, in pixels from 24 pixels above the feet, turned
     * to {@code yaw}; {@code sunk} pixels lower where the game still lowers a sneaking model.
     */
    private record Frame(Vec3 feet, Vec3 forward, Vec3 right, double scale, float sunk) {
        Frame(Vec3 feet, float yaw, double scale, float sunk) {
            this(feet, new Vec3(-Mth.sin(yaw * Mth.DEG_TO_RAD), 0.0, Mth.cos(yaw * Mth.DEG_TO_RAD)),
                    new Vec3(-Mth.cos(yaw * Mth.DEG_TO_RAD), 0.0, -Mth.sin(yaw * Mth.DEG_TO_RAD)), scale, sunk);
        }

        Vec3 world(Vector3f px) {
            double unit = scale / 16.0;
            return feet.add(0.0, (24.0 - px.y - sunk) * unit, 0.0).add(right.scale(-px.x * unit))
                    .add(forward.scale(-px.z * unit));
        }

        Vector3f toModel(Vec3 world) {
            return new Vector3f((float) -world.dot(right), (float) -world.y, (float) -world.dot(forward));
        }
    }

    /** The parts' places and turns as the game posed them, to blend from where the game moves them itself (sneaking). */
    private static final class Parts {
        private final float[] values;
        private final ModelPart[] parts;

        Parts(PlayerModel<?> model) {
            parts = new ModelPart[]{model.body, model.head, model.rightArm, model.leftArm, model.rightLeg, model.leftLeg};
            values = new float[parts.length * 6];
            for (int i = 0; i < parts.length; i++) {
                ModelPart part = parts[i];
                int o = i * 6;
                values[o] = part.x;
                values[o + 1] = part.y;
                values[o + 2] = part.z;
                values[o + 3] = part.xRot;
                values[o + 4] = part.yRot;
                values[o + 5] = part.zRot;
            }
        }

        /** The places and the body's tilt go from the game's towards the stance's by {@code w}. */
        void blendInto(PlayerModel<?> model, float w) {
            for (int i = 0; i < parts.length; i++) {
                ModelPart part = parts[i];
                int o = i * 6;
                part.y = Mth.lerp(w, values[o + 1], part.y);
                part.z = Mth.lerp(w, values[o + 2], part.z);
                if (part == model.body) {
                    part.xRot = Mth.lerp(w, values[o + 3], part.xRot);
                }
            }
        }
    }
}
