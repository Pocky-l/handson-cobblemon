package com.pockyl.handson_cobblemon.client;

import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

/**
 * The world's edges darken softly while the Pokedex is taken up, so the eye stays on the device; the middle stays clear.
 * It follows the device's way up and back, so it neither pops in nor out.
 */
public final class HeldVignette {
    private static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    private static final float STRENGTH = 0.5F;

    private HeldVignette() {
    }

    public static void draw(GuiGraphics graphics) {
        float strength = STRENGTH * HeldPokedex.part(HeldPokedex.phase(), 0.0F, 1.0F);
        if (strength <= 0.0F) {
            return;
        }
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        graphics.setColor(strength, strength, strength, 1.0F);
        int width = graphics.guiWidth();
        int height = graphics.guiHeight();
        graphics.blit(TEXTURE, 0, 0, -90, 0.0F, 0.0F, width, height, width, height);
        graphics.flush();
        graphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }
}
