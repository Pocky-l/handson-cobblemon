package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonRecipeTypes;
import com.cobblemon.mod.common.item.crafting.CookingPotRecipeBase;
import com.cobblemon.mod.common.item.crafting.CookingPotShapelessRecipe;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;

/**
 * The campfire pot's dishes as Hands-On Delight's pot serves them: the food cooks without the container it is served in, and the
 * container is asked for only when the cook takes the food out, one per serving. A pot recipe is served in a vessel when it is
 * shapeless, takes a vessel ({@code #handson_cobblemon:vessels}: bowls, glass bottles, teacups; or what the dish is eaten out of and
 * gives back) at most as many times as it makes servings, and still takes something else: Cobblemon's stews and its dip (a bowl
 * each), its medicines and X items (one bottle, one to four servings), the sinister teas (three bowls or teacups, three cups).
 * <p>
 * Server side the pot cooks such a grid as if the vessels lay in its free cells; every dish it made that way owes a vessel, paid
 * out of the inventory of whoever takes it, one per serving, whichever way it is taken ({@code mixin/station}). Dishes that differ
 * only in what they are served in (the sinister tea in a bowl or in either teacup) cook as one soup, and the vessel it is scooped
 * with makes the serving that vessel's dish: the tea scooped with a Masterpiece Teacup is Cobblemon's tea in that cup, and drinking
 * it gives the cup back. Client side the laying, the book and the badge read the same rule.
 */
public final class PotVessels {
    /** The block entity data key of the count of dishes owing their vessel. */
    public static final String OWED_KEY = "handson_cobblemon:owed_vessels";
    /** The block entity data key of the vessel those dishes were cooked for. */
    public static final String VESSEL_KEY = "handson_cobblemon:owed_vessel";
    /** {@link #vesselSlot} for the stack on the cursor, and for no vessel at all. */
    public static final int CURSOR = -1;
    public static final int NONE = -2;
    private static final int WIDTH = 3;

    /** Per recipe manager (server, client; a new one each reload or world): the dishes and their recipes without the vessel. */
    private static final Map<RecipeManager, Known> KNOWN = Collections.synchronizedMap(new WeakHashMap<>());

    /** A recipe's vessel and how many of it the recipe takes. */
    public record Served(Item vessel, int count) {
    }

    /**
     * What is known of the recipes: each one served in a vessel, the distinct kinds of vessel the pot tries (vanilla's first, then
     * by id: the plain sinister tea is the one cooked), the recipes without their vessels, and per dish the vessels it may be served
     * in with the dish each makes, as its recipe gives it.
     */
    private record Known(int size, Map<ResourceLocation, Served> served, List<Served> kinds,
            Map<ResourceLocation, RecipeHolder<CookingPotShapelessRecipe>> without, Map<Item, Map<Item, ItemStack>> dishes) {
    }

    /** What the pot makes of a grid: the recipe, and the vessels it is cooked without (null when the grid holds all). */
    public record Cooked(RecipeHolder<? extends CookingPotRecipeBase> holder, Served served) {
    }

    private PotVessels() {
    }

    private static Known known(Level level) {
        RecipeManager manager = level.getRecipeManager();
        int size = manager.getRecipes().size();
        Known known = KNOWN.get(manager);
        if (known == null || known.size() != size) {
            known = read(manager, level.registryAccess(), size);
            KNOWN.put(manager, known);
        }
        return known;
    }

