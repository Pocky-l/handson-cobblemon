package com.pockyl.handson_cobblemon.fabric;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.healing.VrPalm;
import com.pockyl.handson_cobblemon.held.VrGive;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.ModNetworkClient;
import com.pockyl.handson_cobblemon.net.ModPayloads;
import com.pockyl.handson_cobblemon.party.VrParty;
import com.pockyl.handson_cobblemon.station.Stations;
import com.pockyl.handson_cobblemon.touch.VrPetting;

/** Fabric entry, client: receiving the payloads, the petting client and the stations. */
public final class HandsOnCobblemonFabricClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        FabricBothSides.initClient();
        for (ModPayloads.ToClient<?> payload : ModPayloads.TO_CLIENT) {
            toClient(payload);
        }
        ModNetwork.setClient(payload -> {
            if (Minecraft.getInstance().getConnection() != null) {
                ClientPlayNetworking.send(payload);
            }
        });
        ModNetworkClient.init();
        Stations.initClient();
        VrParty.registerLook();
        OtherHands.init();
        VrPetting.register();
        VrPokedex.register();
        VrGive.register();
        VrPalm.register();
        VrParty.register();
    }

    private static <T extends CustomPacketPayload> void toClient(ModPayloads.ToClient<T> payload) {
        ClientPlayNetworking.registerGlobalReceiver(payload.type(), (message, context) -> payload.handler().accept(message));
    }
}
