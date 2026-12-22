package com.pockyl.handson_cobblemon.held;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.interact.moveselect.MoveSelectGUI;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.HandFeel;

import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.vr.SeenHand;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.touch.PetSkin;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/**
 * Feeding a Pokemon from the palm. Cobblemon's use of a berry, candy, mint or treat runs exactly as before: the click goes
 * to the server, which gives the item to the Pokemon looked at at once. Alongside it the hand holds the item out to the
 * Pokemon's mouth and the Pokemon takes it in two bites; from too far the treat is tossed and caught. The bite waits for
 * the server's word, Cobblemon's eating sound at the Pokemon, which is held back and played as the teeth close; without
 * it the Pokemon turns its head away and the hand takes the item back. Nothing of the Pokemon's data is touched. A stone,
 * a Link Cable, a TM or an Ability Capsule goes to the server with the click on the Pokemon itself (Cobblemon's own entity
 * use); the hand presses it to the Pokemon, and Cobblemon's item sound at the Pokemon is the touch, with a short glow.
 */
public final class Feeding {
    /** Cobblemon picks the Pokemon looked at this far along the view, in these steps (its own test, repeated here). */
    private static final float LOOK_DISTANCE = 10.0F;
    private static final float LOOK_STEP = 0.1F;
    /** The eating sound is the Pokemon's own: heard within this of its feet, beyond its width. */
    private static final double SOUND_NEAR = 1.0;
    /** A PP berry is eaten after Cobblemon's move screen: its sound starts the hand when that screen closed this recently. */
    static final int AFTER_MOVE_SCREEN = 40;
    /** Further back than {@link #AFTER_MOVE_SCREEN} from any tick, without overflowing when subtracted. */
    private static final int NEVER = -1000;
    /** Crumbs at a bite, mist at a puff of spray, sparkles after the last puff. */
    private static final int CRUMBS = 6;
    private static final int MIST = 4;
    /** Mist from a real hand has its full speed this far from the Pokemon (blocks); nearer it is slower and spreads. */
    private static final double MIST_FLIES = 0.6;
    private static final double MIST_SPREADS = 0.09;
    private static final int SPARKLES = 4;
    /** A real hand feels the swallows of a drink, this many so far apart (ticks). */
    private static final int SIPS = 3;
    private static final float SIP_TICKS = 4.0F;
    /** How fast the head turns to the hand (degrees a tick), and how far it looks down to it. */
    private static final float HEAD_TURN = 18.0F;
    private static final float LOOK_DOWN = 50.0F;
    private static final double WALKING = 0.02;

    private static int ticks;
    /** Every feeding seen, by the feeding player's entity id: the local player's and those passed on by the server. */
    private static final Map<Integer, FeedGesture> GESTURES = new HashMap<>();
    /** When Cobblemon's move screen was last open, in {@link #ticks}; long before the first tick while it never was. */
    private static int moveScreenAt = NEVER;
    private static boolean replaying;

    static {
        FeedSync.onRelay(Feeding::receive);
    }

    private Feeding() {
    }

    static float now(float partialTick) {
        return ticks + partialTick;
    }

    /** The local player's feeding, or null. */
    static FeedGesture local() {
        LocalPlayer player = Minecraft.getInstance().player;
        FeedGesture gesture = player == null ? null : GESTURES.get(player.getId());
        return gesture != null && gesture.local ? gesture : null;
    }

    /** The feeding by {@code player}, or null. */
    static FeedGesture of(Entity player) {
        return GESTURES.isEmpty() ? null : GESTURES.get(player.getId());
    }

    /** The feeding of {@code pokemon}, or null; the local player's first. */
    static FeedGesture on(PokemonEntity pokemon) {
        if (GESTURES.isEmpty()) {
            return null;
        }
        FeedGesture local = local();
        if (local != null && local.targetId == pokemon.getId()) {
            return local;
        }
        for (FeedGesture gesture : GESTURES.values()) {
            if (gesture.targetId == pokemon.getId()) {
                return gesture;
            }
        }
        return null;
    }

