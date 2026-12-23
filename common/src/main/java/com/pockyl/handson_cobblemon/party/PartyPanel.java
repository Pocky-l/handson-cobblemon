package com.pockyl.handson_cobblemon.party;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * Cobblemon's party panel where the VR mod hangs its flat picture of the HUD in the world: on the other wrist, over the hand or
 * before the eyes. Places on the panel are the HUD's own pixels. Plain numbers, no client.
 *
 * @param middle the middle of the whole HUD picture
 * @param right  its way to the right, unit length
 * @param up     its way up, unit length
 * @param pixel  the size of one of its pixels in blocks
 * @param width  the HUD's size in pixels
 * @param slots  the places the party has, empty ones too
 */
public record PartyPanel(Vec3 middle, Vec3 right, Vec3 up, double pixel, int width, int height, int slots) {
    /** Cobblemon's panel: at the left edge, a place so wide and high, the next one so far below. */
    public static final int SLOT_WIDTH = 62;
    public static final int SLOT_HEIGHT = 30;
    private static final int STEP = 34;
    /** How far before the picture and behind it a hand is still at it, and how far beside a place (blocks at the player's size). */
    private static final double BEFORE = 0.1;
    private static final double BEHIND = 0.05;
    private static final double BESIDE = 0.03;
    /** The place touched already is kept until another is this much nearer: a trembling hand does not jump. */
    private static final double KEEPS = 0.008;

    /** The upper edge of a place, in the HUD's pixels. */
    public static int top(int slot, int height, int slots) {
        return height / 2 - slots * SLOT_HEIGHT / 2 - 10 + STEP * slot;
    }

    /** The middle of a place in the world. */
    public Vec3 slot(int slot) {
        double x = SLOT_WIDTH * 0.5 - width * 0.5;
        double y = height * 0.5 - top(slot, height, slots) - SLOT_HEIGHT * 0.5;
        return middle.add(right.scale(x * pixel)).add(up.scale(y * pixel));
    }

    /** Whether the picture shows its face to these eyes: from behind it is mirrored, and nobody reads it there. */
    public boolean faces(Vec3 eyes) {
        return eyes.subtract(middle).dot(right.cross(up)) > 0.0;
    }

    /**
     * The place a hand is at, -1 for none.
     *
     * @param tip    the front end of the hand
     * @param before the place it was at a moment ago, or -1
     * @param scale  the player's size
     */
    public int touched(Vec3 tip, int before, double scale) {
        Vec3 from = tip.subtract(middle);
        double depth = from.dot(right.cross(up));
        if (depth > BEFORE * scale || depth < -BEHIND * scale) {
            return -1;
        }
        double x = from.dot(right) / pixel + width * 0.5;
        double y = height * 0.5 - from.dot(up) / pixel;
        int nearest = -1;
        double least = Double.MAX_VALUE;
        for (int slot = 0; slot < slots; slot++) {
            int top = top(slot, height, slots);
            double aside = Mth.length(x - Mth.clamp(x, 0.0, SLOT_WIDTH), y - Mth.clamp(y, top, top + SLOT_HEIGHT)) * pixel;
            double counts = slot == before ? aside - KEEPS * scale : aside;
            if (aside <= BESIDE * scale && counts < least) {
                least = counts;
                nearest = slot;
            }
        }
        return nearest;
    }
}
