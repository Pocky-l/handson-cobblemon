package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import net.minecraft.world.InteractionHand;
import org.joml.Vector2f;

import com.pockyl.diegesis.api.client.FingerTouch;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.handson_cobblemon.client.DisplayLayout;

/** Both hands at the open Pokedex (VR), either of which works its screen, one at a time ({@link VrWorker}). */
final class VrPokedexHands {
    private final VrPokedexHand[] hands = {new VrPokedexHand(InteractionHand.MAIN_HAND), new VrPokedexHand(InteractionHand.OFF_HAND)};
    private final VrWorker worker = new VrWorker();
    private final VrTaps taps = new VrTaps();
    private VrPokedexInput input;
    private int working = VrWorker.NONE;
    private Vector2f cursor = DisplayLayout.OFF_SCREEN;

    void begin(PokedexGUI screen) {
        input = new VrPokedexInput(screen);
        reset();
    }

    void end() {
        if (input != null) {
            input.end();
            input = null;
        }
        reset();
    }

    private void reset() {
        taps.reset();
        worker.reset();
        working = VrWorker.NONE;
        cursor = DisplayLayout.OFF_SCREEN;
        for (VrPokedexHand hand : hands) {
            hand.lose();
        }
    }

    VrPokedexHand of(InteractionHand hand) {
        return hands[hand.ordinal()];
    }

    boolean isAtWork() {
        return hands[0].isThere() || hands[1].isThere() || taps.isRunning();
    }

    Vector2f cursor() {
        return cursor;
    }

    /**
     * Once a frame.
     *
     * @param at   the hands; null for one that is not tracked, or while the device is not open yet
     * @param air  who has hold of the device
     * @param time a clock, in seconds
     */
    void frame(WorldHand[] at, VrAir air, double time, float seconds) {
        if (input == null) {
            return;
        }
        boolean[] there = new boolean[2];
        boolean[] down = new boolean[2];
        boolean[] came = new boolean[2];
        for (int i = 0; i < 2; i++) {
            VrPokedexHand hand = hands[i];
            hand.step(at[i], air.isHeldBy(i), input.isTyping(), time);
            there[i] = hand.isThere();
            down[i] = hand.isDown();
            came[i] = hand.cameDown();
        }
        working = worker.settle(there, down, came);
        for (int i = 0; i < 2; i++) {
            if (i != working && hands[i].isDown()) {
                hands[i].drop();
            }
        }
        float wide = VrPokedex.wide();
        VrPokedexHand hand = working == VrWorker.NONE ? null : hands[working];
        Vector2f pixel = hand == null ? null : hand.pixel(wide);
        if (hand == null) {
            taps.feed(FingerTouch.Phase.AWAY, false, 0.0F, 0.0F, seconds, input);
        } else {
            input.by(hand.hand);
            FingerTouch active = hand.active();
            Vector2f on = VrGlass.pixel(active.across(), active.down(), wide);
            taps.feed(active.phase(), active.isTap(), on.x, on.y, seconds, input);
        }
        // The rows of a list drawn along go by under the finger: none of them is meant.
        boolean draws = hand != null && hand.active().phase() == FingerTouch.Phase.DRAG && taps.isOnList();
        cursor = pixel == null || draws ? DisplayLayout.OFF_SCREEN : pixel;
        if (input != null) {
            input.hover(cursor, hand != null && hand.isHovering());
        }
        for (int i = 0; i < 2; i++) {
            hands[i].place(at[i], air.isHeldBy(i), seconds);
        }
    }
}
