package com.pockyl.handson_cobblemon.gametest;

import com.cobblemon.mod.common.api.pokemon.PokemonProperties;
import com.cobblemon.mod.common.api.storage.party.PartyStore;
import com.cobblemon.mod.common.battles.BattleBuilder;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import com.mojang.authlib.GameProfile;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.party.BallArc;
import com.pockyl.handson_cobblemon.party.BallSwing;
import com.pockyl.handson_cobblemon.party.BallThrow;
import com.pockyl.handson_cobblemon.party.PartyPanel;

import java.nio.charset.StandardCharsets;
import java.util.UUID;

/**
 * A party Pokemon's ball taken off the panel and thrown by a tracked hand (VR): which place a hand is at, what is a throw and where
 * it goes, and the server's part: the Pokemon comes out where the ball falls, once, and only one's own that can.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class VrThrowGameTests {
    /** Vivecraft's HUD at the wrist: 0.6 wide, 426 by 240 pixels, read from the south side. */
    private static final PartyPanel PANEL = new PartyPanel(new Vec3(10.0, 70.0, 10.0), new Vec3(1.0, 0.0, 0.0),
            new Vec3(0.0, 1.0, 0.0), 0.6 / 426.0, 426, 240, 6);
    private static final float FRAME = 20.0F / 72.0F;
    private static final Vec3 AHEAD = new Vec3(0.0, 0.0, 7.0);

    private VrThrowGameTests() {
    }

    @GameTest(template = "empty")
    public static void aHandFindsThePlaceItIsAt(GameTestHelper helper) {
        for (int slot = 0; slot < 6; slot++) {
            for (double depth : new double[] {-0.03, 0.0, 0.08}) {
                int touched = PANEL.touched(PANEL.slot(slot).add(0.0, 0.0, depth), -1, 1.0);
                helper.assertTrue(touched == slot, "place " + slot + " at depth " + depth + " is " + touched);
            }
        }
        helper.assertTrue(PANEL.slot(0).y > PANEL.slot(5).y && PANEL.slot(0).x < PANEL.middle().x, "the first is on top, at the left edge");
        helper.assertTrue(PANEL.touched(PANEL.slot(2).add(0.0, 0.0, 0.2), -1, 1.0) == -1, "a hand before the panel is not at it");
        helper.assertTrue(PANEL.touched(PANEL.slot(2).add(0.12, 0.0, 0.0), -1, 1.0) == -1, "nor one beside it");
        helper.assertTrue(PANEL.touched(PANEL.slot(2).add(-0.06, 0.0, 0.0), -1, 1.0) == 2, "a little beside is still meant for it");
        Vec3 between = PANEL.slot(2).lerp(PANEL.slot(3), 0.52);
        helper.assertTrue(PANEL.touched(between, -1, 1.0) == 3 && PANEL.touched(between, 2, 1.0) == 2, "a trembling hand does not jump on");
        helper.assertTrue(PANEL.faces(PANEL.middle().add(0.1, 0.2, 0.5)) && !PANEL.faces(PANEL.middle().add(0.1, 0.2, -0.5)),
                "it is read from its front only");
        helper.succeed();
    }

    /** A hand's place at a time in ticks. */
    @FunctionalInterface
    private interface Way {
        Vec3 at(double tick);
    }

    private static Vec3 launch(double until, Way way) {
        BallSwing swing = new BallSwing();
        for (float t = 0.0F; t <= until; t += FRAME) {
            swing.feed(way.at(t), 100.0F + t);
        }
        return BallThrow.launch(swing.speed());
    }

    @GameTest(template = "empty")
    public static void onlyASwingThrows(GameTestHelper helper) {
        helper.assertTrue(launch(20.0, t -> new Vec3(0.02 * Math.sin(t), 0.0, 0.0)) == null, "a still hand drops nothing far");
        // Half a metre a second: the hand is carried down and opened.
        helper.assertTrue(launch(20.0, t -> new Vec3(0.0, -0.025 * t, 0.0)) == null, "a lowered hand throws nothing");
        // Three metres a second ahead over four ticks, then stopped for two before the fingers open.
        Vec3 late = launch(12.0, t -> new Vec3(0.0, 0.0, 0.15 * Math.clamp(t - 6.0, 0.0, 4.0)));
        helper.assertTrue(late != null && late.z > 6.0 && Math.abs(late.x) < 1.0E-6, "opened a little late it is thrown: " + late);
        // Stopped long before that.
        helper.assertTrue(launch(20.0, t -> new Vec3(0.0, 0.0, 0.15 * Math.clamp(t - 6.0, 0.0, 4.0))) == null, "a swing taken back is none");
        // The quick end of an overarm swing points down to the ground.
        Vec3 down = BallThrow.launch(new Vec3(0.0, -2.0, 2.0));
        helper.assertTrue(down.y > -down.z * 0.4, "it is helped up: " + down);
        helper.assertTrue(BallThrow.launch(new Vec3(3.0, 0.0, 0.0)).x > 0.0, "it goes the way of the hand");
        helper.assertTrue(BallThrow.launch(new Vec3(0.0, 0.0, 30.0)).length() < 13.01, "however hard, not faster than that");
        helper.succeed();
    }

    /** A stone floor in the air above the test, far enough from the others'. */
    private static final class Field {
        private final ServerLevel level;
        private final BlockPos corner;
        private final Vec3 stand;

        private Field(GameTestHelper helper, int up) {
            level = helper.getLevel();
            corner = helper.absolutePos(new BlockPos(0, up, 0));
            stand = Vec3.atBottomCenterOf(corner.offset(2, 1, 1));
            fill(0, 0, 0, 4, 0, 12, Blocks.STONE);
        }

        private void fill(int x, int y, int z, int toX, int toY, int toZ, Block block) {
            for (BlockPos pos : BlockPos.betweenClosed(corner.offset(x, y, z), corner.offset(toX, toY, toZ))) {
                level.setBlock(pos, block.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }

        private Vec3 hand() {
            return stand.add(0.3, 1.5, 0.3);
        }

        private void leave() {
            fill(0, 0, 0, 4, 4, 12, Blocks.AIR);
        }
    }

    @GameTest(template = "empty")
    public static void aSwingLandsAFewBlocksAhead(GameTestHelper helper) {
        Field field = new Field(helper, 20);
        double[] far = new double[3];
        double[] speeds = {1.5, 2.5, 4.0};
        for (int i = 0; i < speeds.length; i++) {
            BallArc arc = BallArc.fly(field.level, field.hand(), BallThrow.launch(new Vec3(0.0, 0.0, speeds[i])));
            helper.assertTrue(arc.ground() != null, "a throw at " + speeds[i] + " lands");
            far[i] = arc.end().z - field.hand().z;
        }
        helper.assertTrue(far[0] > 2.0 && far[1] > 2.5 && far[1] < 5.0 && far[2] > far[1] + 1.5 && far[2] < 9.0,
                "a gentle, a normal and a hard one land at " + far[0] + ", " + far[1] + ", " + far[2]);
        field.fill(0, 1, 4, 4, 4, 4, Blocks.STONE);
        BallArc walled = BallArc.fly(field.level, field.hand(), AHEAD);
        helper.assertTrue(walled.ground() != null && walled.end().z < field.corner.getZ() + 4.0, "off a wall it falls before it: " + walled.end());
        field.fill(0, 0, 0, 4, 4, 12, Blocks.AIR);
        field.fill(0, 0, 0, 4, 0, 0, Blocks.STONE);
        helper.assertTrue(BallArc.fly(field.level, field.hand(), AHEAD).ground() == null, "over an edge it is lost");
        field.leave();
        helper.succeed();
    }

    /** A player on a field with one Pokemon in the party. */
    private static final class Thrower {
        private final Field field;
        private final ServerPlayer player;
        private final PartyStore party;
        private final Pokemon pokemon;

        private Thrower(GameTestHelper helper, String name, int up) {
            field = new Field(helper, up);
            player = FakePlayerFactory.get(helper.getLevel(),
                    new GameProfile(UUID.nameUUIDFromBytes(name.getBytes(StandardCharsets.UTF_8)), name));
            player.moveTo(field.stand.x, field.stand.y, field.stand.z, 180.0F, 0.0F);
            party = PlayerExtensionsKt.party(player);
            party.clearParty();
            pokemon = create();
            party.set(2, pokemon);
        }

        private static Pokemon create() {
            return PokemonProperties.Companion.parse("pikachu level=20").create();
        }

        private void send(UUID of, Vec3 from, Vec3 velocity) {
            BallThrow.onThrown(new BallThrow.Thrown(of, from, velocity), player);
        }

        private void send() {
            send(pokemon.getUuid(), field.hand(), AHEAD);
        }

        /** The Pokemon as it stands in the world, or null. Asked of the Pokemon: a chunk here may not show its entities yet. */
        private PokemonEntity out() {
            return pokemon.getEntity();
        }

        private void leave() {
            if (out() != null) {
                out().discard();
            }
            party.clearParty();
            field.leave();
        }
    }

    @GameTest(template = "empty")
    public static void theServerSendsItOutWhereItFalls(GameTestHelper helper) {
        Thrower thrower = new Thrower(helper, "vr_throw_out", 32);
        // The player looks the other way: Cobblemon alone would send it out there.
        thrower.send();
        Vec3 falls = BallArc.fly(thrower.field.level, thrower.field.hand(), AHEAD).end();
        PokemonEntity out = thrower.out();
        helper.assertTrue(out != null, "nothing came out");
        helper.assertTrue(out.position().distanceTo(falls) < 0.6, "where the ball fell, " + falls + ": " + out.position());
        helper.assertTrue(thrower.player.getUUID().equals(out.getOwnerUUID()) && thrower.party.get(2) == thrower.pokemon, "it is the party's own");
        thrower.send();
        thrower.send();
        helper.assertTrue(thrower.out() == out && !out.isRemoved() && out.getBeamMode() != 3, "thrown again no other comes and it is not called back");
        thrower.leave();
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void theServerRefusesWhatCannotBeThrown(GameTestHelper helper) {
        Thrower thrower = new Thrower(helper, "vr_throw_refused", 44);
        Thrower other = new Thrower(helper, "vr_throw_other", 56);
        UUID own = thrower.pokemon.getUuid();
        Vec3 hand = thrower.field.hand();
        thrower.send(other.pokemon.getUuid(), hand, AHEAD);
        helper.assertTrue(thrower.out() == null && other.out() == null, "somebody else's");
        thrower.send(own, hand.add(0.0, 0.0, 5.0), AHEAD);
        helper.assertTrue(thrower.out() == null, "a hand farther than an arm");
        thrower.send(own, hand, AHEAD.scale(4.0));
        helper.assertTrue(thrower.out() == null, "faster than any throw");
        thrower.send(own, hand, new Vec3(Double.NaN, 0.0, 5.0));
        helper.assertTrue(thrower.out() == null, "no way at all");
        thrower.field.fill(0, 1, 2, 4, 4, 2, Blocks.GLASS);
        helper.runAfterDelay(25, () -> {
            thrower.send(own, hand.add(0.0, 0.0, 1.5), AHEAD);
            helper.assertTrue(thrower.out() == null, "through a pane");
            thrower.field.fill(0, 1, 2, 4, 4, 2, Blocks.AIR);
            thrower.pokemon.setCurrentHealth(0);
            thrower.send();
            helper.assertTrue(thrower.out() == null, "a fainted one");
            thrower.pokemon.heal();
            thrower.field.fill(0, 0, 3, 4, 0, 12, Blocks.LAVA);
            thrower.send();
            helper.assertTrue(thrower.out() == null, "into lava");
            thrower.field.fill(0, 0, 3, 4, 0, 12, Blocks.STONE);
        });
        helper.runAfterDelay(50, () -> {
            thrower.send();
            helper.assertTrue(thrower.out() != null, "after all that it can be thrown as ever");
            thrower.leave();
            other.leave();
            helper.succeed();
        });
    }

    @GameTest(template = "empty")
    public static void theServerSendsNothingIntoABattle(GameTestHelper helper) {
        Thrower thrower = new Thrower(helper, "vr_throw_battle", 68);
        Pokemon second = Thrower.create();
        thrower.party.set(3, second);
        PokemonEntity wild = PokemonProperties.Companion.parse("magikarp level=5").createEntity(thrower.field.level);
        Vec3 at = thrower.field.stand.add(0.0, 0.0, 4.0);
        wild.moveTo(at.x, at.y, at.z, 0.0F, 0.0F);
        thrower.field.level.addFreshEntity(wild);
        BattleBuilder.INSTANCE.pve(thrower.player, wild, thrower.pokemon.getUuid());
        helper.assertTrue(PlayerExtensionsKt.isInBattle(thrower.player), "the battle began");
        thrower.send(second.getUuid(), thrower.field.hand(), AHEAD);
        helper.assertTrue(second.getEntity() == null, "nobody else joins it by a throw");
        com.cobblemon.mod.common.battles.BattleRegistry.getBattleByParticipatingPlayer(thrower.player).end();
        wild.discard();
        thrower.leave();
        helper.succeed();
    }
}
