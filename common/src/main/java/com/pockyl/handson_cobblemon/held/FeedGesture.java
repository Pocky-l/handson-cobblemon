package com.pockyl.handson_cobblemon.held;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import com.pockyl.handson_cobblemon.touch.PetSkin;

import java.util.ArrayList;
import java.util.List;

/**
 * One giving by one player: the hand held out to a Pokemon (or tossing a treat from too far), and the servings it
 * carries, each one item Cobblemon gave. Once the server has said a serving went through, the hand's gesture plays: a
 * treat is eaten in two bites, a potion sprayed in three puffs, a bottle drunk, a powder sprinkled, a stone or TM pressed
 * to the Pokemon and taken in with a glow, an item given to hold taken from the palm (and what it held laid on it).
 * A serving the server never confirms is refused: the Pokemon turns away and the hand takes the item back. Clicks while the hand is out add
 * servings: the hand stays and the next item comes into it. Times are game ticks.
 */
final class FeedGesture {
    /** The hand comes out to the Pokemon, or to the throwing pose for a toss. */
    static final float REACH_TICKS = 7.0F;
    static final float WIND_TICKS = 6.0F;
    /** How long a serving waits, once the hand is out, for the server to say the Pokemon took it. */
    static final float WAIT_TICKS = 10.0F;
    /** From one bite to the next, and the length of the Pokemon's lunge at one. */
    static final float BITE_TICKS = 5.0F;
    static final float SNAP_TICKS = 4.0F;
    /** The teeth close this far into a bite: the crumbs and the sound. */
    static final float CHOMP_AT = 2.0F;
    /** A potion's puffs, this far apart; a drink and a sprinkle take this long. */
    static final float PUFF_TICKS = 4.0F;
    static final float DRINK_TICKS = 12.0F;
    static final float SPRINKLE_TICKS = 10.0F;
    /** Queued servings go quicker, so quick clicks keep pace. */
    static final float QUICK_POUR_TICKS = 4.0F;
    /** The next item comes into the hand. */
    static final float REFILL_TICKS = 3.0F;
    /** A used bottle or packet leaves the hand. */
    static final float USED_TICKS = 2.0F;
    /** After the last serving the hand stays a moment, then goes back. */
    static final float LINGER_TICKS = 3.0F;
    static final float WITHDRAW_TICKS = 8.0F;
    /** After a toss leaves the palm, the hand follows through, then goes back. */
    static final float FOLLOW_TICKS = 4.0F;
    /** The Pokemon chews after its last bite, or shakes off something bitter, a spray or a powder. */
    static final float CHEW_TICKS = 10.0F;
    static final float SHAKE_TICKS = 10.0F;
    /**
     * A stone or TM goes in from where it is held to the touch, is held there while it is taken in, then lifts off; with
     * more clicked the hand stays on and the next one comes into it there.
     */
    static final float PRESS_IN_TICKS = 3.0F;
    static final float TAKE_TICKS = 6.0F;
    static final float QUICK_TAKE_TICKS = 2.0F;
    static final float LIFT_TICKS = 3.0F;
    /** The glow where a stone or TM touched lasts this long. */
    static final float GLOW_TICKS = 7.0F;
    /** An item given to hold flies from the palm to where the Pokemon holds it (and the one it held, back) over this. */
    static final float GLIDE_TICKS = 3.0F;
    /** A refused serving: the head turned away, then the hand goes back with the item. */
    static final float REFUSE_TICKS = 14.0F;
    static final float REFUSE_HOLD_TICKS = 6.0F;
    /** A real hand is out already: the Pokemon only has to notice it. */
    static final float REAL_REACH_TICKS = 3.0F;
    /** An item to hold flies this long for every block a real palm is away, at most so long in all. */
    private static final float GLIDE_PER_BLOCK = 4.0F;
    private static final float GLIDE_MOST = 12.0F;

