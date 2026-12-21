package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.client.net.pasture.ClosePastureHandler;
import com.pockyl.handson_cobblemon.station.PastureBehavior;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server closes the pasture's screen (too many Pokemon nearby). Cobblemon's handler ends the screen only when it is
 * {@code Minecraft.screen}; at the pasture's station it is on the monitor, so the station ends it the same way and leaves
 * ({@link PastureBehavior#closeFromServer}). Without a station showing one, Cobblemon's handler runs as it is. A mixin into
 * Cobblemon, as its packet handler has no other way in.
 */
@Mixin(ClosePastureHandler.class)
abstract class PastureCloseMixin {
    // By name only: the descriptor names Minecraft's class, which differs between the loaders. The generic bridge method of the
    // same name only calls the real one, so a station's close is taken at the first.
    @Inject(method = "handle", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private void handson_cobblemon$closeOnMonitor(CallbackInfo ci) {
        if (PastureBehavior.closeFromServer()) {
            ci.cancel();
        }
    }
}
