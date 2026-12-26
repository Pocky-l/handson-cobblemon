package com.pockyl.handson_cobblemon.neoforge;

import net.minecraft.client.Minecraft;
import net.neoforged.fml.ModContainer;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.network.PacketDistributor;

import com.pockyl.handson_cobblemon.client.ConfigScreen;
import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.VrPokedex;
import com.pockyl.handson_cobblemon.healing.VrPalm;
import com.pockyl.handson_cobblemon.held.VrGive;
import com.pockyl.handson_cobblemon.net.ModNetwork;
import com.pockyl.handson_cobblemon.net.ModNetworkClient;
import com.pockyl.handson_cobblemon.party.VrParty;
import com.pockyl.handson_cobblemon.touch.VrPetting;

/** The client's half on NeoForge; loaded on the client only. */
final class NeoForgeClient {
    private NeoForgeClient() {
    }

    static void init(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, (mod, parent) -> new ConfigScreen(parent));
        ModNetwork.setClient(payload -> {
            if (Minecraft.getInstance().getConnection() != null) {
                PacketDistributor.sendToServer(payload);
            }
        });
        ModNetworkClient.init();
        VrParty.registerLook();
        OtherHands.init();
        VrPetting.register();
        VrPokedex.register();
        VrGive.register();
        VrPalm.register();
        VrParty.register();
    }
}
