package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pc.PCGUI;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import org.lwjgl.glfw.GLFW;

/**
 * One of Cobblemon's own screens on a station's display under a finger (VR): it is given the clicks and drags the mouse would give
 * it, its lists are drawn along with the finger.
 */
public class VrScreen implements VrDisplay.Surface {
    /** The station that shows the screen. */
    public interface Host {
        /** The screen while it takes input, or null. */
        Screen screen();

        /** Calls into the screen: a close it asks for meanwhile is the station's. */
        void forward(Runnable call);
    }

    private final Host host;
    private AbstractSelectionList<?> list;

    public VrScreen(Host host) {
        this.host = host;
    }

    @Override
    public Object at(float x, float y) {
        Screen screen = host.screen();
        return screen == null || x < 0.0F || y < 0.0F ? null : VrWidgets.thingAt(screen.children(), x, y);
    }

    @Override
    public boolean scrolls(float x, float y) {
        Screen screen = host.screen();
        list = screen == null ? null : VrWidgets.listAt(screen.children(), x, y);
        return list != null;
    }

    @Override
    public void scroll(float pixels) {
        if (list != null && host.screen() != null) {
            list.setScrollAmount(list.getScrollAmount() + pixels);
        }
    }

    @Override
    public void press(float x, float y) {
        Screen screen = host.screen();
        if (screen != null) {
            host.forward(() -> screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        }
    }

    @Override
    public void drag(float x, float y, float movedX, float movedY) {
        Screen screen = host.screen();
        if (screen != null) {
            host.forward(() -> screen.mouseDragged(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT, movedX, movedY));
        }
    }

    @Override
    public void release(float x, float y) {
        Screen screen = host.screen();
        if (screen != null) {
            host.forward(() -> screen.mouseReleased(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        }
    }

    @Override
    public boolean typing() {
        return host.screen() != null && host.screen().getFocused() instanceof EditBox box && box.isFocused();
    }

    @Override
    public boolean typesAt(float x, float y) {
        return typing() && host.screen().getFocused().isMouseOver(x, y);
    }

    @Override
    public void stopTyping() {
        Screen screen = host.screen();
        if (screen != null) {
            host.forward(() -> letGo(screen));
        }
    }

    /** The text field lets go of the focus and keeps its text; the PC's name of a box is only set by Enter. */
    public static void letGo(Screen screen) {
        if (screen instanceof PCGUI) {
            screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
        }
        screen.setFocused(null);
    }
}
