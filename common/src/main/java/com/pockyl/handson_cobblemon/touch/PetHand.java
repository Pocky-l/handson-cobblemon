package com.pockyl.handson_cobblemon.touch;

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
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.player.PlayerRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.client.motion.FirstPersonHands;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.mixin.touch.GameRendererAccessor;

/**
 * The petting hand in first person. It starts exactly where the game draws the empty hand and goes out to the Pokemon:
 * the palm comes down on the touched spot and strokes with it. The arm keeps its real length and size: it comes in from
 * the side of the view, so the face it is stroking stays free, and it fades out from the wrist towards the shoulder, so
 * it hides little of the view. The view never moves for it: the palm sits on the spot at its true distance, the hand
 * drawn a little smaller there; the fade ends before the edge of the view, smoothly, so no end of the arm shows.
 */
public final class PetHand {
    /**
     * The way the arm runs back from a palm on a crown, in the view (right, up, towards the eyes): from the side and back
     * towards the shoulder, so it lies over the Pokemon's crown and leaves the view at its upper right, never across the
     * face below the hand. Looking down at a small Pokemon this is the line from a kneeling player's shoulder.
     */
    private static final Vector3f OVER = new Vector3f(0.64F, -0.06F, 0.77F).normalize();
    /**
     * The same for a palm on a flank in front of the eyes: the arm rises from the lower right, where the game's own hand
     * is, so a big Pokemon's side can be stroked at arm's length.
     */
    private static final Vector3f FROM_BELOW = new Vector3f(0.5F, -0.55F, 0.67F).normalize();
    /** A spot looked down at by this much (sine of the angle below the eyes) starts the arm over it, this much more fully. */
    private static final double OVER_FROM = 0.15;
    private static final double OVER_SPAN = 0.3;
    /** The arm leaves the surface at least this steeply, so it never dips into the Pokemon (sine of the angle). */
    private static final float CLEAR = 0.12F;
    /** The reach arcs out of the surface rather than sliding along it. */
    private static final float ARC = 0.06F;
    /**
     * The size of the hand on the Pokemon, of its own: a Minecraft hand is as wide as a small Pokemon's head, so it is
     * drawn smaller about the palm, all of it alike. Reached as the hand arrives.
     */
    private static final float TOUCH_SIZE = 0.7F;

    private PetHand() {
    }

    /**
     * The player's own hand is on its way to a Pokemon, on it or coming back, and it is ours to draw. Never in VR: no arm of ours
     * is drawn there, and the game's pass for the hands is left as it is; so it is while another mod keeps the hand.
     */
    public static boolean isPetting() {
        return reaches() && OtherHands.mayDraw(InteractionHand.MAIN_HAND);
    }

