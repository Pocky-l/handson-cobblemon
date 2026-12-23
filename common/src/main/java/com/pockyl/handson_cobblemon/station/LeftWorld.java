package com.pockyl.handson_cobblemon.station;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

import com.pockyl.handson_cobblemon.client.LecternDisplay;
import com.pockyl.handson_cobblemon.client.ScreenDisplay;
import com.pockyl.handson_cobblemon.client.TmDisplay;

/**
 * Leaving a world with a station open (kicked, disconnected, sent to another dimension): the library drops its stations
 * without closing them, so what they showed and waited for is let go here. Without it the screen on the PC's or the TM
 * Machine's glass would go on being drawn every frame, holding the old world, until such a station opened again.
 */
public final class LeftWorld {
    private static ClientLevel seen;

    private LeftWorld() {
    }

    /** After each client tick. */
    public static void tick() {
        ClientLevel level = Minecraft.getInstance().level;
        VrStationUse.tick(level);
        if (level == seen) {
            return;
        }
        boolean left = seen != null;
        seen = level;
        if (left) {
            ScreenDisplay.hideAll();
            LecternDisplay.forget();
            TmDisplay.forget();
            PcBehavior.forget();
            LecternBehavior.forget();
            PastureBehavior.forget();
            VrStationUse.forget();
        }
    }
}
