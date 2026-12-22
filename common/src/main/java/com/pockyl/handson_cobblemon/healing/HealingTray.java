package com.pockyl.handson_cobblemon.healing;

import com.cobblemon.mod.common.block.entity.HealingMachineBlockEntity;
import com.cobblemon.mod.common.client.render.block.HealingMachineRenderer;
import com.cobblemon.mod.common.pokeball.PokeBall;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The tray of a Healing Machine while a deal runs. Cobblemon's own renderer keeps drawing the tray and every ball that has
 * landed; the balls still in the hand or in the air are taken out of its map just for its draw and put back at once, so
 * nothing of Cobblemon's state changes. The balls in the air are drawn here as Cobblemon draws a ball on the tray (same
 * item, same display, same size), so a ball that lands is the very picture Cobblemon then shows.
 */
public final class HealingTray {
    /** Cobblemon's tray: the block's centre, turned with the machine, at this scale, the balls this high on it. */
    private static final float SCALE = 0.65F;
    private static final float BALL_HEIGHT = 0.4F;
    /** Used only if Cobblemon's own slot offsets cannot be read (a later Cobblemon renamed them). */
    private static final float[][] FALLBACK_SLOTS = {
            {0.2F, 0.385F}, {-0.2F, 0.385F}, {0.2F, 0.0F}, {-0.2F, 0.0F}, {0.2F, -0.385F}, {-0.2F, -0.385F}};
    /** A thrown ball turns this much in the air, ending upright as it lands. */
    private static final float SPIN = Mth.TWO_PI * 1.25F;
    /** The arc of a throw over the straight line: this much plus a part of the distance. */
    private static final double ARC = 0.12;
    private static final double ARC_PER_BLOCK = 0.1;
    private static final double SETTLE_HOP = 0.035;
    /** Off a tracked palm (VR) a ball rolls over the hand's side, this far out on its way; it hops back round it, higher. */
    private static final double OFF_PALM = 0.15;
    private static final double OFF_PALM_LIFT = 0.03;
    /**
     * In a first-person hand a ball is drawn smaller, as the game draws whatever is held there; it has its true size from
     * a little way off the hand. At its true size so near the eyes it would fill a fifth of the view.
     */
    private static final float FIRST_PERSON_SIZE = 0.55F;
    private static final double SMALL_WITHIN = 0.85;
    private static final double TRUE_FROM = 1.8;
    private static final ResourceLocation BOUNCE = ResourceLocation.fromNamespaceAndPath("cobblemon", "poke_ball.bounce");

    private static float[][] slots;
    private static final List<Map.Entry<Integer, PokeBall>> TAKEN = new ArrayList<>();
    private static HealingMachineBlockEntity takenFrom;

    private HealingTray() {
    }

    /** Before Cobblemon's renderer draws a machine: the balls not landed yet leave its map for this draw. */
    public static void beforeRender(BlockEntity blockEntity, float partialTick) {
        if (!(blockEntity instanceof HealingMachineBlockEntity machine)) {
            return;
        }
        HealingDeal deal = HealingDeals.at(machine.getBlockPos());
        if (deal == null) {
            return;
        }
        float now = HealingDeals.now(partialTick);
        HealingDeals.check(deal, now);
        Map<Integer, PokeBall> balls = machine.pokeBalls();
        for (int i = 0; i < deal.count(); i++) {
            if (deal.hidden(i, now)) {
                PokeBall ball = balls.remove(deal.slots[i]);
                if (ball != null) {
                    TAKEN.add(Map.entry(deal.slots[i], ball));
                }
            }
        }
        takenFrom = TAKEN.isEmpty() ? null : machine;
    }

