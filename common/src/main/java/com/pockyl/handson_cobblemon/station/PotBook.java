package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.cobblemon.mod.common.item.crafting.CookingPotBookCategory;
import com.cobblemon.mod.common.item.crafting.CookingPotRecipeBase;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.RecipeHolder;

import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.client.book.BookPage;
import com.pockyl.diegesis.api.client.book.BookPageDrawer;
import com.pockyl.diegesis.api.client.book.BookSource;
import com.pockyl.diegesis.api.client.book.BookTab;
import com.pockyl.diegesis.api.client.book.PageCanvas;

import java.util.ArrayList;
import java.util.List;

/**
 * The campfire pot's recipe book, as Hands-On Delight's pot has one: every recipe of Cobblemon's pot, its ingredients in the grid
 * as Cobblemon's screen shows them; at the page's foot what it is served in (a dish cooked without its vessel, as Delight's book
 * shows its container) and the seasonings it takes. Picking a page lays it in with Cobblemon's own
 * recipe placement. A recipe the player has not unlocked yet (Cobblemon's own test: the player's recipe book) is a black shape on
 * the list, and its page shows that shape over nine question marks: nothing of what goes in, and picking it lays nothing.
 */
final class PotBook implements BookSource {
    /** How many of a recipe's seasonings its page shows at the foot. */
    private static final int FOOT = 4;
    /** The page of a recipe not known yet, laid out as the book's own recipe page: the dish's place, the rule, a grid of wells. */
    private static final float DISH_SIZE = 16.0F;
    private static final float DISH_Y = 2.0F;
    private static final float RULE_Y = 21.0F;
    private static final float GRID_Y = 26.0F;
    private static final int PITCH = 18;
    private static final int WELL_SIZE = 17;
    private static final int WELL = 0x1E5A3C18;
    private static final int RULE = 0x405A3C18;
    private static final int SHAPE = 0xFF000000;
    private static final int FAINT = 0xFF9A8466;
    private static final Component UNKNOWN = Component.literal("?");
    private static final BookPageDrawer UNKNOWN_PAGE = PotBook::drawUnknown;

    private final List<BookPage> pages;
    private final List<BookTab> tabs;

    PotBook(StationView view) {
        List<BookPage> found = new ArrayList<>();
        ItemStack[] icons = new ItemStack[CookingPotBookCategory.values().length];
        // A dish cooked without its vessel shows it at the page's foot, not in the grid: the book does not lay one either.
        for (PotRecipes.Recipe recipe : PotRecipes.all(view.level())) {
            CookingPotRecipeBase base = recipe.recipe();
            ItemStack result = base.getResultItem(view.level().registryAccess());
            if (result.isEmpty()) {
                continue;
            }
            List<Ingredient> ingredients = new ArrayList<>(List.of(recipe.cells()));
            while (!ingredients.isEmpty() && ingredients.get(ingredients.size() - 1).isEmpty()) {
                ingredients.remove(ingredients.size() - 1);
            }
            List<ItemStack> foot = new ArrayList<>();
            if (recipe.leftOut() != null) {
                // As Delight's book: what the dish is served in stands at the page's foot, not among what goes in.
                foot.add(new ItemStack(recipe.leftOut().vessel()));
            }
            BuiltInRegistries.ITEM.getTag(base.getSeasoningTag()).ifPresent(tag -> {
                for (Holder<Item> item : tag) {
                    if (foot.size() < FOOT) {
                        foot.add(new ItemStack(item));
                    }
                }
            });
            CookingPotBookCategory category = base.category();
            if (icons[category.ordinal()] == null) {
                icons[category.ordinal()] = result.copy();
            }
            found.add(new BookPage(recipe.id(), result, ingredients, foot, null, category.getSerializedName(), base.getGroup()));
        }
        pages = List.copyOf(found);
        List<BookTab> made = new ArrayList<>();
        ItemStack pot = potItem(view);
        made.add(BookTab.all(pot, Component.translatable("handson_cobblemon.station.campfire_pot.tab.all")));
        for (CookingPotBookCategory category : CookingPotBookCategory.values()) {
            if (icons[category.ordinal()] != null) {
                String name = category.getSerializedName();
                made.add(new BookTab(name, icons[category.ordinal()],
                        Component.translatable("handson_cobblemon.station.campfire_pot.tab." + name)));
            }
        }
        tabs = List.copyOf(made);
    }

    private static ItemStack potItem(StationView view) {
        CampfireBlockEntity pot = CampfirePots.at(view.level(), view.pos());
        if (pot != null && !pot.getPotItem().isEmpty()) {
            return pot.getPotItem().copyWithCount(1);
        }
        return new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot_red")));
    }

    @Override
    public List<BookPage> pages(StationView view) {
        return pages;
    }

    @Override
    public List<ItemStack> inStation(StationView view) {
        PotBehavior behavior = PotBehavior.worked();
        return behavior == null ? List.of() : behavior.inPot();
    }

    @Override
    public void picked(StationView view, BookPage page, boolean shift) {
        if (page.key() instanceof ResourceLocation id) {
            PotBehavior.picked(view, id, shift);
        }
    }

    @Override
    public Object current(StationView view) {
        RecipeHolder<? extends CookingPotRecipeBase> active = PotBehavior.activeRecipe(view);
        return active == null ? null : active.id();
    }

    @Override
    public List<BookTab> tabs(StationView view) {
        return tabs;
    }

    @Override
    public String memory() {
        return "handson_cobblemon:campfire_pot";
    }

    /** Open beside the pot when the station opens, as Delight's pot book is. */
    @Override
    public boolean openByDefault() {
        return true;
    }

    @Override
    public boolean hasFilter() {
        return true;
    }

    @Override
    public ItemStack filterIcon() {
        return tabs.get(0).icon();
    }

    @Override
    public boolean known(BookPage page) {
        return !(page.key() instanceof ResourceLocation id) || knows(id);
    }

    /** A recipe not known yet gets a page of its own: drawn by the source, so a click on it lays nothing either. */
    @Override
    public BookPageDrawer drawer(BookPage page) {
        return known(page) ? null : UNKNOWN_PAGE;
    }

    /** Whether the player has unlocked the recipe: the test Cobblemon's own recipe book makes (the player's recipe book). */
    static boolean knows(ResourceLocation recipe) {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.player == null || minecraft.player.getRecipeBook().contains(recipe);
    }

    /** The dish as a black shape, and nine wells with a question mark in each, as many as any recipe of the pot could need. */
    private static void drawUnknown(PageCanvas canvas, BookPage page) {
        float middle = canvas.middle();
        canvas.silhouette(page.result(), middle - DISH_SIZE / 2.0F, DISH_Y, DISH_SIZE, SHAPE);
        float wide = 3 * PITCH - (PITCH - WELL_SIZE);
        canvas.rect(middle - wide / 2.0F, RULE_Y, wide, 0.6F, RULE, 0);
        float mark = canvas.measure(UNKNOWN, 1.0F);
        for (int i = 0; i < 9; i++) {
            float x = middle - wide / 2.0F + i % 3 * PITCH;
            float y = GRID_Y + i / 3 * PITCH;
            canvas.rect(x, y, WELL_SIZE, WELL_SIZE, WELL, 1);
            canvas.text(UNKNOWN.copy().withStyle(style -> style.withColor(FAINT & 0xFFFFFF)), x + (WELL_SIZE - mark) / 2.0F + 0.5F,
                    y + 5.0F, 1.0F);
        }
    }
}
