package com.pockyl.handson_cobblemon.mixin.held;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.FeedPokemon;

/**
 * A Pokemon being fed reaches for the treat and bites. Cobblemon's renderer ends in the game's living-entity renderer, so
 * the pose is changed there, in the game's class; a tossed treat is drawn there too, on its way to the mouth, and after
 * the model the glow of a stone or TM pressed to it.
 */
@Mixin(LivingEntityRenderer.class)
abstract class FeedLivingRendererMixin {
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
            at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V", shift = At.Shift.AFTER,
                    ordinal = 0),
            require = 0)
    private void handson_cobblemon$eat(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                                       MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        FeedPokemon.apply(entity, partialTicks, poseStack, buffer, packedLight);
    }

    /** After the model: the glow of a stone or TM pressed to it, drawn over the body it would else be hidden by. */
    @Inject(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;"
            + "Lnet/minecraft/client/renderer/MultiBufferSource;I)V", at = @At("RETURN"), require = 0)
    private void handson_cobblemon$glow(LivingEntity entity, float entityYaw, float partialTicks, PoseStack poseStack,
                                        MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        FeedPokemon.afterModel(entity, partialTicks, poseStack, buffer);
    }
}
