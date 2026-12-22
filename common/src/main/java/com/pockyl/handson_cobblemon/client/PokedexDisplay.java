package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.item.PokedexItem;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector2f;

import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;

/**
 * Keeps the device's displays showing the live Pokedex screen whenever a Pokedex is in a hand: every frame while it is up
 * or on its way, ten times a second while it lies in the hand, where it is small and nothing on it is hovered. The picture
 * is drawn before the frame, so the hands draw this frame's picture. No Pokedex in a hand, nothing is drawn.
 */
public final class PokedexDisplay {
    /**
     * The hand-held picture's refresh, 10 a second: one picture costs about 2 ms (Cobblemon's screen with its Pokemon
     * model, measured with the GPU waited for), so about 2% of a 60 fps frame; at that size the Pokemon still moves.
     */
    private static final long IN_HAND_FRAME_MS = 100L;
    /** A screen drawn this recently is still on a display and goes on ticking (its Pokemon moves). */
    private static final long TICK_WHILE_DRAWN_MS = 500L;

    /** In a tracked hand (VR) with no finger at it: often enough for what moves on it, at a third of the cost of every frame. */
    private static final long VR_FRAME_MS = 33L;
    /** The most ticks one picture there makes up for. */
    private static final float VR_MOST_TICKS = 2.0F;

    private static float vrTicks;
    private static PokedexGUI drawn;
    private static long drawnAt;

    private PokedexDisplay() {
    }

    /** Called before each frame is drawn: the view's answer to the cursor moves on, then the displays' picture. */
    public static void beforeFrame(float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.level == null) {
            return;
        }
        if (VrPokedex.isShown()) {
            vrTicks = Math.min(vrTicks + partialTick, VR_MOST_TICKS);
            // Under a menu it keeps its last picture.
            if (minecraft.screen == null && (VrPokedex.isTouched() || Util.getMillis() - drawnAt >= VR_FRAME_MS)) {
                Vector2f at = VrPokedex.cursor();
                draw(VrPokedex.screen(), Mth.floor(at.x), Mth.floor(at.y), vrTicks);
                vrTicks = 0.0F;
            }
            return;
        }
        Window window = minecraft.getWindow();
        double mouseX = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
        double mouseY = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
        HeldPokedex.followCursor(mouseX, mouseY, window.getGuiScaledWidth(), window.getGuiScaledHeight());
        if (minecraft.screen instanceof HoldScreen hold && hold.pokedex() instanceof PokedexGUI up) {
            Vector2f at = HeldPokedex.toScreen(mouseX, mouseY, window.getGuiScaledWidth(), window.getGuiScaledHeight());
            draw(up, Mth.floor(at.x), Mth.floor(at.y), partialTick);
            return;
        }
        // Hiding the HUD hides the hands too, but not tracked ones.
        if (minecraft.screen != null || !minecraft.options.getCameraType().isFirstPerson()
                || minecraft.options.hideGui && !WorldHands.isTracking()
                || CobblemonClient.INSTANCE.getPokedexUsageContext().getScanningGuiOpen()) {
            return;
        }
        boolean moving = HeldPokedex.isShown();
        if (!moving && !HandsOnConfig.on(HandsOnConfig.LIVE_DISPLAYS)) {
            return;
        }
        ItemStack stack = moving ? HeldPokedex.heldStack() : player.isUsingItem() && player.getUseItem().getItem() instanceof PokedexItem
                ? player.getUseItem() : lit(player);
        if (!(stack.getItem() instanceof PokedexItem pokedex)) {
            return;
        }
        PokedexGUI screen = PokedexScreens.live(pokedex.getType());
        if (screen == null || !moving && screen == drawn && Util.getMillis() - drawnAt < IN_HAND_FRAME_MS) {
            return;
        }
        Vector2f off = DisplayLayout.OFF_SCREEN;
        draw(screen, (int) off.x, (int) off.y, partialTick);
    }

    /** Called after each client tick: the screen on the displays lives on; leaving the world lets it go. */
    public static void tick() {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            PokedexScreens.forget();
            drawn = null;
            return;
        }
        // While it is up, the hold screen ticks it as the game's screen.
        if (drawn != null && !(minecraft.screen instanceof HoldScreen) && Util.getMillis() - drawnAt < TICK_WHILE_DRAWN_MS) {
            drawn.tick();
        }
    }

    /**
     * True when the item the game is drawing in a hand is the Pokedex whose displays show the drawn picture: lit by
     * Cobblemon's own rule (it lights the main hand's Pokedex, and the off hand's while the main hand holds none).
     */
    public static boolean shows(LivingEntity player, ItemStack stack) {
        if (drawn == null || !HandsOnConfig.on(HandsOnConfig.LIVE_DISPLAYS) || !DisplayTexture.ready()
                || !(stack.getItem() instanceof PokedexItem pokedex)
                || pokedex.getType() != drawn.getType()) {
            return false;
        }
        return stack == player.getMainHandItem()
                || stack == player.getOffhandItem() && !(player.getMainHandItem().getItem() instanceof PokedexItem);
    }

    /** The Pokedex in hand whose displays are lit, or an empty stack. */
    private static ItemStack lit(LocalPlayer player) {
        ItemStack main = player.getMainHandItem();
        if (main.getItem() instanceof PokedexItem) {
            return main;
        }
        ItemStack off = player.getOffhandItem();
        return off.getItem() instanceof PokedexItem ? off : ItemStack.EMPTY;
    }

    private static void draw(PokedexGUI screen, int mouseX, int mouseY, float partialTick) {
        PokedexScreens.refresh(screen);
        DisplayTexture.draw(screen, mouseX, mouseY, partialTick);
        drawn = screen;
        drawnAt = Util.getMillis();
    }
}
