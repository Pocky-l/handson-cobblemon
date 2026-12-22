package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.HeldPokedex;

/**
 * Where a hand working a glass is drawn (VR): just under the place its finger touches, so that this place is seen (the drawn arm is
 * as thick as a palm is wide), and no further than the glass however deep the real one is. All in metres of the player's.
 */
final class VrUnderTouch {
    /** The drawn hand goes under its touch from this near the glass, and is all there at the second (metres). */
    private static final float FROM = 0.11F;
    private static final float AT = 0.025F;
    /** Past the glass's edges by this much it is drawn where it is, metres. */
    private static final float EDGE = 0.05F;
    /** The top of the drawn hand stays this far under the touch, metres: about half of what is touched. */
    private static final float GAP = 0.015F;
    /** On a glass looked along (a lectern's page) the hand goes this much further down at most, so as not to stand before its touch. */
    private static final float ASIDE = 0.07F;
    /** The drawn hand takes its place evened out over about this long, and comes back to the real one over the second (seconds). */
    private static final float PLACE_SMOOTH = 0.015F;
    private static final float BACK_SMOOTH = 0.05F;

    /** Of the drawn hand from the real one, turned as the world is. */
    private final Vector3f offset = new Vector3f();

    /**
     * How much of the way under its touch the hand is, 0 to 1.
     *
     * @param before how far before the glass its tip is, negative behind it
     * @param beside how far past the glass's edges, 0 over it
     */
    static float share(float before, float beside) {
        return HeldPokedex.part(1.0F - (before - AT) / (FROM - AT), 0.0F, 1.0F) * (1.0F - Mth.clamp(beside / EDGE, 0.0F, 1.0F));
    }

    /**
     * From the hand's real place to the one under its touch, in the world, for a glass looked at straight.
     *
     * @param out the way out of the glass there, unit length
     * @param up  the way to the glass's top edge, unit length
     */
    static Vector3f below(WorldHand hand, float before, float share, Vector3f out, Vector3f up) {
        return below(hand, before, share, out, up, 0.0F);
    }

    /** How far up the glass the eye's line runs for each step it comes nearer to it, 0 when it does not run up at all. */
    static float slant(Vector3f sight, Vector3f out, Vector3f up) {
        return Math.max(sight.dot(up), 0.0F) / Math.max(-sight.dot(out), 0.1F);
    }

    /** The same for a glass looked at along {@link #slant}. */
    static Vector3f below(WorldHand hand, float before, float share, Vector3f out, Vector3f up, float slant) {
        Vector3f side = new Quaternionf(hand.rotation()).transform(new Vector3f(1.0F, 0.0F, 0.0F));
        Vector3f back = new Quaternionf(hand.rotation()).transform(new Vector3f(0.0F, 1.0F, 0.0F));
        float deep = VrGrip.HALF_ARM * (Math.abs(side.dot(out)) + Math.abs(back.dot(out)));
        float high = VrGrip.HALF_ARM * (Math.abs(side.dot(up)) + Math.abs(back.dot(up)));
        // The hand is as thick as two of these over the glass: what lies behind its top on the eye's line is hidden.
        float aside = Math.min(2.0F * deep * slant, ASIDE);
        return new Vector3f().fma(Math.max(-before, 0.0F) + deep * share, out).fma(-(high + GAP + aside) * share, up);
    }

    /** This frame's place: {@code wanted} off the real one, taken up fast while {@code there}, or on the way back to none. */
    void draw(WorldHand hand, Vector3f wanted, boolean there, float seconds) {
        offset.lerp(wanted, 1.0F - (float) Math.exp(-seconds / (there ? PLACE_SMOOTH : BACK_SMOOTH)));
        if (offset.lengthSquared() > 1.0E-6F) {
            WorldHands.placeHand(hand.hand(), hand.position().add(new Vec3(offset).scale(WorldHands.scale())));
        }
    }

    void reset() {
        offset.zero();
    }
}
