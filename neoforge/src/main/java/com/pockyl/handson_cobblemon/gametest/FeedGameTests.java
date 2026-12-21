package com.pockyl.handson_cobblemon.gametest;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.authlib.GameProfile;
import io.netty.buffer.Unpooled;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.held.FeedItems;
import com.pockyl.handson_cobblemon.held.FeedSync;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * Giving by hand rests on Cobblemon's items and sounds: a Cobblemon update that renames the sounds or moves the treats and
 * medicine to other classes fails here, not as a hand held out that never gets its bite.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class FeedGameTests {
    private FeedGameTests() {
    }

    @GameTest(template = "empty")
    public static void takingSoundsAreRegistered(GameTestHelper helper) {
        for (ResourceLocation sound : FeedItems.TAKING_SOUNDS) {
            helper.assertTrue(BuiltInRegistries.SOUND_EVENT.containsKey(sound), "sound missing: " + sound);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void treatsAreFedFromThePalm(GameTestHelper helper) {
        for (String id : new String[] {"oran_berry", "rare_candy", "exp_candy_xs", "adamant_mint", "health_mochi",
                "fresh_start_mochi", "pecha_berry"}) {
            ItemStack stack = stack(helper, id);
            helper.assertTrue(FeedItems.gesture(stack) == FeedItems.Gesture.PALM, id + " is eaten from the palm");
            helper.assertTrue(FeedItems.givenAtClick(stack), id + " goes to the Pokemon at the click");
        }
        ItemStack leppa = stack(helper, "leppa_berry");
        helper.assertTrue(FeedItems.gesture(leppa) == FeedItems.Gesture.PALM, "a PP berry is eaten from the palm");
        helper.assertTrue(FeedItems.givenAfterMoveScreen(leppa), "a PP berry is eaten after Cobblemon's move screen");
        for (String id : new String[] {"poke_ball", "revive", "ability_shield"}) {
            helper.assertFalse(FeedItems.isGiven(stack(helper, id)), id + " is not given by hand");
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void medicineHasItsGesture(GameTestHelper helper) {
        gesture(helper, FeedItems.Gesture.SPRAY, "potion", "super_potion", "full_restore", "antidote", "full_heal");
        gesture(helper, FeedItems.Gesture.DRINK, "elixir", "ether", "pp_up", "hp_up", "berry_juice");
        gesture(helper, FeedItems.Gesture.SPRINKLE, "heal_powder");
        gesture(helper, FeedItems.Gesture.BITTER, "energy_root", "remedy");
        helper.assertTrue(FeedItems.givenAtClick(stack(helper, "potion")), "a potion goes to the Pokemon at the click");
        helper.assertTrue(FeedItems.givenAfterMoveScreen(stack(helper, "ether")), "an Ether asks for the move first");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void stonesAndTmsArePressed(GameTestHelper helper) {
        gesture(helper, FeedItems.Gesture.PRESS, "fire_stone", "thunder_stone", "dusk_stone", "link_cable", "sweet_apple",
                "peat_block", "ability_capsule", "ability_patch", "health_feather");
        gesture(helper, FeedItems.Gesture.TEACH, "technical_machine");
        for (String id : new String[] {"fire_stone", "link_cable", "technical_machine", "ability_capsule"}) {
            helper.assertTrue(FeedItems.givenOnEntity(stack(helper, id)), id + " is used by clicking the Pokemon itself");
        }
        ItemStack feather = stack(helper, "health_feather");
        helper.assertFalse(FeedItems.givenOnEntity(feather), "a feather goes through Cobblemon's own item use");
        helper.assertTrue(FeedItems.givenAtClick(feather), "a feather goes to the Pokemon looked at, at the click");
        helper.succeed();
    }

    private static void gesture(GameTestHelper helper, FeedItems.Gesture gesture, String... ids) {
        for (String id : ids) {
            helper.assertTrue(FeedItems.gesture(stack(helper, id)) == gesture, id + " is given as " + gesture);
        }
    }

    @GameTest(template = "empty")
    public static void onlyOwnFeedingIsPassedOn(GameTestHelper helper) {
        PokemonEntity pokemon = PokemonProperties.Companion.parse("pikachu").createEntity(helper.getLevel());
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 2.5));
        pokemon.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        helper.getLevel().addFreshEntity(pokemon);
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes("held_feed".getBytes(StandardCharsets.UTF_8)), "held_feed"));
        Vec3 stand = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        player.moveTo(stand.x, stand.y, stand.z, 0.0F, 30.0F);
        ItemStack candy = stack(helper, "rare_candy");
        FeedSync.Given given = new FeedSync.Given(pokemon.getId(), false, false, candy);
        helper.assertFalse(FeedSync.accepted(given, player), "another's Pokemon is not passed on");
        pokemon.setOwnerUUID(player.getUUID());
        helper.assertTrue(FeedSync.accepted(given, player), "one's own Pokemon fed is passed on");
        helper.assertTrue(FeedSync.accepted(new FeedSync.Given(pokemon.getId(), false, false, stack(helper, "fire_stone")), player),
                "a stone pressed to one's own Pokemon is passed on");
        helper.assertFalse(FeedSync.accepted(new FeedSync.Given(pokemon.getId(), false, false, stack(helper, "poke_ball")), player),
                "only items given by hand are passed on");
        ItemStack leftovers = stack(helper, "leftovers");
        helper.assertTrue(FeedSync.accepted(new FeedSync.Given(pokemon.getId(), false, false, leftovers, true, ItemStack.EMPTY),
                player), "any item given to hold is passed on");
        helper.assertTrue(FeedSync.accepted(new FeedSync.Given(pokemon.getId(), false, false, ItemStack.EMPTY, true, leftovers),
                player), "a held item taken back with an empty hand is passed on");
        helper.assertFalse(FeedSync.accepted(new FeedSync.Given(pokemon.getId(), false, false, ItemStack.EMPTY, true,
                ItemStack.EMPTY), player), "nothing handed over is not passed on");
        helper.succeed();
    }

    /** The relay of a held item taken back carries an empty hand and the item, both ways. */
    @GameTest(template = "empty")
    public static void heldItemRelayRoundTrips(GameTestHelper helper) {
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess());
        FeedSync.Relay relay = new FeedSync.Relay(7, new FeedSync.Given(12, false, false, ItemStack.EMPTY, true,
                stack(helper, "choice_band")));
        FeedSync.Relay.CODEC.encode(buffer, relay);
        FeedSync.Relay back = FeedSync.Relay.CODEC.decode(buffer);
        helper.assertTrue(back.playerId() == 7 && back.given().pokemonId() == 12 && back.given().hold(), "relay fields");
        helper.assertTrue(back.given().stack().isEmpty(), "the empty hand stays empty");
        helper.assertTrue(back.given().returned().is(stack(helper, "choice_band").getItem()), "the item taken back");
        helper.succeed();
    }

    private static ItemStack stack(GameTestHelper helper, String id) {
        Item item = BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", id));
        helper.assertTrue(item != Items.AIR, "Cobblemon item missing: " + id);
        return new ItemStack(item);
    }
}
