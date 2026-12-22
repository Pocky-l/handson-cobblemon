package com.pockyl.handson_cobblemon.client.vr;

import com.cobblemon.mod.common.api.gui.ParentWidget;
import com.cobblemon.mod.common.client.gui.pasture.PasturePokemonScrollList;
import com.cobblemon.mod.common.client.gui.pasture.PastureSlotIconButton;
import com.cobblemon.mod.common.client.gui.pasture.PastureWidget;
import com.cobblemon.mod.common.client.gui.pc.StorageSlot;
import com.cobblemon.mod.common.client.gui.pc.StorageWidget;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.DropsScrollingWidget;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.EntriesScrollingWidget;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.InfoTextScrollWidget;
import com.cobblemon.mod.common.client.gui.summary.widgets.MarkingButton;
import com.cobblemon.mod.common.client.gui.tmmachine.TMPartySlotWidget;
import com.cobblemon.mod.common.client.gui.tmmachine.TypesScrollingWidget;
import net.minecraft.client.gui.components.AbstractButton;
import net.minecraft.client.gui.components.AbstractSelectionList;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * What a finger is on in one of Cobblemon's screens (VR): the list that would scroll, the thing that would be pressed. It is asked
 * of the screens' own widgets; no place of their layout is known here. A few answers only private members of Cobblemon's have:
 * without them (another version of it) the finger still presses what the mouse would, it only feels and finds less.
 */
public final class VrWidgets {
    private static final Map<String, Method> METHODS = new HashMap<>();
    private static final Map<String, Field> FIELDS = new HashMap<>();
    private static final Set<String> UNKNOWN = new HashSet<>();

    private VrWidgets() {
    }

    /** One of the entries side by side in a row of a list. */
    private record Entry(Object row, int column) {
    }

