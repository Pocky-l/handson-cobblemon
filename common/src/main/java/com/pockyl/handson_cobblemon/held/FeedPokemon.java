package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * How a Pokemon takes what the hand gives, drawn about its feet without touching Cobblemon's model: while the hand comes
 * it looks up at the player and leans a little to a treat, at each bite its mouth snaps to it (forward and down for a
 * palm below it, up for one above), and it chews a moment after; a tossed treat is caught with a snap up. It flinches
 * from each puff of a spray, swallows as it drinks, and shakes off something bitter, a spray or a powder. An item it is
 * not given it turns its head and body away from. It gives a little under a stone or TM pressed to it, and is left alone
 * once its evolution has started. The moves are measured at the mouth, so a big body moves as little as a small one.
 * The tossed treat itself is drawn here too, in the world, on its arc from the hand to the mouth, and the short glow where
 * a stone or TM touches it.
 */
public final class FeedPokemon {
    /** Leaning to the palm held out: the mouth comes this much nearer (blocks), the face turns up a little (degrees). */
    private static final float LEAN_TOWARD = 0.03F;
    private static final float LEAN_BACK_DEGREES = 3.0F;
    /** How far the mouth snaps towards the treat at a bite: a share of the way, at most so far (blocks). */
    private static final double SNAP_SHARE = 0.7;
    private static final double SNAP_MOST = 0.11;
    /** A caught toss: the head goes up to it. */
    private static final float CATCH_RISE = 0.06F;
    /** Chewing squashes the body a little, twice. */
    private static final float CHEW_SQUASH = 0.03F;
    /** A bottle's neck, from the fist that holds it (blocks). */
    private static final double NECK = 0.2;
    /** Turning away from a refused treat. */
    private static final float REFUSE_DEGREES = 22.0F;
    /** Flinching from a puff (tipped away, squashed) and shaking it off after (degrees each way). */
    private static final float FLINCH_DEGREES = 5.0F;
    private static final float FLINCH_SQUASH = 0.04F;
    private static final float SHAKE_DEGREES = 10.0F;
    /** Giving under a stone or TM pressed to it (degrees away, squash). */
    private static final float TOUCH_DEGREES = 3.0F;
    private static final float TOUCH_SQUASH = 0.025F;
    /** The tossed treat's size in the world (of a block-sized item model) and its arc's height per block flown. */
    private static final float TOSS_SIZE = 0.5F;
    /** An item given to hold in flight, and how far above the palm it lies. */
    private static final float GLIDE_SIZE = 0.4F;
    private static final double GLIDE_ABOVE_PALM = 0.04;
    /** The size of the same item in a real hand, where its flight begins. */
    private static final float REAL_SIZE = 0.54F;
    /** A stone or TM pressed on by a real hand goes this deep into the Pokemon (blocks). */
    private static final double SINKS = 0.1;
    private static final double ARC_BASE = 0.2;
    private static final double ARC_PER_BLOCK = 0.12;
    /**
     * The glow of a touch: a disc of light added over what is behind it (the game's lightning blending), bright in the
     * middle and soft to its edge, that widens and fades.
     */
    private static final float GLOW_FROM = 0.1F;
    private static final float GLOW_TO = 0.3F;
    private static final float GLOW_ALPHA = 0.95F;
    private static final int GLOW_SEGMENTS = 20;
    /** Drawn this much nearer the eyes than the touch, so the body's front does not cut it. */
    private static final double GLOW_OUT = 0.06;

    private FeedPokemon() {
    }

