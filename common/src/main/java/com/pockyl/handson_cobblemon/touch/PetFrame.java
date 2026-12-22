package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/**
 * One moment of a gesture in the world: where the palm is, which way the touched surface faces, and how the Pokemon
 * gives under the hand. The hand and the Pokemon are drawn from the same frame, so the palm stays on the head while
 * the head sinks under it, pushes up after it, sways and hops. Once the hand goes back it leaves from where it was on
 * the Pokemon ({@link PetGesture#leave}): a Pokemon that walks on or turns away is not followed by a hand on its way
 * back.
 *
 * <p>Under a real hand (VR, {@link PetPalm}) the Pokemon gives and leans as that hand moves, not in the rhythm; the two
 * blend into each other.
 */
final class PetFrame {
    /** How far the body sinks under a full press, and how far it pushes up after the lifted hand, as parts of its height. */
    private static final float SQUASH = 0.06F;
    private static final float FOLLOW = 0.45F;
    /** The Pokemon tips its head back into the hand, so its face turns up to the player. */
    private static final float TIP_DEGREES = 9.0F;
    /** It sways slowly from side to side under the hand, one side a stroke, as if rubbing into the palm (degrees). */
    private static final float SWAY_DEGREES = 5.0F;
    /**
     * Under a real hand the touched spot tips back and leans after the palm by this much at most (blocks), whatever the
     * Pokemon's height: more, and the drawn hand on it would be seen to leave the real one.
     */
    private static final double PALM_TIP = 0.02;
    private static final double PALM_LEAN = 0.045;
    /** The palm sinks into the fur on a press and is lifted clear of it on the way back (blocks). */
    private static final double PRESS_DEPTH = 0.012;
    private static final double LIFT = 0.04;
    /**
     * The body follows the stroking hand only this much (0 to 1): it settles where the middle of the stroke is and rocks
     * gently with it, the shoulder takes the rest. A body solved for every palm on the way pumped to and fro each stroke.
     */
    private static final double BODY_FOLLOWS = 0.3;

    final float contact;
    final float strokes;
    final float press;
    final float lift;
    final Vec3 feet;
    /** The Pokemon's give, about its feet, in world axes. */
    final Matrix4f body;
    final Vec3 touch;
    final Vec3 palm;
    /** Where the body settles to reach: the palm with most of the stroke's own movement taken out. */
    final Vec3 rest;
    final Vec3 normal;
    final Vec3 stroke;

    private PetFrame(float contact, float strokes, float press, float lift, Vec3 feet, Matrix4f body, Vec3 touch, Vec3 palm,
                     Vec3 rest, Vec3 normal, Vec3 stroke) {
        this.contact = contact;
        this.strokes = strokes;
        this.press = press;
        this.lift = lift;
        this.feet = feet;
        this.body = body;
        this.touch = touch;
        this.palm = palm;
        this.rest = rest;
        this.normal = normal;
        this.stroke = stroke;
    }

