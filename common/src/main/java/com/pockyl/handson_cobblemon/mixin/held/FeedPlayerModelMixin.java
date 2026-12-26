package com.pockyl.handson_cobblemon.mixin.held;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.FeedPose;

/** Seen from outside, a feeding player holds the arm out to the Pokemon. */
@Mixin(value = PlayerModel.class, priority = 2400)
abstract class FeedPlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$holdOut(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                           float netHeadYaw, float headPitch, CallbackInfo ci) {
        FeedPose.apply((PlayerModel<?>) (Object) this, entity, ageInTicks);
    }
}
