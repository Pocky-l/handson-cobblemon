package com.pockyl.handson_cobblemon.client.vr;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;

import com.pockyl.diegesis.api.client.HandLook;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.handson_cobblemon.client.HeldPokedexRenderer;
import com.pockyl.handson_cobblemon.client.PokedexDisplay;
import com.pockyl.handson_cobblemon.client.PokedexModel;

/**
 * The Pokedex as tracked hands hold it (VR), closed, on its way and open, with the scanner's pane over it. The VR mod draws only
 * the bare arm.
 */
final class VrPokedexLook implements HandLook {
    /**
     * How Vivecraft holds this item (its pose for things held as a goat horn, for a controller that points 40 degrees over its grip
     * as the common ones do), before the model's own place in the right hand, which it uses for both: the closed device keeps its
     * size and turn. Only its place is another: there it floated a few centimetres before the arm's end, here its lower edge is in
     * the hand, where it is held open too.
     */
    private static final float ACROSS = -0.05F;
    private static final float UP = -0.005F;
    private static final float AHEAD = -0.02F;
    private static final float TILT = -5.0F;
    private static final float SCALE = 0.3F;

    /** The closed device's space to the hand's. */
    static Matrix4f closed(ItemStack stack) {
        PoseStack pose = new PoseStack();
        pose.translate(ACROSS, UP, AHEAD);
        pose.mulPose(Axis.XP.rotationDegrees(TILT));
        pose.scale(SCALE, SCALE, SCALE);
        HeldPokedexRenderer.toRightHand(stack, pose);
        return new Matrix4f(pose.last().pose());
    }

    @Override
    public boolean draws(InteractionHand hand, ItemStack stack) {
        return VrPokedex.isOurs(stack);
    }

    @Override
    public void frame(WorldHand hand, ItemStack stack, float partialTick) {
        if (VrPokedex.isShown() && hand.hand() == VrPokedex.hand()) {
            VrPokedex.frame(hand);
        }
        VrScan.frame(hand, stack);
    }

    @Override
    public void draw(WorldHand hand, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
        LocalPlayer player = Minecraft.getInstance().player;
        boolean opened = VrPokedex.isShown() && hand.hand() == VrPokedex.hand();
        pose.pushPose();
        pose.mulPose(opened ? VrPokedex.device() : closed(stack));
        HeldPokedexRenderer.device(pose, buffers, stack, opened ? VrPokedex.bend() : PokedexModel.HALF_OPEN,
                opened || player != null && PokedexDisplay.shows(player, stack), light);
        pose.popPose();
        VrScan.draw(hand.hand(), pose, buffers);
    }
}
