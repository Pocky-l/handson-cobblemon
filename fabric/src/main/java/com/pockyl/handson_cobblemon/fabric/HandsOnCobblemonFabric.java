package com.pockyl.handson_cobblemon.fabric;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.ModPayloads;
import com.pockyl.handson_cobblemon.net.PetRelay;
import com.pockyl.handson_cobblemon.net.PokedexSync;

/** Fabric entry, both sides: the config, the payloads, the look at the other side and the server's ticks. */
public final class HandsOnCobblemonFabric implements ModInitializer {
    @Override
    public void onInitialize() {
        HandsOnConfig.load(FabricLoader.getInstance().getConfigDir());
        FabricBothSides.init();
        for (ModPayloads.ToServer<?> payload : ModPayloads.TO_SERVER) {
            toServer(payload);
        }
        for (ModPayloads.ToClient<?> payload : ModPayloads.TO_CLIENT) {
            toClient(payload);
        }
        ServerTickEvents.END_SERVER_TICK.register(PetRelay::tick);
        ServerTickEvents.END_SERVER_TICK.register(PokedexSync::tick);
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            PetRelay.forget();
            PokedexSync.forget();
        });
        ModNetwork.setServer(new ModNetwork.Server() {
            @Override
            public boolean accepts(ServerPlayer player, CustomPacketPayload.Type<?> type) {
                return ServerPlayNetworking.canSend(player, type);
            }

            @Override
            public void send(ServerPlayer player, CustomPacketPayload payload) {
                ServerPlayNetworking.send(player, payload);
            }
        });
    }

    private static <T extends CustomPacketPayload> void toClient(ModPayloads.ToClient<T> payload) {
        PayloadTypeRegistry.playS2C().register(payload.type(), payload.codec());
    }

    private static <T extends CustomPacketPayload> void toServer(ModPayloads.ToServer<T> payload) {
        PayloadTypeRegistry.playC2S().register(payload.type(), payload.codec());
        ServerPlayNetworking.registerGlobalReceiver(payload.type(),
                (message, context) -> payload.handler().accept(message, context.player()));
    }
}
