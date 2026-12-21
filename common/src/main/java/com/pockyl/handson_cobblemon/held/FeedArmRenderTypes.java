package com.pockyl.handson_cobblemon.held;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Function;

/**
 * The sleeve and the fading arm of the feeding hand: the game's translucent entity look (a corner's opacity can fall
 * smoothly to nothing) with back faces culled, so the far side of the arm never shows through its near side. The sleeve
 * is drawn, its depth written, before the arm under it, so a half-clear arm shows one layer.
 */
final class FeedArmRenderTypes extends RenderType {
    private static final Function<ResourceLocation, RenderType> SLEEVE = Util.memoize(skin -> of("handson_cobblemon_feed_sleeve", skin));
    private static final Function<ResourceLocation, RenderType> ARM = Util.memoize(skin -> of("handson_cobblemon_feed_arm", skin));

    private FeedArmRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling,
                               boolean sort, Runnable setup, Runnable clear) {
        super(name, format, mode, bufferSize, crumbling, sort, setup, clear);
    }

    static RenderType sleeve(ResourceLocation skin) {
        return SLEEVE.apply(skin);
    }

    static RenderType arm(ResourceLocation skin) {
        return ARM.apply(skin);
    }

    /** A render type from state shards, built without {@code RenderType.create} (not public in plain Minecraft). */
    private static RenderType of(String name, ResourceLocation skin) {
        List<RenderStateShard> shards = List.of(new TextureStateShard(skin, false, false), RENDERTYPE_ENTITY_TRANSLUCENT_SHADER,
                TRANSLUCENT_TRANSPARENCY, LEQUAL_DEPTH_TEST, CULL, LIGHTMAP, OVERLAY, COLOR_DEPTH_WRITE);
        return new FeedArmRenderTypes(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
                () -> shards.forEach(RenderStateShard::setupRenderState), () -> shards.forEach(RenderStateShard::clearRenderState));
    }
}
