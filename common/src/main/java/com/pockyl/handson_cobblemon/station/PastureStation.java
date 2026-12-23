package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import com.cobblemon.mod.common.block.PastureBlock;
import com.cobblemon.mod.common.client.CobblemonClient;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * Cobblemon's pasture worked at its small monitor: Cobblemon's own pasture screen lights up on the glass of the block's upper
 * half and is clicked there, with the meadow around. A client station: the use still goes to the server as Cobblemon's own,
 * which links the pasture and sends the screen; the station takes that screen onto the monitor
 * ({@link PastureBehavior#onSetScreen}).
 */
public final class PastureStation {
    public static final ResourceLocation ID = HandsOnCobblemon.id("pasture");

    private PastureStation() {
    }

    static void register() {
        Diegesis.station(ID)
                .blocks(() -> List.of(CobblemonBlocks.PASTURE))
                // Both halves open the one station, at the lower block, where Cobblemon keeps the pasture's block entity.
                .anchor((level, pos, state) -> state.hasProperty(PastureBlock.Companion.getPART())
                        && state.getValue(PastureBlock.Companion.getPART()) == PastureBlock.PasturePart.TOP ? pos.below() : pos)
                // The pasture's facing names its back, as the PC's: its monitor faces the placer.
                .orientation(StationType.Orientation.BLOCK_OPPOSITE)
                .clientOnly()
                // As the PC: only a touch opens it by hand (VR).
                .opensByTouch()
                .reach(4.5)
                // Sneaking opens Cobblemon's own screen; in a battle Cobblemon keeps the pasture shut.
                .openWhen((player, pos, state) -> VrStationUse.isMeant(player) && CobblemonClient.INSTANCE.getBattle() == null)
                .register();
        DiegesisClient.registerBehavior(ID, view -> new PastureBehavior());
    }
}
