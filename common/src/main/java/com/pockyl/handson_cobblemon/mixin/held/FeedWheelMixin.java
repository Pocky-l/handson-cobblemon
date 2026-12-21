package com.pockyl.handson_cobblemon.mixin.held;

import com.cobblemon.mod.common.client.gui.interact.wheel.InteractTypePokemon;
import com.cobblemon.mod.common.net.messages.server.pokemon.interact.InteractPokemonPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.held.Feeding;

/**
 * Cobblemon's wheel sends the player's pick for their Pokemon; "held item" gives it the item in the main hand to hold (or
 * takes back what it holds), and the hand then hands it over. Only the client sends this packet.
 */
@Mixin(InteractPokemonPacket.class)
abstract class FeedWheelMixin {
    @Inject(method = "sendToServer", at = @At("HEAD"), remap = false, require = 0)
    private void handson_cobblemon$hold(CallbackInfo ci) {
        InteractPokemonPacket packet = (InteractPokemonPacket) (Object) this;
        if (packet.getInteractType() == InteractTypePokemon.HELD_ITEM) {
            Feeding.afterHoldPick(packet.getPokemonID());
        }
    }
}
