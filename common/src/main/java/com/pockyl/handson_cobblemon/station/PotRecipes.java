package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonRecipeTypes;
import com.cobblemon.mod.common.item.crafting.CookingPotRecipe;
import com.cobblemon.mod.common.item.crafting.CookingPotRecipeBase;
import com.cobblemon.mod.common.item.crafting.CookingPotShapelessRecipe;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/**
 * Cobblemon's campfire pot recipes, read from the live recipe manager, and how the things in a pot are laid in its 3 x 3 grid
 * for one of them. The pot at the station is a bag: things go into the broth in any order, as into a real pot, and the grid is
 * laid the way Cobblemon's own screen would have the player lay it (a cake's milk on the top row, a candy's berries in the
 * corners, six beetroots in six cells). Nothing here changes a recipe: the result is still found by Cobblemon's own lookup.
 */
public final class PotRecipes {
    public static final int CELLS = 9;
    private static final int WIDTH = 3;

    private PotRecipes() {
    }

    /**
     * One recipe as the grid takes it: an ingredient per cell of the grid in Cobblemon's order, empty where it needs none.
     * {@code leftOut}: the vessels of a dish served in some ({@link PotVessels}), left out of the cells; null for any other dish.
     */
    public record Recipe(ResourceLocation id, CookingPotRecipeBase recipe, Ingredient[] cells, boolean shaped, PotVessels.Served leftOut) {
    }

    /** What the grid is laid to: the recipe, the stack of every cell, and how many times the pot will make it. */
    public record Layout(Recipe recipe, ItemStack[] grid, int sets) {
    }

    /**
     * Every pot recipe, shaped first and then shapeless, each in the manager's order: the order Cobblemon looks them up in. A dish
     * served in a vessel has it left out of its cells: the grid is laid without it.
     */
    public static List<Recipe> all(Level level) {
        RecipeManager manager = level.getRecipeManager();
        List<Recipe> found = new ArrayList<>();
        for (RecipeHolder<CookingPotRecipe> holder : manager.getAllRecipesFor(CobblemonRecipeTypes.INSTANCE.getCOOKING_POT_COOKING())) {
            ShapedRecipePattern pattern = holder.value().getPattern();
            if (pattern.width() > WIDTH || pattern.height() > WIDTH) {
                continue;
            }
            Ingredient[] cells = empty();
            for (int row = 0; row < pattern.height(); row++) {
                for (int column = 0; column < pattern.width(); column++) {
                    cells[row * WIDTH + column] = pattern.ingredients().get(row * pattern.width() + column);
                }
            }
            found.add(new Recipe(holder.id(), holder.value(), cells, true, null));
        }
        for (RecipeHolder<CookingPotShapelessRecipe> holder : manager.getAllRecipesFor(CobblemonRecipeTypes.INSTANCE.getCOOKING_POT_SHAPELESS())) {
            PotVessels.Served leftOut = PotVessels.servedOf(level, holder.id());
            List<Ingredient> ingredients = leftOut == null ? holder.value().getIngredients()
                    : ((RecipeHolder<?>) PotVessels.withoutVessel(level, holder)).value().getIngredients();
            if (ingredients.size() > CELLS) {
                continue;
            }
            Ingredient[] cells = empty();
            for (int i = 0; i < ingredients.size(); i++) {
                cells[i] = ingredients.get(i);
            }
            found.add(new Recipe(holder.id(), holder.value(), cells, false, leftOut));
        }
        return found;
    }

    private static Ingredient[] empty() {
        Ingredient[] cells = new Ingredient[CELLS];
        Arrays.fill(cells, Ingredient.EMPTY);
        return cells;
    }

    /** What the pot makes of the grid, with or without the dish's vessel in it; empty for nothing. */
    public static Optional<RecipeHolder<? extends CookingPotRecipeBase>> made(List<ItemStack> grid, Level level) {
        return PotVessels.made(level, grid).map(PotVessels.Cooked::holder);
    }

    /** How many times the pot makes what the grid holds as it lies: every batch takes one from each cell. 0 for nothing. */
    public static int sets(List<ItemStack> grid, Level level) {
        if (made(grid, level).isEmpty()) {
            return 0;
        }
        int sets = Integer.MAX_VALUE;
        for (ItemStack stack : grid) {
            if (!stack.isEmpty()) {
                sets = Math.min(sets, stack.getCount());
            }
        }
        return sets == Integer.MAX_VALUE ? 0 : sets;
    }

