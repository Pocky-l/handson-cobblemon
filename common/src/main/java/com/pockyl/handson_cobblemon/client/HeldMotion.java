package com.pockyl.handson_cobblemon.client;

import net.minecraft.util.Mth;

/**
 * How the Pokedex held up lives in the hands, apart from where it is held. The hands breathe and drift slowly, and calm to
 * almost still while the player points at the displays or presses, so the cursor stays on what it points at. The device
 * trails the body's turning and moving a little and comes back with one small overshoot, as a held map does, only softer.
 * Its way up ends with a small rise past its place and a settle ({@link #settle}), its halves with a soft stop against
 * the hinge ({@link #hingeRebound}).
 *
 * <p>Plain numbers in and out, no game state: the renderer feeds it each frame and turns what it gives into a pose.
 */
public final class HeldMotion {
    /** One breath, in seconds: slow, as someone holding still to read. */
    private static final float BREATH_SECONDS = 4.6F;
    /** At the top of a breath the hands are this much higher (blocks) and the device leans back this much (degrees). */
    private static final float BREATH_RISE = 0.006F;
    private static final float BREATH_LEAN = 0.6F;
    /** The breath's lean comes a little after its rise, as the wrists follow the arms. */
    private static final float BREATH_LEAN_LAG = 0.6F;
    /** The hands' own slow drift (roll and turn in degrees, sideways in blocks), each on a period the others never meet. */
    private static final float DRIFT_ROLL = 0.45F;
    private static final float DRIFT_ROLL_SECONDS = 7.9F;
    private static final float DRIFT_TURN = 0.4F;
    private static final float DRIFT_TURN_SECONDS = 11.3F;
    private static final float DRIFT_ACROSS = 0.003F;
    private static final float DRIFT_ACROSS_SECONDS = 6.7F;
    /** While the player points, the hands' clock runs this fast: they hold almost still where they are. */
    private static final float POINTING_PACE = 0.06F;
    /** How fast the hands calm when the player starts pointing, and how slowly they come back to life after, in seconds. */
    private static final float CALM_SECONDS = 0.12F;
    private static final float WAKE_SECONDS = 0.9F;
    /** The trailing spring: its frequency and its damping (below 1: one small overshoot, then still). */
    private static final float SPRING_HERTZ = 2.2F;
    private static final float SPRING_DAMPING = 0.55F;
    /** How far the device trails the body's movement, in blocks per block a second, and at most, in blocks. */
    private static final float TRAIL_SECONDS = 0.0018F;
    private static final float TRAIL_MOST = 0.02F;
    /** The longest step the springs take at once: a long frame is cut into steps this short. */
    private static final float SPRING_STEP = 1.0F / 240.0F;
    /** A gap between two drawn frames longer than this, in seconds: the device was not drawn, it starts afresh. */
    private static final float GAP_SECONDS = 0.25F;

    /** The way up's rise past its place starts here and is back to nothing when the device lies open. */
    private static final float SETTLE_FROM = 0.45F;
    /** How strongly it comes back: the dip below its place after the rise is about a tenth of the rise. */
    private static final float SETTLE_BACK = 1.4F;
    /** The halves meet the hinge's stop here, before the way's end, and rebound off it once. */
    public static final float HINGE_STOP = 0.88F;
    private static final float SETTLE_PEAK = peak(HeldMotion::settleShape);
    private static final float REBOUND_PEAK = peak(HeldMotion::reboundShape);

    private final Spring pitch = new Spring();
    private final Spring yaw = new Spring();
    private final Spring trailX = new Spring();
    private final Spring trailY = new Spring();
    private final Spring trailZ = new Spring();
    private float clock;
    private float calm;
    private boolean fresh = true;

    /**
     * One frame.
     *
     * @param seconds  real time since the last frame the device was drawn
     * @param pointing true while the player points at the displays, presses, scrolls or types
     * @param lagPitch the game's own lag of held things behind the view, in degrees (what a held map shows)
     * @param lagYaw   the same, sideways
     * @param moveX    the body's movement in the view's frame, blocks a second, to the right
     * @param moveY    the same, up
     * @param moveZ    the same, back (towards the player from the view)
     */
    public void update(float seconds, boolean pointing, float lagPitch, float lagYaw, float moveX, float moveY, float moveZ) {
        float aimX = trail(moveX);
        float aimY = trail(moveY);
        float aimZ = trail(moveZ);
        if (fresh || seconds > GAP_SECONDS || seconds < 0.0F) {
            pitch.rest(lagPitch);
            yaw.rest(lagYaw);
            trailX.rest(aimX);
            trailY.rest(aimY);
            trailZ.rest(aimZ);
            calm = pointing ? 1.0F : 0.0F;
            clock = 0.0F;
            fresh = false;
            return;
        }
        float aim = pointing ? 1.0F : 0.0F;
        calm += (aim - calm) * (1.0F - (float) Math.exp(-seconds / (pointing ? CALM_SECONDS : WAKE_SECONDS)));
        clock += seconds * Mth.lerp(calm, 1.0F, POINTING_PACE);
        int steps = Math.max(1, Mth.ceil(seconds / SPRING_STEP));
        float step = seconds / steps;
        for (int i = 0; i < steps; i++) {
            pitch.step(lagPitch, step);
            yaw.step(lagYaw, step);
            trailX.step(aimX, step);
            trailY.step(aimY, step);
            trailZ.step(aimZ, step);
        }
    }

