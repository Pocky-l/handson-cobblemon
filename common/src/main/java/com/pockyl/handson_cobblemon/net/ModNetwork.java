package com.pockyl.handson_cobblemon.net;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * The mod's payloads, sent through whichever loader runs it. Both sides of a connection have the mod ({@link BothSides}), so
 * nobody asks whether the other side knows a payload.
 */
public final class ModNetwork {
    /** How far around an entity its watchers are looked for (the farthest Pokemon tracking range). */
    private static final double WATCHER_RANGE = 128.0;

    private static Server server = new Server() {
        @Override
        public boolean accepts(ServerPlayer player, CustomPacketPayload.Type<?> type) {
            return false;
        }

        @Override
        public void send(ServerPlayer player, CustomPacketPayload payload) {
        }
    };
    private static Client client = payload -> {
    };

    private ModNetwork() {
    }

    /** The loader's sending, from the server side. */
    public interface Server {
        /** False for a fake player (game tests, machines of other mods): it has no client to send to. */
        boolean accepts(ServerPlayer player, CustomPacketPayload.Type<?> type);

        void send(ServerPlayer player, CustomPacketPayload payload);
    }

    /** The loader's sending, from the client side; nothing is sent while the client is on no server. */
    public interface Client {
        void sendToServer(CustomPacketPayload payload);
    }

    public static void setServer(Server sending) {
        server = sending;
    }

    public static void setClient(Client sending) {
        client = sending;
    }

    public static void sendToServer(CustomPacketPayload payload) {
        client.sendToServer(payload);
    }

    /** Whether it was sent: not to a fake player, nor to one whose client is not ready for it yet. */
    public static boolean sendToPlayer(ServerPlayer player, CustomPacketPayload payload) {
        if (!server.accepts(player, payload.type())) {
            return false;
        }
        server.send(player, payload);
        return true;
    }

    /** To every player who may see {@code around}, the player itself included when it is one. */
    public static void sendToWatchers(Entity around, CustomPacketPayload payload) {
        if (!(around.level() instanceof ServerLevel level)) {
            return;
        }
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(around) <= WATCHER_RANGE * WATCHER_RANGE) {
                sendToPlayer(player, payload);
            }
        }
    }
}
