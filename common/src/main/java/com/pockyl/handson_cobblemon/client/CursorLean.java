package com.pockyl.handson_cobblemon.client;

import net.minecraft.util.Mth;

/**
 * How the held Pokedex answers the mouse. When the cursor goes somewhere on the displays, the device tilts a touch after
 * it, about the point the cursor is on: that point stays exactly where it is seen, so the cursor never slides off what it
 * points at, and the device's edges and the portrait against its panel shift around it. The world behind never moves: the
 * camera is the player's alone (a view that turns on its own made the owner motion sick, 2026-12-16).
 *
 * <p>It follows where the cursor went, not how fast: the lean is the cursor's way since the place it rests at, which
 * catches up within about two thirds of a second. A flick and a slow move over the same way lean about the same, never
 * further than a move across the whole device, and the device comes back to rest once the mouse stops, slowly and without
 * swinging past it. While a mouse button is held, everything holds where it is, so a drag does not drift.
 *
 * <p>Plain numbers in and out, no game state: {@link HeldPokedex} feeds it once a frame.
 */
public final class CursorLean {
    /**
     * How strongly the device tilts after the cursor: degrees it turns per unit of lean across (about 0.6 after a flick
     * across the device); it leans {@link #NOD_SHARE} of that per unit down. The one value a setting would expose: 0 holds
     * the device still.
     */
    public static final float STRENGTH = 1.5F;
    /** The tilt down and up against the tilt across: the displays are wider than tall, a nod of the same way shows more. */
    public static final float NOD_SHARE = 0.7F;

    /** How fast the place the device rests at catches up with the cursor, in seconds: the tilt fades over about this long. */
    private static final float REST_SECONDS = 0.7F;
    /** The lean's way is smoothed over this long first, so even a flick starts it softly. */
    private static final float SMOOTH_SECONDS = 0.1F;
    /** The spring the lean follows: slow, and damped so that it never swings past where it goes. */
    private static final float SPRING_HERTZ = 1.2F;
    private static final float SPRING_DAMPING = 1.0F;
    private static final float SPRING_STEP = 1.0F / 240.0F;
    /**
     * How much a way counts, in half widths and half heights of the displays: short ways a little more than their length,
     * so hopping between entries shows, and never more than {@code WAY_MOST}, so a flick across leans no further.
     */
    private static final float WAY_GAIN = 1.3F;
    private static final float WAY_MOST = 0.9F;
    /** The cursor counts at most this far off the displays' middle. */
    private static final float CURSOR_MOST = 1.3F;
    /** The point the device tilts about follows the cursor's point this fast, in seconds. */
    private static final float PIVOT_SECONDS = 0.05F;
    /** One frame counts at most this long: after a hitch the springs go on from where they were instead of leaping. */
    private static final float LONGEST_STEP = 0.05F;

    private float restX;
    private float restY;
    private float wayX;
    private float wayY;
    private float leanX;
    private float leanY;
    private float speedX;
    private float speedY;
    private float pivotX;
    private float pivotY;
    private boolean fresh = true;
    private boolean rebased;

    /** Starts afresh, at rest: the next frame takes the cursor where it is as the place of rest. */
    public void reset() {
        fresh = true;
    }

    /**
     * The cursor jumps or comes back after a break (the device is raised again on its way down, the window centres the
     * cursor): the next frame takes it where it is as the place of rest, and the lean goes on from where it is.
     */
    public void rebase() {
        rebased = true;
    }

    /**
     * One frame.
     *
     * @param seconds real time since the last frame; below 0 after a break, as {@link #rebase}
     * @param x       the cursor across the displays: -1 at the left display's outer edge, 1 at the right one's
     * @param y       the cursor down the displays: -1 at their top, 1 at their bottom
     * @param held    true while a mouse button is held: everything holds where it is
     */
    public void update(float seconds, float x, float y, boolean held) {
        x = Mth.clamp(x, -CURSOR_MOST, CURSOR_MOST);
        y = Mth.clamp(y, -CURSOR_MOST, CURSOR_MOST);
        if (fresh) {
            leanX = 0.0F;
            leanY = 0.0F;
            speedX = 0.0F;
            speedY = 0.0F;
            pivotX = Mth.clamp(x, -1.0F, 1.0F);
            pivotY = Mth.clamp(y, -1.0F, 1.0F);
        }
        if (fresh || rebased || seconds < 0.0F || held) {
            // Held: the lean holds; the place of rest goes with the cursor, so letting go only lets the lean ease back.
            restX = x;
            restY = y;
            wayX = 0.0F;
            wayY = 0.0F;
            fresh = false;
            rebased = false;
            if (held) {
                speedX = 0.0F;
                speedY = 0.0F;
            }
            return;
        }
        seconds = Math.min(seconds, LONGEST_STEP);
        restX += (x - restX) * fade(seconds, REST_SECONDS);
        restY += (y - restY) * fade(seconds, REST_SECONDS);
        wayX += (soft(x - restX) - wayX) * fade(seconds, SMOOTH_SECONDS);
        wayY += (soft(y - restY) - wayY) * fade(seconds, SMOOTH_SECONDS);
        pivotX += (Mth.clamp(x, -1.0F, 1.0F) - pivotX) * fade(seconds, PIVOT_SECONDS);
        pivotY += (Mth.clamp(y, -1.0F, 1.0F) - pivotY) * fade(seconds, PIVOT_SECONDS);
        float omega = SPRING_HERTZ * Mth.TWO_PI;
        int steps = Math.max(1, Mth.ceil(seconds / SPRING_STEP));
        float step = seconds / steps;
        for (int i = 0; i < steps; i++) {
            speedX += (omega * omega * (wayX - leanX) - 2.0F * SPRING_DAMPING * omega * speedX) * step;
            speedY += (omega * omega * (wayY - leanY) - 2.0F * SPRING_DAMPING * omega * speedY) * step;
            leanX += speedX * step;
            leanY += speedY * step;
        }
    }

    /** How far the device leans after the cursor: positive to the right and down; about 0.6 after a flick across. */
    public float leanX() {
        return leanX;
    }

    public float leanY() {
        return leanY;
    }

    /** The point the device tilts about, in the same measure as the cursor, on the displays. */
    public float pivotX() {
        return pivotX;
    }

    public float pivotY() {
        return pivotY;
    }

    private static float fade(float seconds, float over) {
        return 1.0F - (float) Math.exp(-seconds / over);
    }

    private static float soft(float way) {
        return WAY_MOST * (float) Math.tanh(WAY_GAIN * way / WAY_MOST);
    }

    @Override
    public String toString() {
        return String.format("lean %.3f/%.3f, pivot %.3f/%.3f", leanX, leanY, pivotX, pivotY);
    }
}