    /** The things in the grid by kind: one stack per kind, its count the whole amount. */
    public static List<ItemStack> kinds(List<ItemStack> grid) {
        List<ItemStack> kinds = new ArrayList<>();
        for (ItemStack stack : grid) {
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack same = null;
            for (ItemStack kind : kinds) {
                if (ItemStack.isSameItemSameComponents(kind, stack)) {
                    same = kind;
                    break;
                }
            }
            if (same != null) {
                same.grow(stack.getCount());
            } else {
                kinds.add(stack.copy());
            }
        }
        return kinds;
    }

    /**
     * How the things of the grid are best laid: the recipe the player picked in the book while they make it; else one they make
     * whole with nothing over, the one with most ingredients first; else the one they make most times, then with least over; last
     * the order Cobblemon looks recipes up in. Every kind must go into the recipe. Null when they make nothing.
     */
    public static Layout choose(List<ItemStack> grid, List<Recipe> recipes, Level level, ResourceLocation wanted) {
        List<ItemStack> kinds = kinds(grid);
        if (kinds.isEmpty() || kinds.size() > CELLS) {
            return null;
        }
        Layout best = null;
        int bestScore = Integer.MIN_VALUE;
        for (Recipe recipe : recipes) {
            Layout layout = lay(recipe, kinds, level);
            if (layout == null) {
                continue;
            }
            int over = over(layout, kinds);
            int filled = 0;
            for (Ingredient cell : recipe.cells()) {
                filled += cell.isEmpty() ? 0 : 1;
            }
            // Picked first, then whole and full, then most sets, then least over; the earlier recipe wins a tie.
            int score = (recipe.id().equals(wanted) ? 1 << 28 : 0) + (over == 0 ? (1 << 24) + (filled << 20) : 0)
                    + (Math.min(layout.sets(), 255) << 10) - Math.min(over, 1023);
            if (score > bestScore) {
                bestScore = score;
                best = layout;
            }
        }
        return best;
    }

    /** How many things stay over once the pot has made every set. */
    private static int over(Layout layout, List<ItemStack> kinds) {
        int total = 0;
        for (ItemStack kind : kinds) {
            total += kind.getCount();
        }
        int used = 0;
        for (ItemStack cell : layout.grid()) {
            used += cell.isEmpty() ? 0 : layout.sets();
        }
        return total - used;
    }

    /** The best way the kinds fill the recipe's cells (every kind used, most sets), checked with the recipe's own match; or null. */
    static Layout lay(Recipe recipe, List<ItemStack> kinds, Level level) {
        List<Integer> cells = new ArrayList<>();
        for (int i = 0; i < CELLS; i++) {
            if (!recipe.cells()[i].isEmpty()) {
                cells.add(i);
            }
        }
        if (cells.size() < kinds.size()) {
            return null;
        }
        int[][] fits = new int[cells.size()][];
        for (int c = 0; c < cells.size(); c++) {
            Ingredient ingredient = recipe.cells()[cells.get(c)];
            List<Integer> matching = new ArrayList<>();
            for (int k = 0; k < kinds.size(); k++) {
                if (ingredient.test(kinds.get(k))) {
                    matching.add(k);
                }
            }
            if (matching.isEmpty()) {
                return null;
            }
            fits[c] = matching.stream().mapToInt(Integer::intValue).toArray();
        }
        Search search = new Search(cells, fits, kinds);
        search.run(0);
        if (search.best == null) {
            return null;
        }
        ItemStack[] grid = target(cells, search.best, kinds);
        if (grid != null && !recipe.shaped()) {
            grid = greedyOrder(recipe, grid);
        }
        List<ItemStack> cooked = grid == null || recipe.leftOut() == null ? grid == null ? null : Arrays.asList(grid)
                : PotVessels.withVessel(Arrays.asList(grid), recipe.leftOut());
        if (cooked == null || !recipe.recipe().matches(CraftingInput.of(WIDTH, WIDTH, cooked), level)) {
            return null;
        }
        Optional<RecipeHolder<? extends CookingPotRecipeBase>> made = made(Arrays.asList(grid), level);
        // Dishes told apart only by their vessel (the sinister teas) are one soup without it: the cooked one stands for them all.
        if (made.isEmpty() || !made.get().id().equals(recipe.id())
                && (recipe.leftOut() == null || !PotVessels.oneSoup(level, made.get().id(), recipe.id()))) {
            return null;
        }
        return new Layout(recipe, grid, search.bestSets);
    }

