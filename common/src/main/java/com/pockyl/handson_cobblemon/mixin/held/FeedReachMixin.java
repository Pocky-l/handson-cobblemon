package com.pockyl.handson_cobblemon.mixin.held;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.held.FeedReach;

/** On the server: an item used with a real hand at a Pokemon (VR) is used on that Pokemon ({@link FeedReach}). */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class FeedReachMixin {
    @WrapOperation(method = "handleUseItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;useItem(Lnet/minecraft/server/level/ServerPlayer;"
                    + "Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/InteractionHand;)"
                    + "Lnet/minecraft/world/InteractionResult;"))
    private InteractionResult handson_cobblemon$atTheHand(ServerPlayerGameMode gameMode, ServerPlayer player, Level level,
                                                          ItemStack stack, InteractionHand hand, Operation<InteractionResult> original) {
        return FeedReach.use(player, stack, hand, () -> original.call(gameMode, player, level, stack, hand));
    }
}
