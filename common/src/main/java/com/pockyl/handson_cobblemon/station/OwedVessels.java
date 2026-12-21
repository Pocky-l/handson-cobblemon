package com.pockyl.handson_cobblemon.station;

import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.List;

/**
 * What Cobblemon's campfire block entity carries for dishes cooked without their vessel ({@link PotVessels}), added by
 * {@code mixin/station/CampfireVesselsMixin}: how many dishes in the result slot still owe their vessel. The block entity's data
 * carries the count to the client.
 */
public interface OwedVessels {
    /** Dishes in the result slot that owe their vessel: never more than lie there. */
    int handson_cobblemon$owed();

    /** The count as kept, before it is matched to the result slot: what is saved and sent. */
    int handson_cobblemon$owedKept();

    /** The vessel the dishes were cooked for (null when none owes one). */
    Item handson_cobblemon$owedVessel();

    /** The count and vessel read from saved or sent data. */
    void handson_cobblemon$loadOwed(int owed, Item vessel);

    /** The vessels the grid is cooked with this tick (null: as it lies), as the server's tick starts. */
    PotVessels.Served handson_cobblemon$servedFor(Level level, List<ItemStack> grid);

    /** A cooking finished: what came into the result slot owes its vessel when it was cooked without one. */
    void handson_cobblemon$cooked();

    /** The vessels the result slot's dish may be served in (empty when nothing there owes one). */
    List<Item> handson_cobblemon$vessels();

    /**
     * How many of the result slot's dishes the player may take now: the paid ones first, then one owing dish per vessel of the
     * kind {@link PotVessels#vesselSlot} finds ({@code carried}: the stack on the player's cursor). A creative player too: a dish
     * served in something never leaves without it.
     */
    int handson_cobblemon$takeable(Player player, ItemStack carried);

    /** The vessel a serving taken now is served in when that makes it another dish (a tea in a teacup); else null. */
    Item handson_cobblemon$servingIn(Player player, ItemStack carried);

    /**
     * Someone took dishes from the result slot (it holds fewer now): their vessels come out of the taker's cursor and inventory, and
     * owing dishes taken whole without a vessel for each (a number key's swap) go back into the slot from {@code taken}. Cobblemon's
     * shift-click passes the emptied stack, so what was taken is read from the slot, not from the stack.
     */
    void handson_cobblemon$pay(Player player, ItemStack carried, ItemStack taken);

    /** The pot is broken or taken off: dishes owing a vessel are spilled, not dropped. */
    void handson_cobblemon$spill();
}
