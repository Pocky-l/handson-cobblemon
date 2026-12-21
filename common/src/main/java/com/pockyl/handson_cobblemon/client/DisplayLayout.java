package com.pockyl.handson_cobblemon.client;

import org.joml.Vector2f;

/**
 * Where Cobblemon's Pokedex screen lies on the device. The screen has two blue panels side by side, split by a line down
 * its middle, which is where the device's hinge is: the left panel goes onto the left half's display, the right panel onto
 * the right one. Only the blue is shown, cut along its own outline; the screen's red frame is left out, the device is the
 * frame. The displays are the device model's own two screens.
 *
 * <p>Device units are the model's pixels on a half's face, as if that half lay flat: x 0 to 16 across (hinge at 8), z 0 to
 * 16 from the top edge down.
 */
public final class DisplayLayout {
    /**
     * The Pokedex screen's own size and its blue in its pixels: the blue runs from its outline at x 18 to the one at x 326
     * and from y 13 to its bottom outline at y 195. Each panel takes its own outline on both sides, so the middle line
     * (x 172) is on both.
     */
    public static final int SCREEN_WIDTH = 345;
    public static final int SCREEN_HEIGHT = 207;
    public static final int BLUE_LEFT = 18;
    public static final int BLUE_RIGHT = 327;
    public static final int BLUE_TOP = 13;
    public static final int BLUE_BOTTOM = 196;
    public static final int LEFT_PANEL_END = 173;
    public static final int RIGHT_PANEL_START = 172;
    /**
     * The gap between the screen's two header tabs, where its frame comes down to y 17; the screen's region name and counts
     * are not there, so it is filled with the header's blue.
     */
    public static final int NOTCH_LEFT = 103;
    public static final int NOTCH_RIGHT = 242;
    public static final int NOTCH_BOTTOM = 17;

    /**
     * The displays are the model's own screens, from their outer edges to the hinge: the device's red frame stays around
     * them, its lights beside the left one, its grey grips out at the far edges.
     */
    public static final float LEFT_DISPLAY_FROM = 1.996F;
    public static final float HINGE = 8.0F;
    public static final float RIGHT_DISPLAY_TO = 14.004F;
    public static final float DISPLAY_TOP = 3.975F;
    public static final float DISPLAY_BOTTOM = 12.025F;
    /**
     * The screen's rows on a display: the panels keep their own proportions across, so the display is a little taller
     * than the blue. Above and below the blue the device's frame is drawn on over the display (from {@code BLUE_FROM_Z} up
     * and {@code BLUE_TO_Z} down, model pixels), so the blue meets the frame at its outline on all four sides, as across.
     */
    private static final float ROWS = (DISPLAY_BOTTOM - DISPLAY_TOP) / (HINGE - LEFT_DISPLAY_FROM) * (LEFT_PANEL_END - BLUE_LEFT);
    public static final float SHOWN_TOP = (BLUE_TOP + BLUE_BOTTOM - ROWS) / 2.0F;
    public static final float SHOWN_BOTTOM = (BLUE_TOP + BLUE_BOTTOM + ROWS) / 2.0F;
    public static final float BLUE_FROM_Z = DISPLAY_TOP + (BLUE_TOP - SHOWN_TOP) / ROWS * (DISPLAY_BOTTOM - DISPLAY_TOP);
    public static final float BLUE_TO_Z = DISPLAY_TOP + (BLUE_BOTTOM - SHOWN_TOP) / ROWS * (DISPLAY_BOTTOM - DISPLAY_TOP);

    /** A point off the displays: far outside the screen, so nothing on it is hovered. */
    public static final Vector2f OFF_SCREEN = new Vector2f(-10000.0F, -10000.0F);

    private DisplayLayout() {
    }

    /** True when a point of a half's face lies on that half's display. */
    public static boolean onDisplay(boolean left, float deviceX, float deviceZ) {
        if (deviceZ < DISPLAY_TOP || deviceZ > DISPLAY_BOTTOM) {
            return false;
        }
        return left ? deviceX >= LEFT_DISPLAY_FROM && deviceX <= HINGE : deviceX >= HINGE && deviceX <= RIGHT_DISPLAY_TO;
    }

    /** The screen's pixel under a point of a half's display. */
    public static Vector2f toScreen(boolean left, float deviceX, float deviceZ) {
        float y = SHOWN_TOP + (deviceZ - DISPLAY_TOP) / (DISPLAY_BOTTOM - DISPLAY_TOP) * (SHOWN_BOTTOM - SHOWN_TOP);
        float x = left
                ? BLUE_LEFT + (deviceX - LEFT_DISPLAY_FROM) / (HINGE - LEFT_DISPLAY_FROM) * (LEFT_PANEL_END - BLUE_LEFT)
                : RIGHT_PANEL_START + (deviceX - HINGE) / (RIGHT_DISPLAY_TO - HINGE) * (BLUE_RIGHT - RIGHT_PANEL_START);
        return new Vector2f(x, y);
    }
}
