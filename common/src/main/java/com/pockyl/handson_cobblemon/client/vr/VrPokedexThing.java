package com.pockyl.handson_cobblemon.client.vr;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import com.pockyl.diegesis.api.client.AirThing;
import com.pockyl.diegesis.api.client.HandBeam;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.client.HeldPokedexRenderer;

/** The open Pokedex drawn where it hangs in the world (VR), with the beams of the hands that point at it. */
final class VrPokedexThing implements AirThing {
    @Override
    public boolean isShown() {
        return VrPokedex.isShown();
    }

    @Override
    public void frame(float partialTick) {
        VrPokedex.frame();
    }

    @Override
    public void draw(PoseStack pose, Vec3 camera, MultiBufferSource buffers, float partialTick) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null) {
            return;
        }
        Vec3 at = VrPokedex.at();
        float scale = WorldHands.scale();
        pose.pushPose();
        pose.translate(at.x - camera.x, at.y - camera.y, at.z - camera.z);
        pose.scale(scale, scale, scale);
        pose.mulPose(VrPokedex.device());
        HeldPokedexRenderer.device(pose, buffers, VrPokedex.stack(), VrPokedex.bend(), true,
                LevelRenderer.getLightColor(minecraft.level, BlockPos.containing(at)));
        pose.popPose();
        for (InteractionHand hand : InteractionHand.values()) {
            Vec3 end = VrPokedex.beam(hand);
            if (end != null) {
                WorldHands.drawnHand(hand).ifPresent(by ->
                        HandBeam.draw(pose, buffers, camera, by.tip(), end, VrPokedex.isPressing(hand)));
            }
        }
    }
}