    final int actorId;
    final boolean local;
    final int targetId;
    final InteractionHand hand;
    /** A copy of the item as it was in the hand: it stays in the hand drawn though the stack is spent at once. */
    final ItemStack stack;
    final FeedItems.Gesture kind;
    /** Too far for the palm: the treat is tossed and caught. */
    final boolean toss;
    final float start;
    final List<Serving> servings = new ArrayList<>();

    // The hand's envelope: eased from one value to another, so a turn back mid-way starts from where the hand is.
    private float envelopeFrom;
    private float envelopeTo = 1.0F;
    private float envelopeAt;
    private float envelopeTicks;
    // How far a stone or TM is pressed in, eased the same way.
    private float pressFrom;
    private float pressTo;
    private float pressAt;
    private float pressTicks;

    /** When the head turned away from a refused serving; NaN when none was refused. */
    float refusedAt = Float.NaN;
    /** An item given to hold: what the Pokemon held, which the hand takes back (empty: nothing comes back). */
    ItemStack returned = ItemStack.EMPTY;
    /** And what its model showed before, shown until the handing; null leaves Cobblemon's own (players around). */
    ItemStack before;

    /** Standing VR: the player's own tracked hand gives, and what is seen is at the item in it, not where a drawn hand would be. */
    boolean real;
    /** Begun by holding the item to the Pokemon, with no key: a use key pressed meanwhile means this giving. */
    boolean offered;
    /** The item in the real hand, as of the last tick or frame it was seen in it. */
    VrItem item;
    /** Where a real hand pressed a stone or TM: the place on the Pokemon from its feet, which way it faces, the item there. */
    PetSkin pressedAt;
    VrItem pressedAs;
    /** Which way the Pokemon looked as a real hand came to it: it keeps still while it is given something there. */
    float headYaw = Float.NaN;
    float headPitch;
    private final FeedClock clock = new FeedClock();
    private float glideTicks = GLIDE_TICKS;

    FeedGesture(int actorId, boolean local, int targetId, InteractionHand hand, ItemStack stack, boolean toss, float start) {
        this(actorId, local, targetId, hand, stack, FeedItems.gesture(stack), toss, start);
    }

    FeedGesture(int actorId, boolean local, int targetId, InteractionHand hand, ItemStack stack, FeedItems.Gesture kind,
                boolean toss, float start) {
        this.actorId = actorId;
        this.local = local;
        this.targetId = targetId;
        this.hand = hand;
        this.stack = stack.copyWithCount(1);
        this.kind = kind != null ? kind : FeedItems.Gesture.PALM;
        this.toss = toss && this.kind.eaten();
        this.start = start;
        this.envelopeAt = start;
        this.envelopeTicks = this.toss ? WIND_TICKS : REACH_TICKS;
    }

    /** The player's own hand gives: it is out already. */
    void byRealHand(boolean held) {
        real = true;
        offered = held;
        envelopeTicks = REAL_REACH_TICKS;
    }

    /** This giving's time: every time in here, and every {@code now} asked with, is one of it. */
    float time(float now) {
        return clock.at(now);
    }

    FeedClock clock() {
        return clock;
    }

    /**
     * Whether the item has to be at its place on the Pokemon now for the giving to go on: from the server's word to the last
     * bite, puff or sip. A stone is taken in where it was pressed and an item to hold flies, wherever the hand goes.
     */
    boolean needsHand(float now) {
        if (kind.pressed() || kind == FeedItems.Gesture.HOLD || isWithdrawing()) {
            return false;
        }
        for (Serving serving : servings) {
            if (serving.isConfirmed() && (!serving.isScheduled()
                    || now < lastBite(serving) + (kind.eaten() ? CHOMP_AT : 0.0F))) {
                return true;
            }
        }
        return false;
    }

