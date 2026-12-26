package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import com.pockyl.handson_cobblemon.client.OtherHands;
import com.pockyl.handson_cobblemon.client.vr.SeenHands;

import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * How a petted Pokemon answers. From the click on it turns its head to the player and its body follows, and it keeps
 * watching the player a moment after the hand has gone. Under the hand it tips its head back into the palm, sinks under
 * each press, pushes up after the lifted hand and sways slowly from side to side, with a happy face. When the hand has
 * left it hops (twice for a small one after a real petting, once for a quick pat; a big one only gives a little squash)
 * and answers with hearts and its cry. Applied around the feet before the game draws the entity, so its own animation,
 * held item and face move with it; the petting player turns to face it.
 */
public final class PetReaction {
    /** The hops after the hand leaves: one, or two for a small Pokemon after a full stroke (ticks). */
    private static final float HOP_TICKS = 12.0F;
    private static final float DOUBLE_HOP_TICKS = 20.0F;
    /** How high a small Pokemon hops (blocks); bigger ones less, a big one not at all. */
    private static final float HOP_HEIGHT = 0.08F;
    /** Sizes (see {@link PetFrame#size}) from which a Pokemon hops twice, and below which it does not leave the ground. */
    private static final float SMALL = 0.85F;
    private static final float BIG = 0.5F;
    /** The face stays happy this long after the hand is gone (ticks). */
    private static final float FACE_AFTER = 3.0F;
    /** How fast the head turns to the player, the body after it, and the head tilts (degrees a tick). */
    private static final float HEAD_TURN = 14.0F;
    private static final float BODY_TURN = 7.0F;
    private static final float TILT_TURN = 4.0F;
    /** How far the head looks up to the player and down (degrees). */
    private static final float LOOK_UP = 20.0F;
    private static final float LOOK_DOWN = 25.0F;
    /** A Pokemon moving this far in a tick (blocks) is walking. */
    private static final double WALKING = 0.02;
    /** A player petting with a real hand may lean right over a small one: this near (blocks, level) it turns to nobody. */
    private static final double LEANS_OVER = 0.3;

    private static final Map<Integer, Hop> HOPS = new HashMap<>();
    private static final Map<Integer, Look> LOOKS = new HashMap<>();

    private PetReaction() {
    }

    /** The hand has left after {@code strokes} strokes: the Pokemon hops and answers at {@code at}. */
    static void hop(int pokemonId, float at, float strokes) {
        HOPS.put(pokemonId, new Hop(at, strokes));
    }

    /** The hand came back before the hop: no hop, no answer yet. A hop already under way plays on. */
    static void cancelHop(int pokemonId, float now) {
        Hop hop = HOPS.get(pokemonId);
        if (hop != null && hop.at > now) {
            HOPS.remove(pokemonId);
        }
    }

    /** The Pokemon watches this player until {@code until}. */
    static void look(int pokemonId, int actorId, float until) {
        LOOKS.put(pokemonId, new Look(actorId, until));
    }

    static void clear() {
        HOPS.clear();
        LOOKS.clear();
    }

    /** Each client tick: answers whose hop starts now, and the Pokemon turning to their players. */
    static void tick(ClientLevel level, float now) {
        Iterator<Map.Entry<Integer, Hop>> hops = HOPS.entrySet().iterator();
        while (hops.hasNext()) {
            Map.Entry<Integer, Hop> entry = hops.next();
            Hop hop = entry.getValue();
            if (now - hop.at > DOUBLE_HOP_TICKS || hop.at - now > 40.0F) {
                hops.remove();
            } else if (!hop.answered && now >= hop.at
                    && level.getEntity(entry.getKey()) instanceof PokemonEntity pokemon) {
                hop.answered = true;
                PetEffects.answer(pokemon, hop.strokes);
            }
        }
        Iterator<Map.Entry<Integer, Look>> looks = LOOKS.entrySet().iterator();
        while (looks.hasNext()) {
            Map.Entry<Integer, Look> entry = looks.next();
            Look look = entry.getValue();
            Entity actor = level.getEntity(look.actorId);
            if (now > look.until || actor == null
                    || !(level.getEntity(entry.getKey()) instanceof PokemonEntity pokemon)
                    || !Petting.canBePetted(pokemon)) {
                looks.remove();
                continue;
            }
            if (!walking(pokemon) && !leansOver(pokemon, actor)) {
                face(pokemon, actor);
            }
        }
    }