    static PetFrame of(PetGesture gesture, PokemonEntity pokemon, Entity actor, float now, float partialTick) {
        float contact = gesture.contact(now);
        float strokes = gesture.strokes(now);
        float share = gesture.palmShare(now);
        float press = PetGesture.press(strokes);
        float lift = PetGesture.lift(strokes);
        if (share > 0.0F) {
            press = Mth.lerp(share, press, gesture.palm.press());
            lift = Mth.lerp(share, lift, gesture.palm.lift());
        }
        Vec3 eye = actor.getEyePosition(partialTick);
        Vec3 feet = pokemon.getPosition(partialTick);
        PetSpot.Surface surface = gesture.spot.surface(pokemon, partialTick);
        Vec3 point = surface.point();

        // Small Pokemon give the most; a big body barely moves under a hand.
        float size = size(pokemon);
        float give = contact * size * (press - FOLLOW * lift) * (gesture.spot.onHead ? 1.0F : 0.5F);
        Matrix4f hop = PetReaction.hopPose(pokemon, now);
        Matrix4f body = hop != null ? hop : new Matrix4f();
        double up = Math.max(point.y - feet.y, 0.3);
        Vec3 away = new Vec3(feet.x - eye.x, 0.0, feet.z - eye.z);
        if (away.lengthSqr() > 1.0E-6) {
            Vec3 along = away.normalize();
            if (gesture.spot.onHead) {
                Vec3 axis = new Vec3(0.0, 1.0, 0.0).cross(along);
                float tip = Mth.lerp(share, size * TIP_DEGREES * Mth.DEG_TO_RAD, (float) (PALM_TIP / up));
                body.rotate(contact * tip, (float) axis.x, (float) axis.y, (float) axis.z);
            }
            if (strokes > 0.0F && share < 1.0F) {
                float most = (1.0F - share) * contact * size * SWAY_DEGREES * (gesture.spot.onHead ? 1.0F : 0.5F);
                float sway = most * Mth.sin(Mth.PI * strokes);
                body.rotate(sway * Mth.DEG_TO_RAD, (float) along.x, 0.0F, (float) along.z);
            }
        }
        if (share > 0.0F) {
            Vec3 lean = gesture.palm.lean();
            double far = lean.length();
            if (far > 1.0E-4) {
                body.rotate((float) (share * contact * far * PALM_LEAN / up), (float) (lean.z / far), 0.0F, (float) (-lean.x / far));
            }
        }
        body.scale(1.0F + SQUASH * give * 0.5F, 1.0F - SQUASH * give, 1.0F + SQUASH * give * 0.5F);

        Vec3 touch = moved(body, feet, point);
        // The surface turns with the body's give: the normal and the stroke as the drawn Pokemon has them.
        Vec3 normal = moved(body, feet, point.add(surface.normal())).subtract(touch).normalize();
        Vec3 stroke = moved(body, feet, point.add(surface.stroke())).subtract(touch).normalize();
        double slid = surface.start() + PetGesture.slide(strokes) * surface.length();
        Vec3 palm = touch.add(stroke.scale(slid)).add(normal.scale(LIFT * lift - PRESS_DEPTH * press));
        Vec3 middle = touch.add(stroke.scale(surface.start() + 0.5 * surface.length()));
        Vec3 still = middle.subtract(palm).scale((1.0 - BODY_FOLLOWS) * (1.0 - share));
        if (share > 0.0F) {
            Vec3 fur = feet.add(gesture.palm.fur());
            Vec3 under = moved(body, feet, fur);
            normal = normal.lerp(moved(body, feet, fur.add(gesture.palm.normal())).subtract(under), share).normalize();
            palm = palm.lerp(under, share);
        }
        Vec3[] at = gesture.comeBack(palm, normal, now);
        if (!gesture.isReaching()) {
            // On its way back the hand leaves from where it was: the Pokemon may walk on, turn or hop under it.
            at = gesture.leave(at[0], at[1]);
        }
        palm = at[0];
        normal = at[1];
        return new PetFrame(contact, strokes, press, lift, feet, body, touch, palm, palm.add(still), normal, stroke);
    }

    /** Where a point of the Pokemon at rest is drawn in this frame. */
    Vec3 drawn(Vec3 point) {
        return moved(body, feet, point);
    }

    /** A point of the Pokemon moved by its give about the feet. */
    private static Vec3 moved(Matrix4f body, Vec3 feet, Vec3 point) {
        Vector3f moved = body.transformPosition(new Vector3f((float) (point.x - feet.x), (float) (point.y - feet.y),
                (float) (point.z - feet.z)));
        return feet.add(moved.x, moved.y, moved.z);
    }

    /** 1 for a Pokemon up to about a block tall, less for bigger ones: how much the body answers a hand. */
    static float size(PokemonEntity pokemon) {
        return Mth.clamp(1.2F / Math.max(pokemon.getBbHeight(), 0.3F), 0.3F, 1.0F);
    }
}
