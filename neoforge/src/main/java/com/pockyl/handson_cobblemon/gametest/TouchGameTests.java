package com.pockyl.handson_cobblemon.gametest;

import com.cobblemon.mod.common.CobblemonMemories;
import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.WalkTarget;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.net.ModPayloads.PetPayload;
import com.pockyl.handson_cobblemon.net.PetRelay;
import com.pockyl.handson_cobblemon.touch.PetBody;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.UUID;

/**
 * The server's side of petting: a wild Pokemon being petted stays where it is for its petting player, a moment after the
 * hand is gone it walks again, and being hurt lets it go at once. Called to the hand, it walks up and stops within the
 * arm's reach; another player's Pokemon, one in a battle and a pastured one the player is outside the pasture of do not
 * come; one that cannot get through gives up, looks at the player and is not called again from the same spot. From a step
 * below, the arm reaches a small one's head and keeps it, and a taller one comes down to the player.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TouchGameTests {
    /** The relay's linger after the hand is gone, and a little room (ticks). */
    private static final int AFTER_LINGER = 50;
    /**
     * Where a called Pikachu stops (the relay's 1.1 to its box from the player's feet for a small one, where a kneeling
     * player's hand meets its head), with room for its last step.
     */
    private static final double STOPS_WITHIN = 1.25;
    /** Never into the player. */
    private static final double STOPS_SHORT_OF = 0.25;

    private TouchGameTests() {
    }

    @GameTest(template = "empty")
    public static void pettedPokemonStaysThenWalksAgain(GameTestHelper helper) {
        PokemonEntity pokemon = spawn(helper);
        ServerPlayer player = player(helper, "touch_stays");
        pokemon.getBrain().setMemory(MemoryModuleType.WALK_TARGET,
                new WalkTarget(helper.absolutePos(new BlockPos(1, 2, 0)), 1.0F, 0));
        PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
        helper.assertTrue(PetRelay.isHeld(pokemon), "petting must hold the Pokemon");
        helper.assertFalse(pokemon.getBrain().hasMemoryValue(MemoryModuleType.WALK_TARGET),
                "a held Pokemon has nowhere to walk");
        helper.runAfterDelay(20, () -> {
            helper.assertTrue(PetRelay.isHeld(pokemon), "the hold lasts while the hand is on");
            helper.assertFalse(pokemon.getNavigation().isInProgress(), "a held Pokemon does not walk");
            PetRelay.onPet(new PetPayload(pokemon.getId(), false), player);
        });
        helper.runAfterDelay(20 + AFTER_LINGER, () -> {
            helper.assertFalse(PetRelay.isHeld(pokemon), "the hold ends a moment after the hand");
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void hurtPokemonIsLetGo(GameTestHelper helper) {
        PokemonEntity pokemon = spawn(helper);
        ServerPlayer player = player(helper, "touch_hurt");
        PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
        helper.assertTrue(PetRelay.isHeld(pokemon), "petting must hold the Pokemon");
        pokemon.hurtTime = 10;
        helper.runAfterDelay(2, () -> {
            helper.assertFalse(PetRelay.isHeld(pokemon), "a hurt Pokemon is let go at once");
            helper.succeed();
        });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void calledPokemonWalksUpAndStops(GameTestHelper helper) {
        if (!walksHere(helper)) {
            return;
        }
        floor(helper, 6);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 4.5));
        ServerPlayer player = player(helper, "touch_called");
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertTrue(PetRelay.isCalled(pokemon), "a wild Pokemon is called to the hand");
        double from = gap(pokemon, player);
        int[] arrived = {-1};
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 == 0 && tick <= 120) {
                // The held key calls again and keeps the call.
                PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            }
            double gap = gap(pokemon, player);
            if (arrived[0] < 0 && gap <= STOPS_WITHIN && !pokemon.getNavigation().isInProgress()) {
                arrived[0] = (int) tick;
                HandsOnCobblemon.LOGGER.info("Called Pokemon: {} blocks to the hand in {} ticks", from, tick);
            }
            if (arrived[0] >= 0 && tick == arrived[0] + 20) {
                helper.assertTrue(gap <= STOPS_WITHIN, "the called Pokemon stays at the hand, " + gap);
                helper.assertTrue(gap >= STOPS_SHORT_OF, "the called Pokemon stops short of the player, " + gap);
                helper.assertFalse(pokemon.getNavigation().isInProgress(), "at the hand it no longer walks");
                // The hand comes: the hold takes over from the call.
                PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
                helper.assertTrue(PetRelay.isHeld(pokemon), "the hand holds the Pokemon that came");
            }
            if (arrived[0] >= 0 && tick == arrived[0] + 22) {
                helper.assertFalse(PetRelay.isCalled(pokemon), "the hold ends the call");
                PetRelay.onPet(new PetPayload(pokemon.getId(), false), player);
                helper.succeed();
            }
        });
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void calledPokemonThatCannotComeGivesUp(GameTestHelper helper) {
        floor(helper, 6);
        // A lane between two walls too high to jump, with a fence across it: there is no way to the player.
        for (int z = 0; z < 6; z++) {
            for (int y = 2; y < 4; y++) {
                helper.setBlock(new BlockPos(0, y, z), Blocks.STONE);
                helper.setBlock(new BlockPos(2, y, z), Blocks.STONE);
            }
        }
        helper.setBlock(new BlockPos(1, 2, 3), Blocks.OAK_FENCE);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 4.5));
        ServerPlayer player = player(helper, "touch_fenced");
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertTrue(PetRelay.isCalled(pokemon), "a wild Pokemon is called to the hand");
        boolean[] done = {false};
        helper.onEachTick(() -> {
            if (done[0] || PetRelay.isCalled(pokemon)) {
                return;
            }
            done[0] = true;
            HandsOnCobblemon.LOGGER.info("Called Pokemon behind a fence gave up after {} ticks", helper.getTick());
            helper.assertFalse(pokemon.getNavigation().isInProgress(), "a Pokemon that gave up does not walk on");
            helper.assertTrue(gap(pokemon, player) > STOPS_WITHIN, "it stays behind the fence, " + gap(pokemon, player));
            // It stands a moment (Cobblemon's pause between walks) looking at the player; the look itself is not seen
            // here: the brain drops a look at a player who is not in the world, as this test's player.
            helper.assertTrue(pokemon.getBrain().hasMemoryValue(CobblemonMemories.PATH_COOLDOWN),
                    "a Pokemon that gave up stands a moment");
            // The held key calls on from the same spot: it does not start again.
            PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            helper.assertFalse(PetRelay.isCalled(pokemon), "the same call from the same spot does not start it again");
            // A step elsewhere is a new try.
            Vec3 elsewhere = helper.absoluteVec(new Vec3(1.5, 2.0, 0.5));
            player.moveTo(elsewhere.x, elsewhere.y, elsewhere.z, 0.0F, 30.0F);
            PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            helper.assertTrue(PetRelay.isCalled(pokemon), "a call from another spot tries again");
            helper.succeed();
        });
    }

    /** The arm alone: heads up to the eyes are in reach from a block and half a block below, and stay so as they move. */
    @GameTest(template = "empty")
    public static void armReachesHeadsFromBelow(GameTestHelper helper) {
        // Heads as high as Pikachu's and Bulbasaur's, on level ground, half a block and a block up, near and a step away.
        for (double head : new double[] {0.58, 0.64}) {
            for (double step : new double[] {0.0, 0.5, 1.0}) {
                for (double flat : new double[] {0.5, 0.75, 1.0}) {
                    double off = PetBody.shortOf(Vec3.ZERO, 1.0, new Vec3(0.0, head + step, flat));
                    helper.assertTrue(off <= PetBody.STARTS_SHORT,
                            "a head " + head + " up on a step of " + step + ", " + flat + " away, is " + off + " short");
                    // It nods, turns to the player or shifts under the hand.
                    double moved = PetBody.shortOf(Vec3.ZERO, 1.0, new Vec3(0.1, head + step + 0.06, flat + 0.06));
                    helper.assertTrue(moved <= PetBody.KEEPS_SHORT,
                            "the same head moved under the hand is " + moved + " short");
                }
            }
        }
        // Never a longer arm: a big one's head from the same place, and a small one's from two steps away.
        helper.assertTrue(PetBody.shortOf(Vec3.ZERO, 1.0, new Vec3(0.0, 2.6, 0.7)) > PetBody.KEEPS_SHORT,
                "a head a block above the eyes is out of reach");
        helper.assertTrue(PetBody.shortOf(Vec3.ZERO, 1.0, new Vec3(0.0, 1.6, 2.0)) > PetBody.KEEPS_SHORT,
                "a head two blocks away is out of reach");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void pettingGoesOnFromABlockBelow(GameTestHelper helper) {
        pettedFromBelow(helper, "touch_block_below", Blocks.STONE);
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void pettingGoesOnFromHalfABlockBelow(GameTestHelper helper) {
        pettedFromBelow(helper, "touch_half_below", Blocks.STONE_SLAB);
    }

    /** A Pikachu on a step before the player: in reach at the start, and still held and in reach after 60 ticks. */
    private static void pettedFromBelow(GameTestHelper helper, String name, Block step) {
        floor(helper, 4);
        for (int x = 0; x < 3; x++) {
            for (int z = 2; z < 4; z++) {
                helper.setBlock(new BlockPos(x, 2, z), step);
            }
        }
        double up = step == Blocks.STONE ? 3.0 : 2.5;
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, up, 2.35));
        ServerPlayer player = player(helper, name);
        helper.assertTrue(shortOfHead(pokemon, player) <= PetBody.STARTS_SHORT,
                "the arm reaches it from below, " + shortOfHead(pokemon, player) + " short");
        PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
        helper.onEachTick(() -> {
            if (helper.getTick() > 60) {
                return;
            }
            helper.assertTrue(PetRelay.isHeld(pokemon), "the hold lasts while the hand is on");
            helper.assertTrue(shortOfHead(pokemon, player) <= PetBody.KEEPS_SHORT,
                    "it stays in the arm's reach, " + shortOfHead(pokemon, player) + " short");
        });
        helper.runAfterDelay(61, () -> {
            PetRelay.onPet(new PetPayload(pokemon.getId(), false), player);
            helper.succeed();
        });
    }

    /** A taller one on a block is out of the arm's reach there: called, it steps down to the player and is in reach. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void calledPokemonStepsDownToThePlayer(GameTestHelper helper) {
        if (!walksHere(helper)) {
            return;
        }
        floor(helper, 6);
        for (int x = 0; x < 3; x++) {
            for (int z = 3; z < 6; z++) {
                helper.setBlock(new BlockPos(x, 2, z), Blocks.STONE);
            }
        }
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 3.0, 4.5), "lucario");
        ServerPlayer player = player(helper, "touch_ledge");
        helper.assertTrue(shortOfHead(pokemon, player) > PetBody.KEEPS_SHORT, "out of reach up there");
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.onEachTick(() -> {
            long tick = helper.getTick();
            if (tick % 20 == 0) {
                // The held key calls again and keeps the call.
                PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            }
            if (Math.abs(pokemon.getY() - player.getY()) < 0.1 && shortOfHead(pokemon, player) <= PetBody.STARTS_SHORT) {
                HandsOnCobblemon.LOGGER.info("Called Pokemon stepped down to the hand in {} ticks", tick);
                helper.succeed();
            }
        });
    }

    /** How far short of the top of its head the player's arm is; the server has no model, so the top of its box. */
    private static double shortOfHead(PokemonEntity pokemon, ServerPlayer player) {
        return PetBody.shortOf(player.position(), 1.0, pokemon.position().add(0.0, pokemon.getBbHeight() * 0.95, 0.0));
    }

    @GameTest(template = "empty")
    public static void anotherPlayersPokemonIsNotCalled(GameTestHelper helper) {
        floor(helper, 6);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 4.5));
        ServerPlayer player = player(helper, "touch_not_mine");
        pokemon.setOwnerUUID(UUID.nameUUIDFromBytes("touch_owner".getBytes(StandardCharsets.UTF_8)));
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertFalse(PetRelay.isCalled(pokemon), "another player's Pokemon only looks");
        pokemon.setOwnerUUID(player.getUUID());
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertTrue(PetRelay.isCalled(pokemon), "one's own Pokemon comes");
        helper.succeed();
    }

    /**
     * A player who walks off clicking is not followed about: the Pokemon comes towards them as far as the leash from
     * where it stood when called (3 blocks, a little room for its last step), stops there and is not called on.
     * Its own batch: the walk needs 10 blocks of floor, longer than the grid's spacing.
     */
    @GameTest(template = "empty", batch = "touch_leash", timeoutTicks = 300)
    public static void calledPokemonStaysNearWhereItStood(GameTestHelper helper) {
        if (!walksHere(helper)) {
            return;
        }
        floor(helper, 10);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 8.5));
        ServerPlayer player = player(helper, "touch_leash");
        Vec3 start = helper.absoluteVec(new Vec3(1.5, 2.0, 5.5));
        player.moveTo(start.x, start.y, start.z, 0.0F, 30.0F);
        Vec3 home = pokemon.position();
        double[] farthest = {0.0};
        long[] from = {-1L};
        helper.onEachTick(() -> {
            if (from[0] < 0L) {
                // The next chunk comes to life a few ticks late; a Pokemon called before that would count as stuck.
                if (!helper.getLevel().isPositionEntityTicking(pokemon.blockPosition())) {
                    return;
                }
                from[0] = helper.getTick();
            }
            long tick = helper.getTick() - from[0];
            if (tick % 10 == 0 && tick <= 200) {
                // Clicking on while walking off: half a block back every half second, down to 5 blocks back.
                double back = Math.min(5.0, tick / 20.0);
                player.moveTo(start.x, start.y, start.z - back, 0.0F, 30.0F);
                PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            }
            farthest[0] = Math.max(farthest[0], pokemon.position().subtract(home).horizontalDistance());
            if (tick == 240) {
                HandsOnCobblemon.LOGGER.info("Leash: the called Pokemon went {} blocks from where it stood", farthest[0]);
                helper.assertTrue(farthest[0] >= 2.0, "the called Pokemon did not come its leash, " + farthest[0]);
                helper.assertTrue(farthest[0] <= 3.5, "the called Pokemon followed the player off, " + farthest[0]);
                helper.assertFalse(PetRelay.isCalled(pokemon), "a player past the leash does not call it on");
                helper.succeed();
            }
        });
    }

    /** An angry Pokemon (hit, it fights back) and a wild alpha get no hand and are not called. */
    @GameTest(template = "empty")
    public static void aggressivePokemonIsNotPetted(GameTestHelper helper) {
        floor(helper, 6);
        PokemonEntity angry = spawnAt(helper, new Vec3(1.5, 2.0, 2.5), "charmeleon");
        ServerPlayer player = player(helper, "touch_angry");
        angry.getBrain().setMemory(MemoryModuleType.ANGRY_AT, player.getUUID());
        helper.assertTrue(angry.getBrain().hasMemoryValue(MemoryModuleType.ANGRY_AT),
                "a Charmeleon that defends itself remembers who it is angry at");
        helper.assertTrue(PetRelay.aggressive(angry), "an angry Pokemon counts as aggressive");
        PetRelay.onPet(new PetPayload(angry.getId(), true), player);
        helper.assertFalse(PetRelay.isHeld(angry), "an angry Pokemon is not held for the hand");
        PetRelay.onCall(new PetRelay.Call(angry.getId()), player);
        helper.assertFalse(PetRelay.isCalled(angry), "an angry Pokemon is not called");
        angry.getBrain().eraseMemory(MemoryModuleType.ANGRY_AT);
        helper.assertFalse(PetRelay.aggressive(angry), "calm again, it is no longer aggressive");

        PokemonEntity alpha = spawnAt(helper, new Vec3(1.5, 2.0, 4.5), "pikachu");
        alpha.getEntityData().set(PokemonEntity.Companion.getIS_ALPHA(), true);
        PetRelay.onPet(new PetPayload(alpha.getId(), true), player);
        helper.assertFalse(PetRelay.isHeld(alpha), "a wild alpha is not held for the hand");
        helper.succeed();
    }

    /**
     * With {@code pet_wild} off a wild Pokemon gets no hand and is not called, and one being petted is let go; one with
     * an owner is petted as ever. Its own batch: the option is everybody's.
     */
    @GameTest(template = "empty", batch = "touch_pet_wild")
    public static void wildPokemonIsLeftAloneWhenTheOptionIsOff(GameTestHelper helper) {
        floor(helper, 6);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 2.5));
        ServerPlayer player = player(helper, "touch_pet_wild");
        boolean before = HandsOnConfig.PET_WILD.get();
        try {
            HandsOnConfig.PET_WILD.set(true);
            PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
            helper.assertTrue(PetRelay.isHeld(pokemon), "with the option on a wild Pokemon is petted");
            HandsOnConfig.PET_WILD.set(false);
            PetRelay.tick(helper.getLevel().getServer());
            helper.assertFalse(PetRelay.isHeld(pokemon), "turned off, the wild Pokemon under the hand is let go");
            PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
            helper.assertFalse(PetRelay.isHeld(pokemon), "a wild Pokemon is not petted");
            PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            helper.assertFalse(PetRelay.isCalled(pokemon), "a wild Pokemon is not called");

            pokemon.setOwnerUUID(UUID.nameUUIDFromBytes("touch_trainer".getBytes(StandardCharsets.UTF_8)));
            helper.assertFalse(PetRelay.isWild(pokemon), "a trainer's Pokemon is not wild");
            pokemon.setOwnerUUID(player.getUUID());
            PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
            helper.assertTrue(PetRelay.isCalled(pokemon), "one's own Pokemon comes");
            PetRelay.onPet(new PetPayload(pokemon.getId(), true), player);
            helper.assertTrue(PetRelay.isHeld(pokemon), "one's own Pokemon is petted");
            helper.succeed();
        } finally {
            HandsOnConfig.PET_WILD.set(before);
        }
    }

    @GameTest(template = "empty")
    public static void battlingPokemonIsNotCalled(GameTestHelper helper) {
        floor(helper, 6);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 4.5));
        ServerPlayer player = player(helper, "touch_battle");
        pokemon.getEntityData().set(PokemonEntity.Companion.getBATTLE_ID(), Optional.of(UUID.randomUUID()));
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertFalse(PetRelay.isCalled(pokemon), "a Pokemon in a battle is never called");
        pokemon.getEntityData().set(PokemonEntity.Companion.getBATTLE_ID(), Optional.empty());
        pokemon.hurtTime = 10;
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertFalse(PetRelay.isCalled(pokemon), "a hurt Pokemon is not called");
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void pasturedPokemonStaysInItsPasture(GameTestHelper helper) {
        floor(helper, 6);
        PokemonEntity pokemon = spawnAt(helper, new Vec3(1.5, 2.0, 4.5));
        ServerPlayer player = player(helper, "touch_pasture");
        pokemon.setOwnerUUID(player.getUUID());
        // A pasture around the Pokemon that ends before the player.
        pokemon.setTethering(tether(helper, pokemon, player, new BlockPos(0, 1, 3), new BlockPos(2, 3, 5)));
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertFalse(PetRelay.isCalled(pokemon), "a pastured Pokemon is not pulled out of its pasture");
        // The player inside the pasture: it comes.
        pokemon.setTethering(tether(helper, pokemon, player, new BlockPos(0, 1, 0), new BlockPos(2, 3, 5)));
        PetRelay.onCall(new PetRelay.Call(pokemon.getId()), player);
        helper.assertTrue(PetRelay.isCalled(pokemon), "a pastured Pokemon comes to a player inside its pasture");
        pokemon.setTethering(null);
        helper.succeed();
    }

    private static PokemonPastureBlockEntity.Tethering tether(GameTestHelper helper, PokemonEntity pokemon,
                                                              ServerPlayer player, BlockPos min, BlockPos max) {
        return new PokemonPastureBlockEntity.Tethering(helper.absolutePos(min), helper.absolutePos(max),
                player.getUUID(), player.getScoreboardName(), UUID.randomUUID(), pokemon.getPokemon().getUuid(),
                UUID.randomUUID(), pokemon.getId(), helper.absolutePos(new BlockPos(1, 2, 5)));
    }

    /** Level ground between the player's feet and the Pokemon's box, as the relay measures it. */
    /**
     * Whether a Pokemon walks where this test runs. The game test server puts its tests at random up to 15 million blocks
     * out; past 2^23 (8.4 million) a float holds no fraction of a block, and Cobblemon's move control then never takes a
     * step (the called Pikachu stood still at 10.3 and 11.5 million, walked at 7.9). Such a run checks nothing that walks.
     */
    private static boolean walksHere(GameTestHelper helper) {
        BlockPos at = helper.absolutePos(BlockPos.ZERO);
        if (Math.max(Math.abs(at.getX()), Math.abs(at.getZ())) < 8_000_000) {
            return true;
        }
        HandsOnCobblemon.LOGGER.info("Skipped a walk check at {}: too far out for a Pokemon to take a step", at);
        helper.succeed();
        return false;
    }

    private static double gap(PokemonEntity pokemon, ServerPlayer player) {
        AABB box = pokemon.getBoundingBox();
        double dx = Math.clamp(player.getX(), box.minX, box.maxX) - player.getX();
        double dz = Math.clamp(player.getZ(), box.minZ, box.maxZ) - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /**
     * A floor three blocks wide with free room over it: the server fences a test off with barriers, and a Pokemon put into
     * one is hurt, so it does not come. It also keeps only the test's own chunk going: where the floor runs into the next
     * one that one is kept going too, or a Pokemon there never takes a step.
     */
    private static void floor(GameTestHelper helper, int length) {
        ChunkPos.rangeClosed(new ChunkPos(helper.absolutePos(new BlockPos(0, 1, 0))),
                        new ChunkPos(helper.absolutePos(new BlockPos(2, 1, length - 1))))
                .forEach(chunk -> helper.getLevel().setChunkForced(chunk.x, chunk.z, true));
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < length; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
                for (int y = 2; y < 6; y++) {
                    helper.setBlock(new BlockPos(x, y, z), Blocks.AIR);
                }
            }
        }
    }

    private static PokemonEntity spawnAt(GameTestHelper helper, Vec3 where) {
        return spawnAt(helper, where, "pikachu");
    }

    private static PokemonEntity spawnAt(GameTestHelper helper, Vec3 where, String species) {
        PokemonEntity pokemon = PokemonProperties.Companion.parse(species).createEntity(helper.getLevel());
        Vec3 at = helper.absoluteVec(where);
        pokemon.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        helper.getLevel().addFreshEntity(pokemon);
        return pokemon;
    }

    private static PokemonEntity spawn(GameTestHelper helper) {
        // Floor under both, so nobody falls (a fall would hurt the Pokemon and end the hold).
        for (int x = 0; x < 3; x++) {
            for (int z = 0; z < 3; z++) {
                helper.setBlock(new BlockPos(x, 1, z), Blocks.STONE);
            }
        }
        PokemonEntity pokemon = PokemonProperties.Companion.parse("pikachu").createEntity(helper.getLevel());
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 2.5));
        pokemon.moveTo(at.x, at.y, at.z, 180.0F, 0.0F);
        helper.getLevel().addFreshEntity(pokemon);
        return pokemon;
    }

    /**
     * A player that never joins (Cobblemon's join sync refuses the mock player's connection), one per test: the tests
     * run side by side.
     */
    private static ServerPlayer player(GameTestHelper helper, String name) {
        ServerPlayer player = FakePlayerFactory.get(helper.getLevel(),
                new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
        Vec3 at = helper.absoluteVec(new Vec3(1.5, 2.0, 1.5));
        player.moveTo(at.x, at.y, at.z, 0.0F, 30.0F);
        return player;
    }
}
