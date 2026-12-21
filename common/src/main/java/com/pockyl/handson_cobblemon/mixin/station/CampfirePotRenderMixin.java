package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.diegesis.api.client.DiegesisClient;

/**
 * Where the campfire pot's scene is drawn it is the pot (Cobblemon's own model, this mod's lid, the broth, what lies in it), so
 * Cobblemon's renderer of the pot steps aside there; farther off, where scenes are not drawn, Cobblemon draws it as always.
 * Vanilla's dispatcher, not Cobblemon's renderer, so that nothing of Cobblemon is changed.
 */
@Mixin(BlockEntityRenderDispatcher.class)
abstract class CampfirePotRenderMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true, require = 0)
    private <E extends BlockEntity> void handson_cobblemon$potScene(E blockEntity, float partialTick, PoseStack poseStack,
            MultiBufferSource buffers, CallbackInfo callback) {
        if (blockEntity instanceof CampfireBlockEntity && DiegesisClient.isSceneDrawn(blockEntity.getBlockPos())) {
            callback.cancel();
        }
    }
}
