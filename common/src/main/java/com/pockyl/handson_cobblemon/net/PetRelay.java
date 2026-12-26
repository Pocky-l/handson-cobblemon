package com.pockyl.handson_cobblemon.net;

import com.cobblemon.mod.common.CobblemonActivities;
import com.cobblemon.mod.common.CobblemonMemories;
import com.cobblemon.mod.common.block.entity.PokemonPastureBlockEntity;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.Brain;
import net.minecraft.world.entity.ai.behavior.EntityTracker;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.schedule.Activity;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.net.ModPayloads.PetPayload;
import com.pockyl.handson_cobblemon.net.ModPayloads.PetRelayPayload;
import com.pockyl.handson_cobblemon.net.ModPayloads.PetWildPayload;

import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Passes a player's petting on to the players around, so they see the hand on the Pokemon too, and keeps the petted
 * Pokemon where it is, facing the player, for as long as the hand is on it and a short moment after. The petting itself
 * is the client's: the server only relays it, checks the Pokemon is there and near, and holds back a client that floods.
 *
 * <p>The hold uses the Pokemon's own brain: its walk target is dropped, Cobblemon's own pause between walks
 * ({@link CobblemonMemories#PATH_COOLDOWN}) is kept set so it does not wander off, and it looks at the player. Nothing is
 * saved: every memory set here runs out by itself a second after the last tick that set it. Only a wild Pokemon or the
 * player's own is held (another player's keeps following its owner), never one in a battle, busy, ridden, riding,
 * evolving, sent out or recalled, and never one that was just hurt (its flight from an attacker stays as it is).
 *
 * <p>A click a little beyond the arm calls the Pokemon to the hand ({@link Call}, when {@link HandsOnConfig#COME_TO_HAND}
 * is on in the server's file): it walks up to the player as a vanilla animal follows food, at Cobblemon's own pace for a
 * Pokemon walking to an item it wants, stops within the arm's reach and looks up at the player; the client's hand goes
 * out once it reaches and the hold above takes over. The walk is the call's own, as the hold's stillness is: its walk
 * target is kept empty and Cobblemon's pause between walks set, so no task of its brain walks it elsewhere meanwhile
 * (Cobblemon's walk-target task would also wait up to two seconds before taking a new target). The same Pokemon as the
 * hold, only while it is idle or following its herd: not asleep, fleeing or fighting, and a pastured one only to a
 * player standing inside its pasture. One that cannot come (a fence, water, a ditch, a long way round) comes as near as
 * it can on its own level, never down where it could not climb out, then stands a moment looking at the player and goes
 * its way; the held key's calls from the same spot do not start it again.
 *
 * <p>With {@link HandsOnConfig#PET_WILD} off in the server's file no hand is taken on a wild Pokemon and none is called.
 * The clients are told ({@link PetWildPayload}), so theirs does not go out at all.
 */
public final class PetRelay {
    /** Farther than any hand reaches, with room for lag. */
    private static final double REACH = 6.0;
    private static final double SEEN_FROM = 64.0;
    /** More pats a second than anyone gives. */
    private static final int PER_SECOND = 6;
    /** The Pokemon stays and keeps looking at the player this long after the hand leaves (ticks). */
    private static final int LINGER = 40;
    /** The memories set by the hold run out this long after the last tick that set them (ticks). */
    private static final long MEMORY_TICKS = 20L;
    /** The longest one petting holds a Pokemon (ticks): after a minute it goes its way. */
    private static final int MAX_HOLD = 1200;
    /** One call lasts this long (ticks): the walk and a moment at the hand. The held key calls again and keeps it. */
    private static final int CALL_TICKS = 100;
    /**
     * A called Pokemon the hand has not met yet stops this far from the player's feet (blocks, to its box): a small one
     * (box up to {@link #SMALL} high) where a kneeling player's hand meets its low head (measured 1.1-1.3: Eevee,
     * Pikachu, Charmander), a tall one (from {@link #TALL}) where a standing player's meets a head at the shoulder
     * (Lucario 0.67), and between the two by its height. At 0.7 for all, a small one called from three blocks walked on
     * under the hand that met it and ended with its body behind the hotbar in first person: the client sees it two or
     * three ticks late, so only the server can stop it in time.
     */
    private static final double ARRIVED_SMALL = 1.1;
    private static final double ARRIVED = 0.7;
    private static final double SMALL = 1.0;
    private static final double TALL = 1.6;
    /** Where no hand has come to it this long after it stopped (ticks) the arm does not reach it: it comes this near. */
    private static final int NO_HAND_TICKS = 25;
    private static final double CLOSEST = 0.35;
    /**
     * One standing this much higher or lower than the player (blocks) comes all the way onto the player's ground, beside
     * them ({@link #beside}): from a step below the arm reaches only a small one's head. It stops once the hand has it.
     */
    private static final double OTHER_GROUND = 0.4;
    /** It walks again once the player has stepped back this much farther. */
    private static final double FOLLOW_AGAIN = 0.5;
    /** Cobblemon's own pace for a Pokemon walking to an item it wants ({@code move_to_item}): eager, not a run. */
    private static final double CALL_SPEED = 0.6;
    /**
     * But never faster than this (blocks a tick, Eevee's own wander): a quick species would dash at the player and stop
     * dead at the hand. The pace is eased down while it goes faster, never up: a slow one comes at its own pace.
     */
    private static final double MAX_PACE = 0.12;
    private static final double LEAST_SPEED = 0.1;
    /**
     * Over the last this much before where it stops (blocks) the most pace falls to this (blocks a tick): a quick one
     * slows as it comes up to the hand instead of running into it, and stops at a walk. A slow one already walks slower
     * and keeps its pace.
     */
    private static final double SLOW_OVER = 1.0;
    private static final double END_PACE = 0.05;
    /** A called Pokemon that has not come this much closer (blocks) in this long (ticks) cannot get through. */
    private static final double PROGRESS = 0.1;
    private static final int STUCK_TICKS = 30;
    /**
     * One that gets no nearer (a big one that does not fit closer, or something in the way) but is this near (blocks)
     * stands there as at the hand: the arm reaches it.
     */
    private static final double NEAR_ENOUGH = 1.3;
    /** A way to the player longer than the straight one by this much (blocks) is a way round: it does not come. */
    private static final double DETOUR = 4.0;
    /** One that cannot come stands and looks at the player this long (ticks), then goes its way. */
    private static final int GIVEN_UP_LOOK = 40;
    /** And the calls of the player who stays on the same block do not start it again for this long (ticks). */
    private static final int GIVEN_UP_TICKS = 100;
    /** More calls a second than the held key sends. */
    private static final int CALLS_PER_SECOND = 4;
    /**
     * A called Pokemon goes at most this far (blocks, level) from where it stood when the calls on it began: a player who
     * walks on clicking is not followed about, the Pokemon stops at that edge and looks at them.
     */
    private static final double LEASH = 3.0;
    /** Within this of the leash's end (blocks) a Pokemon has come as far as it goes. */
    private static final double LEASH_EDGE = 0.5;
    /** How long (ticks) after the last call or hand on it a Pokemon remembers where it stood when called. */
    private static final int HOME_TICKS = 600;

    private static final Map<ServerPlayer, Hand> HANDS = new WeakHashMap<>();
    private static final Map<PokemonEntity, Hold> HELD = new WeakHashMap<>();
    /** The Pokemon each player has called to the hand: one at a time. */
    private static final Map<ServerPlayer, Called> CALLED = new WeakHashMap<>();
    /** The Pokemon that could not come, by whom they were called, from where, and until when that holds. */
    private static final Map<PokemonEntity, GivenUp> GIVEN_UP = new WeakHashMap<>();
    /** Where the called Pokemon stood when the calls on them began ({@link #LEASH}). */
    private static final Map<PokemonEntity, Home> HOMES = new WeakHashMap<>();
    /** What each player's client was last told of {@link HandsOnConfig#PET_WILD}. */
    private static final Map<ServerPlayer, Boolean> TOLD_WILD = new WeakHashMap<>();

    private PetRelay() {
    }

    public static void onPet(PetPayload payload, ServerPlayer player) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        Hand hand = HANDS.computeIfAbsent(player, key -> new Hand());
        int now = level.getServer().getTickCount();
        if (!payload.active()) {
            release(player, payload.pokemonId(), now);
            // A hand going back is always passed on, even from afar, or it would stay on the Pokemon for the others.
            if (hand.on) {
                hand.on = false;
                relay(level, player, new PetRelayPayload(player.getId(), payload.pokemonId(), false));
            }
            return;
        }
        Entity target = level.getEntity(payload.pokemonId());
        if (!player.isAlive() || player.isSpectator() || !(target instanceof PokemonEntity pokemon)
                || pokemon.distanceToSqr(player) > REACH * REACH || pokemon.getBattleId() != null
                || hand.flooding(now / 20)) {
            return;
        }
        if (aggressive(pokemon) || wildOffLimits(pokemon)) {
            refuse(player, pokemon);
            return;
        }
        hand.on = true;
        Called called = CALLED.get(player);
        if (called != null && called.pokemon != pokemon) {
            // The hand went to another Pokemon: the one called before goes its way.
            stopWalking(called.pokemon, called);
            CALLED.remove(player);
        }
        hold(player, pokemon, now);
        relay(level, player, new PetRelayPayload(player.getId(), pokemon.getId(), true));
    }

    /** A click a little beyond the arm: the Pokemon walks up to the player's hand, if it may and the server allows it. */
    public static void onCall(Call payload, ServerPlayer player) {
        if (!HandsOnConfig.COME_TO_HAND.get() || !(player.level() instanceof ServerLevel level)) {
            return;
        }
        Hand hand = HANDS.computeIfAbsent(player, key -> new Hand());
        int now = level.getServer().getTickCount();
        Entity target = level.getEntity(payload.pokemonId());
        if (!(target instanceof PokemonEntity pokemon) || hand.callFlooding(now / 20) || HELD.containsKey(pokemon)
                || calledByAnother(pokemon, player)) {
            return;
        }
        if (aggressive(pokemon) || wildOffLimits(pokemon)) {
            refuse(player, pokemon);
            return;
        }
        if (!mayCall(pokemon, player) || givenUp(pokemon, player, now)) {
            return;
        }
        Home home = HOMES.get(pokemon);
        if (home == null || now > home.until) {
            home = new Home(pokemon.position());
            HOMES.put(pokemon, home);
        }
        if (!withinLeash(home, pokemon.position(), LEASH - LEASH_EDGE)
                && !withinLeash(home, player.position(), LEASH + arrived(pokemon))) {
            // It has come as far as it goes and the player is beyond: it does not come on, it looks at them a moment.
            Called walking = CALLED.get(player);
            if (walking != null && walking.pokemon == pokemon) {
                CALLED.remove(player);
            }
            giveUp(pokemon, player, now);
            return;
        }
        home.until = now + HOME_TICKS;
        Called called = CALLED.get(player);
        if (called == null || called.pokemon != pokemon) {
            if (called != null) {
                stopWalking(called.pokemon, called);
            }
            called = new Called(pokemon, now, gap(pokemon, player));
            CALLED.put(player, called);
            GIVEN_UP.remove(pokemon);
        }
        called.until = now + CALL_TICKS;
    }

    /** Every server tick: the called Pokemon walk up, the held ones stay and look at their player, the rest are let go. */
    public static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        tellWild(server);
        if (!CALLED.isEmpty()) {
            tickCalls(now);
        }
        if (!GIVEN_UP.isEmpty()) {
            tickGivenUp(now);
        }
        if (!HOMES.isEmpty()) {
            HOMES.entrySet().removeIf(entry -> entry.getKey().isRemoved() || now > entry.getValue().until);
        }
        if (HELD.isEmpty()) {
            return;
        }
        Iterator<Map.Entry<PokemonEntity, Hold>> it = HELD.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<PokemonEntity, Hold> entry = it.next();
            PokemonEntity pokemon = entry.getKey();
            Hold hold = entry.getValue();
            ServerPlayer player = hold.player;
            if (pokemon.isRemoved() || player.isRemoved() || pokemon.level() != player.level()
                    || (hold.until >= 0 && now > hold.until) || now - hold.since > MAX_HOLD
                    || !mayHold(pokemon, player)) {
                it.remove();
                continue;
            }
            Home home = HOMES.get(pokemon);
            if (home != null) {
                home.until = now + HOME_TICKS;
            }
            keep(pokemon, player);
        }
    }

    /**
     * The server stopped: everything kept is let go. A hold keeps its player, and the player the whole server, so a world left
     * for the title screen would otherwise stay in memory until the next world's first tick.
     */
    public static void forget() {
        HANDS.clear();
        HELD.clear();
        CALLED.clear();
        GIVEN_UP.clear();
        HOMES.clear();
        TOLD_WILD.clear();
    }

    /** Every player who does not know it yet is told whether wild Pokemon may be petted: at the join and on a change. */
    private static void tellWild(MinecraftServer server) {
        boolean allowed = HandsOnConfig.PET_WILD.get();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            Boolean told = TOLD_WILD.get(player);
            if ((told == null || told != allowed) && ModNetwork.sendToPlayer(player, new PetWildPayload(allowed))) {
                TOLD_WILD.put(player, allowed);
            }
        }
    }

    /** Whether this Pokemon may be kept still for this player now. */
    static boolean mayHold(PokemonEntity pokemon, ServerPlayer player) {
        UUID owner = pokemon.getOwnerUUID();
        return pokemon.isAlive() && player.isAlive() && !player.isSpectator()
                && (owner == null || owner.equals(player.getUUID()))
                && pokemon.getBattleId() == null && !pokemon.isBattling() && !pokemon.isBusy() && !pokemon.isEvolving()
                && pokemon.getBeamMode() == 0 && !pokemon.isVehicle() && !pokemon.isPassenger() && pokemon.hurtTime == 0
                && !aggressive(pokemon) && !wildOffLimits(pokemon) && pokemon.distanceToSqr(player) <= REACH * REACH;
    }

    /**
     * Angry or out to attack: it fights back after a hit, hunts, or is a wild alpha (Cobblemon's alphas go after players);
     * also with a mob's target or attack flag, as addons that make wild Pokemon attack (Fight or Flight Reborn) set them.
     * No hand goes to it and it is not called.
     */
    public static boolean aggressive(PokemonEntity pokemon) {
        Brain<PokemonEntity> brain = pokemon.getBrain();
        return brain.hasMemoryValue(MemoryModuleType.ATTACK_TARGET) || brain.hasMemoryValue(MemoryModuleType.ANGRY_AT)
                || brain.isActive(Activity.FIGHT) || pokemon.getTarget() != null || pokemon.isAggressive()
                || wildAlpha(pokemon);
    }

    /** A wild alpha (synced, so the client knows it too). */
    public static boolean wildAlpha(PokemonEntity pokemon) {
        return isWild(pokemon) && pokemon.getEntityData().get(PokemonEntity.Companion.getIS_ALPHA());
    }

    /**
     * Nobody's: Cobblemon gives the entity the id of the player, the NPC trainer or the PC (a pastured one) it belongs to,
     * and syncs it, so both sides agree.
     */
    public static boolean isWild(PokemonEntity pokemon) {
        return pokemon.getOwnerUUID() == null;
    }

    /** A wild one while {@link HandsOnConfig#PET_WILD} is off here: no hand goes to it. */
    private static boolean wildOffLimits(PokemonEntity pokemon) {
        return !HandsOnConfig.PET_WILD.get() && isWild(pokemon);
    }

    /**
     * Tells the player their hand is not taken: the same message that tells the others a hand went back, sent to that
     * player only, so their client pulls the hand back before it reaches (an angry Pokemon's state is the server's alone).
     */
    private static void refuse(ServerPlayer player, PokemonEntity pokemon) {
        ModNetwork.sendToPlayer(player, new PetRelayPayload(player.getId(), pokemon.getId(), false));
    }

    /** Whether a point is within this far of where the Pokemon stood when called (level distance). */
    private static boolean withinLeash(Home home, Vec3 point, double distance) {
        double dx = point.x - home.at.x;
        double dz = point.z - home.at.z;
        return dx * dx + dz * dz <= distance * distance;
    }

    /** Whether a hold is on this Pokemon (for the game tests). */
    public static boolean isHeld(PokemonEntity pokemon) {
        return HELD.containsKey(pokemon);
    }

    /** Whether a player's call is on this Pokemon (for the game tests). */
    public static boolean isCalled(PokemonEntity pokemon) {
        for (Called called : CALLED.values()) {
            if (called.pokemon == pokemon) {
                return true;
            }
        }
        return false;
    }

    /**
     * Whether this Pokemon may walk up to this player's hand now: as for the hold, and idle or following its herd (the
     * herd only sends it after its leader now and then, and takes it back when the call is over); asleep, fleeing or
     * fighting it is left alone. A pastured one comes only to a player inside the ground it roams, so the call never
     * pulls it out of its pasture.
     */
    static boolean mayCall(PokemonEntity pokemon, ServerPlayer player) {
        if (!mayHold(pokemon, player) || !pokemon.getBrain().getActiveNonCoreActivity()
                .map(activity -> activity == Activity.IDLE || activity == CobblemonActivities.POKEMON_HERD)
                .orElse(true)) {
            return false;
        }
        PokemonPastureBlockEntity.Tethering tether = pokemon.getTethering();
        return tether == null || tether.canRoamTo(player.blockPosition());
    }

    /**
     * The Pokemon that could not come look at their player a moment (their brain's own look task may drop the memory
     * sooner), then the record runs out.
     */
    private static void tickGivenUp(int now) {
        Iterator<Map.Entry<PokemonEntity, GivenUp>> it = GIVEN_UP.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<PokemonEntity, GivenUp> entry = it.next();
            PokemonEntity pokemon = entry.getKey();
            GivenUp given = entry.getValue();
            if (now >= given.until || pokemon.isRemoved() || given.player.isRemoved()) {
                it.remove();
            } else if (now < given.lookUntil && pokemon.level() == given.player.level()) {
                pokemon.getBrain().setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET,
                        new EntityTracker(given.player, true), MEMORY_TICKS);
                pokemon.getLookControl().setLookAt(given.player, 30.0F, 30.0F);
            }
        }
    }

    /** The calls: walking up, standing at the hand, given up. */
    private static void tickCalls(int now) {
        Iterator<Map.Entry<ServerPlayer, Called>> it = CALLED.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<ServerPlayer, Called> entry = it.next();
            ServerPlayer player = entry.getKey();
            Called called = entry.getValue();
            PokemonEntity pokemon = called.pokemon;
            if (HELD.containsKey(pokemon)) {
                // A hand is on it: the hold has it from here.
                it.remove();
                continue;
            }
            if (pokemon.isRemoved() || player.isRemoved() || pokemon.level() != player.level() || now > called.until
                    || now - called.since > MAX_HOLD || !mayCall(pokemon, player)) {
                stopWalking(pokemon, called);
                it.remove();
                continue;
            }
            double gap = gap(pokemon, player);
            boolean otherGround = Math.abs(pokemon.getY() - player.getY()) > OTHER_GROUND;
            BlockPos beside = otherGround ? called.beside(pokemon, player) : null;
            // How far it still has to go: up to the player, or onto the player's ground beside them.
            double left = beside == null ? gap : Math.sqrt(beside.distToCenterSqr(pokemon.position()));
            if (called.stepping != (beside != null)) {
                called.stepping = beside != null;
                called.closest = left;
                called.progressAt = now;
            }
            if (called.there && !called.closer && now - called.thereAt > NO_HAND_TICKS) {
                // It came and no hand did: the arm does not reach it there, so it comes closer still.
                called.closer = true;
                if (gap > CLOSEST || beside != null) {
                    called.there = false;
                    called.closest = left;
                    called.progressAt = now;
                }
            }
            double arrived = called.closer || otherGround ? CLOSEST : arrived(pokemon);
            if (called.there ? gap <= called.stood + FOLLOW_AGAIN : gap <= arrived && beside == null) {
                // At the hand: it stands and looks up at the player until the hand comes or the call runs out.
                if (!called.there) {
                    called.there = true;
                    called.thereAt = now;
                    called.stood = Math.max(gap, arrived);
                }
                keep(pokemon, player);
                continue;
            }
            if (called.there) {
                // The player stepped back: it follows again, from here.
                called.there = false;
                called.closest = left;
                called.progressAt = now;
            } else if (left < called.closest - PROGRESS) {
                called.closest = left;
                called.progressAt = now;
            } else if (now - called.progressAt > STUCK_TICKS) {
                // Something in the way its path did not know of: it gets no nearer.
                if (!standsNear(called, pokemon, player, gap)) {
                    giveUp(pokemon, player, now);
                    it.remove();
                }
                continue;
            }
            Home home = HOMES.get(pokemon);
            if (home != null && !withinLeash(home, pokemon.position(), LEASH)) {
                // As far from where it stood as it goes: it stops at the hand if the hand is near, else looks.
                if (!standsNear(called, pokemon, player, gap)) {
                    giveUp(pokemon, player, now);
                    it.remove();
                }
                continue;
            }
            double pace = Math.hypot(pokemon.getX() - pokemon.xo, pokemon.getZ() - pokemon.zo);
            double most = Mth.lerp(Mth.clamp((left - (beside == null ? arrived : 0.0)) / SLOW_OVER, 0.0, 1.0),
                    END_PACE, MAX_PACE);
            if (pace > most) {
                called.speed = Math.max(LEAST_SPEED, called.speed * Math.max(0.75, most / pace));
            }
            if (!walk(pokemon, player, beside != null ? beside : player.blockPosition(), called.speed)
                    && !standsNear(called, pokemon, player, gap)) {
                // A fence, water, a ditch or a long way round, and it is as near as it gets: it cannot come.
                giveUp(pokemon, player, now);
                it.remove();
            }
        }
    }

    /**
     * One tick of the walk up: no walk target of its brain's (a herd's or a wander's), Cobblemon's pause between walks,
     * eyes on the player, and the path to the player's own block or the one beside it (the navigation keeps the path it
     * has while that block is the same, so this costs a path only when the player moves). The path ends on that block,
     * not a block short of it as a path to an entity would: where it stops is {@link #arrived}'s. False when no way brings
     * it nearer.
     */
    private static boolean walk(PokemonEntity pokemon, ServerPlayer player, BlockPos to, double speed) {
        PathNavigation navigation = pokemon.getNavigation();
        Path path = navigation.createPath(to, 0);
        Vec3 last = null;
        if (path == null || path.getNodeCount() == 0) {
            // No path this tick (in the air mid-hop, just spawned): tried again the next; the stuck check ends it.
            path = null;
        } else if (path.canReach()) {
            if (length(path) > Math.sqrt(pokemon.blockPosition().distSqr(to)) + DETOUR) {
                return false;
            }
            Vec3 middle = Vec3.atBottomCenterOf(to);
            if (!to.equals(player.blockPosition()) && middle.subtract(pokemon.position()).horizontalDistance() < 1.0) {
                // Onto the player's ground: a path counts as walked before the body has left the edge of the step, so
                // the last bit goes straight to the middle of the block.
                last = middle;
            }
        } else {
            // Something in the way (a fence, water it does not cross): as near as it gets on its own level or above,
            // never down to where it could not climb out of (a ditch).
            Node end = path.getEndNode();
            if (end == null || end.y < pokemon.getBlockY()) {
                return false;
            }
            Vec3 side = side(pokemon, end.asBlockPos(), player);
            double left = side.subtract(pokemon.position()).horizontalDistance();
            if (left < 0.1 || side.distanceToSqr(player.position()) >= pokemon.distanceToSqr(player)) {
                return false;
            }
            if (left < 1.0) {
                // The path's last point counts as reached half a block before it (a small one stopped a block short
                // of the fence): the last bit straight, within the last block, up to the side that faces the player.
                last = side;
            }
        }
        Brain<PokemonEntity> brain = pokemon.getBrain();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.setMemoryWithExpiry(CobblemonMemories.PATH_COOLDOWN, true, MEMORY_TICKS);
        brain.setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), MEMORY_TICKS);
        if (last != null) {
            navigation.stop();
            pokemon.getMoveControl().setWantedPosition(last.x, last.y, last.z, speed);
        } else if (path != null) {
            navigation.moveTo(path, speed);
        }
        return true;
    }

    /**
     * The free block on the player's ground beside the player that is nearest the Pokemon and that it fits into: where it
     * steps down (or up) to. Null when there is none; it then comes as near as it can on its own ground.
     */
    private static BlockPos beside(PokemonEntity pokemon, ServerPlayer player) {
        // Half a block up: a player on a slab stands within the slab's own block.
        BlockPos at = BlockPos.containing(player.getX(), player.getY() + 0.5, player.getZ());
        BlockPos best = null;
        double nearest = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) {
            double floor = WalkNodeEvaluator.getFloorLevel(player.level(), pos);
            Vec3 stand = new Vec3(pos.getX() + 0.5, floor, pos.getZ() + 0.5);
            double distance = pokemon.position().distanceToSqr(stand);
            AABB there = pokemon.getDimensions(pokemon.getPose()).makeBoundingBox(stand);
            if (pos.equals(at) || Math.abs(floor - player.getY()) > OTHER_GROUND || distance >= nearest
                    || player.level().getBlockState(pos.below()).getCollisionShape(player.level(), pos.below()).isEmpty()
                    || !player.level().noCollision(pokemon, there)) {
                continue;
            }
            nearest = distance;
            best = pos.immutable();
        }
        return best;
    }

    /** How far a path still goes (blocks). */
    private static double length(Path path) {
        double length = 0.0;
        for (int i = path.getNextNodeIndex(); i + 1 < path.getNodeCount(); i++) {
            length += path.getNode(i).distanceTo(path.getNode(i + 1));
        }
        return length;
    }

    /** Where in a block the Pokemon stands nearest the player, its body inside the block. */
    private static Vec3 side(PokemonEntity pokemon, BlockPos block, ServerPlayer player) {
        double half = Math.min(pokemon.getBbWidth() * 0.5, 0.5);
        return new Vec3(Mth.clamp(player.getX(), block.getX() + half, block.getX() + 1.0 - half), block.getY(),
                Mth.clamp(player.getZ(), block.getZ() + half, block.getZ() + 1.0 - half));
    }

    /** As near as it gets, and near enough for the arm: it stands there as at the hand. */
    private static boolean standsNear(Called called, PokemonEntity pokemon, ServerPlayer player, double gap) {
        if (gap > NEAR_ENOUGH) {
            return false;
        }
        called.there = true;
        called.closer = true;
        called.stood = gap;
        keep(pokemon, player);
        return true;
    }

    /**
     * A called Pokemon that cannot come: it stops, stands a moment looking at the player and then goes its way; the
     * player's calls from the same block do not start it again meanwhile (the held key calls twice a second).
     */
    private static void giveUp(PokemonEntity pokemon, ServerPlayer player, int now) {
        pokemon.getNavigation().stop();
        Brain<PokemonEntity> brain = pokemon.getBrain();
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.setMemoryWithExpiry(CobblemonMemories.PATH_COOLDOWN, true, GIVEN_UP_LOOK);
        GIVEN_UP.put(pokemon, new GivenUp(player, player.blockPosition(), now + GIVEN_UP_LOOK, now + GIVEN_UP_TICKS));
    }

    /** Whether this Pokemon gave up coming to this player, who has not moved from that block since. */
    private static boolean givenUp(PokemonEntity pokemon, ServerPlayer player, int now) {
        GivenUp given = GIVEN_UP.get(pokemon);
        return given != null && given.player == player && now < given.until
                && given.from.equals(player.blockPosition());
    }

    /** The call is over without a hand: a walk to the player still on stops; whatever it does next is its own. */
    private static void stopWalking(PokemonEntity pokemon, Called called) {
        if (!called.there && !HELD.containsKey(pokemon)) {
            pokemon.getNavigation().stop();
        }
    }

    private static boolean calledByAnother(PokemonEntity pokemon, ServerPlayer player) {
        for (Map.Entry<ServerPlayer, Called> entry : CALLED.entrySet()) {
            if (entry.getKey() != player && entry.getValue().pokemon == pokemon) {
                return true;
            }
        }
        return false;
    }

    /** Where a called Pokemon stops if the hand has not met it yet (blocks of ground, see {@link #ARRIVED_SMALL}). */
    static double arrived(PokemonEntity pokemon) {
        return Mth.clampedMap(pokemon.getBbHeight(), SMALL, TALL, ARRIVED_SMALL, ARRIVED);
    }

    /** Level ground between the player's feet and the Pokemon's box (blocks). */
    static double gap(PokemonEntity pokemon, Entity player) {
        AABB box = pokemon.getBoundingBox();
        double dx = Mth.clamp(player.getX(), box.minX, box.maxX) - player.getX();
        double dz = Mth.clamp(player.getZ(), box.minZ, box.maxZ) - player.getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    private static void hold(ServerPlayer player, PokemonEntity pokemon, int now) {
        Hold current = HELD.get(pokemon);
        if (current != null && current.player == player) {
            current.until = -1;
            return;
        }
        if (current != null || !mayHold(pokemon, player)) {
            // Someone else's hand came first: it keeps the hold.
            return;
        }
        HELD.put(pokemon, new Hold(player, now));
        GIVEN_UP.remove(pokemon);
        keep(pokemon, player);
    }

    private static void release(ServerPlayer player, int pokemonId, int now) {
        for (Map.Entry<PokemonEntity, Hold> entry : HELD.entrySet()) {
            Hold hold = entry.getValue();
            if (hold.player == player && entry.getKey().getId() == pokemonId && hold.until < 0) {
                hold.until = now + LINGER;
            }
        }
    }

    /**
     * One tick of the hold: no walk, Cobblemon's pause between walks, eyes on the player. The step under way stops too:
     * without its path the move control would still walk it on to the path's next point.
     */
    private static void keep(PokemonEntity pokemon, ServerPlayer player) {
        pokemon.getNavigation().stop();
        pokemon.getMoveControl().setWantedPosition(pokemon.getX(), pokemon.getY(), pokemon.getZ(), 0.0);
        Brain<PokemonEntity> brain = pokemon.getBrain();
        // A memory the Pokemon's brain does not have is ignored by the brain, so this is safe for every species.
        brain.eraseMemory(MemoryModuleType.WALK_TARGET);
        brain.setMemoryWithExpiry(CobblemonMemories.PATH_COOLDOWN, true, MEMORY_TICKS);
        brain.setMemoryWithExpiry(MemoryModuleType.LOOK_TARGET, new EntityTracker(player, true), MEMORY_TICKS);
        pokemon.getLookControl().setLookAt(player, 30.0F, 30.0F);
    }

    private static void relay(ServerLevel level, ServerPlayer player, PetRelayPayload relay) {
        for (ServerPlayer watcher : level.players()) {
            if (watcher != player && watcher.distanceToSqr(player) <= SEEN_FROM * SEEN_FROM) {
                ModNetwork.sendToPlayer(watcher, relay);
            }
        }
    }

    /** What the others were last told about this player's hand, and how often this second it petted and called. */
    private static final class Hand {
        private boolean on;
        private int second = -1;
        private int count;
        private int callSecond = -1;
        private int calls;

        private boolean flooding(int now) {
            if (now != second) {
                second = now;
                count = 0;
            }
            return ++count > PER_SECOND;
        }

        private boolean callFlooding(int now) {
            if (now != callSecond) {
                callSecond = now;
                calls = 0;
            }
            return ++calls > CALLS_PER_SECOND;
        }
    }

    /** A Pokemon called to a player's hand: since when, until when, at the hand yet, and how its walk goes. */
    private static final class Called {
        private final PokemonEntity pokemon;
        private final int since;
        private int until;
        private boolean there;
        private int thereAt;
        /** It stood at the hand and none came: it comes closer than it would (once it is as near as it gets, for good). */
        private boolean closer;
        /** How far from the player it stood still at the hand: it follows once the player is a step farther. */
        private double stood;
        private double closest;
        private int progressAt;
        private double speed = CALL_SPEED;
        /** The block beside the player it steps down or up to, and the player's own block it was looked for from. */
        private BlockPos beside;
        private BlockPos besideOf;
        private boolean stepping;

        /** Looked for once for each block the player stands on, so the way there stays the same while it walks. */
        private BlockPos beside(PokemonEntity pokemon, ServerPlayer player) {
            BlockPos at = player.blockPosition();
            if (!at.equals(besideOf)) {
                besideOf = at;
                beside = PetRelay.beside(pokemon, player);
            }
            return beside;
        }

        private Called(PokemonEntity pokemon, int since, double gap) {
            this.pokemon = pokemon;
            this.since = since;
            closest = gap;
            progressAt = since;
        }
    }

    /** Where a called Pokemon stood when the calls on it began, kept until this tick. */
    private static final class Home {
        private final Vec3 at;
        private int until;

        private Home(Vec3 at) {
            this.at = at;
        }
    }

    /** A Pokemon that could not come to a player's hand: called from this block, looks until, holds until this tick. */
    private record GivenUp(ServerPlayer player, BlockPos from, int lookUntil, int until) {
    }

    /** The client's call of a Pokemon to the hand: a click a little beyond the arm. */
    public record Call(int pokemonId) implements CustomPacketPayload {
        public static final Type<Call> TYPE = new Type<>(HandsOnCobblemon.id("touch_call"));
        public static final StreamCodec<FriendlyByteBuf, Call> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Call::pokemonId,
                Call::new);

        @Override
        public Type<Call> type() {
            return TYPE;
        }
    }

    /** A Pokemon kept still for one player: since when, and until when once the hand left (-1 while it is on). */
    private static final class Hold {
        private final ServerPlayer player;
        private final int since;
        private int until = -1;

        private Hold(ServerPlayer player, int since) {
            this.player = player;
            this.since = since;
        }
    }
}
