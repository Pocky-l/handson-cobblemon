package com.pockyl.handson_cobblemon.party;

import com.cobblemon.mod.common.Cobblemon;
import com.cobblemon.mod.common.CobblemonNetwork;
import com.cobblemon.mod.common.CobblemonSounds;
import com.cobblemon.mod.common.battles.BattleFormat;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.render.player.RecallArmAnimationTracker;
import com.cobblemon.mod.common.client.storage.ClientParty;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.net.messages.server.BattleChallengePacket;
import com.cobblemon.mod.common.net.messages.server.RequestPlayerInteractionsPacket;
import com.cobblemon.mod.common.net.messages.server.SendOutPokemonPacket;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.activestate.ActivePokemonState;
import com.cobblemon.mod.common.pokemon.activestate.ShoulderedState;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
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
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.healing.VrPalm;
import com.pockyl.handson_cobblemon.net.ModNetwork;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * A party Pokemon's ball taken off Cobblemon's panel with a tracked hand and thrown (standing VR). The HUD hangs at the off hand, so
 * the main hand takes: it touches a place there, a grip has that Pokemon's ball in it, and let go of in a swing the ball flies
 * the hand's way and the Pokemon comes out where it falls ({@link BallThrow}). Let go of without one, it goes back to its place.
 * A Pokemon that is out is called back by the same grip, through Cobblemon's own packet. Flat and seated play never come here.
 */
public final class VrParty {
    private static final InteractionHand HAND = InteractionHand.MAIN_HAND;
    /**
     * A ball's width in the hand, and how far before the front end of the drawn hand its middle is (blocks at the player's size).
     * Wider than the drawn arm (0.1) and before it: a hand that points away from the eyes hides a smaller one.
     */
    static final double IN_HAND = 0.11;
    private static final double AHEAD = 0.075;
    /** The drawn arm is so wide and high; room for the ball is looked for from so far behind the arm's front end. */
    private static final double ARM = 0.1;
    private static final double BACK = 0.1;
    /**
     * The arm begins to hide the ball at the first of these cosines between the way to the eyes and straight back along the arm, and
     * hides it at the second. The eyes are on the arm's other side when so far past its middle; the ball changes over in this time (seconds).
     */
    private static final double HIDES_FROM = 0.7;
    private static final double HIDES = 0.95;
    private static final double OTHER_SIDE = 0.03;
    private static final double CHANGES_SIDE = 0.1;
    /** The ball of the touched place looks out so far beside the panel, where the hand does not hide it; it comes out in this time (seconds). */
    private static final double BESIDE = 0.055;
    private static final double LOOKS_OUT = 0.1;
    /** The place has to be looked at within this angle (its cosine, 45 degrees): hands pass each other out of sight all the time. */
    private static final double LOOKED_AT = 0.7;
    /** A hand quicker than this (blocks a second at the player's size) only comes by the panel. */
    private static final double PASSES = 1.0;
    /** A place the hand has just left still counts for a grip (seconds): fingers that close move the hand. */
    private static final double JUST_LEFT = 0.12;
    /** A Pokemon called back that is still out so long after (seconds) does not come: the server had a reason. */
    private static final double COMES_BACK = 3.0;
    /** From the panel into the palm, seconds; how long a refused place is red; how long the hand's swing is nothing after a throw. */
    private static final double TAKE_UP = 0.12;
    private static final double SHOWS_REFUSAL = 0.35;
    private static final double STILL_AFTER = 0.5;
    /** Around a wild Pokemon and a player, so much bigger is what a ball hits. */
    private static final double HELP_AIM = 0.3;
    /** The item as it lies on the ground, at this scale, is a ball one block wide. */
    private static final float ONE_WIDE = 0.65F * 0.36F / 0.058F;

    private static final BallSwing SWING = new BallSwing();
    private static final List<PartyBall> AIR = new ArrayList<>();
    private static ClientLevel level;
    private static double now;
    private static PartyPanel panel;
    private static int touched = -1;
    private static double touchedAt;
    private static int left = -1;
    private static double leftAt;
    private static int refused = -1;
    private static double refusedAt;
    private static double stillUntil;

