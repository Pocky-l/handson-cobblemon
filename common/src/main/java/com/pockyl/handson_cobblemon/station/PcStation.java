package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import com.cobblemon.mod.common.block.PCBlock;
import com.cobblemon.mod.common.client.CobblemonClient;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * Cobblemon's PC worked at its monitor: Cobblemon's own PC screen lights up on the monitor's glass and is clicked there, the
 * world around. A client station: the use still goes to the server as Cobblemon's own, which links the PC and sends the
 * screen; the station takes that screen onto the monitor ({@link PcBehavior#onSetScreen}).
 */
public final class PcStation {
    public static final ResourceLocation ID = HandsOnCobblemon.id("pc");

    private PcStation() {
    }

    static void register() {
        Diegesis.station(ID)
                .blocks(() -> List.of(CobblemonBlocks.PC))
                // Both halves open the one station, at the lower block, where Cobblemon keeps the PC's block entity.
                .anchor((level, pos, state) -> state.hasProperty(PCBlock.Companion.getPART())
                        && state.getValue(PCBlock.Companion.getPART()) == PCBlock.PCPart.TOP ? pos.below() : pos)
                // The PC's facing names its back: its model is turned round, the monitor towards the placer.
                .orientation(StationType.Orientation.BLOCK_OPPOSITE)
                .clientOnly()
                // It sounds and lights up for everybody: a hand coming near in passing does not open it (VR), a touch does, and
                // stepping up to it (VrStationUse).
                .opensByTouch()
                .reach(4.5)
                // In a battle Cobblemon keeps the PC shut: nothing to show.
                .openWhen((player, pos, state) -> VrStationUse.isMeant(player) && CobblemonClient.INSTANCE.getBattle() == null)
                .register();
        DiegesisClient.registerBehavior(ID, view -> new PcBehavior());
    }
}
