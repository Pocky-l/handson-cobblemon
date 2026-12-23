package com.pockyl.handson_cobblemon.net;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.held.FeedReach;
import com.pockyl.handson_cobblemon.held.FeedSync;
import com.pockyl.handson_cobblemon.party.BallThrow;
import com.pockyl.handson_cobblemon.station.PotScoop;

import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

/** Every payload of the mod, with its handler; the loaders register these lists and nothing else. */
public final class ModPayloads {
    /**
     * The payloads' version: sides of another version are refused at the join, whatever the mod's own version. Raised when a
     * payload's data changes and when a payload is added or removed, never for anything else.
     */
    public static final String VERSION = "2";

    private static Consumer<PetRelayPayload> petRelayHandler = payload -> {
    };

    public static final List<ToServer<?>> TO_SERVER = List.of(
            new ToServer<>(PetPayload.TYPE, PetPayload.CODEC, PetRelay::onPet),
            new ToServer<>(PetRelay.Call.TYPE, PetRelay.Call.CODEC, PetRelay::onCall),
            new ToServer<>(PotScoop.Payload.TYPE, PotScoop.Payload.CODEC, PotScoop::onScoop),
            new ToServer<>(FeedSync.Given.TYPE, FeedSync.Given.CODEC, FeedSync::onGiven),
            new ToServer<>(FeedReach.At.TYPE, FeedReach.At.CODEC, FeedReach::onAt),
            new ToServer<>(BallThrow.Thrown.TYPE, BallThrow.Thrown.CODEC, BallThrow::onThrown),
            new ToServer<>(PokedexSync.Raise.TYPE, PokedexSync.Raise.CODEC, PokedexSync::onRaise));

    public static final List<ToClient<?>> TO_CLIENT = List.of(
            new ToClient<>(PetRelayPayload.TYPE, PetRelayPayload.CODEC, payload -> petRelayHandler.accept(payload)),
            new ToClient<>(FeedSync.Relay.TYPE, FeedSync.Relay.CODEC, FeedSync::receive),
            new ToClient<>(PokedexSync.Relay.TYPE, PokedexSync.Relay.CODEC, PokedexSync::receive));

    private ModPayloads() {
    }

    /** The client's showing of another player's petting; set by the client setup. */
    public static void onPetRelay(Consumer<PetRelayPayload> handler) {
        petRelayHandler = handler;
    }

    public record ToServer<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
                                                         StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                                                         BiConsumer<T, ServerPlayer> handler) {
    }

    public record ToClient<T extends CustomPacketPayload>(CustomPacketPayload.Type<T> type,
                                                         StreamCodec<? super RegistryFriendlyByteBuf, T> codec,
                                                         Consumer<T> handler) {
    }

    /** The player's hand goes onto a Pokemon ({@code active}) or comes back from it. */
    public record PetPayload(int pokemonId, boolean active) implements CustomPacketPayload {
        public static final Type<PetPayload> TYPE = new Type<>(HandsOnCobblemon.id("touch_pet"));
        public static final StreamCodec<FriendlyByteBuf, PetPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PetPayload::pokemonId,
                ByteBufCodecs.BOOL, PetPayload::active,
                PetPayload::new);

        @Override
        public Type<PetPayload> type() {
            return TYPE;
        }
    }

    /** Another player's petting, for the players around to see. */
    public record PetRelayPayload(int playerId, int pokemonId, boolean active) implements CustomPacketPayload {
        public static final Type<PetRelayPayload> TYPE = new Type<>(HandsOnCobblemon.id("touch_pet_relay"));
        public static final StreamCodec<FriendlyByteBuf, PetRelayPayload> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, PetRelayPayload::playerId,
                ByteBufCodecs.VAR_INT, PetRelayPayload::pokemonId,
                ByteBufCodecs.BOOL, PetRelayPayload::active,
                PetRelayPayload::new);

        @Override
        public Type<PetRelayPayload> type() {
            return TYPE;
        }
    }
}
