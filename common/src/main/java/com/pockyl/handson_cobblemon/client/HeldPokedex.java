package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector3f;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;

/**
 * The Pokedex taken up in both hands: when it is up, how far along its way it is, and where its displays were last drawn.
 *
 * <p>Cobblemon's own Pokedex screen keeps all its logic; the live one ({@link PokedexScreens}) is only drawn into a texture
 * ({@link DisplayTexture}) whose two panels lie on the device's two displays ({@link DisplayLayout}), in the hand and up,
 * and the cursor is cast onto them ({@link #toScreen}).
 */
public final class HeldPokedex {
    /**
     * The whole way up: carried to the eyes, the other hand on it, opened flat. Putting it away runs the same way back,
     * quicker. The displays show the same picture all the way.
     */
    private static final float OPEN_MS = 580.0F;
    private static final float CLOSE_MS = 380.0F;
    /**
     * The most one drawn frame moves it on: after a hitch (Cobblemon's screen loading its first page) the way goes on from
     * where it was drawn last instead of jumping ahead.
     */
    private static final long FRAME_STEP_MS = 34L;
    /** The hands count as not drawn after this many frames without them, and at least this long: a pause or a lag is neither. */
    private static final int UNSEEN_FRAMES = 10;
    private static final long UNSEEN_MS = 500L;
    /** After the cursor last moved, a click, a scroll or a key, the player still counts as pointing this long. */
    private static final long POINTING_MS = 600L;
    /**
     * The device's tilt after the cursor ({@link CursorLean}) grows as it comes to the middle and is whole once it is there,
     * so it answers the mouse on the whole way up and fades on the way down, never starting or stopping at once.
     */
    private static final float LEAN_TO = 0.6F;
    /** The displays' middle and half their width and height, in the device's pixels: the cursor's measure for the lean. */
    private static final float MIDDLE_X = (DisplayLayout.LEFT_DISPLAY_FROM + DisplayLayout.RIGHT_DISPLAY_TO) / 2.0F;
    private static final float MIDDLE_Z = (DisplayLayout.DISPLAY_TOP + DisplayLayout.DISPLAY_BOTTOM) / 2.0F;
    private static final float HALF_WIDTH = (DisplayLayout.RIGHT_DISPLAY_TO - DisplayLayout.LEFT_DISPLAY_FROM) / 2.0F;
    private static final float HALF_HEIGHT = (DisplayLayout.DISPLAY_BOTTOM - DisplayLayout.DISPLAY_TOP) / 2.0F;
    private static final CursorLean LEAN = new CursorLean();
    /**
     * Up, the cursor is drawn on the point of the displays it points at and rides with it as the hands move; the window's
     * own cursor may part from it by the breath's few pixels. That parting fades as the mouse moves, over this many GUI
     * pixels of its way.
     */
    private static final double POINTER_FADE = 24.0;

    private static HoldScreen open;
    private static boolean opening;
    private static long changedAt;
    private static long drawnAt;
    private static int undrawnFrames;
    private static long undrawnSince;
    private static float changedFrom;
    private static Matrix4f leftToClip;
    private static Matrix4f rightToClip;
    private static Matrix4f restToClip;
    private static ItemStack heldStack = ItemStack.EMPTY;
    private static InteractionHand heldHand = InteractionHand.MAIN_HAND;
    private static long pointedAt;
    private static double keptMouseX = Double.NaN;
    private static double keptMouseY = Double.NaN;
    private static Vector2f kept;
    private static DisplayRay.Hit keptHit;
    private static double pointerX;
    private static double pointerY;
    private static float portraitX;
    private static float portraitY;
    private static boolean pressed;
    private static long leanedAt;
    private static float cursorX;
    private static float cursorY;

    private HeldPokedex() {
    }

