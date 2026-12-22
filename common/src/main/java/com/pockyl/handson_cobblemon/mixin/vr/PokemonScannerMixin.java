package com.pockyl.handson_cobblemon.mixin.vr;

import com.cobblemon.mod.common.pokedex.scanner.PokemonScanner;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.pockyl.handson_cobblemon.client.vr.VrScan;

/**
 * The scanner of a Pokedex held up in a tracked hand (VR) finds the Pokemon seen through its pane, not the one before the nose.
 * On the client only: the server asks no more than how far the Pokemon is.
 */
@Mixin(PokemonScanner.class)
abstract class PokemonScannerMixin {
    @WrapOperation(method = "detectEntity", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getEyePosition(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 handson_cobblemon$fromTheEyes(Entity scanning, float partialTick, Operation<Vec3> original) {
        Vec3 from = VrScan.from(scanning);
        return from == null ? original.call(scanning, partialTick) : from;
    }

    @WrapOperation(method = "detectEntity", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;getViewVector(F)Lnet/minecraft/world/phys/Vec3;"))
    private Vec3 handson_cobblemon$throughThePane(Entity scanning, float partialTick, Operation<Vec3> original) {
        Vec3 look = VrScan.look(scanning);
        return look == null ? original.call(scanning, partialTick) : look;
    }
}