    /** The hand did not come back with what is left of the servings the server gave: the Pokemon has had them. */
    void finish(float now) {
        for (Serving serving : servings) {
            if (!serving.isConfirmed() || serving.isScheduled() && now >= itemGoneAt(serving)) {
                continue;
            }
            if (!serving.isScheduled()) {
                serving.firstBite = now;
            }
            serving.shownAt = Math.min(serving.shownAt, now);
            serving.firstBite = now - (itemGoneAt(serving) - serving.firstBite) - 1.0F;
            serving.sounds.forEach(Runnable::run);
            serving.sounds.clear();
        }
    }

    /** An item to hold flies from a real palm this far away (blocks). */
    void flyFrom(double distance) {
        glideTicks = Mth.clamp(GLIDE_TICKS + GLIDE_PER_BLOCK * (float) distance, GLIDE_TICKS, GLIDE_MOST);
    }

    float glideTicks() {
        return glideTicks;
    }

    /** One item given: clicked at {@code clicked}, used once confirmed. */
    static final class Serving {
        final float clicked;
        /** When it shows in the hand (the first one is there from the start). */
        float shownAt;
        float confirmedAt = Float.NaN;
        /** The first bite, puff, sip or shake of powder (or the release of a toss); NaN until scheduled. */
        float firstBite = Float.NaN;
        /** Another serving was already clicked when this one came due: it goes quicker, the queue keeps pace. */
        boolean quick;
        /** A stone or TM that follows a quick one, or in a real hand: the hand is on it already, so it touches as it comes. */
        boolean chained;
        /** Tossed: how long it flies, and where it left the hand in the world. */
        float flight;
        Vec3 from;
        /** The server's sound of the taking, held back to be played as it happens. */
        final List<Runnable> sounds = new ArrayList<>();

        Serving(float clicked, float shownAt) {
            this.clicked = clicked;
            this.shownAt = shownAt;
        }

        boolean isConfirmed() {
            return !Float.isNaN(confirmedAt);
        }

        boolean isScheduled() {
            return !Float.isNaN(firstBite);
        }
    }

    // ---- times of a serving

    /** The last bite or puff, the end of a drink or a sprinkle, or the catch of a toss. */
    float lastBite(Serving serving) {
        if (toss) {
            return serving.firstBite + serving.flight;
        }
        return serving.firstBite + switch (kind) {
            case PALM, BITTER -> serving.quick ? 0.0F : BITE_TICKS;
            case SPRAY -> serving.quick ? 0.0F : 2.0F * PUFF_TICKS;
            case DRINK -> serving.quick ? QUICK_POUR_TICKS : DRINK_TICKS;
            case SPRINKLE -> serving.quick ? QUICK_POUR_TICKS : SPRINKLE_TICKS;
            case PRESS, TEACH -> pressIn(serving) + (serving.quick ? QUICK_TAKE_TICKS : TAKE_TICKS);
            case HOLD -> 0.0F;
        };
    }

    /** A stone or TM touches the Pokemon: the server's sound and the glow. */
    float touchAt(Serving serving) {
        return serving.firstBite + pressIn(serving);
    }

    private static float pressIn(Serving serving) {
        return serving.chained ? 0.0F : PRESS_IN_TICKS;
    }

    /** A stone or TM pressed on by a real hand is in the Pokemon and no longer in the hand. */
    boolean isSinking(float now) {
        Serving serving = pressedAt == null ? null : inHand(now);
        return serving != null && serving.isScheduled() && now >= touchAt(serving);
    }

    /** The glow of the touch at {@code now}: 0 to 1 through it, -1 when none glows. */
    float glow(float now) {
        if (!kind.pressed()) {
            return -1.0F;
        }
        float glow = -1.0F;
        for (Serving serving : servings) {
            if (serving.isScheduled()) {
                float t = (now - touchAt(serving)) / GLOW_TICKS;
                if (t >= 0.0F && t < 1.0F) {
                    glow = t;
                }
            }
        }
        return glow;
    }

    /** When the item has left the hand: eaten, used up, or thrown (at the release). */
    float itemGoneAt(Serving serving) {
        if (toss) {
            return serving.firstBite;
        }
        if (kind.pressed()) {
            return lastBite(serving);
        }
        return lastBite(serving) + (kind.onPalm() ? CHOMP_AT : USED_TICKS);
    }

