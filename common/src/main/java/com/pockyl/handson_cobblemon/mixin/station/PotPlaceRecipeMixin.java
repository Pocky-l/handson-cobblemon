package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import net.minecraft.recipebook.ServerPlaceRecipe;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.RecipeBookMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.station.PotVessels;

/**
 * Cobblemon's recipe book placement into the campfire pot (its {@code handlePlacement} runs vanilla's placer): a dish cooked
 * without its vessel is laid without it ({@link PotVessels}), so the book neither needs a bowl in the inventory nor puts one
 * into the grid.
 */
@Mixin(ServerPlaceRecipe.class)
public abstract class PotPlaceRecipeMixin {
    @Shadow
    protected RecipeBookMenu<?, ?> menu;

    @Inject(method = "recipeClicked", at = @At("HEAD"), cancellable = true)
    @SuppressWarnings({"unchecked", "rawtypes"})
    private void handson_cobblemon$withoutVessel(ServerPlayer player, RecipeHolder recipe, boolean placeAll, CallbackInfo ci) {
        if (recipe == null || !(menu instanceof CookingPotMenu) || PotVessels.leftOut(player.level(), recipe)) {
            return;
        }
        RecipeHolder<?> without = PotVessels.withoutVessel(player.level(), recipe);
        if (without != recipe) {
            ci.cancel();
            ((ServerPlaceRecipe) (Object) this).recipeClicked(player, (RecipeHolder) without, placeAll);
        }
    }
}
