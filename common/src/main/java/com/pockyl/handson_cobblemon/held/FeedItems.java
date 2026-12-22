package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.CobblemonItemComponents;
import com.cobblemon.mod.common.api.item.PokemonAndMoveSelectingItem;
import com.cobblemon.mod.common.api.item.PokemonSelectingItem;
import com.cobblemon.mod.common.item.AprijuiceItem;
import com.cobblemon.mod.common.item.PokePuffItem;
import com.cobblemon.mod.common.item.RegionalFoodItem;
import com.cobblemon.mod.common.item.berry.BerryItem;
import com.cobblemon.mod.common.item.components.FlavourComponent;
import com.cobblemon.mod.common.item.interactive.BerryJuiceItem;
import com.cobblemon.mod.common.item.interactive.CandyItem;
import com.cobblemon.mod.common.item.interactive.ElixirItem;
import com.cobblemon.mod.common.item.interactive.EnergyRootItem;
import com.cobblemon.mod.common.item.interactive.EtherItem;
import com.cobblemon.mod.common.item.interactive.FeatherItem;
import com.cobblemon.mod.common.item.interactive.FreshStartMochiItem;
import com.cobblemon.mod.common.item.interactive.HealPowderItem;
import com.cobblemon.mod.common.item.interactive.HyperTrainingItem;
import com.cobblemon.mod.common.item.interactive.LinkCableItem;
import com.cobblemon.mod.common.item.interactive.MintItem;
import com.cobblemon.mod.common.item.interactive.MochiItem;
import com.cobblemon.mod.common.item.interactive.PPUpItem;
import com.cobblemon.mod.common.item.interactive.PotionItem;
import com.cobblemon.mod.common.item.interactive.RemedyItem;
import com.cobblemon.mod.common.item.interactive.StatusCureItem;
import com.cobblemon.mod.common.item.interactive.TechnicalMachineItem;
import com.cobblemon.mod.common.item.interactive.VitaminItem;
import com.cobblemon.mod.common.item.interactive.ability.AbilityChangeItem;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.Set;

/**
 * What a Pokemon is given by hand, and how: eaten from the palm (berries, candies, mints, mochi, Poke Puffs, regional
 * treats), eaten and found bitter (Energy Root, Remedy: they cost friendship), sprayed (potions and status cures), drunk
 * from the bottle (elixirs, ethers, PP Ups, vitamins, juices), sprinkled over it (Heal Powder), pressed to its chest
 * (evolution stones and Cobblemon's other evolution items, the Link Cable, Ability Capsule and Patch, feathers, bottle
 * caps) or to its brow (a TM). The sounds are the ones Cobblemon plays at the Pokemon when it applies one of these items,
 * so hearing one at the Pokemon is the server's word that the use went through. An item given to hold (picked in
 * Cobblemon's wheel, any item) is handed over on the palm; the game's pickup sound Cobblemon plays at the Pokemon then is
 * the server's word.
 */
public final class FeedItems {
    /** The hand's gesture for an item. */
    public enum Gesture {
        PALM, BITTER, SPRAY, DRINK, SPRINKLE, PRESS, TEACH,
        /** Given to hold (or taken back) through Cobblemon's wheel: handed over on the palm, not by the item. */
        HOLD;

        /** Eaten from the palm: bitten, chewed, may be tossed to a mouth out of reach. */
        public boolean eaten() {
            return this == PALM || this == BITTER;
        }

        /** Held out on the open palm and taken from it: eaten, or given to hold. */
        public boolean onPalm() {
            return eaten() || this == HOLD;
        }

        /** Pressed to the Pokemon (a stone to the chest, a TM to the brow) and taken in with a glow. */
        public boolean pressed() {
            return this == PRESS || this == TEACH;
        }
    }