    /** An item given to hold has reached the Pokemon, and what it held the palm. */
    boolean handedOver(float now) {
        float glide = glide(now);
        return glide >= 1.0F;
    }

    /**
     * An item given to hold on its way from the palm to the Pokemon (and what it held, to the palm): 0 to 1 through the
     * flight, 1 or more once there, -1 before the Pokemon takes it (or with nothing to hand over).
     */
    float glide(float now) {
        if (kind != FeedItems.Gesture.HOLD || servings.isEmpty()) {
            return -1.0F;
        }
        Serving serving = servings.get(0);
        if (!serving.isScheduled() || now < itemGoneAt(serving)) {
            return -1.0F;
        }
        return (now - itemGoneAt(serving)) / glideTicks;
    }

    /** When the server's sound is heard: as the teeth close, at the first puff, sip or shake. */
    float soundAt(Serving serving) {
        if (toss) {
            return lastBite(serving);
        }
        if (kind.pressed()) {
            return touchAt(serving);
        }
        return serving.firstBite + (kind.onPalm() ? CHOMP_AT : kind == FeedItems.Gesture.DRINK ? 2.0F : 0.0F);
    }

    /** The puffs of a spray. */
    float[] puffs(Serving serving) {
        return serving.quick ? new float[] {serving.firstBite}
                : new float[] {serving.firstBite, serving.firstBite + PUFF_TICKS, serving.firstBite + 2.0F * PUFF_TICKS};
    }

    // ---- the hand

    /** How far out the hand is, 0 at rest, 1 at the Pokemon or in the throwing pose. */
    float contact(float now) {
        float span = envelopeTicks <= 0.0F ? 1.0F : Mth.clamp((now - envelopeAt) / envelopeTicks, 0.0F, 1.0F);
        return Mth.lerp(ease(span), envelopeFrom, envelopeTo);
    }

    boolean isWithdrawing() {
        return envelopeTo < 1.0F;
    }

    /** When the hand got (or gets) all the way out; while it is going back, never. */
    float outAt() {
        return isWithdrawing() ? Float.POSITIVE_INFINITY : envelopeAt + envelopeTicks;
    }

    /** A stone or TM goes in to the touch ({@code in}) or lifts off, from where it is. */
    void pressHand(float now, boolean in) {
        float from = press(now);
        float to = in ? 1.0F : 0.0F;
        pressFrom = from;
        pressTo = to;
        pressAt = now;
        pressTicks = (in ? PRESS_IN_TICKS : LIFT_TICKS) * Math.abs(to - from);
    }

    void withdraw(float now) {
        moveHand(now, 0.0F, WITHDRAW_TICKS);
    }

    /** A click while the hand goes back brings it out again, from where it is. */
    void comeBack(float now) {
        moveHand(now, 1.0F, toss ? WIND_TICKS : REACH_TICKS);
    }

    private void moveHand(float now, float to, float fullTicks) {
        float from = contact(now);
        envelopeFrom = from;
        envelopeTo = to;
        envelopeAt = now;
        envelopeTicks = fullTicks * Math.abs(to - from);
    }

    float handBackAt() {
        return isWithdrawing() ? envelopeAt + envelopeTicks : Float.POSITIVE_INFINITY;
    }

    /** How far into its gesture the serving in the hand is: 0 before (and holding), 1 at its end (drink, sprinkle). */
    float pour(float now) {
        Serving serving = inHand(now);
        if (serving == null || !serving.isScheduled()) {
            return 0.0F;
        }
        float span = lastBite(serving) - serving.firstBite;
        return span <= 0.0F ? 1.0F : ease(Mth.clamp((now - serving.firstBite) / span, 0.0F, 1.0F));
    }

