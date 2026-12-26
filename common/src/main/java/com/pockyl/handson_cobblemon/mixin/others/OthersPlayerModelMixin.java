package com.pockyl.handson_cobblemon.mixin.others;

import net.minecraft.client.model.PlayerModel;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.others.OthersPose;

/** Seen from outside, a player holding the Pokedex up holds it before the chest in both hands. */
@Mixin(value = PlayerModel.class, priority = 2400)
abstract class OthersPlayerModelMixin {
    @Inject(method = "setupAnim(Lnet/minecraft/world/entity/LivingEntity;FFFFF)V", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$holdPokedexUp(LivingEntity entity, float limbSwing, float limbSwingAmount, float ageInTicks,
                                                 float netHeadYaw, float headPitch, CallbackInfo ci) {
        OthersPose.apply((PlayerModel<?>) (Object) this, entity, ageInTicks);
    }
}
