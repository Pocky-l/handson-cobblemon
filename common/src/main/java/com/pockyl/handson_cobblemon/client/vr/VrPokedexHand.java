package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.diegesis.api.client.HandBeam;
import com.pockyl.diegesis.api.client.WorldHand;

/**
 * One hand at the open Pokedex (VR). From wherever it stands it points at the displays with a beam and presses there with its
 * trigger, held to drag; right at the glass its tip taps and drags as a finger. Both displays are one face to it ({@link VrGlass}),
 * so it may go over the seam. Near the glass the hand is drawn just under the place it touches ({@link VrUnderTouch}).
 */
final class VrPokedexHand {
    /** It points at the displays from up to this far (metres of the player's). */
    private static final float POINT_REACH = 3.0F;
    /** A pointing hand moved by less than this over the glass still taps, metres; more by as many times as it is metres away. */
    private static final float POINT_SLOP = 0.03F;
    /** For {@link FingerTouch}: a trigger held is a finger a little behind the glass, an open hand one far out in front. */
    private static final float SHUT = -0.01F;
    private static final float OPEN = 1.0F;
    /** This near the glass the hand is at the device and does nothing else, metres. */
    private static final float NEAR = 0.12F;
    /** A finger points into the glass at least this much (cosine): a hand that passes through sideways, or reaches past, touches nothing. */
    private static final float INTO = 0.5F;

    final InteractionHand hand;
    private final FingerTouch finger = new FingerTouch(1.0F, 1.0F, 1.0F);
    private final FingerTouch pointer = new FingerTouch(1.0F, 1.0F, 1.0F);
    private final VrUnderTouch under = new VrUnderTouch();
    /** The trigger is held. */
    private boolean pressing;
    private boolean pointing;
    private boolean near;
    /** Where it points, x across, y down, z the way there; null when nowhere on the displays. */
    private Vector3f met;
    /** The end of its beam in the world, null for none. */
    private Vec3 end;
    private FingerTouch active = finger;

    VrPokedexHand(InteractionHand hand) {
        this.hand = hand;
    }

    void lose() {
        finger.lose();
        pointer.lose();
        pressing = false;
        pointing = false;
        near = false;
        met = null;
        end = null;
        active = finger;
    }

    /** What it has down on the glass is over and was no tap: the other hand works it now, or this one takes hold of the device. */
    void drop() {
        finger.lose();
        pointer.lose();
        pressing = false;
    }

    /** The trigger went down where the hand points, or came up. */
    void press(boolean shut) {
        pressing = shut;
    }

    /**
     * Once a frame.
     *
     * @param at    the hand; null while it is not tracked, or the device not open yet
     * @param holds whether it has hold of the device
     * @param blind whether it does not point: the headset's keyboard has the trigger while the player types
     * @param time  a clock, in seconds
     */
    void step(WorldHand at, boolean holds, boolean blind, double time) {
        float bend = VrPokedex.bend();
        float wide = VrPokedex.wide();
        resize(finger, VrGlass.width(wide), VrGlass.height(wide));
        resize(pointer, VrGlass.width(wide), VrGlass.height(wide));
        WorldHand free = holds ? null : at;
        Vector3f tip = free == null ? null : VrPokedex.onDevice(free.tip());
        Vector3f way = free == null ? null : new Matrix4f(VrPokedex.device()).invert().transformDirection(free.direction());
        end = null;
        met = null;
        if (free != null && !blind) {
            aim(free, tip, way, bend, wide);
        }
        Vector3f tap = tip == null ? null : VrGlass.unfold(tip, bend, wide);
        boolean into = way != null && new Vector3f(way).normalize().y < -INTO;
        FingerTouch.Phase touch = tap == null || pressing || !into && !finger.isDown() ? finger.lose() : finger.feed(tap.x, tap.y, tap.z, time);
        near = tap != null && tap.z < NEAR && tap.z > -NEAR && beside(tap, wide) <= NEAR && (into || finger.isDown());

        boolean fingerOver = touch != FingerTouch.Phase.AWAY;
        pointing = met != null && !fingerOver;
        if (pointing && !pressing) {
            pointer.slop(POINT_SLOP * Math.max(1.0F, met.z));
        }
        FingerTouch.Phase aimed = met != null ? pointer.feed(met.x, met.y, pressing ? SHUT : OPEN, time)
                : pointer.isDown() ? pointer.feed(pointer.across(), pointer.down(), OPEN, time) : pointer.lose();
        active = aimed != FingerTouch.Phase.AWAY && aimed != FingerTouch.Phase.HOVER ? pointer : finger;
        if (fingerOver && !pressing) {
            end = null;
        }
    }

