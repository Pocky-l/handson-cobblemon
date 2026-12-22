package com.pockyl.handson_cobblemon.mixin.vr;

import com.mojang.blaze3d.platform.Window;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.client.vr.VrScan;

/**
 * Cobblemon lays its scanner's picture out over the window: while it is drawn for the pane over the Pokedex (VR), the window is
 * as big as the pane. Before Vivecraft, which answers here with the size of its own GUI: the lower priority is asked first.
 */
@Mixin(value = Window.class, priority = 900)
abstract class WindowMixin {
    @Inject(method = "getGuiScaledWidth", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$paneWidth(CallbackInfoReturnable<Integer> cir) {
        if (VrScan.isDrawing()) {
            cir.setReturnValue(VrScan.width());
        }
    }

    @Inject(method = "getGuiScaledHeight", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$paneHeight(CallbackInfoReturnable<Integer> cir) {
        if (VrScan.isDrawing()) {
            cir.setReturnValue(VrScan.height());
        }
    }
}
