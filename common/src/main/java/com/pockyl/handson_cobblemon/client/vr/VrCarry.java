package com.pockyl.handson_cobblemon.client.vr;

/**
 * Taking a thing from its place and putting it down elsewhere by a finger (VR), on a screen that knows only clicks: one picks up,
 * the next one puts down. Both ways work: tap the thing, tap the other place; or press on it, carry it along and lift the finger
 * there. Let go of over nothing it goes back where it was.
 */
public final class VrCarry {
    /** The screen the things are on. */
    public interface Places {
        /** Something is carried now. */
        boolean carries();

        /** Whether a click there does anything: a place to take from or put down on, a button. */
        boolean isThing(float x, float y);

        void click(float x, float y);

        /** What is carried goes back where it was taken. */
        void putBack();
    }

    private final Places places;
    /** This touch picked it up. */
    private boolean took;
    /** This touch began over nothing while something was carried: where it ends decides. */
    private boolean open;
    private float fromX;
    private float fromY;

    public VrCarry(Places places) {
        this.places = places;
    }

    public void press(float x, float y) {
        boolean carried = places.carries();
        fromX = x;
        fromY = y;
        open = carried && !places.isThing(x, y);
        if (!open) {
            places.click(x, y);
        }
        took = !carried && places.carries();
    }

    /** The finger came up there: where it pressed if it never moved, a place off the screen when it was lost. */
    public void release(float x, float y) {
        if (places.carries() && (open || took && (x != fromX || y != fromY))) {
            if (places.isThing(x, y)) {
                places.click(x, y);
            } else {
                places.putBack();
            }
        }
        took = false;
        open = false;
    }
}
