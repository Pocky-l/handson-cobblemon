package com.pockyl.handson_cobblemon.client.pc;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/**
 * An application on the PC's desktop, shown in a window of its own. Coordinates are the window's content's GUI pixels, its
 * top left corner at 0, 0; a cursor off the window is at -1000, -1000.
 */
public interface PcApp {
    /** Which application this is: one window per kind. */
    PcDesktop.Kind kind();

    /** The window's title. */
    Component title();

    /** The content's width, GUI pixels. */
    int width();

    /** The content's height, GUI pixels. */
    int height();

    void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick);

    /** False when the application draws past its window (the PC's carried Pokemon follows the cursor anywhere). */
    default boolean clipped() {
        return true;
    }

    default void mouseClicked(double x, double y, int button) {
    }

    default void mouseDragged(double x, double y, int button, double dx, double dy) {
    }

    default void mouseReleased(double x, double y, int button) {
    }

    default void mouseScrolled(double x, double y, double amount) {
    }

    /** True when the key was the application's. */
    default boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        return false;
    }

    default void charTyped(char character, int modifiers) {
    }

    /**
     * What a click at a place would do something to, equal while it is the same thing; null for nothing. For a finger (VR), which
     * feels what it comes over and is helped onto small things.
     */
    default Object thingAt(double x, double y) {
        return null;
    }

    /** Whether a finger drawn over that place moves what lies there, as the wheel would. */
    default boolean scrollsAt(double x, double y) {
        return false;
    }

    /** What lies there moves up by so many pixels, at once. */
    default void scrollBy(double x, double y, double pixels) {
    }

    /** The application is worked by a finger from now on, or by the mouse. */
    default void byFinger(boolean finger) {
    }

    /** True when the place is on the text box typed into. */
    default boolean typesAt(double x, double y) {
        return false;
    }

    /** The typing is over by another way than a key: the text box lets go and keeps its text. */
    default void stopTyping() {
    }

    /** True while a text box of the application is typed into: every key is then the application's. */
    default boolean typing() {
        return false;
    }

    /** True when the application takes this key while its window is in front (and nothing is typed). */
    default boolean wantsKey(int keyCode) {
        return false;
    }

    default void tick() {
    }

    /** Seconds without a touch before the screen saver starts while this application's window is in front. */
    default double saverAfter() {
        return PcScreensaver.AFTER;
    }

    /**
     * The window's close button: true when the application is closed at once; false when it closes itself later and tells
     * the desktop ({@link PcDesktop#storageClosed}).
     */
    default boolean close() {
        return true;
    }
}
