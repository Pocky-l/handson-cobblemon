package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * The pasture's monitor at its station: Cobblemon's own pasture screen (its PC screen with the pasture panel), the one the
 * server sent for the station's use, across the whole width of the small glass. The glass (10 x 8) is taller than the screen
 * (349 x 205), so the picture has dark bands above and below it, as a wide picture on a small tube. Buttons other mods add to
 * the screen are moved into those bands, whole, in rows: the bottom band first, then the top one, so nothing they do is lost.
 */
public final class PastureDisplay {
    /** The picture on the glass, GUI pixels: the screen with a margin either side, in the glass's 10 x 8. */
    public static final int WIDTH = 359;
    public static final int HEIGHT = 287;
    private static final int SCREEN_WIDTH = 349;
    private static final int SCREEN_HEIGHT = 205;
    /** Where Cobblemon's screen lays itself out on the picture: in its middle. */
    private static final int SCREEN_X = (WIDTH - SCREEN_WIDTH) / 2;
    private static final int SCREEN_Y = (HEIGHT - SCREEN_HEIGHT) / 2;
    private static final int GAP = 3;
    /** The band's colour: the tube's dark, a little green at the top. */
    private static final int BAND_TOP = 0xFF0F1A17;
    private static final int BAND_BOTTOM = 0xFF080D0C;
    private static final ScreenDisplay DISPLAY = new ScreenDisplay("pasture_display", "The pasture's screen", WIDTH, HEIGHT,
            0.55F, (graphics, screen, partialTick) -> band(graphics));

    private PastureDisplay() {
    }

    /** Lights the glass with its bands only, while the server's screen is on its way. */
    public static Screen showWaiting() {
        return DISPLAY.show(new Screen(Component.empty()) {
        }, WIDTH, HEIGHT, ScreenDisplay.Around.NONE);
    }

    /** Shows Cobblemon's pasture screen on the glass from the next frame. */
    public static PCGUI show(PCGUI gui) {
        DISPLAY.show(gui, WIDTH, HEIGHT, ScreenDisplay.Around.NONE);
        placeOthers(ScreenDisplay.addedByOthers(gui));
        return gui;
    }

    /** The glass goes dark if it still shows {@code shown}. */
    public static void hide(Screen shown) {
        DISPLAY.hide(shown);
    }

    /** Cobblemon's pasture screen on the glass, or null. */
    public static PCGUI screen() {
        return DISPLAY.screen() instanceof PCGUI gui ? gui : null;
    }

    public static boolean ready() {
        return DISPLAY.ready();
    }

    public static void pointAt(double x, double y) {
        DISPLAY.pointAt(x, y);
    }

    public static RenderType renderType() {
        return DISPLAY.renderType();
    }

    /** Where the cursor is on the picture, GUI pixels (negative off it): for local checks. */
    public static double[] cursor() {
        return DISPLAY.cursor();
    }

    /** The point of the picture where a point of Cobblemon's screen (its own 349 x 205) is drawn: for local checks. */
    public static double[] fromScreen(double x, double y) {
        return new double[] {SCREEN_X + x, SCREEN_Y + y};
    }

    private static void band(GuiGraphics graphics) {
        graphics.fillGradient(0, 0, WIDTH, HEIGHT, BAND_TOP, BAND_BOTTOM);
    }

    /**
     * Lays the widgets other mods added in rows centred in the bands, the bottom band first; each keeps its size and gets its
     * clicks where it is drawn, as the picture's pixels are the screen's.
     */
    private static void placeOthers(List<AbstractWidget> others) {
        List<List<AbstractWidget>> rows = new ArrayList<>();
        List<AbstractWidget> row = new ArrayList<>();
        int width = 0;
        for (AbstractWidget widget : others) {
            int w = Math.min(widget.getWidth(), WIDTH - 2 * GAP);
            if (!row.isEmpty() && width + GAP + w > WIDTH - 2 * GAP) {
                rows.add(row);
                row = new ArrayList<>();
                width = 0;
            }
            width += (row.isEmpty() ? 0 : GAP) + w;
            row.add(widget);
        }
        if (!row.isEmpty()) {
            rows.add(row);
        }
        int below = SCREEN_Y + SCREEN_HEIGHT + GAP;
        int above = SCREEN_Y - GAP;
        for (List<AbstractWidget> placed : rows) {
            int height = 0;
            int rowWidth = -GAP;
            for (AbstractWidget widget : placed) {
                height = Math.max(height, widget.getHeight());
                rowWidth += GAP + Math.min(widget.getWidth(), WIDTH - 2 * GAP);
            }
            int y;
            if (below + height <= HEIGHT - GAP) {
                y = below;
                below += height + GAP;
            } else {
                y = Math.max(0, above - height);
                above = y - GAP;
            }
            int x = (WIDTH - rowWidth) / 2;
            for (AbstractWidget widget : placed) {
                widget.setPosition(x, y);
                x += GAP + Math.min(widget.getWidth(), WIDTH - 2 * GAP);
            }
        }
    }
}