    /**
     * Called for every screen the game is about to show: Cobblemon's Pokedex screen opened from the item in hand is
     * taken up in the hands instead. One opened from a block, while the hands cannot be seen, or without Cobblemon's
     * model of the device, stays as it is. So does one opened in VR: with tracked hands {@link VrPokedex} has
     * taken it before this is asked; seated, the VR mod draws the hands itself and never asks for ours, so Cobblemon's own
     * screen hangs before the player there and is worked by the controller's ray. And one whose hands another mod keeps.
     */
    public static Screen hold(Screen screen) {
        if (!(screen instanceof PokedexGUI pokedex) || pokedex.getBlockPos() != null || !HandsOnConfig.on(HandsOnConfig.HELD_POKEDEX)) {
            return screen;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player == null || !minecraft.options.getCameraType().isFirstPerson() || minecraft.options.hideGui
                || WorldHands.isVr() || !OtherHands.canHoldPokedex()) {
            return screen;
        }
        InteractionHand hand = handOf(minecraft.player);
        ItemStack stack = minecraft.player.getItemInHand(hand);
        if (!(stack.getItem() instanceof PokedexItem) || PokedexModel.halves(stack) == null) {
            return screen;
        }
        PokedexGUI live = PokedexScreens.opened(pokedex);
        if (live == null) {
            return screen;
        }
        heldStack = stack.copy();
        heldHand = hand;
        return new HoldScreen(live);
    }

    /** The hand whose Pokedex Cobblemon opens a screen for: the one in use, else the main hand's, else the off hand's. */
    public static InteractionHand handOf(LocalPlayer player) {
        return player.isUsingItem() && player.getUseItem().getItem() instanceof PokedexItem ? player.getUsedItemHand()
                : player.getMainHandItem().getItem() instanceof PokedexItem ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
    }

    static void raise(HoldScreen screen) {
        changedFrom = phase();
        open = screen;
        opening = true;
        changedAt = Util.getMillis();
        drawnAt = changedAt;
        undrawnFrames = 0;
        kept = null;
        keptHit = null;
        pointerX = 0.0;
        pointerY = 0.0;
        pressed = false;
        if (changedFrom > 0.0F) {
            LEAN.rebase();
        } else {
            LEAN.reset();
        }
    }

    static void lower(HoldScreen screen) {
        if (open != screen) {
            return;
        }
        changedFrom = phase();
        open = null;
        opening = false;
        changedAt = Util.getMillis();
        drawnAt = changedAt;
        kept = null;
        keptHit = null;
        pointerX = 0.0;
        pointerY = 0.0;
        pressed = false;
    }

    /** The hands could not be had: the Pokedex is gone from them at once, without its way back. */
    static void vanish() {
        open = null;
        opening = false;
        changedFrom = 0.0F;
    }

    /** The player moved the cursor over the device, clicked, scrolled or typed: the hands hold still for it. */
    static void pointed() {
        pointedAt = Util.getMillis();
    }

    /** True while the player points at the displays or holds a mouse button: the hands hold almost still. */
    static boolean pointing() {
        return Util.getMillis() - pointedAt < POINTING_MS || held();
    }

    /** A mouse button went down on the screen held up, or came up again. */
    static void pressed(boolean down) {
        pressed = down;
    }

    private static boolean held() {
        Minecraft minecraft = Minecraft.getInstance();
        return pressed || minecraft.mouseHandler.isLeftPressed() || minecraft.mouseHandler.isRightPressed()
                || minecraft.mouseHandler.isMiddlePressed();
    }

    /**
     * Called once before each frame is drawn, with the window's cursor in GUI pixels: the device's tilt after the cursor
     * ({@link CursorLean}) moves on. The cursor is taken where it falls on the displays' plane as they lie when up and
     * still ({@link #restAt}), so only the mouse moves it, never the device's own way, breath or tilt; off the displays it
     * counts as at their edge, a little further at most. On the way down the cursor is the game's again: the tilt eases out.
     */
    public static void followCursor(double mouseX, double mouseY, int width, int height) {
        if (!isShown()) {
            leanedAt = 0L;
            return;
        }
        long now = Util.getNanos();
        float seconds = leanedAt == 0L ? -1.0F : (now - leanedAt) / 1.0E9F;
        leanedAt = now;
        if (open != null && restToClip != null && width > 0 && height > 0) {
            double x = mouseX + pointerX;
            double y = mouseY + pointerY;
            Vector3f on = DisplayRay.hit(restToClip, (float) (x / width * 2.0 - 1.0), (float) (1.0 - y / height * 2.0));
            if (on != null) {
                cursorX = ((on.x + 0.5F) * 16.0F - MIDDLE_X) / HALF_WIDTH;
                cursorY = ((0.5F - on.y) * 16.0F - MIDDLE_Z) / HALF_HEIGHT;
            }
        }
        LEAN.update(seconds, cursorX, cursorY, open != null && held());
    }