    private static void resize(FingerTouch touch, float across, float down) {
        touch.resize(across, down, 1.0F);
    }

    /** Where the hand's beam ends on the displays. */
    private void aim(WorldHand at, Vector3f tip, Vector3f way, float bend, float wide) {
        Vector3f on = VrGlass.meet(tip, way, bend, wide);
        if (on == null || on.z > POINT_REACH) {
            return;
        }
        Vec3 to = VrPokedex.toWorld(VrGlass.fold(on.x, on.y, 0.0F, bend, wide));
        if (!HandBeam.isClear(at.tip(), to)) {
            return;
        }
        end = to;
        met = on;
    }

    boolean isPointing() {
        return met != null;
    }

    /** The finger is through the glass. */
    boolean isTouching() {
        return finger.isDown();
    }

    boolean isBusy() {
        return near || pressing || pointing || finger.isDown();
    }

    /** At the displays, by its finger or by its beam. */
    boolean isThere() {
        return finger.phase() != FingerTouch.Phase.AWAY || met != null;
    }

    boolean isDown() {
        return active.isDown() || active.phase() == FingerTouch.Phase.UP;
    }

    boolean cameDown() {
        return active.phase() == FingerTouch.Phase.DOWN;
    }

    /** Close over the glass with the fingertip: what changes under it is felt. */
    boolean isHovering() {
        return finger.phase() == FingerTouch.Phase.HOVER;
    }

    FingerTouch active() {
        return active;
    }

    /** Where it is on the screen, in its pixels, or null. */
    Vector2f pixel(float wide) {
        if (active == pointer || finger.phase() != FingerTouch.Phase.AWAY) {
            return VrGlass.pixel(active.across(), active.down(), wide);
        }
        return met == null ? null : VrGlass.pixel(met.x, met.y, wide);
    }

    /** The end of its beam in the world, or null for none. */
    Vec3 beam() {
        return end;
    }

    boolean isPressing() {
        return pressing;
    }

    /** How far past the glass's edges a point is, 0 over it. */
    private static float beside(Vector3f at, float wide) {
        float across = Math.max(Math.max(-at.x, at.x - VrGlass.width(wide)), 0.0F);
        float down = Math.max(Math.max(-at.y, at.y - VrGlass.height(wide)), 0.0F);
        return (float) Math.hypot(across, down);
    }

    /** The drawn hand: resting on the glass just under what it touches, else where it is. */
    void place(WorldHand at, boolean holds, float seconds) {
        if (at == null) {
            under.reset();
            return;
        }
        float bend = VrPokedex.bend();
        float wide = VrPokedex.wide();
        Vector3f wanted = new Vector3f();
        boolean there = false;
        if (!holds && near) {
            Vector3f on = VrGlass.unfold(VrPokedex.onDevice(at.tip()), bend, wide);
            float share = VrUnderTouch.share(on.z, beside(on, wide));
            // A hand behind the device that never came through its glass stays there.
            there = share > 0.0F && (on.z > 0.0F || finger.isDown());
            if (there) {
                Matrix4f device = VrPokedex.device();
                Vector3f glass = device.transformPosition(VrGlass.fold(on.x, on.y, 0.0F, bend, wide));
                Vector3f out = device.transformPosition(VrGlass.fold(on.x, on.y, 1.0F, bend, wide)).sub(glass).normalize();
                Vector3f up = device.transformPosition(VrGlass.fold(on.x, on.y - 1.0F, 0.0F, bend, wide)).sub(glass).normalize();
                wanted = VrUnderTouch.below(at, on.z, share, out, up);
            }
        }
        under.draw(at, wanted, there, seconds);
    }
}
