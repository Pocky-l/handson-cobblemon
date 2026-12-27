package com.pockyl.handson_cobblemon.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.HeldVignette;

/**
 * Nothing of the HUD between the eyes and the held Pokedex: no crosshair over its displays, no hotbar under the hands;
 * only the soft vignette while it is taken up. The HUD comes back once the Pokedex lies in the hand again.
 *
 * <p>The whole call is left out, outside every other mod's wrapper of it (hence the priority; Gnetum's is up to 1500), not
 * {@code Gui.render} from within: Gnetum keeps the HUD in a see-through picture of its own, and the vignette, which darkens
 * what is under it, made that picture solid black over the whole window.
 */
@Mixin(value = GameRenderer.class, priority = 2000)
abstract class HeldHudMixin {
    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/Gui;render(Lnet/minecraft/client/gui/GuiGraphics;Lnet/minecraft/client/DeltaTracker;)V"))
    private void handson_cobblemon$hideWhileHeld(Gui gui, GuiGraphics graphics, DeltaTracker deltaTracker, Operation<Void> render) {
        if (HeldPokedex.isShown()) {
            HeldVignette.draw(graphics);
        } else {
            render.call(gui, graphics, deltaTracker);
        }
    }
}