    /** How much of the tilt after the cursor shows: it grows as the device comes up and fades as it goes down. */
    private static float leanShown() {
        return part(phase(), 0.0F, LEAN_TO);
    }

    /** How far the device turns after the cursor, in degrees: its side the cursor went to goes away from the eye. */
    static float deviceTurn() {
        return CursorLean.STRENGTH * HandsOnConfig.number(HandsOnConfig.POKEDEX_TILT) * LEAN.leanX() * leanShown();
    }

    /** How far the device leans after the cursor, in degrees: its edge the cursor went to goes away from the eye. */
    static float deviceLean() {
        return CursorLean.STRENGTH * HandsOnConfig.number(HandsOnConfig.POKEDEX_TILT) * CursorLean.NOD_SHARE * LEAN.leanY()
                * leanShown();
    }

    /** The point on the displays the device tilts about, in the device's pixels: across, then down from its top edge. */
    static float pivotX() {
        return MIDDLE_X + LEAN.pivotX() * HALF_WIDTH;
    }

    static float pivotZ() {
        return MIDDLE_Z + LEAN.pivotY() * HALF_HEIGHT;
    }

    /** Called once for every frame the Pokedex is drawn in the hands: a long gap since the last one counts as one step. */
    static void frame() {
        long now = Util.getMillis();
        long gap = now - drawnAt;
        if (gap > FRAME_STEP_MS) {
            changedAt += gap - FRAME_STEP_MS;
        }
        drawnAt = now;
        undrawnFrames = 0;
    }

    /** Called for every frame the screen is up, after the hands' turn to be drawn; {@link #frame} takes it back when they are. */
    static void screenFrame() {
        if (!OtherHands.mayDrawBoth()) {
            // Another mod is still letting go of the hands, which has its own end.
            undrawnFrames = 0;
        } else if (undrawnFrames++ == 0) {
            undrawnSince = Util.getMillis();
        }
    }

    /** Whether the hands could be had and yet are not drawn, frame after frame: another mod keeps the game from drawing any. */
    static boolean isUnseen() {
        return undrawnFrames > UNSEEN_FRAMES && Util.getMillis() - undrawnSince > UNSEEN_MS;
    }

    /**
     * True while the use key is held on the Pokedex and Cobblemon has not opened its scanner yet: Cobblemon hides the
     * Pokedex in the hand for that time, so it is drawn here as it lies in the hand, and the way up starts from exactly
     * that picture when the key is let go. Takes the Pokedex in use as the one held.
     */
    public static boolean pressing(LocalPlayer player) {
        if (isShown() || WorldHands.isTracking() || !player.isUsingItem()
                || !(player.getUseItem().getItem() instanceof PokedexItem)) {
            return false;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.screen != null || !minecraft.options.getCameraType().isFirstPerson() || minecraft.options.hideGui
                || CobblemonClient.INSTANCE.getPokedexUsageContext().getScanningGuiOpen()) {
            return false;
        }
        ItemStack stack = player.getUseItem();
        if (PokedexModel.halves(stack) == null) {
            return false;
        }
        if (!ItemStack.isSameItemSameComponents(heldStack, stack)) {
            heldStack = stack.copy();
        }
        heldHand = player.getUsedItemHand();
        return true;
    }

    /** True while the Pokedex is up and takes the cursor. */
    public static boolean isOpen() {
        return open != null;
    }

    /**
     * Where the Pokemon's portrait is drawn on the displays against where the screen puts it, in the screen's pixels: as
     * the device tilts to the eye, the portrait moves against the panel behind it, as a thing standing out of it would.
     * Nothing while the device lies in the hand.
     */
    static void portraitShift(float x, float y) {
        portraitX = x;
        portraitY = y;
    }

    static float portraitX() {
        return isShown() ? portraitX : 0.0F;
    }

    static float portraitY() {
        return isShown() ? portraitY : 0.0F;
    }

    /** True while it goes up or is up; false while it goes back down or lies in the hand. */
    static boolean isOpening() {
        return opening;
    }

    /** Where on its way it was when it was last put away. */
    static float loweredFrom() {
        return changedFrom;
    }

    /** True while the hands show the Pokedex taken up: up, on its way up or on its way back. */
    public static boolean isShown() {
        return open != null || phase() > 0.0F;
    }

    /** The Pokedex the hands hold, for its model and colour. */
    public static ItemStack heldStack() {
        return heldStack;
    }

