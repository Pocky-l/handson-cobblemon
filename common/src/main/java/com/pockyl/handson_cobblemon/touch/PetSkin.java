package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.world.phys.Vec3;

/**
 * The outside of a Pokemon near a place: its head's block or its rounded body, whichever is nearer, as petting has them. For other
 * work of a real hand at a Pokemon. Before the Pokemon reacts to the hand.
 *
 * @param over   how far the place is over it (blocks), less than zero inside
 * @param at     the nearest place on it, in the world
 * @param normal which way it faces there
 */
public record PetSkin(double over, Vec3 at, Vec3 normal) {
    public static PetSkin near(PokemonEntity pokemon, Vec3 place, float partialTick) {
        return PetSpot.skinNear(pokemon, place, partialTick);
    }
}
