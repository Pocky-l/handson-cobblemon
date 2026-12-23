package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.HandButton;
import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.HandUse;
import com.pockyl.diegesis.api.client.WorldHand;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.DisplayLayout;
import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.HeldPokedexRenderer;
import com.pockyl.handson_cobblemon.client.PokedexModel;
import com.pockyl.handson_cobblemon.client.PokedexScreens;

/**
 * The Pokedex opened with tracked hands (standing VR): no screen of the game but a thing in the world. It flies out of the hand,
 * unfolds to a tablet's size before the player and hangs there in the air. The grip of either hand takes hold of it, carries it
 * and leaves it where it lets go; with both hands on it, pulling makes it bigger ({@link VrAir}). A hand that points at its
 * displays works them by its trigger, or touches them with its tip ({@link VrPokedexHands}). Cobblemon's own live screen
 * ({@link PokedexScreens}) does all the work, as in flat play. The item itself never leaves the inventory: what hangs in the air
 * is a picture on this client only.
 *
 * <p>The use button puts it away again: with the Pokedex in the hand from anywhere, with anything else in it while a hand points at
 * the device or has hold of it. So do walking far off from it, the Pokedex gone from the inventory, death, another world and
 * whatever in Cobblemon's screen closes it. A menu of the game over it
 * leaves it where it is.
 */
public final class VrPokedex {
    private static final float OPEN_SECONDS = 0.35F;
    private static final float CLOSE_SECONDS = 0.24F;
    /** The most one drawn frame moves it on: after a hitch it goes on from where it was seen last. */
    private static final float MOST_STEP = 0.034F;
    /** A hand takes it by its body from this near (metres of the player's). */
    private static final float REACH = 0.09F;
    /** How far in from the displays' edges a hand is over them rather than at the frame, in the device's pixels. */
    private static final float OVER_DISPLAY = 0.4F;
    /** The device from its top edge to its lower one, in its pixels. */
    private static final float BODY_FROM = 3.0F;
    private static final float BODY_TO = 13.0F;
    /** With no hand to go back to it shrinks away to this share of its size. */
    private static final float GONE = 0.05F;
    /** The Pokedex may be nowhere in the inventory for this many ticks: moved about in it, it is on its way between two slots. */
    private static final int MISSING_TICKS = 10;
    /** Hands not tracked for this many ticks: the headset is off, the Pokedex goes. */
    private static final int UNTRACKED_TICKS = 40;
    /** Not drawn for this long it is not seen going away any more. */
    private static final long UNSEEN_MS = 500L;

    /** What a hand would do with it as it is now. */
    private enum Grip {
        /** Not this device's. */
        NONE,
        /** At the glass, where the finger is at work: nothing, but not the game's either. */
        GLASS,
        /** Takes hold of it. */
        TAKE,
        /** Taps where it points. */
        POINT
    }

    private static final Use USE = new Use();
    private static final VrAir AIR = new VrAir();
    private static final VrPokedexHands HANDS = new VrPokedexHands();

    private static PokedexGUI screen;
    private static ItemStack stack = ItemStack.EMPTY;
    private static ClientLevel level;
    private static boolean open;
    /** 0 as it lies in the hand, 1 open in the air; linear in time. */
    private static float way;
    private static long framedAt;
    private static int untracked;
    private static int missing;
    /** The use button that put it away is still down: it must not open it again, nor start scanning. */
    private static boolean useSpent;
    /** The screen is being given a click or a key: what it closes then is itself. */
    private static boolean forwarding;
    private static boolean closedItself;

    /** The device's space to metres of the player's round {@link VrAir#at}, turned as the world is. */
    private static Matrix4f device = new Matrix4f();
    private static float bend = PokedexModel.HALF_OPEN;

    private VrPokedex() {
    }

    /** Called once from each loader's client entry point. */
    public static void register() {
        WorldHands.registerLook(HandsOnCobblemon.id("pokedex"), new VrPokedexLook());
        WorldHands.registerThing(HandsOnCobblemon.id("pokedex"), new VrPokedexThing());
        WorldHands.register(HandsOnCobblemon.id("pokedex"), USE);
    }

    /** Whether tracked hands hold the Pokedex as this mod has it: else it is Cobblemon's and the VR mod's. */
    static boolean isOurs(ItemStack stack) {
        return HandsOnConfig.on(HandsOnConfig.HELD_POKEDEX) && stack.getItem() instanceof PokedexItem
                && HeldPokedexRenderer.knows(stack);
    }

