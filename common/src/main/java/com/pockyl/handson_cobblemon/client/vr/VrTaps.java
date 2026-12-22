package com.pockyl.handson_cobblemon.client.vr;

import com.pockyl.diegesis.api.client.FingerTouch;

/**
 * What a finger on the glass means to the screen under it (VR): a press, a drag, or, over a list that scrolls, the list moved
 * along with the finger and running on a little when it is let go of. Fed once a frame; plain numbers in the screen's pixels.
 *
 * <p>Over a list nothing is pressed until the finger comes up without having moved: it might have been about to scroll.
 * Elsewhere the press comes as the finger goes down. A drag begins where the touch was, so what is dragged does not jump by the
 * way the finger went before it counted as one.
 */
public final class VrTaps {
    /** A list let go of runs on with the finger's speed, evened out over this long, and slows down over this long (seconds). */
    private static final float SPEED_SMOOTH = 0.05F;
    private static final float RUN_OUT = 0.35F;
    /** Slower than this it does not run on, and stops; it never runs faster than the second (pixels a second). */
    private static final float RUN_LEAST = 25.0F;
    private static final float RUN_MOST = 1500.0F;
    /** A finger that rested on the list this long before it came up only stopped there. */
    private static final float RESTED = 0.12F;

    /** The screen the finger works. */
    public interface Glass {
        /** Whether a drag that begins here scrolls something. */
        boolean scrolls(float x, float y);

        void press(float x, float y);

        void drag(float x, float y, float movedX, float movedY);

        void release(float x, float y);

        /** Moves the list under the place where the touch began by so many pixels: more of what is below comes into view. */
        void scroll(float pixels);

        /** The finger went down; {@code list} when it may be about to scroll. */
        default void touched(boolean list) {
        }
    }

    private boolean down;
    private boolean list;
    private boolean dragging;
    private float x;
    private float y;
    private float offX;
    private float offY;
    private float speed;
    private float rested;

    /**
     * One frame.
     *
     * @param tap     in {@link FingerTouch.Phase#UP}: the finger came up without having moved
     * @param seconds since the last frame
     */
    public void feed(FingerTouch.Phase phase, boolean tap, float atX, float atY, float seconds, Glass glass) {
        switch (phase) {
            case DOWN -> {
                end(glass, false);
                begin(atX, atY, glass);
            }
            case HOLD -> rested += seconds;
            case DRAG -> {
                if (down) {
                    drag(atX, atY, seconds, glass);
                }
            }
            case UP -> end(glass, tap);
            default -> {
                end(glass, false);
                run(seconds, glass);
            }
        }
    }

    private void begin(float atX, float atY, Glass glass) {
        down = true;
        dragging = false;
        speed = 0.0F;
        rested = 0.0F;
        x = atX;
        y = atY;
        list = glass.scrolls(atX, atY);
        glass.touched(list);
        if (!list) {
            glass.press(atX, atY);
        }
    }

    private void drag(float atX, float atY, float seconds, Glass glass) {
        if (!dragging) {
            dragging = true;
            offX = atX - x;
            offY = atY - y;
        }
        float movedX = atX - offX - x;
        float movedY = atY - offY - y;
        if (list && seconds > 0.0F) {
            speed += (-movedY / seconds - speed) * (1.0F - (float) Math.exp(-seconds / SPEED_SMOOTH));
        }
        rested = movedX == 0.0F && movedY == 0.0F ? rested + seconds : 0.0F;
        if (movedX == 0.0F && movedY == 0.0F) {
            return;
        }
        x += movedX;
        y += movedY;
        if (list) {
            glass.scroll(-movedY);
        } else {
            glass.drag(x, y, movedX, movedY);
        }
    }

    private void end(Glass glass, boolean tap) {
        if (!down) {
            return;
        }
        down = false;
        if (!list) {
            glass.release(x, y);
            return;
        }
        if (tap && !dragging) {
            glass.press(x, y);
            glass.release(x, y);
        }
        speed = !dragging || rested > RESTED ? 0.0F : Math.max(-RUN_MOST, Math.min(RUN_MOST, speed));
    }

    private void run(float seconds, Glass glass) {
        if (Math.abs(speed) < RUN_LEAST) {
            speed = 0.0F;
            return;
        }
        glass.scroll(speed * seconds);
        speed *= (float) Math.exp(-seconds / RUN_OUT);
    }

    /** Whether a list still runs on. */
    public boolean isRunning() {
        return !down && speed != 0.0F;
    }

    public boolean isDown() {
        return down;
    }

    /** Whether the touch under way began on a list. */
    public boolean isOnList() {
        return down && list;
    }

    /** Drops everything without a word to the screen. */
    public void reset() {
        down = false;
        dragging = false;
        speed = 0.0F;
    }
}
