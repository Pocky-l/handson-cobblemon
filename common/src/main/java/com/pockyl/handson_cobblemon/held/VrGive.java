package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.HandUse;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.client.WorldHead;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.healing.VrPalm;
import com.pockyl.handson_cobblemon.party.VrParty;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.touch.PetSkin;
import com.pockyl.handson_cobblemon.touch.VrPetting;

/**
 * Giving with the player's own tracked hands (standing VR), no button asked: a treat or a bottle held to the mouth of one's
 * own Pokemon, a spray to its body, a powder tilted over it, a stone or TM pressed onto it. {@link VrOffer} tells when a thing is
 * held out; it then goes the way of the use key, the same packet with the same hand, so what it costs and whether the Pokemon
 * takes it is Cobblemon's. {@link FeedReach} names the Pokemon to the server first.
 *
 * <p>From there the gesture is {@link Feeding}'s, at the item in the real hand ({@link #goesOn}): it waits while the hand is
 * away, and after {@link #WAITS} the Pokemon has had it. Seated, and out of VR, nothing here does anything.
 */
public final class VrGive {
    /** Pokemon are looked for this far round the item (blocks): a mouth may be far out of its Pokemon's box. */
    private static final double SEARCH = 1.5;
    /** The thing is looked at: within this of the middle of the view (cosine of 60 degrees). A hanging hand is not. */
    private static final double LOOKED_AT = 0.5;
    /** Half given, the hand away: so long (ticks) the rest waits for it. */
    static final float WAITS = 30.0F;
    /** A powder pours when its packet leans over so far (degrees), or after so long (ticks) at its place without. */
    static final double POURS_AT = 50.0;
    static final float POURS_ANYWAY = 20.0F;
    /** A powder is over the Pokemon up to this far above its crown (blocks). */
    private static final double OVER_CROWN = 0.35;
    /** The middle of a pressed thing is this much farther from the skin than its face (blocks). */
    private static final double THICK = 0.04;
    /** A use of a thing that asks for a move first brings Cobblemon's screen within this (ticks); a key means the same use till then. */
    private static final float ASKS = 10.0F;
    /** What the hand feels: at the Pokemon, a bite or a puff, what is taken in, a refusal. */
    private static final float FELT_TOUCH = 0.5F;
    private static final float FELT_BITE = 1.0F;

    private static final Side[] SIDES = {new Side(), new Side()};
    private static boolean active;
    private static boolean allowed;
    /** Set while the use of a thing held out is sent. */
    private static PokemonEntity giving;

    /** One hand. */
    private static final class Side {
        private final VrOffer offer = new VrOffer();
        /** The Pokemon it is at, or has given to and not left yet. */
        private PokemonEntity target;
        /** Where a stone or TM is at its body, from the Pokemon's feet. */
        private PetSkin skin;
        /** When a powder last leaned over at its place. */
        private float leanedAt;
        /** The Pokemon it was held to when a move was asked for first, and since when. */
        private int askedFor = -1;
        private float askedAt;
        /** A use key pressed during a giving is still down: it means nothing until it is let go. */
        private boolean keyTaken;
        private int slot;
        /** It was at Cobblemon's wheel or a screen, or gave: it has to be seen at no Pokemon before it gives to one it comes to. */
        private boolean leavesFirst;

        private void forget() {
            offer.reset();
            target = null;
            skin = null;
            askedFor = -1;
            keyTaken = false;
            leavesFirst = false;
        }
    }

