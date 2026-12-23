package com.pockyl.handson_cobblemon.mixin.party;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.party.VrParty;

/** A tracked hand (VR) at the party's panel and the balls it threw are looked at before anything is drawn, once for both eyes. */
@Mixin(Minecraft.class)
abstract class PartyFrameMixin {
    @Inject(method = "runTick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/GameRenderer;render(Lnet/minecraft/client/DeltaTracker;Z)V"))
    private void handson_cobblemon$partyBalls(boolean renderLevel, CallbackInfo ci) {
        VrParty.frame((Minecraft) (Object) this);
    }
}
