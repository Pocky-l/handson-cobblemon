package com.pockyl.handson_cobblemon.touch;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * One player's hand on one Pokemon, as a timeline in game ticks: the player settles into a stance where it stands (sits,
 * kneels or stands, {@link PetBody.Stance}) while the hand reaches out, strokes for as long as it is held (at least one
 * stroke, so a click is a single pat) and goes back; the player stays settled a moment longer and then gets up. Strokes
 * run on their own clock from the moment of contact; the reach and the way back are an envelope over them, so letting
 * go mid-stroke still moves as one motion. Another player's hand waits until the relayed start finds that player near.
 *
 * <p>Going back, the hand leaves from where it was on the Pokemon ({@link #leave}), so a Pokemon that walks on, turns
 * or hops is not chased by a hand on its way back; turned round, it blends from there to the spot again.
 *
 * <p>Clicks never restart anything. A click while the hand strokes asks for one more pat: the hand stays to the end of
 * the next press. A click while it goes back turns it round from where it is, at the speed it has, and a click while
 * the player is still settled finds it there, so the hand and the body never jump or kink: each change is a cubic that
 * starts with the place and speed it had.
 */
final class PetGesture {
    /** The hand comes out in under half a second and goes back a little slower: a soft touch, not a grab. */
    static final float REACH_TICKS = 8.0F;
    static final float WITHDRAW_TICKS = 9.0F;
    /**
     * A hand the Pokemon slipped from goes back in this many ticks, starting at this many times the even speed (the
     * cubic then slows to rest without overshooting: its speed is 1.5 (u^2 - 1) of the even one).
     */
    private static final float SLIP_TICKS = 7.0F;
    private static final float SLIP_START = 1.5F;
    /** One stroke, a full second: a slow slide along the fur with the palm pressed, then back over it lifted. */
    static final float STROKE_TICKS = 20.0F;
    static final float PRESS_PART = 0.6F;
    /**
     * Settling into the stance and getting up from it (ticks): slower than the hand, as a body is. Sitting down takes
     * longer and the hand waits for part of it, so it reaches out from the seat, not from a falling body; in one's own
     * first-person view the seat is not seen and the view does not go down, so there the hand goes at once.
     */
    private static final float SETTLE_TICKS = 14.0F;
    private static final float SIT_TICKS = 15.0F;
    private static final float SIT_HAND_AFTER = 7.0F;
    private static final float GET_UP_TICKS = 16.0F;
    /** The player stays settled this long after the hand is back, so a next click finds it still sitting (ticks). */
    private static final float LINGER_TICKS = 14.0F;
    /** A change that starts part of the way still takes at least this share of its full time. */
    private static final float MIN_PART = 0.35F;
    /** A click while stroking keeps the hand at least this much of a stroke longer. */
    private static final float CLICK_MORE = 0.25F;

    final int actorId;
    final int targetId;
    final boolean local;
    /** Since when the player has turned to this Pokemon (game ticks): the click, or the relayed start. */
    final float noticedAt;
    PetSpot spot;
    PetBody.Stance stance = PetBody.Stance.KNEEL;
    float startedAt;
    /** Another player's hand, relayed before that player is near enough: the hand has not left yet. */
    private boolean waiting;
    private boolean reaching = true;
    private final Ease hand = new Ease();
    private final Ease settled = new Ease();
    private float letGoAt = -1.0F;
    /** The hand has been on the Pokemon at least once. */
    private boolean touched;
    /** The hand stays at least until this moment once it is let go: the end of the press of the last pat asked for. */
    private float patUntil;
    /** Where the Pokemon's feet were when the hand got onto it: one that walks off from there is let go. */
    Vec3 touchedFeet;
    /** Since when the spot has been out of the arm's reach without the hand letting go of it, or negative. */
    float outSince = -1.0F;
    /** The Pokemon walked off from under the hand: it ignored the player, so it gives no answer (hop, hearts, cry). */
    boolean walkedOff;
    /** Where the palm left the Pokemon, and the surface's normal there (world): the hand goes back from there. */
    private Vec3 leftPalm;
    private Vec3 leftNormal;
    /** Turned round on its way back: since when, and from where, the palm blends back onto the spot. */
    private float returnAt = -1.0F;
    private Vec3 returnPalm;
    private Vec3 returnNormal;
    /** The real hand (VR) on the Pokemon, whose movement the Pokemon answers instead of the rhythm; null without one. */
    PetPalm palm;
    private boolean byPalm;
    /** How much of the answer is to the real hand: it blends between that and the rhythm. */
    private final Ease palmShare = new Ease();

    PetGesture(int actorId, int targetId, boolean local, PetSpot spot, PetBody.Stance stance, float now, boolean waiting) {
        this.actorId = actorId;
        this.targetId = targetId;
        this.local = local;
        this.spot = spot;
        this.stance = stance;
        this.noticedAt = now;
        this.waiting = waiting;
        start(now);
    }

    /** Another player has come near enough: the hand goes out to the spot from there, the body settles. */
    void begin(PetSpot spot, PetBody.Stance stance, float now) {
        this.spot = spot;
        this.stance = stance;
        this.waiting = false;
        start(now);
    }

    private void start(float now) {
        boolean sit = stance == PetBody.Stance.SIT;
        boolean seatSeen = !local || !Minecraft.getInstance().options.getCameraType().isFirstPerson();
        startedAt = now + (sit && seatSeen ? SIT_HAND_AFTER : 0.0F);
        hand.set(startedAt, 0.0F, 0.0F, 1.0F, REACH_TICKS);
        settled.set(now, 0.0F, 0.0F, 1.0F, sit ? SIT_TICKS : SETTLE_TICKS);
        patUntil = startedAt + REACH_TICKS + STROKE_TICKS * PRESS_PART;
    }

    boolean isWaiting() {
        return waiting;
    }

    /**
     * A real hand has begun to pet the Pokemon: from now on it answers that hand. A gesture just begun has no body to settle;
     * one the use key began, or whose hand goes back, blends over from where it is.
     */
    void toPalm(float now, boolean fresh) {
        if (fresh) {
            palm = new PetPalm(0.0F);
            palmShare.set(now, 1.0F, 0.0F, 1.0F, 0.0F);
            hand.set(now, 0.0F, 0.0F, 1.0F, REACH_TICKS);
            settled.set(now, 0.0F, 0.0F, 0.0F, 0.0F);
        } else if (!byPalm) {
            palm = new PetPalm(strokes(now));
            palmShare.retarget(now, 1.0F, REACH_TICKS);
        }
        byPalm = true;
        letGoAt = -1.0F;
        waiting = false;
        if (!reaching) {
            reaching = true;
            hand.retarget(now, 1.0F, REACH_TICKS);
            leftPalm = null;
            leftNormal = null;
            touchedFeet = null;
            walkedOff = false;
        }
    }

    /** The use key takes over from a real hand that has left: the rhythm goes on from its strokes. */
    private void toKey(float now) {
        float strokes = strokes(now);
        byPalm = false;
        startedAt = now - REACH_TICKS - STROKE_TICKS * strokes;
        palmShare.retarget(now, 0.0F, REACH_TICKS);
    }

    /** Whether a real hand pets, not the use key's. */
    boolean isByPalm() {
        return byPalm;
    }

    /** How much of what the Pokemon does answers the real hand, 0 to 1. */
    float palmShare(float now) {
        return palm == null ? 0.0F : palmShare.value(now);
    }

    /** The hand is let go: it finishes the press of the pats asked for, then goes back. */
    void letGo(float now) {
        if (reaching && !waiting && letGoAt < 0.0F) {
            letGoAt = Math.max(now, patUntil);
        }
    }

    /** A click while the hand is on the Pokemon: one more pat, carried on from where the stroke is. */
    void extend(float now) {
        if (waiting || !reaching) {
            return;
        }
        patUntil = Math.max(patUntil, pressEndAfter(now + STROKE_TICKS * CLICK_MORE));
        if (letGoAt >= 0.0F) {
            letGoAt = Math.max(letGoAt, patUntil);
        }
    }

    /** Goes back at once, without finishing the stroke: the Pokemon or the player can no longer be touched. */
    void breakOff(float now) {
        letGoAt = -1.0F;
        if (waiting) {
            waiting = false;
            reaching = false;
            hand.set(now, 0.0F, 0.0F, 0.0F, 0.0F);
            settled.set(now, 0.0F, 0.0F, 0.0F, 0.0F);
            return;
        }
        if (reaching) {
            reaching = false;
            hand.retarget(now, 0.0F, WITHDRAW_TICKS);
        }
    }

    /**
     * The Pokemon left the hand (walked off, out of the arm's reach or out of sight): the hand pulls back at once and a
     * little quicker, already moving at the start and settling at rest, instead of hanging a moment where the head was.
     */
    void slipOff(float now) {
        letGoAt = -1.0F;
        if (waiting || !reaching || hand.speed(now) > 0.0F) {
            // Still on its way out: it turns round from the speed it has, without a kink.
            breakOff(now);
            return;
        }
        reaching = false;
        float value = hand.value(now);
        float ticks = SLIP_TICKS * Math.max(value, MIN_PART);
        hand.set(now, value, -SLIP_START * value / ticks, 0.0F, ticks);
    }

    /** The player moved or was hurt: the hand goes back and the body gets up at once, both smoothly. */
    void quit(float now) {
        breakOff(now);
        if (settled.to > 0.0F) {
            settled.retarget(now, 0.0F, GET_UP_TICKS);
        }
    }

    /** Held again while going back: the hand turns round from where it is and gives one more pat. */
    void holdAgain(float now) {
        letGoAt = -1.0F;
        if (!reaching && !waiting) {
            if (byPalm) {
                toKey(now);
            }
            reaching = true;
            hand.retarget(now, 1.0F, REACH_TICKS);
            if (settled.to < 1.0F) {
                settled.retarget(now, 1.0F, SETTLE_TICKS);
            }
            patUntil = Math.max(patUntil, pressEndAfter(now + hand.ticks));
            // The hand turns round where it was going back from and blends onto the spot as it comes; the Pokemon's
            // place is measured anew from the next touch.
            if (leftPalm != null) {
                returnAt = now;
                returnPalm = leftPalm;
                returnNormal = leftNormal;
            }
            leftPalm = null;
            leftNormal = null;
            touchedFeet = null;
            walkedOff = false;
        }
    }

    /**
     * Going back: the palm and normal the hand leaves from, kept from the first moment it was asked for after letting go,
     * whatever the Pokemon does next ({@code palm} and {@code normal} are where the spot is now).
     */
    Vec3[] leave(Vec3 palm, Vec3 normal) {
        if (leftPalm == null) {
            leftPalm = palm;
            leftNormal = normal;
            returnAt = -1.0F;
            returnPalm = null;
        }
        return new Vec3[] {leftPalm, leftNormal};
    }

    /** The spot itself, or, just after turning round on the way back, a blend from where the hand left onto it. */
    Vec3[] comeBack(Vec3 palm, Vec3 normal, float now) {
        if (returnAt < 0.0F || returnPalm == null) {
            return new Vec3[] {palm, normal};
        }
        float u = (now - returnAt) / REACH_TICKS;
        if (u >= 1.0F) {
            returnAt = -1.0F;
            returnPalm = null;
            return new Vec3[] {palm, normal};
        }
        double k = smootherstep(u);
        Vec3 blended = returnNormal.lerp(normal, k);
        return new Vec3[] {returnPalm.lerp(palm, k),
                blended.lengthSqr() < 1.0E-6 ? normal : blended.normalize()};
    }

    void tick(float now) {
        if (!waiting && reaching && hand.value(now) >= 0.95F) {
            touched = true;
        }
        if (letGoAt >= 0.0F && now >= letGoAt) {
            breakOff(letGoAt);
        }
        if (!reaching && !waiting && settled.to > 0.0F && now - (hand.at + hand.ticks) >= LINGER_TICKS) {
            settled.retarget(now, 0.0F, GET_UP_TICKS);
        }
    }

    boolean isReaching() {
        return reaching;
    }

    boolean touched() {
        return touched;
    }

    boolean isOver(float now) {
        return !reaching && !waiting && hand.done(now) && settled.to <= 0.0F && settled.done(now);
    }

    /** The hand's place between rest (0) and the Pokemon (1): starts and ends at rest, turns round without a kink. */
    float contact(float now) {
        return waiting ? 0.0F : hand.value(now);
    }

    /** How far the body has settled into its stance, 0 standing as the game has it, 1 settled (less reaching out). */
    float settled(float now) {
        return waiting ? 0.0F : settled.value(now);
    }

    /** Strokes since contact, fractional; negative while the hand is still on its way. */
    float strokes(float now) {
        if (waiting) {
            return -1.0F;
        }
        return byPalm ? palm.strokes() : (now - startedAt - REACH_TICKS) / STROKE_TICKS;
    }

    /** The strokes a tick ago. */
    float strokesBefore(float now) {
        return byPalm ? palm.strokesBefore() : strokes(now - 1.0F);
    }

    /** The first moment at or after {@code at} when a stroke's press ends. */
    private float pressEndAfter(float at) {
        float strokes = (at - startedAt - REACH_TICKS) / STROKE_TICKS;
        int stroke = Math.max(0, Mth.ceil(strokes - PRESS_PART));
        return startedAt + REACH_TICKS + STROKE_TICKS * (stroke + PRESS_PART);
    }

    /**
     * A value easing to a target along a cubic that starts with the value and speed it had, so turning round midway
     * keeps it smooth; it starts and ends at rest.
     */
    private static final class Ease {
        private float at;
        private float from;
        private float speed;
        private float to;
        private float ticks;

        void set(float now, float from, float speed, float to, float ticks) {
            this.at = now;
            this.from = from;
            this.speed = speed;
            this.to = to;
            this.ticks = ticks;
        }

        /** Heads for {@code target} from where it is now, in a share of {@code fullTicks} as long as the way left. */
        void retarget(float now, float target, float fullTicks) {
            float value = value(now);
            set(now, value, speed(now), target, fullTicks * Math.max(Math.abs(target - value), MIN_PART));
        }

        boolean done(float now) {
            return now - at >= ticks;
        }

        float value(float now) {
            if (ticks <= 0.0F) {
                return to;
            }
            float u = Mth.clamp((now - at) / ticks, 0.0F, 1.0F);
            float u2 = u * u;
            float u3 = u2 * u;
            float value = (2.0F * u3 - 3.0F * u2 + 1.0F) * from + (u3 - 2.0F * u2 + u) * ticks * speed
                    + (3.0F * u2 - 2.0F * u3) * to;
            return Mth.clamp(value, 0.0F, 1.0F);
        }

        /** How fast the value changes now (per tick). */
        float speed(float now) {
            if (ticks <= 0.0F || now - at >= ticks) {
                return 0.0F;
            }
            float u = Mth.clamp((now - at) / ticks, 0.0F, 1.0F);
            float u2 = u * u;
            float slope = (6.0F * u2 - 6.0F * u) * from + (3.0F * u2 - 4.0F * u + 1.0F) * ticks * speed
                    + (6.0F * u - 6.0F * u2) * to;
            return slope / ticks;
        }
    }

    /** Where along the stroke the palm is, 0 at its start to 1 at its end. */
    static float slide(float strokes) {
        if (strokes <= 0.0F) {
            return 0.0F;
        }
        float u = strokes - Mth.floor(strokes);
        return u < PRESS_PART ? smootherstep(u / PRESS_PART) : 1.0F - smootherstep((u - PRESS_PART) / (1.0F - PRESS_PART));
    }

    /** How hard the palm presses, 0 to 1: a soft bump over the slide. */
    static float press(float strokes) {
        if (strokes <= 0.0F) {
            return 0.0F;
        }
        float u = strokes - Mth.floor(strokes);
        return u < PRESS_PART ? bump(u / PRESS_PART) : 0.0F;
    }

    /** How high the hand is lifted on its way back over the fur, 0 to 1. */
    static float lift(float strokes) {
        if (strokes <= 0.0F) {
            return 0.0F;
        }
        float u = strokes - Mth.floor(strokes);
        return u < PRESS_PART ? 0.0F : bump((u - PRESS_PART) / (1.0F - PRESS_PART));
    }

    static float smootherstep(float x) {
        float t = Mth.clamp(x, 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    /** A hump from 0 to 1 and back with flat ends, so a curve built of them has no kinks. */
    static float bump(float x) {
        float s = Mth.sin(Mth.clamp(x, 0.0F, 1.0F) * Mth.PI);
        return s * s;
    }
}
