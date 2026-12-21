package com.pockyl.handson_cobblemon.healing;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * One heal at one Healing Machine as the clients see it: the user's party balls go from the hand onto the tray one by one,
 * and back into the hand when the heal ends. Times are client ticks ({@link HealingDeals#now}). The whole deal fits in
 * Cobblemon's own heal (24 ticks): the last ball lands before the machine lets the party go.
 */
final class HealingDeal {
    /** An item in the main hand dips out of view before the bare hand comes up, and comes back after it. */
    static final float DIP = 2.5F;
    static final float RAISE = 4.0F;
    /** Between two balls leaving the hand. */
    static final float GAP = 2.2F;
    static final float FLIGHT = 4.5F;
    /** A landed ball settles with a small hop before Cobblemon's renderer takes it over. */
    static final float SETTLE = 1.5F;
    /** The hand waits up this long after the last ball for the heal to end, then gives up waiting. */
    static final float HOLD_MAX = 10.0F;
    static final float RETURN = 4.5F;
    static final float RETURN_STAGGER = 0.5F;
    static final float LOWER = 4.0F;
    /** A deal whose end never came (chunk left, packet lost) is dropped after this long; Cobblemon draws as it does. */
    static final float GIVE_UP = 100.0F;
    /** The wrist's flick that sends a ball: up fast, back slower. */
    private static final float FLICK_UP = 0.6F;
    private static final float FLICK_DOWN = 1.4F;

    final BlockPos pos;
    final UUID user;
    /** The tray's slot of each ball, in the order they go out (the party's order). */
    final int[] slots;
    final ItemStack[] balls;
    final float start;
    /** The local player's main hand held an item: it dips before the bare hand rises. */
    final boolean dip;
    /** The local player's hotbar slot at the start; another slot ends the hand's part. */
    final int hotbarSlot;
    /** Where each ball left the hand, fixed at the first frame it flies. */
    final Vec3[] from;
    private int sounded;
    boolean poppedBack;
    float end = Float.NaN;
    /** Decided when the heal ends: the balls fly back into the hand. */
    boolean back;
    /** The hand gave up (an attack, another hotbar slot, the player turned or walked off); the rest show as Cobblemon does. */
    float stopped = Float.NaN;

    HealingDeal(BlockPos pos, UUID user, int[] slots, ItemStack[] balls, float start, boolean dip, int hotbarSlot) {
        this.pos = pos.immutable();
        this.user = user;
        this.slots = slots;
        this.balls = balls;
        this.start = start;
        this.dip = dip;
        this.hotbarSlot = hotbarSlot;
        this.from = new Vec3[slots.length];
    }

    int count() {
        return slots.length;
    }

    float release(int index) {
        return start + (dip ? DIP : 0.0F) + RAISE + index * GAP;
    }

    float land(int index) {
        return release(index) + FLIGHT;
    }

    float lastLanding() {
        return land(count() - 1) + SETTLE;
    }

    boolean ended() {
        return !Float.isNaN(end);
    }

    boolean stopped() {
        return !Float.isNaN(stopped);
    }

    /** The ball left the hand: always before a stop, never after one. */
    boolean released(int index, float now) {
        float at = release(index);
        return now >= at && (!stopped() || at <= stopped);
    }

    /** Cobblemon's renderer must not draw this ball yet: it is still in the hand or flying. */
    boolean hidden(int index, float now) {
        if (ended()) {
            return false;
        }
        return now < land(index) + SETTLE && (!stopped() || release(index) <= stopped);
    }

    /** All balls are out of the hand, or will never leave it. */
    boolean allReleased(float now) {
        return stopped() || now >= release(count() - 1);
    }

    /** When the hand starts going down. */
    float lowerStart() {
        if (stopped()) {
            return stopped;
        }
        if (ended()) {
            return back ? end + (count() - 1) * RETURN_STAGGER + RETURN : end;
        }
        return lastLanding() + HOLD_MAX;
    }

    /** How far the dealing hand is up: 0 at rest, 1 held out to the tray. */
    float up(float now) {
        float rise = ease((now - start - (dip ? DIP : 0.0F)) / RAISE);
        float fall = ease((now - lowerStart()) / LOWER);
        return rise * (1.0F - fall);
    }

    /** How far the item in the main hand is down, out of view, while the bare hand deals. */
    float itemDown(float now) {
        if (!dip) {
            return 0.0F;
        }
        float out = ease((now - start) / DIP);
        float in = ease((now - lowerStart() - LOWER) / DIP);
        return out * (1.0F - in);
    }

    /** The ball waiting in the palm for its throw, or -1. */
    int inHand(float now) {
        if (stopped() || ended()) {
            return -1;
        }
        for (int i = 0; i < count(); i++) {
            if (now < release(i)) {
                return now >= appears(i) ? i : -1;
            }
        }
        return -1;
    }

    /** The ball in the palm grows in as it is taken up, so it never pops into the hand. */
    float inHandScale(int index, float now) {
        return ease((now - appears(index)) / 0.8F);
    }

    private float appears(int index) {
        return index == 0 ? start + (dip ? DIP : 0.0F) + RAISE * 0.45F : release(index - 1) + 0.3F;
    }

    /** The wrist's flick after the latest throw, 0 to 1. */
    float flick(float now) {
        float latest = Float.NaN;
        for (int i = 0; i < count(); i++) {
            if (released(i, now)) {
                latest = release(i);
            }
        }
        if (Float.isNaN(latest)) {
            return 0.0F;
        }
        float t = now - latest;
        if (t < FLICK_UP) {
            return Mth.sin(t / FLICK_UP * Mth.HALF_PI);
        }
        return 1.0F - ease((t - FLICK_UP) / FLICK_DOWN);
    }

    /** Balls landed since the last call, each once: their sound plays then. */
    int newLandings(float now) {
        int landed = 0;
        for (int i = 0; i < count(); i++) {
            if (released(i, now) && now >= land(i)) {
                landed = i + 1;
            }
        }
        int fresh = Math.max(0, landed - sounded);
        sounded = Math.max(sounded, landed);
        return fresh;
    }

    int sounded() {
        return sounded;
    }

    boolean finished(float now) {
        if (now > start + GIVE_UP) {
            return true;
        }
        return ended() && now > lowerStart() + LOWER + (dip ? DIP : 0.0F) + 1.0F;
    }

    static float ease(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }
}
