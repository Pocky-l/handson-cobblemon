package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.mixin.held.FeedGameRendererAccessor;

/**
 * The feeding hand in first person. It comes out from where the game holds the item: the item, exactly as the game drew
 * it, settles onto the open palm while the hand rises under it, and the hand carries it to the Pokemon's mouth at its true
 * distance, palm up. The arm fades out from the wrist, as the petting arm does, so it hides little of the view. From too
 * far the hand holds the treat low before the eyes and lobs it. A stone or TM is held up in the fist, its face to the
 * eyes, and pressed to the Pokemon; it shrinks into the glow as it is taken in. Going back, the next item of the stack
 * rises into the hand as the game raises a new item.
 */
public final class FeedHand {
    /** The way the arm runs back from the palm at the mouth, in the view (right, up, towards the eyes). */
    private static final Vector3f BACK = new Vector3f(0.5F, -0.42F, 0.76F).normalize();
    /** The same under the item where the game holds it: the forearm rises from below the view. */
    private static final Vector3f BACK_AT_REST = new Vector3f(0.35F, -0.8F, 0.5F).normalize();
    /** The palm on the arm model: the inner face, at the fingers' root (blocks). */
    private static final Vector3f PALM_ON_ARM = new Vector3f(1.0F / 16.0F, 8.0F / 16.0F, 0.0F);
    /** The hand at the mouth is drawn smaller about the palm: a Minecraft hand is as wide as a small Pokemon's head. */
    private static final float TOUCH_SIZE = 0.65F;
    /** The item on the palm, of a block-sized item model, before the hand's own size. */
    private static final float ITEM_SIZE = 0.5F;
    /** The reach arcs up a little on its way. */
    private static final float ARC = 0.05F;
    /**
     * The arm fades in over this much of the reach, from a little way out: near the game's hold, where the game draws no
     * arm under an item, none is seen.
     */
    private static final float APPEAR_FROM = 0.12F;
    private static final float APPEAR = 0.3F;
    /** The item settles from the game's hold onto the palm over this much of the reach. */
    private static final float SETTLE = 0.45F;
    /** A bottle or packet in the fist, of the size the game gives an item held in third person. */
    private static final float GRIP_ITEM = 0.8F;
    /** A puff of the spray presses the bottle this far towards the Pokemon (blocks). */
    private static final float PRESS = 0.025F;
    /** A stone and a TM held up in the fist, of a block-sized item model, before the hand's own size. */
    private static final float HELD_UP_SIZE = 0.5F;
    private static final float TEACH_SIZE = 0.42F;
    /** The throwing pose, in the view: low and to the side, before the eyes. */
    private static final Vector3f TOSS_PALM = new Vector3f(0.26F, -0.3F, -0.62F);

    private FeedHand() {
    }

    /** The player's own {@code hand} holds a treat out, or is on its way there or back, whoever draws it. */
    public static boolean reaches(InteractionHand hand) {
        Minecraft minecraft = Minecraft.getInstance();
        FeedGesture gesture = minecraft.player == null ? null : Feeding.of(minecraft.player);
        return gesture != null && gesture.local && gesture.hand == hand && !WorldHands.isVr();
    }

    /** Draws the hand that feeds in place of the game's, false when there is nothing of ours to draw. */
    public static boolean render(AbstractClientPlayer player, InteractionHand hand, float partialTick, float equippedProgress,
                                 PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        Minecraft minecraft = Minecraft.getInstance();
        FeedGesture gesture = Feeding.of(player);
        if (gesture == null || !gesture.local || gesture.hand != hand || minecraft.level == null || player.isInvisible()
                || !OtherHands.mayDraw(hand)
                || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)) {
            return false;
        }
        float now = gesture.time(Feeding.now(partialTick));
        float e = gesture.contact(now);
        if (e <= 0.0F) {
            return false;
        }
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        boolean right = arm == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;

        Camera camera = minecraft.gameRenderer.getMainCamera();
        View view = View.of(minecraft, camera, partialTick);
        Matrix4f lag = lag(player, partialTick);
        Matrix4f unlag = lag.invert(new Matrix4f());

