package com.pockyl.handson_cobblemon.touch;

import com.cobblemon.mod.common.client.entity.PokemonClientDelegate;
import com.cobblemon.mod.common.entity.pokemon.PokemonEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;

/**
 * What a petting sounds and looks like: a soft brush of the palm on each press, a small heart now and then as a stroke
 * ends (the first stroke, then every third, so a long petting does not fill the air), and when the hand has left and the
 * Pokemon hops, its own cry (Cobblemon's cry animation with its sound) and up to three hearts. The cry comes at most
 * every twelve seconds per Pokemon.
 */
final class PetEffects {
    /** Where in a stroke things happen. */
    private static final float BRUSH_AT = 0.06F;
    private static final float HEART_AT = 0.62F;
    private static final int HEART_EVERY = 3;
    /** A Pokemon cries at a touch at most this often (ticks). */
    private static final int CRY_PAUSE = 240;
    /** Below the footsteps: a hand on fur is barely heard. */
    private static final float BRUSH_VOLUME = 0.12F;
    private static final ResourceLocation HEART = ResourceLocation.withDefaultNamespace("heart");
    /** Hearts added to the answer's first, one a full stroke. */
    private static final int HEARTS_MORE = 2;

    private static final Map<Integer, Integer> CRIED_AT = new HashMap<>();

    private PetEffects() {
    }

    /** Runs the effects whose moment fell into the tick that just ended. */
    static void tick(PetGesture gesture, PokemonEntity pokemon, Entity actor, float now) {
        float before = gesture.strokes(now - 1.0F);
        float after = gesture.strokes(now);
        if (after <= 0.0F || gesture.contact(now) < 0.5F) {
            return;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        RandomSource random = level.getRandom();
        PetFrame frame = PetFrame.of(gesture, pokemon, actor, now, 0.0F);
        if (crossed(before, after, BRUSH_AT)) {
            float pitch = 1.2F + random.nextFloat() * 0.2F;
            level.playLocalSound(frame.touch.x, frame.touch.y, frame.touch.z, SoundEvents.WOOL_HIT, SoundSource.NEUTRAL,
                    BRUSH_VOLUME, pitch, false);
        }
        if (crossed(before, after, HEART_AT) && Mth.floor(after - HEART_AT) % HEART_EVERY == 0) {
            Vec3 side = frame.stroke.cross(frame.normal);
            heart(level, frame.palm.add(frame.normal.scale(0.14)).add(side.scale((random.nextDouble() - 0.5) * 0.2)));
        }
    }

    /**
     * The hand has left after a stroke and the Pokemon hops: it answers with its cry and hearts over its head, one for a
     * pat and up to three after a longer petting, rising one after another in a small fan.
     */
    static void answer(PokemonEntity pokemon, float strokes) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level != null) {
            Vec3 head = PetSpot.head(pokemon, 1.0F);
            Vec3 top = head != null ? head : new Vec3(pokemon.getX(), pokemon.getBoundingBox().maxY, pokemon.getZ());
            int hearts = 1 + Mth.clamp(Mth.floor(strokes), 0, HEARTS_MORE);
            float yaw = (float) Math.toRadians(-pokemon.yBodyRot);
            Vec3 side = new Vec3(Math.cos(yaw), 0.0, Math.sin(yaw));
            for (int i = 0; i < hearts; i++) {
                double across = hearts == 1 ? 0.0 : (i / (hearts - 1.0) - 0.5) * 0.36;
                heart(level, top.add(side.scale(across)).add(0.0, 0.18 + 0.07 * (i % 2), 0.0));
            }
        }
        int tick = (int) Petting.now(0.0F);
        CRIED_AT.values().removeIf(at -> tick - at >= CRY_PAUSE || at > tick);
        if (pokemon.isSilent() || CRIED_AT.containsKey(pokemon.getId())) {
            return;
        }
        CRIED_AT.put(pokemon.getId(), tick);
        if (pokemon.getDelegate() instanceof PokemonClientDelegate delegate) {
            delegate.cry();
        }
    }

    /** True when {@code at} (a moment within a stroke) lies between the two stroke counts. */
    private static boolean crossed(float before, float after, float at) {
        return Mth.floor(after - at) > Mth.floor(before - at) && after - at >= 0.0F;
    }

    private static void heart(ClientLevel level, Vec3 at) {
        if (!(Minecraft.getInstance().getTextureManager().getTexture(TextureAtlas.LOCATION_PARTICLES) instanceof TextureAtlas atlas)) {
            return;
        }
        TextureAtlasSprite sprite = atlas.getSprite(HEART);
        Minecraft.getInstance().particleEngine.add(new PetHeartParticle(level, at.x, at.y, at.z, sprite));
    }
}
