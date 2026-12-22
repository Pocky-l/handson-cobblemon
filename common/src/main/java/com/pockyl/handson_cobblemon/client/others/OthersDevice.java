package com.pockyl.handson_cobblemon.client.others;

import com.cobblemon.mod.common.item.PokedexItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.client.vr.SeenHands;
import com.pockyl.handson_cobblemon.client.vr.VrGrip;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * The Pokedex another player holds up, drawn between their hands instead of the item the game draws in the hand. It is
 * Cobblemon's own model of the device in the hand, the one the game shows for that player and that Pokedex, split at the
 * hinge and opened the rest of the way; its screens glow in the model's own blue. Nobody sees another player's screen.
 * At the start of the way up it lies exactly where the game draws the item, so the game's drawing hands over without a
 * jump, and the same at the end of the way down. The other hand's item is tucked away as that hand comes to the device.
 */
public final class OthersDevice {
    /** How far each half of Cobblemon's model in the hand is turned up from flat (degrees). */
    private static final float MODEL_HALF_OPEN = 22.5F;
    /** Cobblemon has a few colours of the Pokedex; more split models than this kept means old ones from a reload. */
    private static final int MODELS_KEPT = 32;

    /** Half the thickness of the player model's arm (model blocks). */
    private static final float HALF_ARM = 2.0F / 16.0F;

    private static final Map<BakedModel, Halves> HALVES = new IdentityHashMap<>();

    private OthersDevice() {
    }

    /** One half of the model, its screens apart from its body: they are lit. */
    private record Half(List<BakedQuad> body, List<BakedQuad> screens) {
    }

    private record Halves(Half left, Half right) {
    }

    /**
     * Draws the device up when the game is about to draw the Pokedex in the hand it is held up from; true when it did, and
     * the game's item is then left out.
     */
    public static boolean render(EntityModel<?> parent, LivingEntity entity, ItemStack stack, HumanoidArm arm, PoseStack poseStack,
                                 MultiBufferSource buffer, int packedLight) {
        if (!(entity instanceof AbstractClientPlayer player) || !(parent instanceof PlayerModel<?> model)
                || !(stack.getItem() instanceof PokedexItem)) {
            return false;
        }
        OthersPokedex.Seen seen = OthersPokedex.of(player);
        if (seen == null || player.getItemInHand(seen.hand()) != stack) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        // Which arm has the main hand's things is the VR mod's to say (its left-handed setting): the one asked for here.
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        Quaternionf tracked = SeenHands.againstHead(player, seen.hand(), partialTick).orElse(null);
        if (tracked == null && (!seen.posed || seen.side != arm)) {
            return false;
        }
        BakedModel baked = minecraft.getItemRenderer().getModel(stack, player.level(), player, player.getId());
        if (HALVES.size() > MODELS_KEPT) {
            // The models are baked anew on a resource reload; the old ones go.
            HALVES.clear();
        }
        Halves halves = HALVES.computeIfAbsent(baked, OthersDevice::split);
        if (halves.left().body().isEmpty() || halves.right().body().isEmpty()) {
            return false;
        }
        Matrix4f frame;
        float openAngle;
        float open;
        if (tracked != null) {
            float phase = seen.phase(Util.getMillis());
            open = OthersPokedex.part(phase, 0.0F, 1.0F);
            openAngle = VrGrip.BEND;
            frame = atTrackedHand(model, inHand(model, baked, arm), tracked, arm, open);
        } else {
            open = seen.open;
            openAngle = OthersPose.OPEN_ANGLE;
            frame = between(inHand(model, baked, arm), seen.device, seen.lift);
        }
        float unfold = (MODEL_HALF_OPEN - openAngle) * open;
        int screenLight = brighter(packedLight, open);

        poseStack.pushPose();
        poseStack.mulPose(frame);
        poseStack.translate(-0.5F, -0.5F, -0.5F);
        VertexConsumer consumer = buffer.getBuffer(Sheets.translucentCullBlockSheet());
        half(poseStack, consumer, halves.left(), unfold, packedLight, screenLight);
        half(poseStack, consumer, halves.right(), -unfold, packedLight, screenLight);
        poseStack.popPose();
        return true;
    }

    /**
     * How big the item in the other hand is still drawn, 1 as the game draws it to 0 gone: it is tucked away as that hand
     * comes to the device, and comes back as the hand leaves it.
     */
    public static float otherItemScale(LivingEntity entity, HumanoidArm arm) {
        if (!(entity instanceof AbstractClientPlayer player)) {
            return 1.0F;
        }
        OthersPokedex.Seen seen = OthersPokedex.of(player);
        if (seen == null || !seen.posed || seen.side == arm) {
            return 1.0F;
        }
        return 1.0F - OthersPokedex.part(seen.otherHand, 0.0F, 0.6F);
    }

