package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;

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
 * The Pokedex opened in a tracked hand (standing VR): no screen of the game but a thing in the hand, which unfolds there to a
 * tablet's size, goes wherever the hand goes and is tapped with a finger of the other hand ({@link VrPokedexFinger}). The other
 * hand may take hold of its frame too and pull it bigger or smaller ({@link VrBothHands}). Cobblemon's own live screen
 * ({@link PokedexScreens}) does all the work, as in flat play.
 *
 * <p>The use button puts it away again, as do another item in the hand, death and whatever in Cobblemon's screen closes it. A
 * menu of the game over it leaves it in the hand.
 */
public final class VrPokedex {
    private static final float OPEN_SECONDS = 0.3F;
    private static final float CLOSE_SECONDS = 0.24F;
    /** The most one drawn frame moves it on: after a hitch it goes on from where it was seen last. */
    private static final float MOST_STEP = 0.034F;
    /** Let go of by the second hand it comes back to the first one's own hold in this long. */
    private static final float SETTLE_SECONDS = 0.2F;
    /** The second hand's grip takes the frame from this near (metres of the player's). */
    private static final float REACH = 0.07F;
    /** How far in from the displays' edges a hand is over them rather than at the frame, in the device's pixels. */
    private static final float OVER_DISPLAY = 0.4F;
    /** The device from its top edge to its lower one, in its pixels. */
    private static final float BODY_FROM = 3.0F;
    private static final float BODY_TO = 13.0F;
    /** Hands this near each other across the view (metres) do not tell which is the right one. */
    private static final double SIDE_LEAST = 0.05;
    /** Hands not tracked for this many ticks: the headset is off, the Pokedex goes. */
    private static final int UNTRACKED_TICKS = 40;
    /** Not drawn for this long it is not seen going away any more. */
    private static final long UNSEEN_MS = 500L;

    /** What a grip of the free hand would do. */
    enum Grip {
        /** Not this device's. */
        NONE,
        /** At the glass, where the finger is at work: nothing, but not the game's either. */
        GLASS,
        /** Takes hold of the frame. */
        FRAME,
        /** Taps where it points. */
        POINT
    }

    private static final Use USE = new Use();
    private static final VrPokedexFinger FINGER = new VrPokedexFinger();

    private static PokedexGUI screen;
    private static ItemStack stack = ItemStack.EMPTY;
    private static InteractionHand hand = InteractionHand.MAIN_HAND;
    private static boolean right;
    private static int slot;
    private static boolean open;
    /** 0 as it lies in the hand, 1 open; linear in time. */
    private static float way;
    private static long framedAt;
    private static int untracked;
    /** The use button that put it away is still down: it must not open it again, nor start scanning. */
    private static boolean useSpent;
    /** The screen is being given a click or a key: what it closes then is itself. */
    private static boolean forwarding;
    private static boolean closedItself;

    private static Matrix4f device = new Matrix4f();
    private static float bend = PokedexModel.HALF_OPEN;
    private static VrBothHands both;
    private static Matrix4f letGo;
    private static float settled;
    private static float size = 1.0F;

    private VrPokedex() {
    }

    /** Called once from each loader's client entry point. */
    public static void register() {
        WorldHands.registerLook(HandsOnCobblemon.id("pokedex"), new VrPokedexLook());
        WorldHands.register(HandsOnCobblemon.id("pokedex"), USE);
    }

    /** Whether tracked hands hold the Pokedex as this mod has it: else it is Cobblemon's and the VR mod's. */
    static boolean isOurs(ItemStack stack) {
        return HandsOnConfig.on(HandsOnConfig.HELD_POKEDEX) && stack.getItem() instanceof PokedexItem
                && HeldPokedexRenderer.knows(stack);
    }

