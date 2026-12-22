package com.pockyl.handson_cobblemon.client.vr;

import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.vivecraft.api.VRAPI;
import org.vivecraft.api.data.VRBodyPartData;
import org.vivecraft.api.data.VRPose;
import org.vivecraft.api.data.VRPoseHistory;

import java.util.Map;
import java.util.WeakHashMap;

/**
 * Other players' hands as Vivecraft's server relays them, through its mod API. Loaded only with Vivecraft here
 * ({@link SeenHands}). {@code VRAPI.getVRPose} has them where the player stood as the word came, which trails a walking player;
 * the history gives them from the player's feet. As Vivecraft's own model does, a frame shows them between the last two ticks.
 */
final class VivecraftPlayers {
    private static final Map<Player, Tracked> KEPT = new WeakHashMap<>();

    private VivecraftPlayers() {
    }

    /** One player's poses of the last two ticks, from the feet. */
    static final class Tracked {
        private int tick;
        private VRPose before;
        private VRPose now;

        SeenHand hand(Player player, InteractionHand hand, float partialTick) {
            VRBodyPartData to = now.getHand(hand);
            Vec3 fromFeet = before.getHand(hand).getPos().lerp(to.getPos(), Mth.clamp(partialTick, 0.0F, 1.0F));
            return new SeenHand(player.getPosition(partialTick).add(fromFeet), turn(before.getHand(hand), to, partialTick));
        }

        Quaternionf againstHead(InteractionHand hand, float partialTick) {
            return turn(before.getHead(), now.getHead(), partialTick).conjugate()
                    .mul(turn(before.getHand(hand), now.getHand(hand), partialTick));
        }

        private static Quaternionf turn(VRBodyPartData from, VRBodyPartData to, float partialTick) {
            return new Quaternionf(from.getRotation()).nlerp(to.getRotation(), Mth.clamp(partialTick, 0.0F, 1.0F));
        }
    }

    /** The player's poses, or null when Vivecraft does not pose the arms: no VR, seated, or no controllers. */
    static Tracked of(Player player) {
        if (!VRAPI.instance().isVRPlayer(player)) {
            return null;
        }
        Tracked tracked = KEPT.get(player);
        if (tracked == null || tracked.tick != player.tickCount) {
            VRPoseHistory history = VRAPI.instance().getHistoricalVRPoses(player);
            VRPose pose = history == null || history.ticksOfHistory() < 0 ? null : history.getHistoricalData(0, true);
            if (pose == null) {
                return null;
            }
            boolean follows = tracked != null && tracked.now != null && player.tickCount == tracked.tick + 1;
            if (tracked == null) {
                tracked = new Tracked();
                KEPT.put(player, tracked);
            }
            tracked.before = follows ? tracked.now : pose;
            tracked.now = pose;
            tracked.tick = player.tickCount;
        }
        return posesArms(tracked.now) && posesArms(tracked.before) ? tracked : null;
    }

    private static boolean posesArms(VRPose pose) {
        VRBodyPartData main = pose.getMainHand();
        VRBodyPartData off = pose.getOffHand();
        // Without controllers Vivecraft has both hands at one place and leaves the arms to the game.
        return !pose.isSeated() && pose.getHead() != null && main != null && off != null
                && main.getPos().distanceToSqr(off.getPos()) > 0.0;
    }
}
