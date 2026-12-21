package com.pockyl.handson_cobblemon.touch;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.Mth;

/**
 * The game's heart, smaller and slower than the one of breeding animals: it swells in, drifts up with a slight sway and
 * fades. Made directly, without a particle type of its own, so the mod registers nothing.
 */
final class PetHeartParticle extends TextureSheetParticle {
    private static final int SWELL_TICKS = 4;
    private static final int FADE_TICKS = 7;
    private final float size;
    private final float swayPhase;

    PetHeartParticle(ClientLevel level, double x, double y, double z, TextureAtlasSprite sprite) {
        super(level, x, y, z);
        setSprite(sprite);
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.friction = 0.9F;
        this.xd = 0.0;
        this.zd = 0.0;
        this.yd = 0.045 + random.nextDouble() * 0.01;
        this.lifetime = 22 + random.nextInt(6);
        this.size = 0.05F + random.nextFloat() * 0.012F;
        this.quadSize = size;
        this.swayPhase = random.nextFloat() * Mth.TWO_PI;
    }

    @Override
    public void tick() {
        super.tick();
        // A slow sideways sway, as if carried by warm air.
        this.xd += Mth.sin(age * 0.35F + swayPhase) * 0.0012;
        this.zd += Mth.cos(age * 0.35F + swayPhase) * 0.0012;
        int left = lifetime - age;
        this.alpha = left < FADE_TICKS ? Math.max(left, 0) / (float) FADE_TICKS : 1.0F;
    }

    @Override
    public float getQuadSize(float partialTick) {
        float swell = Mth.clamp((age + partialTick) / SWELL_TICKS, 0.0F, 1.0F);
        // Eases out with a little overshoot, so it pops softly rather than appearing.
        float eased = 1.0F + 1.6F * (float) Math.pow(swell - 1.0F, 3) + 0.6F * (float) Math.pow(swell - 1.0F, 2);
        return size * eased;
    }

    @Override
    public ParticleRenderType getRenderType() {
        return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
    }
}
