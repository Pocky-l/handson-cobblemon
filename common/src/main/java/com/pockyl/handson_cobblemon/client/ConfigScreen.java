package com.pockyl.handson_cobblemon.client;

import com.mojang.serialization.Codec;
import net.minecraft.client.Minecraft;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.network.chat.Component;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnConfig;
import com.pockyl.handson_cobblemon.HandsOnConfig.Option;

/** The mod's options in game ({@link HandsOnConfig}), opened from the mod list; saved when it is closed. */
public final class ConfigScreen extends OptionsSubScreen {
    private static final String KEY = HandsOnCobblemon.MOD_ID + ".config.";

    public ConfigScreen(Screen parent) {
        super(parent, Minecraft.getInstance().options, Component.translatable(KEY + "title"));
    }

    @Override
    protected void addOptions() {
        list.addBig(toggle(HandsOnConfig.HELD_POKEDEX));
        list.addSmall(toggle(HandsOnConfig.LIVE_DISPLAYS), toggle(HandsOnConfig.WALK_WITH_POKEDEX));
        list.addSmall(slider(HandsOnConfig.POKEDEX_DISTANCE), slider(HandsOnConfig.POKEDEX_TILT));
        list.addSmall(slider(HandsOnConfig.POKEDEX_MOTION), toggle(HandsOnConfig.OTHERS_POKEDEX));
        if (WorldHands.isVr()) {
            list.addSmall(slider(HandsOnConfig.VR_POKEDEX_SIZE), toggle(HandsOnConfig.VR_THROW));
        }
        list.addSmall(toggle(HandsOnConfig.PETTING), toggle(HandsOnConfig.PET_WILD));
        list.addSmall(toggle(HandsOnConfig.COME_TO_HAND), toggle(HandsOnConfig.FEEDING));
        list.addSmall(toggle(HandsOnConfig.HEALING), toggle(HandsOnConfig.CAMPFIRE_POT));
        list.addSmall(toggle(HandsOnConfig.TM_MACHINE), toggle(HandsOnConfig.PC));
        list.addSmall(toggle(HandsOnConfig.PASTURE), toggle(HandsOnConfig.LECTERN));
    }

    @Override
    public void removed() {
        HandsOnConfig.save();
    }

    private static OptionInstance<Boolean> toggle(Option<Boolean> option) {
        return OptionInstance.createBoolean(KEY + option.key,
                OptionInstance.cachedConstantTooltip(Component.translatable(KEY + option.key + ".hint")), option.get(), option::set);
    }

    private static OptionInstance<Double> slider(Option<Double> option) {
        double least = option.least;
        double most = option.most;
        return new OptionInstance<>(KEY + option.key,
                OptionInstance.cachedConstantTooltip(Component.translatable(KEY + option.key + ".hint")),
                (name, value) -> Component.translatable("options.percent_value", name, Math.round(value * 100.0)),
                OptionInstance.UnitDouble.INSTANCE.xmap(share -> least + Math.round(share * (most - least) * 20.0) / 20.0,
                        value -> (value - least) / (most - least)),
                Codec.doubleRange(least, most), option.get(), option::set);
    }
}
