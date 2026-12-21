package com.pockyl.handson_cobblemon.neoforge.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.configuration.ServerConfigurationPacketListener;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.negotiation.NegotiationResult;
import net.neoforged.neoforge.network.payload.ModdedNetworkQueryComponent;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.net.BothSides;

import java.util.Map;
import java.util.Set;

/**
 * The server refuses a client over this mod alone in the mod's own words: what is missing and where to get it, instead of
 * NeoForge's table of channels. The refusal itself is NeoForge's; should this no longer apply, its table is shown.
 */
@Mixin(NetworkRegistry.class)
abstract class NetworkRegistryMixin {
    @Inject(method = "initializeNeoForgeConnection(Lnet/minecraft/network/protocol/configuration/ServerConfigurationPacketListener;Ljava/util/Map;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/network/protocol/configuration/ServerConfigurationPacketListener;send(Lnet/minecraft/network/protocol/common/custom/CustomPacketPayload;)V", ordinal = 0),
            cancellable = true, require = 0)
    private static void handson_cobblemon$refuse(ServerConfigurationPacketListener listener,
                                                 Map<ConnectionProtocol, Set<ModdedNetworkQueryComponent>> clientChannels,
                                                 CallbackInfo ci, @Local NegotiationResult result) {
        if (!BothSides.onlyOurs(result.failureReasons().keySet())) {
            return;
        }
        boolean clientHasIt = clientChannels.values().stream().flatMap(Set::stream).anyMatch(channel -> BothSides.ours(channel.id()));
        listener.disconnect(clientHasIt ? BothSides.otherVersion(handson_cobblemon$version()) : BothSides.missingOnClient());
        ci.cancel();
    }

    private static String handson_cobblemon$version() {
        return ModList.get().getModContainerById(HandsOnCobblemon.MOD_ID)
                .map(mod -> mod.getModInfo().getVersion().toString()).orElse("");
    }
}
