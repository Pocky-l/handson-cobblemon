package com.pockyl.handson_cobblemon.healing;

import com.cobblemon.mod.common.block.entity.HealingMachineBlockEntity;
import com.cobblemon.mod.common.pokeball.PokeBall;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.WorldHands;

import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;

/**
 * The heals going on at the Healing Machines around, client side. Cobblemon sends the machine's block entity when a heal
 * starts (its user and the party's balls by slot) and again when it ends (empty): that is all the deal needs, so it runs
 * for every player at the machine without a server part, and a client without this mod sees Cobblemon's tray as always.
 */
public final class HealingDeals {
    /** Farther than this from the tray, the hand gives up and the balls show as Cobblemon draws them. */
    private static final double REACH = 8.0;
    /** The balls come back into the hand only from this near. */
    private static final double BACK_REACH = 6.0;
    /** The tray more than this far off the view (cosine) stops the first-person hand: it never deals behind the player. */
    private static final double LOOK_AWAY = Math.cos(Math.toRadians(75.0));
    /** At the end, the balls come back only to a player still looking at the tray (cosine). */
    private static final double LOOK_BACK = Math.cos(Math.toRadians(60.0));

    private static final Map<BlockPos, HealingDeal> DEALS = new HashMap<>();
    /** The clock is the local player's tick count, so deals from before a respawn or a dimension change are dropped. */
    private static LocalPlayer clockOwner;

    private HealingDeals() {
    }

    /** Client ticks, paused with the game, never set by the server. */
    static float now(float partialTick) {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? 0.0F : player.tickCount + partialTick;
    }

    static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

    private static boolean sync() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != clockOwner) {
            DEALS.clear();
            clockOwner = player;
        }
        return player != null;
    }

    static HealingDeal at(BlockPos pos) {
        return sync() ? DEALS.get(pos) : null;
    }

    static HealingDeal ofUser(UUID user) {
        if (!sync() || DEALS.isEmpty()) {
            return null;
        }
        HealingDeal found = null;
        for (HealingDeal deal : DEALS.values()) {
            // A second machine right after the first: the heal going on, not the balls still on their way back from the last.
            if (deal.user.equals(user) && (found == null || deal.start > found.start)) {
                found = deal;
            }
        }
        return found;
    }

    /** A machine's block entity came from the server: a heal started or ended there. */
    public static void onBlockEntityData(BlockPos pos) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || !HandsOnConfig.on(HandsOnConfig.HEALING) || !sync()
                || !(minecraft.level.getBlockEntity(pos) instanceof HealingMachineBlockEntity machine)) {
            return;
        }
        float now = now(partialTick());
        DEALS.values().removeIf(deal -> deal.finished(now));
        HealingDeal deal = DEALS.get(pos);
        // The balls on the tray tell the heal, not the user: Cobblemon's client keeps the last user when the heal ends
        // (its data has no user then, and loading leaves the old one), but always empties the tray.
        Map<Integer, PokeBall> onTray = new TreeMap<>(machine.pokeBalls());
        if (onTray.isEmpty()) {
            if (deal != null && !deal.ended()) {
                end(deal, now);
            }
            return;
        }
        if (deal != null && !deal.ended()) {
            return;
        }
        UUID user = machine.getCurrentUser();
        Player player = user == null ? null : minecraft.level.getPlayerByUUID(user);
        if (player == null) {
            DEALS.remove(pos);
            return;
        }
        int[] slots = new int[onTray.size()];
        ItemStack[] balls = new ItemStack[onTray.size()];
        int i = 0;
        for (Map.Entry<Integer, PokeBall> entry : onTray.entrySet()) {
            slots[i] = entry.getKey();
            balls[i] = entry.getValue().stack(1);
            i++;
        }
        boolean local = player == minecraft.player;
        PalmDeal palm = null;
        InteractionHand hand = InteractionHand.MAIN_HAND;
        if (local && WorldHands.isTracking()) {
            Vec3[] places = new Vec3[slots.length];
            for (int ball = 0; ball < places.length; ball++) {
                places[ball] = HealingTray.slot(pos, slots[ball]);
            }
            palm = new PalmDeal(places, now);
            hand = VrPalm.choose(HealingTray.center(pos));
        } else if (!local) {
            hand = VrPalm.chosenBy(player, HealingTray.center(pos));
        }
        // A tracked hand is bare at once: nothing dips there.
        DEALS.put(pos, new HealingDeal(pos, user, slots, balls, now, local && palm == null && !player.getMainHandItem().isEmpty(),
                player.getInventory().selected, palm, hand));
    }

    private static void end(HealingDeal deal, float now) {
        deal.end = now;
        Player player = Minecraft.getInstance().level.getPlayerByUUID(deal.user);
        if (deal.palm != null) {
            // The look follows the hand in VR and says nothing here: the balls find the hand wherever it is.
            deal.back = !deal.stopped() && player != null
                    && player.getEyePosition().distanceTo(HealingTray.center(deal)) <= BACK_REACH;
            HealingTray.turnBack(deal, now);
            deal.palm.end(now);
            return;
        }
        deal.back = !deal.stopped() && player != null && now >= deal.lastLanding() - 0.5F
                && now < deal.lastLanding() + HealingDeal.HOLD_MAX
                && player.getEyePosition().distanceTo(HealingTray.center(deal)) <= BACK_REACH
                && (!firstPerson(player) || facing(player, deal) >= LOOK_BACK);
    }

    /** Ends the hand's part when the player does something else; called every frame the deal is drawn. */
    static void check(HealingDeal deal, float now) {
        if (deal.ended() || deal.stopped() || now >= deal.lowerStart()) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Player player = minecraft.level == null ? null : minecraft.level.getPlayerByUUID(deal.user);
        boolean stop = player == null || player.getEyePosition().distanceTo(HealingTray.center(deal)) > REACH;
        if (!stop && deal.palm != null) {
            // In VR the look follows the hand and the attack button is a trigger under a finger: neither ends the deal.
            stop = deal.hand == InteractionHand.MAIN_HAND && player.getInventory().selected != deal.hotbarSlot;
        } else if (!stop && player == minecraft.player) {
            stop = now > deal.start + 1.0F && minecraft.options.keyAttack.isDown()
                    || player.getInventory().selected != deal.hotbarSlot
                    || firstPerson(player) && !deal.allReleased(now) && facing(player, deal) < LOOK_AWAY;
        }
        if (stop) {
            deal.stopped = now;
        }
    }

    static boolean firstPerson(Player player) {
        Minecraft minecraft = Minecraft.getInstance();
        return player == minecraft.player && minecraft.options.getCameraType().isFirstPerson();
    }

    /** Cosine between the view and the way to the tray. */
    private static double facing(Player player, HealingDeal deal) {
        Vec3 eye = player.getEyePosition();
        return player.getLookAngle().dot(HealingTray.center(deal).subtract(eye).normalize());
    }

    /**
     * Where the user's hand holds a ball this frame: the first-person palm, or the hand of the player's model. A ball being
     * caught aims a little into the palm, so the hand closes over it as it arrives.
     */
    static Vec3 hand(HealingDeal deal, Player player, float now, float partialTick, boolean catching) {
        if (firstPerson(player)) {
            return HealingHand.ballInPalm(player, deal, now, partialTick, catching);
        }
        return HealingPose.ballInHand(deal, player, now, partialTick);
    }
}
