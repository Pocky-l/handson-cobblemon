package com.pockyl.handson_cobblemon.mixin.touch;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.touch.PetReaction;

/**
 * A petted Pokemon gives under the hand. Cobblemon's renderer ends in the game's living-entity renderer, so the pose is
 * changed there, in the game's class, without touching Cobblemon's.
 */
@Mixin(LivingEntityRenderer.class)
abstract class TouchLivingRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER,
                    ordinal = 0),
            require = 0)
    private void handson_cobblemon$give(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                                        MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        PetReaction.apply(entity, partialTicks, poseStack);
    }
}
