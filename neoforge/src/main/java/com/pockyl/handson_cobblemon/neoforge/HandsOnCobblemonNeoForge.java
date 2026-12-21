package com.pockyl.handson_cobblemon.neoforge;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.net.PetRelay;
import com.pockyl.handson_cobblemon.net.PokedexSync;

/** NeoForge entry: the config, the payloads and the server's ticks; the rest is in the mixins and the client setup. */
@Mod(HandsOnCobblemon.MOD_ID)
public final class HandsOnCobblemonNeoForge {
    public HandsOnCobblemonNeoForge(IEventBus modBus, ModContainer container) {
        HandsOnConfig.load(FMLPaths.CONFIGDIR.get());
        modBus.addListener(NeoForgeNetwork::register);
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> PetRelay.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> PokedexSync.tick(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> {
            PetRelay.forget();
            PokedexSync.forget();
        });
        if (net.neoforged.fml.loading.FMLEnvironment.dist.isClient()) {
            com.pockyl.handson_cobblemon.station.Stations.initClient();
            NeoForgeClient.init(container);
        }
    }
}