    private static Known read(RecipeManager manager, HolderLookup.Provider registries, int size) {
        Map<ResourceLocation, Served> served = new HashMap<>();
        List<Served> kinds = new ArrayList<>();
        Map<ResourceLocation, RecipeHolder<CookingPotShapelessRecipe>> without = new HashMap<>();
        Map<Item, Map<Item, ItemStack>> dishes = new HashMap<>();
        for (RecipeHolder<CookingPotShapelessRecipe> holder : manager.getAllRecipesFor(CobblemonRecipeTypes.INSTANCE.getCOOKING_POT_SHAPELESS())) {
            CookingPotShapelessRecipe recipe = holder.value();
            ItemStack result = recipe.getResultItem(registries);
            Served vessel = result.isEmpty() ? null : served(recipe, result);
            if (vessel == null) {
                continue;
            }
            NonNullList<Ingredient> rest = NonNullList.create();
            int left = vessel.count();
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (left > 0 && ingredient.test(new ItemStack(vessel.vessel()))) {
                    left--;
                } else {
                    rest.add(ingredient);
                }
            }
            if (rest.isEmpty()) {
                continue;
            }
            served.put(holder.id(), vessel);
            if (!kinds.contains(vessel)) {
                kinds.add(vessel);
            }
            without.put(holder.id(), new RecipeHolder<>(holder.id(), new CookingPotShapelessRecipe(recipe.getGroupName(),
                    recipe.getCategory(), recipe.getResult(), rest, recipe.getSeasoningTag(), recipe.getSeasoningProcessors())));
            dishes.computeIfAbsent(result.getItem(), dish -> new LinkedHashMap<>()).putIfAbsent(vessel.vessel(), result.copyWithCount(1));
        }
        kinds.sort(Comparator.comparing((Served kind) -> !BuiltInRegistries.ITEM.getKey(kind.vessel()).getNamespace().equals("minecraft"))
                .thenComparing(kind -> BuiltInRegistries.ITEM.getKey(kind.vessel()).toString())
                .thenComparingInt(Served::count));
        Map<Item, Map<Item, ItemStack>> frozen = new HashMap<>();
        dishes.forEach((dish, vessels) -> frozen.put(dish, Collections.unmodifiableMap(vessels)));
        return new Known(size, Map.copyOf(served), List.copyOf(kinds), Map.copyOf(without), Map.copyOf(frozen));
    }

    /**
     * The vessel the recipe's dish is served in, and how many of it the recipe takes; null when none, or when the recipe takes more
     * vessels than it makes servings (paying one a serving would then hand vessels out).
     */
    private static Served served(CookingPotShapelessRecipe recipe, ItemStack result) {
        List<Item> candidates = new ArrayList<>();
        Item eatenOutOf = servedIn(result);
        if (eatenOutOf != null) {
            candidates.add(eatenOutOf);
        }
        for (Ingredient ingredient : recipe.getIngredients()) {
            for (ItemStack option : ingredient.getItems()) {
                if (KitchenTags.is(option, KitchenTags.VESSELS) && !candidates.contains(option.getItem())) {
                    candidates.add(option.getItem());
                }
            }
        }
        for (Item vessel : candidates) {
            int takes = 0;
            for (Ingredient ingredient : recipe.getIngredients()) {
                if (ingredient.test(new ItemStack(vessel))) {
                    takes++;
                }
            }
            if (takes > 0) {
                return takes <= result.getCount() ? new Served(vessel, takes) : null;
            }
        }
        return null;
    }

    /** What a dish is eaten out of and gives back (a stew's bowl, a tea's cup); null for anything else. */
    public static Item servedIn(ItemStack dish) {
        FoodProperties food = dish.get(DataComponents.FOOD);
        if (food == null || food.usingConvertsTo().isEmpty()) {
            return null;
        }
        Item vessel = food.usingConvertsTo().get().getItem();
        return vessel == Items.AIR ? null : vessel;
    }

    /** The vessel of the recipe's dish when the pot cooks it without one, else null. */
    public static Item vesselOf(Level level, ResourceLocation recipe) {
        Served served = known(level).served().get(recipe);
        return served == null ? null : served.vessel();
    }

    /** The vessels the recipe is cooked without and how many, else null. */
    public static Served servedOf(Level level, ResourceLocation recipe) {
        return known(level).served().get(recipe);
    }

    /** The recipe as the grid takes it when its dish is cooked without the vessel: its vessels left out; else the recipe itself. */
    public static RecipeHolder<?> withoutVessel(Level level, RecipeHolder<?> holder) {
        RecipeHolder<CookingPotShapelessRecipe> without = known(level).without().get(holder.id());
        return without == null ? holder : without;
    }

    /** Whether the holder is already one with its vessel left out. */
    public static boolean leftOut(Level level, RecipeHolder<?> holder) {
        RecipeHolder<CookingPotShapelessRecipe> without = known(level).without().get(holder.id());
        return without != null && without.value() == holder.value();
    }

    /** Whether two recipes cooked without their vessels make the same dish (the same soup, served in different vessels). */
    public static boolean oneSoup(Level level, ResourceLocation one, ResourceLocation other) {
        Known known = known(level);
        RecipeHolder<CookingPotShapelessRecipe> a = known.without().get(one);
        RecipeHolder<CookingPotShapelessRecipe> b = known.without().get(other);
        return a != null && b != null && a.value().getResultItem(level.registryAccess()).is(b.value().getResultItem(level.registryAccess()).getItem());
    }

    /**
     * What the pot makes of the grid: Cobblemon's own lookup of it as it lies (shaped first); else of the grid with a dish's
     * vessels in its free cells, kept only when that makes a dish cooked without those vessels.
     */
    public static Optional<Cooked> made(Level level, List<ItemStack> grid) {
        Optional<RecipeHolder<? extends CookingPotRecipeBase>> found = lookup(level, grid);
        if (found.isPresent()) {
            return Optional.of(new Cooked(found.get(), null));
        }
        Served served = servedFor(level, grid);
        if (served == null) {
            return Optional.empty();
        }
        return lookup(level, withVessel(grid, served)).map(holder -> new Cooked(holder, served));
    }

    /** The vessels the grid is cooked with although it holds none: null when it cooks as it lies or makes no such dish. */
    public static Served servedFor(Level level, List<ItemStack> grid) {
        boolean any = false;
        for (ItemStack stack : grid) {
            any |= !stack.isEmpty();
        }
        if (!any || lookup(level, grid).isPresent()) {
            return null;
        }
        Known known = known(level);
        for (Served kind : known.kinds()) {
            List<ItemStack> with = withVessel(grid, kind);
            if (with == grid) {
                continue;
            }
            Optional<RecipeHolder<? extends CookingPotRecipeBase>> found = lookup(level, with);
            if (found.isPresent() && kind.equals(known.served().get(found.get().id()))) {
                return kind;
            }
        }
        return null;
    }

    /** The grid with the vessels in its first free cells (the grid itself when it has too few). */
    public static List<ItemStack> withVessel(List<ItemStack> grid, Served served) {
        List<ItemStack> with = new ArrayList<>(grid);
        int left = served.count();
        for (int i = 0; i < with.size() && left > 0; i++) {
            if (with.get(i).isEmpty()) {
                with.set(i, new ItemStack(served.vessel()));
                left--;
            }
        }
        return left > 0 ? grid : with;
    }

    /** Cobblemon's lookup: shaped recipes first, then shapeless, as its pot asks. */
    private static Optional<RecipeHolder<? extends CookingPotRecipeBase>> lookup(Level level, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(WIDTH, WIDTH, grid);
        RecipeManager manager = level.getRecipeManager();
        Optional<? extends RecipeHolder<? extends CookingPotRecipeBase>> shaped =
                manager.getRecipeFor(CobblemonRecipeTypes.INSTANCE.getCOOKING_POT_COOKING(), input, level);
        if (shaped.isPresent()) {
            return Optional.of(shaped.get());
        }
        return manager.getRecipeFor(CobblemonRecipeTypes.INSTANCE.getCOOKING_POT_SHAPELESS(), input, level).map(found -> found);
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Serving: the vessel a serving is taken with, and the dish it makes
    // ---------------------------------------------------------------------------------------------------------------

    /** The vessels a dish may be served in: the one it is in now first, then the others its recipes name. */
    public static List<Item> vesselsOf(Level level, ItemStack dish) {
        if (dish.isEmpty()) {
            return List.of();
        }
        List<Item> vessels = new ArrayList<>();
        Item now = servedIn(dish);
        Map<Item, ItemStack> made = known(level).dishes().get(dish.getItem());
        if (made == null) {
            return now == null ? List.of() : List.of(now);
        }
        if (now != null && made.containsKey(now)) {
            vessels.add(now);
        }
        for (Item vessel : made.keySet()) {
            if (!vessels.contains(vessel)) {
                vessels.add(vessel);
            }
        }
        return vessels;
    }

    /**
     * Where the vessel a serving of the dish is taken with comes from, as Delight's pot looks for its bowl: the stack on the cursor
     * when it is one ({@link #CURSOR}), then the selected slot, the hotbar and the rest of the inventory; {@link #NONE} without one.
     */
    public static int vesselSlot(Player player, ItemStack carried, List<Item> vessels) {
        if (vessels.isEmpty()) {
            return NONE;
        }
        if (!carried.isEmpty() && vessels.contains(carried.getItem())) {
            return CURSOR;
        }
        Inventory inventory = player.getInventory();
        if (vessels.contains(inventory.getSelected().getItem()) && !inventory.getSelected().isEmpty()) {
            return inventory.selected;
        }
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty() && vessels.contains(stack.getItem())) {
                return i;
            }
        }
        return NONE;
    }

    /** The vessel at a {@link #vesselSlot}: null for {@link #NONE}. */
    public static Item vesselAt(Player player, ItemStack carried, int slot) {
        if (slot == NONE) {
            return null;
        }
        return slot == CURSOR ? carried.getItem() : player.getInventory().getItem(slot).getItem();
    }

    /** How many of the vessel the player holds, on the cursor and in the inventory. */
    public static int countOf(Player player, ItemStack carried, Item vessel) {
        if (vessel == null) {
            return 0;
        }
        int count = carried.is(vessel) ? carried.getCount() : 0;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            if (inventory.getItem(i).is(vessel)) {
                count += inventory.getItem(i).getCount();
            }
        }
        return count;
    }

    /**
     * Takes {@code count} of the vessel from the player, in the order {@link #vesselSlot} looks: the cursor, the selected slot, the
     * hotbar, the rest. A creative player pays too, as at Delight's pot: the soup is taken only in something, and the vessel
     * leaving the hand is what shows the serving was taken.
     */
    public static void pay(Player player, ItemStack carried, Item vessel, int count) {
        if (vessel == null || count <= 0) {
            return;
        }
        int left = count;
        if (carried.is(vessel)) {
            int taken = Math.min(left, carried.getCount());
            carried.shrink(taken);
            left -= taken;
        }
        Inventory inventory = player.getInventory();
        if (left > 0 && inventory.getSelected().is(vessel)) {
            int taken = Math.min(left, inventory.getSelected().getCount());
            inventory.removeItem(inventory.selected, taken);
            left -= taken;
        }
        for (int i = 0; i < inventory.getContainerSize() && left > 0; i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.is(vessel)) {
                int taken = Math.min(left, stack.getCount());
                inventory.removeItem(i, taken);
                left -= taken;
            }
        }
        inventory.setChanged();
    }

    /**
     * The dish as served in the vessel: when its recipes make it in several vessels (the sinister tea in a bowl or a teacup), the
     * parts of the dish that come from its recipe (the cup's model, what it gives back when drunk) become that vessel's; what the
     * cooking gave it (seasonings) stays. Changes {@code dish} itself; the same stack back.
     */
    public static ItemStack serve(Level level, ItemStack dish, Item vessel) {
        if (dish.isEmpty() || vessel == null) {
            return dish;
        }
        Map<Item, ItemStack> made = known(level).dishes().get(dish.getItem());
        Item now = servedIn(dish);
        if (made == null || made.size() < 2 || now == null || now == vessel) {
            return dish;
        }
        ItemStack from = made.get(now);
        ItemStack to = made.get(vessel);
        if (from == null || to == null) {
            return dish;
        }
        for (var entry : from.getComponentsPatch().entrySet()) {
            if (to.getComponentsPatch().get(entry.getKey()) == null) {
                restore(dish, entry.getKey());
            }
        }
        dish.applyComponents(to.getComponentsPatch());
        return dish;
    }

    /** Whether serving the dish in the vessel makes another dish than the one it is now ({@link #serve}). */
    public static boolean changes(Level level, ItemStack dish, Item vessel) {
        Map<Item, ItemStack> made = known(level).dishes().get(dish.getItem());
        Item now = servedIn(dish);
        return made != null && made.size() > 1 && now != null && vessel != null && now != vessel && made.containsKey(vessel);
    }

    private static <T> void restore(ItemStack stack, DataComponentType<T> type) {
        T value = stack.getItem().components().get(type);
        if (value == null) {
            stack.remove(type);
        } else {
            stack.set(type, value);
        }
    }
}
