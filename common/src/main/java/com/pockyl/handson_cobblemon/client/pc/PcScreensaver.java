package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.entity.PoseType;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What the PC shows when nobody touched it for a while, as old screen savers did: the desktop fades into a night sky with
 * twinkling stars, and the player's own Pokemon float across it, slowly turning and bouncing off the edges. Any touch
 * brings the desktop back.
 */
final class PcScreensaver {
    /** Seconds without a touch before it starts. */
    static final double AFTER = 30.0;
    private static final double FADE = 0.8;
    private static final int STARS = 48;
    private static final float SIZE = 90.0F;

    private static final class Flyer {
        final RenderablePokemon pokemon;
        final FloatingState state = new FloatingState();
        float x;
        float y;
        float vx;
        float vy;
        float yaw;
        final float spin;

        Flyer(RenderablePokemon pokemon, Random random) {
            this.pokemon = pokemon;
            this.x = SIZE / 2 + random.nextFloat() * (PcDesktop.WIDTH - SIZE);
            this.y = random.nextFloat() * (PcDesktop.HEIGHT - SIZE);
            float speed = 18.0F + random.nextFloat() * 14.0F;
            double angle = random.nextDouble() * Math.PI * 2.0;
            this.vx = (float) Math.cos(angle) * speed;
            this.vy = (float) Math.sin(angle) * speed;
            this.yaw = random.nextFloat() * 360.0F;
            this.spin = (random.nextBoolean() ? 1 : -1) * (12.0F + random.nextFloat() * 18.0F);
        }
    }

    private final Random random = new Random();
    private final List<Flyer> flyers = new ArrayList<>();
    private final float[][] stars = new float[STARS][3];
    private double startedAt = -1.0;
    private double lastFrame;

    boolean active() {
        return startedAt >= 0.0;
    }

    /** Whole over the desktop: nothing under it needs drawing. */
    boolean covers() {
        return active() && PcDesktop.now() - startedAt >= FADE;
    }

    void start() {
        startedAt = PcDesktop.now();
        lastFrame = startedAt;
        flyers.clear();
        for (RenderablePokemon pokemon : PcPokemon.pick(5, random)) {
            flyers.add(new Flyer(pokemon, random));
        }
        for (float[] star : stars) {
            star[0] = random.nextFloat() * PcDesktop.WIDTH;
            star[1] = random.nextFloat() * PcDesktop.HEIGHT;
            star[2] = random.nextFloat() * 6.0F;
        }
    }

    void stop() {
        startedAt = -1.0;
        flyers.clear();
    }

    void render(GuiGraphics graphics, float partialTick) {
        double at = PcDesktop.now();
        float dt = (float) Math.min(0.1, at - lastFrame);
        lastFrame = at;
        float fade = (float) Math.min(1.0, (at - startedAt) / FADE);
        int alpha = Math.round(255 * fade);
        graphics.fillGradient(0, 0, PcDesktop.WIDTH, PcDesktop.HEIGHT, alpha << 24 | 0x050A1C, alpha << 24 | 0x14123A);
        if (fade < 1.0F) {
            return;
        }
        for (float[] star : stars) {
            float twinkle = 0.5F + 0.5F * Mth.sin((float) at * 2.0F + star[2]);
            int a = Math.round(90 + 165 * twinkle);
            graphics.fill(Math.round(star[0]), Math.round(star[1]), Math.round(star[0]) + 1, Math.round(star[1]) + 1,
                    a << 24 | 0xE8F0FF);
        }
        for (Flyer flyer : flyers) {
            flyer.x += flyer.vx * dt;
            flyer.y += flyer.vy * dt;
            flyer.yaw += flyer.spin * dt;
            if (flyer.x < SIZE / 2 && flyer.vx < 0 || flyer.x > PcDesktop.WIDTH - SIZE / 2 && flyer.vx > 0) {
                flyer.vx = -flyer.vx;
            }
            if (flyer.y < 0 && flyer.vy < 0 || flyer.y > PcDesktop.HEIGHT - SIZE && flyer.vy > 0) {
                flyer.vy = -flyer.vy;
            }
            PcPokemon.draw(graphics, flyer.pokemon, flyer.state, PoseType.PROFILE, flyer.yaw, flyer.x, flyer.y, SIZE, partialTick,
                    1.0F, 1.0F, 1.0F, 1.0F);
        }
    }
}