    /**
     * The Pokemon is walking on its own: it is left to face where it goes. Turned to the player meanwhile, its turn
     * would fight the server's every tick and the head (and a hand on it) would twitch.
     */
    private static boolean walking(PokemonEntity pokemon) {
        double dx = pokemon.getX() - pokemon.xo;
        double dz = pokemon.getZ() - pokemon.zo;
        return dx * dx + dz * dz > WALKING * WALKING;
    }

    /** Every small move of a head right over it would spin the Pokemon round under the hand. */
    private static boolean leansOver(PokemonEntity pokemon, Entity actor) {
        PetGesture gesture = Petting.of(actor);
        return gesture != null && gesture.isByPalm() && pokemon.position().subtract(actor.position()).horizontalDistance() < LEANS_OVER;
    }

    /**
     * Turns the Pokemon's head to the player, a little at a time, and its body after it: on the client only, as its
     * own look would (the server turns it too, and its look agrees).
     */
    private static void face(PokemonEntity pokemon, Entity actor) {
        Vec3 from = pokemon.position();
        Vec3 to = actor.position();
        if (from.distanceToSqr(to.x, from.y, to.z) < 1.0E-4) {
            return;
        }
        float yaw = PetSpot.towards(from, to);
        float head = Mth.approachDegrees(pokemon.getYHeadRot(), yaw, HEAD_TURN);
        pokemon.setYHeadRot(head);
        pokemon.setYBodyRot(Mth.approachDegrees(pokemon.yBodyRot, head, BODY_TURN));
        double flat = Math.sqrt(from.distanceToSqr(to.x, from.y, to.z));
        float pitch = (float) (-Mth.atan2(actor.getEyeY() - pokemon.getEyeY(), flat) * Mth.RAD_TO_DEG);
        pokemon.setXRot(Mth.approach(pokemon.getXRot(), Mth.clamp(pitch, -LOOK_UP, LOOK_DOWN), TILT_TURN));
    }

    /** The hop's pose about the feet now, or null when the Pokemon is not hopping. */
    static Matrix4f hopPose(PokemonEntity pokemon, float now) {
        Hop hop = HOPS.isEmpty() ? null : HOPS.get(pokemon.getId());
        if (hop == null || now < hop.at) {
            return null;
        }
        float size = PetFrame.size(pokemon);
        boolean twice = size >= SMALL && hop.strokes >= 1.0F;
        float u = (now - hop.at) / (twice ? DOUBLE_HOP_TICKS : HOP_TICKS);
        if (u > 1.0F) {
            return null;
        }
        float height = size >= BIG ? HOP_HEIGHT * size : 0.0F;
        float up = 0.0F;
        float stretch;
        if (twice) {
            if (u < 0.1F) {
                stretch = -0.06F * Mth.sin(Mth.PI * u / 0.1F);
            } else if (u < 0.45F) {
                float p = (u - 0.1F) / 0.35F;
                up = height * 4.0F * p * (1.0F - p);
                stretch = 0.05F * Mth.sin(Mth.PI * p);
            } else if (u < 0.55F) {
                stretch = -0.05F * Mth.sin(Mth.PI * (u - 0.45F) / 0.1F);
            } else if (u < 0.85F) {
                float p = (u - 0.55F) / 0.3F;
                up = height * 0.55F * 4.0F * p * (1.0F - p);
                stretch = 0.035F * Mth.sin(Mth.PI * p);
            } else {
                stretch = -0.035F * Mth.sin(Mth.PI * (u - 0.85F) / 0.15F);
            }
        } else if (u < 0.18F) {
            stretch = -0.06F * Mth.sin(Mth.PI * u / 0.18F);
        } else if (u < 0.72F) {
            float p = (u - 0.18F) / 0.54F;
            up = height * 4.0F * p * (1.0F - p);
            stretch = 0.05F * Mth.sin(Mth.PI * p);
        } else {
            stretch = -0.05F * Mth.sin(Mth.PI * (u - 0.72F) / 0.28F);
        }
        stretch *= size;
        float across = 1.0F / (float) Math.sqrt(1.0F + stretch);
        return new Matrix4f().translate(0.0F, up, 0.0F).scale(across, 1.0F + stretch, across);
    }

