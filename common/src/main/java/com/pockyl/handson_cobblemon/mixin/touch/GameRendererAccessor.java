package com.pockyl.handson_cobblemon.mixin.touch;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The fields of view of the world and of the hands, to cast a spot in the world into the hand's space. */
@Mixin(GameRenderer.class)
public interface GameRendererAccessor {
    @Invoker("getFov")
    double handson_cobblemon$getFov(Camera camera, float partialTick, boolean useFovSetting);
}
