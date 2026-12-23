package com.pockyl.handson_cobblemon.healing;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.HandLook;
import com.pockyl.diegesis.api.client.HandUse;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHead;
import com.pockyl.diegesis.api.client.WorldHands;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.vr.SeenHand;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.party.VrParty;

/**
 * The Healing Machine with the player's own tracked hands (standing VR): the party's balls lie in the real palm, and
 * {@link PalmDeal} tells from its way over the tray which one drops. The library draws the balls in the hand; those in the air
 * are {@link HealingTray}'s. Out of VR, and seated without tracked hands, no deal has a palm and nothing here does anything.
 */
public final class VrPalm {
    /** A ball in the palm, to its size on the tray: six of them lie on one hand. */
    static final float SIZE = 0.36F;
    /** Between the middles of two balls in the palm, and from the hand's surface to them (blocks at the player's size). */
    private static final double APART = 0.078;
    private static final double RADIUS = 0.029;
    /** The drawn hand is a box that ends at the tracked point: half its thickness, and how far behind its end the balls lie. */
    private static final double HALF_THICK = 0.05;
    private static final double PALM_BEHIND = 0.1;
    /** The other hand has to be this much nearer to the tray to be the one that deals (blocks). */
    private static final double NEARER = 0.15;
    /** A grip this near to the tray is meant for the balls: it must not click the machine at work. */
    private static final double AT_TRAY = 0.7;
    private static final float FELT_BY_ITSELF = 0.5F;

    /** The heal whose balls the hand has now, as of this frame. */
    private static HealingDeal dealing;
    private static float framedAt;
    /** Where the balls lie in the palm, in the world, as of the last frame the hand was seen. */
    private static Pile pile;

    /** The balls on the hand: always on top of it however it is turned, in rows along the way it points. */
    private record Pile(Vec3 middle, Vec3 ahead, Vec3 right, double scale) {
        private static Pile of(WorldHand at, double scale) {
            Vec3 ahead = new Vec3(at.direction());
            Vec3 back = axis(at, 0.0F, 1.0F, 0.0F);
            double thick = HALF_THICK * (Math.abs(axis(at, 1.0F, 0.0F, 0.0F).y) + Math.abs(back.y));
            // A hand that points straight down or up is turned to where its back or its palm looks.
            Vec3 level = ahead.add(back.scale(-ahead.y));
            level = new Vec3(level.x, 0.0, level.z);
            level = level.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : level.normalize();
            double over = (Math.max(thick, HALF_THICK) + RADIUS) * scale;
            Vec3 middle = at.position().subtract(ahead.scale(PALM_BEHIND * scale)).add(0.0, over, 0.0);
            return new Pile(middle, level, new Vec3(-level.z, 0.0, level.x), scale);
        }

        /** Two and two as on the tray before the player, the first ones at the fingers; one left over lies in the middle of its row. */
        private Vec3 at(int index, int count) {
            int rows = (count + 1) / 2;
            double along = (rows - 1) * 0.5 - index / 2;
            return middle.add(ahead.scale(along * APART * scale)).add(right.scale(side(index, count) * 0.5 * APART * scale));
        }

