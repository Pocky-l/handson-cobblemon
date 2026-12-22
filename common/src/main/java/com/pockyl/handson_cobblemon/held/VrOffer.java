package com.pockyl.handson_cobblemon.held;

import com.pockyl.handson_cobblemon.touch.VrStroke;

/**
 * Tells from where a thing in a real, tracked hand is whether it is being given to a Pokemon. No game types: it is fed how far the
 * thing is from its place on the Pokemon (the mouth, the skin), and says when it was held there long enough.
 *
 * <p>Strict before it begins, since a berry given is a berry gone: only a thing that comes slowly and stays at its place a
 * moment is given, by a player who stands and looks at it, so one carried past, waved about or hanging in a hand at the player's side
 * is not. One thing for one gesture: after it the hand has to be away from the Pokemon before the next is given.
 */
public final class VrOffer {
    /** A thing this near its place (blocks) is at it, and this share of the head's size more: a big mouth is not aimed at. */
    static final double AT = 0.12;
    static final double AT_OF_SIZE = 0.15;
    /** Once at its place it stays there up to this many times that far: a trembling arm at the edge does not flicker. */
    static final double KEEPS = 1.5;
    /** This near (blocks) the hand is on its way to the Pokemon. */
    static final double NEAR = 0.45;
    /** So far from its place (blocks) the hand has been away, and the next thing may be given. */
    static final double AWAY = 0.3;
    /** It has to stay at its place this long (ticks): a quarter of a second. */
    static final float SETTLE = 5.0F;

    /**
     * The thing at one moment.
     *
     * @param away  how far it is from its place (blocks), zero or less when it is in there
     * @param speed how fast it moves past the Pokemon (blocks a tick)
     * @param size  the size of the Pokemon's head (blocks, crown to face)
     */
    public record Thing(double away, double speed, double size) {
        private double reach() {
            return AT + AT_OF_SIZE * size;
        }
    }

    private boolean near;
    private boolean at;
    private boolean touched;
    /** Given or refused: nothing more until the hand has been away. */
    private boolean spent;
    private boolean settling;
    private float since;
    private float now;

    /**
     * The thing now, once a tick.
     *
     * @param thing where it is, null when the hand is not tracked or at no Pokemon
     * @param may   whether it could be given now: the right thing in the hand, the player standing still and looking at it
     */
    public void feed(Thing thing, boolean may, float time) {
        now = time;
        touched = false;
        if (thing == null) {
            near = false;
            at = false;
            settling = false;
            return;
        }
        boolean slow = thing.speed <= VrStroke.COMES_BELOW;
        at = thing.away <= thing.reach() * (at ? KEEPS : 1.0);
        near = thing.away <= NEAR && (near || slow);
        if (spent && thing.away > Math.max(AWAY, thing.reach() * KEEPS)) {
            spent = false;
        }
        if (!at || !may || spent || !near) {
            settling = false;
            return;
        }
        if (!settling) {
            settling = true;
            touched = true;
            since = now;
        }
        if (thing.speed > VrStroke.BEGINS_BELOW) {
            since = now;
        }
    }

    /** Whether the thing is at its place now, whatever is made of it. */
    public boolean isAt() {
        return at;
    }

    /** Whether it has just come to its place to be given: the moment the hand feels. */
    public boolean isTouch() {
        return touched;
    }

    /** Whether the hand is at the Pokemon or on its way to it, and came as a giving hand comes: no blow is meant with it. */
    public boolean isNear() {
        return near;
    }

    /** Held at its place long enough: it is given now. */
    public boolean isHeldOut() {
        return heldFor() >= SETTLE;
    }

    /** How long (ticks) it has been held still at its place; less than zero while it is not. */
    public float heldFor() {
        return settling ? now - since : -1.0F;
    }

    /** Whether the hand has given here, or was refused, and has not been away since. */
    public boolean isSpent() {
        return spent;
    }

    /** Something was given with this hand, or refused, in whatever way: it has to go away before it gives again. */
    public void spend() {
        spent = true;
        settling = false;
    }

    public void reset() {
        near = false;
        at = false;
        touched = false;
        spent = false;
        settling = false;
    }
}
