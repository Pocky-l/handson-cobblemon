package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.api.pokedex.PokedexEntryProgress;
import com.cobblemon.mod.common.api.pokemon.PokemonSpecies;
import com.cobblemon.mod.common.api.storage.player.client.ClientPokedexManager;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.PokemonGuiUtilsKt;
import com.cobblemon.mod.common.client.gui.ProfileTransformType;
import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.client.storage.ClientBox;
import com.cobblemon.mod.common.client.storage.ClientPC;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.Pokemon;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.cobblemon.mod.common.pokemon.Species;
import com.cobblemon.mod.common.util.math.QuaternionUtilsKt;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * The Pokemon the PC's games are played with, as the player knows them: their own (party, then the PC's boxes the client
 * holds), then what their Pokedex caught or saw, then any other species Cobblemon has a model for. Drawn by Cobblemon's own
 * profile drawing, as its PC draws a box's Pokemon.
 */
final class PcPokemon {
    private PcPokemon() {
    }

    /** {@code count} Pokemon of different species, the player's own and known ones first, each group in a random order. */
    static List<RenderablePokemon> pick(int count, Random random) {
        Map<ResourceLocation, RenderablePokemon> chosen = new LinkedHashMap<>();
        List<RenderablePokemon> own = own();
        Collections.shuffle(own, random);
        for (RenderablePokemon pokemon : own) {
            add(chosen, pokemon, count);
        }
        for (PokedexEntryProgress level : new PokedexEntryProgress[] {PokedexEntryProgress.OWNED, PokedexEntryProgress.SEEN}) {
            List<Species> known = known(level);
            Collections.shuffle(known, random);
            for (Species species : known) {
                add(chosen, of(species), count);
            }
        }
        List<Species> any = new ArrayList<>(PokemonSpecies.getImplemented());
        Collections.shuffle(any, random);
        for (Species species : any) {
            add(chosen, of(species), count);
        }
        return new ArrayList<>(chosen.values());
    }

    /** Species other than {@code not}, known ones first: for wrong answers that are not given away by being strange. */
    static List<Species> others(Set<ResourceLocation> not, int count, Random random) {
        List<Species> pool = new ArrayList<>();
        Set<ResourceLocation> seen = new HashSet<>(not);
        List<Species> known = known(PokedexEntryProgress.SEEN);
        known.addAll(known(PokedexEntryProgress.OWNED));
        Collections.shuffle(known, random);
        for (Species species : known) {
            if (pool.size() < count / 2 && seen.add(species.getResourceIdentifier())) {
                pool.add(species);
            }
        }
        List<Species> any = new ArrayList<>(PokemonSpecies.getImplemented());
        Collections.shuffle(any, random);
        for (Species species : any) {
            if (pool.size() >= count) {
                break;
            }
            if (seen.add(species.getResourceIdentifier())) {
                pool.add(species);
            }
        }
        return pool;
    }

    private static void add(Map<ResourceLocation, RenderablePokemon> chosen, RenderablePokemon pokemon, int count) {
        if (chosen.size() < count && pokemon.getSpecies().getImplemented()) {
            chosen.putIfAbsent(pokemon.getSpecies().getResourceIdentifier(), pokemon);
        }
    }

    static RenderablePokemon of(Species species) {
        return new RenderablePokemon(species, Set.of(), ItemStack.EMPTY);
    }

    /** The player's own Pokemon, as they look (forms, shiny): the party, then every box of the PCs the client holds. */
    private static List<RenderablePokemon> own() {
        List<RenderablePokemon> own = new ArrayList<>();
        for (Pokemon pokemon : CobblemonClient.INSTANCE.getStorage().getParty()) {
            if (pokemon != null) {
                own.add(pokemon.asRenderablePokemon());
            }
        }
        for (ClientPC pc : CobblemonClient.INSTANCE.getStorage().getPcStores().values()) {
            for (ClientBox box : pc.getBoxes()) {
                for (Pokemon pokemon : box) {
                    if (pokemon != null) {
                        own.add(pokemon.asRenderablePokemon());
                    }
                }
            }
        }
        return own;
    }

    /** The species the player's Pokedex knows at exactly {@code level}. */
    private static List<Species> known(PokedexEntryProgress level) {
        List<Species> known = new ArrayList<>();
        ClientPokedexManager dex = CobblemonClient.INSTANCE.getClientPokedexData();
        for (ResourceLocation id : dex.getSpeciesRecords().keySet()) {
            if (dex.getKnowledgeForSpecies(id) == level) {
                Species species = PokemonSpecies.getByIdentifier(id);
                if (species != null && species.getImplemented()) {
                    known.add(species);
                }
            }
        }
        return known;
    }

    /**
     * Draws a Pokemon standing in a box {@code size} GUI pixels wide whose top middle is {@code x, top}, as Cobblemon's PC draws
     * one in a box slot (25 pixels there); coloured by {@code r, g, b, a} (black for a silhouette). Its middle stands at depth
     * 150 of the GUI, whatever its size: what is drawn above 250 covers it, what is drawn below 50 stays behind.
     */
    static void draw(GuiGraphics graphics, RenderablePokemon pokemon, FloatingState state, float x, float top, float size,
                     float partialTick, float r, float g, float b, float a) {
        draw(graphics, pokemon, state, PoseType.PROFILE, 35.0F, x, top, size, partialTick, r, g, b, a);
    }

    /** As above, in {@code pose} (walking, sleeping...) and turned {@code yaw} degrees about its up (35 faces a little left). */
    static void draw(GuiGraphics graphics, RenderablePokemon pokemon, FloatingState state, PoseType pose, float yaw, float x,
                     float top, float size, float partialTick, float r, float g, float b, float a) {
        float k = size / 25.0F;
        graphics.pose().pushPose();
        // Cobblemon's profile puts the model 4 of its units back: brought forward to stand at 150.
        graphics.pose().translate(x, top + k, 150.0F + 4.0F * 2.5F * k * 4.5F);
        graphics.pose().scale(2.5F * k, 2.5F * k, 1.0F);
        PokemonGuiUtilsKt.drawProfilePokemon(pokemon, graphics.pose(),
                QuaternionUtilsKt.fromEulerXYZDegrees(new Quaternionf(), new Vector3f(13.0F, yaw, 0.0F)), pose,
                state, partialTick, 4.5F, ProfileTransformType.PROFILE, false, r, g, b, a, 0.0F, 0.0F, 15);
        graphics.pose().popPose();
    }
}
