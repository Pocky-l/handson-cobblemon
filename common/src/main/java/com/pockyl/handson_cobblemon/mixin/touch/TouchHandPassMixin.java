package com.pockyl.handson_cobblemon.mixin.touch;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.touch.PetHand;

/** How the game draws the hands, changed while petting. */
@Mixin(GameRenderer.class)
abstract class TouchHandPassMixin {
    /** With the interface hidden (F1) the game draws no hands; the petting one is drawn all the same. */
    @ModifyExpressionValue(method = "renderItemInHand", require = 0,
            at = @At(value = "FIELD", target = "Lnet/minecraft/client/Options;hideGui:Z"))
    private boolean handson_cobblemon$petWithoutGui(boolean hidden) {
        return hidden && !PetHand.isAlone();
    }

    /**
     * The game forgets the world's depth before the hands, so they lie over everything. The petting hand is drawn at its
     * true depth, so with the world's depth kept the Pokemon covers what of the hand is behind it.
     */
    @WrapOperation(method = "renderLevel", require = 0,
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", remap = false))
    private void handson_cobblemon$petAmongTheWorld(int mask, boolean checkError, Operation<Void> clear) {
        if (!PetHand.isAmongTheWorld()) {
            clear.call(mask, checkError);
        }
    }
}
