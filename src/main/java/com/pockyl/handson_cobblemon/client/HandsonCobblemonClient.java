package com.pockyl.handson_cobblemon.client;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

import com.pockyl.handson_cobblemon.HandsonCobblemon;

@Mod(value = HandsonCobblemon.MOD_ID, dist = Dist.CLIENT)
public final class HandsonCobblemonClient {
    public HandsonCobblemonClient(ModContainer container) {
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }
}
