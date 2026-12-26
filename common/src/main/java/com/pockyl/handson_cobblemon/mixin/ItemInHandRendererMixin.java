package com.pockyl.handson_cobblemon.mixin;

import com.cobblemon.mod.common.item.PokedexItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.MapItem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.HeldPokedexRenderer;
import com.pockyl.handson_cobblemon.client.OtherHands;

/**
 * The Pokedex in the hand gets its displays drawn on it; while it is taken up (and while the use key is held on it, before
 * Cobblemon's scanner opens), the hands are drawn holding it instead of what the game would draw in them.
 */
@Mixin(ItemInHandRenderer.class)
abstract class ItemInHandRendererMixin {
    @Shadow
    private void renderMapHand(PoseStack poseStack, MultiBufferSource buffer, int packedLight, HumanoidArm side) {
        throw new AssertionError();
    }

    @Shadow
    private void renderArmWithItem(AbstractClientPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                   float swingProgress, ItemStack stack, float equippedProgress, PoseStack poseStack,
                                   MultiBufferSource buffer, int combinedLight) {
        throw new AssertionError();
    }

    @Shadow
    private void renderPlayerArm(PoseStack poseStack, MultiBufferSource buffer, int combinedLight, float equippedProgress,
                                 float swingProgress, HumanoidArm side) {
        throw new AssertionError();
    }

    @Shadow
    private void applyItemArmTransform(PoseStack poseStack, HumanoidArm hand, float equippedProg) {
        throw new AssertionError();
    }

    @Shadow
    public abstract void renderItem(LivingEntity entity, ItemStack itemStack, ItemDisplayContext displayContext, boolean leftHand,
                                    PoseStack poseStack, MultiBufferSource buffer, int seed);

    /**
     * The game drops an item out of view and brings it back up after a use that takes effect at once, which Cobblemon's
     * Pokedex is on the client: it would dip just before it is taken up. It stays in the hand instead.
     */
    @Inject(method = "itemUsed", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$keepPokedex(InteractionHand hand, CallbackInfo ci) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.getItemInHand(hand).getItem() instanceof PokedexItem) {
            ci.cancel();
        }
    }

    /** The Pokedex in a hand, first person, as the game draws it: its displays show the live Pokedex screen. */
    @Inject(method = "renderItem", at = @At("TAIL"))
    private void handson_cobblemon$pokedexDisplays(LivingEntity entity, ItemStack stack, ItemDisplayContext context, boolean leftHand,
                                                   PoseStack poseStack, MultiBufferSource buffer, int light, CallbackInfo ci) {
        if (context.firstPerson() && entity == Minecraft.getInstance().player) {
            HeldPokedexRenderer.inHand(entity, stack, leftHand, poseStack, buffer, light);
        }
    }

    @Inject(method = "renderHandsWithItems", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$holdPokedex(float partialTicks, PoseStack poseStack, MultiBufferSource.BufferSource buffer,
                                               LocalPlayer player, int combinedLight, CallbackInfo ci) {
        if (!HeldPokedex.isShown() && !HeldPokedex.pressing(player) || !OtherHands.mayDrawBoth()) {
            return;
        }
        float pitch = Mth.lerp(partialTicks, player.xRotO, player.getXRot());
        HeldPokedexRenderer.render(partialTicks, poseStack, buffer, player, combinedLight,
                (pose, side) -> renderMapHand(pose, buffer, combinedLight, side),
                (pose, hand, away) -> handson_cobblemon$heldItem(player, partialTicks, pitch, hand, away, pose, buffer, combinedLight));
        buffer.endBatch();
        ci.cancel();
    }

    /**
     * The hand as the game draws it. While the Pokedex is in use Cobblemon hides both hands' items, so for that moment a
     * plain item or the bare main hand is drawn here the way the game draws them, and the other hand does not blink.
     */
    private void handson_cobblemon$heldItem(LocalPlayer player, float partialTicks, float pitch, InteractionHand hand,
                                            float away, PoseStack poseStack, MultiBufferSource buffer, int combinedLight) {
        ItemStack stack = player.getItemInHand(hand);
        if (!player.isUsingItem() || !(player.getUseItem().getItem() instanceof PokedexItem)) {
            renderArmWithItem(player, partialTicks, pitch, hand, 0.0F, stack, away, poseStack, buffer, combinedLight);
            return;
        }
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        if (stack.isEmpty()) {
            if (hand == InteractionHand.MAIN_HAND && !player.isInvisible()) {
                renderPlayerArm(poseStack, buffer, combinedLight, away, 0.0F, arm);
            }
            return;
        }
        if (stack.getItem() instanceof MapItem || stack.getItem() instanceof CrossbowItem) {
            return;
        }
        poseStack.pushPose();
        applyItemArmTransform(poseStack, arm, away);
        boolean right = arm == HumanoidArm.RIGHT;
        renderItem(player, stack, right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND,
                !right, poseStack, buffer, combinedLight);
        poseStack.popPose();
    }
}