        // Where the game holds the item, in the hand's space (the game draws it after the lag).
        Vector3f held = lag.transformPosition(new Vector3f(side * 0.56F, -0.52F - 0.6F * equippedProgress, -0.72F));
        boolean grip = !gesture.kind.onPalm();
        Frame rest = grip
                ? Frame.grip(held.add(0.0F, -0.1F, 0.0F, new Vector3f()), BACK_AT_REST, new Vector3f(0.0F, 1.0F, 0.0F), side, 1.0F)
                : Frame.of(held.add(0.0F, -0.07F, 0.0F, new Vector3f()), BACK_AT_REST, side, 1.0F);
        Frame out;
        if (gesture.toss) {
            out = Frame.of(new Vector3f(side * TOSS_PALM.x, TOSS_PALM.y, TOSS_PALM.z), BACK, side, 1.0F);
            out = flick(gesture, out, now);
        } else if (grip) {
            FeedSpot.Spot spot = FeedSpot.of(pokemon, player, partialTick);
            double depth = gesture.kind.pressed() ? FeedSpot.HOVER : PRESS;
            Vec3 at = spot.hold(gesture.kind, side).add(spot.toward().scale(-depth * gesture.press(now)));
            Vec3 top = FeedSpot.top(gesture.kind, spot, side, gesture.pour(now), now);
            Vector3f fist = view.hand(at);
            Vector3f up = view.hand(at.add(top.scale(0.05))).sub(fist).normalize();
            out = Frame.grip(fist, BACK, up, side, TOUCH_SIZE);
        } else {
            FeedSpot.Spot spot = FeedSpot.of(pokemon, player, partialTick);
            out = Frame.of(view.hand(spot.hold(gesture.kind, side)), BACK, side, TOUCH_SIZE);
        }
        Frame palm = rest.towards(out, e);

        drawArm(minecraft, player, right, FeedGesture.ease(Mth.clamp((e - APPEAR_FROM) / APPEAR, 0.0F, 1.0F)), palm.arm(), unlag,
                poseStack, buffer, packedLight);

