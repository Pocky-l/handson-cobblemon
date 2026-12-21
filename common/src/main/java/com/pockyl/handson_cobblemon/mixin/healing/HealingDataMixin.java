package com.pockyl.handson_cobblemon.mixin.healing;

import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.healing.HealingDeals;

/**
 * A Healing Machine's block entity arriving from the server is the start or the end of a heal there. Vanilla's handler, on
 * the main thread once the block entity has loaded it: chunk loads go another way, so a heal already running is never
 * taken for a new one.
 */
@Mixin(ClientPacketListener.class)
abstract class HealingDataMixin {
    @Inject(method = "handleBlockEntityData", at = @At("TAIL"), require = 0)
    private void handson_cobblemon$healing(ClientboundBlockEntityDataPacket packet, CallbackInfo ci) {
        HealingDeals.onBlockEntityData(packet.getPos());
    }
}
