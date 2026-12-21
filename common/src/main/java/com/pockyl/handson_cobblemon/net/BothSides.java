package com.pockyl.handson_cobblemon.net;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.Collection;

/**
 * The mod is needed on the server and on the client, both with the same payloads ({@link ModPayloads#VERSION}): what a player
 * refused at the join is told. The loaders find out who lacks it, each its own way.
 */
public final class BothSides {
    private static final String PAGE = "curseforge.com/minecraft/mc-mods/hands-on-cobblemon";

    private BothSides() {
    }

    /** The server has the mod, the client does not: in plain words, the client has none of the mod's lang files. */
    public static Component missingOnClient() {
        return Component.literal("This server needs the mod Hands-On Cobblemon in your game too. Get it at " + PAGE);
    }

    /** The client has the mod, the server does not. */
    public static Component missingOnServer() {
        return Component.translatable("handson_cobblemon.join.missing_on_server");
    }

    /** Both have the mod with different payloads; {@code serverHas}: the server's version of the mod, the one to install. */
    public static Component otherVersion(String serverHas) {
        return Component.translatable("handson_cobblemon.join.other_version", serverHas, PAGE);
    }

    /** Whether the channels are all this mod's: then its own words say it, else the loader's list of every mod does. */
    public static boolean onlyOurs(Collection<ResourceLocation> channels) {
        return !channels.isEmpty() && channels.stream().allMatch(BothSides::ours);
    }

    public static boolean ours(ResourceLocation channel) {
        return HandsOnCobblemon.MOD_ID.equals(channel.getNamespace());
    }
}