    /** Where the game draws the item in that hand: in model blocks, before the model's own shift by half a block. */
    private static Matrix4f inHand(PlayerModel<?> model, BakedModel baked, HumanoidArm arm) {
        boolean left = arm == HumanoidArm.LEFT;
        PoseStack hand = new PoseStack();
        model.translateToHand(arm, hand);
        hand.mulPose(Axis.XP.rotationDegrees(-90.0F));
        hand.mulPose(Axis.YP.rotationDegrees(180.0F));
        hand.translate((left ? -1.0F : 1.0F) / 16.0F, 0.125F, -0.625F);
        baked.getTransforms().getTransform(left ? ItemDisplayContext.THIRD_PERSON_LEFT_HAND : ItemDisplayContext.THIRD_PERSON_RIGHT_HAND)
                .apply(left, hand);
        return new Matrix4f(hand.last().pose());
    }

    /**
     * The device on its way from where the game draws it to how a VR player holds it open: its lower corner on the end of the
     * arm as drawn, turned as the real hand is. The drawn arm points from the shoulder to the hand and does not tell that turn;
     * the drawn head does, being turned as the real one: {@code againstHead} is the hand's turn from there.
     */
    private static Matrix4f atTrackedHand(PlayerModel<?> model, Matrix4f inHand, Quaternionf againstHead, HumanoidArm arm,
                                          float open) {
        boolean right = arm == HumanoidArm.RIGHT;
        PoseStack drawn = new PoseStack();
        model.translateToHand(arm, drawn);
        Vector3f end = drawn.last().pose().transformPosition(new Vector3f((right ? -1.0F : 1.0F) / 16.0F, 0.625F, 0.0F));
        // The model's space is upside down: half a turn about the way ahead.
        Quaternionf turn = new Quaternionf().rotationZYX(model.head.zRot, model.head.yRot, model.head.xRot)
                .rotateZ(Mth.PI).mul(againstHead);
        float bend = Mth.lerp(open, MODEL_HALF_OPEN, VrGrip.BEND);
        Matrix4f held = new Matrix4f().translationRotate(end, turn).mul(VrGrip.open(right, OthersPose.SCALE, bend, HALF_ARM));
        Matrix4f from = new Matrix4f(inHand).translate(-0.5F, -0.5F, -0.5F);
        return VrGrip.between(from, held, open, VrGrip.held(right, bend)).translate(0.5F, 0.5F, 0.5F);
    }

    /** {@code from} turned, moved and sized towards {@code to}, {@code amount} of the way: a turn, never a squash. */
    private static Matrix4f between(Matrix4f from, Matrix4f to, float amount) {
        Vector3f place = from.getTranslation(new Vector3f()).lerp(to.getTranslation(new Vector3f()), amount);
        Quaternionf turn = from.getUnnormalizedRotation(new Quaternionf())
                .slerp(to.getUnnormalizedRotation(new Quaternionf()), amount).normalize();
        Vector3f size = from.getScale(new Vector3f()).lerp(to.getScale(new Vector3f()), amount);
        return new Matrix4f().translationRotateScale(place, turn, size);
    }

    /** The screens light up as the device opens: from the world's light to their full glow. */
    private static int brighter(int packedLight, float amount) {
        int block = LightTexture.block(packedLight) << 4;
        int sky = LightTexture.sky(packedLight) << 4;
        int full = LightTexture.FULL_BRIGHT & 0xFFFF;
        return Mth.lerpInt(amount, block, full) | Mth.lerpInt(amount, sky, full) << 16;
    }

    /** One half, turned further about the hinge (its bottom edge in the middle) by {@code degrees}. */
    private static void half(PoseStack poseStack, VertexConsumer consumer, Half half, float degrees, int bodyLight, int screenLight) {
        poseStack.pushPose();
        poseStack.translate(0.5F, 0.0F, 0.0F);
        poseStack.mulPose(Axis.ZP.rotationDegrees(degrees));
        poseStack.translate(-0.5F, 0.0F, 0.0F);
        PoseStack.Pose pose = poseStack.last();
        for (BakedQuad quad : half.body()) {
            consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, bodyLight, OverlayTexture.NO_OVERLAY);
        }
        for (BakedQuad quad : half.screens()) {
            consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, screenLight, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }

    /** Cobblemon's model split at the hinge (x = 0.5), each half's screens apart. */
    private static Halves split(BakedModel model) {
        List<BakedQuad> all = new ArrayList<>();
        RandomSource random = RandomSource.create(42L);
        all.addAll(model.getQuads(null, null, random));
        for (Direction side : Direction.values()) {
            all.addAll(model.getQuads(null, side, random));
        }
        List<BakedQuad> leftBody = new ArrayList<>();
        List<BakedQuad> leftScreens = new ArrayList<>();
        List<BakedQuad> rightBody = new ArrayList<>();
        List<BakedQuad> rightScreens = new ArrayList<>();
        for (BakedQuad quad : all) {
            boolean screen = quad.getSprite().contents().name().getPath().contains("screen");
            if (centreX(quad) < 0.5F) {
                (screen ? leftScreens : leftBody).add(quad);
            } else {
                (screen ? rightScreens : rightBody).add(quad);
            }
        }
        return new Halves(new Half(List.copyOf(leftBody), List.copyOf(leftScreens)),
                new Half(List.copyOf(rightBody), List.copyOf(rightScreens)));
    }

    private static float centreX(BakedQuad quad) {
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        float sum = 0.0F;
        for (int vertex = 0; vertex < 4; vertex++) {
            sum += Float.intBitsToFloat(data[vertex * stride]);
        }
        return sum / 4.0F;
    }
}