    /** The lag behind the view, settled with its overshoot, in degrees. */
    public float lagPitch() {
        return pitch.at;
    }

    public float lagYaw() {
        return yaw.at;
    }

    /** Where the device trails the body's movement, in blocks in the view's frame. */
    public float trailX() {
        return trailX.at;
    }

    public float trailY() {
        return trailY.at;
    }

    public float trailZ() {
        return trailZ.at;
    }

    /** How much higher the hands are with the breath, in blocks. */
    public float rise() {
        return BREATH_RISE * wave(BREATH_SECONDS, 0.0F);
    }

    /** How much further back the device leans with the breath, in degrees. */
    public float lean() {
        return BREATH_LEAN * wave(BREATH_SECONDS, -BREATH_LEAN_LAG);
    }

    /** The hands' slow roll, in degrees. */
    public float roll() {
        return DRIFT_ROLL * wave(DRIFT_ROLL_SECONDS, 1.1F);
    }

    /** The hands' slow turn, in degrees. */
    public float turn() {
        return DRIFT_TURN * wave(DRIFT_TURN_SECONDS, 2.3F);
    }

    /** The hands' slow sideways drift, in blocks. */
    public float across() {
        return DRIFT_ACROSS * wave(DRIFT_ACROSS_SECONDS, 0.4F);
    }

    /** 0 while the hands breathe freely, 1 while they hold still for the player's pointing. */
    public float calm() {
        return calm;
    }

    /**
     * The device's rise past its place on the way up, at a phase of the way ({@link HeldPokedex#phase()}): nothing in the
     * hand, most (1) just as it arrives, a small dip below after, nothing once it lies open.
     */
    public static float settle(float phase) {
        return settleShape((phase - SETTLE_FROM) / (1.0F - SETTLE_FROM)) / SETTLE_PEAK;
    }

    /**
     * The halves' rebound off the hinge's stop at a phase of the way: nothing until they meet it, at most 1 just after, and
     * nothing again by the end of the way.
     */
    public static float hingeRebound(float phase) {
        return reboundShape((phase - HINGE_STOP) / (1.0F - HINGE_STOP)) / REBOUND_PEAK;
    }

    /**
     * How far along their opening the halves are: they speed up and meet the stop moving, so the rebound reads as the
     * stop, not as a second push.
     */
    public static float unfold(float phase, float from) {
        float t = Mth.clamp((phase - from) / (HINGE_STOP - from), 0.0F, 1.0F);
        return t * t * (2.0F - t);
    }

    private static float settleShape(float w) {
        if (w <= 0.0F || w >= 1.0F) {
            return 0.0F;
        }
        float s = Mth.sin(Mth.PI * w);
        return s * s * (1.0F - SETTLE_BACK * w);
    }

    private static float reboundShape(float w) {
        if (w <= 0.0F || w >= 1.0F) {
            return 0.0F;
        }
        return Mth.sin(Mth.PI * w) * (1.0F - w);
    }

    private static float peak(Shape shape) {
        float most = 0.0F;
        for (int i = 1; i < 1000; i++) {
            most = Math.max(most, shape.at(i / 1000.0F));
        }
        return most;
    }

    private float wave(float period, float offset) {
        return Mth.sin(clock / period * Mth.TWO_PI + offset);
    }

    private static float trail(float move) {
        return Mth.clamp(-move * TRAIL_SECONDS, -TRAIL_MOST, TRAIL_MOST);
    }

    @Override
    public String toString() {
        return String.format("calm %.2f, rise %.4f, lean %.2f, roll %.2f, turn %.2f, across %.4f, lag %.2f/%.2f, trail %.4f/%.4f/%.4f",
                calm, rise(), lean(), roll(), turn(), across(), lagPitch(), lagYaw(), trailX(), trailY(), trailZ());
    }

    @FunctionalInterface
    private interface Shape {
        float at(float w);
    }

    /** A damped spring on one value: it follows its aim with a little delay and one small overshoot. */
    private static final class Spring {
        private static final float OMEGA = SPRING_HERTZ * Mth.TWO_PI;
        private float at;
        private float speed;

        void rest(float value) {
            at = value;
            speed = 0.0F;
        }

        void step(float aim, float seconds) {
            speed += (OMEGA * OMEGA * (aim - at) - 2.0F * SPRING_DAMPING * OMEGA * speed) * seconds;
            at += speed * seconds;
        }
    }
}
