package com.pockyl.handson_cobblemon.mixin.touch;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.touch.PetHand;

/** {@link TouchHandPassMixin} for Iris, which draws the hands itself while a shader pack is on. Does nothing without Iris. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pathways.HandRenderer", remap = false)
abstract class TouchIrisHandMixin {
    @Inject(method = "canRender", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private void handson_cobblemon$petWithoutGui(Camera camera, GameRenderer renderer, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ() && PetHand.isAlone() && !camera.isDetached()
                && camera.getEntity() == Minecraft.getInstance().player) {
            cir.setReturnValue(true);
        }
    }

    /**
     * Iris squeezes the hands' depth to an eighth, in front of the world; the petting hand keeps its true one. Hands-On Vanilla does the
     * same for its own petting: an expression value goes through both, a constant only one of them may modify.
     */
    @ModifyExpressionValue(method = "setupGlState", at = @At(value = "CONSTANT", args = "floatValue=0.125"), remap = false, require = 0)
    private float handson_cobblemon$petAmongTheWorld(float squeeze) {
        return PetHand.isAmongTheWorld() ? 1.0F : squeeze;
    }
}
