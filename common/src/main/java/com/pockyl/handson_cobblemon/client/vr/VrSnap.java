package com.pockyl.handson_cobblemon.client.vr;

import org.joml.Vector2f;

/**
 * Helps a finger onto small things (VR): a touch on nothing counts for the nearest thing within a small radius. What there is, is
 * asked point by point, so it works for any screen that can say what lies under a place. Plain numbers in the screen's pixels.
 */
public final class VrSnap {
    /** The places asked: rings a pixel apart, so many on each. */
    private static final int AROUND = 16;

    /** What lies under a place of the screen, or null. */
    @FunctionalInterface
    public interface Things {
        Object at(float x, float y);
    }

    private VrSnap() {
    }

    /** The place itself when something is there or nothing is near, else the nearest place within {@code radius} that has something. */
    public static Vector2f nearest(float x, float y, float radius, Things things) {
        if (things.at(x, y) != null) {
            return new Vector2f(x, y);
        }
        for (float ring = 1.0F; ring <= radius; ring += 1.0F) {
            for (int i = 0; i < AROUND; i++) {
                double angle = 2.0 * Math.PI * i / AROUND;
                float px = x + ring * (float) Math.cos(angle);
                float py = y + ring * (float) Math.sin(angle);
                if (things.at(px, py) != null) {
                    return new Vector2f(px, py);
                }
            }
        }
        return new Vector2f(x, y);
    }
}
