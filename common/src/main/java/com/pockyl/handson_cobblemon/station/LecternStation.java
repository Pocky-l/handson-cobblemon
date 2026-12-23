package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;

/**
 * A Pokedex lying on Cobblemon's lectern, worked where it lies: its screen lights up on the open device on the lectern and
 * is clicked there, the world around. A client station: the use still goes to the server as Cobblemon's own, which counts
 * the reader and sends the screen; the station takes that screen onto the device ({@link LecternBehavior#onSetScreen}).
 */
public final class LecternStation {
    public static final ResourceLocation ID = HandsOnCobblemon.id("lectern");

    private LecternStation() {
    }

    static void register() {
        Diegesis.station(ID)
                .blocks(() -> List.of(CobblemonBlocks.LECTERN))
                // The lectern faces its reader, as vanilla's does: the scene's front is that side.
                .orientation(StationType.Orientation.BLOCK)
                .clientOnly()
                // The device lights up and sounds for everybody: only a touch opens it by hand (VR).
                .opensByTouch()
                .reach(4.5)
                // Sneaking takes the Pokedex back, Cobblemon's own; a lectern holding anything else opens nothing.
                // With the player's own Pokedex open in the air (VR) it stays shut: both are drawn into one texture.
                .openWhen((player, pos, state) -> VrStationUse.isMeant(player) && !VrPokedex.isShown()
                        && LecternBehavior.lying(pos).getItem() instanceof PokedexItem)
                .register();
        DiegesisClient.registerBehavior(ID, view -> new LecternBehavior());
    }
}
