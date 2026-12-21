package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotVessels;

import java.util.List;

/**
 * The campfire pot's server tick looks its grid up with the vessels of a dish cooked without them in its free cells
 * ({@link PotVessels}): the rest of the tick is Cobblemon's own (the lid, the time, the result slot, taking one from every cell).
 */
@Mixin(targets = "com.cobblemon.mod.common.block.entity.CampfireBlockEntity$Companion")
public abstract class CampfireTickMixin {
    // A wrap, not a Redirect: Loom's remapper writes Redirect's single At as an array, which MixinExtras cannot read on
    // Fabric (the client crashed at start); WrapOperation takes an array of At anyway.
    @WrapOperation(method = "serverTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/crafting/CraftingInput;of(IILjava/util/List;)Lnet/minecraft/world/item/crafting/CraftingInput;"))
    private CraftingInput handson_cobblemon$withVessel(int width, int height, List<ItemStack> grid, Operation<CraftingInput> original,
            @Local(argsOnly = true) Level level, @Local(argsOnly = true) CampfireBlockEntity campfire) {
        PotVessels.Served served = ((OwedVessels) (Object) campfire).handson_cobblemon$servedFor(level, grid);
        return original.call(width, height, served == null ? grid : PotVessels.withVessel(grid, served));
    }
}