    /** After the game used the item in {@code hand}: a treat used on one's own Pokemon is held out to it. */
    public static void afterUseItem(Player player, InteractionHand hand, InteractionResult result) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player != minecraft.player || minecraft.level == null || result == InteractionResult.FAIL || player.isUsingItem()) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (!FeedItems.givenAtClick(stack) || FeedItems.playerEatsIt(player, stack) || !mayFeed()) {
            return;
        }
        PokemonEntity pokemon = VrGive.giving() != null ? VrGive.giving() : lookedAt(player);
        if (pokemon != null && canEat(pokemon, player)) {
            give(player, pokemon, hand, stack);
        }
    }

    /**
     * After the game sent a click on an entity: a stone, Link Cable, TM or Ability Capsule clicked on one's own Pokemon
     * (Cobblemon uses these from the click on the entity, main hand, not sneaking) is pressed to it. The client's own answer
     * is a pass; anything else means Cobblemon did something else with the click here.
     */
    public static void afterInteract(Player player, Entity target, InteractionHand hand, InteractionResult result) {
        Minecraft minecraft = Minecraft.getInstance();
        if (player != minecraft.player || minecraft.level == null || hand != InteractionHand.MAIN_HAND
                || result != InteractionResult.PASS || player.isShiftKeyDown() || !(target instanceof PokemonEntity pokemon)) {
            return;
        }
        ItemStack stack = player.getItemInHand(hand);
        if (FeedItems.givenOnEntity(stack) && mayFeed() && canEat(pokemon, player)) {
            give(player, pokemon, hand, stack);
        }
    }

    /**
     * Cobblemon's wheel is sending "held item" for the Pokemon {@code pokemonUuid}: the item in the main hand is given to
     * it to hold (and what it held comes back), or with an empty hand what it holds is taken back. The hand holds it out on
     * the palm once the wheel is closed; the server's pickup sound at the Pokemon is the handing.
     */
    public static void afterHoldPick(UUID pokemonUuid) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null || !mayFeed() || local() != null) {
            return;
        }
        PokemonEntity pokemon = null;
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof PokemonEntity candidate && candidate.getUUID().equals(pokemonUuid)) {
                pokemon = candidate;
                break;
            }
        }
        ItemStack stack = player.getMainHandItem();
        if (pokemon == null || !canEat(pokemon, player)) {
            return;
        }
        ItemStack before = pokemon.getShownItem().copy();
        if (stack.isEmpty() && before.isEmpty()) {
            // An item it holds that its model never shows: nothing to see in the hand.
            return;
        }
        float now = now(0.0F);
        FeedGesture gesture = new FeedGesture(player.getId(), true, pokemon.getId(), InteractionHand.MAIN_HAND, stack,
                FeedItems.Gesture.HOLD, false, now);
        gesture.before = before;
        gesture.returned = before;
        gesture.servings.add(new FeedGesture.Serving(now, now));
        GESTURES.put(player.getId(), gesture);
        byRealHand(gesture, pokemon);
    }

    /** In standing VR the player's own hand gives when the item in it is there; else the giving is shown as for a key. */
    private static void byRealHand(FeedGesture gesture, PokemonEntity pokemon) {
        gesture.real = VrGive.isHeldTo(gesture.hand, pokemon, gesture.kind);
        VrGive.began(gesture, pokemon);
    }

    /** Ticks since Cobblemon's move screen was open, or since {@code asked} when that was later. */
    static float sinceMoveScreen(float asked) {
        return ticks - Math.max(moveScreenAt, asked);
    }

    /**
     * A sound about to be played from the server. Cobblemon's eating sound at a Pokemon being fed confirms the serving
     * and is held back to be played at the bite; true when it was taken.
     */
    public static boolean holdSound(double x, double y, double z, Holder<SoundEvent> sound, SoundSource source, float volume,
                                    float pitch, long seed) {
        Minecraft minecraft = Minecraft.getInstance();
        ClientLevel level = minecraft.level;
        LocalPlayer player = minecraft.player;
        if (replaying || level == null || player == null) {
            return false;
        }
        ResourceLocation id = sound.unwrapKey().map(key -> key.location()).orElseGet(() -> sound.value().getLocation());
        FeedGesture gesture = local();
        boolean holding = gesture != null && gesture.kind == FeedItems.Gesture.HOLD;
        if (holding ? !FeedItems.isHandingSound(id) : !FeedItems.isTakingSound(id)) {
            return false;
        }
        Vec3 at = new Vec3(x, y, z);
        Runnable play = () -> {
            replaying = true;
            try {
                level.playSeededSound(null, x, y, z, sound, source, volume, pitch, seed);
            } finally {
                replaying = false;
            }
        };
        if (gesture != null && level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon && near(pokemon, at)) {
            return confirm(gesture, play);
        }
        if (gesture == null && ticks - moveScreenAt <= AFTER_MOVE_SCREEN && mayFeed()) {
            // A PP berry, an Ether or a PP Up: its move was picked on Cobblemon's screen, and this is the server giving it.
            for (InteractionHand hand : InteractionHand.values()) {
                ItemStack stack = player.getItemInHand(hand);
                if (FeedItems.givenAfterMoveScreen(stack)) {
                    PokemonEntity pokemon = ownNear(level, player, at);
                    if (pokemon != null) {
                        give(player, pokemon, hand, stack);
                        FeedGesture given = local();
                        return given != null && confirm(given, play);
                    }
                }
            }
        }
        return false;
    }

    /**
     * The oldest serving still waiting takes the sound, and the players around are told; a second sound of one use goes
     * with the serving it belongs to.
     */
    private static boolean confirm(FeedGesture feeding, Runnable play) {
        if (!Float.isNaN(feeding.refusedAt)) {
            // Shown refused already (a sound later than the wait): it plays as it comes.
            return false;
        }
        float now = feeding.time(now(0.0F));
        FeedGesture.Serving latest = null;
        for (FeedGesture.Serving serving : feeding.servings) {
            if (!serving.isConfirmed()) {
                serving.confirmedAt = now;
                serving.sounds.add(play);
                ModNetwork.sendToServer(new FeedSync.Given(feeding.targetId, feeding.hand == InteractionHand.OFF_HAND,
                        feeding.toss, feeding.stack, feeding.kind == FeedItems.Gesture.HOLD, feeding.returned));
                return true;
            }
            latest = serving;
        }
        if (latest != null && now - latest.confirmedAt <= 2.0F && !latest.sounds.isEmpty()) {
            latest.sounds.add(play);
            return true;
        }
        return false;
    }

    private static void give(Player player, PokemonEntity pokemon, InteractionHand hand, ItemStack stack) {
        float now = now(0.0F);
        FeedGesture gesture = local();
        if (gesture != null) {
            boolean same = gesture.targetId == pokemon.getId() && gesture.hand == hand
                    && ItemStack.isSameItemSameComponents(gesture.stack, stack) && Float.isNaN(gesture.refusedAt);
            if (!same) {
                // The hand is busy with another feeding: Cobblemon still gives this one, unseen.
                return;
            }
            float at = gesture.time(now);
            gesture.servings.add(new FeedGesture.Serving(at, Float.POSITIVE_INFINITY));
            if (gesture.isWithdrawing()) {
                gesture.comeBack(at);
            }
            return;
        }
        FeedSpot.Spot spot = FeedSpot.of(pokemon, player, 1.0F);
        FeedItems.Gesture kind = FeedItems.gesture(stack);
        boolean toss = kind != null && kind.eaten() && !FeedSpot.inReach(player, spot.palm()) && !VrGive.isHeldTo(hand, pokemon, kind);
        gesture = new FeedGesture(player.getId(), true, pokemon.getId(), hand, stack, toss, now);
        gesture.servings.add(new FeedGesture.Serving(now, now));
        GESTURES.put(player.getId(), gesture);
        byRealHand(gesture, pokemon);
    }

    /** Another player fed their Pokemon (the server passed it on): their arm and the Pokemon's bites are drawn here too. */
    private static void receive(FeedSync.Relay relay) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null || relay.playerId() == minecraft.player.getId()) {
            return;
        }
        float now = now(0.0F);
        FeedSync.Given given = relay.given();
        InteractionHand hand = given.offHand() ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        FeedGesture gesture = GESTURES.get(relay.playerId());
        if (!given.hold() && gesture != null && gesture.targetId == given.pokemonId() && gesture.hand == hand
                && gesture.kind != FeedItems.Gesture.HOLD && ItemStack.isSameItemSameComponents(gesture.stack, given.stack())
                && Float.isNaN(gesture.refusedAt)) {
            FeedGesture.Serving serving = new FeedGesture.Serving(now, Float.POSITIVE_INFINITY);
            serving.confirmedAt = now;
            gesture.servings.add(serving);
            if (gesture.isWithdrawing()) {
                gesture.comeBack(now);
            }
            return;
        }
        gesture = new FeedGesture(relay.playerId(), false, given.pokemonId(), hand, given.stack(),
                given.hold() ? FeedItems.Gesture.HOLD : FeedItems.gesture(given.stack()), given.toss(), now);
        // Given to hold: the hand comes back with what the Pokemon held, which its model shows until the handing.
        gesture.returned = given.returned();
        gesture.before = given.hold() ? given.returned().copy() : null;
        FeedGesture.Serving serving = new FeedGesture.Serving(now, now);
        serving.confirmedAt = now;
        gesture.servings.add(serving);
        GESTURES.put(relay.playerId(), gesture);
    }

    public static void tick(Minecraft minecraft) {
        if (minecraft.isPaused()) {
            return;
        }
        ticks++;
        if (minecraft.level == null || minecraft.player == null) {
            GESTURES.clear();
            VrGive.forget();
            moveScreenAt = NEVER;
            return;
        }
        if (minecraft.screen instanceof MoveSelectGUI) {
            moveScreenAt = ticks;
        }
        VrGive.tick(minecraft, minecraft.player, now(0.0F));
        if (GESTURES.isEmpty()) {
            return;
        }
        Iterator<FeedGesture> it = GESTURES.values().iterator();
        while (it.hasNext()) {
            FeedGesture gesture = it.next();
            Entity actor = minecraft.level.getEntity(gesture.actorId);
            if (actor == null || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)
                    || !(actor instanceof Player player) || !canTake(pokemon, player, gesture)) {
                it.remove();
                continue;
            }
            if (gesture.local && player.isUsingItem() && player.getUsedItemHand() == gesture.hand && gesture.servings.size() == 1
                    && !gesture.servings.get(0).isConfirmed()) {
                // The player eats it instead (an apple that evolves only some Pokemon): no hand held out.
                it.remove();
                continue;
            }
            if (gesture.real && !VrGive.goesOn(gesture, now(0.0F))) {
                continue;
            }
            float now = gesture.time(now(0.0F));
            step(gesture, pokemon, player, now);
            if (gesture.real) {
                VrGive.waitForHand(gesture, now(0.0F));
            }
            if (gesture.isOver(now)) {
                it.remove();
            }
        }
    }

    /** Schedules the bites, refuses what the server did not give, plays the moments that fell into this tick. */
    private static void step(FeedGesture feeding, PokemonEntity pokemon, Player player, float now) {
        FeedGesture.Serving previous = null;
        for (int i = 0; i < feeding.servings.size(); i++) {
            FeedGesture.Serving serving = feeding.servings.get(i);
            if (previous != null && serving.shownAt == Float.POSITIVE_INFINITY && previous.isScheduled()) {
                serving.shownAt = Math.max(serving.clicked, feeding.itemGoneAt(previous) + 1.0F);
            }
            if (!serving.isScheduled() && serving.isConfirmed() && serving.shownAt != Float.POSITIVE_INFINITY) {
                float earliest = Math.max(feeding.outAt(), serving.confirmedAt + 1.0F);
                if (previous != null) {
                    earliest = Math.max(earliest, serving.shownAt + FeedGesture.REFILL_TICKS);
                }
                if (now >= earliest) {
                    serving.firstBite = now;
                    serving.quick = !feeding.toss && i + 1 < feeding.servings.size();
                    VrItem given = VrItem.given(feeding, player, 1.0F);
                    if (feeding.kind == FeedItems.Gesture.HOLD && given != null) {
                        feeding.flyFrom(given.at().distanceTo(FeedSpot.of(pokemon, player, 1.0F).place()));
                    }
                    if (feeding.kind.pressed()) {
                        serving.chained = feeding.real || previous != null && previous.quick;
                        if (!serving.chained) {
                            feeding.pressHand(now, true);
                        }
                    }
                    if (feeding.toss) {
                        serving.flight = flight(feeding, pokemon, player);
                        serving.from = tossFrom(feeding, player);
                    }
                }
            }
            if (!serving.isConfirmed() && Float.isNaN(feeding.refusedAt)
                    && now >= Math.max(Math.min(feeding.outAt(), serving.clicked + FeedGesture.REACH_TICKS), serving.clicked)
                    + FeedGesture.WAIT_TICKS) {
                // The server never gave it (the Pokemon cannot take it now): it turns away, the item stays in the hand and
                // goes back with it; the ones clicked after it are dropped.
                feeding.refusedAt = now;
                VrGive.feel(feeding, HandFeel.CLICK);
                feeding.servings.subList(i + 1, feeding.servings.size()).clear();
                break;
            }
            previous = serving;
        }

        for (int i = 0; i < feeding.servings.size(); i++) {
            FeedGesture.Serving serving = feeding.servings.get(i);
            if (!serving.isScheduled()) {
                continue;
            }
            if (crossed(now, feeding.soundAt(serving))) {
                serving.sounds.forEach(Runnable::run);
                serving.sounds.clear();
                if (feeding.kind.pressed()) {
                    VrGive.feel(feeding, HandFeel.POP);
                }
            }
            if (feeding.kind.pressed() && i == feeding.servings.size() - 1 && crossed(now, feeding.itemGoneAt(serving))) {
                feeding.pressHand(now, false);
            }
            effects(feeding, serving, pokemon, player, now);
        }

        if (!feeding.isWithdrawing()) {
            if (!Float.isNaN(feeding.refusedAt)) {
                if (now >= feeding.refusedAt + FeedGesture.REFUSE_HOLD_TICKS) {
                    feeding.withdraw(now);
                }
            } else if (allScheduled(feeding)) {
                FeedGesture.Serving last = feeding.servings.get(feeding.servings.size() - 1);
                float done = feeding.toss ? last.firstBite + FeedGesture.FOLLOW_TICKS
                        : feeding.itemGoneAt(last) + FeedGesture.LINGER_TICKS
                        + (feeding.kind == FeedItems.Gesture.HOLD ? feeding.glideTicks() : 0.0F);
                if (now >= done) {
                    feeding.withdraw(now);
                }
            }
        }
        face(pokemon, player, feeding, now);
    }

    private static boolean allScheduled(FeedGesture feeding) {
        for (FeedGesture.Serving serving : feeding.servings) {
            if (!serving.isScheduled()) {
                return false;
            }
        }
        return !feeding.servings.isEmpty();
    }

    /** The moment fell into the tick that just ended. */
    private static boolean crossed(float now, float moment) {
        return moment > now - 1.0F && moment <= now;
    }

    /**
     * What the serving's gesture leaves in the air in the tick that just ended: crumbs as the teeth close, a puff of mist
     * from the spray (sparkles after the last), the powder falling from the packet.
     */
    private static void effects(FeedGesture feeding, FeedGesture.Serving serving, PokemonEntity pokemon, Player player,
                                float now) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        RandomSource random = level.getRandom();
        FeedSpot.Spot spot = FeedSpot.of(pokemon, player, 1.0F);
        VrItem given = VrItem.given(feeding, player, 1.0F);
        float side = (feeding.hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT) ? 1.0F : -1.0F;
        switch (feeding.kind) {
            case PALM, BITTER -> {
                if (feeding.toss) {
                    if (crossed(now, feeding.lastBite(serving))) {
                        crumbs(level, random, feeding, spot.mouth().add(spot.toward().scale(spot.head() * 0.3)), spot, CRUMBS);
                    }
                } else {
                    Vec3 treat = given != null ? given.at() : spot.palm();
                    if (crossed(now, serving.firstBite + FeedGesture.CHOMP_AT)) {
                        crumbs(level, random, feeding, treat, spot, CRUMBS);
                        VrGive.feel(feeding, HandFeel.TICK);
                    }
                    if (!serving.quick && crossed(now, feeding.lastBite(serving) + FeedGesture.CHOMP_AT)) {
                        crumbs(level, random, feeding, treat, spot, CRUMBS - 2);
                        VrGive.feel(feeding, HandFeel.TICK);
                    }
                }
            }
            case SPRAY -> {
                float[] puffs = feeding.puffs(serving);
                for (float puff : puffs) {
                    if (crossed(now, puff)) {
                        if (given != null) {
                            // From close by it would fly through the Pokemon: it spreads over its side instead.
                            double off = Math.max(PetSkin.near(pokemon, given.end(), 1.0F).over(), 0.0);
                            mist(level, random, spot, given.end(), Math.min(off / MIST_FLIES, 1.0), MIST_SPREADS);
                        } else {
                            mist(level, random, spot, spot.hold(FeedItems.Gesture.SPRAY, side)
                                    .add(FeedSpot.top(FeedItems.Gesture.SPRAY, spot, side, 0.0F, 0.0F).scale(0.25)), 1.0, 0.04);
                        }
                        VrGive.feel(feeding, HandFeel.TICK);
                    }
                }
                if (crossed(now, puffs[puffs.length - 1] + 3.0F)) {
                    for (int k = 0; k < SPARKLES; k++) {
                        level.addParticle(ParticleTypes.HAPPY_VILLAGER, spot.body().x + (random.nextDouble() - 0.5) * spot.width(),
                                spot.body().y + (random.nextDouble() - 0.3) * spot.head() * 2.0,
                                spot.body().z + (random.nextDouble() - 0.5) * spot.width(), 0.0, 0.02, 0.0);
                    }
                }
            }
            case SPRINKLE -> {
                if (now >= serving.firstBite && now <= feeding.lastBite(serving)) {
                    Vec3 from = given != null ? given.end() : spot.hold(FeedItems.Gesture.SPRINKLE, side)
                            .add(FeedSpot.top(FeedItems.Gesture.SPRINKLE, spot, side, 1.0F, now).scale(0.15));
                    if (crossed(now, serving.firstBite)) {
                        VrGive.feel(feeding, HandFeel.TICK);
                    }
                    ItemParticleOption grain = new ItemParticleOption(ParticleTypes.ITEM, feeding.stack);
                    for (int k = 0; k < 2; k++) {
                        level.addParticle(grain, from.x + (random.nextDouble() - 0.5) * 0.08, from.y,
                                from.z + (random.nextDouble() - 0.5) * 0.08, (random.nextDouble() - 0.5) * 0.02, -0.05,
                                (random.nextDouble() - 0.5) * 0.02);
                    }
                }
            }
            case DRINK -> {
                for (int sip = 0; sip < (serving.quick ? 1 : SIPS); sip++) {
                    if (crossed(now, feeding.soundAt(serving) + sip * SIP_TICKS)) {
                        VrGive.feel(feeding, HandFeel.TICK);
                    }
                }
            }
            case HOLD -> {
                if (crossed(now, feeding.itemGoneAt(serving))) {
                    VrGive.feel(feeding, HandFeel.TICK);
                }
                if (!feeding.returned.isEmpty() && crossed(now, feeding.itemGoneAt(serving) + feeding.glideTicks())) {
                    VrGive.feel(feeding, HandFeel.POP);
                }
            }
            case PRESS, TEACH -> {
                // Its glow is drawn with the Pokemon (FeedPokemon).
            }
        }
    }

    private static void crumbs(ClientLevel level, RandomSource random, FeedGesture feeding, Vec3 at, FeedSpot.Spot spot,
                               int count) {
        ItemParticleOption crumb = new ItemParticleOption(ParticleTypes.ITEM, feeding.stack);
        for (int k = 0; k < count; k++) {
            double vx = (random.nextDouble() - 0.5) * 0.08 + spot.toward().x * 0.03;
            double vz = (random.nextDouble() - 0.5) * 0.08 + spot.toward().z * 0.03;
            double vy = 0.04 + random.nextDouble() * 0.06;
            level.addParticle(crumb, at.x, at.y + 0.04, at.z, vx, vy, vz);
        }
    }

    /** A puff of mist from the spray's head towards the Pokemon's body: {@code push} of its full speed, so wide. */
    private static void mist(ClientLevel level, RandomSource random, FeedSpot.Spot spot, Vec3 nozzle, double push, double wide) {
        Vec3 way = spot.body().subtract(nozzle).normalize();
        for (int k = 0; k < MIST; k++) {
            double speed = (0.14 + random.nextDouble() * 0.06) * push;
            level.addParticle(ParticleTypes.WHITE_SMOKE, nozzle.x, nozzle.y, nozzle.z,
                    way.x * speed + (random.nextDouble() - 0.5) * wide, way.y * speed + (random.nextDouble() - 0.5) * wide,
                    way.z * speed + (random.nextDouble() - 0.5) * wide);
        }
    }

    /** Where a toss leaves the hand: the palm in the throwing pose, as the player sees it or as others see the arm. */
    private static Vec3 tossFrom(FeedGesture feeding, Player player) {
        Minecraft minecraft = Minecraft.getInstance();
        if (feeding.local && minecraft.options.getCameraType().isFirstPerson() && player instanceof AbstractClientPlayer client) {
            return FeedHand.tossFrom(minecraft, client, feeding.hand, 1.0F);
        }
        SeenHand tracked = SeenHands.hand(player, feeding.hand, 1.0F).orElse(null);
        if (tracked != null) {
            return tracked.position();
        }
        Vec3 look = player.getViewVector(1.0F);
        Vec3 flat = new Vec3(look.x, 0.0, look.z).normalize();
        boolean right = (feeding.hand == InteractionHand.MAIN_HAND) == (player.getMainArm() == HumanoidArm.RIGHT);
        Vec3 aside = new Vec3(-flat.z, 0.0, flat.x).scale(right ? 0.3 : -0.3);
        return player.getEyePosition().add(flat.scale(0.45)).add(aside).subtract(0.0, 0.55, 0.0);
    }

    /** A toss flies longer the farther it goes. */
    private static float flight(FeedGesture feeding, PokemonEntity pokemon, Player player) {
        FeedSpot.Spot spot = FeedSpot.of(pokemon, player, 1.0F);
        double distance = player.getEyePosition().distanceTo(spot.mouth());
        return (float) Mth.clamp(5.0 + 3.0 * distance, 8.0, 15.0);
    }

    /**
     * The Pokemon looks up at the player over the hand held out, so its face is seen: on the client only, as its own look
     * would. Left alone while it walks, or its turn would fight the server's every tick.
     */
    private static void face(PokemonEntity pokemon, Player player, FeedGesture feeding, float now) {
        if (feeding.contact(now) <= 0.0F || walking(pokemon) || pokemon.isEvolving()) {
            return;
        }
        if (feeding.real && feeding.kind != FeedItems.Gesture.HOLD) {
            keepStill(pokemon, feeding, now);
            return;
        }
        Vec3 from = pokemon.position();
        Vec3 to = player.getEyePosition();
        if (from.distanceToSqr(to.x, from.y, to.z) < 1.0E-4) {
            return;
        }
        float yaw = (float) (Mth.atan2(to.z - from.z, to.x - from.x) * Mth.RAD_TO_DEG) - 90.0F;
        if (feeding.refusal(now) > 0.0F) {
            yaw += 55.0F;
        }
        pokemon.setYHeadRot(Mth.approachDegrees(pokemon.getYHeadRot(), yaw, HEAD_TURN));
        double flat = Math.sqrt(from.distanceToSqr(to.x, from.y, to.z));
        float pitch = (float) (-Mth.atan2(to.y - pokemon.getEyeY(), flat) * Mth.RAD_TO_DEG);
        pokemon.setXRot(Mth.approach(pokemon.getXRot(), Mth.clamp(pitch, -LOOK_DOWN, LOOK_DOWN), HEAD_TURN));
    }

    /**
     * A real hand is at its mouth or side: it does not turn to the player, which would take the mouth from the treat, but holds its
     * head as it was, and turns away from what it does not want.
     */
    private static void keepStill(PokemonEntity pokemon, FeedGesture feeding, float now) {
        if (Float.isNaN(feeding.headYaw)) {
            feeding.headYaw = pokemon.getYHeadRot();
            feeding.headPitch = pokemon.getXRot();
        }
        float yaw = feeding.headYaw + (feeding.refusal(now) > 0.0F ? 55.0F : 0.0F);
        pokemon.setYHeadRot(Mth.approachDegrees(pokemon.getYHeadRot(), yaw, HEAD_TURN));
        pokemon.setXRot(Mth.approach(pokemon.getXRot(), feeding.headPitch, HEAD_TURN));
    }

    private static boolean walking(PokemonEntity pokemon) {
        double dx = pokemon.getX() - pokemon.xo;
        double dz = pokemon.getZ() - pokemon.zo;
        return dx * dx + dz * dz > WALKING * WALKING;
    }

    /** No feeding in a battle (Cobblemon's bag takes the item there) or with the Pokedex up. */
    static boolean mayFeed() {
        return HandsOnConfig.on(HandsOnConfig.FEEDING) && CobblemonClient.INSTANCE.getBattle() == null && !HeldPokedex.isShown();
    }

    /**
     * The giving goes on: the Pokemon can still take it, or a stone's evolution has started at once (Cobblemon's own
     * animation comes a second later; the hand finishes inside it, the Pokemon left alone).
     */
    private static boolean canTake(PokemonEntity pokemon, Player player, FeedGesture gesture) {
        if (canEat(pokemon, player)) {
            return true;
        }
        return gesture.kind.pressed() && pokemon.isEvolving() && player.getUUID().equals(pokemon.getOwnerUUID()) && pokemon.isAlive()
                && !pokemon.isInvisible();
    }

    static boolean canEat(PokemonEntity pokemon, Player player) {
        return FeedReach.mayTake(pokemon, player);
    }

    /** The entity Cobblemon's server gives the item to: the nearest one looked at within reach of the player. */
    private static PokemonEntity lookedAt(Player player) {
        double range = player.entityInteractionRange();
        AABB around = AABB.ofSize(player.position(), range, range, range);
        Vec3 eye = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        Entity best = null;
        float bestDistance = Float.MAX_VALUE;
        for (Entity entity : player.level().getEntities(player, around)) {
            if (looksAt(eye, look, entity.getBoundingBox())) {
                float distance = player.distanceTo(entity);
                if (distance < bestDistance) {
                    bestDistance = distance;
                    best = entity;
                }
            }
        }
        return best instanceof PokemonEntity pokemon ? pokemon : null;
    }

    private static boolean looksAt(Vec3 eye, Vec3 look, AABB box) {
        for (float along = LOOK_STEP; along <= LOOK_DISTANCE; along += LOOK_STEP) {
            if (box.contains(eye.add(look.scale(along)))) {
                return true;
            }
        }
        return false;
    }

    private static boolean near(PokemonEntity pokemon, Vec3 at) {
        double reach = SOUND_NEAR + pokemon.getBbWidth();
        return pokemon.position().distanceToSqr(at) <= reach * reach;
    }

    private static PokemonEntity ownNear(ClientLevel level, Player player, Vec3 at) {
        AABB around = AABB.ofSize(at, 2.0 * SOUND_NEAR, 2.0 * SOUND_NEAR, 2.0 * SOUND_NEAR);
        for (PokemonEntity pokemon : level.getEntitiesOfClass(PokemonEntity.class, around.inflate(2.0))) {
            if (near(pokemon, at) && canEat(pokemon, player)
                    && pokemon.distanceTo(player) <= player.entityInteractionRange() + pokemon.getBbWidth()) {
                return pokemon;
            }
        }
        return null;
    }
}
