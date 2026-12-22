package com.pockyl.handson_cobblemon.station;

/**
 * The soup taken round by a ladle in a tracked hand: fed with where the ladle's foot is, it says how fast the soup turns. The soup
 * takes the ladle's pace up slowly and runs on after it, as at Hands-On Delight's pot. No client types: tested without a headset.
 */
public final class PotStir {
    /** The foot this fast (pixels a second) takes the soup round at its full pace, and that pace (radians a second). */
    private static final float FULL_SPEED = 7.0F;
    private static final float FULL_TURN = 1.5F;
    private static final float TAKE_UP = 2.5F;
    private static final float TURN_ABOUT = 1.5F;
    private static final float HALF_LIFE = 0.9F;
    /** Steps shorter than this are a hand's tremble, not a stir. */
    private static final float STILL = 0.005F;
    private static final float SPENT = 0.004F;

    private boolean in;
    private float x;
    private float z;
    private float swirl;
    private float way = 1.0F;

    /**
     * A frame with the ladle's foot at {@code x, z} (pixels from the pot's middle), {@code inSoup} when it is under the surface.
     * How far it was drawn through the soup in this frame, pixels.
     */
    public float feed(float x, float z, boolean inSoup, float dt) {
        float moved = 0.0F;
        if (inSoup && in && dt > 0.0F) {
            float stepX = x - this.x;
            float stepZ = z - this.z;
            moved = (float) Math.hypot(stepX, stepZ);
            if (moved < STILL) {
                moved = 0.0F;
            } else {
                // Which way round: the sign of the step's turn about the pot's middle.
                float across = this.x * stepZ - this.z * stepX;
                if (Math.abs(across) > 1.0e-3F) {
                    way += (Math.signum(across) - way) * Math.min(1.0F, dt * TURN_ABOUT);
                }
                float wanted = Math.min(1.0F, moved / dt / FULL_SPEED);
                if (wanted > swirl) {
                    swirl += (wanted - swirl) * Math.min(1.0F, dt * TAKE_UP);
                }
            }
        }
        in = inSoup;
        this.x = x;
        this.z = z;
        swirl *= (float) Math.pow(0.5F, dt / HALF_LIFE);
        if (swirl < SPENT) {
            swirl = 0.0F;
        }
        return moved;
    }

    /** How fast the soup turns, radians a second, positive from +x to +z; exactly 0 in a pot nobody stirred. */
    public float current() {
        return swirl * way * FULL_TURN;
    }

    /** How much the soup is taken round, 0 to 1. */
    public float swirl() {
        return swirl;
    }

    public void still() {
        in = false;
        swirl = 0.0F;
    }
}