    /**
     * Called first for every screen the game is about to show. True when the game must not hear of it: Cobblemon's Pokedex
     * screen opened from the item in a tracked hand opens in that hand, and one that closes itself there is put away.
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
        if (player == null) {
            return false;
        }
        InteractionHand in = HeldPokedex.handOf(player);
        ItemStack held = player.getItemInHand(in);
        WorldHand at = WorldHands.drawnHand(in).orElse(null);
        if (at == null || !isOurs(held)) {
            return false;
        }
        PokedexGUI live = PokedexScreens.opened(pokedex);
        if (live == null) {
            return false;
        }
        if (open) {
            leave();
        }
        if (way <= 0.0F || in != hand) {
            way = 0.0F;
            right = isRight(player, in, at);
        }
        screen = live;
        stack = held.copy();
        hand = in;
        slot = player.getInventory().selected;
        open = true;
        untracked = 0;
        both = null;
        letGo = null;
        size = VrBothHands.clampSize(HandsOnConfig.number(HandsOnConfig.VR_POKEDEX_SIZE));
        framedAt = Util.getNanos();
        // Opened from the scanner the button may still be down.
        useSpent = minecraft.options.keyUse.isDown();
        live.setFocused(null);
        live.added();
        FINGER.begin(live, other());
        return true;
    }

    /**
     * Whether it is the player's right hand, seen from the head: which of the two holds the hotbar's item is the VR mod's own
     * setting.
     */
    private static boolean isRight(LocalPlayer player, InteractionHand in, WorldHand at) {
        InteractionHand second = in == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
        Vec3 from = WorldHands.drawnHand(second).map(WorldHand::position)
                .or(() -> WorldHands.head().map(head -> head.position())).orElse(at.position());
        double across = WorldHands.head().map(head -> at.position().subtract(from).dot(head.forward().cross(head.up()))).orElse(0.0);
        if (Math.abs(across) < SIDE_LEAST * WorldHands.scale()) {
            return (player.getMainArm() == HumanoidArm.RIGHT) == (in == InteractionHand.MAIN_HAND);
        }
        return across > 0.0;
    }

    /** Called before the game uses what is in the hand. True when the use button only put the Pokedex away. */
    public static boolean onUse() {
        if (open) {
            useSpent = true;
            putAway();
        }
        return useSpent;
    }

    /** Closes Cobblemon's screen as its own exit would, with its sound, and the device folds up in the hand. */
    private static void putAway() {
        if (open) {
            forward(screen::onClose);
        }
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
        FINGER.end();
        if (both != null) {
            letGo();
        }
        screen.removed();
    }

    /** Called after each client tick. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (useSpent && !minecraft.options.keyUse.isDown()) {
            useSpent = false;
        }
        if (minecraft.level == null || player == null) {
            if (isShown()) {
                leave();
                way = 0.0F;
            }
            return;
        }
        if (open) {
            untracked = WorldHands.isTracking() ? 0 : untracked + 1;
            boolean held = player.getItemInHand(hand).getItem() == stack.getItem()
                    && (hand == InteractionHand.OFF_HAND || player.getInventory().selected == slot);
            if (!held || !player.isAlive() || player.isSpectator() || untracked > UNTRACKED_TICKS
                    || !HandsOnConfig.on(HandsOnConfig.HELD_POKEDEX)) {
                putAway();
            }
        } else if (way > 0.0F && (Util.getNanos() - framedAt) / 1_000_000L > UNSEEN_MS) {
            way = 0.0F;
        }
    }

    /** Before the hands of this frame are drawn: the device's way, its place in the hand, and the other hand at it. */
    static void frame(WorldHand at) {
        long now = Util.getNanos();
        float seconds = Math.min((now - framedAt) / 1.0E9F, MOST_STEP);
        framedAt = now;
        way = Mth.clamp(way + (open ? seconds / OPEN_SECONDS : -seconds / CLOSE_SECONDS), 0.0F, 1.0F);
        float share = HeldPokedex.part(way, 0.0F, 1.0F);
        bend = Mth.lerp(share, PokedexModel.HALF_OPEN, VrGrip.BEND);

        WorldHand free = open ? WorldHands.hand(other()).orElse(null) : null;
        if (both != null && free != null) {
            VrBothHands.Carried carried = both.carry(at.rotation(), from(at, free.position()), free.rotation());
            device = carried.inFirstHand();
            size = carried.size();
        } else if (both == null) {
            Matrix4f own = VrGrip.open(right, size, bend);
            if (letGo != null) {
                settled += seconds / SETTLE_SECONDS;
                own = VrGrip.between(letGo, own, HeldPokedex.part(settled, 0.0F, 1.0F), VrGrip.held(right, bend));
                letGo = settled >= 1.0F ? null : letGo;
            }
            device = VrGrip.between(VrPokedexLook.closed(stack), own, share, VrGrip.held(right, bend));
        }
        FINGER.frame(at, way >= 1.0F ? free : null, both != null, now / 1.0E9, seconds);
    }

    /** From the first hand's place to a point of the world, in metres of the player's, turned as the world is. */
    static Vector3f from(WorldHand first, Vec3 point) {
        return point.subtract(first.position()).scale(1.0 / Math.max(WorldHands.scale(), 1.0E-3F)).toVector3f();
    }

    /** A point of the world in the device's space, the device in the hand {@code first}. */
    static Vector3f onDevice(WorldHand first, Vec3 point) {
        return VrGlass.toDevice(device, new Quaternionf(first.rotation()).conjugate().transform(from(first, point)));
    }

