package com.pockyl.handson_cobblemon.client.vr;

import org.joml.Vector2f;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.diegesis.api.event.SceneEvent;

/**
 * What the strokes of a finger on a station's display (VR) mean to the screen on it: a press, a drag, a list drawn along
 * ({@link VrTaps}), something carried. Plain numbers in the screen's pixels, without a world: {@link VrDisplay} feeds it.
 *
 * <p>A finger that came up counts in the next frame: a station left with the finger on its display ends the stroke in the same
 * way, and then nothing was pressed. A finger that was lost (not tracked, a menu opened) lifts off the screen: nothing it held
 * down is clicked, and what it carried goes back.
 */
public final class VrStrokes implements VrTaps.Glass {
    private final VrDisplay.Surface surface;
    private final float help;
    private final VrTaps taps = new VrTaps();
    private Vector2f point;
    private final Vector2f start = new Vector2f();
    private final Vector2f last = new Vector2f(VrDisplay.OFF, VrDisplay.OFF);
    private boolean down;
    private boolean moved;
    private boolean ended;
    private boolean lost;

    /** @param help how far from a small thing a touch still counts for it, the screen's pixels */
    public VrStrokes(float help, VrDisplay.Surface surface) {
        this.help = help;
        this.surface = surface;
    }

    /** What the finger did, as Diegesis tells it, after the {@link #frame} it did it in. */
    public void stroke(SceneEvent.Stroke.Phase phase) {
        if (phase == SceneEvent.Stroke.Phase.START) {
            lift();
            if (point != null) {
                down = true;
                moved = false;
                start.set(point);
                Vector2f on = near(point);
                taps.feed(FingerTouch.Phase.DOWN, false, on.x, on.y, 0.0F, this);
            }
        } else if (phase == SceneEvent.Stroke.Phase.END && down) {
            ended = true;
            lost = point == null;
        }
    }

    /** Once a frame: where a finger is on the screen, or a hand points at; null for nowhere. */
    public void frame(Vector2f at, float seconds) {
        lift();
        point = at;
        if (!down) {
            taps.feed(FingerTouch.Phase.AWAY, false, VrDisplay.OFF, VrDisplay.OFF, seconds, this);
        } else if (at != null) {
            moved |= !at.equals(start);
            Vector2f on = moved ? at : near(at);
            taps.feed(moved ? FingerTouch.Phase.DRAG : FingerTouch.Phase.HOLD, false, on.x, on.y, seconds, this);
        }
        if (at != null) {
            last.set(at);
        }
    }

    /** The finger that came up in the last frame. */
    private void lift() {
        if (!ended) {
            return;
        }
        taps.feed(FingerTouch.Phase.UP, !moved && !lost, last.x, last.y, 0.0F, this);
        ended = false;
        down = false;
        lost = false;
    }

    /** Where the cursor is, or null for off the screen: what is carried stays where the finger was. */
    public Vector2f cursor() {
        if (point == null) {
            return surface.carries() && last.x >= 0.0F ? new Vector2f(last) : null;
        }
        if (isScrolling()) {
            // The rows go by under the finger: none of them is meant.
            return null;
        }
        return down && moved || surface.carries() ? new Vector2f(point) : near(point);
    }

    /** What a touch would press now, or null. */
    public Object over() {
        Vector2f on = point == null || isScrolling() ? null : near(point);
        return on == null ? null : surface.at(on.x, on.y);
    }

    private boolean isScrolling() {
        return down && moved && taps.isOnList();
    }

    private Vector2f near(Vector2f at) {
        return VrSnap.nearest(at.x, at.y, help, surface);
    }

    /** The station is left: a touch under way comes to nothing. */
    public void leave() {
        taps.reset();
        down = false;
        ended = false;
        point = null;
        last.set(VrDisplay.OFF, VrDisplay.OFF);
    }

    public boolean isDown() {
        return down;
    }

    @Override
    public boolean scrolls(float x, float y) {
        return surface.scrolls(x, y);
    }

    @Override
    public void press(float x, float y) {
        if (surface.typing() && !surface.typesAt(x, y)) {
            surface.stopTyping();
        }
        surface.press(x, y);
    }

    @Override
    public void drag(float x, float y, float movedX, float movedY) {
        if (surface.carries() && point != null) {
            // What is carried is at the finger itself, not where the touch would have taken a window.
            surface.drag(point.x, point.y, movedX, movedY);
        } else {
            surface.drag(x, y, movedX, movedY);
        }
    }

    @Override
    public void release(float x, float y) {
        if (lost) {
            surface.release(VrDisplay.OFF, VrDisplay.OFF);
        } else if (surface.carries() && moved) {
            Vector2f on = near(last);
            surface.release(on.x, on.y);
        } else {
            surface.release(x, y);
        }
    }

    @Override
    public void scroll(float pixels) {
        surface.scroll(pixels);
    }
}
