package com.pockyl.handson_cobblemon.mixin.others;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.client.others.OthersPokedex;

/** Every client tick: one's own Pokedex up or down told to the server, the others' kept or put away. */
@Mixin(Minecraft.class)
abstract class OthersMinecraftMixin {
    @Inject(method = "tick", at = @At("TAIL"))
    private void handson_cobblemon$othersPokedex(CallbackInfo ci) {
        OthersPokedex.tick();
    }
}
