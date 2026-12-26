package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.HandUse;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.client.WorldHead;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.healing.VrPalm;
import com.pockyl.handson_cobblemon.held.VrGive;

/**
 * Petting with the player's own tracked hands (standing VR): an empty palm laid on a Pokemon's head strokes it, no button
 * asked, and an open hand held out calls one that is a little way off. {@link VrStroke} and {@link VrCall} tell what a hand
 * means, {@link PetPalm} what the Pokemon does under it; the rest, from the hearts to the server, is {@link Petting}'s as
 * with the use key.
 *
 * <p>One Pokemon at a time: the hand that was there first chooses it, the other may join. Out of VR, and seated without
 * tracked hands, nothing here does anything.
 */
public final class VrPetting {
    /** Pokemon are looked for this far round the palm (blocks): a head may be far out of its Pokemon's box. */
    private static final double SEARCH = 1.5;
    /** Faster than this (blocks a tick; 1.2 a second) the player walks: slower is a shuffle up to a Pokemon. */
    private static final double SHUFFLE = 0.06;
    /** The player's pace is evened out over about this long (ticks): a body that leans over moves the player a little. */
    private static final double PACE_SMOOTH = 3.0;
    /** The drawn hand comes onto the fur, and leaves it for where the real one is, in this long (ticks). */
    private static final float PLACES = 4.0F;
    /** Where on the fur it lies is evened out over about this long (ticks), the hand's own movement not. */
    private static final double PLACE_SMOOTH = 1.0;
    /**
     * The hand Vivecraft draws, a box that ends at the tracked point: half its thickness, and how far behind its end the palm
     * is (blocks at the player's size).
     */
    private static final double HALF_THICK = 0.05;
    private static final double PALM_BEHIND = 0.05;
    /** What the hand feels as it comes onto the fur, and of a slow stroke; a palm this fast (blocks a tick) feels it in full. */
    private static final float FELT_FIRST = 0.35F;
    private static final float FELT_LEAST = 0.25F;
    private static final double FELT_FULL = 0.045;
    /** How much of the feel the use key's strokes give, whose hand is not on the fur. */
    private static final float FELT_BY_KEY = 0.7F;
    /** A hand held out calls a Pokemon looked at, else the nearest within this cone ahead (cosine of 40 degrees). */
    private static final double CALLS_AHEAD = 0.766;
    /** One this near the player's feet (blocks to its box) is at the hand already. */
    private static final double AT_HAND = 0.8;

    private static final Side[] SIDES = {new Side(), new Side()};
    private static boolean active;
    /** Whether the player may pet at all now, and whether they stand or barely move; as of the last tick. */
    private static boolean allowed;
    private static boolean calm;
    private static double pace;
    private static float framedAt;

    /** One hand. */
    private static final class Side {
        private final VrStroke stroke = new VrStroke();
        private final VrCall call = new VrCall();
        /** The Pokemon it is at, as of the last tick. */
        private PokemonEntity target;
        /** This frame: the fur under it and how it moves over the Pokemon; null when it is at none. */
        private PetSpot.Fur fur;
        private Vec3 motion = Vec3.ZERO;
        /** The drawn hand from the real one, and how much of that is taken, 0 to 1. */
        private Vec3 offset = Vec3.ZERO;
        private float placed;

        private void forget() {
            stroke.reset();
            target = null;
            fur = null;
            placed = 0.0F;
        }
    }

