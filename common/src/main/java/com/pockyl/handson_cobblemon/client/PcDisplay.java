package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import net.minecraft.client.renderer.RenderType;

import com.pockyl.handson_cobblemon.client.pc.PcDesktop;

/**
 * The PC's monitor at its station: an old desktop ({@link PcDesktop}) over the whole glass, on which Cobblemon's own PC
 * screen, the one the server sent for the station's use, is an application in a window.
 */
public final class PcDisplay {
    /** The desktop on the glass, GUI pixels. */
    public static final int WIDTH = PcDesktop.WIDTH;
    public static final int HEIGHT = PcDesktop.HEIGHT;
    private static final ScreenDisplay DISPLAY = new ScreenDisplay("pc_display", "The PC's screen", WIDTH, HEIGHT, 0.5F);

    private PcDisplay() {
    }

    /** Shows the desktop over the whole glass from the next frame. */
    public static PcDesktop show(PcDesktop desktop) {
        return DISPLAY.show(desktop, WIDTH, HEIGHT, ScreenDisplay.Around.NONE);
    }

    public static void hide(PcDesktop shown) {
        DISPLAY.hide(shown);
    }

    /** The desktop shown, or null. */
    public static PcDesktop desktop() {
        return DISPLAY.screen() instanceof PcDesktop desktop ? desktop : null;
    }

    /** Cobblemon's PC screen while its application is open on the shown desktop, or null. */
    public static PCGUI screen() {
        PcDesktop desktop = desktop();
        return desktop == null ? null : desktop.storage();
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

    /** Where the cursor is on the desktop, GUI pixels (negative off it): for local checks. */
    public static double[] cursor() {
        return DISPLAY.cursor();
    }
}
