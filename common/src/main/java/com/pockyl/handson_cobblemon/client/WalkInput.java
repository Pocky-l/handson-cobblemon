package com.pockyl.handson_cobblemon.client;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.player.Input;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.effect.MobEffects;

import com.pockyl.handson_cobblemon.HandsOnConfig;

/**
 * The movement keys while the Pokedex is held up. The game hands a screen every key, and on NeoForge a movement key does
 * not even count as down while any screen is open, so the hold screen keeps which movement keys are down here and the
 * player's input reads them after the game has read its own ({@code KeyboardInput.tick}), the same on both loaders. Walk,
 * strafe, jump and sneak as the game would; sprint as its sprint key does. Nothing while the search box has the keyboard.
 */
public final class WalkInput {
    private static final int UP = 0;
    private static final int DOWN = 1;
    private static final int LEFT = 2;
    private static final int RIGHT = 3;
    private static final int JUMP = 4;
    private static final int SNEAK = 5;
    private static final int SPRINT = 6;
    /** The game's sprint needs this much forward impulse (its {@code hasEnoughImpulseToStartSprinting}). */
    private static final float SPRINT_IMPULSE = 0.8F;
    /** The game's sprint needs more food than this (its {@code hasEnoughFoodToStartSprinting}). */
    private static final int SPRINT_FOOD = 6;

    private static final boolean[] HELD = new boolean[7];
    private static boolean active;

    private WalkInput() {
    }

    /** The hold screen is shown: its keys move the player from now on. */
    static void start() {
        release();
        active = true;
    }

    /** The hold screen is gone: the game reads the keys afresh as it takes the mouse back. */
    static void stop() {
        release();
        active = false;
    }

    /** Lets go of every movement key: typing into the search, or the screen going. */
    static void release() {
        java.util.Arrays.fill(HELD, false);
    }

    /** True when this keyboard key is one of the movement keys; {@code down} is kept for it. */
    static boolean press(int keyCode, int scanCode, boolean down) {
        KeyMapping[] keys = keys(Minecraft.getInstance().options);
        for (int i = 0; i < keys.length; i++) {
            if (keys[i].matches(keyCode, scanCode)) {
                HELD[i] = down && HandsOnConfig.on(HandsOnConfig.WALK_WITH_POKEDEX);
                return true;
            }
        }
        return false;
    }

    /** After the game read its keys into the player's input: the keys held on the hold screen are added. */
    public static void apply(Input input, boolean isSneaking, float sneakingSpeedMultiplier) {
        if (!active) {
            return;
        }
        input.up |= HELD[UP];
        input.down |= HELD[DOWN];
        input.left |= HELD[LEFT];
        input.right |= HELD[RIGHT];
        input.jumping |= HELD[JUMP];
        input.shiftKeyDown |= HELD[SNEAK];
        input.forwardImpulse = impulse(input.up, input.down);
        input.leftImpulse = impulse(input.left, input.right);
        if (isSneaking) {
            input.forwardImpulse *= sneakingSpeedMultiplier;
            input.leftImpulse *= sneakingSpeedMultiplier;
        }
        LocalPlayer player = Minecraft.getInstance().player;
        if (HELD[SPRINT] && player != null && !player.isSprinting() && input.forwardImpulse >= SPRINT_IMPULSE
                && !input.shiftKeyDown && !player.isUsingItem() && !player.hasEffect(MobEffects.BLINDNESS)
                && (player.getFoodData().getFoodLevel() > SPRINT_FOOD || player.getAbilities().mayfly)) {
            player.setSprinting(true);
        }
    }

    private static float impulse(boolean towards, boolean away) {
        return towards == away ? 0.0F : towards ? 1.0F : -1.0F;
    }

    private static KeyMapping[] keys(Options options) {
        return new KeyMapping[] {options.keyUp, options.keyDown, options.keyLeft, options.keyRight, options.keyJump,
                options.keyShift, options.keySprint};
    }
}