    /** Called with the pose at the entity's feet, before the living-entity renderer poses its model. */
    public static void apply(LivingEntity entity, float partialTick, PoseStack poseStack) {
        if (entity instanceof Player player) {
            turn(player, partialTick, poseStack);
            return;
        }
        if (!(entity instanceof PokemonEntity pokemon)) {
            return;
        }
        float now = Petting.now(partialTick);
        Minecraft minecraft = Minecraft.getInstance();
        List<PetGesture> gestures = Petting.isTouched(pokemon) ? Petting.on(pokemon) : List.of();
        // One hand at a time moves the body; the first one on it.
        Entity actor = gestures.isEmpty() || minecraft.level == null ? null : minecraft.level.getEntity(gestures.get(0).actorId);
        if (actor != null) {
            PetFrame frame = PetFrame.of(gestures.get(0), pokemon, actor, now, partialTick);
            poseStack.mulPose(frame.body);
            if (frame.strokes > 0.0F && frame.contact > 0.5F) {
                PetEyes.shut(pokemon, now + FACE_AFTER + PetGesture.WITHDRAW_TICKS * 0.5F);
            }
            return;
        }
        Matrix4f hop = hopPose(pokemon, now);
        if (hop != null) {
            poseStack.mulPose(hop);
        }
    }

    /** The petting player faces the Pokemon while settled: the whole model turns about its feet, as {@link PetBody} solved it. */
    private static void turn(Player player, float partialTick, PoseStack poseStack) {
        PetGesture gesture = Petting.of(player);
        Minecraft minecraft = Minecraft.getInstance();
        // A model moved or turned would take tracked arms away from the real hands; another mod's pose is not ours to turn.
        if (gesture == null || SeenHands.areTracked(player) || OtherHands.haveBody(player) || minecraft.level == null
                || !(minecraft.level.getEntity(gesture.targetId) instanceof PokemonEntity pokemon)) {
            return;
        }
        float now = Petting.now(partialTick);
        float settled = gesture.settled(now);
        if (settled <= 0.0F) {
            return;
        }
        PetFrame frame = PetFrame.of(gesture, pokemon, player, now, partialTick);
        PetBody body = PetBody.pose(player, partialTick, frame.rest, player.getMainArm() == HumanoidArm.RIGHT,
                gesture.stance, settled);
        if (player.isCrouching()) {
            // The game lowers a sneaking model; settled into its stance, the player stands on its own feet.
            poseStack.translate(0.0F, 2.0F / 16.0F * player.getScale() * settled, 0.0F);
        }
        // Seated, the model sits forward with the Pokemon between its legs; kneeling or standing, it steps forward.
        poseStack.translate(body.forward.x * body.scoot, 0.0, body.forward.z * body.scoot);
        poseStack.mulPose(Axis.YP.rotationDegrees(-body.turn * settled));
    }

    /** A hop to come or under way: when it starts, after how many strokes, and whether its answer was given. */
    private static final class Hop {
        private final float at;
        private final float strokes;
        private boolean answered;

        private Hop(float at, float strokes) {
            this.at = at;
            this.strokes = strokes;
        }
    }

    /** Which player the Pokemon watches, and until when (game ticks). */
    private record Look(int actorId, float until) {
    }
}