    /**
     * Cobblemon matches a shapeless recipe greedily: each cell in turn takes the first ingredient left that it fits. The stacks
     * are put in an order in which that walk succeeds (a berry for "any berry" after the Oran Berry the recipe names); null when
     * no order does.
     */
    private static ItemStack[] greedyOrder(Recipe recipe, ItemStack[] grid) {
        List<ItemStack> stacks = new ArrayList<>();
        for (ItemStack stack : grid) {
            if (!stack.isEmpty()) {
                stacks.add(stack);
            }
        }
        List<Ingredient> ingredients = new ArrayList<>();
        for (Ingredient cell : recipe.cells()) {
            if (!cell.isEmpty()) {
                ingredients.add(cell);
            }
        }
        List<ItemStack> order = new ArrayList<>();
        if (!walk(stacks, ingredients, order)) {
            return null;
        }
        ItemStack[] ordered = new ItemStack[CELLS];
        Arrays.fill(ordered, ItemStack.EMPTY);
        for (int i = 0; i < order.size(); i++) {
            ordered[i] = order.get(i);
        }
        return ordered;
    }

    private static boolean walk(List<ItemStack> left, List<Ingredient> ingredients, List<ItemStack> order) {
        if (left.isEmpty()) {
            return ingredients.isEmpty();
        }
        for (int i = 0; i < left.size(); i++) {
            ItemStack stack = left.get(i);
            boolean tried = false;
            for (int k = 0; k < i && !tried; k++) {
                tried = ItemStack.isSameItemSameComponents(left.get(k), stack);
            }
            if (tried) {
                continue;
            }
            int first = -1;
            for (int j = 0; j < ingredients.size() && first < 0; j++) {
                first = ingredients.get(j).test(stack) ? j : -1;
            }
            if (first < 0) {
                continue;
            }
            List<ItemStack> nextLeft = new ArrayList<>(left);
            nextLeft.remove(i);
            List<Ingredient> nextIngredients = new ArrayList<>(ingredients);
            nextIngredients.remove(first);
            order.add(stack);
            if (walk(nextLeft, nextIngredients, order)) {
                return true;
            }
            order.remove(order.size() - 1);
        }
        return false;
    }

    /**
     * The stacks of the cells: each kind shared evenly among its cells, the cells first in the grid's order taking one more of
     * what does not share evenly. Null when a cell would hold more than a stack.
     */
    private static ItemStack[] target(List<Integer> cells, int[] assigned, List<ItemStack> kinds) {
        ItemStack[] grid = new ItemStack[CELLS];
        Arrays.fill(grid, ItemStack.EMPTY);
        for (int k = 0; k < kinds.size(); k++) {
            int count = 0;
            for (int kind : assigned) {
                count += kind == k ? 1 : 0;
            }
            int total = kinds.get(k).getCount();
            int base = total / count;
            int extra = total % count;
            for (int c = 0; c < cells.size(); c++) {
                if (assigned[c] != k) {
                    continue;
                }
                int amount = base + (extra-- > 0 ? 1 : 0);
                if (amount > kinds.get(k).getMaxStackSize()) {
                    return null;
                }
                grid[cells.get(c)] = kinds.get(k).copyWithCount(amount);
            }
        }
        return grid;
    }

    /** Every way of giving each cell a kind that fits it, keeping the one with most sets. */
    private static final class Search {
        private final List<Integer> cells;
        private final int[][] fits;
        private final List<ItemStack> kinds;
        private final int[] assigned;
        private final int[] uses;
        private int[] best;
        private int bestSets;
        /** Ways left to try: a bag of many kinds that fit many cells stops at the best found so far. */
        private int budget = 20000;

        Search(List<Integer> cells, int[][] fits, List<ItemStack> kinds) {
            this.cells = cells;
            this.fits = fits;
            this.kinds = kinds;
            this.assigned = new int[cells.size()];
            this.uses = new int[kinds.size()];
        }

        void run(int at) {
            if (--budget < 0) {
                return;
            }
            if (at == cells.size()) {
                int sets = Integer.MAX_VALUE;
                for (int k = 0; k < kinds.size(); k++) {
                    if (uses[k] == 0) {
                        return;
                    }
                    sets = Math.min(sets, kinds.get(k).getCount() / uses[k]);
                }
                if (sets >= 1 && sets > bestSets) {
                    bestSets = sets;
                    best = assigned.clone();
                }
                return;
            }
            // Cells left must still reach every kind not used yet.
            int unused = 0;
            for (int use : uses) {
                unused += use == 0 ? 1 : 0;
            }
            if (unused > cells.size() - at) {
                return;
            }
            for (int kind : fits[at]) {
                if ((uses[kind] + 1) > kinds.get(kind).getCount()) {
                    continue;
                }
                assigned[at] = kind;
                uses[kind]++;
                run(at + 1);
                uses[kind]--;
            }
        }
    }
}
