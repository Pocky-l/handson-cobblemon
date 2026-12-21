package com.pockyl.handson_cobblemon.mixin.station;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/**
 * The pixels of an item's icon, read by the kitchen helpers for the colour of what is poured or shaken in (the family's shared
 * code). An accessor only: it changes nothing. NeoForge has a getter for them, Fabric does not.
 */
@Mixin(SpriteContents.class)
public interface SpriteContentsAccessor {
    @Accessor("originalImage")
    NativeImage handson$originalImage();
}
