package com.pockyl.handson_cobblemon.fabric;

import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerConfigurationNetworking;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.net.BothSides;
import com.pockyl.handson_cobblemon.net.ModPayloads;

/**
 * Fabric joins two sides with different mods without a word, so the sides find out here, before the world: each listens on a
 * channel named after the payloads' version, and Fabric tells the other side which channels are listened on. Nothing is ever
 * sent on it. Both look only once the other side's channels have come, so a slow client is waited for as in any join.
 */
final class FabricBothSides {
    private static final String CHANNEL = "protocol/";

    private FabricBothSides() {
    }

    /** Both sides' channel, and the server's look at the client. */
    static void init() {
        PayloadTypeRegistry.configurationS2C().register(Mark.TYPE, Mark.CODEC);
        PayloadTypeRegistry.configurationC2S().register(Mark.TYPE, Mark.CODEC);
        ServerConfigurationNetworking.registerGlobalReceiver(Mark.TYPE, (mark, context) -> {
        });
        ServerConfigurationConnectionEvents.CONFIGURE.register((handler, server) -> {
            if (ServerConfigurationNetworking.canSend(handler, Mark.TYPE)) {
                return;
            }
            boolean otherVersion = ServerConfigurationNetworking.getSendable(handler).stream()
                    .anyMatch(channel -> BothSides.ours(channel) && channel.getPath().startsWith(CHANNEL));
            handler.disconnect(otherVersion ? BothSides.otherVersion(version()) : BothSides.missingOnClient());
        });
    }

    /** The client's look at the server. A server with another version has refused the client by then. */
    static void initClient() {
        ClientConfigurationNetworking.registerGlobalReceiver(Mark.TYPE, (mark, context) -> {
        });
        ClientConfigurationConnectionEvents.COMPLETE.register((handler, client) -> {
            if (!ClientConfigurationNetworking.canSend(Mark.TYPE)) {
                ClientConfigurationNetworking.getSender().disconnect(BothSides.missingOnServer());
            }
        });
    }

    private static String version() {
        return FabricLoader.getInstance().getModContainer(HandsOnCobblemon.MOD_ID)
                .map(mod -> mod.getMetadata().getVersion().getFriendlyString()).orElse("");
    }

    /** The channel's payload: only its name matters. */
    private record Mark() implements CustomPacketPayload {
        static final Type<Mark> TYPE = new Type<>(HandsOnCobblemon.id(CHANNEL + ModPayloads.VERSION));
        static final StreamCodec<FriendlyByteBuf, Mark> CODEC = StreamCodec.unit(new Mark());

        @Override
        public Type<Mark> type() {
            return TYPE;
        }
    }
}
