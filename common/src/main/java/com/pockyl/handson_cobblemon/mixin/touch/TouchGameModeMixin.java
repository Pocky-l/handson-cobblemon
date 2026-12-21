package com.pockyl.handson_cobblemon.mixin.touch;

import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.world.InteractionResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.touch.Petting;

/**
 * What the game made of the use click on an entity, on a block (the crosshair as drawn may be on a Pokemon while the
 * game picked the block behind it) or with the item in hand: a used click is never a pat.
 */
@Mixin(MultiPlayerGameMode.class)
abstract class TouchGameModeMixin {
    @Inject(method = {"interact", "interactAt", "useItemOn", "useItem"}, at = @At("RETURN"), require = 0)
    private void handson_cobblemon$noteResult(CallbackInfoReturnable<InteractionResult> cir) {
        Petting.noteResult(cir.getReturnValue());
    }
}
