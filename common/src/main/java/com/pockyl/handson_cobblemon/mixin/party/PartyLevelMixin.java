package com.pockyl.handson_cobblemon.mixin.party;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderBuffers;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import com.llamalad7.mixinextras.sugar.Local;

import com.pockyl.handson_cobblemon.party.VrParty;

/** The balls a tracked hand threw (VR) are drawn after the entities: they are none, and the game has no place for others. */
@Mixin(LevelRenderer.class)
abstract class PartyLevelMixin {
    @Shadow
    @Final
    private RenderBuffers renderBuffers;

    @Inject(method = "renderLevel", require = 0, at = @At(value = "INVOKE", ordinal = 0,
            target = "Lnet/minecraft/client/renderer/LevelRenderer;checkPoseStack(Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
    private void handson_cobblemon$thrownBalls(CallbackInfo ci, @Local(argsOnly = true) Camera camera) {
        VrParty.drawAir(camera.getPosition(), renderBuffers.bufferSource());
    }
}
