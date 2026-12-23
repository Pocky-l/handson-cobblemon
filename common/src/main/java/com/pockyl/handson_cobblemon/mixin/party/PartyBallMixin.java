package com.pockyl.handson_cobblemon.mixin.party;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.client.render.pokemon.PokemonRenderer;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.party.VrParty;

/**
 * Cobblemon draws a ball flying from the player to a Pokemon that is sent out, until that ball is done. For one whose ball a
 * tracked hand threw (VR) it is not drawn: the thrown one is in the air already. Nothing of Cobblemon's own state is touched.
 */
@Mixin(value = PokemonRenderer.class, remap = false)
abstract class PartyBallMixin {
    @WrapOperation(method = "renderTransition", require = 0, remap = false, at = @At(value = "INVOKE", remap = false,
            target = "Lcom/cobblemon/mod/common/client/entity/PokemonClientDelegate;getBallDone()Z"))
    private boolean handson_cobblemon$thrownByHand(PokemonClientDelegate delegate, Operation<Boolean> done,
                                                   @Local(argsOnly = true) PokemonEntity entity) {
        return VrParty.hasThrown(entity) || done.call(delegate);
    }
}
