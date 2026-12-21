package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.campfirepot.CampfirePotBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * The lid of a Cobblemon campfire pot, cut out of Cobblemon's own model of the shut pot at run time: what lies inside the rim
 * above the walls' lower part (the plate, its strip and the knob). Nothing of Cobblemon is copied, and a resource pack that
 * redraws the pot redraws this lid with it.
 */
final class PotLid {
    /** The lid's box in the pot model, pixels: inside the walls, from the plate's underside to the top of the knob. */
    private static final float MIN_XZ = 3.0F / 16.0F;
    private static final float MAX_XZ = 13.0F / 16.0F;
    private static final float MIN_Y = 5.0F / 16.0F;
    private static final float MAX_Y = 7.0F / 16.0F;
    private static final float EPSILON = 0.01F / 16.0F;
    /** Ints per vertex in a baked quad (the block format: position, colour, texture, light, normal). */
    private static final int STRIDE = 8;

    private BlockState state;
    private List<BakedQuad> quads = List.of();

    /** Cuts the lid out of the shut pot of the given block (once per pot colour). */
    void use(CampfirePotBlock block) {
        BlockState shut = block.defaultBlockState().setValue(HorizontalDirectionalBlock.FACING, Direction.NORTH)
                .setValue(CampfirePotBlock.Companion.getOPEN(), false).setValue(CampfirePotBlock.Companion.getOCCUPIED(), false);
        if (shut.equals(state)) {
            return;
        }
        state = shut;
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(shut);
        RandomSource random = RandomSource.create(42L);
        List<BakedQuad> found = new ArrayList<>();
        for (Direction side : Direction.values()) {
            collect(model.getQuads(shut, side, random), found);
        }
        collect(model.getQuads(shut, null, random), found);
        quads = List.copyOf(found);
    }

    private static void collect(List<BakedQuad> from, List<BakedQuad> into) {
        for (BakedQuad quad : from) {
            if (inLid(quad.getVertices())) {
                into.add(quad);
            }
        }
    }

    private static boolean inLid(int[] vertices) {
        for (int i = 0; i + 2 < vertices.length; i += STRIDE) {
            float x = Float.intBitsToFloat(vertices[i]);
            float y = Float.intBitsToFloat(vertices[i + 1]);
            float z = Float.intBitsToFloat(vertices[i + 2]);
            if (x < MIN_XZ - EPSILON || x > MAX_XZ + EPSILON || z < MIN_XZ - EPSILON || z > MAX_XZ + EPSILON
                    || y < MIN_Y - EPSILON || y > MAX_Y + EPSILON) {
                return false;
            }
        }
        return true;
    }

    /**
     * Draws the lid with the pot model's own corner at {@code (x, y, z)} pixels from the pose's origin, so that the lid sits
     * where the shut pot has it.
     */
    void paint(PoseStack poseStack, MultiBufferSource buffers, int light, float x, float y, float z) {
        if (quads.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.translate(x, y, z);
        poseStack.scale(16.0F, 16.0F, 16.0F);
        VertexConsumer consumer = buffers.getBuffer(Sheets.cutoutBlockSheet());
        PoseStack.Pose pose = poseStack.last();
        for (BakedQuad quad : quads) {
            consumer.putBulkData(pose, quad, 1.0F, 1.0F, 1.0F, 1.0F, light, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }
}
