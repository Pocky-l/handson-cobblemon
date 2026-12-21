package com.pockyl.handson_cobblemon;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

/** Constants shared by both loaders. The mod is client-side only and registers nothing. */
public final class HandsOnCobblemon {
    public static final String MOD_ID = "handson_cobblemon";
    public static final Logger LOGGER = LogUtils.getLogger();

    private HandsOnCobblemon() {
    }

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
