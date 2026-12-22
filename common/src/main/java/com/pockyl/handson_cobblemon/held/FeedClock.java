package com.pockyl.handson_cobblemon.held;

/**
 * The time a giving runs in: the game's, less what it stood still. In VR it stands still while the player's own hand has taken
 * the thing away from the Pokemon half way, and goes on where it was when the hand is back.
 */
public final class FeedClock {
    private float lost;
    private float stoppedAt = Float.NaN;
    private float since;

    /** The giving's time at the game's time {@code now} (ticks). */
    public float at(float now) {
        return Float.isNaN(stoppedAt) ? now - lost : stoppedAt;
    }

    public boolean isStopped() {
        return !Float.isNaN(stoppedAt);
    }

    /** How long (ticks) it has stood still now. */
    public float stoppedFor(float now) {
        return isStopped() ? now - since : 0.0F;
    }

    public void stop(float now) {
        if (!isStopped()) {
            stoppedAt = now - lost;
            since = now;
        }
    }

    public void goOn(float now) {
        if (isStopped()) {
            lost = now - stoppedAt;
            stoppedAt = Float.NaN;
        }
    }
}
