package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.client.render.models.blockbench.PosableModel;
import com.cobblemon.mod.common.client.render.models.blockbench.PosableState;
import com.cobblemon.mod.common.client.render.models.blockbench.animation.ActiveAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimation;
import com.cobblemon.mod.common.client.render.models.blockbench.bedrock.animation.BedrockAnimationRepository;
import com.cobblemon.mod.common.client.render.models.blockbench.repository.RenderContext;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import kotlin.Unit;

import java.util.HashMap;
import java.util.Map;

/**
 * A petted Pokemon shows a happy face while the hand strokes it: Cobblemon's own {@code happy} expression (eyes curved
 * shut, mouth open in a smile; about a third of the species have one), else its own blink held at the closed frame (nine
 * in ten have that). Played through Cobblemon's animation list on top of what the model does, so its other animations
 * are left as they are. A species with neither keeps its face as it is.
 */
final class PetEyes implements ActiveAnimation {
    /** Seconds into a blink at which the lids are down. */
    private static final float CLOSED_AT = 0.06F;
    private static final String HAPPY = "happy";
    private static final String BLINK = "blink";

    private static final Map<Integer, PetEyes> HELD = new HashMap<>();
    private static final Map<String, Face> FACES = new HashMap<>();

    private final Face face;
    private float until;

    private PetEyes(Face face, float until) {
        this.face = face;
        this.until = until;
    }

    /** The expression a species shows, and the moment of its animation that holds it (seconds). */
    private record Face(BedrockAnimation animation, float at) {
    }

    /** Keeps the Pokemon's eyes shut until the given moment (game ticks). */
    static void shut(PokemonEntity pokemon, float until) {
        if (!(pokemon.getDelegate() instanceof PosableState state)) {
            return;
        }
        PetEyes eyes = HELD.get(pokemon.getId());
        if (eyes != null && state.getActiveAnimations().contains(eyes)) {
            eyes.until = Math.max(eyes.until, until);
            return;
        }
        Face face = faceOf(pokemon);
        if (face == null) {
            return;
        }
        eyes = new PetEyes(face, until);
        HELD.put(pokemon.getId(), eyes);
        state.addActiveAnimation(eyes, started -> Unit.INSTANCE);
    }

    /** Forgets the eyes of Pokemon no longer around (a world left, a Pokemon gone mid-petting). */
    static void forget(float now) {
        HELD.values().removeIf(eyes -> eyes.until < now - 100.0F);
    }

    static void clear() {
        HELD.clear();
    }

    /** The species' happy face or else its shut eyes, from Cobblemon's animation files; null when it has neither. */
    private static Face faceOf(PokemonEntity pokemon) {
        String group = pokemon.getPokemon().getSpecies().getResourceIdentifier().getPath();
        return FACES.computeIfAbsent(group, name -> {
            BedrockAnimation happy = animation(name, HAPPY);
            if (happy != null) {
                return new Face(happy, 0.0F);
            }
            BedrockAnimation blink = animation(name, BLINK);
            return blink != null ? new Face(blink, CLOSED_AT) : null;
        });
    }

    private static BedrockAnimation animation(String group, String name) {
        BedrockAnimationRepository animations = BedrockAnimationRepository.INSTANCE;
        BedrockAnimation found = animations.getAnimationOrNull(group, "animation." + group + "." + name);
        return found != null ? found : animations.getAnimationOrNull(group, name);
    }

    @Override
    public boolean isTransition() {
        return false;
    }

    @Override
    public float getDuration() {
        return -1.0F;
    }

    @Override
    public boolean getEnduresPrimaryAnimations() {
        return true;
    }

    @Override
    public boolean run(RenderContext context, PosableModel model, PosableState state, float limbSwing, float limbSwingAmount,
                       float ageInTicks, float headYaw, float headPitch, float intensity) {
        if (Petting.now(0.0F) > until) {
            HELD.values().remove(this);
            return false;
        }
        face.animation().run(model, state, face.at(), limbSwing, limbSwingAmount, ageInTicks, 1.0F);
        return true;
    }
}