    /** The list under a point that has more than it shows, or null. */
    public static AbstractSelectionList<?> listAt(List<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            if (child instanceof AbstractSelectionList<?> found && isScrolled(found, x, y)) {
                return found;
            }
            if (child instanceof StorageWidget storage && storage.getPastureWidget() != null
                    && isScrolled(storage.getPastureWidget().getPastureScrollList(), x, y)) {
                return storage.getPastureWidget().getPastureScrollList();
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

    private static boolean isScrolled(AbstractSelectionList<?> list, double x, double y) {
        return list.isMouseOver(x, y) && list.getMaxScroll() > 0;
    }

    /** What can be pressed under a point: a button, a text field, a slot, a row or an entry in a list; null when nothing. */
    public static Object thingAt(List<? extends GuiEventListener> children, double x, double y) {
        for (GuiEventListener child : children) {
            Object inside = null;
            if (child instanceof StorageWidget storage) {
                inside = inStorage(storage, x, y);
            } else if ((child instanceof AbstractButton || child instanceof EditBox) && child.isMouseOver(x, y)) {
                inside = isLive(child) ? child : null;
            } else if (child instanceof AbstractSelectionList<?> found) {
                inside = found instanceof InfoTextScrollWidget || found instanceof DropsScrollingWidget || !found.isMouseOver(x, y)
                        ? null : entry(found.getChildAt(x, y).orElse(null), x, y);
            } else if (child instanceof ParentWidget parent && parent.active && parent.visible) {
                inside = thingAt(parent.getChildren(), x, y);
            }
            if (inside != null) {
                return inside;
            }
        }
        return null;
    }

    /** A button Cobblemon draws for looking at only is nothing to press. */
    private static boolean isLive(GuiEventListener button) {
        if (button instanceof MarkingButton marking) {
            return marking.getCanEdit();
        }
        return !(button instanceof TMPartySlotWidget slot) || slot.getClickable();
    }

    /** The storage's slots (an empty one only while a Pokemon is carried), its release buttons and the pasture beside it. */
    private static Object inStorage(StorageWidget storage, double x, double y) {
        PastureWidget pasture = storage.getPastureWidget();
        if (pasture != null) {
            Object there = inPasture(pasture, x, y);
            if (there != null) {
                return there;
            }
        } else {
            for (String name : storage.getDisplayConfirmRelease() ? List.of("releaseYesButton", "releaseNoButton") : List.of("releaseButton")) {
                if (field(StorageWidget.class, name, storage) instanceof AbstractWidget button && button.isMouseOver(x, y)
                        && (storage.getDisplayConfirmRelease() || storage.getGrabbedSlot() != null)) {
                    return button;
                }
            }
        }
        for (GuiEventListener child : storage.getChildren()) {
            if (child instanceof StorageSlot slot && slot.isMouseOver(x, y)) {
                return slot.getPokemon() != null && slot.clickable() || storage.getGrabbedSlot() != null ? slot : null;
            }
        }
        return null;
    }

    private static Object inPasture(PastureWidget pasture, double x, double y) {
        if (field(PastureWidget.class, "recallButton", pasture) instanceof AbstractWidget recall && recall.isMouseOver(x, y)) {
            return recall;
        }
        PasturePokemonScrollList list = pasture.getPastureScrollList();
        if (!list.isMouseOver(x, y) || !(list.getChildAt(x, y).orElse(null) instanceof PasturePokemonScrollList.PastureSlot row)
                || !row.canUnpasture()) {
            return null;
        }
        if (Boolean.TRUE.equals(row.canDefend()) && row.getConflictButton().isHovered(x, y)) {
            return row.getConflictButton();
        }
        return field(PasturePokemonScrollList.PastureSlot.class, "moveButton", row) instanceof PastureSlotIconButton move
                && move.isHovered(x, y) ? move : null;
    }

    /** Some rows have several entries; which one a point is on only the row itself knows. */
    private static Object entry(Object row, double x, double y) {
        int entries = row instanceof EntriesScrollingWidget.PokemonScrollSlotRow pokemon ? pokemon.getDexDataList().size()
                : row instanceof TypesScrollingWidget.ScrollSlotRow types ? types.getTypes().size() : 0;
        if (entries == 0) {
            return row;
        }
        Method method = method(row.getClass(), "getHoveredSlotIndex");
        if (method == null) {
            return row;
        }
        try {
            int column = (int) method.invoke(row, (int) x, (int) y);
            return column < 0 || column >= entries ? null : new Entry(row, column);
        } catch (ReflectiveOperationException | RuntimeException e) {
            METHODS.remove(row.getClass().getName());
            missing(row.getClass(), "getHoveredSlotIndex", e);
            return row;
        }
    }

    private static Method method(Class<?> in, String name) {
        if (UNKNOWN.contains(in.getName() + name)) {
            return null;
        }
        return METHODS.computeIfAbsent(in.getName(), any -> {
            try {
                Method found = in.getDeclaredMethod(name, int.class, int.class);
                found.setAccessible(true);
                return found;
            } catch (ReflectiveOperationException | RuntimeException e) {
                missing(in, name, e);
                return null;
            }
        });
    }

    private static Object field(Class<?> in, String name, Object of) {
        if (UNKNOWN.contains(in.getName() + name)) {
            return null;
        }
        Field field = FIELDS.computeIfAbsent(in.getName() + name, any -> {
            try {
                Field found = in.getDeclaredField(name);
                found.setAccessible(true);
                return found;
            } catch (ReflectiveOperationException | RuntimeException e) {
                missing(in, name, e);
                return null;
            }
        });
        try {
            return field == null ? null : field.get(of);
        } catch (ReflectiveOperationException e) {
            missing(in, name, e);
            return null;
        }
    }

    private static void missing(Class<?> in, String name, Exception e) {
        if (UNKNOWN.add(in.getName() + name)) {
            HandsOnCobblemon.LOGGER.warn("Cobblemon's {} has no {} any more: a finger feels less of it", in.getSimpleName(), name, e);
        }
    }
}