        ItemInHandRenderer items = minecraft.getEntityRenderDispatcher().getItemInHandRenderer();
        ItemDisplayContext context = right ? ItemDisplayContext.FIRST_PERSON_RIGHT_HAND : ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        FeedGesture.Serving serving = gesture.inHand(now);
        ItemStack drawn = gesture.stack;
        if (gesture.glide(now) >= 0.0F) {
            // Given to hold: the items fly between the palm and the Pokemon (drawn with it), then what it held lies on the
            // palm and goes back with it.
            serving = gesture.handedOver(now) && !gesture.returned.isEmpty() ? gesture.servings.get(0) : null;
            drawn = gesture.returned;
        }
        if (serving != null && !drawn.isEmpty()) {
            float size = gesture.handedOver(now) ? 1.0F : gesture.itemScale(serving, now);
            if (size > 0.0F) {
                float heldUp = gesture.kind == FeedItems.Gesture.TEACH ? TEACH_SIZE : HELD_UP_SIZE;
                Matrix4f onPalm = gesture.kind.pressed()
                        ? itemHeldUp(minecraft, player, drawn, palm, size * heldUp, context, !right)
                        : grip ? itemInFist(minecraft, player, drawn, palm, size, context, right)
                        : itemOnPalm(minecraft, player, drawn, palm, size, context, !right);
                Matrix4f asHeld = new Matrix4f(lag).translate(side * 0.56F, -0.52F - 0.6F * equippedProgress, -0.72F);
                Matrix4f item = serving == gesture.servings.get(0) || gesture.isWithdrawing()
                        ? blend(asHeld, onPalm, FeedGesture.ease(Mth.clamp(e / SETTLE, 0.0F, 1.0F))) : onPalm;
                poseStack.pushPose();
                poseStack.mulPose(unlag.mul(item, new Matrix4f()));
                items.renderItem(player, drawn, context, !right, poseStack, buffer, packedLight);
                poseStack.popPose();
            }
        } else if (serving == null && gesture.isWithdrawing()) {
            // The next item of the stack rises into the hand as the game raises a new one.
            ItemStack next = player.getItemInHand(hand);
            if (!next.isEmpty()) {
                poseStack.pushPose();
                poseStack.translate(side * 0.56F, -0.52F - 0.6F * Math.max(equippedProgress, e), -0.72F);
                items.renderItem(player, next, context, !right, poseStack, buffer, packedLight);
                poseStack.popPose();
            }
        }
        return true;
    }

    /** Where a toss leaves from, in the world: the palm's place in the throwing pose. */
    static Vec3 tossFrom(Minecraft minecraft, AbstractClientPlayer player, InteractionHand hand, float partialTick) {
        HumanoidArm arm = hand == InteractionHand.MAIN_HAND ? player.getMainArm() : player.getMainArm().getOpposite();
        float side = arm == HumanoidArm.RIGHT ? 1.0F : -1.0F;
        View view = View.of(minecraft, minecraft.gameRenderer.getMainCamera(), partialTick);
        return view.world(new Vector3f(side * TOSS_PALM.x, TOSS_PALM.y + 0.06F, TOSS_PALM.z));
    }

    /** After a release the hand follows through: forward and up, the fingers turning up. */
    private static Frame flick(FeedGesture gesture, Frame out, float now) {
        float flick = 0.0F;
        for (FeedGesture.Serving serving : gesture.servings) {
            if (serving.isScheduled()) {
                float t = (now - serving.firstBite) / (FeedGesture.FOLLOW_TICKS + 2.0F);
                if (t > 0.0F && t < 1.0F) {
                    flick = Math.max(flick, Mth.sin(t * Mth.PI));
                }
            }
        }
        if (flick <= 0.0F) {
            return out;
        }
        Vector3f at = out.palm.add(0.0F, 0.07F * flick, -0.12F * flick, new Vector3f());
        Quaternionf turn = new Quaternionf().rotationX(-0.6F * flick).mul(out.turn);
        return new Frame(at, turn, out.size);
    }

    /**
     * The item lying on the palm, facing the eyes: the matrix to hand to the game's first-person item drawing, which then
     * draws it as an item lying on the ground is drawn (its own display transform for the hand undone).
     */
    private static Matrix4f itemOnPalm(Minecraft minecraft, AbstractClientPlayer player, ItemStack stack, Frame palm, float size,
                                       ItemDisplayContext context, boolean leftHand) {
        Vector3f up = palm.turn.transform(new Vector3f(1.0F, 0.0F, 0.0F)).normalize();
        if (up.y < 0.0F) {
            up.negate();
        }
        Vector3f facing = palm.palm.negate(new Vector3f());
        facing.fma(-facing.dot(up), up);
        if (facing.lengthSquared() < 1.0E-6F) {
            facing.set(0.0F, 0.0F, 1.0F);
        }
        facing.normalize();
        Vector3f across = up.cross(facing, new Vector3f()).normalize();
        float scale = ITEM_SIZE * palm.size * size;
        BakedModel model = minecraft.getItemRenderer().getModel(stack, player.level(), player, 0);
        // A ground item sits 2 px above its origin at half size: lifted so its bottom rests on the palm.
        Vector3f on = palm.palm.fma(0.02F + 0.125F * scale, up, new Vector3f());
        Matrix4f matrix = new Matrix4f().translation(on).mul(new Matrix4f().set(new Matrix3f(across, up, facing))).scale(scale);
        matrix.mul(display(model, ItemDisplayContext.GROUND, leftHand));
        matrix.mul(display(model, context, leftHand).invert());
        return matrix;
    }

    /**
     * A stone or TM held up out of the fist along the frame's -z, its face to the eyes as a card held up to be seen (so a
     * flat item never shows its edge): the matrix to hand to the game's first-person item drawing.
     */
    private static Matrix4f itemHeldUp(Minecraft minecraft, AbstractClientPlayer player, ItemStack stack, Frame fist, float size,
                                       ItemDisplayContext context, boolean leftHand) {
        Vector3f top = fist.turn.transform(new Vector3f(0.0F, 0.0F, -1.0F)).normalize();
        Vector3f middle = fist.palm.fma((float) FeedSpot.ITEM_OUT * fist.size / TOUCH_SIZE, top, new Vector3f());
        Vector3f facing = middle.negate(new Vector3f()).normalize();
        Vector3f up = top.fma(-top.dot(facing), facing, new Vector3f());
        if (up.lengthSquared() < 1.0E-6F) {
            up.set(0.0F, 1.0F, 0.0F);
        }
        up.normalize();
        Vector3f across = up.cross(facing, new Vector3f()).normalize();
        float scale = fist.size * size;
        BakedModel model = minecraft.getItemRenderer().getModel(stack, player.level(), player, 0);
        // A ground item's middle sits 2 px above its origin at half size: lowered so its middle is on the point.
        Vector3f at = middle.fma(-0.125F * scale, up, new Vector3f());
        Matrix4f matrix = new Matrix4f().translation(at).mul(new Matrix4f().set(new Matrix3f(across, up, facing))).scale(scale);
        matrix.mul(display(model, ItemDisplayContext.GROUND, leftHand));
        matrix.mul(display(model, context, leftHand).invert());
        return matrix;
    }

    /**
     * A bottle or packet held in the fist as the game draws an item held in third person, its top along the frame's -z:
     * the matrix to hand to the game's first-person item drawing (its own display transform undone).
     */
    private static Matrix4f itemInFist(Minecraft minecraft, AbstractClientPlayer player, ItemStack stack, Frame fist, float size,
                                       ItemDisplayContext firstPerson, boolean right) {
        float side = right ? 1.0F : -1.0F;
        BakedModel model = minecraft.getItemRenderer().getModel(stack, player.level(), player, 0);
        ItemDisplayContext held = right ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
        Matrix4f matrix = fist.arm()
                .rotate(Axis.XP.rotationDegrees(-90.0F))
                .rotate(Axis.YP.rotationDegrees(180.0F))
                .translate(side / 16.0F, 0.125F, -0.625F)
                .scale(GRIP_ITEM * size);
        matrix.mul(display(model, held, !right));
        matrix.mul(display(model, firstPerson, !right).invert());
        return matrix;
    }

    private static Matrix4f display(BakedModel model, ItemDisplayContext context, boolean leftHand) {
        PoseStack pose = new PoseStack();
        model.getTransforms().getTransform(context).apply(leftHand, pose);
        return new Matrix4f(pose.last().pose());
    }

    /** Between two placements: moved, turned and scaled on the way. */
    private static Matrix4f blend(Matrix4f from, Matrix4f to, float t) {
        if (t <= 0.0F) {
            return new Matrix4f(from);
        }
        if (t >= 1.0F) {
            return new Matrix4f(to);
        }
        Vector3f at = from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()), t);
        Quaternionf turn = from.getNormalizedRotation(new Quaternionf()).slerp(to.getNormalizedRotation(new Quaternionf()), t);
        Vector3f scale = from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()), t);
        return new Matrix4f().translationRotateScale(at, turn, scale);
    }

    /** The palm's place, the hand's turn and its size, in the hand's space. */
    private record Frame(Vector3f palm, Quaternionf turn, float size) {
        /** A palm turned up at {@code palm}, the arm running back along {@code back} (mirrored for the left arm). */
        static Frame of(Vector3f palm, Vector3f back, float side, float size) {
            Vector3f along = new Vector3f(-back.x * side, -back.y, -back.z);
            Vector3f facing = new Vector3f(0.0F, 1.0F, 0.0F).fma(-along.y, along).normalize();
            // The arm model's inner face is +x on the right arm and -x on the left one: that face turns up.
            Vector3f x = facing.mul(side, new Vector3f());
            Vector3f z = x.cross(along, new Vector3f());
            Quaternionf turn = new Quaternionf().setFromNormalized(new Matrix3f(x, along, z));
            return new Frame(palm, turn, size);
        }

        /**
         * A fist round a bottle or packet at {@code palm}, the arm running back along {@code back} (mirrored for the left
         * arm), the item's top along {@code top}: the game holds an item with its top along the arm model's -z.
         */
        static Frame grip(Vector3f palm, Vector3f back, Vector3f top, float side, float size) {
            Vector3f along = new Vector3f(-back.x * side, -back.y, -back.z);
            along.fma(-along.dot(top), top);
            if (along.lengthSquared() < 1.0E-6F) {
                along.set(0.0F, 0.0F, -1.0F).fma(top.z, top);
            }
            along.normalize();
            Vector3f z = top.negate(new Vector3f());
            Vector3f x = along.cross(z, new Vector3f());
            Quaternionf turn = new Quaternionf().setFromNormalized(new Matrix3f(x, along, z));
            return new Frame(palm, turn, size);
        }

        Frame towards(Frame other, float t) {
            Vector3f at = palm.lerp(other.palm, t, new Vector3f()).add(0.0F, ARC * Mth.sin(t * Mth.PI), 0.0F);
            return new Frame(at, turn.slerp(other.turn, t, new Quaternionf()), Mth.lerp(t, size, other.size));
        }

        /** The arm model's matrix: the palm point of the model on the palm. */
        Matrix4f arm() {
            return new Matrix4f().translation(palm).rotate(turn).scale(size).translate(PALM_ON_ARM.negate(new Vector3f()));
        }
    }

    /** From the world to the hand's space and back: the eyes, their turn, and how much wider the hand's field of view is. */
    private record View(Vec3 eye, Quaternionf toView, Quaternionf toWorld, float widen) {
        static View of(Minecraft minecraft, Camera camera, float partialTick) {
            FeedGameRendererAccessor renderer = (FeedGameRendererAccessor) minecraft.gameRenderer;
            float handFov = (float) renderer.handson_cobblemon$feedFov(camera, partialTick, false);
            float worldFov = (float) renderer.handson_cobblemon$feedFov(camera, partialTick, true);
            float widen = (float) (Math.tan(handFov * Mth.DEG_TO_RAD / 2.0) / Math.tan(worldFov * Mth.DEG_TO_RAD / 2.0));
            Quaternionf rotation = camera.rotation();
            return new View(camera.getPosition(), rotation.conjugate(new Quaternionf()), new Quaternionf(rotation), widen);
        }

        /** A point of the world in the hand's space: the same pixel on screen, at the same depth. */
        Vector3f hand(Vec3 world) {
            Vector3f view = toView.transform(new Vector3f((float) (world.x - eye.x), (float) (world.y - eye.y),
                    (float) (world.z - eye.z)));
            return new Vector3f(view.x * widen, view.y * widen, view.z);
        }

        /** A point of the hand's space in the world. */
        Vec3 world(Vector3f hand) {
            Vector3f view = toWorld.transform(new Vector3f(hand.x / widen, hand.y / widen, hand.z));
            return eye.add(view.x, view.y, view.z);
        }
    }

    /** The slight lag of the game's hands behind the turning view, as {@code renderHandsWithItems} applies it. */
    private static Matrix4f lag(AbstractClientPlayer clientPlayer, float partialTick) {
        if (!(clientPlayer instanceof LocalPlayer player)) {
            return new Matrix4f();
        }
        float bobX = Mth.lerp(partialTick, player.xBobO, player.xBob);
        float bobY = Mth.lerp(partialTick, player.yBobO, player.yBob);
        return new Matrix4f()
                .rotate(Axis.XP.rotationDegrees((player.getViewXRot(partialTick) - bobX) * 0.1F))
                .rotate(Axis.YP.rotationDegrees((player.getViewYRot(partialTick) - bobY) * 0.1F));
    }

    /**
     * The arm and its sleeve posed by {@code arm} in the hand's space: the hand solid, the arm fading out from the wrist,
     * all of it as clear as {@code shown} while it comes out from under the item.
     */
    private static void drawArm(Minecraft minecraft, AbstractClientPlayer player, boolean right, float shown, Matrix4f arm,
                                Matrix4f unlag, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        EntityRenderer<? super AbstractClientPlayer> entityRenderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
        if (!(entityRenderer instanceof PlayerRenderer playerRenderer)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();
        ModelPart part = right ? model.rightArm : model.leftArm;
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;
        PartPose partPose = part.storePose();
        PartPose sleevePose = sleeve.storePose();
        part.loadPose(PartPose.ZERO);
        sleeve.loadPose(PartPose.ZERO);
        boolean sleeveShown = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        ResourceLocation skin = player.getSkin().texture();
        poseStack.pushPose();
        poseStack.mulPose(new Matrix4f(unlag).mul(arm));
        PoseStack.Pose pose = poseStack.last();
        float all = Float.POSITIVE_INFINITY;
        if (sleeveShown) {
            VertexConsumer sleeveBuffer = buffer.getBuffer(FeedArmRenderTypes.sleeve(skin));
            FeedArmFade.draw(sleeve, pose, sleeveBuffer, packedLight, -all, all, 1.0F, shown);
        }
        FeedArmFade.draw(part, pose, buffer.getBuffer(FeedArmRenderTypes.arm(skin)), packedLight, -all, all, 1.0F, shown);
        poseStack.popPose();
        part.loadPose(partPose);
        sleeve.loadPose(sleevePose);
    }
}
