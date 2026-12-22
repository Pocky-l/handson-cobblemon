package com.pockyl.handson_cobblemon.client.pc;

import com.cobblemon.mod.common.client.render.models.blockbench.FloatingState;
import com.cobblemon.mod.common.pokemon.RenderablePokemon;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Pairs: twelve cards face down, two of each of six Pokemon, the player's own first. Two turned cards that match stay up;
 * two that do not are shown a moment and turn back (or at the next click). The round ends when all are up; fewer turns is
 * better.
 */
final class PairsGame extends PcGame {
    private static final int COLUMNS = 4;
    private static final int ROWS = 3;
    private static final int CARD_WIDTH = 46;
    private static final int CARD_HEIGHT = 50;
    private static final int GAP = 6;
    private static final int LEFT = (WIDTH - COLUMNS * CARD_WIDTH - (COLUMNS - 1) * GAP) / 2;
    private static final int TOP = BAR + (HEIGHT - BAR - ROWS * CARD_HEIGHT - (ROWS - 1) * GAP) / 2;
    private static final double FLIP = 0.16;
    private static final double SHOW = 1.0;
    private static final String KEY = "pairs.turns";

    private static final class Card {
        final RenderablePokemon pokemon;
        final int pair;
        final FloatingState state = new FloatingState();
        boolean up;
        boolean matched;
        double flippedAt = -10.0;
        double matchedAt = -10.0;

        Card(RenderablePokemon pokemon, int pair) {
            this.pokemon = pokemon;
            this.pair = pair;
        }

        /** 0 face down, 1 face up, between while turning. */
        float turned() {
            float t = (float) Mth.clamp((now() - flippedAt) / FLIP, 0.0, 1.0);
            return up ? t : 1.0F - t;
        }

        void turn(boolean up) {
            this.up = up;
            flippedAt = now();
        }
    }

    private final List<Card> cards = new ArrayList<>();
    private int first;
    private int second;
    private double hideAt;
    private int turns;
    private double startedAt;
    private double endedAt;
    private boolean newBest;

    PairsGame() {
        deal();
    }

    @Override
    public PcDesktop.Kind kind() {
        return PcDesktop.Kind.PAIRS;
    }

    private void deal() {
        cards.clear();
        List<RenderablePokemon> pokemon = PcPokemon.pick(COLUMNS * ROWS / 2, random);
        for (int i = 0; i < pokemon.size(); i++) {
            cards.add(new Card(pokemon.get(i), i));
            cards.add(new Card(pokemon.get(i), i));
        }
        Collections.shuffle(cards, random);
        first = -1;
        second = -1;
        turns = 0;
        startedAt = -1.0;
        endedAt = -1.0;
        newBest = false;
    }

    private boolean finished() {
        return endedAt >= 0.0;
    }

    @Override
    public void mouseClicked(double x, double y, int button) {
        if (button != 0) {
            return;
        }
        if (finished()) {
            if (hit(99, x, y, againX(), againY(), AGAIN_WIDTH, AGAIN_HEIGHT)) {
                deal();
            }
            return;
        }
        int index = cardAt(x, y);
        if (second >= 0) {
            // The two shown are turned back at once.
            boolean onShown = index == first || index == second;
            hide();
            if (onShown) {
                return;
            }
        }
        if (index < 0) {
            return;
        }
        Card card = cards.get(index);
        if (card.up) {
            return;
        }
        card.turn(true);
        PcDesktop.sound(SoundEvents.BOOK_PAGE_TURN, 1.3F + random.nextFloat() * 0.2F, 0.7F);
        if (startedAt < 0.0) {
            startedAt = now();
        }
        if (first < 0) {
            first = index;
            return;
        }
        turns++;
        Card other = cards.get(first);
        if (other.pair == card.pair) {
            other.matched = true;
            card.matched = true;
            other.matchedAt = now();
            card.matchedAt = now();
            first = -1;
            PcDesktop.sound(SoundEvents.EXPERIENCE_ORB_PICKUP, 1.1F + 0.05F * card.pair, 0.35F);
            if (cards.stream().allMatch(c -> c.matched)) {
                endedAt = now();
                newBest = offer(KEY, turns, true);
                if (newBest) {
                    PcDesktop.sound(SoundEvents.PLAYER_LEVELUP, 1.2F, 0.35F);
                }
            }
        } else {
            second = index;
            hideAt = now() + SHOW;
        }
    }

    private void hide() {
        cards.get(first).turn(false);
        cards.get(second).turn(false);
        first = -1;
        second = -1;
    }

