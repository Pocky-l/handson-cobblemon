package com.pockyl.handson_cobblemon.touch;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.Util;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.function.Function;

/**
 * The sleeve and the fading arm of the petting hand. Drawn as the game draws a translucent entity, whose shader drops a
 * texel only where the skin itself is clear, so a corner's opacity can fall smoothly to nothing; but with back faces
 * culled, so the far side of the arm never shows through its near side. Two types of one look, so the sleeve is drawn,
 * and its depth written, before the fading arm under it: a half-clear arm then shows one layer, as the solid arm does.
 */
final class PetArmRenderTypes extends RenderType {
    private static final Function<ResourceLocation, RenderType> SLEEVE = Util.memoize(skin -> of("handson_cobblemon_pet_sleeve", skin));
    private static final Function<ResourceLocation, RenderType> ARM = Util.memoize(skin -> of("handson_cobblemon_pet_arm", skin));

    private PetArmRenderTypes(String name, VertexFormat format, VertexFormat.Mode mode, int bufferSize, boolean crumbling, boolean sort,
                              Runnable setup, Runnable clear) {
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
        return new PetArmRenderTypes(name, DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS, 1536, false, true,
                () -> shards.forEach(RenderStateShard::setupRenderState), () -> shards.forEach(RenderStateShard::clearRenderState));
    }
}
