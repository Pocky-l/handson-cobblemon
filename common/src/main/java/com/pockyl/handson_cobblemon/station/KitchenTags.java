package com.pockyl.handson_cobblemon.station;

import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * Item tags that say how food goes into the pot, as at every Hands-On kitchen station: a liquid is poured out of its container,
 * an egg is cracked, sugar dissolves. Packs add their own items to the tags.
 */
final class KitchenTags {
    /** A liquid in its container: poured out, the container never lies in the food. */
    static final TagKey<Item> POURED = tag("poured");
    /** Cracked open before it goes in: the shell never goes into the food. */
    static final TagKey<Item> CRACKED = tag("cracked");
    /** Dissolves in a soup: shaken in, nothing of it floats there. */
    static final TagKey<Item> DISSOLVES = tag("dissolves");
    /** What a dish is served in: never cooked, taken one per serving when the food is scooped out. */
    static final TagKey<Item> VESSELS = tag("vessels");


    private KitchenTags() {
    }

    static boolean is(ItemStack stack, TagKey<Item> tag) {
        return !stack.isEmpty() && stack.is(tag);
    }

    /** Whether {@code stack} goes in without floating whole: poured, cracked or dissolved. */
    static boolean sinks(ItemStack stack) {
        return is(stack, POURED) || is(stack, CRACKED) || is(stack, DISSOLVES);
    }

    private static TagKey<Item> tag(String name) {
        return TagKey.create(Registries.ITEM, HandsOnCobblemon.id(name));
    }
}
