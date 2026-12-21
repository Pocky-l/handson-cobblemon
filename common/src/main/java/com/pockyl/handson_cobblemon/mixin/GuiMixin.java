package com.pockyl.handson_cobblemon.mixin;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.HeldVignette;

/**
 * Nothing of the HUD between the eyes and the held Pokedex: no crosshair over its displays, no hotbar under the hands;
 * only the soft vignette while it is taken up. The HUD comes back once the Pokedex lies in the hand again.
 */
@Mixin(Gui.class)
abstract class GuiMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$hideWhileHeld(GuiGraphics guiGraphics, DeltaTracker deltaTracker, CallbackInfo ci) {
        if (!HeldPokedex.isShown()) {
            return;
        }
        HeldVignette.draw(guiGraphics);
        ci.cancel();
    }
}
