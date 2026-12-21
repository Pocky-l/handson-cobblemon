package com.pockyl.handson_cobblemon.gametest;

import com.mojang.authlib.GameProfile;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.net.PokedexSync;
import com.pockyl.handson_cobblemon.net.PokedexSync.Raise;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * The server's side of the Pokedex held up: passed on only with a Pokedex in the hand it is said to be in, passed on again
 * every second while it stays up, and let go when it is put down or leaves the hand.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OthersPokedexGameTests {
    private OthersPokedexGameTests() {
    }

    @GameTest(template = "empty")
    public static void pokedexUpOnlyWithAPokedexInThatHand(GameTestHelper helper) {
        ServerPlayer player = player(helper, "others_dex_hand");
        PokedexSync.onRaise(new Raise(true, false), player);
        helper.assertFalse(PokedexSync.isUp(player), "an empty hand holds no Pokedex up");
        player.setItemInHand(InteractionHand.MAIN_HAND, pokedex());
        PokedexSync.onRaise(new Raise(true, true), player);
        helper.assertFalse(PokedexSync.isUp(player), "the Pokedex is in the main hand, not in the off hand");
        PokedexSync.onRaise(new Raise(true, false), player);
        helper.assertTrue(PokedexSync.isUp(player), "a Pokedex in the main hand goes up");
        helper.assertTrue(PokedexSync.timesSent(player) == 1, "the raise is passed on once at once");
        PokedexSync.onRaise(new Raise(false, false), player);
        helper.assertFalse(PokedexSync.isUp(player), "put down, it is no longer up");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void pokedexStillUpIsPassedOnAgainUntilItLeavesTheHand(GameTestHelper helper) {
        ServerPlayer player = player(helper, "others_dex_again");
        player.setItemInHand(InteractionHand.OFF_HAND, pokedex());
        PokedexSync.onRaise(new Raise(true, true), player);
        helper.assertTrue(PokedexSync.isUp(player), "a Pokedex in the off hand goes up");
        helper.runAfterDelay(45, () -> {
            helper.assertTrue(PokedexSync.timesSent(player) >= 3, "still up, it is passed on again every second, sent "
                    + PokedexSync.timesSent(player));
            player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        });
        helper.runAfterDelay(48, () -> {
            helper.assertFalse(PokedexSync.isUp(player), "the Pokedex left the hand: it is let go");
            helper.succeed();
        });
    }

    private static ItemStack pokedex() {
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "pokedex_red")));
    }

    /** A player that never joins (Cobblemon's join sync refuses the mock player's connection), one per test. */
    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        return player;
    }
}
