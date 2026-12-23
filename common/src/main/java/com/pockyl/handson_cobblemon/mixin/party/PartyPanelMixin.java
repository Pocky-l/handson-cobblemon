package com.pockyl.handson_cobblemon.mixin.party;

import com.cobblemon.mod.common.client.CobblemonClient;
import net.minecraft.client.gui.GuiGraphics;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.party.VrPartyHud;

/**
 * Cobblemon has just drawn its HUD with the party's panel: a tracked hand (VR) works from that, and marks the place it is at. Should
 * Cobblemon rename this, no ball is taken off the panel and nothing else changes.
 */
@Mixin(value = CobblemonClient.class, remap = false)
abstract class PartyPanelMixin {
    @Inject(method = "beforeChatRender", at = @At("TAIL"), require = 0, remap = false)
    private void handson_cobblemon$partyPanel(GuiGraphics graphics, float partialTick, CallbackInfo ci) {
        VrPartyHud.onDrawn(graphics);
    }
}
