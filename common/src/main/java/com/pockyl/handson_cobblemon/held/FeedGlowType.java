package com.pockyl.handson_cobblemon.held;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;

import java.util.List;

/**
 * The game's lightning without its depth, for the glow round a stone or TM that still sinks into the Pokemon: the item is drawn
 * after the glow, which stands a little nearer to the eyes and would hide it.
 */
final class FeedGlowType extends RenderType {
    static final RenderType GLOW = of();

    private FeedGlowType(Runnable setup, Runnable clear) {
        super("handson_cobblemon_feed_glow", DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 1536, false, true, setup, clear);
    }

    /** Built without {@code RenderType.create} (not public in plain Minecraft). */
    private static RenderType of() {
        List<RenderStateShard> shards = List.of(RENDERTYPE_LIGHTNING_SHADER, LIGHTNING_TRANSPARENCY, LEQUAL_DEPTH_TEST, CULL, COLOR_WRITE);
        return new FeedGlowType(() -> shards.forEach(RenderStateShard::setupRenderState),
                () -> shards.forEach(RenderStateShard::clearRenderState));
    }
}