    private static Grip gripOf(WorldHand free) {
        WorldHand first = open && way >= 1.0F && free.hand() == other() ? WorldHands.drawnHand(hand).orElse(null) : null;
        if (first == null) {
            return Grip.NONE;
        }
        if (FINGER.isAtGlass()) {
            return Grip.GLASS;
        }
        if (reachesFrame(onDevice(first, free.tip())) && VrBothHands.take(device, VrGrip.held(right, bend), first.rotation(),
                from(first, free.position()), free.rotation()) != null) {
            return Grip.FRAME;
        }
        return FINGER.isPointing() ? Grip.POINT : Grip.NONE;
    }

    private static boolean reachesFrame(Vector3f tip) {
        Vector3f flat = VrGlass.flat(tip, bend);
        if (flat.y > 1.0F && flat.x > DisplayLayout.LEFT_DISPLAY_FROM + OVER_DISPLAY && flat.x < DisplayLayout.RIGHT_DISPLAY_TO - OVER_DISPLAY
                && flat.z > DisplayLayout.DISPLAY_TOP + OVER_DISPLAY && flat.z < DisplayLayout.DISPLAY_BOTTOM - OVER_DISPLAY) {
            return false;
        }
        return flat.distance(onFrame(flat)) * wide() / 16.0F < REACH;
    }

    /** The point of the device's body nearest to one near it, both in its pixels, unfolded. */
    private static Vector3f onFrame(Vector3f flat) {
        return new Vector3f(Mth.clamp(flat.x, 0.0F, 16.0F), Mth.clamp(flat.y, 0.0F, 1.0F), Mth.clamp(flat.z, BODY_FROM, BODY_TO));
    }

    /** Where on the frame the second hand has it, in the device's space; null when it has not. */
    static Vector3f secondHold() {
        if (both == null) {
            return null;
        }
        return VrGrip.onHalf(onFrame(VrGlass.flat(both.taken(), bend)).div(16.0F), bend);
    }

    private static void letGo() {
        both = null;
        letGo = new Matrix4f(device);
        settled = 0.0F;
        if (Math.abs(size - HandsOnConfig.number(HandsOnConfig.VR_POKEDEX_SIZE)) > 0.005F) {
            HandsOnConfig.VR_POKEDEX_SIZE.set(Math.round(size * 100.0F) / 100.0);
            HandsOnConfig.save();
        }
    }

    static InteractionHand other() {
        return hand == InteractionHand.MAIN_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;
    }

    /** The device's space to the holding hand's. */
    static Matrix4f device() {
        return device;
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

    /** The hand that holds it. */
    public static InteractionHand hand() {
        return hand;
    }

    /** The live screen on its displays. */
    public static PokedexGUI screen() {
        return screen;
    }

    /** Where the finger is on the screen, in its pixels, or off it. */
    public static Vector2f cursor() {
        return open ? FINGER.cursor() : DisplayLayout.OFF_SCREEN;
    }

    /** Whether the displays must follow a finger, or a list that runs on, in every frame. */
    public static boolean isTouched() {
        return open && FINGER.isAtWork();
    }

    /** Whether this hand is busy with the open Pokedex: holding it, or close to its glass or frame. */
    public static boolean isAt(InteractionHand asked) {
        return open && (asked == hand || both != null || FINGER.isNear());
    }

    private static final class Use implements HandUse {
        @Override
        public boolean wants(WorldHand asked) {
            return gripOf(asked) != Grip.NONE;
        }

        @Override
        public boolean takesHand(InteractionHand asked) {
            return open && asked == hand;
        }

        /** Nobody is hit by a finger that taps, nor by the device waved about. */
        @Override
        public boolean stillsSwing(InteractionHand asked) {
            return open;
        }

        /** Open or not, it is held up to the face to be looked at: that must not start the scanner. */
        @Override
        public boolean stillsUse(InteractionHand asked) {
            LocalPlayer player = Minecraft.getInstance().player;
            return player != null && isOurs(player.getItemInHand(asked));
        }

        @Override
        public void press(WorldHand by) {
            Grip grip = gripOf(by);
            if (grip == Grip.POINT) {
                FINGER.point(true);
            } else if (grip == Grip.FRAME) {
                WorldHand first = WorldHands.drawnHand(hand).orElse(null);
                both = first == null ? null : VrBothHands.take(device, VrGrip.held(right, bend), first.rotation(),
                        from(first, by.position()), by.rotation());
                letGo = null;
                WorldHands.feel(by.hand(), HandFeel.POP, 0.7F);
            }
        }

        @Override
        public void release(InteractionHand by) {
            FINGER.point(false);
            if (both != null) {
                letGo();
                WorldHands.feel(by, HandFeel.TICK, 1.0F);
            }
        }
    }
}
