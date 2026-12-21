package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.api.cooking.Seasonings;
import com.cobblemon.mod.common.block.campfirepot.CampfireBlock;
import com.cobblemon.mod.common.block.campfirepot.CampfirePotColor;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.cobblemon.mod.common.item.CampfirePotItem;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Locale;

/**
 * What a Cobblemon campfire holds, read from its block entity on the client. The server sends the whole block entity (pot, grid,
 * seasonings, result) on every change of its items, so a pot nobody works at can be drawn as it is.
 */
public final class CampfirePots {
    private CampfirePots() {
    }

    public static CampfireBlockEntity at(BlockGetter level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity instanceof CampfireBlockEntity campfire ? campfire : null;
    }

    /** Whether a pot stands on the campfire: without one a use is the campfire's own (it takes a pot). */
    public static boolean hasPot(BlockGetter level, BlockPos pos) {
        CampfireBlockEntity campfire = at(level, pos);
        return campfire != null && campfire.getPotItem().getItem() instanceof CampfirePotItem;
    }

    /** The pot's colour as Cobblemon names its blocks and textures ({@code red}, {@code blue}...); null without a pot. */
    public static String color(CampfireBlockEntity campfire) {
        if (!(campfire.getPotItem().getItem() instanceof CampfirePotItem pot)) {
            return null;
        }
        CampfirePotColor color = pot.getColor();
        return color.name().toLowerCase(Locale.ROOT);
    }

    /** Whether the lid is on: Cobblemon cooks only then. */
    public static boolean lidOn(BlockState state) {
        return state.hasProperty(CampfireBlock.Companion.getLID()) && state.getValue(CampfireBlock.Companion.getLID());
    }

    /** Whether the pot is cooking now (lid on, a recipe in the grid). */
    public static boolean cooking(BlockState state) {
        return state.hasProperty(CampfireBlock.Companion.getCOOKING()) && state.getValue(CampfireBlock.Companion.getCOOKING());
    }

    /**
     * A slot of the campfire: the result 0, the grid 1 to 9, the seasonings 10 to 12. Read one by one: Cobblemon's
     * {@code getItems()} sends a block update on every call, which on the client re-meshes the campfire's chunk section, and
     * the scene reads the pot every frame.
     */
    public static ItemStack slot(CampfireBlockEntity campfire, int slot) {
        return campfire.getItem(slot);
    }

    public static ItemStack result(CampfireBlockEntity campfire) {
        return campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
    }

    /** How many dishes in the result slot owe their vessel. */
    public static int owedVessels(CampfireBlockEntity campfire) {
        return (Object) campfire instanceof OwedVessels owed ? owed.handson_cobblemon$owed() : 0;
    }

    /** Whether the stack can lie in a seasoning place (the slot's own rule). */
    public static boolean seasoning(ItemStack stack) {
        return Seasonings.INSTANCE.isSeasoning(stack);
    }
}