    /** What the library is told of the hands: a grip is never petting's, but a stroking hand is no station's meanwhile. */
    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand hand) {
            return false;
        }

        @Override
        public boolean takesHand(InteractionHand hand) {
            return SIDES[hand.ordinal()].stroke.isPetting();
        }

        /**
         * A quick move of a hand that came slowly to a head it may stroke is a stroke and must not hit. A fist that comes flying
         * is not near by {@link VrStroke}, so it still strikes, as does any hand at a Pokemon that will not be petted.
         */
        @Override
        public boolean stillsSwing(InteractionHand hand) {
            Side side = SIDES[hand.ordinal()];
            return allowed && side.target != null && side.stroke.isNear() && !Petting.isRefused(side.target);
        }
    }

    private static final Use USE = new Use();

    private VrPetting() {
    }

    /** Called once from each loader's client entry point. */
    public static void register() {
        WorldHands.register(HandsOnCobblemon.id("petting"), USE);
    }

    /** Whether the VR mod must not take this hand's quick moves for blows now. */
    static boolean stillsSwing(InteractionHand hand) {
        return USE.stillsSwing(hand);
    }

    /** Whether the player with tracked hands stands or barely moves, as of the last tick: a hand carried past does nothing. */
    public static boolean isCalm() {
        return active && calm;
    }

    static VrStroke stroke(InteractionHand hand) {
        return SIDES[hand.ordinal()].stroke;
    }

    /** Whether a real hand pets this Pokemon now. */
    static boolean isPetting(PokemonEntity pokemon) {
        for (Side side : SIDES) {
            if (side.target == pokemon && side.stroke.isPetting()) {
                return true;
            }
        }
        return false;
    }

    /** The petting is over for another reason than the hand: a hand still there has to leave the head before it pets again. */
    static void stop() {
        for (Side side : SIDES) {
            side.stroke.stop();
        }
    }

    static void forget() {
        if (active) {
            active = false;
            for (Side side : SIDES) {
                side.forget();
            }
        }
    }

    /** Once a tick, before the gestures: which Pokemon each hand is at, whether it has begun to pet, whether it calls. */
    static void tick(Minecraft minecraft, LocalPlayer player) {
        if (!WorldHands.isTracking()) {
            forget();
            return;
        }
        active = true;
        float now = Petting.now(0.0F);
        allowed = minecraft.screen == null && HandsOnConfig.on(HandsOnConfig.PETTING) && Petting.mayPet(player);
        double dx = player.getX() - player.xo;
        double dz = player.getZ() - player.zo;
        pace += (Math.sqrt(dx * dx + dz * dz) - pace) * (1.0 - Math.exp(-1.0 / PACE_SMOOTH));
        calm = pace <= SHUFFLE && !player.isSprinting() && player.hurtTime == 0;
        WorldHead head = WorldHands.head().orElse(null);
        for (InteractionHand hand : InteractionHand.values()) {
            Side side = SIDES[hand.ordinal()];
            WorldHand at = head == null ? null : free(player, hand);
            choose(player, side, SIDES[1 - hand.ordinal()], at, head);
            begin(player, side);
            boolean calls = at != null && calm && !side.stroke.isNear() && Petting.of(player) == null;
            side.call.feed(calls ? pose(hand, at, head) : null, now);
            if (side.call.isCalling(now)) {
                PokemonEntity called = toCall(player, head);
                if (called != null) {
                    Petting.call(player, called, now);
                    side.call.answered();
                    WorldHands.feel(hand, HandFeel.TICK, 1.0F);
                }
            }
        }
    }

    /** The hand when it may pet or call: tracked, with nothing in it and no grip on anything. */
    private static WorldHand free(LocalPlayer player, InteractionHand hand) {
        if (!allowed || !player.getItemInHand(hand).isEmpty() || VrPokedex.isAt(hand) || VrGive.isAt(hand)
                || VrPalm.isAt(hand)) {
            return null;
        }
        return WorldHands.hand(hand).filter(at -> !at.closed()).orElse(null);
    }

    /** Which Pokemon the hand is at: the one it pets as long as it does, else the one whose fur is nearest. */
    private static void choose(LocalPlayer player, Side side, Side other, WorldHand at, WorldHead head) {
        PokemonEntity before = side.target;
        if (side.stroke.isPetting() && before != null) {
            if (before.isRemoved() || !Petting.canBePetted(before)) {
                side.stroke.stop();
                side.target = null;
            }
            return;
        }
        side.target = at == null ? null : nearest(player, at, head, other.stroke.isPetting() ? other.target : null);
        if (side.target != before) {
            side.stroke.reset();
        }
    }

    private static PokemonEntity nearest(LocalPlayer player, WorldHand at, WorldHead head, PokemonEntity only) {
        Vec3 palm = palm(at);
        PokemonEntity nearest = null;
        double least = VrStroke.NEAR;
        for (PokemonEntity pokemon : player.level().getEntitiesOfClass(PokemonEntity.class, new AABB(palm, palm).inflate(SEARCH))) {
            if (only != null && pokemon != only || !Petting.canBePetted(pokemon) || !Petting.isAllowed(pokemon)
                    || Petting.isRefused(pokemon)) {
                continue;
            }
            double above = PetSpot.furAt(pokemon, player, palm, Vec3.ZERO, 1.0F).above();
            if (above < least) {
                nearest = pokemon;
                least = above;
            }
        }
        // Not through a wall, where a real arm goes without noticing.
        return nearest == null || blocked(player, head.position(), palm) ? null : nearest;
    }

    /** Whether a wall is between the two. */
    public static boolean blocked(LocalPlayer player, Vec3 from, Vec3 to) {
        return player.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player)).getType()
                != HitResult.Type.MISS;
    }

    private static void begin(LocalPlayer player, Side side) {
        PetSpot.Fur fur = side.fur;
        if (!side.stroke.isPetting() || side.target == null || fur == null || Petting.isRefused(side.target)) {
            return;
        }
        PetGesture gesture = Petting.of(player);
        if (gesture == null || !gesture.isByPalm() || !gesture.isReaching() || gesture.targetId != side.target.getId()) {
            Petting.byHand(player, side.target, fur.onHead() ? PetSpot.head(player)
                    : PetSpot.side(side.target, player, player.getEyePosition(), fur.at(), 1.0F));
        }
    }

    /** Before every frame is drawn: the hands on the fur as they are now, what they feel, and where they are drawn. */
    public static void frame(Minecraft minecraft) {
        if (!active) {
            return;
        }
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !WorldHands.isTracking()) {
            forget();
            return;
        }
        float partialTick = minecraft.getTimer().getGameTimeDeltaPartialTick(true);
        float now = Petting.now(partialTick);
        float passed = Mth.clamp(now - framedAt, 0.0F, 5.0F);
        framedAt = now;
        for (InteractionHand hand : InteractionHand.values()) {
            touch(player, hand, SIDES[hand.ordinal()], now, partialTick);
        }
        PetGesture gesture = Petting.of(player);
        PetFrame frame = null;
        if (gesture != null && gesture.isByPalm() && gesture.isReaching()
                && minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon) {
            gesture.palm.feed(together(pokemon, partialTick), passed);
            frame = PetFrame.of(gesture, pokemon, player, now, partialTick);
        }
        for (InteractionHand hand : InteractionHand.values()) {
            place(hand, SIDES[hand.ordinal()], frame, passed);
        }
    }

    private static void touch(LocalPlayer player, InteractionHand hand, Side side, float now, float partialTick) {
        WorldHand at = side.target == null || side.target.isRemoved() ? null : free(player, hand);
        VrStroke.Palm palm = null;
        side.fur = null;
        if (at != null) {
            PokemonEntity pokemon = side.target;
            side.motion = at.velocity().subtract(pokemon.getX() - pokemon.xo, pokemon.getY() - pokemon.yo, pokemon.getZ() - pokemon.zo);
            side.fur = PetSpot.furAt(pokemon, player, palm(at), side.motion, partialTick);
            palm = new VrStroke.Palm(side.fur.above(), side.fur.motion(), side.fur.size());
        }
        boolean wasOn = side.stroke.isOn();
        side.stroke.feed(palm, calm, now);
        if (side.stroke.isOn() && !wasOn) {
            WorldHands.feel(hand, HandFeel.SOFT, FELT_FIRST);
        } else if (side.stroke.isOn() && side.stroke.state() == VrStroke.State.STROKING) {
            float full = (float) Math.min(side.stroke.speed() / FELT_FULL, 1.0);
            WorldHands.feel(hand, HandFeel.SOFT, Mth.lerp(full, FELT_LEAST, 1.0F));
        }
    }

    /** The hands on this Pokemon's fur as one: two hands move it as their middle does. Null while none is on it. */
    private static PetPalm.Touch together(PokemonEntity pokemon, float partialTick) {
        PetPalm.Touch together = null;
        for (Side side : SIDES) {
            PetSpot.Fur fur = side.fur;
            if (side.target != pokemon || fur == null || !side.stroke.isPetting() || !side.stroke.isOn()) {
                continue;
            }
            if (together == null) {
                together = new PetPalm.Touch(side.motion, side.stroke.speed(), fur.side(), fur.above(), fur.size(),
                        fur.at().subtract(pokemon.getPosition(partialTick)), fur.normal());
            } else {
                together = new PetPalm.Touch(together.motion().lerp(side.motion, 0.5),
                        Math.max(together.speed(), side.stroke.speed()), together.side().lerp(fur.side(), 0.5),
                        Math.min(together.above(), fur.above()), fur.size(), together.fur(), together.normal());
            }
        }
        return together;
    }

    /** The drawn hand lies on the fur as the Pokemon is drawn this frame, wherever over or in the head the real one is. */
    private static void place(InteractionHand hand, Side side, PetFrame frame, float passed) {
        WorldHand at = side.placed > 0.0F || frame != null ? WorldHands.hand(hand).orElse(null) : null;
        if (at == null) {
            side.placed = 0.0F;
            return;
        }
        boolean rests = frame != null && side.fur != null && side.stroke.isPetting() && side.stroke.isOn();
        if (rests) {
            Vec3 fur = frame.drawn(side.fur.at());
            Vec3 normal = frame.drawn(side.fur.at().add(side.fur.normal())).subtract(fur).normalize();
            Vec3 offset = restingOn(at, fur, normal).subtract(at.position());
            side.offset = side.placed <= 0.0F ? offset : side.offset.lerp(offset, 1.0 - Math.exp(-passed / PLACE_SMOOTH));
        }
        side.placed = Mth.clamp(side.placed + (rests ? passed : -passed) / PLACES, 0.0F, 1.0F);
        if (side.placed > 0.0F) {
            WorldHands.placeHand(hand, at.position().add(side.offset.scale(PetGesture.smootherstep(side.placed))));
        }
    }

    private static Vec3 axis(WorldHand at, float x, float y, float z) {
        return new Vec3(new Quaternionf(at.rotation()).transform(new Vector3f(x, y, z)));
    }

    /** The middle of the palm: a little behind the tracked point, where the drawn hand ends. */
    private static Vec3 palm(WorldHand at) {
        return at.position().add(axis(at, 0.0F, 0.0F, 1.0F).scale(PALM_BEHIND * WorldHands.scale()));
    }

    /** Where the tracked point is when the drawn hand, turned as it is, lies with its palm on this fur and not in it. */
    private static Vec3 restingOn(WorldHand at, Vec3 fur, Vec3 normal) {
        Vec3 ahead = axis(at, 0.0F, 0.0F, -1.0F);
        double thick = HALF_THICK * (Math.abs(axis(at, 1.0F, 0.0F, 0.0F).dot(normal)) + Math.abs(axis(at, 0.0F, 1.0F, 0.0F).dot(normal)));
        double tip = PALM_BEHIND * Math.max(0.0, -ahead.dot(normal));
        return fur.add(normal.scale((thick + tip) * WorldHands.scale())).add(ahead.scale(PALM_BEHIND * WorldHands.scale()));
    }

    /** The strokes of the use key, felt in the main hand: in VR no arm is seen making them. */
    static void feelKey(PetGesture gesture, float now) {
        if (WorldHands.isTracking() && gesture.isReaching() && gesture.contact(now) > 0.5F) {
            WorldHands.feel(InteractionHand.MAIN_HAND, HandFeel.SOFT, FELT_BY_KEY * PetGesture.press(gesture.strokes(now)));
        }
    }

    /** The hand as seen from the head: how it is held out, whatever way the player looks up or down. */
    private static VrCall.Pose pose(InteractionHand hand, WorldHand at, WorldHead head) {
        Vec3 ahead = ahead(head);
        Vec3 right = new Vec3(-ahead.z, 0.0, ahead.x);
        double scale = Math.max(WorldHands.scale(), 1.0E-3F);
        Vec3 from = at.position().subtract(head.position()).scale(1.0 / scale);
        // A controller held upright has the thumb on top and the palm to the inside; the open hand turns it outwards.
        Vec3 inside = axis(at, isRight(hand, at, head, right) ? -1.0F : 1.0F, 0.0F, 0.0F);
        double palmUp = Math.max(inside.y, -axis(at, 0.0F, 1.0F, 0.0F).y);
        return new VrCall.Pose(new Vec3(from.dot(right), from.y, from.dot(ahead)), palmUp, at.direction().y,
                at.velocity().length() / scale);
    }

    /** Where the player is turned to, level; looking straight down it is where the top of the head points. */
    private static Vec3 ahead(WorldHead head) {
        Vec3 ahead = head.forward().add(head.up().scale(-head.forward().y));
        ahead = new Vec3(ahead.x, 0.0, ahead.z);
        return ahead.lengthSqr() < 1.0E-6 ? new Vec3(0.0, 0.0, 1.0) : ahead.normalize();
    }

    /** Whether it is the player's right hand: which of the two holds the hotbar's item is the VR mod's own setting. */
    private static boolean isRight(InteractionHand hand, WorldHand at, WorldHead head, Vec3 right) {
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Vec3 from = WorldHands.hand(other).map(WorldHand::position).orElse(head.position());
        return at.position().subtract(from).dot(right) >= 0.0;
    }

    /**
     * The Pokemon a hand held out calls: within the use key's range of the eyes the one looked at, else the nearest one
     * ahead; one that may be called, was not called just now and is not at the hand already.
     */
    private static PokemonEntity toCall(LocalPlayer player, WorldHead head) {
        Vec3 eye = head.position();
        Vec3 ahead = ahead(head);
        double range = player.entityInteractionRange();
        PokemonEntity best = null;
        double least = Double.MAX_VALUE;
        for (PokemonEntity pokemon : player.level().getEntitiesOfClass(PokemonEntity.class, new AABB(eye, eye).inflate(range))) {
            AABB box = pokemon.getBoundingBox();
            double far = Math.sqrt(box.distanceToSqr(eye));
            if (far > range || Math.sqrt(box.distanceToSqr(player.position())) < AT_HAND || !Petting.canBePetted(pokemon)
                    || !Petting.isAllowed(pokemon) || !Petting.mayCall(player, pokemon) || Petting.isRefused(pokemon) || Petting.isCalled(pokemon)) {
                continue;
            }
            Vec3 to = box.getCenter().subtract(eye);
            boolean lookedAt = Petting.looksAt(eye, head.forward(), box);
            if (!lookedAt && new Vec3(to.x, 0.0, to.z).normalize().dot(ahead) < CALLS_AHEAD) {
                continue;
            }
            double order = lookedAt ? far : far + range;
            if (order < least && !blocked(player, eye, pokemon.getEyePosition())) {
                best = pokemon;
                least = order;
            }
        }
        return best;
    }
}