    /** After Cobblemon's renderer: its map as it was, then the balls in the hand and in the air. */
    public static void afterRender(BlockEntity blockEntity, float partialTick, PoseStack poseStack, MultiBufferSource buffers) {
        if (!(blockEntity instanceof HealingMachineBlockEntity machine)) {
            return;
        }
        if (takenFrom == machine) {
            Map<Integer, PokeBall> balls = machine.pokeBalls();
            for (Map.Entry<Integer, PokeBall> entry : TAKEN) {
                balls.putIfAbsent(entry.getKey(), entry.getValue());
            }
        }
        TAKEN.clear();
        takenFrom = null;
        HealingDeal deal = HealingDeals.at(machine.getBlockPos());
        Level level = machine.getLevel();
        if (deal == null || level == null) {
            return;
        }
        Player player = level.getPlayerByUUID(deal.user);
        if (player == null) {
            return;
        }
        float now = HealingDeals.now(partialTick);
        sounds(deal, level, now);
        if (deal.palm != null) {
            drawOfPalm(deal, now, poseStack, buffers);
            return;
        }
        if (deal.ended()) {
            if (deal.back) {
                for (int i = 0; i < deal.count(); i++) {
                    drawReturning(deal, i, player, now, partialTick, poseStack, buffers);
                }
            }
            return;
        }
        for (int i = 0; i < deal.count(); i++) {
            if (deal.released(i, now) && now < deal.land(i) + HealingDeal.SETTLE) {
                drawThrown(deal, i, player, now, partialTick, poseStack, buffers);
            }
        }
        // A first-person palm's ball is drawn with the hand (HealingHand), over it, as a held thing is.
        int held = deal.inHand(now);
        if (held >= 0 && !HealingDeals.firstPerson(player)) {
            Vec3 palm = HealingDeals.hand(deal, player, now, partialTick, false);
            draw(deal, held, palm, new Quaternionf(), deal.inHandScale(held, now), poseStack, buffers);
        }
    }

    /** The balls between a tracked palm (VR) and the tray; those in the palm are drawn with the hand ({@link VrPalm}). */
    private static void drawOfPalm(HealingDeal deal, float now, PoseStack poseStack, MultiBufferSource buffers) {
        for (int i = 0; i < deal.count(); i++) {
            if (deal.ended()) {
                if (deal.back && now < deal.palm.caught(i)) {
                    drawToPalm(deal, i, now, poseStack, buffers);
                }
            } else if (deal.from[i] != null && now < deal.land(i) + HealingDeal.SETTLE) {
                Vec3 to = slot(deal, i);
                float t = offPalmShare(deal, i, now);
                Vec3 at = offPalm(deal, i, now);
                if (t >= 1.0F) {
                    float s = Mth.clamp((now - deal.land(i)) / HealingDeal.SETTLE, 0.0F, 1.0F);
                    at = to.add(0.0, SETTLE_HOP * Mth.sin(s * Mth.PI), 0.0);
                }
                draw(deal, i, at, spin(deal.from[i], to, (1.0F - t) * SPIN), VrPalm.sizeAt(t), poseStack, buffers);
            }
        }
    }

    private static float offPalmShare(HealingDeal deal, int index, float now) {
        return Mth.clamp((now - deal.release(index)) / (deal.land(index) - deal.release(index)), 0.0F, 1.0F);
    }

    /** Where a ball is that left the palm for the tray. */
    private static Vec3 offPalm(HealingDeal deal, int index, float now) {
        float t = offPalmShare(deal, index, now);
        double lift = deal.palm.isLaidByHand(index) ? OFF_PALM_LIFT : ARC;
        return arc(deal.from[index], slot(deal, index), t, lift).add(bow(deal, index, t));
    }

    private static Vec3 bow(HealingDeal deal, int index, float t) {
        return deal.side[index] == null ? Vec3.ZERO : deal.side[index].scale(OFF_PALM * 4.0 * t * (1.0F - t));
    }

    private static void drawToPalm(HealingDeal deal, int index, float now, PoseStack poseStack, MultiBufferSource buffers) {
        Vec3 from = deal.from[index];
        float leave = deal.palm.leave(index);
        if (now <= leave) {
            draw(deal, index, from, new Quaternionf(), 1.0F, poseStack, buffers);
            return;
        }
        float t = (now - leave) / (deal.palm.caught(index) - leave);
        Vec3 to = VrPalm.ballInPalm(deal, index);
        draw(deal, index, arc(from, to, t, ARC).add(bow(deal, index, t)), spin(to, from, t * SPIN), VrPalm.sizeAt(1.0F - t), poseStack,
                buffers);
    }

    /** The heal ended: from now on a ball comes from where it is, on the tray or still in the air. */
    static void turnBack(HealingDeal deal, float now) {
        for (int i = 0; i < deal.count(); i++) {
            deal.from[i] = deal.from[i] != null && now < deal.land(i) ? offPalm(deal, i, now) : slot(deal, i);
        }
    }

