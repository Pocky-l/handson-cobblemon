package com.pockyl.handson_cobblemon.mixin.healing;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.healing.HealingTray;

/**
 * Around Cobblemon's renderer of a Healing Machine: the balls not landed yet stay out of its draw, the balls in the hand
 * and in the air are drawn after it. Vanilla's dispatcher, right around the one call, so nothing of Cobblemon is changed.
 */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class HealingTrayMixin {
    @Inject(method = "setupAndRender", at = @At("HEAD"), require = 0)
    private static <T extends BlockEntity> void handson_cobblemon$hide(BlockEntityRenderer<T> renderer, T blockEntity,
            float partialTick, PoseStack poseStack, MultiBufferSource buffers, CallbackInfo callback) {
        HealingTray.beforeRender(blockEntity, partialTick);
    }

    @Inject(method = "setupAndRender", at = @At("RETURN"), require = 0)
    private static <T extends BlockEntity> void handson_cobblemon$deal(BlockEntityRenderer<T> renderer, T blockEntity,
            float partialTick, PoseStack poseStack, MultiBufferSource buffers, CallbackInfo callback) {
        HealingTray.afterRender(blockEntity, partialTick, poseStack, buffers);
    }
}
