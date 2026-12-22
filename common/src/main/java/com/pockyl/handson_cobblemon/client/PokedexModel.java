package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.item.PokedexItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

/**
 * Cobblemon's own Pokedex model, the one it shows in the hand: half open, its screens lit, in the colour of the Pokedex
 * held. Split into its two halves at the hinge so the device can be opened the rest of the way. Cobblemon bakes it as a
 * standalone model under a loader-specific variant; nothing of it is copied.
 */
public final class PokedexModel {
    /** NeoForge's and Fabric's variant names for models baked outside the blockstates and items. */
    private static final String[] STANDALONE_VARIANTS = {"standalone", "fabric_resource"};

    /** How far each half of the model in the hand is turned up from flat. */
    public static final float HALF_OPEN = 22.5F;

    private static BakedModel cachedModel;
    private static Halves cachedHalves;

    /**
     * The quads of each half, in the model's own space: x 0 to 1 across the device, its face up, the hinge along z at
     * x = 0.5 on the bottom (y = 0). Each half is turned {@link #HALF_OPEN} degrees about the hinge, its outer edge up, the
     * displays facing each other a little, as in an opened book. {@code body} is the texture of its body, in the colour of
     * the Pokedex.
     */
    record Halves(List<BakedQuad> left, List<BakedQuad> right, TextureAtlasSprite body) {
    }

    private PokedexModel() {
    }

    /** The halves of the held Pokedex's model, or null when Cobblemon has none for it. */
    static Halves halves(ItemStack stack) {
        if (!(stack.getItem() instanceof PokedexItem pokedex)) {
            return null;
        }
        BakedModel model = model(pokedex);
        if (model == null) {
            return null;
        }
        if (model != cachedModel) {
            cachedModel = model;
            cachedHalves = split(model);
        }
        return cachedHalves;
    }

    /** The model the game shows in the hand, with its display transforms. */
    static BakedModel model(PokedexItem pokedex) {
        return find(pokedex.getType().getItemModelPath(null));
    }

    private static BakedModel find(ResourceLocation id) {
        ModelManager models = Minecraft.getInstance().getModelManager();
        BakedModel missing = models.getMissingModel();
        for (String variant : STANDALONE_VARIANTS) {
            BakedModel model = models.getModel(new ModelResourceLocation(id, variant));
            if (model != null && model != missing) {
                return model;
            }
        }
        return null;
    }

    private static Halves split(BakedModel model) {
        List<BakedQuad> left = new ArrayList<>();
        List<BakedQuad> right = new ArrayList<>();
        TextureAtlasSprite body = model.getParticleIcon();
        RandomSource random = RandomSource.create(42L);
        List<BakedQuad> all = new ArrayList<>(model.getQuads(null, null, random));
        for (Direction side : Direction.values()) {
            all.addAll(model.getQuads(null, side, random));
        }
        for (BakedQuad quad : all) {
            (centreX(quad) < 0.5F ? left : right).add(quad);
            if (!quad.getSprite().contents().name().getPath().contains("screen")) {
                body = quad.getSprite();
            }
        }
        return new Halves(List.copyOf(left), List.copyOf(right), body);
    }

    private static float centreX(BakedQuad quad) {
        int[] data = quad.getVertices();
        int stride = data.length / 4;
        float sum = 0.0F;
        for (int vertex = 0; vertex < 4; vertex++) {
            sum += Float.intBitsToFloat(data[vertex * stride]);
        }
        return sum / 4.0F;
    }
}
