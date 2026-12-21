package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.net.ModNetwork;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * Giving by hand seen by the players around. Once the server has given an item (its sound reached the giving player),
 * that player's client says so; the server checks the Pokemon is the player's own and near, and passes it on to the
 * players around, whose clients draw that player's arm held out and the Pokemon taking the item.
 */
public final class FeedSync {
    /** The Pokemon must be this near the player who says they fed it (blocks). */
    private static final double REACH = 6.0;
    /** Players this near see it. */
    private static final double SEEN_FROM = 64.0;
    /** Servings passed on per player and second at most: quick clicks with a stack of candies stay within it. */
    private static final int PER_SECOND = 8;

    private static final Map<ServerPlayer, int[]> RATE = new WeakHashMap<>();
    private static Consumer<Relay> relayHandler = relay -> {
    };

    private FeedSync() {
    }

    /**
     * The player fed one serving of {@code stack} to their Pokemon, from the off hand or not, tossed or from the palm; or
     * ({@code hold}) gave it {@code stack} to hold through Cobblemon's wheel and took back {@code returned} (either may be
     * empty, not both).
     */
    public record Given(int pokemonId, boolean offHand, boolean toss, ItemStack stack, boolean hold, ItemStack returned)
            implements CustomPacketPayload {
        public static final Type<Given> TYPE = new Type<>(HandsOnCobblemon.id("held_feed"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Given> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Given::pokemonId,
                ByteBufCodecs.BOOL, Given::offHand,
                ByteBufCodecs.BOOL, Given::toss,
                ItemStack.OPTIONAL_STREAM_CODEC, Given::stack,
                ByteBufCodecs.BOOL, Given::hold,
                ItemStack.OPTIONAL_STREAM_CODEC, Given::returned,
                Given::new);

        /** A serving fed. */
        public Given(int pokemonId, boolean offHand, boolean toss, ItemStack stack) {
            this(pokemonId, offHand, toss, stack, false, ItemStack.EMPTY);
        }

        @Override
        public Type<Given> type() {
            return TYPE;
        }
    }

    /** Another player's serving, for the players around to see. */
    public record Relay(int playerId, Given given) implements CustomPacketPayload {
        public static final Type<Relay> TYPE = new Type<>(HandsOnCobblemon.id("held_feed_relay"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Relay> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Relay::playerId,
                Given.CODEC, Relay::given,
                Relay::new);

        @Override
        public Type<Relay> type() {
            return TYPE;
        }
    }

    /** On the server: checked, then passed on to the players around the feeding player. */
    public static void onGiven(Given given, ServerPlayer player) {
        if (!accepted(given, player) || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        Relay relay = new Relay(player.getId(), new Given(given.pokemonId(), given.offHand(), given.toss() && !given.hold(),
                given.stack().copyWithCount(1), given.hold(), given.returned().copyWithCount(1)));
        for (ServerPlayer watcher : level.players()) {
            if (watcher != player && watcher.distanceToSqr(player) <= SEEN_FROM * SEEN_FROM) {
                ModNetwork.sendToPlayer(watcher, relay);
            }
        }
    }

    /**
     * The server trusts nothing: the Pokemon is the player's own, near and not battling, the item one given by hand (any
     * item given to hold, or taken back).
     */
    public static boolean accepted(Given given, ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level) || !player.isAlive() || player.isSpectator()) {
            return false;
        }
        Entity target = level.getEntity(given.pokemonId());
        return target instanceof PokemonEntity pokemon && player.getUUID().equals(pokemon.getOwnerUUID())
                && pokemon.distanceToSqr(player) <= REACH * REACH && pokemon.getBattleId() == null
                && (given.hold() ? !given.stack().isEmpty() || !given.returned().isEmpty()
                        : !given.stack().isEmpty() && FeedItems.isGiven(given.stack())) && !flooding(player, level);
    }

    private static boolean flooding(ServerPlayer player, ServerLevel level) {
        int second = level.getServer().getTickCount() / 20;
        int[] rate = RATE.computeIfAbsent(player, key -> new int[] {-1, 0});
        if (rate[0] != second) {
            rate[0] = second;
            rate[1] = 0;
        }
        return ++rate[1] > PER_SECOND;
    }

    /** On the client: another player's serving arrived. */
    public static void receive(Relay relay) {
        relayHandler.accept(relay);
    }

    /** The client's showing of another player's feeding; set by the client side. */
    static void onRelay(Consumer<Relay> handler) {
        relayHandler = handler;
    }
}
