package com.pockyl.handson_cobblemon.touch;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * What a real hand (VR) does to the Pokemon under it, in place of the rhythm of {@link PetGesture}: the head leans the way
 * the palm goes and into the side it lies on, gives under a palm that presses and comes up after one that lifts, and the
 * strokes are counted by the way the palm went over the fur. All of it is eased, so the steps of a tracked hand are not seen.
 *
 * <p>It is told where the palm is over the head as the Pokemon's own animation holds it, without the lean made here: the lean
 * never comes back in as a movement of the hand.
 */
public final class PetPalm {
    /** The lean is eased twice over about this long (ticks): it starts and ends without a jerk. */
    private static final float EASE = 1.6F;
    /** How much of the lean comes from the palm's movement and from the side it lies on. */
    private static final double BY_MOTION = 0.65;
    private static final double BY_SIDE = 0.35;
    /** A palm this fast (blocks a tick; 0.45 a second) takes the head along in full. */
    private static final double FULL_SPEED = 0.022;
    /** The palm lies on the fur at this height (blocks), presses in full this much deeper and has lifted in full this much higher. */
    private static final double LIES_AT = 0.05;
    private static final double PRESSES = 0.12;
    private static final double LIFTS = 0.12;
    /** One stroke is this many head sizes of the palm's way, at least this long (blocks), and takes at least this long (ticks). */
    private static final double STROKE_OF_SIZE = 1.2;
    private static final double STROKE_LEAST = 0.14;
    private static final float STROKE_TICKS = 12.0F;
    /** Real petting, which the Pokemon answers: this long on the fur (ticks) and this many strokes; less is a brush. */
    static final float ANSWERS_AFTER = 20.0F;
    static final float ANSWERS_STROKES = 0.5F;
    /** The count starts a little over nothing: the eyes close as soon as a hand lies there. */
    private static final float BEGUN = 0.01F;

    /**
     * The palm on the fur at one moment.
     *
     * @param motion how it moves over the Pokemon in the world (blocks a tick)
     * @param speed  how fast it goes over the fur (blocks a tick)
     * @param side   where on the head it lies, from its middle: level, in the world, 1 at the head's side
     * @param above  how far it is over the fur (blocks), less than zero inside the head
     * @param size   the head's size (blocks)
     * @param fur    the point of the fur under it, from the Pokemon's feet, in the world
     * @param normal which way the fur faces there
     */
    public record Touch(Vec3 motion, double speed, Vec3 side, double above, double size, Vec3 fur, Vec3 normal) {
    }

    private Vec3 lean = Vec3.ZERO;
    private Vec3 leanGoal = Vec3.ZERO;
    private double press;
    private double pressGoal;
    private double lift;
    private double liftGoal;
    private float strokes;
    private float strokesAtTick;
    private float strokesBefore;
    private float onFor;
    private Vec3 fur = Vec3.ZERO;
    private Vec3 normal = new Vec3(0.0, 1.0, 0.0);

    /** {@code strokes}: given by the use key before the hand came. */
    public PetPalm(float strokes) {
        this.strokes = Math.max(BEGUN, strokes);
        strokesAtTick = this.strokes;
        strokesBefore = this.strokes;
    }

    /** The palm now, null while it is off the fur; {@code passed}: since the last time (ticks). */
    public void feed(Touch touch, float passed) {
        if (passed <= 0.0F) {
            return;
        }
        Vec3 leanTo = Vec3.ZERO;
        double pressTo = 0.0;
        double liftTo = 0.0;
        if (touch != null) {
            Vec3 along = new Vec3(touch.motion.x, 0.0, touch.motion.z);
            leanTo = within(within(along.scale(1.0 / FULL_SPEED)).scale(BY_MOTION).add(within(touch.side).scale(BY_SIDE)));
            pressTo = Mth.clamp((LIES_AT - touch.above) / PRESSES, 0.0, 1.0);
            liftTo = Mth.clamp((touch.above - LIES_AT) / LIFTS, 0.0, 1.0);
            onFor += passed;
            if (touch.speed >= VrStroke.RESTS_BELOW) {
                double way = touch.speed * passed / Math.max(STROKE_LEAST, STROKE_OF_SIZE * touch.size);
                strokes += (float) Math.min(way, passed / STROKE_TICKS);
            }
            fur = touch.fur;
            normal = touch.normal;
        }
        double follow = 1.0 - Math.exp(-passed / EASE);
        leanGoal = leanGoal.lerp(leanTo, follow);
        lean = lean.lerp(leanGoal, follow);
        pressGoal = Mth.lerp(follow, pressGoal, pressTo);
        press = Mth.lerp(follow, press, pressGoal);
        liftGoal = Mth.lerp(follow, liftGoal, liftTo);
        lift = Mth.lerp(follow, lift, liftGoal);
    }

    private static Vec3 within(Vec3 lean) {
        double length = lean.length();
        return length <= 1.0 ? lean : lean.scale(1.0 / length);
    }

    /** End of a tick: what happens at a moment of a stroke is looked for between the last two. */
    void tick() {
        strokesBefore = strokesAtTick;
        strokesAtTick = strokes;
    }

    /** Which way the head leans, level, in the world; its length is how much, up to 1. */
    public Vec3 lean() {
        return lean;
    }

    /** How hard the palm presses, 0 to 1. */
    public float press() {
        return (float) press;
    }

    /** How far the palm has come off the fur without leaving it, 0 to 1. */
    public float lift() {
        return (float) lift;
    }

    public float strokes() {
        return strokes;
    }

    float strokesBefore() {
        return strokesBefore;
    }

    /** The fur under the palm, from the Pokemon's feet, before the Pokemon leans. */
    Vec3 fur() {
        return fur;
    }

    Vec3 normal() {
        return normal;
    }

    /** Whether this was petting and not a brush in passing: the Pokemon answers when the hand leaves. */
    public boolean isAnswered() {
        return onFor >= ANSWERS_AFTER && strokes >= ANSWERS_STROKES;
    }
}