    /** A puff's press of the spray head, or a stone or TM pressed to the Pokemon: 0 none, 1 at its depth. */
    float press(float now) {
        if (kind.pressed()) {
            float span = pressTicks <= 0.0F ? 1.0F : Mth.clamp((now - pressAt) / pressTicks, 0.0F, 1.0F);
            return Mth.lerp(ease(span), pressFrom, pressTo);
        }
        float press = 0.0F;
        for (Serving serving : servings) {
            if (serving.isScheduled() && kind == FeedItems.Gesture.SPRAY) {
                for (float puff : puffs(serving)) {
                    float t = (now - puff + 1.0F) / 3.0F;
                    if (t > 0.0F && t < 1.0F) {
                        press = Math.max(press, Mth.sin(t * Mth.PI));
                    }
                }
            }
        }
        return press;
    }

    // ---- what the hand holds

    /** The serving in the hand now, or null: the one shown and not yet gone (eaten, used or thrown). */
    Serving inHand(float now) {
        for (Serving serving : servings) {
            if (now < serving.shownAt) {
                return null;
            }
            if (!serving.isScheduled() || now < itemGoneAt(serving)) {
                return serving;
            }
        }
        return null;
    }

    /** The size of the item in the hand: it grows in as it comes, loses a bite then the rest, or leaves when used. */
    float itemScale(Serving serving, float now) {
        float grow = serving == servings.get(0) ? 1.0F : Mth.clamp((now - serving.shownAt) / REFILL_TICKS, 0.0F, 1.0F);
        float size = ease(grow);
        if (toss || !serving.isScheduled() || kind == FeedItems.Gesture.HOLD) {
            // An item given to hold stays whole until the Pokemon has it.
            return size;
        }
        if (kind.pressed()) {
            // Taken in from the touch: it shrinks into the glow while it is held there.
            float touch = touchAt(serving) + 1.0F;
            float span = Math.max(itemGoneAt(serving) - touch, 1.0F);
            return size * (1.0F - ease(Mth.clamp((now - touch) / span, 0.0F, 1.0F)));
        }
        if (!kind.eaten()) {
            return size * (1.0F - ease(Mth.clamp((now - lastBite(serving)) / USED_TICKS, 0.0F, 1.0F)));
        }
        float first = Mth.clamp(now - (serving.firstBite + CHOMP_AT) + 1.0F, 0.0F, 1.0F);
        if (serving.quick) {
            return size * (1.0F - first);
        }
        float second = Mth.clamp(now - (lastBite(serving) + CHOMP_AT) + 1.0F, 0.0F, 1.0F);
        return size * (1.0F - 0.45F * first - 0.55F * second);
    }

    /** A tossed serving in the air: 0 at the release, 1 at the mouth; -1 when none flies. */
    float flying(Serving serving, float now) {
        if (!toss || !serving.isScheduled() || now < serving.firstBite || now > lastBite(serving)) {
            return -1.0F;
        }
        return (now - serving.firstBite) / serving.flight;
    }

    // ---- the Pokemon

    /** The lunge of the bites at {@code now}: 0 none, 1 at its height. */
    float snap(float now) {
        if (!kind.onPalm()) {
            return 0.0F;
        }
        float snap = 0.0F;
        for (Serving serving : servings) {
            if (!serving.isScheduled()) {
                continue;
            }
            if (toss) {
                snap = Math.max(snap, lunge(now - (lastBite(serving) - CHOMP_AT)));
            } else {
                snap = Math.max(snap, lunge(now - serving.firstBite));
                snap = Math.max(snap, lunge(now - lastBite(serving)));
            }
        }
        return snap;
    }

    /** Flinching from a puff of spray: 0 none, 1 at its height. */
    float flinch(float now) {
        float flinch = 0.0F;
        if (kind == FeedItems.Gesture.SPRAY) {
            for (Serving serving : servings) {
                if (serving.isScheduled()) {
                    for (float puff : puffs(serving)) {
                        flinch = Math.max(flinch, lunge(now - puff));
                    }
                }
            }
        }
        return flinch;
    }

