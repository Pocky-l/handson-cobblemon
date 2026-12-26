package com.pockyl.handson_cobblemon.net;

import com.pockyl.handson_cobblemon.client.others.OthersPokedex;
import com.pockyl.handson_cobblemon.net.ModPayloads.PetPayload;
import com.pockyl.handson_cobblemon.touch.TouchSync;

/** The client's ends of the payloads, the same on both loaders; called once the loader's sending is set. */
public final class ModNetworkClient {
    private ModNetworkClient() {
    }

    public static void init() {
        TouchSync.setSender((pokemonId, active) -> ModNetwork.sendToServer(new PetPayload(pokemonId, active)));
        ModPayloads.onPetRelay(relay -> TouchSync.receive(relay.playerId(), relay.pokemonId(), relay.active()));
        ModPayloads.onPetWild(rule -> TouchSync.receiveWild(rule.allowed()));
        PokedexSync.onRelay(OthersPokedex::receive);
    }
}
