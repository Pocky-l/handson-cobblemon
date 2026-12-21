package com.pockyl.handson_cobblemon.station;

import com.pockyl.handson_cobblemon.HandsOnConfig;

/** The mod's block stations, all of them Diegesis menu stations on Cobblemon's blocks: registered on the client only. */
public final class Stations {
    private Stations() {
    }

    /** Called once from each loader's client entry point. */
    public static void initClient() {
        // An off station is not registered: its block keeps Cobblemon's own use.
        if (HandsOnConfig.on(HandsOnConfig.CAMPFIRE_POT)) {
            CampfirePotStation.register();
        }
        if (HandsOnConfig.on(HandsOnConfig.TM_MACHINE)) {
            TmMachineStation.register();
        }
        if (HandsOnConfig.on(HandsOnConfig.PC)) {
            PcStation.register();
        }
        if (HandsOnConfig.on(HandsOnConfig.LECTERN)) {
            LecternStation.register();
        }
        if (HandsOnConfig.on(HandsOnConfig.PASTURE)) {
            PastureStation.register();
        }
    }
}
