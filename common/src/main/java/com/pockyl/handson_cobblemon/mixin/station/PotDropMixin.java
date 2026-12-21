package com.pockyl.handson_cobblemon.mixin.station;

import net.minecraft.core.BlockPos;
import net.minecraft.world.Container;
import net.minecraft.world.Containers;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.station.OwedVessels;

/**
 * A campfire broken or its pot taken off drops what it holds (Cobblemon's {@code onRemove} and {@code removePotItem}): a dish
 * still owing its vessel is soup with nothing to hold it and spills, or breaking the pot would make bowls out of nothing.
 */
@Mixin(Containers.class)
public abstract class PotDropMixin {
    @Inject(method = "dropContents(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/Container;)V",
            at = @At("HEAD"))
    private static void handson_cobblemon$spillOwed(Level level, BlockPos pos, Container container, CallbackInfo ci) {
        if (container instanceof OwedVessels owed) {
            owed.handson_cobblemon$spill();
        }
    }
}
