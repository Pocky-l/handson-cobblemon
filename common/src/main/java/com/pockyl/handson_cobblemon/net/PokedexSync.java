package com.pockyl.handson_cobblemon.net;

import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.Iterator;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Consumer;

/**
 * The Pokedex held up in both hands, seen by the players around. A player's client says when its Pokedex goes up and when
 * it comes down; the server checks the Pokedex is in that hand, keeps who holds one up and passes it on to the players
 * around, and once a second again for each player still holding it up, so players who come near later see it too and a
 * lost "down" heals by itself. A player is let go when the Pokedex leaves the hand, on death and on leaving.
 */
public final class PokedexSync {
    /** Players this near see it. */
    private static final double SEEN_FROM = 64.0;
    /** How often a Pokedex still up is passed on again (ticks). */
    private static final int AGAIN_TICKS = 20;
    /** Raises accepted per player and second at most; quick open and close stays within it. */
    private static final int PER_SECOND = 4;

    private static final Map<ServerPlayer, Up> UP = new WeakHashMap<>();
    private static final Map<ServerPlayer, int[]> RATE = new WeakHashMap<>();
    private static Consumer<Relay> relayHandler = relay -> {
    };

    private PokedexSync() {
    }

    /** The player's Pokedex, in the off hand or not, went up into both hands ({@code up}) or came back down. */
    public record Raise(boolean up, boolean offHand) implements CustomPacketPayload {
        public static final Type<Raise> TYPE = new Type<>(HandsOnCobblemon.id("held_pokedex"));
        public static final StreamCodec<FriendlyByteBuf, Raise> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Raise::up,
                ByteBufCodecs.BOOL, Raise::offHand,
                Raise::new);

        @Override
        public Type<Raise> type() {
            return TYPE;
        }
    }

    /**
     * Another player's Pokedex up or down, for the players around to see. {@code fresh} is the raise itself; the repeats
     * of a Pokedex still up are not, so a player who comes near sees it already up instead of raised again.
     */
    public record Relay(int playerId, boolean up, boolean offHand, boolean fresh) implements CustomPacketPayload {
        public static final Type<Relay> TYPE = new Type<>(HandsOnCobblemon.id("held_pokedex_relay"));
        public static final StreamCodec<FriendlyByteBuf, Relay> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Relay::playerId,
                ByteBufCodecs.BOOL, Relay::up,
                ByteBufCodecs.BOOL, Relay::offHand,
                ByteBufCodecs.BOOL, Relay::fresh,
                Relay::new);

        @Override
        public Type<Relay> type() {
            return TYPE;
        }
    }

    /** A Pokedex up: in which hand, when it is passed on next and how often it was passed on so far. */
    private static final class Up {
        private final boolean offHand;
        private int nextTick;
        private int sent;

        private Up(boolean offHand, int nextTick) {
            this.offHand = offHand;
            this.nextTick = nextTick;
        }
    }

    /** On the server: a player's Pokedex went up or came down. A "down" always passes; an "up" is checked. */
    public static void onRaise(Raise raise, ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        if (!raise.up()) {
            if (UP.remove(player) != null) {
                relay(level, player, new Relay(player.getId(), false, false, false));
            }
            return;
        }
        InteractionHand hand = raise.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        if (!mayHold(player, hand) || flooding(player, level)) {
            return;
        }
        Up up = new Up(raise.offHand(), level.getServer().getTickCount() + AGAIN_TICKS);
        up.sent = 1;
        UP.put(player, up);
        relay(level, player, new Relay(player.getId(), true, raise.offHand(), true));
    }

    /** Every server tick: players who put the Pokedex away or left are let go, those still up are passed on again. */
    public static void tick(MinecraftServer server) {
        if (UP.isEmpty()) {
            return;
        }
        int now = server.getTickCount();
        Iterator<Map.Entry<ServerPlayer, Up>> it = UP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ServerPlayer, Up> entry = it.next();
            ServerPlayer player = entry.getKey();
            Up up = entry.getValue();
            boolean kept = !player.isRemoved() && !player.hasDisconnected()
                    && mayHold(player, up.offHand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
            if (!(player.level() instanceof ServerLevel level)) {
                it.remove();
                continue;
            }
            if (!kept) {
                it.remove();
                relay(level, player, new Relay(player.getId(), false, false, false));
            } else if (now >= up.nextTick) {
                up.nextTick = now + AGAIN_TICKS;
                up.sent++;
                relay(level, player, new Relay(player.getId(), true, up.offHand, false));
            }
        }
    }

    /** The server stopped: nobody holds a Pokedex up any more (the players kept would keep the whole server). */
    public static void forget() {
        UP.clear();
        RATE.clear();
    }

    /** The player may hold a Pokedex up: alive, not a spectator, a Pokedex in that hand. */
    static boolean mayHold(ServerPlayer player, InteractionHand hand) {
        return player.isAlive() && !player.isSpectator() && player.getItemInHand(hand).getItem() instanceof PokedexItem;
    }

    /** True while the server counts the player's Pokedex as up. */
    public static boolean isUp(ServerPlayer player) {
        return UP.containsKey(player);
    }

    /**
     * How often the player's Pokedex has been passed on since it went up: once at the raise, then once a second; 0 while
     * it is not up.
     */
    public static int timesSent(ServerPlayer player) {
        Up up = UP.get(player);
        return up == null ? 0 : up.sent;
    }

    private static void relay(ServerLevel level, ServerPlayer player, Relay relay) {
        for (ServerPlayer watcher : level.players()) {
            if (watcher != player && watcher.distanceToSqr(player) <= SEEN_FROM * SEEN_FROM) {
                ModNetwork.sendToPlayer(watcher, relay);
            }
        }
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

    /** On the client: another player's Pokedex went up or down. */
    public static void receive(Relay relay) {
        relayHandler.accept(relay);
    }

    /** The client's showing of the players around holding their Pokedex; set by the client side. */
    public static void onRelay(Consumer<Relay> handler) {
        relayHandler = handler;
    }
}
