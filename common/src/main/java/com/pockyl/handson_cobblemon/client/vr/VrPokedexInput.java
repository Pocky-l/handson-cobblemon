package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.world.InteractionHand;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.TypeSink;
import com.pockyl.diegesis.api.client.WorldHands;

/**
 * Cobblemon's live Pokedex screen worked by a finger or a beam (VR): presses and drags as the mouse would give them, its lists moved with
 * the finger, and the headset's keyboard for its search. What scrolls and what can be pressed {@link VrWidgets} asks of the
 * screen's own widgets.
 */
final class VrPokedexInput implements VrTaps.Glass, TypeSink {
    /** The glass touched where there is nothing to press. */
    private static final float FELT_GLASS = 0.6F;

    private final PokedexGUI screen;
    /** The hand that works the screen, for what it feels. */
    private InteractionHand finger = InteractionHand.MAIN_HAND;
    private AbstractSelectionList<?> list;
    private boolean typing;
    private Object hovered;

    VrPokedexInput(PokedexGUI screen) {
        this.screen = screen;
    }

    void by(InteractionHand hand) {
        finger = hand;
    }

    @Override
    public boolean scrolls(float x, float y) {
        list = VrWidgets.listAt(screen.children(), x, y);
        return list != null;
    }

    @Override
    public void touched(boolean onList) {
        if (onList) {
            WorldHands.feel(finger, HandFeel.TICK, FELT_GLASS);
        }
    }

    @Override
    public void press(float x, float y) {
        if (typing && !(screen.getFocused() instanceof EditBox box && box.isMouseOver(x, y))) {
            stopTyping();
        }
        boolean something = VrWidgets.thingAt(screen.children(), x, y) != null;
        WorldHands.feel(finger, something ? HandFeel.CLICK : HandFeel.TICK, something ? 1.0F : FELT_GLASS);
        VrPokedex.forward(() -> screen.mouseClicked(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        if (!typing && VrPokedex.isOpen() && isSearching()) {
            typing = true;
            WorldHands.typeInto(this);
        }
    }

    @Override
    public void drag(float x, float y, float movedX, float movedY) {
        VrPokedex.forward(() -> screen.mouseDragged(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT, movedX, movedY));
    }

    @Override
    public void release(float x, float y) {
        VrPokedex.forward(() -> screen.mouseReleased(x, y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
    }

    @Override
    public void scroll(float pixels) {
        if (list != null) {
            list.setScrollAmount(list.getScrollAmount() + pixels);
        }
    }

    /** What the finger is over in this frame; it feels a tick as that changes, when {@code felt}. */
    void hover(Vector2f at, boolean felt) {
        Object now = VrWidgets.thingAt(screen.children(), at.x, at.y);
        if (felt && now != null && !now.equals(hovered)) {
            WorldHands.feel(finger, HandFeel.TICK, 1.0F);
        }
        hovered = now;
    }

    boolean isTyping() {
        return typing;
    }

    private boolean isSearching() {
        return screen.getFocused() instanceof EditBox box && box.isFocused();
    }

    private void stopTyping() {
        if (typing) {
            typing = false;
            WorldHands.typeInto(null);
        }
        screen.setFocused(null);
    }

    /** The Pokedex is put away. */
    void end() {
        stopTyping();
        list = null;
    }

    @Override
    public boolean onChar(char character, int modifiers) {
        if (!typing) {
            return false;
        }
        VrPokedex.forward(() -> screen.charTyped(character, modifiers));
        return true;
    }

    @Override
    public boolean onKey(int key, int scan, int modifiers) {
        if (!typing) {
            return false;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE) {
            // The typing is over, not the Pokedex. The library has put the keyboard away.
            typing = false;
            screen.setFocused(null);
            return true;
        }
        VrPokedex.forward(() -> screen.keyPressed(key, scan, modifiers));
        if (typing && !isSearching()) {
            stopTyping();
        }
        return true;
    }
}
