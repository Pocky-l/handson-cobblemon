package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.client.net.pasture.PokemonPasturedHandler;
import com.cobblemon.mod.common.client.net.pasture.PokemonUnpasturedHandler;
import com.cobblemon.mod.common.client.net.pasture.UpdatePastureConflictFlagHandler;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.pockyl.handson_cobblemon.station.PastureBehavior;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Cobblemon's client handlers for a Pokemon put into or taken out of the pasture and for its defend flag change the pasture
 * screen they find in {@code Minecraft.screen}, and only when it is the PC screen. At the pasture's station that field holds
 * the station's own screen and the pasture screen is on the monitor, so the list on it would never change. Their read of the
 * field is given the monitor's screen instead while a station shows one ({@link PastureBehavior#screenForHandlers}); nothing
 * else changes. A mixin into Cobblemon, as these handlers have no other way in: they are Cobblemon's packet handlers.
 */
@Mixin({PokemonPasturedHandler.class, PokemonUnpasturedHandler.class, UpdatePastureConflictFlagHandler.class})
abstract class PastureHandlersMixin {
    // opcode 180 is GETFIELD (the ASM classes are not on this module's compile path). A wrap, not a Redirect: Loom's
    // remapper writes Redirect's single At as an array, which MixinExtras cannot read on Fabric (the client crashed at
    // start); WrapOperation takes an array of At anyway.
    @WrapOperation(method = "handle", require = 0, at = @At(value = "FIELD", opcode = 180,
            target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;"))
    private Screen handson_cobblemon$pastureOnMonitor(Minecraft minecraft, Operation<Screen> original) {
        return PastureBehavior.screenForHandlers(original.call(minecraft));
    }
}
