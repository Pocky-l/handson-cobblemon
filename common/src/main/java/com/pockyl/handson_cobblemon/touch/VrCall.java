package com.pockyl.handson_cobblemon.touch;

import net.minecraft.world.phys.Vec3;

/**
 * Tells from the pose of a real hand (VR) whether it is held out to call a Pokemon: palm up, in front of the body, below the
 * eyes, and still for a moment. Once it has called it says nothing more until the hand has been taken down. It knows neither
 * the game nor the headset.
 */
public final class VrCall {
    /** The hand is this far before the eyes and to the side at most (blocks at the player's size). */
    static final double AHEAD_FROM = 0.28;
    static final double AHEAD_TO = 0.95;
    static final double ASIDE = 0.45;
    /** And this far below them: over the hips, under the chin. */
    static final double BELOW_FROM = 0.12;
    static final double BELOW_TO = 1.1;
    /** The palm faces up at least this much (cosine), and the hand points this little up or down (sine). */
    static final double PALM_UP = 0.6;
    static final double SLOPE = 0.65;
    /** A hand held still moves no faster (blocks a tick; 0.3 a second). */
    static final double STILL = 0.015;
    /** Held already, it may waver by this much more in all of these. */
    private static final double WAVERS = 1.3;
    /** Held this long (ticks) it calls. */
    static final float HOLDS = 14.0F;
    /** Taken down for this long (ticks) it may call again. */
    static final float DOWN = 10.0F;

    /**
     * The hand at one moment, as seen from the head.
     *
     * @param from   where it is from the eyes, level: to the right, up, ahead (blocks at the player's size)
     * @param palmUp how much the palm faces up, -1 to 1
     * @param slope  how much the hand points up, -1 to 1
     * @param speed  how fast it moves (blocks a tick at the player's size)
     */
    public record Pose(Vec3 from, double palmUp, double slope, double speed) {
    }

    private boolean out;
    private float since;
    private boolean spent;

    /** The hand now; {@code pose} null when it cannot call: not tracked, not empty, busy, the player walking. */
    public void feed(Pose pose, float now) {
        boolean isOut = pose != null && isOut(pose, out ? WAVERS : 1.0);
        if (isOut != out) {
            out = isOut;
            since = now;
        }
        if (!out && now - since >= DOWN) {
            spent = false;
        }
    }

    private static boolean isOut(Pose pose, double loose) {
        Vec3 from = pose.from;
        return from.z >= AHEAD_FROM / loose && from.z <= AHEAD_TO * loose && Math.abs(from.x) <= ASIDE * loose
                && -from.y >= BELOW_FROM / loose && -from.y <= BELOW_TO * loose
                && pose.palmUp >= PALM_UP / loose && Math.abs(pose.slope) <= SLOPE * loose && pose.speed <= STILL * loose;
    }

    /** Whether the hand calls now: held out long enough and not answered yet. */
    public boolean isCalling(float now) {
        return out && !spent && now - since >= HOLDS;
    }

    /** A Pokemon was called: this hand has to be taken down before it calls again. */
    public void answered() {
        spent = true;
    }
}