        private static int side(int index, int count) {
            return index == count - 1 && count % 2 == 1 ? 0 : index % 2 == 0 ? 1 : -1;
        }
    }

    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand hand) {
            return isAt(hand.hand())
                    && hand.position().distanceTo(HealingTray.center(dealing)) < AT_TRAY * Math.max(1.0F, WorldHands.scale());
        }

        @Override
        public boolean takesHand(InteractionHand hand) {
            return isAt(hand);
        }

        /** A quick hand over the tray lays balls and does not dig the machine. */
        @Override
        public boolean stillsSwing(InteractionHand hand) {
            return isAt(hand);
        }

        @Override
        public boolean stillsUse(InteractionHand hand) {
            return isAt(hand);
        }
    }

    /** The bare hand with the balls; what it holds otherwise is out of view until they are put away. */
    private static final class Look implements HandLook {
        @Override
        public boolean draws(InteractionHand hand, ItemStack stack) {
            return isAt(hand);
        }

        @Override
        public boolean drawsEmpty(InteractionHand hand) {
            return isAt(hand);
        }

        @Override
        public void draw(WorldHand hand, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
            HealingDeal deal = dealing;
            Pile drawn = Pile.of(hand, 1.0);
            pose.mulPose(new Quaternionf(hand.rotation()).conjugate());
            for (int i = 0; i < deal.count(); i++) {
                float size = deal.palm.inPalm(i, framedAt);
                if (size > 0.01F) {
                    Vec3 from = drawn.at(i, deal.count()).subtract(hand.position());
                    pose.pushPose();
                    pose.translate(from.x, from.y, from.z);
                    HealingTray.drawBall(deal, i, SIZE * size, light, pose, buffers);
                    pose.popPose();
                }
            }
        }
    }

    private VrPalm() {
    }

    /** Called once from each loader's client entry point. */
    public static void register() {
        WorldHands.register(HandsOnCobblemon.id("healing"), new Use());
        WorldHands.registerLook(HandsOnCobblemon.id("healing"), new Look());
    }

    /** Whether this hand has the balls of a heal, or waits to take them back: it does nothing else meanwhile. */
    public static boolean isAt(InteractionHand hand) {
        return dealing != null && dealing.hand == hand;
    }

    /** The hand the balls of a new heal are taken into: the one that uses the hotbar, unless the other is clearly nearer to the tray. */
    static InteractionHand choose(Vec3 tray) {
        if (VrPokedex.isAt(InteractionHand.MAIN_HAND) || VrParty.isAt(InteractionHand.MAIN_HAND)) {
            return InteractionHand.OFF_HAND;
        }
        if (VrPokedex.isAt(InteractionHand.OFF_HAND)) {
            return InteractionHand.MAIN_HAND;
        }
        return distance(InteractionHand.OFF_HAND, tray) + NEARER < distance(InteractionHand.MAIN_HAND, tray)
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** The same for another player's hands, which nobody tells: the main hand unless the other one is seen clearly nearer. */
    static InteractionHand chosenBy(Player player, Vec3 tray) {
        SeenHand main = SeenHands.hand(player, InteractionHand.MAIN_HAND, 1.0F).orElse(null);
        SeenHand off = SeenHands.hand(player, InteractionHand.OFF_HAND, 1.0F).orElse(null);
        return main != null && off != null && off.position().distanceTo(tray) + NEARER < main.position().distanceTo(tray)
                ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    private static double distance(InteractionHand hand, Vec3 to) {
        return WorldHands.drawnHand(hand).map(at -> at.position().distanceTo(to)).orElse(1000.0);
    }

    /** Before every frame is drawn, once for both eyes: where the hand is, what drops from it and what it feels. */
    public static void frame(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        HealingDeal deal = player == null || minecraft.level == null ? null : HealingDeals.ofUser(player.getUUID());
        float now = HealingDeals.now(HealingDeals.partialTick());
        if (deal != null && deal.palm != null) {
            HealingDeals.check(deal, now);
        }
        if (deal == null || deal.palm == null || deal.finished(now) || deal.stopped()) {
            dealing = null;
            return;
        }
        float before = dealing == deal ? framedAt : deal.start;
        if (dealing != deal) {
            pile = null;
            WorldHands.feel(deal.hand, HandFeel.POP, 1.0F);
        }
        dealing = deal;
        framedAt = now;
        WorldHand drawn = WorldHands.drawnHand(deal.hand).orElse(null);
        if (drawn != null) {
            pile = Pile.of(drawn, WorldHands.scale());
        } else if (pile == null) {
            pile = beforeChest(player);
        }
        PalmDeal palm = deal.palm;
        palm.feed(WorldHands.hand(deal.hand).map(at -> Pile.of(at, WorldHands.scale()).middle()).orElse(null), now);
        for (int i = 0; i < deal.count(); i++) {
            if (now >= palm.release(i) && deal.from[i] == null) {
                deal.from[i] = ballInPalm(deal, i);
                deal.side[i] = side(deal, i);
            } else if (deal.ended() && now <= palm.leave(i)) {
                deal.side[i] = side(deal, i);
            }
            if (passed(palm.release(i), before, now)) {
                WorldHands.feel(deal.hand, HandFeel.TICK, palm.isLaidByHand(i) ? 1.0F : FELT_BY_ITSELF);
            }
            if (deal.ended() && palm.leave(i) < palm.caught(i) && passed(palm.caught(i), before, now)) {
                WorldHands.feel(deal.hand, palm.caught(i) >= palm.lastCaught() ? HandFeel.POP : HandFeel.TICK, 1.0F);
            }
        }
    }

    private static boolean passed(float time, float before, float now) {
        return time > before && time <= now;
    }

    /** A hand that was not seen since the heal began: the balls come from before the player's chest. */
    private static Pile beforeChest(LocalPlayer player) {
        WorldHead head = WorldHands.head().orElse(null);
        Vec3 eye = head == null ? player.getEyePosition() : head.position();
        Vec3 look = head == null ? player.getLookAngle() : head.forward();
        Vec3 ahead = new Vec3(look.x, 0.0, look.z);
        ahead = ahead.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : ahead.normalize();
        double scale = WorldHands.scale();
        return new Pile(eye.add(ahead.scale(0.4 * scale)).add(0.0, -0.45 * scale, 0.0), ahead, new Vec3(-ahead.z, 0.0, ahead.x), scale);
    }

    /** The middle of a ball lying in the palm, in the world, this frame. */
    static Vec3 ballInPalm(HealingDeal deal, int index) {
        Pile at = pile == null ? beforeChest(Minecraft.getInstance().player) : pile;
        return at.at(index, deal.count());
    }

    /** The side of the hand its place is on: there a ball rolls off and comes back round, not through the hand over it. */
    private static Vec3 side(HealingDeal deal, int index) {
        double across = HealingTray.slot(deal, index).subtract(pile.middle()).dot(pile.right());
        return pile.right().scale(across < 0.0 ? -pile.scale() : pile.scale());
    }

    /** The size of a ball on its way between the palm and the tray, {@code t} from the palm: small until it is clear of the hand. */
    static float sizeAt(float t) {
        return Mth.lerp(HealingDeal.ease((t - 0.3F) / 0.7F), SIZE * WorldHands.scale(), 1.0F);
    }

    private static Vec3 axis(WorldHand at, float x, float y, float z) {
        return new Vec3(new Quaternionf(at.rotation()).transform(new Vector3f(x, y, z)));
    }
}
