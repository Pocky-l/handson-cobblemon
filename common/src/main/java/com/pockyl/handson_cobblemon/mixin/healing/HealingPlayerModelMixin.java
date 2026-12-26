package com.pockyl.handson_cobblemon.mixin.healing;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.healing.HealingPose;

/** Seen from outside, a player at a Healing Machine holds the main arm out to the tray and flicks each ball onto it. */
@Mixin(value = PlayerModel.class, priority = 2400)
abstract class HealingPlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$deal(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                        float netHeadYaw, float headPitch, CallbackInfo ci) {
        HealingPose.apply((PlayerModel<?>) (Object) this, entity, ageInTicks);
    }
}