    /** The ball in the hand, by its Pokemon; null for none. */
    private static UUID held;
    private static ItemStack heldBall = ItemStack.EMPTY;
    private static double heldAt;
    private static Vec3 heldFrom;
    /** Where the ball is in the hand ({@link #seat(WorldHand, double)}): the arm's side it rises to, 1 its back, and how far it is there. */
    private static Vec3 seat = new Vec3(0.0, 0.0, -AHEAD);
    private static double seatAt;
    private static int side = 1;
    private static double risen = 1.0;

    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand hand) {
            return hand.hand() == HAND && (touched >= 0 || held != null);
        }

        @Override
        public boolean takesHand(InteractionHand hand) {
            return hand == HAND && held != null;
        }

        @Override
        public boolean stillsSwing(InteractionHand hand) {
            return hand == HAND && isBusy();
        }

        @Override
        public boolean stillsUse(InteractionHand hand) {
            return hand == HAND && isBusy();
        }

        @Override
        public void press(WorldHand hand) {
            take();
        }

        @Override
        public void release(InteractionHand hand) {
            letGo();
        }
    }

    /** The ball in the bare hand; what it holds otherwise is out of view meanwhile. */
    private static final class Look implements HandLook {
        @Override
        public boolean draws(InteractionHand hand, ItemStack stack) {
            return hand == HAND && held != null;
        }

        @Override
        public boolean drawsEmpty(InteractionHand hand) {
            return hand == HAND && held != null;
        }

        /** Once for both eyes. */
        @Override
        public void frame(WorldHand hand, ItemStack stack, float partialTick) {
            seat = seat(hand, Mth.clamp(now - seatAt, 0.0, 0.1));
            seatAt = now;
        }

        @Override
        public void draw(WorldHand hand, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light, float partialTick) {
            Vec3 at = seat;
            double up = Mth.clamp((now - heldAt) / TAKE_UP, 0.0, 1.0);
            if (up < 1.0) {
                Vector3f from = new Quaternionf(hand.rotation()).conjugate().transform(heldFrom.subtract(hand.position()).toVector3f());
                at = new Vec3(from).scale(1.0 / WorldHands.scale()).lerp(at, up);
            }
            pose.translate(at.x, at.y, at.z);
            drawBall(heldBall, IN_HAND * (0.4 + 0.6 * up), light, pose, buffers);
        }
    }

    private VrParty() {
    }

    /**
     * Called once from each loader's client entry point, before any other look is registered: the first that wants a hand draws in
     * it, and a ball in the hand is seen whatever else that hand holds (a Pokedex draws itself whenever it is held).
     */
    public static void registerLook() {
        WorldHands.registerLook(HandsOnCobblemon.id("party"), new Look());
    }

    /** Called once from each loader's client entry point, after the other uses: they have a hand first. */
    public static void register() {
        WorldHands.register(HandsOnCobblemon.id("party"), new Use());
    }

    /** Whether this hand holds a ball off the panel: it gives nothing and takes nothing else meanwhile. */
    public static boolean isAt(InteractionHand hand) {
        return hand == HAND && held != null;
    }

    /** The place on the panel the hand is at, -1 for none. */
    static int touchedSlot() {
        return held == null ? touched : -1;
    }

    static int refusedSlot() {
        return now - refusedAt < SHOWS_REFUSAL ? refused : -1;
    }

    /** Whether the ball of this place is in the hand or in the air. */
    static boolean isAway(int slot) {
        Pokemon pokemon = held == null && AIR.isEmpty() ? null : party().get(slot);
        return pokemon != null && isAway(pokemon.getUuid());
    }

    private static boolean isAway(UUID pokemon) {
        return pokemon.equals(held) || AIR.stream().anyMatch(ball -> ball.pokemon.equals(pokemon));
    }

    private static boolean isBusy() {
        return held != null || touched >= 0 || now < stillUntil;
    }

    /** Whether a ball thrown by the hand stands for this Pokemon's: Cobblemon's own is not drawn then. */
    public static boolean hasThrown(PokemonEntity entity) {
        for (PartyBall ball : AIR) {
            if (ball.out == entity) {
                return true;
            }
        }
        return false;
    }

    /** What the hand and the balls are at, for the test drivers. */
    static String state() {
        PartyBall ball = AIR.isEmpty() ? null : AIR.getLast();
        return "touched " + touched + " refused " + refusedSlot() + " held " + (held != null) + " air " + AIR.size()
                + (ball == null ? "" : " at " + ball.at + " told " + ball.told + " struck " + ball.struck + " dud " + ball.dud
                + " out " + (ball.out != null) + " back " + (ball.backFrom != null));
    }

    private static ClientParty party() {
        return CobblemonClient.INSTANCE.getStorage().getParty();
    }

    /** Before every frame is drawn, once for both eyes: where the hand is, and the way of every ball. */
    public static void frame(Minecraft minecraft) {
        LocalPlayer player = minecraft.player;
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        double time = player == null ? 0.0 : (player.tickCount + partialTick) / 20.0;
        if (player == null || minecraft.level == null || minecraft.level != level || time < now - 1.0) {
            level = minecraft.level;
            now = time;
            touched = -1;
            left = -1;
            held = null;
            refusedAt = -1.0;
            stillUntil = 0.0;
            AIR.clear();
            if (player == null || level == null) {
                return;
            }
        }
        now = Math.max(now, time);
        panel = WorldHands.isTracking() ? VrPartyHud.panel() : null;
        WorldHand hand = WorldHands.hand(HAND).orElse(null);
        if (hand != null) {
            SWING.feed(hand.position().subtract(player.getPosition(partialTick)).scale(1.0 / WorldHands.scale()), (float) (now * 20.0));
        }
        if (held != null) {
            if (party().findByUUID(held) == null) {
                held = null;
            } else if (hand != null) {
                holdBeam(player, hand);
            }
            if (held != null && now - heldAt > COMES_BACK && party().findByUUID(held).getState() instanceof ActivePokemonState) {
                WorldHands.feel(HAND, HandFeel.CLICK, 1.0F);
                AIR.add(PartyBall.back(held, heldBall, hand == null ? heldFrom : ballAt(hand), now));
                held = null;
            }
        }
        int before = touched;
        touched = held != null || hand == null ? -1 : touched(player, hand);
        if (before >= 0 && touched < 0 && held == null) {
            left = before;
            leftAt = now;
        }
        if (touched >= 0 && touched != before) {
            touchedAt = now;
            WorldHands.feel(HAND, HandFeel.TICK, 1.0F);
        }
        for (Iterator<PartyBall> balls = AIR.iterator(); balls.hasNext(); ) {
            if (step(balls.next(), player)) {
                balls.remove();
            }
        }
    }

    /** The place a free hand is at, when the player means it: the option on, nothing else in hand or in use, and looked at. */
    private static int touched(LocalPlayer player, WorldHand hand) {
        if (panel == null || !HandsOnConfig.on(HandsOnConfig.VR_THROW) || player.isUsingItem() || player.isSpectator()
                || VrPokedex.isAt(InteractionHand.MAIN_HAND) || VrPokedex.isAt(InteractionHand.OFF_HAND)
                || VrPalm.isAt(InteractionHand.MAIN_HAND) || VrPalm.isAt(InteractionHand.OFF_HAND)) {
            return -1;
        }
        if (touched < 0 && SWING.now() > PASSES) {
            return -1;
        }
        int slot = panel.touched(hand.tip(), touched, WorldHands.scale());
        WorldHead head = WorldHands.head().orElse(null);
        if (slot < 0 || head == null || !panel.faces(head.position())
                || panel.slot(slot).subtract(head.position()).normalize().dot(head.forward()) < LOOKED_AT) {
            return -1;
        }
        return slot;
    }

    /** The grip at a place of the panel. */
    private static void take() {
        LocalPlayer player = Minecraft.getInstance().player;
        int slot = touched >= 0 ? touched : now - leftAt < JUST_LEFT ? left : -1;
        if (player == null || slot < 0 || panel == null || held != null) {
            return;
        }
        Pokemon pokemon = party().get(slot);
        PartyBall back = pokemon == null ? null : comingBack(pokemon.getUuid());
        if (back != null) {
            // Caught on its way to the panel: the same ball, from where it is.
            AIR.remove(back);
        }
        if (pokemon == null || pokemon.isFainted() || isAway(pokemon.getUuid()) || CobblemonClient.INSTANCE.getBattle() != null
                || BallThrow.isCarried(player)) {
            refuse(slot);
            return;
        }
        if (pokemon.getState() instanceof ActivePokemonState) {
            PokemonEntity out = pokemon.getEntity();
            if (out != null && (player.getVehicle() == out || out.getBeamMode() == 1)) {
                // Ridden, or still coming out of its ball: it cannot be called back now.
                refuse(slot);
                return;
            }
            if (out == null || out.getBeamMode() == 0) {
                // Cobblemon's own answer to its key: the one that is out comes back, the one on the shoulder jumps down.
                CobblemonNetwork.sendToServer(new SendOutPokemonPacket(slot));
            }
            if (pokemon.getState() instanceof ShoulderedState) {
                WorldHands.feel(HAND, HandFeel.POP, 1.0F);
                return;
            }
        }
        held = pokemon.getUuid();
        heldBall = pokemon.getCaughtBall().stack(1);
        heldAt = now;
        heldFrom = back == null ? beside(slot) : back.at;
        SWING.clear();
        touched = -1;
        left = -1;
        WorldHands.feel(HAND, HandFeel.POP, 1.0F);
    }

    /** The ball of this Pokemon that flies back to the panel, or null. */
    private static PartyBall comingBack(UUID pokemon) {
        for (PartyBall ball : AIR) {
            if (ball.backFrom != null && ball.pokemon.equals(pokemon)) {
                return ball;
            }
        }
        return null;
    }

    private static void refuse(int slot) {
        refused = slot;
        refusedAt = now;
        WorldHands.feel(HAND, HandFeel.CLICK, 1.0F);
    }

    /** The hand opened, or it cannot hold any more: a screen came up, it is not tracked. */
    private static void letGo() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (held == null || player == null) {
            held = null;
            return;
        }
        UUID id = held;
        held = null;
        Pokemon pokemon = party().findByUUID(id);
        WorldHand hand = WorldHands.hand(HAND).orElse(null);
        Vec3 from = hand == null ? heldFrom : ballAt(hand);
        Vec3 launch = hand == null || panel != null && panel.touched(hand.tip(), -1, WorldHands.scale()) >= 0 ? null
                : BallThrow.launch(SWING.speed());
        stillUntil = now + STILL_AFTER;
        if (pokemon == null) {
            return;
        }
        if (launch == null || !BallThrow.isReady(pokemon) || CobblemonClient.INSTANCE.getBattle() != null || BallThrow.isCarried(player)) {
            if (launch != null) {
                WorldHands.feel(HAND, HandFeel.CLICK, 1.0F);
            }
            AIR.add(PartyBall.back(id, heldBall, from, now));
            return;
        }
        from = beforeWall(player, from);
        AIR.add(thrown(player, pokemon, from, launch));
        WorldHands.feel(HAND, HandFeel.TICK, 1.0F);
        level.playLocalSound(from.x, from.y, from.z, CobblemonSounds.POKE_BALL_THROW, SoundSource.PLAYERS, 0.5F, 1.0F, false);
    }

    private static PartyBall thrown(LocalPlayer player, Pokemon pokemon, Vec3 from, Vec3 launch) {
        BallArc arc = BallArc.fly(level, from, launch);
        int target = -1;
        double hitsAt = Double.MAX_VALUE;
        for (int i = 1; i < arc.size() && target < 0; i++) {
            LivingEntity hit = hit(player, arc.point(i - 1), arc.point(i));
            if (hit != null) {
                target = hit.getId();
                hitsAt = i * BallArc.STEP;
            }
        }
        PartyBall ball = new PartyBall(pokemon.getUuid(), heldBall, from, launch, arc, now, target, hitsAt);
        ball.dud = target < 0 && BallThrow.place(level, pokemon, arc) == null;
        return ball;
    }

    /** What Cobblemon's key takes for a target too: a wild Pokemon that can battle now, or another player. */
    private static LivingEntity hit(LocalPlayer player, Vec3 from, Vec3 to) {
        double far = Cobblemon.INSTANCE.getConfig().getBattleWildMaxDistance();
        for (Entity entity : level.getEntities(player, player.getBoundingBox().inflate(BallArc.LOST + 2.0))) {
            boolean target = entity instanceof PokemonEntity wild
                    ? wild.canBattle(player) && wild.position().distanceToSqr(player.position()) <= far * far
                    : entity instanceof Player other && other.isAlive() && !other.isSpectator();
            if (target && (entity.getBoundingBox().inflate(HELP_AIM).contains(to)
                    || entity.getBoundingBox().inflate(HELP_AIM).clip(from, to).isPresent())) {
                return (LivingEntity) entity;
            }
        }
        return null;
    }

    /** One ball a frame on; true when it is done with. */
    private static boolean step(PartyBall ball, LocalPlayer player) {
        int slot = party().getPosition(ball.pokemon);
        ball.move(now, panel == null || slot < 0 ? null : panel.slot(slot));
        if (ball.backFrom != null) {
            if (ball.isBack(now)) {
                WorldHands.feel(InteractionHand.OFF_HAND, HandFeel.TICK, 1.0F);
                return true;
            }
            return false;
        }
        if (ball.isOpen(now)) {
            WorldHands.feel(HAND, HandFeel.SOFT, 0.5F);
            return true;
        }
        if (ball.target >= 0 && !ball.struck && now >= ball.hitsAt) {
            strike(ball, player);
        }
        if (!ball.told && !ball.dud && ball.target < 0 && now >= ball.landsAt() - PartyBall.OPENS) {
            ball.told = true;
            if (BallThrow.isReady(party().findByUUID(ball.pokemon))) {
                ModNetwork.sendToServer(new BallThrow.Thrown(ball.pokemon, ball.from, ball.velocity));
            }
        }
        if (ball.told && ball.out == null) {
            PokemonEntity out = comingOut(ball.pokemon, player);
            if (out != null) {
                ball.comesOut(out, now);
            }
        }
        if (ball.isLeft(now)) {
            WorldHands.feel(HAND, HandFeel.CLICK, 0.7F);
            ball.turnBack(now);
        }
        return false;
    }

    /** It hits what it was thrown at, which is Cobblemon's key pressed at that: a battle begins, or the player is asked. */
    private static void strike(PartyBall ball, LocalPlayer player) {
        ball.struck = true;
        ball.told = true;
        Vec3 way = new Vec3(ball.velocity.x, 0.0, ball.velocity.z);
        ball.arc = BallArc.fly(level, ball.arc.at(now - ball.arcAt), way.scale(-0.2).add(0.0, 2.5, 0.0));
        ball.arcAt = now;
        WorldHands.feel(HAND, HandFeel.TICK, 1.0F);
        level.playLocalSound(ball.at.x, ball.at.y, ball.at.z, CobblemonSounds.POKE_BALL_HIT, SoundSource.PLAYERS, 0.6F, 1.0F, false);
        Entity target = level.getEntity(ball.target);
        if (target instanceof PokemonEntity wild && wild.canBattle(player)) {
            CobblemonNetwork.sendToServer(new BattleChallengePacket(wild.getId(), ball.pokemon, BattleFormat.Companion.getGEN_9_SINGLES()));
            return;
        }
        ball.dud = true;
        if (target instanceof Player other) {
            CobblemonNetwork.sendToServer(new RequestPlayerInteractionsPacket(other.getUUID(), other.getId(), ball.pokemon));
        }
    }

    /** The Pokemon as Cobblemon's server just sent it out, still in its ball. */
    private static PokemonEntity comingOut(UUID pokemon, LocalPlayer player) {
        Pokemon own = party().findByUUID(pokemon);
        PokemonEntity known = own == null ? null : own.getEntity();
        if (known != null && known.getBeamMode() == 1) {
            return known;
        }
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof PokemonEntity out && out.getBeamMode() == 1 && player.getUUID().equals(out.getOwnerUUID())
                    && pokemon.equals(out.getPokemon().getUuid())) {
                return out;
            }
        }
        return null;
    }

    /** The beam of a Pokemon called back ends in the ball in the hand. */
    private static void holdBeam(LocalPlayer player, WorldHand hand) {
        RecallArmAnimationTracker.RecallAnim recall = RecallArmAnimationTracker.INSTANCE.get(player.getUUID());
        if (recall != null) {
            recall.setBeamOrigin(ballAt(hand));
        }
    }

    /** Beside a place of the panel, off its outer edge. */
    private static Vec3 beside(int slot) {
        return panel.slot(slot).subtract(panel.right().scale(PartyPanel.SLOT_WIDTH * 0.5 * panel.pixel() + BESIDE * WorldHands.scale()));
    }

    /**
     * The ball's middle in the hand's space: before the hand, and up onto its back as far as a block leaves no room there. A hand
     * that points away from the eyes would hide it behind the arm: there it rises to the arm's side the eyes are on.
     */
    private static Vec3 seat(WorldHand hand, double seconds) {
        LocalPlayer player = Minecraft.getInstance().player;
        double needs = AHEAD + IN_HAND * 0.5;
        Vec3 way = new Vec3(hand.direction()).scale(WorldHands.scale());
        Vec3 from = hand.position().subtract(way.scale(BACK));
        BlockHitResult hit = level == null || player == null ? null : level.clip(new ClipContext(from, hand.position().add(way.scale(needs)),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        double room = hit == null || hit.getType() == HitResult.Type.MISS ? needs
                : Mth.clamp(hit.getLocation().distanceTo(from) / WorldHands.scale() - BACK, 0.0, needs);
        double pushed = 1.0 - room / needs;
        double hidden = 0.0;
        WorldHead head = WorldHands.head().orElse(null);
        if (head != null) {
            Vector3f eyes = new Quaternionf(hand.rotation()).conjugate()
                    .transform(head.position().subtract(hand.position()).scale(1.0 / WorldHands.scale()).toVector3f());
            hidden = Mth.smoothstep(Mth.clamp((eyes.z / Math.max(eyes.length(), 0.01F) - HIDES_FROM) / (HIDES - HIDES_FROM), 0.0, 1.0));
            if (eyes.y * side < -OTHER_SIDE) {
                side = -side;
            }
        }
        risen = Mth.clamp(side, risen - seconds / CHANGES_SIDE, risen + seconds / CHANGES_SIDE);
        // In a block's way it is the back of the hand whatever the eyes see: the block may be on the other side.
        double up = pushed > 0.0 ? Math.max(pushed, hidden * risen) : hidden * risen;
        return new Vec3(0.0, (ARM + IN_HAND) * 0.5 * up, -AHEAD + needs * pushed);
    }

    private static Vec3 ballAt(WorldHand hand) {
        return hand.position().add(new Vec3(new Quaternionf(hand.rotation()).transform(seat.toVector3f())).scale(WorldHands.scale()));
    }

    /** A hand reached through a wall throws from before it. */
    private static Vec3 beforeWall(LocalPlayer player, Vec3 from) {
        Vec3 eyes = WorldHands.head().map(WorldHead::position).orElse(player.getEyePosition());
        BlockHitResult hit = level.clip(new ClipContext(eyes, from, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() == HitResult.Type.MISS ? from : hit.getLocation().add(eyes.subtract(from).normalize().scale(0.1));
    }

    /** The balls in the air, drawn with the world's entities, once per eye. */
    public static void drawAir(Vec3 camera, MultiBufferSource buffers) {
        drawTouched(camera, buffers);
        for (PartyBall ball : AIR) {
            PoseStack pose = new PoseStack();
            Vec3 at = ball.at.subtract(camera);
            pose.translate(at.x, at.y, at.z);
            pose.mulPose(Axis.YP.rotation((float) Mth.atan2(ball.velocity.x, ball.velocity.z)));
            pose.mulPose(Axis.XP.rotationDegrees(ball.roll(now)));
            int light = LevelRenderer.getLightColor(level, BlockPos.containing(ball.at));
            drawBall(ball.stack, ball.width(now, IN_HAND * WorldHands.scale()), light, pose, buffers);
        }
    }

    /** The ball a grip would take: the hand covers the place it is at. */
    private static void drawTouched(Vec3 camera, MultiBufferSource buffers) {
        Pokemon pokemon = held != null || touched < 0 || panel == null ? null : party().get(touched);
        if (pokemon == null || pokemon.isFainted() || isAway(pokemon.getUuid())) {
            return;
        }
        double out = Mth.clamp((now - touchedAt) / LOOKS_OUT, 0.0, 1.0);
        Vec3 place = panel.slot(touched).lerp(beside(touched), out);
        PoseStack pose = new PoseStack();
        pose.translate(place.x - camera.x, place.y - camera.y, place.z - camera.z);
        drawBall(pokemon.getCaughtBall().stack(1), IN_HAND * 0.6 * out * WorldHands.scale(),
                LevelRenderer.getLightColor(level, BlockPos.containing(place)), pose, buffers);
    }

    private static void drawBall(ItemStack ball, double width, int light, PoseStack pose, MultiBufferSource buffers) {
        float size = (float) width * ONE_WIDE;
        pose.pushPose();
        pose.scale(size, size, size);
        Minecraft.getInstance().getItemRenderer().renderStatic(ball, ItemDisplayContext.GROUND, light, OverlayTexture.NO_OVERLAY,
                pose, buffers, Minecraft.getInstance().level, 0);
        pose.popPose();
    }
}
