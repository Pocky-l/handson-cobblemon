package com.pockyl.handson_cobblemon.healing;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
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
    /** With tracked hands (VR) the real palm says when each ball leaves and comes back; null: the times below. */
    final PalmDeal palm;
    /** The hand that has the balls: the local player's, or a VR player's seen by others; else the main one. */
    final InteractionHand hand;
    /** Round which side of that hand each ball goes, across it in the world, one long; fixed as it sets out. */
    final Vec3[] side;
    private final boolean[] heard;
    boolean poppedBack;
    float end = Float.NaN;
    /** Decided when the heal ends: the balls fly back into the hand. */
    boolean back;
    /** The hand gave up (an attack, another hotbar slot, the player turned or walked off); the rest show as Cobblemon does. */
    float stopped = Float.NaN;

    HealingDeal(BlockPos pos, UUID user, int[] slots, ItemStack[] balls, float start, boolean dip, int hotbarSlot, PalmDeal palm,
                InteractionHand hand) {
        this.pos = pos.immutable();
        this.user = user;
        this.slots = slots;
        this.balls = balls;
        this.start = start;
        this.dip = dip;
        this.hotbarSlot = hotbarSlot;
        this.from = new Vec3[slots.length];
        this.palm = palm;
        this.hand = hand;
        this.side = new Vec3[slots.length];
        this.heard = new boolean[slots.length];
    }

    int count() {
        return slots.length;
    }

    float release(int index) {
        return palm != null ? palm.release(index) : start + (dip ? DIP : 0.0F) + RAISE + index * GAP;
    }

    float land(int index) {
        return palm != null ? palm.land(index) : release(index) + FLIGHT;
    }

    float lastLanding() {
        return (palm != null ? palm.lastLanding() : land(count() - 1)) + SETTLE;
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
            return back ? lastCaught() : end;
        }
        return lastLanding() + HOLD_MAX;
    }

    /** When the last ball is back in the hand. */
    float lastCaught() {
        return palm != null ? palm.lastCaught() : end + (count() - 1) * RETURN_STAGGER + RETURN;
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

    /** A ball that landed and was not told of yet, each once, or -1: its sound plays then. */
    int newLanding(float now) {
        for (int i = 0; i < count(); i++) {
            // One that the heal's end turned round in the air never lands.
            if (!heard[i] && released(i, now) && now >= land(i) && !(land(i) > end)) {
                heard[i] = true;
                return i;
            }
        }
        return -1;
    }

    /** How many balls were heard landing. */
    int sounded() {
        int count = 0;
        for (boolean one : heard) {
            count += one ? 1 : 0;
        }
        return count;
    }

    boolean finished(float now) {
        if (now > start + GIVE_UP) {
            return true;
        }
        if (palm != null && ended()) {
            return !back || palm.isOver(now);
        }
        return ended() && now > lowerStart() + LOWER + (dip ? DIP : 0.0F) + 1.0F;
    }

    static float ease(float t) {
        float x = Mth.clamp(t, 0.0F, 1.0F);
        return x * x * (3.0F - 2.0F * x);
    }
}