    /** One ball at the pose's origin, whose axes are the world's, in the light given. */
    static void drawBall(HealingDeal deal, int index, float size, int light, PoseStack poseStack, MultiBufferSource buffers) {
        Minecraft minecraft = Minecraft.getInstance();
        poseStack.pushPose();
        poseStack.mulPose(Axis.YP.rotationDegrees(-facing(minecraft.level.getBlockState(deal.pos))));
        poseStack.scale(SCALE * size, SCALE * size, SCALE * size);
        minecraft.getItemRenderer().renderStatic(deal.balls[index], ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                poseStack, buffers, minecraft.level, 0);
        poseStack.popPose();
    }

    /** The ball waiting in a first-person palm; the pose is at its centre and turned from the world to the view. */
    static void drawHeld(HealingDeal deal, float now, double distance, PoseStack poseStack, MultiBufferSource buffers, int light) {
        int held = deal.inHand(now);
        if (held < 0) {
            return;
        }
        drawBall(deal, held, deal.inHandScale(held, now) * firstPersonSize(distance), light, poseStack, buffers);
    }

    private static void drawThrown(HealingDeal deal, int index, Player player, float now, float partialTick,
                                   PoseStack poseStack, MultiBufferSource buffers) {
        Vec3 to = slot(deal, index);
        if (deal.from[index] == null) {
            deal.from[index] = HealingDeals.hand(deal, player, now, partialTick, false);
        }
        float t = (now - deal.release(index)) / HealingDeal.FLIGHT;
        if (t >= 1.0F) {
            // Landed: a small hop on the tray, then Cobblemon's renderer has it.
            float s = Mth.clamp((now - deal.land(index)) / HealingDeal.SETTLE, 0.0F, 1.0F);
            draw(deal, index, to.add(0.0, SETTLE_HOP * Mth.sin(s * Mth.PI), 0.0), new Quaternionf(), 1.0F, poseStack, buffers);
            return;
        }
        Vec3 at = arc(deal.from[index], to, t);
        draw(deal, index, at, spin(deal.from[index], to, (1.0F - t) * SPIN), sizeAt(player, at), poseStack, buffers);
    }

    private static void drawReturning(HealingDeal deal, int index, Player player, float now, float partialTick,
                                      PoseStack poseStack, MultiBufferSource buffers) {
        Vec3 from = slot(deal, index);
        float leave = deal.end + index * HealingDeal.RETURN_STAGGER;
        float t = (now - leave) / HealingDeal.RETURN;
        if (t >= 1.0F) {
            return;
        }
        if (t <= 0.0F) {
            draw(deal, index, from, new Quaternionf(), 1.0F, poseStack, buffers);
            return;
        }
        Vec3 to = HealingDeals.hand(deal, player, now, partialTick, true);
        // Taken into the hand: the ball shrinks into the palm over the last part of its way.
        Vec3 at = arc(from, to, t);
        float size = (1.0F - HealingDeal.ease((t - 0.7F) / 0.3F)) * sizeAt(player, at);
        draw(deal, index, at, spin(to, from, t * SPIN), size, poseStack, buffers);
    }

    /** A ball's size at a place: smaller only near the eyes of a first-person hand. */
    private static float sizeAt(Player player, Vec3 at) {
        if (!HealingDeals.firstPerson(player)) {
            return 1.0F;
        }
        return firstPersonSize(at.distanceTo(Minecraft.getInstance().gameRenderer.getMainCamera().getPosition()));
    }

    static float firstPersonSize(double distance) {
        return Mth.lerp(HealingDeal.ease((float) ((distance - SMALL_WITHIN) / (TRUE_FROM - SMALL_WITHIN))), FIRST_PERSON_SIZE, 1.0F);
    }

    /** A thrown ball's way: straight across, a parabola over it. */
    private static Vec3 arc(Vec3 from, Vec3 to, float t) {
        return arc(from, to, t, ARC);
    }

    private static Vec3 arc(Vec3 from, Vec3 to, float t, double lift) {
        return from.lerp(to, t).add(0.0, (lift + ARC_PER_BLOCK * from.distanceTo(to)) * 4.0 * t * (1.0F - t), 0.0);
    }

