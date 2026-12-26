package com.pockyl.handson_cobblemon.mixin.held;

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

import com.pockyl.handson_cobblemon.held.FeedHand;

/** While feeding, the hand that holds the treat is drawn holding it out to the Pokemon; the other hand stays the game's. */
// After mods that draw no hand here (First-person Model, 1000) and Diegesis' motions (1400).
@Mixin(value = ItemInHandRenderer.class, priority = 1500)
abstract class FeedHandMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$feed(AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                        float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                        MultiBufferSource buffer, int combinedLight, CallbackInfo ci) {
        if (FeedHand.render(player, hand, partialTicks, equippedProgress, poseStack, buffer, combinedLight)) {
            ci.cancel();
        }
    }
}
