package com.pockyl.handson_cobblemon.party;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.activestate.ActivePokemonState;
import com.cobblemon.mod.common.util.PlayerExtensionsKt;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A party Pokemon's ball thrown by a tracked hand (VR). Cobblemon's own packet names a slot only, and its server looks for the place
 * along the player's look; here the ball comes out where it falls. The client tells how the ball left the hand and never where it
 * ends: the server flies it itself ({@link BallArc}), asks what Cobblemon asks before it sends out, and leaves the rest to
 * Cobblemon's own sending out.
 */
public final class BallThrow {
    /** A hand slower than this lets go of the ball and does not throw it, blocks a second. */
    public static final double SWING = 1.4;
    /** The ball flies so many times as fast as the hand, within these: a real swing alone would drop it at the feet. */
    private static final double HELP = 2.6;
    private static final double SLOWEST = 5.0;
    static final double FASTEST = 13.0;
    /** Of a throw that points down this much is kept, and every throw is lifted by so much (radians): hands open late. */
    private static final double DOWN = 0.5;
    private static final double LIFT = Math.toRadians(8.0);
    private static final double STEEPEST = Math.toRadians(70.0);
    /** The hand may be this far from the player's eyes: an arm, and what the player walked since. */
    private static final double REACH = 4.0;
    private static final int PER_SECOND = 4;

    private static final Map<ServerPlayer, int[]> RATE = new WeakHashMap<>();

    private BallThrow() {
    }

    /** The ball of this Pokemon left the hand at {@code from}, {@code velocity} blocks a second. */
    public record Thrown(UUID pokemon, Vec3 from, Vec3 velocity) implements CustomPacketPayload {
        public static final Type<Thrown> TYPE = new Type<>(HandsOnCobblemon.id("party_throw"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Thrown> CODEC = StreamCodec.of((buffer, thrown) -> {
            UUIDUtil.STREAM_CODEC.encode(buffer, thrown.pokemon);
            buffer.writeVec3(thrown.from);
            buffer.writeVec3(thrown.velocity);
        }, buffer -> new Thrown(UUIDUtil.STREAM_CODEC.decode(buffer), buffer.readVec3(), buffer.readVec3()));

        @Override
        public Type<Thrown> type() {
            return TYPE;
        }
    }

    /** How the ball leaves a hand that moved so fast (blocks a second at the player's size), or null when that was no throw. */
    public static Vec3 launch(Vec3 hand) {
        double speed = hand.length();
        if (speed < SWING) {
            return null;
        }
        double pitch = Math.asin(hand.y / speed);
        pitch = Math.min(STEEPEST, (pitch < 0.0 ? pitch * DOWN : pitch) + LIFT);
        double fast = Math.clamp(speed * HELP, SLOWEST, FASTEST);
        double level = hand.horizontalDistance();
        Vec3 ahead = level < 1.0E-4 ? Vec3.ZERO : new Vec3(hand.x / level, 0.0, hand.z / level);
        return ahead.scale(Math.cos(pitch) * fast).add(0.0, Math.sin(pitch) * fast, 0.0);
    }

    /** Whether the Pokemon is in its ball and can come out: not fainted, not out, not on a shoulder. */
    public static boolean isReady(Pokemon pokemon) {
        return pokemon != null && !pokemon.isFainted() && !(pokemon.getState() instanceof ActivePokemonState);
    }

    /** Cobblemon sends nothing out for one who sits on a Pokemon somebody else steers. */
    public static boolean isCarried(Player player) {
        return player.getVehicle() instanceof PokemonEntity mount && mount.getControllingPassenger() != player;
    }

    /** Where the Pokemon comes out, by Cobblemon's own conditions for the ground, or null: nowhere. */
    public static Vec3 place(Level level, Pokemon pokemon, BallArc arc) {
        BlockPos ground = arc.ground();
        if (ground == null || level.getBlockState(ground.above()).isSolid() || !pokemon.isPositionSafe(level, ground)) {
            return null;
        }
        boolean water = !level.getFluidState(ground).isEmpty();
        return new Vec3(arc.end().x, water ? ground.getY() + 1.0 : arc.end().y, arc.end().z);
    }

    /** On the server: everything is asked again here. A refused throw does nothing at all, the Pokemon stays in the party. */
    public static void onThrown(Thrown thrown, ServerPlayer player) {
        Vec3 from = thrown.from();
        Vec3 velocity = thrown.velocity();
        if (!player.isAlive() || player.isSpectator() || flooding(player) || !isFinite(from) || !isFinite(velocity)
                || velocity.length() > FASTEST + 0.01 || from.distanceTo(player.getEyePosition()) > REACH || isWalled(player, from)
                || PlayerExtensionsKt.isInBattle(player) || isCarried(player)) {
            return;
        }
        Pokemon pokemon = PlayerExtensionsKt.party(player).get(thrown.pokemon());
        if (!isReady(pokemon)) {
            return;
        }
        Vec3 place = place(player.level(), pokemon, BallArc.fly(player.level(), from, velocity));
        if (place != null) {
            pokemon.sendOutWithAnimation(player, player.serverLevel(), place, null, true, null, entity -> kotlin.Unit.INSTANCE);
        }
    }

    /** Whether something solid stands between the player's eyes and the hand: nothing is thrown through a wall. */
    private static boolean isWalled(Player player, Vec3 hand) {
        return player.level().clip(new ClipContext(player.getEyePosition(), hand, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, player)).getType() != HitResult.Type.MISS;
    }

    private static boolean isFinite(Vec3 vector) {
        return Double.isFinite(vector.x) && Double.isFinite(vector.y) && Double.isFinite(vector.z);
    }

    private static boolean flooding(ServerPlayer player) {
        int second = player.server.getTickCount() / 20;
        int[] rate = RATE.computeIfAbsent(player, key -> new int[] {-1, 0});
        if (rate[0] != second) {
            rate[0] = second;
            rate[1] = 0;
        }
        return ++rate[1] > PER_SECOND;
    }
}
