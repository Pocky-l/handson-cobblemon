package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

/**
 * The seam to the mod's networking, so players around see a hand on a Pokemon. The networking sets a {@link Sender} on
 * joining a server that passes touches on (and clears it on leaving), and hands what the server relays to
 * {@link #receive}. Without a sender, petting stays on this screen only: it works the same on any server.
 */
public final class TouchSync {
    /** Sends the local player's gesture: the Pokemon's entity id, and whether the hand is on it or going back. */
    @FunctionalInterface
    public interface Sender {
        void send(int pokemonId, boolean active);
    }

    private static volatile Sender sender;

    private TouchSync() {
    }

    public static void setSender(Sender value) {
        sender = value;
    }

    static void sendLocal(int pokemonId, boolean active) {
        Sender current = sender;
        if (current != null) {
            current.send(pokemonId, active);
        }
    }

    /** Whether the server lets wild Pokemon be petted. Call on the client thread. */
    public static void receiveWild(boolean allowed) {
        Petting.serverPetsWild(allowed);
    }

    /**
     * Another player's gesture, as the server relayed it; or, with the local player's own id, the server refusing the
     * local hand on that Pokemon. Call on the client thread.
     */
    public static void receive(int playerId, int pokemonId, boolean active) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (playerId == minecraft.player.getId()) {
            if (!active && minecraft.level.getEntity(pokemonId) instanceof PokemonEntity pokemon) {
                Petting.refused(minecraft.player, pokemon);
            }
            return;
        }
        Entity actor = minecraft.level.getEntity(playerId);
        if (actor != null && minecraft.level.getEntity(pokemonId) instanceof PokemonEntity pokemon) {
            Petting.remote(actor, pokemon, active);
        }
    }
}