    @Override
    public void tick() {
        if (second >= 0 && now() >= hideAt) {
            hide();
        }
    }

    private static int cardX(int index) {
        return LEFT + index % COLUMNS * (CARD_WIDTH + GAP);
    }

    private static int cardY(int index) {
        return TOP + index / COLUMNS * (CARD_HEIGHT + GAP);
    }

    @Override
    public Object thingAt(double x, double y) {
        if (finished()) {
            return isOnAgain(x, y, againX(), againY()) ? AGAIN : null;
        }
        int index = cardAt(x, y);
        return index < 0 || cards.get(index).up && second < 0 ? null : index;
    }

    private int cardAt(double x, double y) {
        for (int i = 0; i < cards.size(); i++) {
            if (x >= cardX(i) && x < cardX(i) + CARD_WIDTH && y >= cardY(i) && y < cardY(i) + CARD_HEIGHT) {
                return i;
            }
        }
        return -1;
    }

    private static int againY() {
        return HEIGHT - 44;
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fillGradient(0, BAR, WIDTH, HEIGHT, 0xFF2E7D4F, 0xFF1F5E3A);
        double end = finished() ? endedAt : now();
        int seconds = startedAt < 0.0 ? 0 : (int) (end - startedAt);
        Component left = Component.translatable("handson_cobblemon.station.pc.pairs.turns", turns)
                .append("   " + clock(seconds));
        bar(graphics, left, best(KEY));
        int over = finished() ? -1 : cardAt(mouseX, mouseY);
        for (int i = 0; i < cards.size(); i++) {
            card(graphics, cards.get(i), cardX(i), cardY(i), i == over, partialTick);
        }
        if (finished()) {
            Component line = Component.translatable("handson_cobblemon.station.pc.pairs.result", turns, clock(seconds));
            result(graphics, Component.translatable("handson_cobblemon.station.pc.pairs.done"), line, newBest, mouseX, mouseY,
                    againY());
        }
    }

    static String clock(int seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private void card(GuiGraphics graphics, Card card, int x, int y, boolean over, float partialTick) {
        float turned = card.turned();
        float squeeze = Math.abs(Mth.cos(Mth.PI * turned));
        boolean face = turned > 0.5F;
        float hop = card.matched ? 4.0F * Mth.sin(Mth.PI * (float) Mth.clamp((now() - card.matchedAt) / 0.35, 0.0, 1.0)) : 0.0F;
        graphics.pose().pushPose();
        graphics.pose().translate(x + CARD_WIDTH / 2.0F, y - hop, 0.0F);
        graphics.pose().scale(Math.max(0.02F, squeeze), 1.0F, 1.0F);
        int l = -CARD_WIDTH / 2;
        int r = CARD_WIDTH / 2;
        int h = CARD_HEIGHT;
        // A shadow under it, then the card with rounded corners.
        graphics.fill(l + 2, 2, r + 2, h + 2, 0x50000000);
        int edge = face ? card.matched ? 0xFFE8B23A : 0xFF8E8A7A : over ? 0xFFF8B636 : 0xFF14306E;
        graphics.fill(l + 1, 0, r - 1, h, edge);
        graphics.fill(l, 1, r, h - 1, edge);
        if (face) {
            graphics.fillGradient(l + 1, 1, r - 1, h - 1, 0xFFFFFDF4, 0xFFEDE7D2);
            graphics.fillGradient(l + 4, h - 16, r - 4, h - 5, 0x00000000, card.matched ? 0x40E8B23A : 0x30000000);
            PcPokemon.draw(graphics, card.pokemon, card.state, 0.0F, 1.0F, 46.0F, partialTick, 1.0F, 1.0F, 1.0F, 1.0F);
        } else {
            graphics.fillGradient(l + 1, 1, r - 1, h - 1, 0xFF4479E0, 0xFF2550B4);
            graphics.renderOutline(l + 3, 3, r - l - 6, h - 6, 0xFF8DB2F2);
            // A diamond in the middle, ring by ring.
            int cy = h / 2;
            for (int i = 0; i <= 9; i++) {
                int half = 9 - i;
                int color = i % 3 == 0 ? 0xFFBFD5FA : 0xFF5F8FE8;
                graphics.fill(-half, cy - i, half + 1, cy - i + 1, color);
                graphics.fill(-half, cy + i, half + 1, cy + i + 1, color);
            }
        }
        graphics.pose().popPose();
    }
}
