package com.pockyl.handson_cobblemon.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.client.DisplayTexture;
import com.pockyl.handson_cobblemon.client.ScreenDisplay;
import com.pockyl.handson_cobblemon.station.LecternBehavior;
import com.pockyl.handson_cobblemon.station.LeftWorld;
import com.pockyl.handson_cobblemon.station.PastureBehavior;
import com.pockyl.handson_cobblemon.station.PcBehavior;
import com.pockyl.handson_cobblemon.client.HeldPokedex;
import com.pockyl.handson_cobblemon.client.LecternDisplay;
import com.pockyl.handson_cobblemon.client.PokedexDisplay;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.client.vr.VrScan;

/**
 * Every way Cobblemon opens its Pokedex screen ends in {@code setScreen}: the one from the item in hand is held up instead,
 * the PC's screen sent for a PC station goes onto its monitor, the pasture's onto its small monitor, and the one a lectern
 * sends for its station onto the Pokedex lying there. With tracked hands (VR) the Pokedex opens in the hand without any screen.
 * Each frame starts with the Pokedex displays' picture, each tick ends with the live Pokedex screen's tick. While that
 * picture is drawn, the display stands for the window (so do the TM Machine's and the PC's displays at their stations): Cobblemon's tooltips bind "the main target" around their blur, and
 * all that followed them would land on the window instead of the display.
 */
@Mixin(Minecraft.class)
abstract class MinecraftMixin {
    @Inject(method = "setScreen", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$pcOnMonitor(Screen screen, CallbackInfo ci) {
        if (VrPokedex.onSetScreen(screen) || PcBehavior.onSetScreen(screen) || LecternBehavior.onSetScreen(screen)
                || PastureBehavior.onSetScreen(screen)) {
            ci.cancel();
        }
    }

    /** In VR the use button puts away the Pokedex it opened. */
    @Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$putAwayInVr(CallbackInfo ci) {
        if (VrPokedex.onUse()) {
            ci.cancel();
        }
    }

    @ModifyVariable(method = "setScreen", at = @At("HEAD"), argsOnly = true)
    private Screen handson_cobblemon$holdPokedex(Screen screen) {
        return HeldPokedex.hold(screen);
    }

    @Inject(method = "runTick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void handson_cobblemon$drawPokedexDisplays(boolean renderLevel, CallbackInfo ci) {
        // A screen takes the ticks since the last frame, as GameRenderer gives it, not the partial tick:
        // Cobblemon advances its models' animations by this value, and the partial tick ran them too fast.
        float frameTicks = ((Minecraft) (Object) this).getTimer().getRealtimeDeltaTicks();
        PokedexDisplay.beforeFrame(frameTicks);
        VrScan.beforeFrame(frameTicks);
        LecternDisplay.beforeFrame(frameTicks);
        ScreenDisplay.beforeFrames(frameTicks);
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void handson_cobblemon$tickPokedexDisplays(CallbackInfo ci) {
        LeftWorld.tick();
        PokedexDisplay.tick();
        VrPokedex.tick();
    }

    @Inject(method = "getMainRenderTarget", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$displayAsWindow(CallbackInfoReturnable<RenderTarget> cir) {
        RenderTarget display = DisplayTexture.drawingTarget();
        if (display == null) {
            display = ScreenDisplay.drawingTarget();
        }
        if (display != null) {
            cir.setReturnValue(display);
        }
    }
}
