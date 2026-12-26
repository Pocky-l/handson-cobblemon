package com.pockyl.handson_cobblemon.client;

import com.cobblemon.mod.common.api.pokedex.Dexes;
import com.cobblemon.mod.common.api.pokedex.SpeciesDexRecord;
import com.cobblemon.mod.common.api.pokedex.entry.PokedexEntry;
import com.cobblemon.mod.common.api.pokedex.filter.PokedexCategoryFilterType;
import com.cobblemon.mod.common.api.storage.player.client.ClientPokedexManager;
import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.pokedex.PokedexGUI;
import com.cobblemon.mod.common.client.gui.pokedex.widgets.EntriesScrollingWidget;
import com.cobblemon.mod.common.client.pokedex.PokedexType;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.EnumMap;
import java.util.Map;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * One live Cobblemon Pokedex screen for each kind of Pokedex, kept for as long as the player is in a world: its displays
 * show it whenever it is in the hand, and taking it up shows the same screen, so the page, the entry, the scroll and the
 * search stay where the player left them. Each kind keeps its own, as two devices would.
 *
 * <p>Cobblemon builds a new screen each time the Pokedex is opened; that one is only used when it asks for a Pokemon the
 * kept screen does not show (opened after a scan). After leaving a world only the entry is remembered, for the rest of the
 * game: the screen itself belongs to the world's Pokedex data and is built anew.
 *
 * <p>Cobblemon reads the counts and the list's marks only when a screen is set up, as it builds one each time; a kept screen
 * is brought up to date whenever the server sent new Pokedex data ({@link #refresh}), the page left as it was.
 */
public final class PokedexScreens {
    private static final Map<PokedexType, PokedexGUI> SCREENS = new EnumMap<>(PokedexType.class);
    private static final Map<PokedexType, ResourceLocation> LAST_SPECIES = new EnumMap<>(PokedexType.class);
    /** The Pokedex data each kept screen shows: the data's revision, and the record of the Pokemon it is on. */
    private static final Map<PokedexType, Integer> SHOWN_REVISION = new EnumMap<>(PokedexType.class);
    private static final Map<PokedexType, SpeciesDexRecord> SHOWN_RECORD = new EnumMap<>(PokedexType.class);
    /** Raised each time the server sends Pokedex data ({@code PokedexDataMixin}). */
    private static int revision;
    /** After a screen failed to build, the displays wait this long before trying again rather than every frame. */
    private static final long RETRY_MS = 5000L;
    private static long retryAt;
    private static Constructor<PokedexGUI> constructor;
    private static Field selectedEntry;
    private static boolean reflectionFailed;
    private static Field scrollScreen;
    private static Field searchWidget;
    private static Field categoryFilter;
    private static Method updateCounts;
    private static boolean refreshFailed;

    private PokedexScreens() {
    }

    /**
     * The live screen of this kind of Pokedex, built the way Cobblemon opens it from the item when first needed; null
     * while the server has not sent the Pokedex data yet (Cobblemon would not open it then either).
     */
    static PokedexGUI live(PokedexType type) {
        PokedexGUI screen = SCREENS.get(type);
        if (screen != null) {
            return screen;
        }
        if (Dexes.INSTANCE.getDexEntryMap().isEmpty() || Util.getMillis() < retryAt || !reflect()) {
            return null;
        }
        try {
            screen = constructor.newInstance(type, LAST_SPECIES.get(type), null);
            keep(type, screen);
            return screen;
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Could not build the Pokedex screen for its displays", e);
            retryAt = Util.getMillis() + RETRY_MS;
            return null;
        }
    }

    /**
     * The screen to show for one Cobblemon has just opened from the item in hand: the kept one, unless the new one was
     * opened at a Pokemon the kept one is not on.
     */
    public static PokedexGUI opened(PokedexGUI opened) {
        PokedexGUI kept = live(opened.getType());
        ResourceLocation wanted = opened.getInitSpecies();
        if (kept != null && (wanted == null || wanted.equals(species(kept)))) {
            return kept;
        }
        keep(opened.getType(), opened);
        return opened;
    }

    /** Leaving the world: the screens go, the entry each was on stays for the next one. */
    static void forget() {
        if (SCREENS.isEmpty()) {
            return;
        }
        SCREENS.forEach((type, screen) -> {
            ResourceLocation species = species(screen);
            if (species != null) {
                LAST_SPECIES.put(type, species);
            }
        });
        SCREENS.clear();
        SHOWN_REVISION.clear();
        SHOWN_RECORD.clear();
    }

    /** This screen is shown as Cobblemon shows it, at the window's size: the displays get another one, on the same entry. */
    static void letGo(Screen shown) {
        SCREENS.entrySet().removeIf(kept -> {
            if (kept.getValue() != shown) {
                return false;
            }
            PokedexType type = kept.getKey();
            ResourceLocation species = species(kept.getValue());
            if (species != null) {
                LAST_SPECIES.put(type, species);
            }
            SHOWN_REVISION.remove(type);
            SHOWN_RECORD.remove(type);
            return true;
        });
    }

    private static void keep(PokedexType type, PokedexGUI screen) {
        screen.init(Minecraft.getInstance(), DisplayLayout.SCREEN_WIDTH, DisplayLayout.SCREEN_HEIGHT);
        SCREENS.put(type, screen);
        SHOWN_REVISION.put(type, revision);
        SHOWN_RECORD.put(type, record(species(screen)));
    }

    /** The server sent Pokedex data: every kept screen is brought up to date the next time it is drawn. */
    public static void dataChanged() {
        revision++;
    }

    /**
     * Brings a kept screen up to date with the Pokedex data, if it changed since: the seen and caught counts, each entry's
     * mark in the list, and the page of the Pokemon it is on when that Pokemon's record changed. The tab, the scroll, the
     * search and, while its Pokemon's record stays, the form shown stay as the player left them. With a filter or a search
     * that depends on what is known, the list is filtered again and the screen stays on its Pokemon.
     */
    static void refresh(PokedexGUI screen) {
        PokedexType type = screen.getType();
        Integer shown = SHOWN_REVISION.get(type);
        if (SCREENS.get(type) != screen || shown == null) {
            return;
        }
        if (shown == revision) {
            // The record of the Pokemon the player is on now, to tell later whether new data changed its page.
            SHOWN_RECORD.put(type, record(species(screen)));
            return;
        }
        SHOWN_REVISION.put(type, revision);
        if (!reflectRefresh()) {
            return;
        }
        try {
            ClientPokedexManager dex = CobblemonClient.INSTANCE.getClientPokedexData();
            updateCounts.invoke(screen);
            PokedexEntry selected = (PokedexEntry) selectedEntry.get(screen);
            EntriesScrollingWidget list = (EntriesScrollingWidget) scrollScreen.get(screen);
            Object search = searchWidget.get(screen);
            boolean filtered = categoryFilter.get(screen) != PokedexCategoryFilterType.ALL
                    || !(search instanceof EditBox box) || !box.getValue().isEmpty();
            if (filtered) {
                double scroll = list.getScrollAmount();
                screen.updateFilters(false);
                ((EntriesScrollingWidget) scrollScreen.get(screen)).setScrollAmount(scroll);
                if (selected != null) {
                    screen.setSelectedEntry(selected);
                }
            } else {
                for (EntriesScrollingWidget.PokemonScrollSlotRow row : list.children()) {
                    List<PokedexEntry> entries = row.getDexDataList();
                    for (int i = 0; i < entries.size() && i < row.getDiscoveryLevelList().size(); i++) {
                        row.getDiscoveryLevelList().set(i, dex.getHighestKnowledgeFor(entries.get(i)));
                    }
                }
                if (selected != null && record(selected.getSpeciesId()) != SHOWN_RECORD.get(type)) {
                    screen.setSelectedEntry(selected);
                }
            }
            SHOWN_RECORD.put(type, record(species(screen)));
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Could not bring the kept Pokedex screen up to date", e);
            refreshFailed = true;
        }
    }

    private static SpeciesDexRecord record(ResourceLocation species) {
        return species == null ? null : CobblemonClient.INSTANCE.getClientPokedexData().getSpeciesRecord(species);
    }

    /** Cobblemon's screen keeps its counts, list and filters private, and counts only when it is set up. */
    private static boolean reflectRefresh() {
        if (updateCounts != null) {
            return true;
        }
        if (refreshFailed || !reflect()) {
            return false;
        }
        try {
            Method counts = PokedexGUI.class.getDeclaredMethod("updatePokemonCounts");
            counts.setAccessible(true);
            Field list = PokedexGUI.class.getDeclaredField("scrollScreen");
            list.setAccessible(true);
            Field search = PokedexGUI.class.getDeclaredField("searchWidget");
            search.setAccessible(true);
            Field category = PokedexGUI.class.getDeclaredField("selectedCategoryFilter");
            category.setAccessible(true);
            scrollScreen = list;
            searchWidget = search;
            categoryFilter = category;
            updateCounts = counts;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Cobblemon's Pokedex screen changed: the kept screen shows the data it was opened with", e);
            refreshFailed = true;
            return false;
        }
    }

    private static ResourceLocation species(PokedexGUI screen) {
        if (!reflect()) {
            return null;
        }
        try {
            Object entry = selectedEntry.get(screen);
            return entry instanceof PokedexEntry pokedexEntry ? pokedexEntry.getSpeciesId() : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Cobblemon's screen has a private constructor (its companion's {@code open} also shows it at once) and no getter for
     * the entry it is on.
     */
    private static boolean reflect() {
        if (constructor != null) {
            return true;
        }
        if (reflectionFailed) {
            return false;
        }
        try {
            Constructor<PokedexGUI> found = PokedexGUI.class.getDeclaredConstructor(PokedexType.class, ResourceLocation.class,
                    BlockPos.class);
            found.setAccessible(true);
            Field field = PokedexGUI.class.getDeclaredField("selectedEntry");
            field.setAccessible(true);
            selectedEntry = field;
            constructor = found;
            return true;
        } catch (ReflectiveOperationException | RuntimeException e) {
            HandsOnCobblemon.LOGGER.warn("Cobblemon's Pokedex screen changed: its displays stay as Cobblemon draws them", e);
            reflectionFailed = true;
            return false;
        }
    }
}