    /** The turn of a ball rolling forward along its way. */
    private static Quaternionf spin(Vec3 from, Vec3 to, float angle) {
        Vector3f across = new Vector3f((float) (to.z - from.z), 0.0F, (float) -(to.x - from.x));
        if (across.lengthSquared() < 1.0E-6F) {
            return new Quaternionf();
        }
        return new Quaternionf().rotationAxis(angle, across.normalize());
    }

    /** A ball at a place in the world, drawn as Cobblemon draws one on the tray. */
    private static void draw(HealingDeal deal, int index, Vec3 at, Quaternionf turn, float size, PoseStack poseStack,
                             MultiBufferSource buffers) {
        if (size <= 0.01F) {
            return;
        }
        BlockPos pos = deal.pos;
        poseStack.pushPose();
        poseStack.translate(at.x - pos.getX(), at.y - pos.getY(), at.z - pos.getZ());
        poseStack.mulPose(turn);
        int light = LevelRenderer.getLightColor(Minecraft.getInstance().level, BlockPos.containing(at));
        drawBall(deal, index, size, light, poseStack, buffers);
        poseStack.popPose();
    }

    private static void sounds(HealingDeal deal, Level level, float now) {
        SoundEvent bounce = BuiltInRegistries.SOUND_EVENT.get(BOUNCE);
        for (int before = deal.sounded(), i = deal.newLanding(now); i >= 0 && bounce != null; i = deal.newLanding(now), before++) {
            Vec3 at = slot(deal, i);
            level.playLocalSound(at.x, at.y, at.z, bounce, SoundSource.BLOCKS, 0.3F, 1.25F + before * 0.04F, false);
        }
        if (deal.ended() && deal.back) {
            // One soft pop as the last ball is taken into the hand.
            if (now >= deal.lastCaught() && !deal.poppedBack) {
                deal.poppedBack = true;
                Player player = level.getPlayerByUUID(deal.user);
                if (player != null) {
                    level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ITEM_PICKUP,
                            SoundSource.PLAYERS, 0.2F, 1.4F, false);
                }
            }
        }
    }

    /** Where a ball of the deal lies on the tray, in the world. */
    static Vec3 slot(HealingDeal deal, int index) {
        return slot(deal.pos, deal.slots[index]);
    }

    /** Where Cobblemon draws a ball of this party slot. */
    static Vec3 slot(BlockPos pos, int partySlot) {
        float[] offset = slots()[Mth.clamp(partySlot, 0, slots().length - 1)];
        BlockState state = Minecraft.getInstance().level.getBlockState(pos);
        Vector3f at = new Matrix4f().translation(0.5F, 0.5F, 0.5F)
                .rotateY(-facing(state) * Mth.DEG_TO_RAD)
                .scale(SCALE)
                .transformPosition(new Vector3f(offset[0], BALL_HEIGHT, offset[1]));
        return Vec3.atLowerCornerOf(pos).add(at.x, at.y, at.z);
    }

    /** The middle of the tray, where the hand aims. */
    static Vec3 center(HealingDeal deal) {
        return center(deal.pos);
    }

    static Vec3 center(BlockPos pos) {
        return Vec3.atLowerCornerOf(pos).add(0.5, 0.5 + SCALE * BALL_HEIGHT, 0.5);
    }

    private static float facing(BlockState state) {
        return state.hasProperty(HorizontalDirectionalBlock.FACING) ? state.getValue(HorizontalDirectionalBlock.FACING).toYRot() : 0.0F;
    }

    /** Cobblemon's slot offsets, read from its renderer so the balls land where it draws them. */
    private static float[][] slots() {
        if (slots == null) {
            slots = readSlots();
        }
        return slots;
    }

    private static float[][] readSlots() {
        try {
            Field field = HealingMachineRenderer.class.getDeclaredField("offsets");
            field.setAccessible(true);
            List<?> pairs = (List<?>) field.get(null);
            float[][] read = new float[pairs.size()][];
            for (int i = 0; i < read.length; i++) {
                Object pair = pairs.get(i);
                Method first = pair.getClass().getMethod("getFirst");
                Method second = pair.getClass().getMethod("getSecond");
                read[i] = new float[] {((Number) first.invoke(pair)).floatValue(), ((Number) second.invoke(pair)).floatValue()};
            }
            if (read.length > 0) {
                return read;
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Cobblemon's healing machine tray slots could not be read, using the known ones", e);
        }
        return FALLBACK_SLOTS;
    }
}
