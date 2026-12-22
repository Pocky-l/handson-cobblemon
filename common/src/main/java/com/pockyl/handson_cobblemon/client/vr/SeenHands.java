package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import org.joml.Quaternionf;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.Optional;

/**
 * The tracked hands of the players in view (standing VR), where the VR mod draws their arms. Empty for a flat or seated player,
 * and for everybody else's hands while this client or the server has no Vivecraft: their third-person poses are ours then.
 */
public final class SeenHands {
    /** Whether Vivecraft's API for other mods is here (1.3.0+); {@link VivecraftPlayers} is loaded only then. */
    private static boolean vivecraft = findVivecraft();

    private SeenHands() {
    }

    private static boolean findVivecraft() {
        try {
            Class.forName("org.vivecraft.api.VRAPI", false, SeenHands.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError e) {
            return false;
        }
    }

    /** Whether the VR mod poses this player's arms by the real hands: no pose of ours may turn them. */
    public static boolean areTracked(Player player) {
        return player == Minecraft.getInstance().player ? WorldHands.isTracking() : other(player) != null;
    }

    public static Optional<SeenHand> hand(Player player, InteractionHand hand, float partialTick) {
        if (player == Minecraft.getInstance().player) {
            return WorldHands.drawnHand(hand).map(at -> new SeenHand(at.position(), new Quaternionf(at.rotation())));
        }
        VivecraftPlayers.Tracked tracked = other(player);
        return tracked == null ? Optional.empty() : Optional.of(tracked.hand(player, hand, partialTick));
    }

    /** Another player's hand as their head has it: its turn against the head's. */
    public static Optional<Quaternionf> againstHead(Player player, InteractionHand hand, float partialTick) {
        VivecraftPlayers.Tracked tracked = other(player);
        return tracked == null ? Optional.empty() : Optional.of(tracked.againstHead(hand, partialTick));
    }

    private static VivecraftPlayers.Tracked other(Player player) {
        if (!vivecraft) {
            return null;
        }
        try {
            return VivecraftPlayers.of(player);
        } catch (LinkageError | RuntimeException e) {
            vivecraft = false;
            HandsOnCobblemon.LOGGER.warn("Vivecraft could not be asked for the hands of other players: {}", e.toString());
            return null;
        }
    }
}
