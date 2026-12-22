package com.pockyl.handson_cobblemon.touch;

import net.minecraft.world.phys.Vec3;

/**
 * Tells from the movement of a real hand (VR) whether it pets the head it is at: a slow empty palm on the fur, moving or
 * lying still. Fed with the hand's place over the head once a frame or once a tick; it knows neither the game nor the
 * headset.
 *
 * <p>Forgiving where a real arm is not exact: a palm hovering a little over the fur is on it, and so is one inside the head,
 * since nothing stops it there; a hand that slips off for a moment is still petting. Strict before it begins: only a hand
 * that came slowly and stays on the fur a moment pets, so one that waves past, reaches for something else or strikes does
 * not, nor does one carried by as the player walks.
 */
public final class VrStroke {
    /** A palm this far over the fur (blocks) is on it, and this share of the head's size more: a big head is not aimed at. */
    static final double HOVER = 0.10;
    static final double HOVER_OF_SIZE = 0.15;
    /** Once on the fur a palm stays on it up to this many times that far: a trembling arm at the edge does not flicker. */
    static final double KEEPS = 1.5;
    /** A palm this near the fur (blocks) is near the head. */
    static final double NEAR = 0.45;
    /** The palm has to stay on the fur this long (ticks) before it pets. */
    static final float SETTLE = 4.0F;
    /** A palm that slipped off still pets this long (ticks). */
    static final float GRACE = 7.0F;
    /** Faster than this (blocks a tick; 0.9 a second) a hand on the fur does not begin to pet: it passes by. */
    public static final double BEGINS_BELOW = 0.045;
    /** Faster than this (blocks a tick; 2 a second) a hand coming to the head means a blow, not a touch. */
    public static final double COMES_BELOW = 0.1;
    /** The palm strokes from this speed on (blocks a tick), and lies still again below the second. */
    static final double STROKES_FROM = 0.009;
    static final double RESTS_BELOW = 0.005;
    /** The palm's speed is evened out over about this long (ticks). */
    private static final float SMOOTH = 1.5F;
    /** Not fed for this long (ticks), whatever was going on is over. */
    private static final float FORGETS = 10.0F;

    /** What the hand is doing at the head. */
    public enum State {
        /** Not near it, or on its way past it. */
        GONE,
        /** Near the head: it may be about to pet. */
        NEAR,
        /** On the fur, not long enough yet to pet. */
        CONTACT,
        /** Petting, the palm moving over the fur. */
        STROKING,
        /** Petting, the palm lying still. */
        RESTING
    }

    /**
     * The hand at one moment.
     *
     * @param above  how far the palm is over the fur (blocks), less than zero inside the head
     * @param motion how fast the palm moves over the Pokemon (blocks a tick), in the head's frame: across it, up, to its back
     * @param size   the head's size (blocks, crown to face)
     */
    public record Palm(double above, Vec3 motion, double size) {
    }

    private State state = State.GONE;
    private Vec3 motion = Vec3.ZERO;
    private boolean on;
    /** Has to leave the fur before it can pet again. */
    private boolean spent;
    private float fedAt = Float.NEGATIVE_INFINITY;
    private float onSince;
    private float offSince = -1.0F;

    /**
     * The hand now.
     *
     * @param palm where it is at the head, null when it cannot pet at all: not tracked, not empty, no Pokemon there
     * @param calm whether the player stands or barely moves; no hand begins to pet as the player walks by
     * @param now  the time (ticks); the same time twice changes nothing
     */
    public void feed(Palm palm, boolean calm, float now) {
        float passed = now - fedAt;
        if (passed <= 0.0F && passed > -1.0F) {
            return;
        }
        if (passed < 0.0F || passed > FORGETS) {
            reset();
            passed = 1.0F;
        }
        fedAt = now;
        double speed = palm == null ? 0.0 : palm.motion.length();
        double reach = palm == null ? 0.0 : (HOVER + HOVER_OF_SIZE * palm.size) * (on ? KEEPS : 1.0);
        boolean touching = palm != null && palm.above <= reach;
        on = touching && calm && !spent && (isPetting() || isNear() || speed <= COMES_BELOW);
        if (palm != null && !touching) {
            spent = false;
        }
        double follow = 1.0 - Math.exp(-passed / SMOOTH);
        motion = motion.lerp(on ? palm.motion : Vec3.ZERO, follow);
        if (isPetting()) {
            if (on) {
                offSince = -1.0F;
            } else if (offSince < 0.0F) {
                offSince = now;
            }
            if (on || now - offSince <= GRACE) {
                state = moving();
                return;
            }
        }
        if (!on) {
            state = palm != null && calm && palm.above <= NEAR && (isNear() || speed <= COMES_BELOW) ? State.NEAR : State.GONE;
            return;
        }
        if (state != State.CONTACT) {
            state = State.CONTACT;
            onSince = now;
        }
        if (speed > BEGINS_BELOW) {
            onSince = now;
        }
        if (now - onSince >= SETTLE) {
            offSince = -1.0F;
            state = moving();
        }
    }

    private State moving() {
        double speed = speed();
        return speed >= STROKES_FROM || state == State.STROKING && speed >= RESTS_BELOW ? State.STROKING : State.RESTING;
    }

    /** Whatever it was doing is over, and the hand has to leave the fur before it pets again. */
    public void stop() {
        state = State.GONE;
        on = false;
        motion = Vec3.ZERO;
        spent = true;
    }

    public void reset() {
        state = State.GONE;
        on = false;
        motion = Vec3.ZERO;
        spent = false;
        offSince = -1.0F;
    }

    public State state() {
        return state;
    }

    /** Whether the hand pets, also for the moment after it slipped off. */
    public boolean isPetting() {
        return state == State.STROKING || state == State.RESTING;
    }

    /** Whether the palm is on the fur now. */
    public boolean isOn() {
        return on;
    }

    /** Whether the hand is at the head or on it, and came as a hand that touches comes: no blow is meant with it. */
    public boolean isNear() {
        return state != State.GONE;
    }

    /** How fast the palm goes over the fur (blocks a tick). */
    public double speed() {
        return Math.sqrt(motion.x * motion.x + motion.z * motion.z);
    }

    /** Which way it goes, unit length: across the head (x) and to its back (z). Zero for a palm that lies still. */
    public Vec3 direction() {
        double speed = speed();
        return speed < 1.0E-6 ? Vec3.ZERO : new Vec3(motion.x / speed, 0.0, motion.z / speed);
    }
}
