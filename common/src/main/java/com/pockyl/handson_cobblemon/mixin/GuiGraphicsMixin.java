package com.pockyl.handson_cobblemon.mixin;

import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.DisplayTexture;
import com.pockyl.handson_cobblemon.client.ScreenDisplay;
import com.pockyl.handson_cobblemon.client.TmDisplay;

import java.util.List;

/**
 * The game clips scrolling lists in window pixels; on the device's display they must be clipped in the display texture's
 * pixels, or the Pokedex's lists show in the wrong place or not at all. Its clip to the Pokemon's portrait is also where
 * the portrait is moved against the panel as the device tilts ({@link DisplayTexture#clipped}). A tooltip the TM Machine's
 * screen draws on its lid is kept and drawn by the real cursor instead, where the glass would cut it ({@link TmDisplay}).
 */
@Mixin(GuiGraphics.class)
abstract class GuiGraphicsMixin implements TmDisplay.TooltipDrawing {
    @Shadow
    private void flushIfManaged() {
        throw new AssertionError();
    }

    @Shadow
    private void renderTooltipInternal(Font font, List<ClientTooltipComponent> components, int mouseX, int mouseY,
                                       ClientTooltipPositioner positioner) {
        throw new AssertionError();
    }

    @Override
    public void handson_cobblemon$drawTooltip(Font font, List<ClientTooltipComponent> components, int mouseX, int mouseY,
                                              ClientTooltipPositioner positioner) {
        renderTooltipInternal(font, components, mouseX, mouseY, positioner);
    }

    @Inject(method = "renderTooltipInternal", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$keepTmTooltip(Font font, List<ClientTooltipComponent> components, int mouseX, int mouseY,
                                                 ClientTooltipPositioner positioner, CallbackInfo ci) {
        if (TmDisplay.keepsTooltips() && !components.isEmpty()) {
            TmDisplay.keepTooltip(font, components, positioner);
            ci.cancel();
        }
    }

    @Inject(method = "applyScissor", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$clipOnDisplay(ScreenRectangle rectangle, CallbackInfo ci) {
        ScreenDisplay display = ScreenDisplay.drawing();
        if (display != null) {
            flushIfManaged();
            display.clip(rectangle);
            ci.cancel();
            return;
        }
        if (!DisplayTexture.isDrawing()) {
            return;
        }
        flushIfManaged();
        if (rectangle == null) {
            RenderSystem.disableScissor();
        } else {
            int scale = DisplayTexture.scale();
            RenderSystem.enableScissor(rectangle.left() * scale, DisplayTexture.height() - rectangle.bottom() * scale,
                    Math.max(0, rectangle.width() * scale), Math.max(0, rectangle.height() * scale));
        }
        DisplayTexture.clipped(rectangle);
        ci.cancel();
    }
}