    /** The hand it was taken from, and goes back to. */
    public static InteractionHand heldHand() {
        return heldHand;
    }

    /**
     * Where the Pokedex is on its way, 0 in the hand as the game shows it to 1 up, opened and lit; linear in time, each
     * step eases its own part of it ({@link #part}).
     */
    public static float phase() {
        float elapsed = Util.getMillis() - changedAt;
        if (opening) {
            return Math.min(1.0F, changedFrom + elapsed / OPEN_MS);
        }
        return Math.max(0.0F, changedFrom - elapsed / CLOSE_MS);
    }

    /** One step of the way, eased in and out without a jolt: 0 before {@code from}, 1 after {@code to}. */
    public static float part(float phase, float from, float to) {
        float t = Mth.clamp((phase - from) / (to - from), 0.0F, 1.0F);
        return t * t * t * (t * (t * 6.0F - 15.0F) + 10.0F);
    }

    /**
     * Keeps where each half's display was drawn, as turned at that moment: local x, y in model blocks across from the
     * device's middle and up from its middle row, as if the half lay flat; z = 0 on the display.
     */
    static void drawnAt(Matrix4fc left, Matrix4fc right) {
        leftToClip = new Matrix4f(left);
        rightToClip = new Matrix4f(right);
    }

    /**
     * Keeps where the displays would be seen with the device up, open and still (no way, breath, settle or tilt), in the
     * same local measure: the plane the cursor is measured on for the tilt after it.
     */
    static void restAt(Matrix4fc rest) {
        restToClip = new Matrix4f(rest);
    }

    /**
     * The cursor in the Pokedex screen's own pixels, cast onto the halves' displays as they are turned (in the hand, on the
     * way, open); where both halves are under the cursor, the nearer one is seen. Off the screen when it misses both.
     *
     * <p>Once the device is up, a cursor that has not moved keeps pointing at what it pointed at when it last moved: the
     * hands breathe and sway a little under a still cursor, and what is hovered, and so clicked, must not change with
     * them. The cursor is drawn on that point ({@link #pointer}), so it rides with it; a move goes on from where it is
     * drawn and casts it afresh.
     */
    static Vector2f toScreen(double mouseX, double mouseY, int width, int height) {
        if (leftToClip == null || width <= 0 || height <= 0) {
            return DisplayLayout.OFF_SCREEN;
        }
        boolean up = opening && phase() >= 1.0F;
        boolean still = mouseX == keptMouseX && mouseY == keptMouseY;
        if (up && kept != null && still) {
            return new Vector2f(kept);
        }
        if (!up) {
            pointerX = 0.0;
            pointerY = 0.0;
        } else if (!still && !Double.isNaN(keptMouseX)) {
            double fade = Math.exp(-Math.hypot(mouseX - keptMouseX, mouseY - keptMouseY) / POINTER_FADE);
            pointerX *= fade;
            pointerY *= fade;
        }
        float ndcX = (float) ((mouseX + pointerX) / width * 2.0 - 1.0);
        float ndcY = (float) (1.0 - (mouseY + pointerY) / height * 2.0);
        DisplayRay.Hit hit = DisplayRay.displayHit(leftToClip, rightToClip, ndcX, ndcY);
        Vector2f at = hit == null ? DisplayLayout.OFF_SCREEN : hit.screen();
        kept = up ? new Vector2f(at) : null;
        keptHit = up ? hit : null;
        keptMouseX = mouseX;
        keptMouseY = mouseY;
        return at;
    }

    /**
     * Where the cursor is drawn, in GUI pixels, once the displays of this frame are drawn: up and still, on the point of
     * the displays it points at, wherever the hands have carried that point; else where the window's cursor is, moved by
     * what is left of their parting.
     */
    static Vector2f pointer(double mouseX, double mouseY, int width, int height) {
        boolean up = opening && phase() >= 1.0F;
        if (up && keptHit != null && leftToClip != null && mouseX == keptMouseX && mouseY == keptMouseY) {
            Vector2f seen = DisplayRay.seen(leftToClip, rightToClip, keptHit);
            float x = (seen.x + 1.0F) / 2.0F * width;
            float y = (1.0F - seen.y) / 2.0F * height;
            pointerX = x - mouseX;
            pointerY = y - mouseY;
            return new Vector2f(x, y);
        }
        return new Vector2f((float) (mouseX + pointerX), (float) (mouseY + pointerY));
    }
}
