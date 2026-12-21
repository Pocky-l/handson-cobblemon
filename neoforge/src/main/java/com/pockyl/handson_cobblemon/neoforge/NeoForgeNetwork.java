package com.pockyl.handson_cobblemon.neoforge;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.ModPayloads;

/**
 * The mod's payloads on NeoForge, none of them optional: NeoForge itself refuses a side without them or with another
 * version (the words are {@code neoforge/mixin}'s).
 */
final class NeoForgeNetwork {
    private NeoForgeNetwork() {
    }

    static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar(ModPayloads.VERSION);
        for (ModPayloads.ToServer<?> payload : ModPayloads.TO_SERVER) {
            toServer(registrar, payload);
        }
        for (ModPayloads.ToClient<?> payload : ModPayloads.TO_CLIENT) {
            toClient(registrar, payload);
        }
        ModNetwork.setServer(new ModNetwork.Server() {
            @Override
            public boolean accepts(ServerPlayer player, CustomPacketPayload.Type<?> type) {
                return !(player instanceof FakePlayer) && player.connection.hasChannel(type);
            }

            @Override
            public void send(ServerPlayer player, CustomPacketPayload payload) {
                PacketDistributor.sendToPlayer(player, payload);
            }
        });
    }

    private static <T extends CustomPacketPayload> void toServer(PayloadRegistrar registrar, ModPayloads.ToServer<T> payload) {
        registrar.playToServer(payload.type(), payload.codec(),
                (message, context) -> payload.handler().accept(message, (ServerPlayer) context.player()));
    }

    private static <T extends CustomPacketPayload> void toClient(PayloadRegistrar registrar, ModPayloads.ToClient<T> payload) {
        registrar.playToClient(payload.type(), payload.codec(), (message, context) -> payload.handler().accept(message));
    }
}
