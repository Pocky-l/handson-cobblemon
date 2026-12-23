package com.pockyl.handson_cobblemon.station;

import net.minecraft.world.phys.Vec3;

/**
 * When a PC starts by itself for a player who steps up to it with tracked hands (VR): they stand near before its monitor, look at it
 * and stay a moment. One that was worked at starts again only after they stepped away from it. Plain numbers, no client.
 */
public final class PcApproach {
    /** The eyes are this near to the PC's middle, measured along the ground, blocks. */
    public static final double NEAR = 1.7;
    /** And this far from it before the same PC starts again. */
    public static final double AWAY = 2.3;
    /** The player stands within this of the way the monitor faces (cosine: 60 degrees). */
    private static final double BEFORE = 0.5;
    /** And looks within this of the monitor (cosine: 35 degrees). */
    private static final double LOOKING = 0.82;
    /** The eyes are no further than this over or under the monitor, blocks. */
    private static final double LEVEL = 1.2;
    /** Faster than this they are passing by, blocks a second. */
    private static final double PASSING = 1.0;
    /** This long all of it is so, ticks. */
    private static final int STAYS = 8;

    private long candidate = Long.MIN_VALUE;
    private int stayed;
    /** The PC that was on last, its monitor's middle; null once the player has been away from it. */
    private Vec3 spent;

    /**
     * How well the player stands and looks at a monitor to start it: the higher the straighter they look, 0 for not at all.
     *
     * @param eyes    where the eyes are
     * @param forward the way they look, unit length
     * @param monitor the middle of the PC's upper block
     * @param out     the way the monitor faces, level and unit length
     * @param scale   blocks to a metre of the player's
     */
    public static double sight(Vec3 eyes, Vec3 forward, Vec3 monitor, Vec3 out, double scale) {
        Vec3 from = eyes.subtract(monitor);
        double far = Math.hypot(from.x, from.z);
        if (far > NEAR * reach(scale) || far < 1.0E-3 || Math.abs(from.y) > LEVEL * reach(scale)
                || (from.x * out.x + from.z * out.z) / far < BEFORE) {
            return 0.0;
        }
        double look = -forward.dot(from.normalize());
        return look < LOOKING ? 0.0 : look;
    }

    /** A bigger player steps up to it from a little further off, a small one no nearer than anyone. */
    private static double reach(double scale) {
        return Math.max(1.0, Math.min(scale, 1.5));
    }

    /**
     * Once a tick.
     *
     * @param pc      the PC looked at as {@link #sight} asks, its place as a number; null for none
     * @param monitor its monitor's middle
     * @param speed   how fast the player moves, blocks a second
     * @param allowed whether a PC may start at all now
     * @return whether that PC starts now
     */
    public boolean tick(Long pc, Vec3 monitor, Vec3 eyes, double speed, boolean allowed) {
        if (spent != null && Math.hypot(eyes.x - spent.x, eyes.z - spent.z) > AWAY) {
            spent = null;
        }
        if (pc == null || !allowed || speed > PASSING || monitor.equals(spent)) {
            candidate = Long.MIN_VALUE;
            stayed = 0;
            return false;
        }
        stayed = pc == candidate ? stayed + 1 : 1;
        candidate = pc;
        if (stayed < STAYS) {
            return false;
        }
        // Started or refused, it is not asked for again while the player stays.
        spent(monitor);
        return true;
    }

    /** This PC is on now, whoever started it. */
    public void spent(Vec3 monitor) {
        spent = monitor;
        stayed = 0;
    }

    public void forget() {
        spent = null;
        stayed = 0;
    }
}
