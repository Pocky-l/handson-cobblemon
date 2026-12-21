package com.pockyl.handson_cobblemon.mixin;

import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.WalkInput;

/** The movement keys held while the Pokedex is up reach the player after the game has read its own. */
@Mixin(KeyboardInput.class)
abstract class KeyboardInputMixin {
    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$walkWithPokedex(boolean isSneaking, float sneakingSpeedMultiplier, CallbackInfo ci) {
        WalkInput.apply((Input) (Object) this, isSneaking, sneakingSpeedMultiplier);
    }
}