    /**
     * Called first for every screen the game is about to show. True when the game must not hear of it: Cobblemon's Pokedex
     * screen opened from the item in a tracked hand opens in the air, and one that closes itself there is put away.
     */
    public static boolean onSetScreen(Screen next) {
        if (forwarding && next == null) {
            closedItself = true;
            return true;
        }
        return next instanceof PokedexGUI pokedex && pokedex.getBlockPos() == null && WorldHands.isTracking() && take(pokedex);
    }

    private static boolean take(PokedexGUI pokedex) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return false;
        }
        ItemStack held = player.getItemInHand(HeldPokedex.handOf(player));
        if (WorldHands.head().isEmpty() || !isOurs(held)) {
            return false;
        }
        PokedexGUI live = PokedexScreens.opened(pokedex);
        if (live == null) {
            return false;
        }
        if (open) {
            leave();
        }
        screen = live;
        stack = held.copy();
        level = minecraft.level;
        open = true;
        way = 0.0F;
        untracked = 0;
        missing = 0;
        framedAt = Util.getNanos();
        hang(minecraft.level, player);
        // Opened from the scanner the button may still be down.
        useSpent = minecraft.options.keyUse.isDown();
        live.setFocused(null);
        live.added();
        HANDS.begin(live);
        return true;
    }

    /** Before the eyes, nearer when a wall is there. */
    private static void hang(ClientLevel level, LocalPlayer player) {
        WorldHands.head().ifPresent(head -> {
            float scale = WorldHands.scale();
            Vec3 ahead = VrAir.level(new Vec3(head.forward().toVector3f()), new Vec3(head.up().toVector3f()));
            Vec3 eyes = head.position();
            Vec3 place = VrAir.before(eyes, ahead, scale);
            Vec3 past = place.add(place.subtract(eyes).normalize().scale(VrAir.OFF_WALL * scale));
            BlockHitResult hit = level.clip(new ClipContext(eyes, past, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            if (hit.getType() != HitResult.Type.MISS) {
                place = VrAir.nearer(eyes, place, hit.getLocation().distanceTo(eyes), scale);
            }
            AIR.hang(place, VrAir.facing(place, eyes, ahead), (float) (double) HandsOnConfig.number(HandsOnConfig.VR_POKEDEX_SIZE));
        });
    }

    /** Called before the game uses what is in the hands. True when the use button only put the Pokedex away. */
    public static boolean onUse() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (open && player != null && (isOut(player.getMainHandItem()) || isAt(InteractionHand.MAIN_HAND) || isAt(InteractionHand.OFF_HAND))) {
            useSpent = true;
            putAway();
        }
        return useSpent;
    }

    /** The same for the off hand's Pokedex, whose turn comes after what the main hand does with the button. */
    public static boolean onUseItem(InteractionHand hand) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (open && player != null && hand == InteractionHand.OFF_HAND && isOut(player.getOffhandItem())) {
            useSpent = true;
            putAway();
            return true;
        }
        return false;
    }

    /** Closes Cobblemon's screen as its own exit would, with its sound, and the device folds up. */
    private static void putAway() {
        if (open) {
            forward(screen::onClose);
        }
    }

    /** Gone at once: something else needs its display's texture in this moment. */
    public static void drop() {
        putAway();
        way = 0.0F;
    }

    /** Gives the screen something to do; when that closes it, the Pokedex goes away. */
    static void forward(Runnable work) {
        boolean outer = forwarding;
        forwarding = true;
        try {
            work.run();
        } finally {
            forwarding = outer;
        }
        if (closedItself && !forwarding) {
            closedItself = false;
            leave();
        }
    }

    private static void leave() {
        if (!open) {
            return;
        }
        open = false;
        HANDS.end();
        letGo(InteractionHand.MAIN_HAND);
        letGo(InteractionHand.OFF_HAND);
        screen.removed();
    }

    /** Called after each client tick. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (useSpent && !minecraft.options.keyUse.isDown()) {
            useSpent = false;
        }
        if (player == null || minecraft.level == null || isShown() && minecraft.level != level) {
            leave();
            way = 0.0F;
            level = null;
            return;
        }
        if (open) {
            untracked = WorldHands.isTracking() ? 0 : untracked + 1;
            missing = has(player) ? 0 : missing + 1;
            if (missing > MISSING_TICKS || !player.isAlive() || player.isSpectator() || untracked > UNTRACKED_TICKS
                    || AIR.isLeftBehind(player.getEyePosition(), WorldHands.scale())
                    || !HandsOnConfig.on(HandsOnConfig.HELD_POKEDEX)) {
                putAway();
            }
        } else if (way > 0.0F && (Util.getNanos() - framedAt) / 1_000_000L > UNSEEN_MS) {
            way = 0.0F;
        }
    }

    private static boolean has(LocalPlayer player) {
        return player.getInventory().contains(in -> in.getItem() == stack.getItem())
                || player.containerMenu.getCarried().getItem() == stack.getItem();
    }

    /** Once a frame, before any eye is drawn: the device's way, its place, and the hands at it. */
    static void frame() {
        long now = Util.getNanos();
        float seconds = Math.min((now - framedAt) / 1.0E9F, MOST_STEP);
        framedAt = now;
        way = Mth.clamp(way + (open ? seconds / OPEN_SECONDS : -seconds / CLOSE_SECONDS), 0.0F, 1.0F);
        float share = HeldPokedex.part(way, 0.0F, 1.0F);
        bend = Mth.lerp(share, PokedexModel.HALF_OPEN, VrGrip.BEND);

        WorldHand main = WorldHands.hand(InteractionHand.MAIN_HAND).orElse(null);
        WorldHand off = WorldHands.hand(InteractionHand.OFF_HAND).orElse(null);
        AIR.carry(of(main), of(off), scale());
        device = VrGrip.between(start(), AIR.matrix(), share, VrAir.MIDDLE);
        WorldHand[] hands = isReady() ? new WorldHand[] {main, off} : new WorldHand[2];
        if (open) {
            HANDS.frame(hands, AIR, now / 1.0E9, seconds);
        }
    }

    /** Where it comes from and goes back to: closed in the hand that holds the Pokedex, else shrunk away where it is. */
    private static Matrix4f start() {
        LocalPlayer player = Minecraft.getInstance().player;
        for (InteractionHand hand : InteractionHand.values()) {
            WorldHand at = player != null && isOut(player.getItemInHand(hand)) ? WorldHands.drawnHand(hand).orElse(null) : null;
            if (at != null) {
                return new Matrix4f().translation(at.position().subtract(AIR.at()).scale(1.0 / scale()).toVector3f())
                        .rotate(at.rotation()).mul(VrPokedexLook.closed(stack));
            }
        }
        Vector3f middle = new Vector3f(VrAir.MIDDLE);
        return AIR.matrix().translate(middle).scale(GONE).translate(middle.negate());
    }

    private static float scale() {
        return Math.max(WorldHands.scale(), 1.0E-3F);
    }

    private static VrAir.Hand of(WorldHand hand) {
        return hand == null ? null : new VrAir.Hand(hand.position(), hand.rotation());
    }

    private static VrAir.Hand of(InteractionHand hand) {
        return of(WorldHands.hand(hand).orElse(null));
    }

    /** A point of the world in the device's space. */
    static Vector3f onDevice(Vec3 point) {
        return VrGlass.toDevice(device, point.subtract(AIR.at()).scale(1.0 / scale()).toVector3f());
    }

    /** A point of the device's space in the world. */
    static Vec3 toWorld(Vector3f point) {
        return AIR.at().add(new Vec3(device.transformPosition(point, new Vector3f())).scale(scale()));
    }

    /**
     * What the hand would do by {@code button}. The trigger presses what it points at; the grip takes hold of the device, also from
     * further off by pointing at it. A button that cannot be told takes hold at the frame and presses everywhere else.
     */
    private static Grip gripOf(WorldHand by, HandButton button) {
        if (!isReady() || AIR.isHeldBy(by.hand().ordinal())) {
            return Grip.NONE;
        }
        VrPokedexHand hand = HANDS.of(by.hand());
        Vector3f flat = VrGlass.flat(onDevice(by.tip()), bend);
        boolean reaches = flat.distance(onBody(flat)) * wide() / 16.0F < REACH;
        if (button == HandButton.GRIP && (reaches || hand.isPointing()) || button == HandButton.UNKNOWN && reaches && !isOverDisplay(flat)) {
            return Grip.TAKE;
        }
        if (hand.isPointing() && !hand.isTouching()) {
            return Grip.POINT;
        }
        return hand.isBusy() ? Grip.GLASS : reaches ? Grip.TAKE : Grip.NONE;
    }

    private static boolean isOverDisplay(Vector3f flat) {
        return flat.y > 1.0F && flat.x > DisplayLayout.LEFT_DISPLAY_FROM + OVER_DISPLAY && flat.x < DisplayLayout.RIGHT_DISPLAY_TO - OVER_DISPLAY
                && flat.z > DisplayLayout.DISPLAY_TOP + OVER_DISPLAY && flat.z < DisplayLayout.DISPLAY_BOTTOM - OVER_DISPLAY;
    }

    /** The point of the device's body nearest to one near it, both in its pixels, unfolded. */
    private static Vector3f onBody(Vector3f flat) {
        return new Vector3f(Mth.clamp(flat.x, 0.0F, 16.0F), Mth.clamp(flat.y, 0.0F, 1.0F), Mth.clamp(flat.z, BODY_FROM, BODY_TO));
    }

    private static void letGo(InteractionHand hand) {
        if (!AIR.isHeldBy(hand.ordinal())) {
            return;
        }
        InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        AIR.letGo(hand.ordinal(), of(other), scale());
        if (Math.abs(AIR.size() - HandsOnConfig.number(HandsOnConfig.VR_POKEDEX_SIZE)) > 0.005F) {
            HandsOnConfig.VR_POKEDEX_SIZE.set(Math.round(AIR.size() * 100.0F) / 100.0);
            HandsOnConfig.save();
        }
    }

    /** The device's space to metres of the player's round {@link #at}, turned as the world is. */
    static Matrix4f device() {
        return device;
    }

    /** The middle of its place in the world. */
    static Vec3 at() {
        return AIR.at();
    }

    static ItemStack stack() {
        return stack;
    }

    /** How far up from flat its halves are, degrees. */
    static float bend() {
        return bend;
    }

    /** Its width in metres of the player's. */
    static float wide() {
        return device.getScale(new Vector3f()).x;
    }

    /** True while it is open, from the moment it was opened until it is put away. */
    public static boolean isOpen() {
        return open;
    }

    /** True also on its way back. */
    public static boolean isShown() {
        return open || way > 0.0F;
    }

    /** Come up all the way: the hands can work it. */
    static boolean isReady() {
        return open && way >= 1.0F;
    }

    /** Whether this is the Pokedex that is out in the air, so that the hand holding it is drawn empty. */
    static boolean isOut(ItemStack held) {
        return isShown() && !held.isEmpty() && held.getItem() == stack.getItem();
    }

    /**
     * The hand to show it in to other players, who can only see an open Pokedex in the hand that holds the item: null while it hangs in
     * the air or the other hand carries it.
     */
    public static InteractionHand seenIn() {
        LocalPlayer player = Minecraft.getInstance().player;
        for (InteractionHand hand : InteractionHand.values()) {
            if (open && player != null && AIR.isHeldBy(hand.ordinal()) && isOut(player.getItemInHand(hand))) {
                return hand;
            }
        }
        return null;
    }

    /** The live screen on its displays. */
    public static PokedexGUI screen() {
        return screen;
    }

    /** Where a hand is on the screen, in its pixels, or off it. */
    public static Vector2f cursor() {
        return open ? HANDS.cursor() : DisplayLayout.OFF_SCREEN;
    }

    /** Whether the displays must follow a hand, or a list that runs on, in every frame. */
    public static boolean isTouched() {
        return open && HANDS.isAtWork();
    }

    /** Whether this hand is busy with the open Pokedex: carrying it, pointing at it, or close to its glass. */
    public static boolean isAt(InteractionHand hand) {
        return open && (AIR.isHeldBy(hand.ordinal()) || HANDS.of(hand).isBusy());
    }

    static Vec3 beam(InteractionHand hand) {
        return isReady() ? HANDS.of(hand).beam() : null;
    }

    static boolean isPressing(InteractionHand hand) {
        return HANDS.of(hand).isPressing();
    }

    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand by) {
            return gripOf(by, HandButton.GRIP) != Grip.NONE || gripOf(by, HandButton.TRIGGER) != Grip.NONE;
        }

        @Override
        public boolean takesHand(InteractionHand hand) {
            return isAt(hand);
        }

        /** Nobody is hit by a finger that taps, nor by the device carried about. */
        @Override
        public boolean stillsSwing(InteractionHand hand) {
            return isAt(hand);
        }

        /** Open or not, it is held up to the face to be looked at: that must not start the scanner. */
        @Override
        public boolean stillsUse(InteractionHand hand) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null && isOurs(player.getItemInHand(hand));
        }

        @Override
        public void press(WorldHand by) {
            InteractionHand hand = by.hand();
            switch (gripOf(by, WorldHands.button(hand))) {
                case POINT -> HANDS.of(hand).press(true);
                case TAKE -> {
                    HANDS.of(hand).drop();
                    InteractionHand other = hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
                    AIR.take(hand.ordinal(), of(by), of(other), scale());
                    WorldHands.feel(hand, HandFeel.POP, 0.7F);
                }
                default -> {
                }
            }
        }

        @Override
        public void release(InteractionHand hand) {
            HANDS.of(hand).press(false);
            if (AIR.isHeldBy(hand.ordinal())) {
                letGo(hand);
                WorldHands.feel(hand, HandFeel.TICK, 1.0F);
            }
        }
    }
}
