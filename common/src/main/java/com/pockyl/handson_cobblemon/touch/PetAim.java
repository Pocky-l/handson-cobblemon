package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Which Pokemon a use click is on, as the player sees it, when the game's own pick found none: Cobblemon's boxes are a
 * little smaller than the models (ears, tails, tufts), so a click on the fur beside the box picked the ground behind it.
 * This pick grows the boxes a little, within the game's own entity range from the eyes; a block in front of the Pokemon
 * still hides it.
 */
final class PetAim {
    /** Cobblemon's boxes are grown by this much (blocks) for the click: what sticks out of them still counts. */
    private static final double TOLERANCE = 0.1;
    private PetAim() {
    }

    /** The Pokemon under the crosshair as drawn, with the point on it; null when there is none within reach. */
    static EntityHitResult pick(Minecraft minecraft, LocalPlayer player) {
        if (minecraft.level == null) {
            return null;
        }
        Vec3 eye = player.getEyePosition();
        Vec3 from = eye;
        double range = player.entityInteractionRange();
        Vec3 view = player.getViewVector(1.0F);
        Vec3 to = from.add(view.scale(range));
        BlockHitResult block = minecraft.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, player));
        double open = block.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : from.distanceTo(block.getLocation());
        PokemonEntity best = null;
        Vec3 bestAt = null;
        double bestDistance = Double.MAX_VALUE;
        AABB around = new AABB(from, to).inflate(1.0 + TOLERANCE);
        for (Entity entity : minecraft.level.getEntities(player, around, e -> e instanceof PokemonEntity && e.isPickable())) {
            AABB box = entity.getBoundingBox().inflate(TOLERANCE + entity.getPickRadius());
            Optional<Vec3> hit = box.contains(from) ? Optional.of(from) : box.clip(from, to);
            if (hit.isEmpty()) {
                continue;
            }
            double distance = from.distanceTo(hit.get());
            if (distance < bestDistance && distance <= open + 1.0E-3 && eye.distanceTo(hit.get()) <= range) {
                best = (PokemonEntity) entity;
                bestAt = hit.get();
                bestDistance = distance;
            }
        }
        if (best == null) {
            return null;
        }
        AABB box = best.getBoundingBox();
        Vec3 on = new Vec3(Mth.clamp(bestAt.x, box.minX, box.maxX), Mth.clamp(bestAt.y, box.minY, box.maxY),
                Mth.clamp(bestAt.z, box.minZ, box.maxZ));
        return new EntityHitResult(best, on);
    }
}
