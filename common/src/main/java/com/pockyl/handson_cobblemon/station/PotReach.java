package com.pockyl.handson_cobblemon.station;

/** Where a tracked hand's thing is at the campfire pot, in the scene's pixels (the pot's inside: 3 to 13, floor 8, rim 13). */
public final class PotReach {
    private static final float MIDDLE = 8.0F;
    /** The lid let go with its middle this near over the pot goes on: more than half of it is over the rim. */
    private static final float LID_ACROSS = 6.0F;
    private static final float LID_LOWEST = 8.0F;
    private static final float LID_HIGHEST = 22.0F;
    /** A palm is in the pot up to the rim's middle line, and in the soup a little over its surface. */
    private static final float HAND_ACROSS = 5.6F;
    private static final float HAND_LOWEST = 5.0F;
    private static final float HAND_OVER = 2.5F;
    private static final float DROP_HIGHEST = 26.0F;

    private PotReach() {
    }

    /** Whether the lid, let go with its middle here, is put on the pot; else it is put down beside it. */
    public static boolean putsLidOn(float x, float y, float z) {
        return within(x, z, LID_ACROSS) && y > LID_LOWEST && y < LID_HIGHEST;
    }

    /** Whether a palm here reaches into the soup standing at {@code surface}; the real one goes on under the floor. */
    public static boolean inSoup(float x, float y, float z, float surface) {
        return within(x, z, HAND_ACROSS) && y > HAND_LOWEST && y < surface + HAND_OVER;
    }

    /** Whether what a palm here lets go of falls into the pot. */
    public static boolean overPot(float x, float y, float z) {
        return within(x, z, HAND_ACROSS) && y > HAND_LOWEST && y < DROP_HIGHEST;
    }

    private static boolean within(float x, float z, float reach) {
        return Math.abs(x - MIDDLE) < reach && Math.abs(z - MIDDLE) < reach;
    }
}
