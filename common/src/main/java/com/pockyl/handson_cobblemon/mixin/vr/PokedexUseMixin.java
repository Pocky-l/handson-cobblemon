package com.pockyl.handson_cobblemon.mixin.vr;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.BlockHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.station.VrStationUse;

/** With tracked hands (VR): the use of the off hand's Pokedex puts it away again, and a block's use is told to the stations. */
@Mixin(MultiPlayerGameMode.class)
abstract class PokedexUseMixin {
    @Inject(method = "useItem", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$putAway(Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (VrPokedex.onUseItem(hand)) {
            cir.setReturnValue(InteractionResult.CONSUME);
        }
    }

    @Inject(method = "useItemOn", at = @At("HEAD"))
    private void handson_cobblemon$usesBlock(LocalPlayer player, InteractionHand hand, BlockHitResult hit,
                                             CallbackInfoReturnable<InteractionResult> cir) {
        VrStationUse.before(player, hit.getBlockPos());
    }
}