    /** The same, whoever draws the hand. */
    public static boolean reaches() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.player.getMainHandItem().isEmpty()) {
            return false;
        }
        PetGesture gesture = Petting.of(minecraft.player);
        return gesture != null && gesture.local && !WorldHands.isVr();
    }

    /**
     * The interface is hidden (F1) and the player pets: the petting hand is the only one drawn, for screenshots and
     * recordings.
     */
    public static boolean isAlone() {
        return Minecraft.getInstance().options.hideGui && isPetting();
    }

    /**
     * Whether the hands are drawn into the world's own depth: only while the game really draws the petting hand, or another mod's
     * hands would lose their place before the world. With the interface hidden the game draws it because of {@link #isAlone}.
     */
    public static boolean isAmongTheWorld() {
        return isPetting() && (isAlone() || FirstPersonHands.isDrawn(InteractionHand.MAIN_HAND));
    }

    /** Draws the main hand petting, in place of the game's empty hand; false when there is nothing to draw. */
    public static boolean render(AbstractClientPlayer player, float partialTick, float swingProgress, float equippedProgress,
                                 PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        Minecraft minecraft = Minecraft.getInstance();
        PetGesture gesture = Petting.of(player);
        if (gesture == null || !gesture.local || minecraft.level == null || player.isInvisible()
                || !OtherHands.mayDraw(InteractionHand.MAIN_HAND)
                || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)) {
            return false;
        }
        PetFrame frame = PetFrame.of(gesture, pokemon, player, Petting.now(partialTick), partialTick);
        if (frame.contact <= 0.0F) {
            return false;
        }
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        float side = right ? 1.0F : -1.0F;
        Vector3f palmOnArm = new Vector3f(side * PetBody.PALM_SIDE, PetBody.PALM_DOWN, 0.0F);

        Camera camera = minecraft.gameRenderer.getMainCamera();
        View view = View.of(minecraft, camera.getPosition(), camera.rotation(), partialTick);
        Matrix4f out = reach(view, frame.palm, frame.normal, side);

        Matrix4f lag = lag(player, partialTick);
        // Alone in the view there is no resting hand to start from: it comes in from below the view and goes back there.
        Matrix4f rest = new Matrix4f(lag).mul(restingArm(side, swingProgress, isAlone() ? 1.0F : equippedProgress));

        float e = frame.contact;
        Vector3f fromPalm = rest.transformPosition(new Vector3f(palmOnArm));
        Vector3f toPalm = out.transformPosition(new Vector3f(palmOnArm));
        Vector3f into = out.transformDirection(new Vector3f(side, 0.0F, 0.0F)).normalize();
        Vector3f palm = fromPalm.lerp(toPalm, e, new Vector3f()).fma(-ARC * Mth.sin(e * Mth.PI), into);
        Quaternionf turn = rest.getNormalizedRotation(new Quaternionf()).slerp(out.getNormalizedRotation(new Quaternionf()), e);
        Matrix4f arm = new Matrix4f().translation(palm).rotate(turn).scale(Mth.lerp(e, 1.0F, TOUCH_SIZE))
                .translate(palmOnArm.negate(new Vector3f()));

        poseStack.pushPose();
        poseStack.mulPose(lag.invert(new Matrix4f()).mul(arm));
        drawArm(minecraft, player, right, e, poseStack, buffer, packedLight);
        poseStack.popPose();
        return true;
    }

    /** From the world to the hand's space: the eyes, their turn, and how much wider the hand's field of view is. */
    public record View(Vec3 eye, Quaternionf toView, float widen) {
        public static View of(Minecraft minecraft, Vec3 eye, Quaternionf rotation, float partialTick) {
            Camera camera = minecraft.gameRenderer.getMainCamera();
            GameRendererAccessor renderer = (GameRendererAccessor) minecraft.gameRenderer;
            float handFov = (float) renderer.handson_cobblemon$getFov(camera, partialTick, false);
            float worldFov = (float) renderer.handson_cobblemon$getFov(camera, partialTick, true);
            float widen = (float) (Math.tan(handFov * Mth.DEG_TO_RAD / 2.0) / Math.tan(worldFov * Mth.DEG_TO_RAD / 2.0));
            return new View(eye, rotation.conjugate(new Quaternionf()), widen);
        }

        /** A point of the world in the hand's space: the same pixel on screen, at the same depth. */
        public Vector3f hand(Vec3 world) {
            Vector3f view = toView.transform(new Vector3f((float) (world.x - eye.x), (float) (world.y - eye.y),
                    (float) (world.z - eye.z)));
            return new Vector3f(view.x * widen, view.y * widen, view.z);
        }
    }

    /** The arm on the spot in the hand's space, at its own size (the hand's size is set about the palm after). */
    private static Matrix4f reach(View view, Vec3 palmWorld, Vec3 normalWorld, float side) {
        Vector3f palm = view.hand(palmWorld);
        Vector3f normal = view.hand(palmWorld.add(normalWorld.scale(0.05))).sub(palm).normalize();

        // A spot facing up (a crown, a broad back) takes the arm over it, one facing the player takes it from below. A
        // crown seen across rather than from above (a Pokemon up on a block at eye height) takes it from below too: over
        // it, the arm would run straight back at the eyes.
        double down = (view.eye().y - palmWorld.y) / Math.max(view.eye().distanceTo(palmWorld), 1.0E-3);
        float over = (float) (Mth.clamp(normalWorld.y, 0.0, 1.0) * Mth.clamp((down - OVER_FROM) / OVER_SPAN, 0.0, 1.0));
        Vector3f back = FROM_BELOW.lerp(OVER, over, new Vector3f()).normalize();
        back.x *= side;
        float clear = back.dot(normal);
        if (clear < CLEAR) {
            back.fma(CLEAR - clear, normal).normalize();
        }
        Vector3f along = back.negate(new Vector3f());
        Vector3f palmFacing = normal.negate(new Vector3f()).fma(normal.dot(along), along);
        if (palmFacing.lengthSquared() < 1.0E-4F) {
            palmFacing.set(0.0F, -1.0F, 0.0F).fma(along.y, along);
        }
        palmFacing.normalize();
        // The arm model's inner face is +x on the right arm and -x on the left one: that face goes onto the Pokemon.
        Vector3f x = palmFacing.mul(side, new Vector3f());
        Vector3f z = x.cross(along, new Vector3f());
        Matrix3f turn = new Matrix3f(x, along, z);

        Vector3f palmOnArm = new Vector3f(side * PetBody.PALM_SIDE, PetBody.PALM_DOWN, 0.0F);
        return new Matrix4f().translation(palm).mul(new Matrix4f().set(turn)).translate(palmOnArm.negate());
    }

    /** The slight lag of the game's hands behind the turning view, as {@code renderHandsWithItems} applies it. */
    public static Matrix4f lag(AbstractClientPlayer clientPlayer, float partialTick) {
        if (!(clientPlayer instanceof LocalPlayer player)) {
            return new Matrix4f();
        }
        float bobX = Mth.lerp(partialTick, player.xBobO, player.xBob);
        float bobY = Mth.lerp(partialTick, player.yBobO, player.yBob);
        return new Matrix4f()
                .rotate(Axis.XP.rotationDegrees((player.getViewXRot(partialTick) - bobX) * 0.1F))
                .rotate(Axis.YP.rotationDegrees((player.getViewYRot(partialTick) - bobY) * 0.1F));
    }

    /** The game's own empty hand: the place {@code renderPlayerArm} puts it, then the arm part's own pose. */
    public static Matrix4f restingArm(float side, float swingProgress, float equippedProgress) {
        float swingRoot = Mth.sqrt(swingProgress);
        PoseStack pose = new PoseStack();
        pose.translate(side * (-0.3F * Mth.sin(swingRoot * Mth.PI) + 0.64000005F),
                0.4F * Mth.sin(swingRoot * Mth.TWO_PI) - 0.6F - equippedProgress * 0.6F,
                -0.4F * Mth.sin(swingProgress * Mth.PI) - 0.71999997F);
        pose.mulPose(Axis.YP.rotationDegrees(side * 45.0F));
        pose.mulPose(Axis.YP.rotationDegrees(side * Mth.sin(swingRoot * Mth.PI) * 70.0F));
        pose.mulPose(Axis.ZP.rotationDegrees(side * Mth.sin(swingProgress * swingProgress * Mth.PI) * -20.0F));
        pose.translate(side * -1.0F, 3.6F, 3.5F);
        pose.mulPose(Axis.ZP.rotationDegrees(side * 120.0F));
        pose.mulPose(Axis.XP.rotationDegrees(200.0F));
        pose.mulPose(Axis.YP.rotationDegrees(side * -135.0F));
        pose.translate(side * 5.6F, 0.0F, 0.0F);
        // The arm part as the player model poses it for a hand in first person: at the shoulder, tilted by its idle sway.
        pose.translate(side * -5.0F / 16.0F, 2.0F / 16.0F, 0.0F);
        pose.mulPose(Axis.ZP.rotation(side * 0.1F));
        return new Matrix4f(pose.last().pose());
    }

    /**
     * The arm and its sleeve, posed entirely by the pose stack. The hand is drawn as the game draws a hand in first person;
     * from the wrist the arm fades out towards the shoulder ({@link PetArmFade}), so the arm reaching over the Pokemon
     * hides little of the view.
     */
    public static void drawArm(Minecraft minecraft, AbstractClientPlayer player, boolean right, float fade, PoseStack poseStack,
                                MultiBufferSource buffer, int packedLight) {
        EntityRenderer<? super AbstractClientPlayer> entityRenderer = minecraft.getEntityRenderDispatcher().getRenderer(player);
        if (!(entityRenderer instanceof PlayerRenderer playerRenderer)) {
            return;
        }
        PlayerModel<AbstractClientPlayer> model = playerRenderer.getModel();
        ModelPart arm = right ? model.rightArm : model.leftArm;
        ModelPart sleeve = right ? model.rightSleeve : model.leftSleeve;
        PartPose armPose = arm.storePose();
        PartPose sleevePose = sleeve.storePose();
        arm.loadPose(PartPose.ZERO);
        sleeve.loadPose(PartPose.ZERO);
        boolean sleeveShown = player.isModelPartShown(right ? PlayerModelPart.RIGHT_SLEEVE : PlayerModelPart.LEFT_SLEEVE);
        ResourceLocation skin = player.getSkin().texture();
        PoseStack.Pose pose = poseStack.last();
        float wrist = PetArmFade.SOLID_FROM;
        float all = Float.POSITIVE_INFINITY;
        // The hand as the game draws it, its sleeve over it; then the fading arm, its sleeve first: where the sleeve
        // covers the arm its depth hides the arm below, so a half-clear arm shows one layer, as the solid one does.
        PetArmFade.draw(arm, pose, buffer.getBuffer(RenderType.entitySolid(skin)), packedLight, wrist, all, fade);
        if (sleeveShown) {
            VertexConsumer sleeveBuffer = buffer.getBuffer(PetArmRenderTypes.sleeve(skin));
            PetArmFade.draw(sleeve, pose, sleeveBuffer, packedLight, wrist, all, fade);
            PetArmFade.draw(sleeve, pose, sleeveBuffer, packedLight, -all, wrist, fade);
        }
        PetArmFade.draw(arm, pose, buffer.getBuffer(PetArmRenderTypes.arm(skin)), packedLight, -all, wrist, fade);
        arm.loadPose(armPose);
        sleeve.loadPose(sleevePose);
    }
}
