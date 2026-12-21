package com.pockyl.handson_cobblemon.mixin.touch;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.touch.Petting;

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

    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$tick(CallbackInfo ci) {
        Petting.tick((Minecraft) (Object) this);
    }
}
