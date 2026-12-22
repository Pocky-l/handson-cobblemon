package com.pockyl.handson_cobblemon.mixin.held;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.held.Feeding;
import com.pockyl.handson_cobblemon.held.VrGive;

/**
 * The item use, or the click on an entity, has gone to the server as the game sends it; a treat used on one's own Pokemon
 * is then held out to it, a stone or TM clicked on it pressed to it.
 */
@Mixin(MultiPlayerGameMode.class)
abstract class FeedGameModeMixin {
    /** In VR: a use key pressed while the hand gives by itself means the same giving, not another. */
    @Inject(method = {"useItem", "interact", "interactAt"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$givenByHand(CallbackInfoReturnable<InteractionResult> cir, @Local(argsOnly = true) InteractionHand hand) {
        if (VrGive.takesUse(hand)) {
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }

    @Inject(method = "useItem", at = @At("RETURN"), require = 0)
    private void handson_cobblemon$feed(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        Feeding.afterUseItem(player, hand, cir.getReturnValue());
    }

    @Inject(method = "interact", at = @At("RETURN"), require = 0)
    private void handson_cobblemon$press(Player player, Entity target, InteractionHand hand,
                                         CallbackInfoReturnable<InteractionResult> cir) {
        Feeding.afterInteract(player, target, hand, cir.getReturnValue());
    }
}
