package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.diegesis.api.client.WorldHead;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.PetRelay;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Petting a Pokemon: the use key with an empty main hand on a Pokemon the crosshair reaches, when nothing else took the
 * click. Cobblemon has nothing on that click (its wheel is on sneak, its items need an item in hand), so the click still
 * goes to the server unchanged; petting only starts when the game did nothing with it. A click pats once, holding keeps
 * stroking, more clicks keep the hand on. Sneaking pets too, except where sneaking with the use key is Cobblemon's: its
 * interaction wheel on one's own Pokemon, a ride on another player's that can be ridden. Purely a picture: nothing about
 * the Pokemon changes.
 *
 * <p>The player never moves for it: no step, no turn, and in first person the view stays exactly where the mouse left
 * it; the arm does all of it. Reach is the arm's real length from where the player stands, with the body bending,
 * kneeling or sitting down ({@link PetBody}); the arm never grows in third person. Wherever on a Pokemon the click lands,
 * the hand goes to its head; only a very big one, whose head no arm reaches from the ground it stands on, is stroked on
 * its side ({@link PetSpot#veryBig}). A Pokemon beyond the arm gets no hand at all: it only looks at the player, and the
 * player sees it has to step closer.
 *
 * <p>The hand follows the head while the Pokemon looks round, turns or shifts, for as long as the arm reaches it: once
 * begun, neither a head that turns to the player nor one that nods out of the view ends it. It lets go, and goes back
 * from where it was, when the Pokemon walks off or the player looks away from it.
 *
 * <p>With tracked hands (VR) the player's own hand does it, without the key ({@link VrPetting}); the key stays for Pokemon
 * it does not reach. There the Pokemon answers alone: no arm is drawn making the strokes.
 */
public final class Petting {
    /**
     * A hand already out lets go when the arm is {@link PetBody#KEEPS_SHORT} short of the spot, or when the player looks
     * away: the spot this far from the middle of the view (cosine of 40 degrees, just past the default view's top and
     * bottom edges) and the Pokemon itself this far from it too (cosine of 15 degrees). A player who still looks at the
     * Pokemon keeps the hand on its head, wherever that head is in the view.
     */
    private static final double LOSE_ANGLE_COS = 0.766;
    private static final double LOOK_AT_COS = 0.966;
    /**
     * A head may be out of the arm's reach this long (ticks) before the hand lets go, as long as it is not farther than
     * this (blocks): a Pokemon touched from the side turns to the player, and a long neck swings its head round.
     */
    private static final float SWINGS = 12.0F;
    private static final double SWINGS_WITHIN = 1.0;
    /** A Pokemon that has walked this far (blocks) from where it stood when the hand got onto it is let go. */
    private static final double WALK_OFF = 0.35;
    /** A click on a Pokemon out of reach: it looks at the player this long (ticks), and nothing else happens. */
    private static final float NOTICE_TICKS = 40.0F;
    /**
     * A click out of reach on a wild Pokemon or one's own: it is called to the hand and the click waits this long (ticks)
     * for it to come within the arm (the server's call lasts as long).
     */
    private static final float WAIT_CALLED = 100.0F;
    /** The held key calls again this often (ticks), so the server keeps the call on. */
    private static final float CALL_AGAIN = 10.0F;
    /**
     * A called Pokemon that moved more than this a tick (blocks) within the last {@link #COMING_TICKS} is still coming
     * (its steps have pauses): the hand waits for a sure reach.
     */
    private static final double COMING = 0.02;
    private static final float COMING_TICKS = 8.0F;
    /**
     * While it comes, the hand waits until it reaches with at most this step (blocks): the Pokemon walks on into an
     * easy kneel instead of the player lunging out flat at the arm's farthest. Once it stands, any reach goes.
     */
    private static final double EASY_STEP = 0.15;
    /**
     * In first person the wait for an easy reach lasts only while the head is this near the middle of the view (cosine of
     * 24 degrees): coming closer it sinks in the view, and the hand goes before it sinks to the bottom edge (32 degrees).
     */
    private static final double EASY_VIEW_COS = 0.9135;
    /**
     * A waiting click (its Pokemon called to the hand, or a hand going back) is answered only while the spot is this near
     * the middle of the view (cosine of 32 degrees, inside the default view's top and bottom edges) or the player looks
     * at the Pokemon: one that came round to the player's side waits for the player to turn to it.
     */
    private static final double IN_VIEW_COS = 0.848;
    /**
     * A very big one's side pointed at higher than the arm reaches is stroked lower: tried this much lower each time
     * (blocks), down to this share of its height; from lower ground further down, to the height of the player's chest.
     */
    private static final double LOWER_STEP = 0.15;
    private static final double LOWEST = 0.35;
    private static final double LOWEST_OF_ALL = 0.1;
    private static final double CHEST = 1.2;
    /**
     * A click that cannot be answered at once waits this long (ticks) and is tried again every tick: a Pokemon still
     * coming out of its ball, another petting getting up, a hand going back that cannot turn round from where it is.
     */
    private static final float WAIT_COMING_OUT = 40.0F;
    private static final float WAIT_OTHER = 30.0F;
    /** The hop starts once the lifted hand is clear of the fur (ticks after letting go). */
    private static final float HOP_DELAY = 3.0F;
    /** The Pokemon keeps watching the player this long after the hand is back (ticks). */
    private static final float LOOK_AFTER = 40.0F;
    /** Players around: a gesture whose player wanders off is dropped, and one whose player never arrives. */
    private static final double REMOTE_RANGE = 6.0;
    private static final float REMOTE_WAIT = 60.0F;
    /** Another player whose feet moved this far in a tick (blocks) is walking: its stance ends. */
    private static final double REMOTE_MOVE = 0.03;
    private static final float REMOTE_SETTLE = 8.0F;

    private static final Map<Integer, PetGesture> GESTURES = new HashMap<>();
    private static int ticks;
    private static PokemonEntity clicked;
    private static Vec3 clickedAt;
    private static boolean clickTaken;
    /** Whether the use key was down at the end of the last tick: a click on a key already down is the key's repeat. */
    private static boolean useWasDown;
    /** Whether the click being handled is on a Pokemon still coming out of its ball (it waits for it). */
    private static boolean clickedComingOut;
    /**
     * A Pokemon that slipped from the local hand while the use key was held: the held key does not reach for it again
     * (the hand would go out and back as it walks), a new press does. Cleared when the key is let go.
     */
    private static int slippedFrom = -1;
    /** A click waiting to be answered ({@link #WAIT_OTHER}): the Pokemon, where on it, and until when. */
    private static PokemonEntity pending;
    private static Vec3 pendingOffset = Vec3.ZERO;
    private static float pendingUntil;
    /** Whether the waiting click called its Pokemon to the hand: it waits for it to come. */
    private static boolean pendingCalled;
    /** The Pokemon last called to the hand, and when. */
    private static int calledId = -1;
    private static float calledAt;
    /** When the Pokemon last called was last seen moving. */
    private static float calledMovedAt = -1000.0F;
    /**
     * Whether the game asked anything of the click ({@link #noteResult}), and whether the click was on the game's own pick:
     * on the game's pick the game always asks the Pokemon, so no question means another mod cancelled the click first
     * (NeoForge's use-key event returns from the click) and the click is that mod's, not a pet.
     */
    private static boolean clickAnswered;
    private static boolean clickOnGamePick;
    /** Whether the game has ever reported a click's result: the guard above trusts the hook only once it has seen it. */
    private static boolean hookSeen;
    /** The Pokemon the server would not let the hand onto (angry), and until when clicks on it start nothing. */
    private static int refusedId = -1;
    /** The server's own {@link HandsOnConfig#PET_WILD}, told at the join. */
    private static boolean serverPetsWild = true;
    private static float refusedUntil;
    /** How long (ticks) a refused Pokemon is not reached for again. */
    private static final float REFUSED_TICKS = 60.0F;
    /** What became of the last use click on a Pokemon, or why it started nothing (debug log). */
    static String clickOutcome = "";
    /** Why the local hand last left a Pokemon other than by the key let go (debug log). */
    static String endOutcome = "";
    private static final String LOOKED_AWAY = "the player looked away";
    /** Why {@link #assess} found no start at the last place it was asked about. */
    static String assessMiss = "";

    /** The hand's start from where the player stands: the spot, the stance and the step it takes (blocks). */
    private record Start(PetSpot spot, PetBody.Stance stance, double step) {
    }

    /**
     * How the hand looks for its spot: the head, or the side at a point (from the Pokemon's feet), and the start's
     * threshold strict or, as the last resort, {@link PetBody#STARTS_SHORT}.
     */
    record Aim(boolean head, Vec3 offset, boolean lenient) {
    }

    private Petting() {
    }

    /** The animation clock: game ticks, so the gesture stops with the game when it pauses. */
    static float now(float partialTick) {
        return ticks + partialTick;
    }

    static int tickCount() {
        return ticks;
    }

    static PetGesture of(Entity actor) {
        return GESTURES.get(actor.getId());
    }

    /** The gestures on one Pokemon (usually none or one). */
    static List<PetGesture> on(Entity pokemon) {
        List<PetGesture> found = new ArrayList<>(1);
        for (PetGesture gesture : GESTURES.values()) {
            if (gesture.targetId == pokemon.getId()) {
                found.add(gesture);
            }
        }
        return found;
    }

    static boolean isTouched(Entity entity) {
        if (GESTURES.isEmpty()) {
            return false;
        }
        for (PetGesture gesture : GESTURES.values()) {
            if (gesture.targetId == entity.getId()) {
                return true;
            }
        }
        return false;
    }

    /** Start of the game's use click: remembers a Pokemon that could be petted if the click goes unused. */
    public static void beforeUse(Minecraft minecraft) {
        clicked = null;
        clickTaken = false;
        clickAnswered = false;
        clickedComingOut = false;
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || minecraft.screen != null || !HandsOnConfig.on(HandsOnConfig.PETTING)) {
            return;
        }
        // The game's pick first; where it found no entity, the Pokemon under the crosshair as the player sees it.
        EntityHitResult hit = minecraft.hitResult instanceof EntityHitResult entityHit ? entityHit
                : canPet(player) ? PetAim.pick(minecraft, player) : null;
        if (hit == null || !(hit.getEntity() instanceof PokemonEntity pokemon)) {
            return;
        }
        boolean comingOut = comingOut(pokemon);
        String refused = !canPet(player) ? "the player cannot pet now"
                : !canBePetted(pokemon) && !comingOut ? "the Pokemon cannot be petted now"
                : !isAllowed(pokemon) ? "wild Pokemon are not petted"
                : isRefused(pokemon) ? "the server refused it (angry)"
                : player.isShiftKeyDown() && !sneakIsFree(player, pokemon) ? "sneak-use is Cobblemon's here" : null;
        if (refused != null) {
            outcome("refused: " + refused);
            return;
        }
        clicked = pokemon;
        clickedAt = hit.getLocation();
        clickedComingOut = comingOut;
        clickOnGamePick = minecraft.hitResult == hit;
    }

    /** Every result the game gets for the click: one that did something means the click was not ours. */
    public static void noteResult(InteractionResult result) {
        clickAnswered = true;
        hookSeen = true;
        if (clicked != null && result.consumesAction()) {
            clickTaken = true;
        }
    }

    /** End of the use click: if nothing used it, the hand goes out to the Pokemon. */
    public static void afterUse(Minecraft minecraft) {
        PokemonEntity pokemon = clicked;
        clicked = null;
        LocalPlayer player = minecraft.player;
        if (pokemon == null || player == null) {
            return;
        }
        // A new click answers itself: an older one still waiting is dropped.
        pending = null;
        String refused = clickTaken ? "the game used the click"
                : hookSeen && clickOnGamePick && !clickAnswered ? "the click was cancelled before the game asked the Pokemon"
                : minecraft.screen != null ? "a screen opened"
                : player.isUsingItem() ? "an item is in use" : player.swinging && player.swingTime < 0 ? "a hand swung"
                : null;
        if (refused != null) {
            outcome("refused: " + refused);
            return;
        }
        if (clickedComingOut) {
            pend(pokemon, clickedAt, WAIT_COMING_OUT);
            outcome("waits for it to come out of its ball");
            return;
        }
        start(minecraft, player, pokemon, clickedAt, !useWasDown, false, false);
    }

    /**
     * A click on a Pokemon nothing else took. {@code fresh}: a new press, not the held key's repeat; {@code retry}: a
     * waiting click tried again; {@code called}: that click called the Pokemon to the hand.
     */
    private static void start(Minecraft minecraft, LocalPlayer player, PokemonEntity pokemon, Vec3 pointed,
                              boolean fresh, boolean retry, boolean called) {
        float now = now(0.0F);
        if (!fresh && !retry && pokemon.getId() == slippedFrom) {
            outcome("refused: it slipped from the hand, the key is still held");
            return;
        }
        PetGesture current = GESTURES.get(player.getId());
        if (current != null && current.isByPalm() && current.isReaching()) {
            outcome("the player's own hand is on a Pokemon");
            return;
        }
        if (current != null) {
            if (current.targetId != pokemon.getId()) {
                if (retry || fresh) {
                    // A new click on another Pokemon: this one is let go, the player gets up, the click waits for it.
                    if (!retry) {
                        letGoOf(current, now);
                    }
                    pend(pokemon, pointed, WAIT_OTHER);
                    outcome("waits for the other petting to end");
                } else {
                    // The held key passing over another Pokemon does not switch.
                    outcome("refused: the key is held from another Pokemon");
                }
            } else if (!current.isReaching()) {
                String lost = outOfReach(current, player, pokemon);
                if (lost != null) {
                    // Cannot turn round from here (the Pokemon hopped or turned, the player looked away): the player
                    // gets up and the click starts anew once it is up.
                    if (!retry) {
                        letGoOf(current, now);
                    }
                    pend(pokemon, pointed, WAIT_OTHER);
                    outcome("waits: going back, " + lost);
                    return;
                }
                // Pressed again while the hand goes back: it turns round from where it is.
                current.holdAgain(now);
                PetReaction.cancelHop(pokemon.getId(), now);
                TouchSync.sendLocal(pokemon.getId(), true);
                outcome("the hand turns round");
            } else if (fresh) {
                // A new click while stroking: one more pat, carried on.
                current.extend(now);
                outcome("one more pat");
            } else {
                outcome("stroking on (key held)");
            }
            return;
        }
        Vec3 offset = pointed.subtract(pokemon.position());
        Found found = reach(player, player.yBodyRot, pokemon, offset);
        boolean beingCalled = called || calledId == pokemon.getId() && now - calledAt < WAIT_CALLED;
        // Asked every tick of the wait, so a pause between its steps still counts as coming.
        boolean coming = beingCalled && coming(pokemon, now);
        if (found != null && coming && (found.aim().lenient() || waitsForEasyReach(minecraft, player, pokemon, found))) {
            // Still walking up: it comes closer by itself, so the hand waits for an easy reach, not the farthest.
            assessMiss = String.format(Locale.ROOT, "it is still coming (step %.2f)", found.start().step());
            found = null;
        }
        if (found != null && retry && !inView(player, found.start().spot().pointFrom(pokemon, 1.0F, player.position()),
                pokemon, IN_VIEW_COS)) {
            assessMiss = "the player does not look at it";
            found = null;
        }
        if (found == null) {
            // Beyond the arm: no hand, no pose. The Pokemon looks at the player, so the click is answered; a wild one or
            // the player's own is called and walks up, and the click waits for it. A held key pets once it is in reach.
            PetReaction.look(pokemon.getId(), player.getId(), now + NOTICE_TICKS);
            if (retry ? called : mayCall(player, pokemon)) {
                if (!retry && (calledId != pokemon.getId() || now - calledAt >= CALL_AGAIN || fresh)) {
                    call(player, pokemon, now);
                }
                pend(pokemon, pointed, WAIT_CALLED);
                pendingCalled = true;
                outcome("out of reach, called to the hand: " + assessMiss);
            } else {
                outcome("out of reach, it looks at the player: " + assessMiss);
            }
            return;
        }
        outcome("petting" + (found.aim().lenient()
                ? " (" + (found.aim().head() ? "" : "side, ") + "last resort)" : ""));
        PetGesture gesture = new PetGesture(player.getId(), pokemon.getId(), true, found.start().spot(),
                found.start().stance(), now, false);
        GESTURES.put(player.getId(), gesture);
        PetReaction.cancelHop(pokemon.getId(), now);
        TouchSync.sendLocal(pokemon.getId(), true);
    }

    /** Calls the Pokemon to the hand: it looks at the player, and the server walks it up if it may. */
    static void call(LocalPlayer player, PokemonEntity pokemon, float now) {
        PetReaction.look(pokemon.getId(), player.getId(), now + NOTICE_TICKS);
        ModNetwork.sendToServer(new PetRelay.Call(pokemon.getId()));
        if (calledId != pokemon.getId()) {
            calledMovedAt = -1000.0F;
        }
        calledId = pokemon.getId();
        calledAt = now;
    }

    /** Whether this Pokemon was called a moment ago and the call may still be on. */
    static boolean isCalled(PokemonEntity pokemon) {
        return calledId == pokemon.getId() && now(0.0F) - calledAt < WAIT_CALLED;
    }

    /**
     * The player's own hand has begun to pet this Pokemon. A gesture of the use key on it goes over to the hand; one on
     * another Pokemon ends first, and the hand asks again until it has.
     */
    static void byHand(LocalPlayer player, PokemonEntity pokemon, PetSpot spot) {
        float now = now(0.0F);
        PetGesture gesture = GESTURES.get(player.getId());
        if (gesture != null && gesture.targetId != pokemon.getId()) {
            if (gesture.isReaching()) {
                letGoOf(gesture, now);
            }
            if (gesture.contact(now) > 0.0F) {
                return;
            }
            gesture = null;
        }
        boolean fresh = gesture == null;
        boolean told = !fresh && gesture.isReaching();
        if (fresh) {
            gesture = new PetGesture(player.getId(), pokemon.getId(), true, spot, PetBody.Stance.KNEEL, now, false);
            GESTURES.put(player.getId(), gesture);
        }
        gesture.toPalm(now, fresh);
        pending = null;
        PetReaction.cancelHop(pokemon.getId(), now);
        if (!told) {
            TouchSync.sendLocal(pokemon.getId(), true);
        }
    }

    /** A start that reaches from where the player stands, and how its spot was looked for. */
    private record Found(Start start, Aim aim) {
    }

    /**
     * The first way to look for the spot ({@link #aims}) that the arm reaches from where the player stands. Null when none
     * does, the last reason in {@link #assessMiss}. Where the spot is in the view does not matter: the crosshair is on the
     * Pokemon, and a click on it pets its head.
     */
    private static Found reach(Player player, float bodyYaw, PokemonEntity pokemon, Vec3 offset) {
        for (Aim aim : aims(player, pokemon, offset)) {
            Start start = assess(player, bodyYaw, pokemon, aim);
            if (start != null) {
                return new Found(start, aim);
            }
        }
        return null;
    }

    /**
     * The ways to look for the spot, in order: the head, and the same with the last resort's threshold; it is that or out
     * of reach. Only on a very big Pokemon also the side, where the player pointed and then ever lower.
     */
    private static List<Aim> aims(Player player, PokemonEntity pokemon, Vec3 offset) {
        List<Aim> aims = new ArrayList<>();
        if (PetSpot.headFirst(pokemon, player)) {
            aims.add(new Aim(true, offset, false));
            aims.add(new Aim(true, offset, true));
        }
        if (!PetSpot.sideAllowed(pokemon, player)) {
            return aims;
        }
        aims.add(new Aim(false, offset, false));
        double height = pokemon.getBbHeight();
        double lowest = Math.min(height * LOWEST, Math.max(height * LOWEST_OF_ALL,
                player.getY() + CHEST * player.getScale() - pokemon.getY()));
        for (double drop = 0.0; offset.y - drop >= lowest || drop == 0.0; drop += LOWER_STEP) {
            aims.add(new Aim(false, new Vec3(offset.x, Math.max(offset.y - drop, lowest), offset.z), true));
        }
        return aims;
    }

    /** What the hand would do from where the player stands, as it looks now: null when it cannot reach the spot. */
    private static Start assess(Player player, float bodyYaw, PokemonEntity pokemon, Aim aim) {
        Vec3 feet = player.position();
        PetSpot spot = aim.head() ? PetSpot.head(player)
                : PetSpot.side(pokemon, player, player.getEyePosition(), pokemon.position().add(aim.offset()), 1.0F);
        Vec3 point = spot.pointFrom(pokemon, 1.0F, feet);
        boolean right = player.getMainArm() == HumanoidArm.RIGHT;
        double scale = player.getScale();
        PetBody.Stance stance = stanceFor(pokemon, spot, feet, bodyYaw, scale, right);
        PetBody body = PetBody.solve(feet, bodyYaw, scale, point, right, stance, 1.0F);
        if (!body.reached && !(aim.lenient() && body.shortBy <= PetBody.STARTS_SHORT * scale)) {
            assessMiss = String.format(Locale.ROOT, "the arm is %.2f short (%s, %s)", body.shortBy,
                    stance, spot.onHead ? "head" : "flank");
            return null;
        }
        return new Start(spot, stance, body.scoot);
    }

    /** The stance for a player standing at {@code feet}: seated by a small Pokemon only when the seated arm reaches it. */
    private static PetBody.Stance stanceFor(PokemonEntity pokemon, PetSpot spot, Vec3 feet, float bodyYaw, double scale,
                                            boolean right) {
        Vec3 point = spot.pointFrom(pokemon, 1.0F, feet);
        PetBody.Stance stance = PetBody.stance(feet, scale, point, spot.onHead);
        if (stance == PetBody.Stance.SIT
                && !PetBody.solve(feet, bodyYaw, scale, point, right, PetBody.Stance.SIT, 1.0F).reached) {
            return PetBody.Stance.KNEEL;
        }
        return stance;
    }

    /**
     * Sneaking, the use key on a Pokemon may be Cobblemon's: on one's own it opens the interaction wheel (shoulder, held
     * item, riding), on another player's that can be ridden it mounts. Only elsewhere (a wild one, another's that cannot
     * be ridden) does a sneaking click pet.
     */
    private static boolean sneakIsFree(LocalPlayer player, PokemonEntity pokemon) {
        UUID owner = pokemon.getOwnerUUID();
        if (owner == null) {
            return true;
        }
        if (owner.equals(player.getUUID())) {
            return false;
        }
        return !pokemon.ifRidingAvailableSupply(false, (behaviour, settings, state) -> true);
    }

    /** Another player's hand, as the server passed it on: it waits until that player has stepped in. */
    static void remote(Entity actor, PokemonEntity pokemon, boolean active) {
        float now = now(0.0F);
        PetGesture current = GESTURES.get(actor.getId());
        if (!active) {
            if (current != null && current.targetId == pokemon.getId()) {
                if (current.isWaiting()) {
                    current.breakOff(now);
                } else {
                    current.letGo(now);
                }
            }
            return;
        }
        if (current != null) {
            if (current.targetId == pokemon.getId() && !current.isReaching()) {
                current.holdAgain(now);
                PetReaction.cancelHop(pokemon.getId(), now);
            }
            return;
        }
        GESTURES.put(actor.getId(), new PetGesture(actor.getId(), pokemon.getId(), false, PetSpot.head(actor),
                PetBody.Stance.KNEEL, now, true));
    }

    /**
     * Where another player's hand goes and how, once the arm reaches: the head, or a very big one's side at the point of
     * the box nearest that player's eyes. Null while it does not reach.
     */
    private static Start remoteStart(Player actor, PokemonEntity pokemon) {
        Vec3 eye = actor.getEyePosition();
        AABB box = pokemon.getBoundingBox();
        Vec3 nearest = new Vec3(Mth.clamp(eye.x, box.minX, box.maxX), Mth.clamp(eye.y, box.minY, box.maxY),
                Mth.clamp(eye.z, box.minZ, box.maxZ));
        Found found = reach(actor, actor.yBodyRot, pokemon, nearest.subtract(pokemon.position()));
        return found == null ? null : found.start();
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.isPaused()) {
            return;
        }
        ticks++;
        if (minecraft.level == null || minecraft.player == null) {
            GESTURES.clear();
            VrPetting.forget();
            PetEyes.clear();
            PetReaction.clear();
            useWasDown = false;
            slippedFrom = -1;
            // A waiting click holds its Pokemon and with it the world just left.
            pending = null;
            serverPetsWild = true;
            return;
        }
        float now = now(0.0F);
        PetEyes.forget(now);
        VrPetting.tick(minecraft, minecraft.player);
        Iterator<PetGesture> it = GESTURES.values().iterator();
        while (it.hasNext()) {
            PetGesture gesture = it.next();
            Entity actor = minecraft.level.getEntity(gesture.actorId);
            if (actor == null || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)
                    || pokemon.isRemoved()) {
                if (gesture.local) {
                    TouchSync.sendLocal(gesture.targetId, false);
                }
                it.remove();
                continue;
            }
            boolean wasReaching = gesture.isReaching();
            if (gesture.isWaiting()) {
                stepIn(gesture, actor, pokemon, now);
            } else if (gesture.isByPalm()) {
                byPalm(gesture, minecraft.player, pokemon, now);
            } else if (moved(gesture, actor, now)) {
                ended(gesture, "the player moved or was hurt");
                gesture.quit(now);
            } else if (!canBePetted(pokemon) || lost(gesture, actor, pokemon, now)) {
                if (gesture.local && gesture.isReaching() && !gesture.touched() && canBePetted(pokemon)) {
                    // Lost before the hand got there (the Pokemon stepped on as it was clicked, before the server held
                    // it): the hand comes back and the click is tried anew from where the player stands.
                    outcome("lost on the way, tries again: " + outOfReach(gesture, actor, pokemon));
                    gesture.quit(now);
                    pend(pokemon, gesture.spot.point(pokemon, 1.0F), WAIT_OTHER);
                } else {
                    // The head left the arm or the player looked away: the hand slips off and goes back from where it
                    // was. The held key pets on once the player looks back at a Pokemon that is still there.
                    String why = canBePetted(pokemon) ? outOfReach(gesture, actor, pokemon)
                            : "the Pokemon cannot be petted any more";
                    ended(gesture, why);
                    if (LOOKED_AWAY.equals(why)) {
                        gesture.slipOff(now);
                    } else {
                        slip(minecraft, gesture, now);
                    }
                }
            } else if (walkedOff(gesture, pokemon)) {
                // It walks away under the hand (another player's Pokemon, which the server does not hold): the hand lets
                // go at once and goes back from where it was, instead of riding a head that leaves.
                ended(gesture, "it walked off");
                gesture.walkedOff = true;
                slip(minecraft, gesture, now);
            } else if (gesture.local) {
                if (!canPet(minecraft.player) || minecraft.screen != null || !isAllowed(pokemon)) {
                    gesture.breakOff(now);
                } else if (!minecraft.options.keyUse.isDown()) {
                    gesture.letGo(now);
                }
            }
            if (gesture.palm != null) {
                gesture.palm.tick();
            }
            if (gesture.isReaching() && !gesture.isWaiting()) {
                PetEffects.tick(gesture, pokemon, actor, now);
            }
            if (gesture.local && !gesture.isByPalm()) {
                VrPetting.feelKey(gesture, now);
            }
            gesture.tick(now);
            if (gesture.isReaching() && gesture.touched() && gesture.touchedFeet == null) {
                gesture.touchedFeet = pokemon.position();
            }
            if (wasReaching && !gesture.isReaching()) {
                if (gesture.local) {
                    TouchSync.sendLocal(gesture.targetId, false);
                }
                float strokes = gesture.strokes(now);
                if ((gesture.isByPalm() ? gesture.palm.isAnswered() : strokes > 0.3F) && !gesture.walkedOff) {
                    PetReaction.hop(pokemon.getId(), now + HOP_DELAY, strokes);
                }
            }
            PetReaction.look(pokemon.getId(), actor.getId(), now + LOOK_AFTER);
            if (gesture.isOver(now)) {
                it.remove();
            }
        }
        if (pending != null) {
            retryPending(minecraft, now);
        }
        PetReaction.tick(minecraft.level, now);
        useWasDown = minecraft.options.keyUse.isDown();
        if (!useWasDown) {
            slippedFrom = -1;
        }
    }

    /** The player's own hand is on the Pokemon, for as long as {@link VrPetting} says so and nothing comes between them. */
    private static void byPalm(PetGesture gesture, LocalPlayer player, PokemonEntity pokemon, float now) {
        if (!gesture.isReaching()) {
            return;
        }
        boolean disturbed = player.hurtTime > 0 || !canBePetted(pokemon) || !isAllowed(pokemon);
        if (disturbed) {
            VrPetting.stop();
        }
        if (!VrPetting.isPetting(pokemon)) {
            // No answer for a hand that was struck away, nor from a Pokemon that walked off from under it.
            gesture.walkedOff = disturbed || walkedOff(gesture, pokemon);
            gesture.breakOff(now);
        }
    }

    /** The Pokemon left the hand; for the local hand with the key held, the held key does not reach for it again. */
    private static void slip(Minecraft minecraft, PetGesture gesture, float now) {
        if (gesture.local && gesture.isReaching() && minecraft.options.keyUse.isDown()) {
            slippedFrom = gesture.targetId;
        }
        gesture.slipOff(now);
    }

    /** Keeps a click that cannot be answered yet, from now on for {@code ticks}, or keeps its first deadline. */
    private static void pend(PokemonEntity pokemon, Vec3 pointed, float ticks) {
        if (pending != pokemon) {
            pending = pokemon;
            pendingUntil = now(0.0F) + ticks;
            pendingCalled = false;
        }
        pendingOffset = pointed.subtract(pokemon.position());
    }

    /**
     * Whether a click out of reach calls this Pokemon to the hand: the option is on (the server's own file decides whether
     * the Pokemon walks), and it is wild or the player's own. Another player's only looks.
     */
    static boolean mayCall(LocalPlayer player, PokemonEntity pokemon) {
        UUID owner = pokemon.getOwnerUUID();
        return HandsOnConfig.COME_TO_HAND.get() && (owner == null || owner.equals(player.getUUID()));
    }

    /**
     * Whether the hand waits for a called Pokemon to come closer: its head would need a step now, and it comes on into
     * an easy kneel while still well in view. A big one's side is reached with the step, as one steps up to it.
     */
    private static boolean waitsForEasyReach(Minecraft minecraft, LocalPlayer player, PokemonEntity pokemon,
                                             Found found) {
        Start start = found.start();
        if (!start.spot().onHead || start.stance() == PetBody.Stance.SIT || start.step() <= EASY_STEP) {
            return false;
        }
        if (!minecraft.options.getCameraType().isFirstPerson()) {
            return true;
        }
        Vec3 point = start.spot().pointFrom(pokemon, 1.0F, player.position());
        Look look = Look.of(player);
        return point.subtract(look.eye()).normalize().dot(look.view()) >= EASY_VIEW_COS;
    }

    /** A called Pokemon still walking up: moving now or a moment ago. */
    private static boolean coming(PokemonEntity pokemon, float now) {
        double dx = pokemon.getX() - pokemon.xo;
        double dz = pokemon.getZ() - pokemon.zo;
        if (dx * dx + dz * dz > COMING * COMING) {
            calledMovedAt = now;
        }
        return now - calledMovedAt < COMING_TICKS;
    }

    /** A waiting click is tried again once the Pokemon is out of its ball and the other petting is over. */
    private static void retryPending(Minecraft minecraft, float now) {
        PokemonEntity pokemon = pending;
        LocalPlayer player = minecraft.player;
        if (now > pendingUntil || pokemon.isRemoved() || !canPet(player) || minecraft.screen != null || !isAllowed(pokemon)
                || !canBePetted(pokemon) && !comingOut(pokemon)) {
            pending = null;
            outcome("gave up waiting");
            return;
        }
        if (!canBePetted(pokemon)) {
            return;
        }
        float until = pendingUntil;
        boolean called = pendingCalled;
        pending = null;
        start(minecraft, player, pokemon, pokemon.position().add(pendingOffset), false, true, called);
        if (pending == pokemon) {
            pendingUntil = until;
            pendingCalled = called;
        }
    }

    /** The local hand lets go of its Pokemon at once and the player gets up: a click wants it elsewhere. */
    private static void letGoOf(PetGesture gesture, float now) {
        if (gesture.isReaching()) {
            TouchSync.sendLocal(gesture.targetId, false);
        }
        gesture.quit(now);
    }

    /** Another player's hand, relayed at its start: it goes out once that player is near enough. */
    private static void stepIn(PetGesture gesture, Entity actor, PokemonEntity pokemon, float now) {
        if (!canBePetted(pokemon)) {
            gesture.breakOff(now);
            return;
        }
        Start start = actor instanceof Player player ? remoteStart(player, pokemon) : null;
        if (start != null) {
            gesture.begin(start.spot(), start.stance(), now);
        } else if (now - gesture.noticedAt > REMOTE_WAIT || actor.distanceTo(pokemon) > REMOTE_RANGE) {
            gesture.breakOff(now);
        }
    }

    /**
     * The player walks, jumps or is hurt: the stance ends at once (smoothly). The local player by its movement keys,
     * another by its feet moving.
     */
    private static boolean moved(PetGesture gesture, Entity actor, float now) {
        if (actor instanceof LivingEntity living && living.hurtTime > 0) {
            return true;
        }
        if (gesture.local && actor instanceof LocalPlayer player) {
            return player.input.forwardImpulse != 0.0F || player.input.leftImpulse != 0.0F || player.input.jumping;
        }
        if (now - gesture.startedAt < REMOTE_SETTLE) {
            // Another player's position still eases in for a few ticks after it stopped.
            return false;
        }
        double dx = actor.getX() - actor.xo;
        double dz = actor.getZ() - actor.zo;
        return dx * dx + dz * dz > REMOTE_MOVE * REMOTE_MOVE;
    }

    /**
     * The player's side: a free main hand, not riding, not asleep, not in a battle and not with the Pokedex up. Sneaking
     * is checked against the Pokemon ({@link #sneakIsFree}).
     */
    private static boolean canPet(LocalPlayer player) {
        return player.getMainHandItem().isEmpty() && mayPet(player);
    }

    /** The same whatever the hands hold: a tracked hand answers for itself. */
    static boolean mayPet(LocalPlayer player) {
        return player.isAlive() && !player.isSpectator() && !player.isPassenger() && !player.isSleeping()
                && CobblemonClient.INSTANCE.getBattle() == null && !HeldPokedex.isShown();
    }

    /**
     * Just sent out: still in the light of its ball, otherwise free to be petted a moment later (the click waits for it).
     */
    private static boolean comingOut(PokemonEntity pokemon) {
        return pokemon.getBeamMode() == 1 && pokemon.isAlive() && !pokemon.isBattling() && !pokemon.isBattleClone()
                && !pokemon.isEvolving() && !pokemon.isVehicle() && !pokemon.isPassenger();
    }

    /**
     * Whether this player's hand may go to this Pokemon at all: to a wild one only while {@link HandsOnConfig#PET_WILD} is
     * on, here and on the server. Not asked for other players' hands, which their own options and the server decide.
     */
    static boolean isAllowed(PokemonEntity pokemon) {
        return !PetRelay.isWild(pokemon) || serverPetsWild && HandsOnConfig.on(HandsOnConfig.PET_WILD);
    }

    static void serverPetsWild(boolean allowed) {
        serverPetsWild = allowed;
    }

    /** Whether the server would not take the hand on this Pokemon a moment ago. */
    static boolean isRefused(PokemonEntity pokemon) {
        return pokemon.getId() == refusedId && now(0.0F) < refusedUntil;
    }

    /**
     * The server would not take the hand on this Pokemon (angry or out to attack, which only the server knows): the hand
     * goes back before it reaches, a waiting click is dropped, and clicks on it start nothing for a few seconds.
     */
    static void refused(LocalPlayer player, PokemonEntity pokemon) {
        float now = now(0.0F);
        refusedId = pokemon.getId();
        refusedUntil = now + REFUSED_TICKS;
        if (pending == pokemon) {
            pending = null;
            pendingCalled = false;
        }
        PetGesture current = GESTURES.get(player.getId());
        if (current != null && current.targetId == pokemon.getId()) {
            if (current.isByPalm()) {
                VrPetting.stop();
                current.walkedOff = true;
            }
            current.breakOff(now);
        }
    }

    /**
     * The Pokemon's side: out of battle, not being sent out, recalled or evolved, not ridden and not riding anything, and
     * not attacking (the mob's synced attack flag) nor a wild alpha (Cobblemon's alphas go after players). An angry one the
     * client cannot tell: the server refuses it ({@link #refused}).
     */
    static boolean canBePetted(PokemonEntity pokemon) {
        return pokemon.isAlive() && !pokemon.isInvisible() && !pokemon.isBattling() && !pokemon.isBattleClone()
                && !pokemon.isAggressive() && !PetRelay.wildAlpha(pokemon)
                && pokemon.getBeamMode() == 0 && !pokemon.isEvolving() && !pokemon.isVehicle() && !pokemon.isPassenger();
    }

    /** The Pokemon has walked off from where it stood when the hand got onto it. */
    private static boolean walkedOff(PetGesture gesture, PokemonEntity pokemon) {
        Vec3 from = gesture.touchedFeet;
        if (from == null || !gesture.isReaching()) {
            return false;
        }
        double dx = pokemon.getX() - from.x;
        double dz = pokemon.getZ() - from.z;
        return dx * dx + dz * dz > WALK_OFF * WALK_OFF;
    }

    /** Whether the hand under way has to let go: the spot is out of its reach, and not only while the head swings by. */
    private static boolean lost(PetGesture gesture, Entity actor, PokemonEntity pokemon, float now) {
        String why = outOfReach(gesture, actor, pokemon);
        if (why == null) {
            gesture.outSince = -1.0F;
            return false;
        }
        if (!gesture.local || !gesture.isReaching() || LOOKED_AWAY.equals(why)
                || armShort(gesture, (LocalPlayer) actor, pokemon) > SWINGS_WITHIN) {
            return true;
        }
        if (gesture.outSince < 0.0F) {
            gesture.outSince = now;
        }
        return now - gesture.outSince > SWINGS;
    }

    /** How far short of the spot the arm is in the gesture's stance (blocks). */
    private static double armShort(PetGesture gesture, LocalPlayer player, PokemonEntity pokemon) {
        return PetBody.solve(player, 1.0F, gesture.spot.point(pokemon, 1.0F), player.getMainArm() == HumanoidArm.RIGHT,
                gesture.stance, 1.0F).shortBy;
    }

    /** Why the hand cannot be (or stay) on the spot from where the player is, or null when it can. */
    private static String outOfReach(PetGesture gesture, Entity actor, PokemonEntity pokemon) {
        Vec3 spot = gesture.spot.point(pokemon, 1.0F);
        if (!gesture.local || !(actor instanceof LocalPlayer player)) {
            return spot.distanceTo(actor.getEyePosition()) <= REMOTE_RANGE ? null : "too far";
        }
        double shortBy = armShort(gesture, player, pokemon);
        if (shortBy > PetBody.KEEPS_SHORT * player.getScale()) {
            return String.format(Locale.ROOT, "the arm is %.2f short", shortBy);
        }
        return inView(player, spot, pokemon, LOSE_ANGLE_COS) ? null : LOOKED_AWAY;
    }

    /** Where the player's eyes are and which way they look: in VR the headset, as the game's own look follows the hand there. */
    private record Look(Vec3 eye, Vec3 view) {
        private static Look of(LocalPlayer player) {
            WorldHead head = WorldHands.isTracking() ? WorldHands.head().orElse(null) : null;
            return head != null ? new Look(head.position(), head.forward())
                    : new Look(player.getEyePosition(), player.getViewVector(1.0F));
        }
    }

    /** Whether the spot is this near the middle of the player's view, or the player looks at the Pokemon itself. */
    private static boolean inView(LocalPlayer player, Vec3 spot, PokemonEntity pokemon, double cos) {
        Look look = Look.of(player);
        Vec3 eye = look.eye();
        Vec3 view = look.view();
        return spot.distanceTo(eye) < 0.3 || spot.subtract(eye).normalize().dot(view) >= cos
                || looksAt(eye, view, pokemon.getBoundingBox());
    }

    /** Whether the view goes to this box or passes it within {@link #LOOK_AT_COS}. */
    static boolean looksAt(Vec3 eye, Vec3 view, AABB box) {
        if (box.contains(eye)) {
            return true;
        }
        // The box's point nearest the line of sight, near enough: from the box to the line and back a few times.
        double along = Math.max(0.0, box.getCenter().subtract(eye).dot(view));
        for (int i = 0; i < 3; i++) {
            Vec3 on = eye.add(view.scale(along));
            Vec3 nearest = new Vec3(Mth.clamp(on.x, box.minX, box.maxX), Mth.clamp(on.y, box.minY, box.maxY),
                    Mth.clamp(on.z, box.minZ, box.maxZ));
            Vec3 to = nearest.subtract(eye);
            if (to.normalize().dot(view) >= LOOK_AT_COS) {
                return true;
            }
            along = Math.max(0.0, to.dot(view));
        }
        return false;
    }

    /** Notes why the local hand leaves the Pokemon, unless it is on its way back already. */
    private static void ended(PetGesture gesture, String why) {
        if (gesture.local && gesture.isReaching()) {
            endOutcome = why;
            HandsOnCobblemon.LOGGER.debug("Petting ended: {}", why);
        }
    }

    private static void outcome(String text) {
        clickOutcome = text;
        HandsOnCobblemon.LOGGER.debug("Petting click: {}", text);
    }
}
