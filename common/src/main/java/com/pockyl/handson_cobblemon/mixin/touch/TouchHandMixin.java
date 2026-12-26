package com.pockyl.handson_cobblemon.mixin.touch;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.touch.PetHand;

/**
 * While petting, the empty main hand is drawn reaching out to the Pokemon; the other hand stays as the game has it, or
 * hidden with the interface (F1).
 */
// After mods that draw no hand here (First-person Model, 1000) and Diegesis' motions (1400).
@Mixin(value = ItemInHandRenderer.class, priority = 1500)
abstract class TouchHandMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$pet(AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                       float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                       MultiBufferSource buffer, int combinedLight, CallbackInfo ci) {
        if (hand == InteractionHand.MAIN_HAND && stack.isEmpty()
                && PetHand.render(player, partialTicks, swingProgress, equippedProgress, poseStack, buffer, combinedLight)) {
            ci.cancel();
        } else if (PetHand.isAlone()) {
            ci.cancel();
        }
    }
}
