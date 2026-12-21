package com.pockyl.handson_cobblemon.mixin;

import com.pockyl.handson_cobblemon.client.PokedexScreens;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * The server sent Pokedex data (all of it, or the records of the Pokemon just seen or caught): the kept Pokedex screens are
 * brought up to date ({@link PokedexScreens#refresh}). Cobblemon's own screen never needs it, as it is built anew each time
 * it opens. A mixin into Cobblemon, as its client data has no event; if Cobblemon renames these, the screens only stay as
 * they were opened.
 */
@Mixin(targets = "com.cobblemon.mod.common.api.storage.player.client.ClientPokedexManager$Companion")
abstract class PokedexDataMixin {
    @Inject(method = {"runAction", "runIncremental"}, at = @At("TAIL"), require = 0, remap = false)
    private void handson_cobblemon$pokedexDataChanged(CallbackInfo ci) {
        PokedexScreens.dataChanged();
    }
}