    /** What the library is told of the hands. A grip is never this one's. */
    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand hand) {
            return false;
        }

        /** While it gives, no station sees the hand. */
        @Override
        public boolean takesHand(InteractionHand hand) {
            return gives(hand);
        }

        /** Shaking a powder out or pulling back is no blow. */
        @Override
        public boolean stillsSwing(InteractionHand hand) {
            return gives(hand) || isOffering(hand);
        }

        /** A treat for the Pokemon does not go into the player's own mouth when their face is as near. */
        @Override
        public boolean stillsUse(InteractionHand hand) {
            return gives(hand) || isOffering(hand);
        }
    }

    private VrGive() {
    }

    /** Called once from each loader's client entry point. */
    public static void register() {
        WorldHands.register(HandsOnCobblemon.id("giving"), new Use());
        WorldHands.registerLook(HandsOnCobblemon.id("giving"), new VrGiveLook());
    }

    private static boolean isOffering(InteractionHand hand) {
        Side side = SIDES[hand.ordinal()];
        return allowed && side.target != null && side.offer.isNear();
    }

    /** The giving this real hand is at, or null. */
    static FeedGesture gesture(InteractionHand hand) {
        FeedGesture gesture = active ? Feeding.local() : null;
        return gesture != null && gesture.real && gesture.hand == hand ? gesture : null;
    }

    private static boolean gives(InteractionHand hand) {
        return gesture(hand) != null;
    }

    /** Whether this hand gives, or has given and not left the Pokemon yet: it does not pet it by staying there. */
    public static boolean isAt(InteractionHand hand) {
        return active && (gives(hand) || SIDES[hand.ordinal()].target != null && SIDES[hand.ordinal()].offer.isSpent());
    }

    /** The Pokemon the use being sent is held to, or null when it is a key's. */
    static PokemonEntity giving() {
        return giving;
    }

    /** Whether a use on this Pokemon, by whatever way it began, is seen at the real hand: the thing in it is at its place there. */
    static boolean isHeldTo(InteractionHand hand, PokemonEntity pokemon, FeedItems.Gesture kind) {
        Side side = SIDES[hand.ordinal()];
        // An item to hold is picked on Cobblemon's wheel, which may still be open: the hand is asked for as it is drawn.
        return active && (giving == pokemon || side.askedFor == pokemon.getId() || side.target == pokemon && side.offer.isAt()
                || kind == FeedItems.Gesture.HOLD && WorldHands.drawnHand(hand).isPresent());
    }

    /** A gesture of the local player's own hand began: one thing for one gesture, so the hand has to leave before the next. */
    static void began(FeedGesture gesture, PokemonEntity pokemon) {
        if (!active) {
            return;
        }
        Side side = SIDES[gesture.hand.ordinal()];
        side.offer.spend();
        side.leavesFirst = true;
        if (gesture.real) {
            gesture.byRealHand(giving != null || side.askedFor == pokemon.getId());
            side.target = pokemon;
            side.askedFor = -1;
            side.slot = slot();
            gesture.pressedAt = gesture.kind.pressed() ? side.skin : null;
            follow(gesture);
        }
    }

    /**
     * Whether a use the player's key or trigger asks of this hand is taken by the giving going on: it was begun by holding the
     * thing out, and somebody who presses the key as well means the same one. Until the key is let go.
     */
    public static boolean takesUse(InteractionHand hand) {
        if (!active || giving != null) {
            return false;
        }
        Side side = SIDES[hand.ordinal()];
        FeedGesture gesture = gesture(hand);
        if (gesture != null && gesture.offered && !isPutAway(gesture) || side.askedFor >= 0 && Feeding.now(0.0F) - side.askedAt < ASKS) {
            side.keyTaken = true;
        }
        return side.keyTaken;
    }

    private static int slot() {
        LocalPlayer player = Minecraft.getInstance().player;
        return player == null ? -1 : player.getInventory().selected;
    }

    static void forget() {
        if (active) {
            active = false;
            for (Side side : SIDES) {
                side.forget();
            }
        }
    }

    /** Once a tick, before the gestures: what each hand holds out, to whom, and whether it is given now. */
    static void tick(Minecraft minecraft, LocalPlayer player, float now) {
        if (!WorldHands.isTracking()) {
            forget();
            return;
        }
        active = true;
        allowed = minecraft.screen == null && !DiegesisClient.isFocused() && player.isAlive() && !player.isSpectator()
                && Feeding.mayFeed();
        WorldHead head = WorldHands.head().orElse(null);
        for (InteractionHand hand : InteractionHand.values()) {
            Side side = SIDES[hand.ordinal()];
            if (side.keyTaken && !minecraft.options.keyUse.isDown()) {
                side.keyTaken = false;
            }
            if (side.askedFor >= 0 && Feeding.sinceMoveScreen(side.askedAt) > Feeding.AFTER_MOVE_SCREEN) {
                side.askedFor = -1;
            }
            // The key, not the player's pose: who only bends down to a small Pokemon sneaks in VR too.
            boolean asksWheel = minecraft.options.keyShift.isDown();
            if (asksWheel || minecraft.screen != null) {
                // Cobblemon's wheel is asked for or open: the hand is there for that, and gives only after it has been away.
                side.leavesFirst = true;
                side.offer.spend();
            }
            offer(player, hand, side, head, !asksWheel, now);
            if (side.offer.isTouch()) {
                WorldHands.feel(hand, HandFeel.SOFT, FELT_TOUCH);
            }
            if (side.offer.isHeldOut() && Feeding.local() == null) {
                give(minecraft, player, hand, side, now);
            }
        }
    }

    /** Feeds the hand's recogniser: how far what it holds is from its place on the Pokemon it is at. */
    private static void offer(LocalPlayer player, InteractionHand hand, Side side, WorldHead head, boolean mayGive, float now) {
        WorldHand at = WorldHands.hand(hand).filter(free -> !free.closed()).orElse(null);
        FeedGesture gesture = gesture(hand);
        ItemStack held = player.getItemInHand(hand);
        ItemStack stack = gesture != null ? gesture.stack : held;
        FeedItems.Gesture kind = gesture != null ? gesture.kind : FeedItems.gesture(stack);
        if (at == null || head == null) {
            side.offer.feed(null, false, now);
            return;
        }
        VrItem item = VrItem.of(at, stack);
        if (gesture == null && side.offer.isSpent() && side.target != null && !side.target.isRemoved()) {
            // It gave here: whatever it holds now, it has to be away from the same place first.
            side.offer.feed(thing(player, side, at, kind == null ? FeedItems.Gesture.PALM : kind, item), false, now);
            if (side.offer.isSpent()) {
                return;
            }
        }
        if (gesture == null) {
            PokemonEntity before = side.target;
            side.target = kind == null || !allowed ? null : nearest(player, side, at, kind, item);
            if (side.target != before) {
                side.offer.reset();
                side.leanedAt = now;
            }
            if (side.target == null) {
                side.leavesFirst = false;
            } else if (side.leavesFirst && side.target != before) {
                side.offer.spend();
            }
        }
        if (side.target == null) {
            side.offer.feed(null, false, now);
            return;
        }
        boolean may = mayGive && gesture == null && allowed && Feeding.local() == null && !VrPokedex.isAt(hand) && !VrPalm.isAt(hand) && !VrParty.isAt(hand)
                && VrPetting.isCalm()
                && FeedItems.isGivenByHand(held, hand) && isLookedAt(head, item.at())
                && !VrPetting.blocked(player, head.position(), at.position());
        side.offer.feed(thing(player, side, at, kind, item), may, now);
        if (gesture != null) {
            // Wherever the hand went meanwhile: one thing for one gesture.
            side.offer.spend();
        }
        if (!side.offer.isAt() || item.leans() >= POURS_AT) {
            side.leanedAt = now;
        }
    }

    private static VrOffer.Thing thing(LocalPlayer player, Side side, WorldHand at, FeedItems.Gesture kind, VrItem item) {
        PokemonEntity pokemon = side.target;
        FeedSpot.Spot spot = FeedSpot.of(pokemon, player, 1.0F);
        if (kind.pressed()) {
            PetSkin skin = PetSkin.near(pokemon, item.at(), 1.0F);
            side.skin = new PetSkin(skin.over(), skin.at().subtract(pokemon.position()), skin.normal());
        }
        Vec3 past = at.velocity().subtract(pokemon.getX() - pokemon.xo, pokemon.getY() - pokemon.yo, pokemon.getZ() - pokemon.zo);
        return new VrOffer.Thing(away(kind, item, pokemon, spot), past.length(), spot.head());
    }

    /** How far the thing is from where the Pokemon is given it (blocks). */
    private static double away(FeedItems.Gesture kind, VrItem item, PokemonEntity pokemon, FeedSpot.Spot spot) {
        return switch (kind) {
            case PALM, BITTER -> item.at().distanceTo(spot.mouth());
            case DRINK -> Math.min(item.end().distanceTo(spot.mouth()), item.at().distanceTo(spot.mouth()));
            case SPRAY -> Math.min(PetSkin.near(pokemon, item.end(), 1.0F).over(), PetSkin.near(pokemon, item.at(), 1.0F).over());
            case SPRINKLE -> {
                Vec3 crown = spot.crown();
                Vec3 over = new Vec3(crown.x, Mth.clamp(item.at().y, crown.y, crown.y + OVER_CROWN), crown.z);
                yield Math.min(item.at().distanceTo(over) - spot.head() * 0.5, PetSkin.near(pokemon, item.at(), 1.0F).over());
            }
            case PRESS, TEACH -> PetSkin.near(pokemon, item.at(), 1.0F).over() + THICK;
            case HOLD -> Double.MAX_VALUE;
        };
    }

    /** One's own Pokemon that is nearest to the thing where it would be given it. */
    private static PokemonEntity nearest(LocalPlayer player, Side side, WorldHand at, FeedItems.Gesture kind, VrItem item) {
        PokemonEntity nearest = null;
        double least = VrOffer.NEAR;
        AABB around = new AABB(item.at(), item.at()).inflate(SEARCH);
        for (PokemonEntity pokemon : player.level().getEntitiesOfClass(PokemonEntity.class, around)) {
            if (!FeedReach.mayTake(pokemon, player)) {
                continue;
            }
            double away = away(kind, item, pokemon, FeedSpot.of(pokemon, player, 1.0F));
            if (away < least) {
                nearest = pokemon;
                least = away;
            }
        }
        return nearest;
    }

    private static boolean isLookedAt(WorldHead head, Vec3 at) {
        Vec3 to = at.subtract(head.position());
        return to.lengthSqr() < 1.0E-4 || to.normalize().dot(head.forward()) >= LOOKED_AT;
    }

    /** Held out long enough: used as the use key would, on the Pokemon it is held to. A powder first leans over, for a second. */
    private static void give(Minecraft minecraft, LocalPlayer player, InteractionHand hand, Side side, float now) {
        ItemStack stack = player.getItemInHand(hand);
        if (minecraft.gameMode == null || FeedItems.gesture(stack) == FeedItems.Gesture.SPRINKLE && !pours(side, now)) {
            return;
        }
        PokemonEntity pokemon = side.target;
        // A player who bends down to a small Pokemon sneaks in VR without meaning it; to Cobblemon that is another use.
        boolean sneaks = player.input.shiftKeyDown;
        player.input.shiftKeyDown = FeedReach.sneaksFor(stack);
        giving = pokemon;
        try {
            if (FeedItems.givenOnEntity(stack)) {
                minecraft.gameMode.interact(player, pokemon, hand);
                if (sneaks) {
                    // The click told the server that the player does not sneak.
                    player.connection.send(new ServerboundPlayerCommandPacket(player,
                            ServerboundPlayerCommandPacket.Action.PRESS_SHIFT_KEY));
                }
            } else {
                if (FeedItems.givenAfterMoveScreen(stack)) {
                    side.askedFor = pokemon.getId();
                    side.askedAt = now;
                }
                ModNetwork.sendToServer(new FeedReach.At(pokemon.getId(), hand == InteractionHand.OFF_HAND));
                minecraft.gameMode.useItem(player, hand);
            }
        } finally {
            giving = null;
            player.input.shiftKeyDown = sneaks;
        }
        side.offer.spend();
    }

    /** Whether the powder comes out of the packet: it leans over, or was held there upright long enough. */
    private static boolean pours(Side side, float now) {
        return now - side.leanedAt < 1.0F || now - side.leanedAt >= POURS_ANYWAY;
    }

    /**
     * Once a tick for a giving by the real hand, {@code now} the game's time: whether its time goes on. It stands still while the
     * thing is not at its place; the first tick back plays nothing yet. When the hand stays away the Pokemon has had it.
     */
    static boolean goesOn(FeedGesture gesture, float now) {
        FeedClock clock = gesture.clock();
        follow(gesture);
        if (!clock.isStopped()) {
            return true;
        }
        if (isThere(gesture, now)) {
            clock.goOn(now);
        } else if (clock.stoppedFor(now) >= WAITS) {
            clock.goOn(now);
            gesture.finish(gesture.time(now));
        }
        return false;
    }

    /** After a tick was played: the time stands still from here if the hand has left with what is not eaten yet. */
    static void waitForHand(FeedGesture gesture, float now) {
        if (gesture.needsHand(gesture.time(now)) && !isThere(gesture, now)) {
            gesture.clock().stop(now);
        }
    }

    private static boolean isThere(FeedGesture gesture, float now) {
        Side side = SIDES[gesture.hand.ordinal()];
        return side.offer.isAt() && !isPutAway(gesture) && (gesture.kind != FeedItems.Gesture.SPRINKLE || pours(side, now));
    }

    /** The player took another thing into that hand. */
    static boolean isPutAway(FeedGesture gesture) {
        return gesture.hand == InteractionHand.MAIN_HAND && SIDES[gesture.hand.ordinal()].slot != slot();
    }

    /** Where the thing is now, in the hand as it is drawn; where it was last when the hand is not tracked. */
    static void follow(FeedGesture gesture) {
        WorldHand at = WorldHands.drawnHand(gesture.hand).orElse(null);
        if (at == null) {
            return;
        }
        gesture.item = VrItem.of(at, gesture.stack.isEmpty() ? gesture.returned : gesture.stack);
        if (gesture.kind.pressed() && !gesture.isSinking(gesture.time(Feeding.now(0.0F)))) {
            gesture.pressedAs = gesture.item;
            Side side = SIDES[gesture.hand.ordinal()];
            if (side.offer.isAt() && side.skin != null) {
                gesture.pressedAt = side.skin;
            }
        }
    }

    static void feel(FeedGesture gesture, HandFeel feel) {
        if (gesture.local && gesture.real) {
            WorldHands.feel(gesture.hand, feel, FELT_BITE);
        }
    }
}
