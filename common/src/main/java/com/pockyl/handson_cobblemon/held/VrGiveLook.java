package com.pockyl.handson_cobblemon.held;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;

import com.pockyl.diegesis.api.client.HandLook;
import com.pockyl.diegesis.api.client.WorldHand;

/**
 * What a real hand holds while it gives (VR): the thing as it was in the hand, smaller with each bite, gone once it is taken in
 * or used up, then the next of the stack. The stack itself is one less from the server's word on, before the first bite.
 */
final class VrGiveLook implements HandLook {
    /** The next of the stack comes into the hand so long (ticks) after the last is gone, over so long. */
    private static final float NEXT_AFTER = 3.0F;
    private static final float NEXT_GROWS = 4.0F;

    /** The giving whose hand is drawn here: until an item to hold has changed hands, or the player takes another thing. */
    private static FeedGesture shown(InteractionHand hand) {
        FeedGesture gesture = VrGive.gesture(hand);
        return gesture == null || VrGive.isPutAway(gesture) || gesture.handedOver(gesture.time(Feeding.now(0.0F))) ? null : gesture;
    }

    @Override
    public boolean draws(InteractionHand hand, ItemStack stack) {
        return shown(hand) != null;
    }

    @Override
    public boolean drawsEmpty(InteractionHand hand) {
        return shown(hand) != null;
    }

    @Override
    public void draw(WorldHand hand, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        FeedGesture gesture = shown(hand.hand());
        if (gesture == null) {
            return;
        }
        float now = gesture.time(Feeding.now(partialTick));
        FeedGesture.Serving serving = gesture.inHand(now);
        if (serving != null) {
            if (!gesture.stack.isEmpty() && !gesture.isSinking(now)) {
                VrItem.drawInHand(gesture.stack, gesture.itemScale(serving, now), pose, buffers, light);
            }
            return;
        }
        if (gesture.kind == FeedItems.Gesture.HOLD || stack.isEmpty()) {
            return;
        }
        FeedGesture.Serving last = gesture.servings.get(gesture.servings.size() - 1);
        float next = Mth.clamp((now - gesture.itemGoneAt(last) - NEXT_AFTER) / NEXT_GROWS, 0.0F, 1.0F);
        VrItem.drawInHand(stack, FeedGesture.ease(next), pose, buffers, light);
    }
}
