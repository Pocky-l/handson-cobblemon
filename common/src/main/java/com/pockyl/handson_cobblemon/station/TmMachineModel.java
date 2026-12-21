package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.tmmachine.TMMachineBlock;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Cobblemon's own TM Machine model, cut at run time into the parts the station moves: the body, the glass lid (turned about its
 * hinge), the disc on the reader (turned while it burns) and the finished disc sticking out of the front (slid out when it is
 * made). The model of the machine's live state is used, shut and facing north, so the disc and the finished disc are there
 * exactly when Cobblemon shows them; nothing of Cobblemon is copied, and a resource pack that redraws the machine redraws
 * the station.
 */
final class TmMachineModel {
    enum Part {
        BODY, LID, DISC, DISPENSED
    }

    /** Heights in the model, pixels: the top of the body (the lid's hinge), the glass, the disc, the finished disc. */
    static final float TOP = 5.0F;
    static final float GLASS = 6.0F;
    static final float DISC = 5.5F;
    static final float DISPENSED_Y = 2.5F;
    private static final float EPSILON = 0.01F;
    /** Ints per vertex in a baked quad (the block format: position, colour, texture, light, normal). */
    private static final int STRIDE = 8;

    private BlockState state;
    private final Map<Part, List<BakedQuad>> parts = new EnumMap<>(Part.class);

    /** Cuts the model of the machine's state, shut and facing north (once per look). */
    void use(BlockState live) {
        if (!live.hasProperty(TMMachineBlock.Companion.getOPEN())) {
            return;
        }
        BlockState shut = live.setValue(TMMachineBlock.Companion.getFACING(), Direction.NORTH)
                .setValue(TMMachineBlock.Companion.getOPEN(), false);
        if (shut.hasProperty(BlockStateProperties.WATERLOGGED)) {
            shut = shut.setValue(BlockStateProperties.WATERLOGGED, false);
        }
        if (shut.equals(state)) {
            return;
        }
        state = shut;
        for (Part part : Part.values()) {
            parts.put(part, new ArrayList<>());
        }
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(shut);
        RandomSource random = RandomSource.create(42L);
        for (Direction side : Direction.values()) {
            sort(model.getQuads(shut, side, random));
        }
        sort(model.getQuads(shut, null, random));
    }

    boolean has(Part part) {
        List<BakedQuad> quads = parts.get(part);
        return quads != null && !quads.isEmpty();
    }

    private void sort(List<BakedQuad> quads) {
        for (BakedQuad quad : quads) {
            parts.get(partOf(quad.getVertices())).add(quad);
        }
    }

    private static Part partOf(int[] vertices) {
        float minX = Float.MAX_VALUE;
        float maxX = -Float.MAX_VALUE;
        float minY = Float.MAX_VALUE;
        float maxY = -Float.MAX_VALUE;
        float minZ = Float.MAX_VALUE;
        float maxZ = -Float.MAX_VALUE;
        for (int i = 0; i + 2 < vertices.length; i += STRIDE) {
            float x = Float.intBitsToFloat(vertices[i]) * 16.0F;
            float y = Float.intBitsToFloat(vertices[i + 1]) * 16.0F;
            float z = Float.intBitsToFloat(vertices[i + 2]) * 16.0F;
            minX = Math.min(minX, x);
            maxX = Math.max(maxX, x);
            minY = Math.min(minY, y);
            maxY = Math.max(maxY, y);
            minZ = Math.min(minZ, z);
            maxZ = Math.max(maxZ, z);
        }
        boolean flat = maxY - minY < EPSILON;
        if (flat && Math.abs(minY - DISC) < EPSILON) {
            return Part.DISC;
        }
        if (flat && Math.abs(minY - DISPENSED_Y) < EPSILON) {
            return Part.DISPENSED;
        }
        if (minY < TOP - EPSILON || maxY > GLASS + EPSILON) {
            return Part.BODY;
        }
        // Between the body's top and the glass: the lid's frame and glass, but not the reader's head (5.75) nor the body's top
        // face itself, the one flat face at 5 that is wider than the lid frame's 1 px strips both ways.
        if (flat && Math.abs(minY - TOP) < EPSILON) {
            return maxX - minX > 1.0F + EPSILON && maxZ - minZ > 1.0F + EPSILON ? Part.BODY : Part.LID;
        }
        if (flat && Math.abs(minY - GLASS) > EPSILON) {
            return Part.BODY;
        }
        return Part.LID;
    }

    /**
     * Draws a part with the model's corner at the pose's origin, pixels. Tinted faces (the finished disc, in its move's type colour)
     * take Cobblemon's colour for the machine at {@code pos}.
     */
    void paint(Part part, PoseStack poseStack, MultiBufferSource buffers, int light, Level level, BlockPos pos, float alpha) {
        List<BakedQuad> quads = parts.get(part);
        if (quads == null || quads.isEmpty()) {
            return;
        }
        poseStack.pushPose();
        poseStack.scale(16.0F, 16.0F, 16.0F);
        VertexConsumer consumer = buffers.getBuffer(part == Part.LID || alpha < 1.0F
                ? Sheets.translucentItemSheet() : Sheets.cutoutBlockSheet());
        PoseStack.Pose pose = poseStack.last();
        for (BakedQuad quad : quads) {
            float red = 1.0F;
            float green = 1.0F;
            float blue = 1.0F;
            if (quad.isTinted() && level != null) {
                int color = Minecraft.getInstance().getBlockColors().getColor(state, level, pos, quad.getTintIndex());
                if (color != -1) {
                    red = (color >> 16 & 0xFF) / 255.0F;
                    green = (color >> 8 & 0xFF) / 255.0F;
                    blue = (color & 0xFF) / 255.0F;
                }
            }
            consumer.putBulkData(pose, quad, red, green, blue, alpha, light, OverlayTexture.NO_OVERLAY);
        }
        poseStack.popPose();
    }
}
