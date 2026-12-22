package com.pockyl.handson_cobblemon.held;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHand;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

/**
 * An item in a real, tracked hand, where Vivecraft draws it: what is given is judged and drawn at the thing the player sees, not
 * at the palm under it.
 *
 * @param at     the item's middle in the world
 * @param top    the way its top points, unit length
 * @param half   from its middle to its top (blocks)
 * @param palm   the hand's own place
 * @param turned the item's turn and size in the world, about its middle
 */
record VrItem(Vec3 at, Vec3 top, double half, Vec3 palm, Matrix4f turned) {
    private static final ItemDisplayContext SHOWN = ItemDisplayContext.FIRST_PERSON_RIGHT_HAND;
    /**
     * How Vivecraft holds a thing before the model's own first-person place, which it uses for the right hand in both: in its own
     * units (metres of the player). A flat item, one that is eaten or drunk, and a block.
     */
    private static final Vector3f PLACE = new Vector3f(0.03F, 0.005F, -0.08F);
    private static final float PLACE_EATEN = 0.02F;
    private static final Vector3f PLACE_BLOCK = new Vector3f(0.0F, 0.005F, -0.1F);
    private static final float SIZE = 0.4F;
    private static final float SIZE_BLOCK = 0.3F;
    /** From the middle of an item's picture to its top, in parts of the model: pictures leave a margin. */
    private static final float HALF = 0.4F;

    /**
     * As the game draws a flat item in another player's hand: its middle over the arm's end and a little behind it, and from
     * there to its top (blocks).
     */
    private static final float SEEN_OVER = 0.29F;
    private static final float SEEN_BEHIND = 0.06F;
    private static final double SEEN_HALF = 0.2;

    /** The thing given in the real hand of the player who gives it, the local one or another one in view; null without one. */
    static VrItem given(FeedGesture gesture, Entity actor, float partialTick) {
        if (gesture.local) {
            return gesture.real ? gesture.item : null;
        }
        return actor instanceof Player player
                ? SeenHands.hand(player, gesture.hand, partialTick).map(VrItem::seen).orElse(null) : null;
    }

    private static VrItem seen(SeenHand hand) {
        Vec3 top = hand.at(0.0F, 1.0F, 0.0F).subtract(hand.position());
        return new VrItem(hand.at(0.0F, SEEN_OVER, SEEN_BEHIND), top, SEEN_HALF, hand.position(),
                new Matrix4f().rotate(hand.rotation()));
    }

    static VrItem of(WorldHand hand, ItemStack stack) {
        Matrix4f held = held(stack);
        Vector3f middle = middle(stack);
        float scale = WorldHands.scale();
        Matrix4f world = new Matrix4f().rotate(new Quaternionf(hand.rotation())).scale(scale).mul(held);
        Vector3f at = world.transformPosition(new Vector3f(middle));
        Matrix4f model = new Matrix4f(world).mul(display(stack));
        Vector3f top = model.transformDirection(new Vector3f(0.0F, 1.0F, 0.0F));
        double half = top.length() * HALF;
        return new VrItem(hand.position().add(at.x, at.y, at.z), new Vec3(top).normalize(), half, hand.position(),
                world.setTranslation(0.0F, 0.0F, 0.0F));
    }

    /** The end of a bottle or a spray, where it lets out what is in it. */
    Vec3 end() {
        return at.add(top.scale(half));
    }

    /** How far the item leans over from upright (degrees). */
    double leans() {
        return Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, top.y))));
    }

    /** In the hand, the pose at the palm; {@code size} 1 as the VR mod draws it, less for a thing bitten off or used up. */
    static void drawInHand(ItemStack stack, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(held(stack));
        Vector3f middle = middle(stack);
        pose.translate(middle.x, middle.y, middle.z);
        draw(stack, size, pose, buffers, light);
        pose.popPose();
    }

    /** In the world, the pose at the item's middle there: turned as it was in the hand. */
    void drawInWorld(ItemStack stack, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        pose.pushPose();
        pose.mulPose(turned);
        draw(stack, size, pose, buffers, light);
        pose.popPose();
    }

    private static void draw(ItemStack stack, float size, PoseStack pose, MultiBufferSource buffers, int light) {
        if (size <= 0.01F) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        Vector3f middle = middle(stack);
        pose.scale(size, size, size);
        pose.translate(-middle.x, -middle.y, -middle.z);
        minecraft.getItemRenderer().renderStatic(minecraft.player, stack, SHOWN, false, pose, buffers, minecraft.level, light,
                OverlayTexture.NO_OVERLAY, 0);
    }

    private static Matrix4f held(ItemStack stack) {
        boolean eaten = stack.getUseAnimation() == UseAnim.EAT || stack.getUseAnimation() == UseAnim.DRINK;
        if (!eaten && stack.getItem() instanceof BlockItem && model(stack).isGui3d()) {
            return new Matrix4f().translate(PLACE_BLOCK).rotate(Axis.XP.rotationDegrees(-20.0F)).scale(SIZE_BLOCK);
        }
        return new Matrix4f().translate(PLACE.x, PLACE.y, eaten ? PLACE_EATEN : PLACE.z).rotate(Axis.ZP.rotationDegrees(180.0F))
                .rotate(Axis.XP.rotationDegrees(-135.0F)).scale(SIZE);
    }

    /** The model's middle in the space {@link #held} leads to. */
    private static Vector3f middle(ItemStack stack) {
        return display(stack).getTranslation(new Vector3f());
    }

    private static Matrix4f display(ItemStack stack) {
        PoseStack pose = new PoseStack();
        model(stack).getTransforms().getTransform(SHOWN).apply(false, pose);
        return new Matrix4f(pose.last().pose());
    }

    private static BakedModel model(ItemStack stack) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.getItemRenderer().getModel(stack, minecraft.level, minecraft.player, 0);
    }
}
