package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.DisplayLayout;
import com.pockyl.handson_cobblemon.client.HeldPokedex;

/**
 * The free hand at the open Pokedex (VR): its tip taps and drags on the glass, or, from a little further off, its grip taps
 * where it points. Both displays are one face to it ({@link VrGlass}), so a finger may go over the seam. Nothing is drawn for
 * it but the hand itself: near the glass it is drawn just under the place it touches, so that this place is seen, and it goes
 * no further than the glass however deep the real one is.
 */
final class VrPokedexFinger {
    /** A grip taps where the hand points from up to this far (metres of the player's). */
    private static final float POINT_REACH = 0.5F;
    /** A pointing hand moved by less than this over the glass still taps, metres. */
    private static final float POINT_SLOP = 0.03F;
    /** For {@link FingerTouch}: a grip that points is a finger a little behind the glass, an open hand one far out in front. */
    private static final float SHUT = -0.01F;
    private static final float OPEN = 1.0F;
    /** The drawn hand goes under its touch from this near the glass, and is all there at the second (metres). */
    private static final float UNDER_FROM = 0.11F;
    private static final float UNDER_AT = 0.025F;
    /** Past the glass's edges by this much it is drawn where it is, metres. */
    private static final float UNDER_EDGE = 0.05F;
    /** The top of the drawn hand stays this far under the touch, metres: about half of what is touched. */
    private static final float UNDER_GAP = 0.015F;
    /** The drawn hand takes its place evened out over about this long, and comes back to the real one over the second (seconds). */
    private static final float PLACE_SMOOTH = 0.015F;
    private static final float BACK_SMOOTH = 0.05F;
    /** This near the glass the hand is at the device and does nothing else, metres. */
    private static final float NEAR = 0.12F;

    private final FingerTouch finger = new FingerTouch(1.0F, 1.0F, 1.0F);
    private final FingerTouch pointer = new FingerTouch(1.0F, 1.0F, 1.0F).slop(POINT_SLOP);
    private final VrTaps taps = new VrTaps();
    private VrPokedexInput input;
    private InteractionHand hand = InteractionHand.OFF_HAND;
    /** The grip taps now. */
    private boolean pressing;
    /** The hand points at the glass from near enough. */
    private boolean pointing;
    private boolean near;
    private boolean dragging;
    private Vector2f cursor = DisplayLayout.OFF_SCREEN;
    /** Of the drawn hand from the real one, metres of the player's, turned as the world is. */
    private final Vector3f offset = new Vector3f();

    void begin(PokedexGUI screen, InteractionHand by) {
        hand = by;
        input = new VrPokedexInput(screen, by);
        taps.reset();
        lose();
    }

    void end() {
        if (input != null) {
            input.end();
        }
        taps.reset();
        lose();
    }

    private void lose() {
        finger.lose();
        pointer.lose();
        pressing = false;
        pointing = false;
        near = false;
        dragging = false;
        cursor = DisplayLayout.OFF_SCREEN;
    }

    /** The grip that points shut or opened. */
    void point(boolean shut) {
        pressing = shut;
    }

    boolean isPointing() {
        return pointing;
    }

    /** The finger is at the glass or through it. */
    boolean isAtGlass() {
        return finger.phase() != FingerTouch.Phase.AWAY;
    }

    boolean isNear() {
        return near;
    }

    boolean isAtWork() {
        return near || pressing || pointing || taps.isRunning();
    }

    Vector2f cursor() {
        return cursor;
    }

    /**
     * Once a frame.
     *
     * @param first the hand that holds the device
     * @param free  the other one; null while it is not tracked, or the device not open yet
     * @param holds whether the free hand has the frame
     * @param time  a clock, in seconds
     */
    void frame(WorldHand first, WorldHand free, boolean holds, double time, float seconds) {
        if (input == null) {
            return;
        }
        float bend = VrPokedex.bend();
        float wide = VrPokedex.wide();
        finger.resize(VrGlass.width(wide), VrGlass.height(wide), 1.0F);
        pointer.resize(VrGlass.width(wide), VrGlass.height(wide), 1.0F);
        Vector3f at = free == null ? null : VrGlass.unfold(VrPokedex.onDevice(first, free.tip()), bend, wide);
        Vector3f met = free == null || holds || input.isTyping() ? null : meets(first, free, bend, wide);

        FingerTouch.Phase touch = at == null || holds || pressing ? finger.lose() : finger.feed(at.x, at.y, at.z, time);
        near = at != null && at.z < NEAR && at.z > -NEAR && isOver(at, NEAR, wide);
        boolean fingerOver = touch != FingerTouch.Phase.AWAY;
        pointing = met != null && !fingerOver;
        FingerTouch.Phase aimed = met != null ? pointer.feed(met.x, met.y, pressing ? SHUT : OPEN, time)
                : pointer.isDown() ? pointer.feed(pointer.across(), pointer.down(), OPEN, time) : pointer.lose();

        FingerTouch active = aimed != FingerTouch.Phase.AWAY && aimed != FingerTouch.Phase.HOVER ? pointer : finger;
        Vector2f pixel = VrGlass.pixel(active.across(), active.down(), wide);
        dragging = active.phase() == FingerTouch.Phase.DRAG;
        taps.feed(active.phase(), active.isTap(), pixel.x, pixel.y, seconds, input);

        if (dragging && taps.isOnList()) {
            // The rows go by under the finger: none of them is meant.
            cursor = DisplayLayout.OFF_SCREEN;
        } else if (active == pointer || fingerOver) {
            cursor = pixel;
        } else {
            cursor = met == null ? DisplayLayout.OFF_SCREEN : VrGlass.pixel(met.x, met.y, wide);
        }
        input.hover(cursor, touch == FingerTouch.Phase.HOVER);
        place(first, free, at, bend, wide, seconds);
    }

