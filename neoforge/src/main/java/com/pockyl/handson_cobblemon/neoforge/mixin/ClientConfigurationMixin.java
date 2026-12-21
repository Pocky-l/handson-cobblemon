package com.pockyl.handson_cobblemon.neoforge.mixin;

import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.pockyl.handson_cobblemon.net.BothSides;

import java.util.Map;

/**
 * A server without the mod refuses the client over its channels: said in the mod's own words instead of NeoForge's table of
 * channels when nothing else is missing. A server with another version of the mod says so itself ({@link NetworkRegistryMixin}).
 */
@Mixin(ClientConfigurationPacketListenerImpl.class)
abstract class ClientConfigurationMixin {
    /** Why the server refused each channel, NeoForge's own addition to the class. */
    @Shadow(remap = false)
    private Map<ResourceLocation, Component> failureReasons;

    @ModifyVariable(method = "createDisconnectScreen", at = @At("HEAD"), argsOnly = true, require = 0)
    private DisconnectionDetails handson_cobblemon$missingOnServer(DisconnectionDetails details) {
        if (!BothSides.onlyOurs(failureReasons.keySet())) {
            return details;
        }
        failureReasons = Map.of();
        return new DisconnectionDetails(BothSides.missingOnServer());
    }
}
