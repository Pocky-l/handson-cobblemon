package com.pockyl.handson_cobblemon.mixin.held;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The fields of view of the world and of the hands, to cast the Pokemon's mouth into the hand's space. */
@Mixin(GameRenderer.class)
public interface FeedGameRendererAccessor {
    @Invoker("getFov")
    double handson_cobblemon$feedFov(Camera camera, float partialTick, boolean useFovSetting);
}