    /** Cobblemon's items that evolve a Pokemon when used on it (stones, Link Cable, apples, scrolls and the like). */
    public static final TagKey<Item> EVOLUTION_ITEMS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath("cobblemon", "evolution_items"));

    private static final ResourceLocation HANDING_SOUND = ResourceLocation.withDefaultNamespace("entity.item.pickup");

    /** Cobblemon's and the game's sounds of a Pokemon taking one of the items above, played at the Pokemon. */
    public static final Set<ResourceLocation> TAKING_SOUNDS = Set.of(
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.berry.eat"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.berry.eat.full"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.candy.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.herb.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.feather.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.spray.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.liquid.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.medicine.pills.use"),
            ResourceLocation.withDefaultNamespace("entity.generic.eat"),
            ResourceLocation.withDefaultNamespace("entity.generic.drink"),
            ResourceLocation.withDefaultNamespace("entity.player.burp"),
            // An item evolution unlocked, a Link Cable, an Ability Capsule or Patch used; a TM taught.
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.use"),
            ResourceLocation.fromNamespaceAndPath("cobblemon", "item.tm.use"));

    private FeedItems() {
    }

    /** How the item is given by hand, or null when it is not. */
    public static Gesture gesture(ItemStack stack) {
        Item item = stack.getItem();
        if (item instanceof BerryItem) {
            return item instanceof PokemonSelectingItem || item instanceof PokemonAndMoveSelectingItem ? Gesture.PALM : null;
        }
        if (item instanceof CandyItem || item instanceof MintItem || item instanceof MochiItem || item instanceof FreshStartMochiItem
                || item instanceof PokePuffItem || item instanceof RegionalFoodItem) {
            return Gesture.PALM;
        }
        if (item instanceof EnergyRootItem || item instanceof RemedyItem) {
            return Gesture.BITTER;
        }
        if (item instanceof PotionItem || item instanceof StatusCureItem) {
            return Gesture.SPRAY;
        }
        if (item instanceof ElixirItem || item instanceof EtherItem || item instanceof PPUpItem || item instanceof VitaminItem
                || item instanceof BerryJuiceItem || item instanceof AprijuiceItem) {
            return Gesture.DRINK;
        }
        if (item instanceof HealPowderItem) {
            return Gesture.SPRINKLE;
        }
        if (item instanceof TechnicalMachineItem) {
            return Gesture.TEACH;
        }
        if (item instanceof LinkCableItem || item instanceof AbilityChangeItem<?> || item instanceof FeatherItem
                || item instanceof HyperTrainingItem || stack.is(EVOLUTION_ITEMS)) {
            return Gesture.PRESS;
        }
        return null;
    }

    /** The item is given to a Pokemon by hand when used on it. */
    public static boolean isGiven(ItemStack stack) {
        return gesture(stack) != null;
    }

    /**
     * The use goes straight to the Pokemon looked at. An item that works on one move (a PP berry, an Ether, a PP Up)
     * first asks which move, on a screen: it is given only after that, so its hand starts with Cobblemon's sound.
     */
    public static boolean givenAtClick(ItemStack stack) {
        return isGiven(stack) && stack.getItem() instanceof PokemonSelectingItem;
    }

    /**
     * Used by clicking the Pokemon itself: Cobblemon's server takes an item evolution, a Link Cable, a TM or an Ability
     * Capsule from the click on the entity (its {@code mobInteract}), not from the item's own use.
     */
    public static boolean givenOnEntity(ItemStack stack) {
        Gesture gesture = gesture(stack);
        return gesture != null && gesture.pressed() && !(stack.getItem() instanceof PokemonSelectingItem)
                && !(stack.getItem() instanceof PokemonAndMoveSelectingItem);
    }

    /**
     * Given when a real hand (VR) holds it to the Pokemon: all of the above, but what Cobblemon uses from the click on the
     * entity only from the main hand, as Cobblemon does, and no plain Poke Puff, which is the player's own food.
     */
    public static boolean isGivenByHand(ItemStack stack, InteractionHand hand) {
        if (stack.getItem() instanceof PokePuffItem) {
            FlavourComponent flavour = stack.get(CobblemonItemComponents.FLAVOUR);
            if (flavour == null || flavour.getFlavours().isEmpty()) {
                return false;
            }
        }
        return givenAtClick(stack) || givenAfterMoveScreen(stack) || givenOnEntity(stack) && hand == InteractionHand.MAIN_HAND;
    }

    /** Given after Cobblemon's move screen. */
    public static boolean givenAfterMoveScreen(ItemStack stack) {
        return isGiven(stack) && stack.getItem() instanceof PokemonAndMoveSelectingItem;
    }

    /**
     * Cobblemon gives a regional treat to the player, not to the Pokemon, when the player could eat it (hungry, or in
     * creative) and is not sneaking: the same test as its server, so the hand is not held out for a treat the player eats.
     */
    public static boolean playerEatsIt(Player player, ItemStack stack) {
        if (!(stack.getItem() instanceof RegionalFoodItem)) {
            return false;
        }
        return (player.getFoodData().needsFood() || player.getAbilities().instabuild) && !player.isShiftKeyDown();
    }

    public static boolean isTakingSound(ResourceLocation sound) {
        return TAKING_SOUNDS.contains(sound);
    }

    /** The sound Cobblemon plays at the Pokemon when it is given an item to hold or gives its own back. */
    public static boolean isHandingSound(ResourceLocation sound) {
        return HANDING_SOUND.equals(sound);
    }
}
