package com.pockyl.handson_cobblemon.mixin.held;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.Feeding;

/** Moves the feeding on each game tick. */
@Mixin(Minecraft.class)
abstract class FeedMinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$feedTick(CallbackInfo ci) {
        Feeding.tick((Minecraft) (Object) this);
    }
}
