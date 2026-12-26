package com.pockyl.handson_cobblemon.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;

import com.pockyl.diegesis.api.client.motion.FirstPersonHands;
import com.pockyl.diegesis.api.client.motion.OtherAnimationMods;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.healing.HealingHand;
import com.pockyl.handson_cobblemon.held.FeedHand;
import com.pockyl.handson_cobblemon.touch.PetHand;

/**
 * The player's hands shared with other animation mods. In the first person the hand that pets, feeds, deals or holds the
 * Pokedex is taken from a mod that draws the hands itself (Punchy!): the Pokemon answers to that hand, so it has to be seen.
 * Where the other mod keeps it all the same, it stays the only one drawn. From outside an emote, or a mod with player models
 * of its own, comes first.
 */
public final class OtherHands {
    private OtherHands() {
    }

    /** Called once from each loader's client entry point. */
    public static void init() {
        FirstPersonHands.take(HandsOnCobblemon.MOD_ID + "/petting",
                hand -> hand == InteractionHand.MAIN_HAND && PetHand.reaches());
        FirstPersonHands.take(HandsOnCobblemon.MOD_ID + "/feeding", FeedHand::reaches);
        FirstPersonHands.take(HandsOnCobblemon.MOD_ID + "/healing",
                hand -> hand == InteractionHand.MAIN_HAND && HealingHand.deals());
        FirstPersonHands.take(HandsOnCobblemon.MOD_ID + "/pokedex", hand -> holdsPokedex());
    }

    private static boolean holdsPokedex() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player != null && (HeldPokedex.isShown() || HeldPokedex.pressing(minecraft.player));
    }

    /** Whether {@code hand} is ours to draw in this frame. */
    public static boolean mayDraw(InteractionHand hand) {
        return FirstPersonHands.mayDraw(hand);
    }

    /** The same for the Pokedex, which takes both. */
    public static boolean mayDrawBoth() {
        return mayDraw(InteractionHand.MAIN_HAND) && mayDraw(InteractionHand.OFF_HAND);
    }

    /** Whether both hands can be had for the Pokedex; else Cobblemon's own screen shows it, or its displays would not be seen. */
    public static boolean canHoldPokedex() {
        return FirstPersonHands.canTake(InteractionHand.MAIN_HAND) && FirstPersonHands.canTake(InteractionHand.OFF_HAND);
    }

    /**
     * Whether another mod poses or draws this player's model now. A mod that only moves the arm at doors and chests (Touch'n
     * Motion) is none: it is always installed, and our poses would never be seen.
     */
    public static boolean haveBody(LivingEntity entity) {
        return entity instanceof AbstractClientPlayer player && haveBodyInScreen(player);
    }

    /** The same for a player working the Pokedex, who is in a screen: a pose for that is no reason to let go of it. */
    public static boolean haveBodyInScreen(AbstractClientPlayer player) {
        return OtherAnimationMods.animatesInScreen(player);
    }
}
