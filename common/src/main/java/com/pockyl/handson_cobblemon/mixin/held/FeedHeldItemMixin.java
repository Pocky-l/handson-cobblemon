package com.pockyl.handson_cobblemon.mixin.held;

import com.cobblemon.mod.common.client.render.item.HeldItemRenderer;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.FeedPokemon;

/**
 * Cobblemon draws the item a Pokemon holds on its model. While an item given to it by hand is still on the palm, the
 * model keeps showing what it held before; the drawing itself stays Cobblemon's.
 */
@Mixin(HeldItemRenderer.class)
abstract class FeedHeldItemMixin {
    @Unique
    private boolean handson_cobblemon$again;

    @Inject(method = "renderOnModel", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void handson_cobblemon$shown(ItemStack item, PosableState state, PoseStack poseStack, MultiBufferSource buffer,
                                         int light, boolean frontLight, LivingEntity entity, CallbackInfo ci) {
        if (handson_cobblemon$again) {
            return;
        }
        ItemStack shown = FeedPokemon.shownItem(entity, item);
        if (shown == item) {
            return;
        }
        ci.cancel();
        handson_cobblemon$again = true;
        try {
            ((HeldItemRenderer) (Object) this).renderOnModel(shown, state, poseStack, buffer, light, frontLight, entity);
        } finally {
            handson_cobblemon$again = false;
        }
    }
}
