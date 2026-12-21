package com.pockyl.handson_cobblemon.fabric;

import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

import com.pockyl.handson_cobblemon.client.ConfigScreen;

/** The mod's options behind Mod Menu's config button. */
public final class ModMenuPlugin implements ModMenuApi {
    @Override
    public ConfigScreenFactory<?> getModConfigScreenFactory() {
        return ConfigScreen::new;
    }
}