    /** Touched by a stone or TM: the Pokemon gives a little under the hand, 0 none, 1 at its height. */
    float touched(float now) {
        float touched = 0.0F;
        if (kind.pressed()) {
            for (Serving serving : servings) {
                if (serving.isScheduled()) {
                    touched = Math.max(touched, lunge(now - touchAt(serving) + CHOMP_AT));
                }
            }
        }
        return touched;
    }

    /** Chewing after the last bite, or swallowing while it drinks: a value that swings, 0 when still. */
    float chew(float now) {
        for (Serving serving : servings) {
            if (!serving.isScheduled()) {
                continue;
            }
            if (kind == FeedItems.Gesture.DRINK) {
                float t = (now - serving.firstBite - 2.0F) / (lastBite(serving) - serving.firstBite);
                if (t > 0.0F && t < 1.0F) {
                    return Mth.sin(t * Mth.TWO_PI * (serving.quick ? 1.0F : 3.0F)) * 0.8F;
                }
            } else if (kind.eaten()) {
                float t = (now - lastBite(serving) - CHOMP_AT) / CHEW_TICKS;
                if (t > 0.0F && t < 1.0F) {
                    return Mth.sin(t * Mth.TWO_PI * 2.0F) * (1.0F - t);
                }
            }
        }
        return 0.0F;
    }

    /** Shaking off something bitter, a spray or a powder after the last one: a swing of the body, 0 when still. */
    float shake(float now) {
        if (kind == FeedItems.Gesture.PALM || kind == FeedItems.Gesture.DRINK || kind == FeedItems.Gesture.HOLD || kind.pressed()
                || servings.isEmpty()) {
            return 0.0F;
        }
        Serving last = servings.get(servings.size() - 1);
        if (!last.isScheduled()) {
            return 0.0F;
        }
        float t = (now - itemGoneAt(last)) / SHAKE_TICKS;
        return t > 0.0F && t < 1.0F ? Mth.sin(t * Mth.TWO_PI * 2.0F) * (1.0F - t) : 0.0F;
    }

    /** The head turned away from a refused serving: 0 none, 1 fully away. */
    float refusal(float now) {
        if (Float.isNaN(refusedAt)) {
            return 0.0F;
        }
        float t = (now - refusedAt) / REFUSE_TICKS;
        if (t < 0.0F || t > 1.0F) {
            return 0.0F;
        }
        return Mth.sin(t * Mth.PI);
    }

    /** Leaning to the hand held out and waiting: as the hand gets there. */
    float lean(float now) {
        if (toss || !kind.onPalm() || !Float.isNaN(refusedAt) && now >= refusedAt) {
            return 0.0F;
        }
        return contact(now);
    }

    /** Nothing more to draw: the hand is back and the Pokemon has done chewing, shaking or turning away. */
    boolean isOver(float now) {
        if (!isWithdrawing() || now < handBackAt()) {
            return false;
        }
        for (Serving serving : servings) {
            if (serving.isScheduled() && now < itemGoneAt(serving) + Math.max(CHEW_TICKS, SHAKE_TICKS)) {
                return false;
            }
        }
        return Float.isNaN(refusedAt) || now >= refusedAt + REFUSE_TICKS;
    }

    /** A quick lunge in and a slower way back, over {@link #SNAP_TICKS}. */
    private static float lunge(float t) {
        if (t <= 0.0F || t >= SNAP_TICKS + 2.0F) {
            return 0.0F;
        }
        if (t < CHOMP_AT) {
            float in = t / CHOMP_AT;
            return in * in * (3.0F - 2.0F * in);
        }
        float out = (t - CHOMP_AT) / (SNAP_TICKS + 2.0F - CHOMP_AT);
        return 1.0F - out * out * (3.0F - 2.0F * out);
    }

    static float ease(float t) {
        return t * t * (3.0F - 2.0F * t);
    }
}
