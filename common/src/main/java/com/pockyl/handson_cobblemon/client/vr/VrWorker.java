package com.pockyl.handson_cobblemon.client.vr;

/**
 * Which of the two hands works a display that has one cursor (VR): the one that pressed last. The display is with it as long as it is
 * down and as long as it is there; else with whichever is there. Plain logic.
 */
public final class VrWorker {
    public static final int NONE = -1;

    private int working = NONE;
    private int last;

    /**
     * Once a frame, each by hand.
     *
     * @param there whether the hand is at the display or points at it
     * @param down  whether it is down on it, or came up in this frame
     * @param came  whether it came down in this frame
     * @return the hand that works the display now, or {@link #NONE}
     */
    public int settle(boolean[] there, boolean[] down, boolean[] came) {
        for (int hand = 0; hand < 2; hand++) {
            // Both in one frame: the one that does not have it yet.
            if (came[hand] && (hand != working || !came[1 - hand])) {
                last = hand;
                working = hand;
                return hand;
            }
        }
        if (working != NONE && down[working]) {
            return working;
        }
        working = there[last] ? last : there[1 - last] ? 1 - last : NONE;
        return working;
    }

    public void reset() {
        working = NONE;
    }
}
