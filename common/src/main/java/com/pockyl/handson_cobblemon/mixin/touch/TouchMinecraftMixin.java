package com.pockyl.handson_cobblemon.mixin.touch;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.touch.Petting;
import com.pockyl.handson_cobblemon.touch.VrPetting;

/**
 * The use click runs exactly as the game has it; petting looks at it before and after and starts only when nothing
 * took it. The tick moves the gestures on.
 */
@Mixin(Minecraft.class)
abstract class TouchMinecraftMixin {
    @Inject(method = "startUseItem", at = @At("HEAD"), require = 0)
    private void handson_cobblemon$beforeUse(CallbackInfo ci) {
        Petting.beforeUse((Minecraft) (Object) this);
    }

    @Inject(method = "startUseItem", at = @At("RETURN"), require = 0)
    private void handson_cobblemon$afterUse(CallbackInfo ci) {
        Petting.afterUse((Minecraft) (Object) this);
    }

    /** Before the hands and the Pokemon are drawn, once for both eyes. */
    @Inject(method = "runTick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void handson_cobblemon$realHands(boolean renderLevel, CallbackInfo ci) {
        VrPetting.frame((Minecraft) (Object) this);
    }

    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$tick(CallbackInfo ci) {
        Petting.tick((Minecraft) (Object) this);
    }
}