    /** Where the hand points on the glass, no nearer than hovering and no further than its reach; null when it does not. */
    private static Vector3f meets(WorldHand first, WorldHand free, float bend, float wide) {
        Vector3f from = VrPokedex.onDevice(first, free.tip());
        Vector3f way = new Quaternionf(first.rotation()).conjugate().transform(free.direction());
        VrPokedex.device().invert(new Matrix4f()).transformDirection(way);
        Vector3f met = VrGlass.meet(from, way, bend, wide);
        return met == null || met.z > POINT_REACH ? null : met;
    }

    private static boolean isOver(Vector3f at, float margin, float wide) {
        return beside(at, wide) <= margin;
    }

    /** How far past the glass's edges a point is, 0 over it. */
    private static float beside(Vector3f at, float wide) {
        float across = Math.max(Math.max(-at.x, at.x - VrGlass.width(wide)), 0.0F);
        float down = Math.max(Math.max(-at.y, at.y - VrGlass.height(wide)), 0.0F);
        return (float) Math.hypot(across, down);
    }

    /** The drawn hand: on the frame it holds, or resting on the glass just under what it touches. */
    private void place(WorldHand first, WorldHand free, Vector3f at, float bend, float wide, float seconds) {
        if (free == null) {
            offset.zero();
            return;
        }
        Vector3f tip = VrPokedex.from(first, free.tip());
        Vector3f wanted = new Vector3f();
        Vector3f hold = VrPokedex.secondHold();
        boolean there = hold != null;
        if (hold != null) {
            wanted = toWorld(first, hold).sub(tip);
        } else if (at != null) {
            float share = HeldPokedex.part(1.0F - (at.z - UNDER_AT) / (UNDER_FROM - UNDER_AT), 0.0F, 1.0F)
                    * (1.0F - Mth.clamp(beside(at, wide) / UNDER_EDGE, 0.0F, 1.0F));
            // A hand behind the device that never came through its glass stays there.
            there = share > 0.0F && (at.z > 0.0F || finger.isDown());
            if (there) {
                Vector3f on = toWorld(first, VrGlass.fold(at.x, at.y, 0.0F, bend, wide));
                Vector3f out = toWorld(first, VrGlass.fold(at.x, at.y, 1.0F, bend, wide)).sub(on).normalize();
                Vector3f up = toWorld(first, VrGlass.fold(at.x, at.y - 1.0F, 0.0F, bend, wide)).sub(on).normalize();
                Vector3f side = new Quaternionf(free.rotation()).transform(new Vector3f(1.0F, 0.0F, 0.0F));
                Vector3f back = new Quaternionf(free.rotation()).transform(new Vector3f(0.0F, 1.0F, 0.0F));
                float deep = VrGrip.HALF_ARM * (Math.abs(side.dot(out)) + Math.abs(back.dot(out)));
                float high = VrGrip.HALF_ARM * (Math.abs(side.dot(up)) + Math.abs(back.dot(up)));
                wanted.fma(Math.max(-at.z, 0.0F) + deep * share, out).fma(-(high + UNDER_GAP) * share, up);
            }
        }
        offset.lerp(wanted, 1.0F - (float) Math.exp(-seconds / (there ? PLACE_SMOOTH : BACK_SMOOTH)));
        if (offset.lengthSquared() > 1.0E-6F) {
            WorldHands.placeHand(hand, free.position().add(new Vec3(offset).scale(WorldHands.scale())));
        }
    }

    /** From the first hand's place to a point of the device's space, metres of the player's, turned as the world is. */
    private static Vector3f toWorld(WorldHand first, Vector3f onDevice) {
        return new Quaternionf(first.rotation()).transform(VrPokedex.device().transformPosition(onDevice));
    }
}
