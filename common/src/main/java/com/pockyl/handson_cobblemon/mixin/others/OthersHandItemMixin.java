package com.pockyl.handson_cobblemon.mixin.others;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.others.OthersDevice;

/**
 * The items in a player's hands, third person: the Pokedex held up is drawn between both hands instead of in its hand, and
 * the other hand's item is tucked away while that hand holds the device too.
 */
@Mixin(ItemInHandLayer.class)
abstract class OthersHandItemMixin {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$pokedexUp(LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm,
                                             PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        if (stack.isEmpty()) {
            return;
        }
        if (OthersDevice.render(((RenderLayer<?, ?>) (Object) this).getParentModel(), entity, stack, arm, poseStack, buffer, packedLight)
                || OthersDevice.otherItemScale(entity, arm) <= 0.0F) {
            ci.cancel();
        }
    }

    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;"
                    + "Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;Z"
                    + "Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"),
            require = 0)
    private void handson_cobblemon$tuckAway(LivingEntity entity, ItemStack stack, ItemDisplayContext context, HumanoidArm arm,
                                            PoseStack poseStack, MultiBufferSource buffer, int packedLight, CallbackInfo ci) {
        float scale = OthersDevice.otherItemScale(entity, arm);
        if (scale < 1.0F) {
            poseStack.scale(scale, scale, scale);
        }
    }
}
