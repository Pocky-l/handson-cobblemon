package com.pockyl.handson_cobblemon.mixin.held;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.Holder;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.Feeding;

/**
 * Cobblemon's eating sound reaches the client the moment the server gives the item; while the hand is still on its way
 * it is held back and played as the Pokemon bites.
 */
@Mixin(ClientLevel.class)
abstract class FeedSoundMixin {
    @Inject(method = "playSeededSound(Lnet/minecraft/world/entity/player/Player;DDDLnet/minecraft/core/Holder;"
            + "Lnet/minecraft/sounds/SoundSource;FFJ)V", at = @At("HEAD"), cancellable = true, require = 0)
    private void handson_cobblemon$hold(Player player, double x, double y, double z, Holder<SoundEvent> sound, SoundSource source,
                                        float volume, float pitch, long seed, CallbackInfo ci) {
        if (Feeding.holdSound(x, y, z, sound, source, volume, pitch, seed)) {
            ci.cancel();
        }
    }
}