    /** Called with the pose at the entity's feet, before the living-entity renderer poses its model. */
    public static void apply(LivingEntity entity, float partialTick, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (!(entity instanceof PokemonEntity pokemon)) {
            return;
        }
        FeedGesture gesture = Feeding.on(pokemon);
        Minecraft minecraft = Minecraft.getInstance();
        if (gesture == null || minecraft.level == null) {
            return;
        }
        Entity actor = minecraft.level.getEntity(gesture.actorId);
        if (actor == null) {
            return;
        }
        float now = gesture.time(Feeding.now(partialTick));
        FeedSpot.Spot spot = FeedSpot.of(pokemon, actor, partialTick);
        Vec3 feet = pokemon.getPosition(partialTick);
        if (gesture.real) {
            VrGive.follow(gesture);
        }
        VrItem given = VrItem.given(gesture, actor, partialTick);
        drawToss(minecraft, gesture, spot, feet, now, poseStack, buffer, packedLight);
        drawGlide(minecraft, gesture, given, spot, feet, now, poseStack, buffer, packedLight);
        drawPressed(gesture, now, poseStack, buffer, packedLight);
        if (pokemon.isEvolving()) {
            // Its evolution has started: Cobblemon's own animation is left alone.
            return;
        }

        float size = Mth.clamp(1.2F / Math.max(pokemon.getBbHeight(), 0.3F), 0.3F, 1.0F);
        Vec3 toward = spot.toward();
        // About the horizontal axis across the way to the player: a positive angle tips the top towards the player.
        Vec3 axis = new Vec3(0.0, 1.0, 0.0).cross(toward);
        boolean across = axis.lengthSqr() > 1.0E-6;
        // An item to hold is taken with the paw (or mouth) Cobblemon holds items in; a treat with the mouth.
        boolean holding = gesture.kind == FeedItems.Gesture.HOLD;
        Vec3 from = holding ? spot.place() : spot.mouth();
        double mouthHeight = Math.max(from.y - feet.y, 0.15);
        float snap = gesture.snap(now);
        Matrix4f body = new Matrix4f();
        if (gesture.toss) {
            body.translate(0.0F, CATCH_RISE * snap, 0.0F);
        } else {
            float lean = gesture.lean(now);
            Vec3 to = given != null ? given.at()
                    : holding ? spot.hold(FeedItems.Gesture.HOLD, 1.0F) : spot.palm();
            if (gesture.kind == FeedItems.Gesture.DRINK) {
                // A tall Pokemon bends to the bottle's neck while it drinks, a small one barely moves: it is at its mouth.
                float side = actor instanceof Player player
                        && (gesture.hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
                float pour = gesture.pour(now);
                to = given != null ? given.end()
                        : spot.hold(FeedItems.Gesture.DRINK, side).add(FeedSpot.top(FeedItems.Gesture.DRINK, spot, side, pour, now)
                        .scale(NECK));
                snap = gesture.contact(now) * (0.4F + 0.6F * pour);
            }
            Vec3 reach = to.subtract(from);
            double ahead = Math.max(0.0, reach.dot(toward));
            double length = reach.length();
            double share = length < 1.0E-4 ? 0.0 : Math.min(SNAP_MOST, length * SNAP_SHARE) / length;
            double forward = ahead * share * snap + LEAN_TOWARD * lean;
            double up = reach.y * share * snap;
            // The mouth goes forward by tipping about the feet; up or down by the body rising or dipping.
            body.translate(0.0F, (float) up, 0.0F);
            if (across) {
                float tip = (float) (forward / mouthHeight) - LEAN_BACK_DEGREES * Mth.DEG_TO_RAD * lean * (1.0F - snap);
                body.rotate(tip, (float) axis.x, (float) axis.y, (float) axis.z);
            }
        }
        float flinch = gesture.flinch(now);
        if (flinch > 0.0F) {
            if (across) {
                body.rotate(-FLINCH_DEGREES * Mth.DEG_TO_RAD * flinch, (float) axis.x, (float) axis.y, (float) axis.z);
            }
            float squash = FLINCH_SQUASH * flinch;
            body.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
        }
        float touched = gesture.touched(now);
        if (touched > 0.0F) {
            if (across) {
                body.rotate(-TOUCH_DEGREES * Mth.DEG_TO_RAD * touched, (float) axis.x, (float) axis.y, (float) axis.z);
            }
            float squash = TOUCH_SQUASH * touched;
            body.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
        }
        float shake = gesture.shake(now);
        if (shake != 0.0F) {
            body.rotate(Axis.YP.rotationDegrees(SHAKE_DEGREES * shake));
        }
        float refuse = gesture.refusal(now);
        if (refuse > 0.0F) {
            body.rotate(Axis.YP.rotationDegrees(-REFUSE_DEGREES * refuse));
        }
        float chew = gesture.chew(now);
        if (chew != 0.0F) {
            float squash = CHEW_SQUASH * chew * size;
            body.scale(1.0F + squash * 0.5F, 1.0F - squash, 1.0F + squash * 0.5F);
        }
        poseStack.mulPose(body);
    }

    /**
     * The item Cobblemon draws held by {@code entity} ({@code shown}, its own): while an item given to hold is still on
     * the way, what it held before, so the new one comes to it from the palm and the old one leaves for it.
     */
    public static ItemStack shownItem(LivingEntity entity, ItemStack shown) {
        if (!(entity instanceof PokemonEntity pokemon)) {
            return shown;
        }
        FeedGesture gesture = Feeding.on(pokemon);
        if (gesture == null || gesture.before == null || !Float.isNaN(gesture.refusedAt)) {
            return shown;
        }
        float partialTick = Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
        float glide = gesture.glide(gesture.time(Feeding.now(partialTick)));
        // Before it takes it, what it held; while the items fly, neither (they are drawn in flight); then Cobblemon's own.
        return glide < 0.0F ? gesture.before : glide < 1.0F ? ItemStack.EMPTY : shown;
    }

    /** Items given to hold in flight: the new one from the palm to where the Pokemon holds it, the old one to the palm. */
    private static void drawGlide(Minecraft minecraft, FeedGesture gesture, VrItem given, FeedSpot.Spot spot, Vec3 feet, float now,
                                  PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        float u = gesture.glide(now);
        if (u < 0.0F || u >= 1.0F) {
            return;
        }
        float t = FeedGesture.ease(u);
        Vec3 palm = given != null ? given.at() : spot.hold(FeedItems.Gesture.HOLD, 1.0F).add(0.0, GLIDE_ABOVE_PALM, 0.0);
        float atPalm = given != null ? REAL_SIZE : GLIDE_SIZE;
        if (!gesture.stack.isEmpty()) {
            drawItem(minecraft, gesture.stack, palm.lerp(spot.place(), t), feet, Mth.lerp(t, atPalm, GLIDE_SIZE), 0.0F, poseStack,
                    buffer, packedLight);
        }
        if (!gesture.returned.isEmpty()) {
            drawItem(minecraft, gesture.returned, spot.back().lerp(palm, t), feet, Mth.lerp(t, GLIDE_SIZE, atPalm), 0.0F, poseStack,
                    buffer, packedLight);
        }
    }

    /** A stone or TM a real hand pressed to the Pokemon: it left the hand there and sinks in, whatever the hand does. */
    private static void drawPressed(FeedGesture gesture, float now, PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        FeedGesture.Serving serving = gesture.isSinking(now) ? gesture.inHand(now) : null;
        if (serving == null) {
            return;
        }
        float in = Mth.clamp((now - gesture.touchAt(serving)) / (gesture.itemGoneAt(serving) - gesture.touchAt(serving)), 0.0F, 1.0F);
        Vec3 from = gesture.pressedAt.at().add(gesture.pressedAt.normal().scale(gesture.pressedAt.over()));
        Vec3 at = from.lerp(gesture.pressedAt.at().subtract(gesture.pressedAt.normal().scale(SINKS)), FeedGesture.ease(in));
        poseStack.pushPose();
        poseStack.translate(at.x, at.y, at.z);
        gesture.pressedAs.drawInWorld(gesture.stack, gesture.itemScale(serving, now), poseStack, buffer, packedLight);
        poseStack.popPose();
    }

    /** An item in the world at {@code at}, turned to the camera, of {@code size}, rolled by {@code roll} degrees. */
    private static void drawItem(Minecraft minecraft, ItemStack item, Vec3 at, Vec3 feet, float size, float roll, PoseStack poseStack,
                                 MultiBufferSource buffer, int packedLight) {
        poseStack.pushPose();
        poseStack.translate(at.x - feet.x, at.y - feet.y, at.z - feet.z);
        Vec3 camera = minecraft.gameRenderer.getMainCamera().getPosition();
        float yaw = (float) Mth.atan2(camera.x - at.x, camera.z - at.z);
        poseStack.mulPose(Axis.YP.rotation(yaw));
        poseStack.mulPose(Axis.ZP.rotationDegrees(roll));
        poseStack.scale(size, size, size);
        poseStack.translate(0.0F, -0.125F, 0.0F);
        minecraft.getItemRenderer().renderStatic(item, ItemDisplayContext.GROUND, packedLight, OverlayTexture.NO_OVERLAY, poseStack,
                buffer, minecraft.level, 0);
        poseStack.popPose();
    }

    /**
     * Called with the pose at the entity's feet after its model was drawn: the glow where a stone or TM touched, facing
     * the eyes, at the item pressed to the Pokemon and, when it was held out from too far, on the Pokemon where it would
     * have touched too. Drawn after the model: a body drawn after it would cover it.
     */
    public static void afterModel(LivingEntity entity, float partialTick, PoseStack poseStack, MultiBufferSource buffer) {
        if (!(entity instanceof PokemonEntity pokemon)) {
            return;
        }
        FeedGesture gesture = Feeding.on(pokemon);
        Minecraft minecraft = Minecraft.getInstance();
        if (gesture == null || !gesture.kind.pressed() || minecraft.level == null) {
            return;
        }
        Entity actor = minecraft.level.getEntity(gesture.actorId);
        float now = gesture.time(Feeding.now(partialTick));
        float t = gesture.glow(now);
        if (actor == null || t < 0.0F) {
            return;
        }
        FeedSpot.Spot spot = FeedSpot.of(pokemon, actor, partialTick);
        Vec3 feet = pokemon.getPosition(partialTick);
        if (gesture.pressedAt != null) {
            glowAt(minecraft, feet.add(gesture.pressedAt.at()), feet, t, 1.0F, poseStack, buffer.getBuffer(FeedGlowType.GLOW));
            return;
        }
        float side = actor instanceof Player player
                && (gesture.hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        VrItem given = VrItem.given(gesture, actor, partialTick);
        Vec3 held = given != null ? given.at() : FeedSpot.held(gesture.kind, spot, side, 1.0F);
        VertexConsumer glow = buffer.getBuffer(RenderType.lightning());
        glowAt(minecraft, held, feet, t, 1.0F, poseStack, glow);
        Vec3 touch = spot.touch(gesture.kind);
        if (held.distanceToSqr(touch) > 0.2 * 0.2) {
            glowAt(minecraft, touch, feet, t, 0.7F, poseStack, glow);
        }
    }

    private static void glowAt(Minecraft minecraft, Vec3 at, Vec3 feet, float t, float size, PoseStack poseStack, VertexConsumer glow) {
        Quaternionf facing = minecraft.gameRenderer.getMainCamera().rotation();
        Vec3 eye = minecraft.gameRenderer.getMainCamera().getPosition();
        Vec3 near = at.add(eye.subtract(at).normalize().scale(GLOW_OUT)).subtract(feet);
        Vector3f right = facing.transform(new Vector3f(1.0F, 0.0F, 0.0F));
        Vector3f up = facing.transform(new Vector3f(0.0F, 1.0F, 0.0F));
        float out = 1.0F - (1.0F - t) * (1.0F - t);
        float fade = (float) Math.pow(1.0F - t, 1.5);
        float radius = Mth.lerp(out, GLOW_FROM, GLOW_TO) * size;
        // A bright core to a third of the way, then soft to nothing at the edge.
        ring(glow, poseStack.last(), near, right, up, 0.0F, radius * 0.35F, GLOW_ALPHA * fade, GLOW_ALPHA * fade * 0.6F);
        ring(glow, poseStack.last(), near, right, up, radius * 0.35F, radius, GLOW_ALPHA * fade * 0.6F, 0.0F);
    }

    /** A flat ring facing the eyes from radius {@code from} to {@code to}, its light {@code inner} to {@code outer}. */
    private static void ring(VertexConsumer consumer, PoseStack.Pose pose, Vec3 at, Vector3f right, Vector3f up, float from, float to,
                             float inner, float outer) {
        int a0 = Math.round(Mth.clamp(inner, 0.0F, 1.0F) * 255.0F);
        int a1 = Math.round(Mth.clamp(outer, 0.0F, 1.0F) * 255.0F);
        for (int k = 0; k < GLOW_SEGMENTS; k++) {
            float u0 = k * Mth.TWO_PI / GLOW_SEGMENTS;
            float u1 = (k + 1) * Mth.TWO_PI / GLOW_SEGMENTS;
            vertex(consumer, pose, at, right, up, u0, from, a0);
            vertex(consumer, pose, at, right, up, u0, to, a1);
            vertex(consumer, pose, at, right, up, u1, to, a1);
            vertex(consumer, pose, at, right, up, u1, from, a0);
        }
    }

    private static void vertex(VertexConsumer consumer, PoseStack.Pose pose, Vec3 at, Vector3f right, Vector3f up, float angle,
                               float radius, int alpha) {
        float c = Mth.cos(angle) * radius;
        float s = Mth.sin(angle) * radius;
        consumer.addVertex(pose, (float) at.x + right.x * c + up.x * s, (float) at.y + right.y * c + up.y * s,
                (float) at.z + right.z * c + up.z * s).setColor(255, 240, 200, alpha);
    }

    /** A tossed treat on its arc: from where it left the hand to the mouth as it is now, tumbling. */
    private static void drawToss(Minecraft minecraft, FeedGesture gesture, FeedSpot.Spot spot, Vec3 feet, float now,
                                 PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
        if (!gesture.toss) {
            return;
        }
        for (FeedGesture.Serving serving : gesture.servings) {
            float u = gesture.flying(serving, now);
            if (u < 0.0F || serving.from == null) {
                continue;
            }
            Vec3 to = spot.mouth().add(spot.toward().scale(spot.head() * 0.25));
            double distance = serving.from.distanceTo(to);
            double arc = (ARC_BASE + ARC_PER_BLOCK * distance) * 4.0 * u * (1.0 - u);
            Vec3 at = serving.from.lerp(to, u).add(0.0, arc, 0.0);
            drawItem(minecraft, gesture.stack, at, feet, TOSS_SIZE, u * 300.0F, poseStack, buffer, packedLight);
        }
    }
}
