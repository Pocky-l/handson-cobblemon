package com.pockyl.handson_cobblemon.gametest;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.authlib.GameProfile;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.held.FeedClock;
import com.pockyl.handson_cobblemon.held.FeedItems;
import com.pockyl.handson_cobblemon.held.FeedReach;
import com.pockyl.handson_cobblemon.held.VrOffer;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Giving with tracked hands (VR): when a thing held to a Pokemon is given and when it only comes by, one thing for one gesture,
 * and the server's part: the use goes to the Pokemon the hand is at, whatever the player looks at, and to nobody else's.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RealGivingGameTests {
    /** A head of 0.2 blocks from crown to face: Pikachu's size. */
    private static final double SIZE = 0.2;

    private RealGivingGameTests() {
    }

    /** How far the thing is from the mouth (blocks) at a tick. */
    @FunctionalInterface
    private interface Way {
        double at(int tick);
    }

    /** One hand with a thing in it, fed tick by tick as the game does it; what is held out is given at once. */
    private static final class Hand {
        private final VrOffer offer = new VrOffer();
        private float time = 100.0F;
        private int given;
        private int givenAt;
        private int touches;

        private void go(int ticks, boolean may, double aside, Way way) {
            for (int t = 1; t <= ticks; t++) {
                double along = way.at(t) - way.at(t - 1);
                offer.feed(new VrOffer.Thing(way.at(t), Math.sqrt(along * along + aside * aside), SIZE), may, ++time);
                touches += offer.isTouch() ? 1 : 0;
                if (offer.isHeldOut()) {
                    given++;
                    givenAt = t;
                    offer.spend();
                }
            }
        }
    }

    /** To the mouth from half a block in 14 ticks, then still there but for a hand's tremble. */
    private static double toMouth(int tick) {
        return Math.max(0.5 - 0.03 * tick, 0.06 + 0.004 * Math.sin(tick * 1.7));
    }

    @GameTest(template = "empty")
    public static void heldToTheMouthGivesOnce(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.go(80, true, 0.0, RealGivingGameTests::toMouth);
        helper.assertTrue(hand.given == 1, "held out it is given once, however long it stays: " + hand.given);
        helper.assertTrue(hand.givenAt >= 14 && hand.givenAt <= 22, "a quarter of a second after it came, at " + hand.givenAt);
        helper.assertTrue(hand.touches == 1, "the hand feels it come once, " + hand.touches);
        hand.go(10, true, 0.0, t -> 0.06 + 0.015 * t);
        hand.go(20, true, 0.0, t -> 0.21 - Math.min(0.15, 0.015 * t));
        helper.assertTrue(hand.given == 1, "a little back and in again is the same gesture, " + hand.given);
        hand.go(12, true, 0.0, t -> 0.06 + 0.03 * t);
        hand.go(30, true, 0.0, t -> 0.42 - Math.min(0.36, 0.03 * t));
        helper.assertTrue(hand.given == 2, "away and back it gives the next, " + hand.given);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void passingByGivesNothing(GameTestHelper helper) {
        Hand waved = new Hand();
        // Past the mouth at two and a half blocks a second, five times.
        waved.go(100, true, 0.0, t -> Math.abs(1.0 - (t % 20) * 0.125));
        helper.assertTrue(waved.given == 0, "waved past it gives nothing, " + waved.given);
        Hand carried = new Hand();
        // Slowly carried along the face, not faster than a stroke may begin to be, never still.
        carried.go(100, true, 0.06, t -> 0.08);
        helper.assertTrue(carried.given == 0, "drawn along the mouth it gives nothing, " + carried.given);
        Hand walking = new Hand();
        // The player walks, looks elsewhere or has the wrong thing in the hand.
        walking.go(100, false, 0.0, RealGivingGameTests::toMouth);
        helper.assertTrue(walking.given == 0 && walking.touches == 0, "one who may not gives nothing, " + walking.given);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void keyAndHandGiveOneThing(GameTestHelper helper) {
        Hand hand = new Hand();
        hand.go(12, true, 0.0, RealGivingGameTests::toMouth);
        // The key was quicker than the quarter of a second: the hand has given with it.
        hand.offer.spend();
        hand.go(60, true, 0.0, t -> 0.06);
        helper.assertTrue(hand.given == 0, "after the key the hand has to leave first, " + hand.given);
        hand.offer.feed(null, false, ++hand.time);
        hand.go(20, true, 0.0, t -> 0.06);
        helper.assertTrue(hand.given == 0, "a hand not tracked for a moment has not been away, " + hand.given);
        helper.succeed();
    }

    /** The hand goes off half way: what was played is not played again, and nothing is left out. */
    @GameTest(template = "empty")
    public static void givingWaitsForTheHand(GameTestHelper helper) {
        FeedClock clock = new FeedClock();
        StringBuilder played = new StringBuilder();
        for (int now = 0; now < 30; now++) {
            if (clock.isStopped()) {
                helper.assertTrue(clock.at(now + 0.5F) == 5.0F, "nothing moves meanwhile, " + clock.at(now + 0.5F));
                if (now == 20) {
                    helper.assertTrue(clock.stoppedFor(now) == 15.0F, "away for 15 ticks, " + clock.stoppedFor(now));
                    clock.goOn(now);
                }
                continue;
            }
            played.append((int) clock.at(now)).append(' ');
            if (now == 5) {
                clock.stop(now);
            }
        }
        helper.assertTrue("0 1 2 3 4 5 6 7 8 9 10 11 12 13 14 ".contentEquals(played), "every tick once: " + played);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void givenByHandIsWhatCobblemonTakes(GameTestHelper helper) {
        for (String id : new String[] {"oran_berry", "leppa_berry", "potion", "ether", "heal_powder", "health_feather"}) {
            helper.assertTrue(FeedItems.isGivenByHand(stack(id), InteractionHand.OFF_HAND), id + " is given with either hand");
        }
        helper.assertTrue(FeedItems.isGivenByHand(stack("fire_stone"), InteractionHand.MAIN_HAND), "a stone with the main hand");
        helper.assertFalse(FeedItems.isGivenByHand(stack("fire_stone"), InteractionHand.OFF_HAND), "Cobblemon takes no stone from the off hand");
        for (String id : new String[] {"poke_ball", "revive", "leftovers", "poke_puff"}) {
            ItemStack stack = stack(id);
            helper.assertTrue(stack.isEmpty() || !FeedItems.isGivenByHand(stack, InteractionHand.MAIN_HAND), id + " is not given by holding it out");
        }
        helper.succeed();
    }

    /** A player with a hurt Pokemon of their own at one side, and another before the eyes. */
    private static final class Place {
        private final ServerPlayer player;
        private final PokemonEntity held;
        private final PokemonEntity seen;
        private final Vec3 stand;

        private Place(GameTestHelper helper, String name) {
            player = FakePlayerFactory.get(helper.getLevel(),
                    new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
            stand = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
            player.moveTo(stand.x, stand.y, stand.z, 0.0F, 0.0F);
            seen = pokemon(helper, stand.add(0.0, 0.0, 0.7));
            held = pokemon(helper, stand.add(-1.3, 0.0, 0.0));
            // Looking straight at the one in front, which is nearer too.
            player.lookAt(EntityAnchorArgument.Anchor.EYES, seen.getBoundingBox().getCenter());
            seen.setOwnerUUID(player.getUUID());
            held.setOwnerUUID(player.getUUID());
            player.setItemInHand(InteractionHand.MAIN_HAND, stack("potion").copyWithCount(5));
        }

        private static PokemonEntity pokemon(GameTestHelper helper, Vec3 at) {
            PokemonEntity pokemon = PokemonProperties.Companion.parse("pikachu level=20").createEntity(helper.getLevel());
            pokemon.setNoAi(true);
            pokemon.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
            helper.getLevel().addFreshEntity(pokemon);
            pokemon.getPokemon().setCurrentHealth(1);
            return pokemon;
        }

        private InteractionResult use() {
            ItemStack stack = player.getMainHandItem();
            return FeedReach.use(player, stack, InteractionHand.MAIN_HAND,
                    () -> player.gameMode.useItem(player, player.level(), stack, InteractionHand.MAIN_HAND));
        }

        private void name(PokemonEntity pokemon) {
            FeedReach.onAt(new FeedReach.At(pokemon.getId(), false), player);
        }

        private boolean healed(PokemonEntity pokemon) {
            return pokemon.getPokemon().getCurrentHealth() > 1;
        }

        private int left() {
            return player.getMainHandItem().getCount();
        }

        private void leave() {
            player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
            player.getInventory().clearContent();
            player.setShiftKeyDown(false);
            held.discard();
            seen.discard();
        }
    }

    @GameTest(template = "empty")
    public static void theServerGivesToTheOneAtTheHand(GameTestHelper helper) {
        Place place = new Place(helper, "vr_give_target");
        // Bending down in VR is sneaking to the game.
        place.player.setShiftKeyDown(true);
        float pitch = place.player.getXRot();
        place.name(place.held);
        InteractionResult result = place.use();
        helper.assertTrue(place.healed(place.held), "the one at the hand is healed, " + result);
        helper.assertFalse(place.healed(place.seen), "not the one looked at");
        helper.assertTrue(place.left() == 4, "one potion is used, left " + place.left());
        helper.assertTrue(place.player.position().equals(place.stand) && place.player.getXRot() == pitch
                && place.player.isShiftKeyDown(), "the player is as before, at " + place.player.position());
        // The name was for that one use: the next goes where the player looks, as ever.
        place.player.setShiftKeyDown(false);
        place.use();
        helper.assertTrue(place.healed(place.seen), "a use nobody named is Cobblemon's own");
        helper.assertTrue(place.left() == 3, "one more is used, left " + place.left());
        place.leave();
        helper.succeed();
    }

    /** With the VR mod on the server a use runs with the player moved to the hand, looking wherever that points. */
    @GameTest(template = "empty")
    public static void theServerFindsItFromTheHandToo(GameTestHelper helper) {
        Place place = new Place(helper, "vr_give_moved");
        place.name(place.held);
        Vec3 hand = place.held.position().add(0.0, place.held.getBbHeight() + 0.3, 0.0);
        place.player.setPosRaw(hand.x, hand.y, hand.z);
        place.player.setXRot(-60.0F);
        place.use();
        helper.assertTrue(place.healed(place.held) && !place.healed(place.seen), "the one under the hand is healed");
        helper.assertTrue(place.player.position().equals(hand) && place.player.getXRot() == -60.0F, "and the player is where the VR mod had them");
        place.leave();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theServerRefusesWhatIsNotTheirs(GameTestHelper helper) {
        Place place = new Place(helper, "vr_give_refused");
        place.held.setOwnerUUID(null);
        refused(helper, place, "a wild one");
        place.held.setOwnerUUID(UUID.nameUUIDFromBytes("somebody".getBytes(StandardCharsets.UTF_8)));
        refused(helper, place, "another player's");
        place.held.setOwnerUUID(place.player.getUUID());
        Vec3 beside = place.held.position();
        place.held.moveTo(beside.x - 3.0, beside.y, beside.z);
        refused(helper, place, "one's own out of reach");
        place.leave();
        helper.succeed();
    }

    private static void refused(GameTestHelper helper, Place place, String who) {
        place.name(place.held);
        InteractionResult result = place.use();
        helper.assertTrue(result == InteractionResult.FAIL, who + " is refused, " + result);
        helper.assertFalse(place.healed(place.held), who + " gets nothing");
        // Nor does the one looked at get what was meant for another.
        helper.assertFalse(place.healed(place.seen), "nobody else gets it instead of " + who);
        helper.assertTrue(place.left() == 5, "nothing is used up on " + who + ", left " + place.left());
    }

    @GameTest(template = "empty")
    public static void theServerLimitsHowOften(GameTestHelper helper) {
        Place place = new Place(helper, "vr_give_often");
        int given = 0;
        for (int i = 0; i < 12; i++) {
            place.held.getPokemon().setCurrentHealth(1);
            place.name(place.held);
            place.use();
            given += place.healed(place.held) ? 1 : 0;
        }
        helper.assertTrue(given <= 8, "not more than a hand can in a second or two, " + given);
        helper.assertTrue(given >= 4, "but as many as a hand can, " + given);
        place.leave();
        helper.succeed();
    }

    /** The packet itself: the name reaches the game's own handler of the use. */
    @GameTest(template = "empty")
    public static void theUsePacketGoesToTheOneAtTheHand(GameTestHelper helper) {
        Place place = new Place(helper, "vr_give_packet");
        ServerGamePacketListenerImpl before = place.player.connection;
        ServerGamePacketListenerImpl listener = new ServerGamePacketListenerImpl(helper.getLevel().getServer(),
                new Connection(PacketFlow.SERVERBOUND), place.player, CommonListenerCookie.createInitial(place.player.getGameProfile(), false));
        try {
            place.name(place.held);
            listener.handleUseItem(new ServerboundUseItemPacket(InteractionHand.MAIN_HAND, 1, place.player.getYRot(),
                    place.player.getXRot()));
        } finally {
            place.player.connection = before;
        }
        helper.assertTrue(place.healed(place.held) && !place.healed(place.seen), "the one at the hand is healed by the packet");
        place.leave();
        helper.succeed();
    }

    private static ItemStack stack(String id) {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", id)));
    }
}
