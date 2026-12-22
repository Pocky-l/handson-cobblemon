package com.pockyl.handson_cobblemon.client.pc;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import java.util.Random;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * One of the PC's small games: a window of a fixed size with a bar at its top for the round's numbers and the best result,
 * and a button to play again. Client only: nothing is sent, nothing is given; the best results are kept in the client's
 * config folder.
 */
abstract class PcGame implements PcApp {
    static final int WIDTH = 224;
    static final int HEIGHT = 190;
    /** The bar with the numbers. */
    static final int BAR = 16;
    static final int AGAIN_WIDTH = 96;
    static final int AGAIN_HEIGHT = 20;
    static final Component AGAIN = Component.translatable("handson_cobblemon.station.pc.again");
    static final Component BEST = Component.translatable("handson_cobblemon.station.pc.best");
    static final Component NEW_BEST = Component.translatable("handson_cobblemon.station.pc.new_best");

    private static final String FILE = HandsOnCobblemon.MOD_ID + "-pc-games.properties";
    private static Properties best;

    final Random random = new Random();
    private int pressed = -1;
    private double pressedAt;

    @Override
    public final int width() {
        return WIDTH;
    }

    @Override
    public final int height() {
        return HEIGHT;
    }

    @Override
    public Component title() {
        return kind().name;
    }

    static double now() {
        return PcDesktop.now();
    }

    static Font font() {
        return Minecraft.getInstance().font;
    }

    /** The bar at the top: the round's numbers on the left, the best result on the right. */
    void bar(GuiGraphics graphics, Component left, int bestValue) {
        graphics.fillGradient(0, 0, WIDTH, BAR, 0xFFFDFDFB, 0xFFE3E0D0);
        graphics.fill(0, BAR - 1, WIDTH, BAR, 0xFFB5B2A3);
        Font font = font();
        graphics.drawString(font, left, 5, 4, 0xFF1B1B1B, false);
        if (bestValue >= 0) {
            Component right = BEST.copy().append(" " + bestValue);
            graphics.drawString(font, right, WIDTH - 5 - font.width(right), 4, 0xFF5A5A5A, false);
        }
    }

    /** A button of the time's look: a light face with a dark blue border, lit under the cursor, darker while pressed. */
    void button(GuiGraphics graphics, int id, int x, int y, int w, int h, Component text, int mouseX, int mouseY, int face) {
        boolean over = mouseX >= x && mouseX < x + w && mouseY >= y && mouseY < y + h;
        boolean down = pressed == id && now() - pressedAt < 0.16;
        graphics.fill(x + 1, y, x + w - 1, y + h, 0xFF003C74);
        graphics.fill(x, y + 1, x + w, y + h - 1, 0xFF003C74);
        int top = face != 0 ? face : down ? 0xFFE2E0D5 : 0xFFFFFFFF;
        int bottom = face != 0 ? face : down ? 0xFFF2F1EA : 0xFFE6E3D6;
        graphics.fillGradient(x + 1, y + 1, x + w - 1, y + h - 1, top, bottom);
        if (over && face == 0) {
            graphics.renderOutline(x + 1, y + 1, w - 2, h - 2, 0xFFF8B636);
        }
        Font font = font();
        String shown = font.plainSubstrByWidth(text.getString(), w - 6);
        graphics.drawString(font, shown, x + w / 2 - font.width(shown) / 2, y + (h - 8) / 2, 0xFF1B1B1B, false);
    }

    /** True when {@code x, y} is on the button: it is shown pressed for a moment. */
    boolean hit(int id, double x, double y, int bx, int by, int w, int h) {
        if (x >= bx && x < bx + w && y >= by && y < by + h) {
            pressed = id;
            pressedAt = now();
            PcDesktop.click();
            return true;
        }
        return false;
    }

    static boolean isOnAgain(double x, double y, int bx, int by) {
        return x >= bx && x < bx + AGAIN_WIDTH && y >= by && y < by + AGAIN_HEIGHT;
    }

    /** Where the play-again button stands: in the middle under a result. */
    static int againX() {
        return WIDTH / 2 - AGAIN_WIDTH / 2;
    }

    /** A panel over the play area with a result in big letters and lines under it. */
    void result(GuiGraphics graphics, Component headline, Component line, boolean newBest, int mouseX, int mouseY, int againY) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 300.0F);
        graphics.fill(0, BAR, WIDTH, HEIGHT, 0xA0101828);
        graphics.pose().popPose();
        Font font = font();
        graphics.pose().pushPose();
        graphics.pose().translate(WIDTH / 2.0F, againY - 52, 300.0F);
        graphics.pose().scale(2.0F, 2.0F, 1.0F);
        graphics.drawString(font, headline, -font.width(headline) / 2, 0, 0xFFFFFFFF, true);
        graphics.pose().popPose();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 300.0F);
        graphics.drawString(font, line, WIDTH / 2 - font.width(line) / 2, againY - 28, 0xFFE8EEF8, true);
        if (newBest) {
            graphics.drawString(font, NEW_BEST, WIDTH / 2 - font.width(NEW_BEST) / 2, againY - 16, 0xFFFFD24A, true);
        }
        button(graphics, 99, againX(), againY, AGAIN_WIDTH, AGAIN_HEIGHT, AGAIN, mouseX, mouseY, 0);
        graphics.pose().popPose();
    }

    /** The best result kept for {@code key}, or -1. */
    static int best(String key) {
        String value = scores().getProperty(key);
        try {
            return value == null ? -1 : Integer.parseInt(value);
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    /** Keeps {@code value} for {@code key} when it beats what is kept; true when it did. */
    static boolean offer(String key, int value, boolean lowerIsBetter) {
        int kept = best(key);
        if (kept >= 0 && (lowerIsBetter ? value >= kept : value <= kept)) {
            return false;
        }
        scores().setProperty(key, Integer.toString(value));
        Path path = path();
        try {
            Files.createDirectories(path.getParent());
            try (Writer writer = Files.newBufferedWriter(path)) {
                scores().store(writer, "Hands-On Cobblemon: best results of the PC's games");
            }
        } catch (IOException e) {
            HandsOnCobblemon.LOGGER.warn("Could not keep the PC games' best results in {}", path, e);
        }
        return true;
    }

    private static Properties scores() {
        if (best == null) {
            best = new Properties();
            Path path = path();
            if (Files.exists(path)) {
                try (Reader reader = Files.newBufferedReader(path)) {
                    best.load(reader);
                } catch (IOException | IllegalArgumentException e) {
                    HandsOnCobblemon.LOGGER.warn("Could not read the PC games' best results from {}", path, e);
                }
            }
        }
        return best;
    }

    private static Path path() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve(FILE);
    }
}
