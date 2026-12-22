package com.pockyl.handson_cobblemon.healing;

import net.minecraft.world.phys.Vec3;

import java.util.Arrays;

/**
 * When each ball of a heal leaves a tracked palm (VR) and when it comes back into it. A ball drops as the palm passes over its
 * place on the tray, in whatever order the hand goes; the ones it did not lay go by themselves in time to be down before
 * Cobblemon's heal ends. After the heal the balls hop into a palm held over the tray, and fly to a hand that is elsewhere.
 *
 * <p>Fed with where the palm is, frame by frame; knows nothing of the game. Times are ticks, {@link #NEVER} is not yet.
 */
public final class PalmDeal {
    public static final float NEVER = Float.POSITIVE_INFINITY;
    /** The balls lie in the palm this long before the first may leave it: they are seen there even over the tray. */
    public static final float TAKEN_UP = 3.0F;
    /** What the hand has not laid by then goes by itself: the last one is down as the heal ends, 24 ticks after its start. */
    public static final float BY_ITSELF = 16.0F;
    /** Between two balls leaving: a quick hand gives a patter, not one clap. */
    private static final float GAP = 0.7F;
    private static final float GAP_BY_ITSELF = 0.5F;
    /** A ball off the palm right over its place drops, one from further off is thrown. */
    private static final float DROP = 3.0F;
    private static final float FLIGHT = 4.5F;
    /**
     * The palm lays what it passes this near to, level (blocks): along the middle of the tray it reaches both rows. Up to so far
     * over the tray and a little into the machine, which a real arm does not feel.
     */
    public static final double PASSES = 0.16;
    private static final double ABOVE = 0.6;
    private static final double INSIDE = 0.2;
    /** A palm this near to any place, level, is held over the tray. */
    private static final double OVER_TRAY = 0.28;
    /** After the heal the balls wait this long for the palm, then fly to wherever it is. */
    public static final float WAITS = 8.0F;
    private static final float HOP = 3.5F;
    private static final float RETURN = 4.5F;
    private static final float RETURN_GAP = 0.8F;
    /** The balls lie in the palm again before they are put away. */
    private static final float SHOWN = 8.0F;
    private static final float PUT_AWAY = 3.0F;

    private final Vec3[] places;
    private final float start;
    private final float[] release;
    private final float[] land;
    private final float[] leave;
    private final float[] caught;
    private final boolean[] byHand;
    private float lastRelease = Float.NEGATIVE_INFINITY;
    private float lastLeave = Float.NEGATIVE_INFINITY;
    private Vec3 before;
    private float end = NEVER;

    /** @param places where each ball lies on the tray, in the world */
    public PalmDeal(Vec3[] places, float start) {
        this.places = places.clone();
        this.start = start;
        this.release = never();
        this.land = never();
        this.leave = never();
        this.caught = never();
        this.byHand = new boolean[places.length];
    }

    private float[] never() {
        float[] times = new float[places.length];
        Arrays.fill(times, NEVER);
        return times;
    }

    /** The palm now; null while it is not tracked or has other work. */
    public void feed(Vec3 palm, float now) {
        if (end < NEVER) {
            takeBack(palm, now);
        } else if (now >= start + TAKEN_UP) {
            for (int i = 0; i < places.length; i++) {
                if (release[i] == NEVER && palm != null && passes(before == null ? palm : before, palm, places[i], PASSES)) {
                    byHand[i] = true;
                    let(i, now, GAP, DROP);
                }
            }
            for (int i = 0; i < places.length; i++) {
                if (release[i] == NEVER && now >= start + BY_ITSELF) {
                    let(i, now, GAP_BY_ITSELF, FLIGHT);
                }
            }
        }
        before = palm;
    }

    private void let(int index, float now, float gap, float flight) {
        release[index] = Math.max(now, lastRelease + gap);
        land[index] = release[index] + flight;
        lastRelease = release[index];
    }

    /** The heal is over: what is still in the palm stays there, what is in the air turns round, the rest is taken off the tray. */
    public void end(float now) {
        if (end < NEVER) {
            return;
        }
        end = now;
        for (int i = 0; i < places.length; i++) {
            if (now < release[i]) {
                release[i] = NEVER;
                leave[i] = now;
                caught[i] = now;
            } else if (now < land[i]) {
                leave[i] = now;
                caught[i] = now + RETURN;
            }
        }
    }

    private void takeBack(Vec3 palm, float now) {
        boolean over = palm != null && isOverTray(palm);
        if (!over && now < end + WAITS) {
            return;
        }
        for (int i = 0; i < places.length; i++) {
            if (leave[i] == NEVER) {
                leave[i] = Math.max(now, lastLeave + (over ? RETURN_GAP : GAP_BY_ITSELF));
                caught[i] = leave[i] + (over ? HOP : RETURN);
                lastLeave = leave[i];
            }
        }
    }

    private boolean isOverTray(Vec3 palm) {
        for (Vec3 place : places) {
            if (passes(palm, palm, place, OVER_TRAY)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a way over the tray comes near a place: judged along the way, so no frame is too long for a quick hand. */
    private static boolean passes(Vec3 from, Vec3 to, Vec3 place, double near) {
        double x = to.x - from.x;
        double z = to.z - from.z;
        double length = x * x + z * z;
        double t = length < 1.0E-9 ? 1.0 : Math.clamp(((place.x - from.x) * x + (place.z - from.z) * z) / length, 0.0, 1.0);
        Vec3 at = from.lerp(to, t);
        double above = at.y - place.y;
        return above >= -INSIDE && above <= ABOVE && Math.hypot(at.x - place.x, at.z - place.z) <= near;
    }

    /** When the ball leaves the palm. */
    public float release(int index) {
        return release[index];
    }

    /** When it is down on the tray. */
    public float land(int index) {
        return land[index];
    }

    /** Whether the hand laid it, or it went by itself. */
    public boolean isLaidByHand(int index) {
        return byHand[index];
    }

    /** When it leaves the tray again. */
    public float leave(int index) {
        return leave[index];
    }

    /** When it is back in the palm. */
    public float caught(int index) {
        return caught[index];
    }

    public float lastLanding() {
        return last(land);
    }

    public float lastCaught() {
        return last(caught);
    }

    private static float last(float[] times) {
        float last = Float.NEGATIVE_INFINITY;
        for (float time : times) {
            last = Math.max(last, time);
        }
        return last;
    }

    /** How big the ball is in the palm, 0 (not there) to 1: it grows in as it is taken up and shrinks as it is put away. */
    public float inPalm(int index, float now) {
        if (now < release[index] && end == NEVER) {
            return HealingDeal.ease((now - start - index * 0.25F) / 1.5F);
        }
        return now >= caught[index] ? 1.0F - HealingDeal.ease((now - lastCaught() - SHOWN) / PUT_AWAY) : 0.0F;
    }

    /** Whether the balls are back and put away. */
    public boolean isOver(float now) {
        return now > lastCaught() + SHOWN + PUT_AWAY;
    }
}
