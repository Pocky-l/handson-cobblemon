package com.pockyl.handson_cobblemon.mixin.vr;

import com.cobblemon.mod.common.client.pokedex.PokedexScannerRenderer;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.vr.VrScan;

/** With the scanner's picture on the pane over the Pokedex in a tracked hand (VR), none of it goes onto the HUD. */
@Mixin(PokedexScannerRenderer.class)
abstract class PokedexScannerRendererMixin {
    @Inject(method = "onRenderOverlay", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$onDevice(GuiGraphics graphics, DeltaTracker tickCounter, CallbackInfo ci) {
        if (VrScan.isOnDevice()) {
            ci.cancel();
        }
    }
}
