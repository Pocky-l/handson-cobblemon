package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.api.gui.ParentWidget;
import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.DropsScrollingWidget;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.EntriesScrollingWidget;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.InfoTextScrollWidget;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.world.InteractionHand;
import org.joml.Vector2f;
import org.lwjgl.glfw.GLFW;

import com.pockyl.diegesis.api.client.HandFeel;
import com.pockyl.diegesis.api.client.TypeSink;
import com.pockyl.diegesis.api.client.WorldHands;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.lang.reflect.Method;
import java.util.List;

/**
 * Cobblemon's live Pokedex screen worked by a finger (VR): presses and drags as the mouse would give them, its lists moved with
 * the finger, and the headset's keyboard for its search. What scrolls and what can be pressed is asked of the screen's own
 * widgets, nothing of its layout is known here.
 */
final class VrPokedexInput implements VrTaps.Glass, TypeSink {
    /** The glass touched where there is nothing to press. */
    private static final float FELT_GLASS = 0.6F;

    private static Method slotInRow;
    private static boolean slotUnknown;

    private final PokedexGUI screen;
    private final InteractionHand finger;
    private AbstractSelectionList<?> list;
    private boolean typing;
    private Object hovered;

    VrPokedexInput(PokedexGUI screen, InteractionHand finger) {
        this.screen = screen;
        this.finger = finger;
    }

    /** One of the entries side by side in a row of the list. */
    private record Slot(Object row, int column) {
    }

    @Override
    public boolean scrolls(float x, float y) {
        list = listAt(screen.children(), x, y);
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
        boolean something = thingAt(screen.children(), x, y) != null;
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
        Object now = thingAt(screen.children(), at.x, at.y);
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

    /** The list under a point that has more than it shows. */
    private static AbstractSelectionList<?> listAt(List<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractSelectionList<?> found && found.isMouseOver(x, y) && found.getMaxScroll() > 0) {
                return found;
            }
            if (child instanceof ParentWidget parent && parent.active && parent.visible) {
                AbstractSelectionList<?> inside = listAt(parent.getChildren(), x, y);
                if (inside != null) {
                    return inside;
                }
            }
        }
        return null;
    }

    /** What can be pressed under a point: a button, the search, a row or an entry in a list; null when nothing. */
    private static Object thingAt(List<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            if ((child instanceof AbstractButton || child instanceof EditBox) && child.isMouseOver(x, y)) {
                return child;
            }
            Object inside = null;
            if (child instanceof AbstractSelectionList<?> found) {
                inside = found instanceof InfoTextScrollWidget || found instanceof DropsScrollingWidget || !found.isMouseOver(x, y)
                        ? null : slot(found.getChildAt(x, y).orElse(null), x, y);
            } else if (child instanceof ParentWidget parent && parent.active && parent.visible) {
                inside = thingAt(parent.getChildren(), x, y);
            }
            if (inside != null) {
                return inside;
            }
        }
        return null;
    }

    /** A row of the list of Pokemon has several entries; which one a point is on only the row itself knows. */
    private static Object slot(Object row, double x, double y) {
        if (!(row instanceof EntriesScrollingWidget.PokemonScrollSlotRow entries) || slotUnknown) {
            return row;
        }
        try {
            if (slotInRow == null) {
                Method method = EntriesScrollingWidget.PokemonScrollSlotRow.class.getDeclaredMethod("getHoveredSlotIndex", int.class, int.class);
                method.setAccessible(true);
                slotInRow = method;
            }
            int column = (int) slotInRow.invoke(entries, (int) x, (int) y);
            return column < 0 || column >= entries.getDexDataList().size() ? null : new Slot(row, column);
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Cobblemon's Pokedex list changed: a finger feels its rows, not their entries", e);
            slotUnknown = true;
            return row;
        }
    }
}
