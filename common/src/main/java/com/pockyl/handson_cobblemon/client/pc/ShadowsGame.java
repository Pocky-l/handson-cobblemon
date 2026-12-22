package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import com.cobblemon.mod.common.pokemon.Species;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Shadows: a Pokemon stands in the light as a black shape, and four names are offered under it. A click on a name shows the
 * Pokemon in colour and the right name in green (a wrong pick in red); the next comes after a moment or at the next click.
 * Ten in a round, the player's own and known Pokemon first; more right answers is better.
 */
final class ShadowsGame extends PcGame {
    private static final int ROUND = 10;
    private static final int STAGE_BOTTOM = 124;
    private static final int CHOICE_WIDTH = 104;
    private static final int CHOICE_HEIGHT = 24;
    private static final int CHOICE_GAP = 6;
    private static final int CHOICES_TOP = STAGE_BOTTOM + 7;
    private static final double REVEAL = 0.35;
    private static final double NEXT = 1.6;
    private static final String KEY = "shadows.right";

    private final List<RenderablePokemon> asked = new ArrayList<>();
    private final List<Component> choices = new ArrayList<>();
    private final FloatingState state = new FloatingState();
    private int question;
    private int answer;
    private int picked;
    private double pickedAt;
    private double shownAt;
    private int right;
    private boolean finished;
    private boolean newBest;

    ShadowsGame() {
        start();
    }

    @Override
    public PcDesktop.Kind kind() {
        return PcDesktop.Kind.SHADOWS;
    }

    private void start() {
        asked.clear();
        asked.addAll(PcPokemon.pick(ROUND, random));
        Collections.shuffle(asked, random);
        question = -1;
        right = 0;
        finished = false;
        newBest = false;
        next();
    }

    private void next() {
        question++;
        if (question >= asked.size()) {
            finished = true;
            newBest = offer(KEY, right, false);
            if (newBest && right > 0) {
                PcDesktop.sound(SoundEvents.PLAYER_LEVELUP, 1.2F, 0.35F);
            }
            return;
        }
        Species species = asked.get(question).getSpecies();
        Set<ResourceLocation> not = new HashSet<>();
        not.add(species.getResourceIdentifier());
        List<Species> names = new ArrayList<>(PcPokemon.others(not, 3, random));
        answer = random.nextInt(names.size() + 1);
        names.add(answer, species);
        choices.clear();
        for (Species name : names) {
            choices.add(name.getTranslatedName());
        }
        picked = -1;
        shownAt = now();
    }

    @Override
    public void mouseClicked(double x, double y, int button) {
        if (button != 0) {
            return;
        }
        if (finished) {
            if (hit(99, x, y, againX(), againY(), AGAIN_WIDTH, AGAIN_HEIGHT)) {
                start();
            }
            return;
        }
        if (picked >= 0) {
            if (now() - pickedAt > REVEAL) {
                next();
            }
            return;
        }
        for (int i = 0; i < choices.size(); i++) {
            if (hit(i, x, y, choiceX(i), choiceY(i), CHOICE_WIDTH, CHOICE_HEIGHT)) {
                picked = i;
                pickedAt = now();
                if (i == answer) {
                    right++;
                    PcDesktop.sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.0F + 0.06F * right, 0.4F);
                }
                return;
            }
        }
    }

    @Override
    public Object thingAt(double x, double y) {
        if (finished) {
            return isOnAgain(x, y, againX(), againY()) ? AGAIN : null;
        }
        for (int i = 0; picked < 0 && i < choices.size(); i++) {
            if (x >= choiceX(i) && x < choiceX(i) + CHOICE_WIDTH && y >= choiceY(i) && y < choiceY(i) + CHOICE_HEIGHT) {
                return i;
            }
        }
        return null;
    }

    @Override
    public void tick() {
        if (!finished && picked >= 0 && now() - pickedAt > NEXT) {
            next();
        }
    }

    private static int choiceX(int i) {
        return WIDTH / 2 - CHOICE_WIDTH - CHOICE_GAP / 2 + i % 2 * (CHOICE_WIDTH + CHOICE_GAP);
    }

    private static int choiceY(int i) {
        return CHOICES_TOP + i / 2 * (CHOICE_HEIGHT + CHOICE_GAP);
    }

    private static int againY() {
        return HEIGHT - 44;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // A lit stage: a pale wall over a floor, a pool of light in the middle.
        graphics.fillGradient(0, BAR, WIDTH, STAGE_BOTTOM - 22, 0xFFF4F0E2, 0xFFE2DAC0);
        graphics.fillGradient(0, STAGE_BOTTOM - 22, WIDTH, STAGE_BOTTOM, 0xFFC9BC98, 0xFFB3A47C);
        for (int i = 0; i < 6; i++) {
            int w = 70 - i * 9;
            graphics.fill(WIDTH / 2 - w, STAGE_BOTTOM - 16 + i, WIDTH / 2 + w, STAGE_BOTTOM - 15 + i, 0x14FFFFFF);
        }
        graphics.fill(0, STAGE_BOTTOM, WIDTH, HEIGHT, 0xFFECE9D8);
        graphics.fill(0, STAGE_BOTTOM, WIDTH, STAGE_BOTTOM + 1, 0xFF9C9277);
        Component left = Component.translatable("handson_cobblemon.station.pc.shadows.question",
                Math.min(question + 1, ROUND), ROUND).append("   ")
                .append(Component.translatable("handson_cobblemon.station.pc.shadows.right", right));
        bar(graphics, left, best(KEY));
        if (finished) {
            Component headline = Component.literal(right + " / " + ROUND);
            Component line = Component.translatable("handson_cobblemon.station.pc.shadows.result");
            result(graphics, headline, line, newBest, mouseX, mouseY, againY());
            return;
        }
        // The shape fades into colour once a name is picked; it rises into the light when it comes.
        RenderablePokemon pokemon = asked.get(question);
        float light = picked < 0 ? 0.0F : (float) Mth.clamp((now() - pickedAt) / REVEAL, 0.0, 1.0);
        float rise = (float) Mth.clamp((now() - shownAt) / 0.25, 0.0, 1.0);
        float lift = 8.0F * (1.0F - rise) * (1.0F - rise);
        graphics.enableScissor(0, BAR, WIDTH, STAGE_BOTTOM);
        PcPokemon.draw(graphics, pokemon, state, WIDTH / 2.0F, BAR - 22 + lift, 136.0F, partialTick, light, light, light, 1.0F);
        graphics.disableScissor();
        for (int i = 0; i < choices.size(); i++) {
            int face = 0;
            if (picked >= 0 && i == answer) {
                face = 0xFF8FD47A;
            } else if (picked >= 0 && i == picked) {
                face = 0xFFE98A7A;
            }
            graphics.pose().pushPose();
            graphics.pose().translate(0.0F, 0.0F, 300.0F);
            button(graphics, i, choiceX(i), choiceY(i), CHOICE_WIDTH, CHOICE_HEIGHT, choices.get(i), picked < 0 ? mouseX : -1000,
                    mouseY, face);
            graphics.pose().popPose();
        }
    }
}
