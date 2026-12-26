package com.pockyl.handson_cobblemon.mixin.healing;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.healing.HealingHand;

/**
 * At a Healing Machine the main hand deals the party's balls: the bare hand drawn by {@link HealingHand}; an item held
 * there goes down out of view first, drawn by the game itself, only lower.
 */
// After mods that draw no hand here (First-person Model, 1000) and Diegesis' motions (1400).
@Mixin(value = ItemInHandRenderer.class, priority = 1500)
abstract class HealingHandMixin {
    @Shadow
    private void renderArmWithItem(AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                   float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                   MultiBufferSource buffer, int combinedLight) {
    }

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$deal(AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                        float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                        MultiBufferSource buffer, int combinedLight, CallbackInfo ci) {
        if (hand != InteractionHand.MAIN_HAND || HealingHand.redrawing()) {
            return;
        }
        if (HealingHand.render(player, partialTicks, swingProgress, equippedProgress, poseStack, buffer, combinedLight)) {
            ci.cancel();
            return;
        }
        float down = stack.isEmpty() ? 0.0F : HealingHand.itemDown(player, partialTicks);
        if (down > equippedProgress) {
            ci.cancel();
            HealingHand.redraw(() -> renderArmWithItem(player, partialTicks, pitch, hand, swingProgress, stack,
                    down, poseStack, buffer, combinedLight));
        }
    }
}
