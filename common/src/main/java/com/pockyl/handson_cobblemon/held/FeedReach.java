package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.cobblemon.mod.common.item.RegionalFoodItem;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Supplier;

/**
 * Which Pokemon a real, tracked hand gives to. Cobblemon looks for the Pokemon of an item's use along the player's look; in VR the
 * hand is at one Pokemon while the look goes anywhere (without the VR mod on the server the look follows the hand, with it the
 * search starts at the hand and runs where that points), so the use would go to another one or open the party. The client
 * therefore names the Pokemon right before the use it sends as ever, and that one use finds it: Cobblemon's own search runs
 * with the player standing in that Pokemon, as the VR mod's server part does with the hand's place.
 *
 * <p>The server checks for itself that it is the player's own, near and free, and how often; a named use it does not take does
 * nothing at all. What the item costs and whether the Pokemon takes it stays Cobblemon's.
 */
public final class FeedReach {
    /** The use follows the name at once; after this long (ticks) the name is void. */
    private static final int LASTS = 10;
    /** Things given so per player and second at most: a hand has to go away and come back for each. */
    private static final int PER_SECOND = 4;
    /** Cobblemon looks along the view in steps this long (blocks). */
    private static final double LOOK_STEP = 0.1;

    private static final Map<ServerPlayer, Reaching> REACHING = new WeakHashMap<>();
    private static final Map<ServerPlayer, int[]> RATE = new WeakHashMap<>();

    /** The next use of this hand is for this Pokemon; {@code pokemon} null: for one it is not allowed to be. */
    private record Reaching(PokemonEntity pokemon, InteractionHand hand, int since) {
    }

    private FeedReach() {
    }

    /** The use sent next with this hand is for this Pokemon, which the hand is at. */
    public record At(int pokemonId, boolean offHand) implements CustomPacketPayload {
        public static final Type<At> TYPE = new Type<>(HandsOnCobblemon.id("held_reach"));
        public static final StreamCodec<RegistryFriendlyByteBuf, At> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, At::pokemonId,
                ByteBufCodecs.BOOL, At::offHand,
                At::new);

        @Override
        public Type<At> type() {
            return TYPE;
        }
    }

    /** On the server: checked here, where the player still is where they stand, and kept for the use that follows. */
    public static void onAt(At at, ServerPlayer player) {
        boolean taken = player.isAlive() && !player.isSpectator()
                && player.level().getEntity(at.pokemonId()) instanceof PokemonEntity pokemon && mayTake(pokemon, player)
                && inArmsReach(player, pokemon) && !flooding(player);
        REACHING.put(player, new Reaching(taken ? (PokemonEntity) player.level().getEntity(at.pokemonId()) : null,
                at.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND, player.server.getTickCount()));
    }

    /**
     * On the server, round the game's own use of an item: a use that was named goes to that Pokemon, or nowhere; any other is
     * the game's.
     */
    public static InteractionResult use(ServerPlayer player, ItemStack stack, InteractionHand hand, Supplier<InteractionResult> use) {
        Reaching reaching = REACHING.remove(player);
        if (reaching == null || reaching.hand != hand || player.server.getTickCount() - reaching.since > LASTS) {
            return use.get();
        }
        PokemonEntity pokemon = reaching.pokemon;
        if (pokemon == null || pokemon.level() != player.level() || !mayTake(pokemon, player) || !FeedItems.isGiven(stack)
                || FeedItems.givenOnEntity(stack)) {
            return InteractionResult.FAIL;
        }
        return at(pokemon, player, stack, use);
    }

    /**
     * The use with the player standing in the Pokemon and looking up or down through it, so that Cobblemon's search (the nearest
     * one looked at) finds this one whatever stands about. Not sneaking, which would mean something else to Cobblemon: a player in VR
     * who bends down to a small Pokemon sneaks without meaning it. Only a regional treat goes to the Pokemon and not into
     * the player's own mouth while they sneak.
     */
    private static InteractionResult at(PokemonEntity pokemon, ServerPlayer player, ItemStack stack, Supplier<InteractionResult> use) {
        Vec3 position = player.position();
        float pitch = player.getXRot();
        boolean sneaks = player.isShiftKeyDown();
        boolean up = player.getEyeHeight() + LOOK_STEP < pokemon.getBbHeight();
        player.setPosRaw(pokemon.getX(), pokemon.getY(), pokemon.getZ());
        player.setXRot(up ? -90.0F : 90.0F);
        player.setShiftKeyDown(sneaksFor(stack));
        try {
            return use.get();
        } finally {
            player.setPosRaw(position.x, position.y, position.z);
            player.setXRot(pitch);
            player.setShiftKeyDown(sneaks);
        }
    }

    /** Whether Cobblemon gives this thing to the Pokemon only when the player sneaks. */
    static boolean sneaksFor(ItemStack stack) {
        return stack.getItem() instanceof RegionalFoodItem;
    }

    /** One's own Pokemon that can take something from a hand now. */
    public static boolean mayTake(PokemonEntity pokemon, Player player) {
        return player.getUUID().equals(pokemon.getOwnerUUID()) && pokemon.isAlive() && !pokemon.isInvisible()
                && !pokemon.isBattling() && !pokemon.isBattleClone() && pokemon.getBeamMode() == 0 && !pokemon.isEvolving()
                && !pokemon.isVehicle() && !pokemon.isPassenger();
    }

    /** As far as Cobblemon's own search goes round the player's feet, taken up the player's height: a hand is raised to a tall one. */
    private static boolean inArmsReach(ServerPlayer player, PokemonEntity pokemon) {
        double range = player.entityInteractionRange();
        return AABB.ofSize(player.position(), range, range, range).expandTowards(0.0, player.getBbHeight(), 0.0)
                .intersects(pokemon.getBoundingBox());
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
