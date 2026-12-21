package com.pockyl.handson_cobblemon.mixin;

import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.DisplayTexture;

/**
 * Cobblemon's Pokedex tooltips blur what lies under them with the game's menu blur, which works on the window. While the
 * Pokedex is drawn on the device's displays, what lies under them is the display's picture: the tooltip is kept on the
 * display and the blur runs on that picture instead; the window is left alone.
 */
@Mixin(GameRenderer.class)
abstract class GameRendererMixin {
    @Inject(method = "processBlurEffect", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$blurOnDisplay(float partialTick, CallbackInfo ci) {
        if (DisplayTexture.isDrawing()) {
            DisplayTexture.tooltip(partialTick);
            ci.cancel();
        }
    }
}
