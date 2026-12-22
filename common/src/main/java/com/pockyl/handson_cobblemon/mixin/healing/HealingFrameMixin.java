package com.pockyl.handson_cobblemon.mixin.healing;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.healing.VrPalm;

/** Tracked hands (VR) over a Healing Machine are looked at before the hands and the machine are drawn, once for both eyes. */
@Mixin(Minecraft.class)
abstract class HealingFrameMixin {
    @Inject(method = "runTick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void handson_cobblemon$realPalm(boolean renderLevel, CallbackInfo ci) {
        VrPalm.frame((Minecraft) (Object) this);
    }
}
