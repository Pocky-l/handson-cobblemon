package com.pockyl.handson_cobblemon.gametest;

import com.cobblemon.mod.common.block.campfirepot.CampfireBlock;
import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import com.cobblemon.mod.common.block.campfirepot.CookingPotResultSlot;
import com.cobblemon.mod.common.block.campfirepot.SeasoningSlot;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.cobblemon.mod.common.block.tmmachine.TMMachineMenu;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotClicks;
import com.pockyl.handson_cobblemon.station.PotRecipes;
import com.pockyl.handson_cobblemon.station.PotScoop;
import com.pockyl.handson_cobblemon.station.PotVessels;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The stations drive Cobblemon's menus by slot numbers and by the menu's registry name: these fail when a Cobblemon update
 * moves them, before a player meets a pot whose grid puts things into the wrong places.
 */
@GameTestHolder(HandsOnCobblemon.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StationGameTests {
    private StationGameTests() {
    }

    /** The campfire pot's menu: result 0, the grid 1 to 9, the seasonings 10 to 12, then the player's inventory. */
    @GameTest(template = "empty")
    public static void campfirePotMenuKeepsItsSlots(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CookingPotMenu menu = new CookingPotMenu(0, player.getInventory());
        ResourceLocation type = BuiltInRegistries.MENU.getKey(menu.getType());
        // The station accepts both names: Cobblemon 1.8 registers it in the minecraft namespace.
        helper.assertTrue(type != null && type.getPath().equals("cooking_pot_menu")
                && (type.getNamespace().equals("cobblemon") || type.getNamespace().equals("minecraft")),
                "the cooking menu is registered as " + type);
        helper.assertTrue(menu.slots.get(0) instanceof CookingPotResultSlot, "slot 0 is no result slot");
        for (int i = 1; i <= 9; i++) {
            Slot slot = menu.slots.get(i);
            helper.assertTrue(!(slot instanceof SeasoningSlot) && !(slot instanceof CookingPotResultSlot)
                    && !(slot.container instanceof Inventory), "slot " + i + " is not in the grid");
        }
        for (int i = 10; i <= 12; i++) {
            helper.assertTrue(menu.slots.get(i) instanceof SeasoningSlot, "slot " + i + " is no seasoning slot");
        }
        helper.assertTrue(menu.slots.get(13).container instanceof Inventory, "the inventory does not start at 13");
        helper.assertTrue(menu.getContainerData().getCount() > CampfireBlockEntity.IS_LID_OPEN_INDEX, "the menu does not carry the lid");
        helper.succeed();
    }

    /** The TM Machine's menu: the inventory 0 to 35, then the result 36, the blank disc 37 and three ingredients 38 to 40. */
    @GameTest(template = "empty")
    public static void tmMachineMenuKeepsItsSlots(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        TMMachineMenu menu = new TMMachineMenu(0, player.getInventory());
        ResourceLocation type = BuiltInRegistries.MENU.getKey(menu.getType());
        helper.assertTrue(type != null && type.getPath().equals("tm_machine_menu")
                && (type.getNamespace().equals("cobblemon") || type.getNamespace().equals("minecraft")),
                "the TM Machine menu is registered as " + type);
        for (int i = 0; i < 36; i++) {
            helper.assertTrue(menu.slots.get(i).container instanceof Inventory, "slot " + i + " is not the inventory");
        }
        helper.assertTrue(menu.slots.get(36) instanceof TMMachineMenu.TMResultSlot && menu.slots.get(36).getContainerSlot() == 0,
                "slot 36 is no result slot");
        helper.assertTrue(menu.slots.get(37) instanceof TMMachineMenu.BlankTMSlot && menu.slots.get(37).getContainerSlot() == 1,
                "slot 37 is no blank disc slot");
        for (int i = 38; i <= 40; i++) {
            Slot slot = menu.slots.get(i);
            helper.assertTrue(!(slot.container instanceof Inventory) && slot.getContainerSlot() == i - 36,
                    "slot " + i + " is not ingredient " + (i - 38));
        }
        helper.assertTrue(menu.slots.size() == 41, "the menu has " + menu.slots.size() + " slots");
        helper.succeed();
    }

    /**
     * Every pot recipe of Cobblemon, its things thrown into the pot in a heap (each kind in as few cells as it fits, from the
     * last cell backwards): the station's planner picks that recipe, and its clicks, made on a real menu, lay a grid that
     * Cobblemon's own lookup cooks into it, with nothing lost and nothing left on the cursor. Dishes served in a vessel have
     * their own test ({@link #everyVesselDishLaysWithoutItsVessel}).
     */
    @GameTest(template = "empty")
    public static void everyPotRecipeLaysFromAHeap(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        List<PotRecipes.Recipe> recipes = PotRecipes.all(helper.getLevel());
        helper.assertTrue(recipes.size() > 50, "only " + recipes.size() + " pot recipes were found");
        List<String> failed = new ArrayList<>();
        for (PotRecipes.Recipe recipe : recipes) {
            String problem = recipe.leftOut() != null ? null : layFromHeap(helper, player, recipe, recipes);
            if (problem != null) {
                failed.add(recipe.id() + ": " + problem);
            }
        }
        helper.assertTrue(failed.isEmpty(), failed.size() + " of " + recipes.size() + " recipes do not lay: " + failed);
        helper.succeed();
    }

    private static String layFromHeap(GameTestHelper helper, Player player, PotRecipes.Recipe recipe, List<PotRecipes.Recipe> recipes) {
        List<ItemStack> wanted = new ArrayList<>();
        for (Ingredient cell : recipe.cells()) {
            if (!cell.isEmpty()) {
                ItemStack[] items = cell.getItems();
                if (items.length == 0) {
                    return null;
                }
                wanted.add(items[0].copyWithCount(1));
            }
        }
        List<ItemStack> kinds = PotRecipes.kinds(wanted);
        boolean single = kinds.stream().anyMatch(kind -> kind.getMaxStackSize() < 2);
        ItemStack[] heap = new ItemStack[PotRecipes.CELLS];
        Arrays.fill(heap, ItemStack.EMPTY);
        int cell = PotRecipes.CELLS - 1;
        for (ItemStack kind : kinds) {
            int left = kind.getCount() * (single ? 1 : 2);
            while (left > 0) {
                if (cell < 0) {
                    return "the heap does not fit the grid";
                }
                int count = Math.min(left, kind.getMaxStackSize());
                heap[cell--] = kind.copyWithCount(count);
                left -= count;
            }
        }
        PotRecipes.Layout layout = PotRecipes.choose(Arrays.asList(heap), recipes, helper.getLevel(), recipe.id());
        if (layout == null || !layout.recipe().id().equals(recipe.id())) {
            return "chose " + (layout == null ? "nothing" : layout.recipe().id());
        }
        List<PotClicks.Click> clicks = PotClicks.lay(heap, layout.grid());
        if (clicks == null) {
            return "no clicks lay it";
        }
        CookingPotMenu menu = new CookingPotMenu(0, player.getInventory());
        for (int i = 0; i < PotRecipes.CELLS; i++) {
            menu.slots.get(i + 1).set(heap[i].copy());
        }
        for (PotClicks.Click click : clicks) {
            menu.clicked(click.menuSlot(), click.button(), ClickType.PICKUP, player);
        }
        List<ItemStack> grid = new ArrayList<>();
        for (int i = 0; i < PotRecipes.CELLS; i++) {
            grid.add(menu.slots.get(i + 1).getItem().copy());
        }
        if (!menu.getCarried().isEmpty()) {
            return "the cursor keeps " + menu.getCarried();
        }
        for (int i = 0; i < PotRecipes.CELLS; i++) {
            if (!ItemStack.matches(grid.get(i), layout.grid()[i])) {
                return "cell " + i + " holds " + grid.get(i) + " instead of " + layout.grid()[i];
            }
        }
        var made = PotRecipes.made(grid, helper.getLevel());
        if (made.isEmpty() || !made.get().id().equals(recipe.id())) {
            return "the laid grid makes " + made.map(found -> found.id().toString()).orElse("nothing");
        }
        if (PotRecipes.sets(grid, helper.getLevel()) != (single ? 1 : 2)) {
            return "the laid grid makes " + PotRecipes.sets(grid, helper.getLevel()) + " sets";
        }
        return null;
    }

    /** The book lays a dish in with Cobblemon's own placement: a cake, its milk on the top row as Cobblemon's screen has it. */
    @GameTest(template = "empty")
    public static void potBookLaysACake(GameTestHelper helper) {
        // A fake player: a mock one joins the server and Cobblemon's join messages fail without a client.
        ServerPlayer player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(Items.MILK_BUCKET));
        player.getInventory().add(new ItemStack(Items.MILK_BUCKET));
        player.getInventory().add(new ItemStack(Items.MILK_BUCKET));
        player.getInventory().add(new ItemStack(Items.SUGAR, 2));
        player.getInventory().add(new ItemStack(Items.EGG));
        player.getInventory().add(new ItemStack(Items.WHEAT, 3));
        var cake = helper.getLevel().getRecipeManager()
                .byKey(ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot/cake_in_campfire_pot")).orElse(null);
        helper.assertTrue(cake != null, "Cobblemon has no pot cake");
        player.awardRecipes(List.of(cake));
        CookingPotMenu menu = new CookingPotMenu(0, player.getInventory());
        player.containerMenu = menu;
        menu.handlePlacement(false, cake, player);
        List<ItemStack> grid = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            grid.add(menu.slots.get(i).getItem().copy());
        }
        helper.assertTrue(grid.get(0).is(Items.MILK_BUCKET) && grid.get(4).is(Items.EGG), "the cake was laid as " + grid);
        var made = PotRecipes.made(grid, helper.getLevel());
        helper.assertTrue(made.isPresent() && made.get().id().equals(cake.id()), "the laid cake makes " + made);
        helper.succeed();
    }

    /**
     * A stew laid without its bowl ({@code PotVessels}): Cobblemon's pot cooks it as if one lay there, the stew waits owing its
     * bowl, a hopper cannot pull it out, a player without a bowl cannot take it, one with a bowl takes it and loses the bowl.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void stewCooksWithoutItsBowl(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(Items.RED_MUSHROOM));
        campfire.setItem(2, new ItemStack(Items.BROWN_MUSHROOM));
        helper.runAfterDelay(CampfireBlockEntity.COOKING_TOTAL_TIME / CampfireBlockEntity.COOKING_PROGRESS_PER_TICK + 10, () -> {
            ItemStack result = campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
            helper.assertTrue(result.is(Items.MUSHROOM_STEW), "the pot made " + result + " of two mushrooms");
            helper.assertTrue(campfire.getItem(1).isEmpty() && campfire.getItem(2).isEmpty(), "the mushrooms were not used");
            helper.assertTrue(((OwedVessels) (Object) campfire).handson_cobblemon$owed() == 1, "the stew does not owe its bowl");
            helper.assertFalse(campfire.canTakeItemThroughFace(0, result, Direction.DOWN), "a hopper may take the stew");
            ServerPlayer player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
            player.getInventory().clearContent();
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            helper.assertTrue(menu != null, "the campfire opens no menu");
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            helper.assertTrue(campfire.getItem(0).is(Items.MUSHROOM_STEW) && !player.getInventory().contains(new ItemStack(Items.MUSHROOM_STEW)),
                    "the stew was taken without a bowl");
            player.getInventory().add(new ItemStack(Items.BOWL, 2));
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            helper.assertTrue(campfire.getItem(0).isEmpty() && player.getInventory().contains(new ItemStack(Items.MUSHROOM_STEW)),
                    "the stew was not taken with a bowl in the inventory");
            helper.assertTrue(player.getInventory().countItem(Items.BOWL) == 1, "taking the stew cost "
                    + (2 - player.getInventory().countItem(Items.BOWL)) + " bowls");
            helper.assertTrue(((OwedVessels) (Object) campfire).handson_cobblemon$owed() == 0, "the stew still owes its bowl");
            player.getInventory().clearContent();
            player.containerMenu = player.inventoryMenu;
            helper.succeed();
        });
    }

    /** A bowl laid in by hand still cooks as in Cobblemon: the stew owes nothing and a hopper may take it. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void stewWithItsBowlOwesNothing(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(Items.RED_MUSHROOM));
        campfire.setItem(2, new ItemStack(Items.BROWN_MUSHROOM));
        campfire.setItem(3, new ItemStack(Items.BOWL));
        helper.runAfterDelay(CampfireBlockEntity.COOKING_TOTAL_TIME / CampfireBlockEntity.COOKING_PROGRESS_PER_TICK + 10, () -> {
            ItemStack result = campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
            helper.assertTrue(result.is(Items.MUSHROOM_STEW), "the pot made " + result);
            helper.assertTrue(campfire.getItem(3).isEmpty(), "the bowl was not used");
            helper.assertTrue(((OwedVessels) (Object) campfire).handson_cobblemon$owed() == 0, "a stew made with its bowl owes one");
            helper.assertTrue(campfire.canTakeItemThroughFace(0, result, Direction.DOWN), "a hopper may not take a paid stew");
            helper.succeed();
        });
    }

    /** Breaking a pot whose stew owes its bowl spills the stew: no bowls out of nothing. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void owedStewSpillsWhenBroken(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(Items.RED_MUSHROOM));
        campfire.setItem(2, new ItemStack(Items.BROWN_MUSHROOM));
        helper.runAfterDelay(CampfireBlockEntity.COOKING_TOTAL_TIME / CampfireBlockEntity.COOKING_PROGRESS_PER_TICK + 10, () -> {
            helper.assertTrue(campfire.getItem(0).is(Items.MUSHROOM_STEW), "nothing cooked");
            helper.destroyBlock(at);
            helper.assertItemEntityNotPresent(Items.MUSHROOM_STEW, at, 3.0);
            helper.succeed();
        });
    }

    /**
     * The book lays a stew without a bowl in the inventory and puts none into the grid; the station's planner lays two mushrooms
     * for it. Every dish served in something is cooked without it (bottles, cups); honey is an ingredient, not a vessel.
     */
    @GameTest(template = "empty")
    public static void stewIsLaidWithoutItsBowl(GameTestHelper helper) {
        var level = helper.getLevel();
        ResourceLocation stewId = ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot/mushroom_stew_in_campfire_pot");
        helper.assertTrue(PotVessels.vesselOf(level, stewId) == Items.BOWL, "the stew is not cooked without its bowl");
        List<String> wrong = new ArrayList<>();
        for (String[] dish : new String[][]{{"sinister_tea", "minecraft:bowl"}, {"antidote_in_campfire_pot", "minecraft:glass_bottle"},
                {"x_attack", "minecraft:glass_bottle"}, {"medicinal_brew_in_campfire_pot", "minecraft:glass_bottle"},
                {"sinister_tea_with_masterpiece_teacup", "cobblemon:masterpiece_teacup"}, {"vivichoke_dip", "minecraft:bowl"},
                {"revive", null}, {"poke_bait", null}, {"poke_snack", null}}) {
            Item vessel = PotVessels.vesselOf(level, ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot/" + dish[0]));
            Item wanted = dish[1] == null ? null : item(dish[1]);
            if (vessel != wanted) {
                wrong.add(dish[0] + " is served in " + vessel);
            }
        }
        helper.assertTrue(wrong.isEmpty(), String.join(", ", wrong));
        List<PotRecipes.Recipe> recipes = PotRecipes.all(level);
        List<ItemStack> heap = new ArrayList<>(List.of(new ItemStack(Items.RED_MUSHROOM), new ItemStack(Items.BROWN_MUSHROOM)));
        while (heap.size() < 9) {
            heap.add(ItemStack.EMPTY);
        }
        PotRecipes.Layout layout = PotRecipes.choose(heap, recipes, level, null);
        helper.assertTrue(layout != null && layout.recipe().id().equals(stewId), "two mushrooms are laid for " + layout);
        helper.assertTrue(PotVessels.servedFor(level, heap) != null, "two mushrooms cook without owing a bowl");
        helper.assertTrue(PotRecipes.made(heap, level).map(found -> found.id().equals(stewId)).orElse(false),
                "two mushrooms make no stew without a bowl");
        ServerPlayer player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(level);
        player.getInventory().clearContent();
        player.getInventory().add(new ItemStack(Items.RED_MUSHROOM));
        player.getInventory().add(new ItemStack(Items.BROWN_MUSHROOM));
        var stew = level.getRecipeManager().byKey(stewId).orElse(null);
        helper.assertTrue(stew != null, "Cobblemon has no pot stew");
        player.awardRecipes(List.of(stew));
        CookingPotMenu menu = new CookingPotMenu(0, player.getInventory());
        player.containerMenu = menu;
        menu.handlePlacement(false, stew, player);
        List<ItemStack> grid = new ArrayList<>();
        for (int i = 1; i <= 9; i++) {
            grid.add(menu.slots.get(i).getItem().copy());
        }
        long things = grid.stream().filter(stack -> !stack.isEmpty()).count();
        helper.assertTrue(things == 2 && grid.stream().noneMatch(stack -> stack.is(Items.BOWL)), "the book laid " + grid);
        player.getInventory().clearContent();
        player.containerMenu = player.inventoryMenu;
        helper.succeed();
    }

    /**
     * Every dish served in something lays from its ingredients alone, as the station lays it, and that grid cooks it (the
     * teas: the one soup that stands for all three cups).
     */
    @GameTest(template = "empty")
    public static void everyVesselDishLaysWithoutItsVessel(GameTestHelper helper) {
        var level = helper.getLevel();
        List<PotRecipes.Recipe> recipes = PotRecipes.all(level);
        List<String> failed = new ArrayList<>();
        int served = 0;
        for (PotRecipes.Recipe recipe : recipes) {
            if (recipe.leftOut() == null) {
                continue;
            }
            served++;
            List<ItemStack> heap = new ArrayList<>();
            for (Ingredient cell : recipe.cells()) {
                if (!cell.isEmpty() && cell.getItems().length > 0) {
                    heap.add(cell.getItems()[0].copyWithCount(1));
                }
            }
            while (heap.size() < PotRecipes.CELLS) {
                heap.add(ItemStack.EMPTY);
            }
            PotRecipes.Layout layout = PotRecipes.choose(heap, recipes, level, recipe.id());
            if (layout == null) {
                failed.add(recipe.id() + ": nothing laid");
                continue;
            }
            List<ItemStack> grid = Arrays.asList(layout.grid()).subList(0, PotClicks.GRID);
            var made = PotRecipes.made(grid, level);
            if (made.isEmpty() || !made.get().id().equals(recipe.id()) && !PotVessels.oneSoup(level, made.get().id(), recipe.id())) {
                failed.add(recipe.id() + ": the grid makes " + made.map(found -> found.id().toString()).orElse("nothing"));
            }
            if (grid.stream().anyMatch(stack -> stack.is(recipe.leftOut().vessel()))) {
                failed.add(recipe.id() + ": laid with its vessel");
            }
        }
        helper.assertTrue(served >= 30, "only " + served + " dishes are served in something");
        helper.assertTrue(failed.isEmpty(), failed.size() + " do not lay: " + failed);
        helper.succeed();
    }

    /**
     * One bottle makes four X Attacks in Cobblemon's pot; cooked without it, each of the four is a serving that takes a bottle when
     * it is taken out. A shift-click takes as many as there are bottles for, a click as well, none without a bottle; a hopper none.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void xItemsAreServedOneBottleEach(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(item("cobblemon:pep_up_flower")));
        campfire.setItem(2, new ItemStack(Items.BONE_MEAL));
        campfire.setItem(3, new ItemStack(item("cobblemon:liechi_berry")));
        helper.runAfterDelay(cookingTicks(), () -> {
            Item xAttack = item("cobblemon:x_attack");
            ItemStack result = campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
            helper.assertTrue(result.is(xAttack) && result.getCount() == 4, "the pot made " + result);
            helper.assertTrue(owed(campfire) == 4, "four X Attacks owe " + owed(campfire) + " bottles");
            helper.assertFalse(campfire.canTakeItemThroughFace(0, result, Direction.DOWN), "a hopper may take owing X Attacks");
            // One paid among owing ones: a pipe would take the whole slot after the check, so none goes.
            ((OwedVessels) (Object) campfire).handson_cobblemon$loadOwed(3, Items.GLASS_BOTTLE);
            helper.assertFalse(campfire.canTakeItemThroughFace(0, result, Direction.DOWN),
                    "a hopper may take X Attacks while three owe");
            ((OwedVessels) (Object) campfire).handson_cobblemon$loadOwed(4, Items.GLASS_BOTTLE);
            ServerPlayer player = cook(helper, at);
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE, 2));
            menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
            helper.assertTrue(player.getInventory().countItem(xAttack) == 2 && player.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                    "two bottles served " + player.getInventory().countItem(xAttack) + " X Attacks");
            helper.assertTrue(campfire.getItem(0).getCount() == 2 && owed(campfire) == 2, "the pot kept " + campfire.getItem(0));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertTrue(menu.getCarried().isEmpty() && campfire.getItem(0).getCount() == 2, "X Attacks were taken without a bottle");
            player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE, 3));
            menu.clicked(0, 0, ClickType.PICKUP, player);
            helper.assertTrue(menu.getCarried().is(xAttack) && menu.getCarried().getCount() == 2 && campfire.getItem(0).isEmpty(),
                    "a click took " + menu.getCarried() + " with three bottles");
            helper.assertTrue(player.getInventory().countItem(Items.GLASS_BOTTLE) == 1, "the click cost "
                    + (3 - player.getInventory().countItem(Items.GLASS_BOTTLE)) + " bottles");
            leave(player, menu);
            helper.succeed();
        });
    }

    /**
     * Every way out of the result slot, without a bottle, in survival and in creative (a creative player once took soup with no
     * bowl): the station's scoop, a click and a right-click, a shift-click, the number keys and the off-hand key, the drop key
     * and its whole-stack form, a double-click gathering, a hopper. Nothing leaves; with one bottle a creative scoop takes one
     * serving and the bottle.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void noServingLeavesWithoutItsVessel(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(item("cobblemon:pep_up_flower")));
        campfire.setItem(2, new ItemStack(Items.BONE_MEAL));
        campfire.setItem(3, new ItemStack(item("cobblemon:liechi_berry")));
        helper.runAfterDelay(cookingTicks(), () -> {
            Item xAttack = item("cobblemon:x_attack");
            helper.assertTrue(campfire.getItem(0).is(xAttack) && owed(campfire) == 4, "the pot made " + campfire.getItem(0)
                    + " owing " + owed(campfire));
            ServerPlayer player = cook(helper, at);
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            try {
                for (boolean creative : new boolean[]{false, true}) {
                    player.getAbilities().instabuild = creative;
                    String mode = creative ? "in creative" : "in survival";
                    PotScoop.onScoop(new PotScoop.Payload(false), player);
                    PotScoop.onScoop(new PotScoop.Payload(true), player);
                    menu.clicked(0, 0, ClickType.PICKUP, player);
                    menu.clicked(0, 1, ClickType.PICKUP, player);
                    menu.setCarried(ItemStack.EMPTY);
                    menu.clicked(0, 0, ClickType.QUICK_MOVE, player);
                    menu.clicked(0, 4, ClickType.SWAP, player);
                    menu.clicked(0, Inventory.SLOT_OFFHAND, ClickType.SWAP, player);
                    menu.clicked(0, 0, ClickType.THROW, player);
                    menu.clicked(0, 1, ClickType.THROW, player);
                    int empty = -1;
                    for (int i = 0; i < menu.slots.size() && empty < 0; i++) {
                        if (menu.slots.get(i).container instanceof Inventory && !menu.slots.get(i).hasItem()) {
                            empty = i;
                        }
                    }
                    menu.setCarried(new ItemStack(xAttack));
                    menu.clicked(empty, 0, ClickType.PICKUP_ALL, player);
                    helper.assertTrue(menu.getCarried().getCount() == 1, "a double-click gathered " + menu.getCarried() + " " + mode);
                    menu.setCarried(ItemStack.EMPTY);
                    helper.assertTrue(campfire.getItem(0).getCount() == 4 && owed(campfire) == 4, "without a bottle " + mode
                            + " the pot kept " + campfire.getItem(0) + " owing " + owed(campfire));
                    helper.assertTrue(player.getInventory().countItem(xAttack) == 0
                            && player.getInventory().getItem(Inventory.SLOT_OFFHAND).isEmpty(),
                            "an X Attack reached the inventory without a bottle " + mode);
                    helper.assertFalse(campfire.canTakeItemThroughFace(0, campfire.getItem(0), Direction.DOWN), "a hopper may take one");
                }
                player.getInventory().setItem(9, new ItemStack(Items.GLASS_BOTTLE));
                PotScoop.onScoop(new PotScoop.Payload(true), player);
                helper.assertTrue(player.getInventory().countItem(xAttack) == 1 && player.getInventory().countItem(Items.GLASS_BOTTLE) == 0,
                        "one bottle in creative served " + player.getInventory().countItem(xAttack) + " and left "
                                + player.getInventory().countItem(Items.GLASS_BOTTLE) + " bottles");
                helper.assertTrue(campfire.getItem(0).getCount() == 3 && owed(campfire) == 3, "the pot kept " + campfire.getItem(0));
            } finally {
                player.getAbilities().instabuild = false;
                leave(player, menu);
            }
            helper.succeed();
        });
    }

    /** A number key takes the result slot whole: what the player has no bottle for goes back into the pot, still owing. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aSwapGivesBackWhatItCannotPay(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(item("cobblemon:pep_up_flower")));
        campfire.setItem(2, new ItemStack(Items.BONE_MEAL));
        campfire.setItem(3, new ItemStack(item("cobblemon:liechi_berry")));
        helper.runAfterDelay(cookingTicks(), () -> {
            ServerPlayer player = cook(helper, at);
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            player.getInventory().setItem(20, new ItemStack(Items.GLASS_BOTTLE));
            menu.clicked(0, 4, ClickType.SWAP, player);
            ItemStack swapped = player.getInventory().getItem(4);
            helper.assertTrue(swapped.is(item("cobblemon:x_attack")) && swapped.getCount() == 1, "the swap took " + swapped);
            helper.assertTrue(campfire.getItem(0).getCount() == 3 && owed(campfire) == 3, "the pot kept " + campfire.getItem(0)
                    + " owing " + owed(campfire));
            helper.assertTrue(player.getInventory().countItem(Items.GLASS_BOTTLE) == 0, "the bottle was not taken");
            leave(player, menu);
            helper.succeed();
        });
    }

    /** A medicine cooks without its bottle and is scooped one serving at a time with a bottle from the inventory. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void medicineIsScoopedIntoABottle(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(item("cobblemon:pecha_berry"), 2));
        helper.runAfterDelay(cookingTicks() * 2, () -> {
            Item antidote = item("cobblemon:antidote");
            ItemStack result = campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
            helper.assertTrue(result.is(antidote) && owed(campfire) == result.getCount(), "the pot made " + result
                    + " owing " + owed(campfire));
            int made = result.getCount();
            ServerPlayer player = cook(helper, at);
            player.getInventory().add(new ItemStack(Items.GLASS_BOTTLE, 5));
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            PotScoop.onScoop(new PotScoop.Payload(false), player);
            helper.assertTrue(player.getInventory().countItem(antidote) == 1 && player.getInventory().countItem(Items.GLASS_BOTTLE) == 4,
                    "one scoop gave " + player.getInventory().countItem(antidote) + " for "
                            + (5 - player.getInventory().countItem(Items.GLASS_BOTTLE)) + " bottles");
            helper.assertTrue(campfire.getItem(0).getCount() == made - 1, "the pot holds " + campfire.getItem(0));
            leave(player, menu);
            helper.succeed();
        });
    }

    /**
     * Three teas cook from water alone (the cups are the vessels) and are scooped with what the player has: the Masterpiece
     * Teacup in hand makes Cobblemon's tea in that cup (its model, the cup back when drunk), the bowls the plain tea.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void teaIsServedInTheCupItIsScoopedWith(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(Items.WATER_BUCKET));
        helper.runAfterDelay(cookingTicks(), () -> {
            Item tea = item("cobblemon:sinister_tea");
            Item cup = item("cobblemon:masterpiece_teacup");
            ItemStack result = campfire.getItem(CampfireBlockEntity.RESULT_SLOT);
            helper.assertTrue(result.is(tea) && result.getCount() == 3 && owed(campfire) == 3, "the pot made " + result
                    + " owing " + owed(campfire));
            ServerPlayer player = cook(helper, at);
            player.getInventory().selected = 0;
            player.getInventory().setItem(0, new ItemStack(cup));
            player.getInventory().setItem(10, new ItemStack(Items.BOWL, 2));
            AbstractContainerMenu menu = campfire.createMenu(1, player.getInventory(), player);
            player.containerMenu = menu;
            PotScoop.onScoop(new PotScoop.Payload(true), player);
            helper.assertTrue(campfire.getItem(0).isEmpty(), "the pot still holds " + campfire.getItem(0));
            helper.assertTrue(player.getInventory().countItem(cup) == 0 && player.getInventory().countItem(Items.BOWL) == 0,
                    "the scoops left cups " + player.getInventory().countItem(cup) + ", bowls " + player.getInventory().countItem(Items.BOWL));
            int inCup = 0;
            int inBowl = 0;
            for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
                ItemStack stack = player.getInventory().getItem(i);
                if (stack.is(tea)) {
                    Item servedIn = PotVessels.servedIn(stack);
                    var model = stack.get(DataComponents.CUSTOM_MODEL_DATA);
                    if (servedIn == cup && model != null && model.value() == 2) {
                        inCup += stack.getCount();
                    } else if (servedIn == Items.BOWL && model == null) {
                        inBowl += stack.getCount();
                    }
                }
            }
            helper.assertTrue(inCup == 1 && inBowl == 2, "served " + inCup + " in the cup and " + inBowl + " in bowls");
            leave(player, menu);
            helper.succeed();
        });
    }

    /**
     * A vessel dipped by a tracked hand: it alone pays for its serving, one for one. A vessel the player has not, one the dish is not
     * served in, and a stack on the cursor take nothing and cost nothing; the last serving goes with the last bottle.
     */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aDippedVesselPaysForItsOwnServing(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(item("cobblemon:pep_up_flower")));
        campfire.setItem(2, new ItemStack(Items.BONE_MEAL));
        campfire.setItem(3, new ItemStack(item("cobblemon:liechi_berry")));
        helper.runAfterDelay(cookingTicks(), () -> {
            Item xAttack = item("cobblemon:x_attack");
            helper.assertTrue(campfire.getItem(0).is(xAttack) && owed(campfire) == 4, "the pot made " + campfire.getItem(0));
            ServerPlayer player = cook(helper, at);
            Inventory inventory = player.getInventory();
            AbstractContainerMenu menu = campfire.createMenu(1, inventory, player);
            player.containerMenu = menu;
            PotScoop.Payload bottle = PotScoop.Payload.into(Items.GLASS_BOTTLE);
            PotScoop.onScoop(bottle, player);
            inventory.setItem(12, new ItemStack(Items.BOWL, 2));
            PotScoop.onScoop(bottle, player);
            PotScoop.onScoop(PotScoop.Payload.into(Items.BOWL), player);
            PotScoop.onScoop(PotScoop.Payload.into(Items.AIR), player);
            helper.assertTrue(campfire.getItem(0).getCount() == 4 && owed(campfire) == 4 && inventory.countItem(xAttack) == 0
                    && inventory.countItem(Items.BOWL) == 2 && menu.getCarried().isEmpty(), "with no bottle the pot kept "
                    + campfire.getItem(0) + ", the cook " + inventory.countItem(Items.BOWL) + " bowls and " + menu.getCarried());
            inventory.setItem(3, new ItemStack(Items.GLASS_BOTTLE, 3));
            menu.setCarried(new ItemStack(Items.STICK, 5));
            PotScoop.onScoop(bottle, player);
            helper.assertTrue(menu.getCarried().is(Items.STICK) && menu.getCarried().getCount() == 5 && campfire.getItem(0).getCount() == 4
                    && inventory.countItem(Items.GLASS_BOTTLE) == 3, "sticks on the cursor scooped");
            menu.setCarried(ItemStack.EMPTY);
            for (int scoop = 1; scoop <= 4; scoop++) {
                PotScoop.onScoop(bottle, player);
                int served = Math.min(scoop, 3);
                helper.assertTrue(inventory.countItem(xAttack) == served && inventory.countItem(Items.GLASS_BOTTLE) == 3 - served
                        && campfire.getItem(0).getCount() == 4 - served && owed(campfire) == 4 - served && menu.getCarried().isEmpty(),
                        "dip " + scoop + " left " + inventory.countItem(Items.GLASS_BOTTLE) + " bottles, " + inventory.countItem(xAttack)
                                + " servings and " + campfire.getItem(0) + " in the pot");
            }
            leave(player, menu);
            helper.succeed();
        });
    }

    /** A dish that came paid costs no second vessel by a dip; with no room left its serving lies at the cook's feet, in creative too. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void aDipIntoAPaidDishCostsNothing(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        Item antidote = item("cobblemon:antidote");
        campfire.setItem(CampfireBlockEntity.RESULT_SLOT, new ItemStack(antidote, 2));
        ServerPlayer player = cook(helper, at);
        Inventory inventory = player.getInventory();
        AbstractContainerMenu menu = campfire.createMenu(1, inventory, player);
        player.containerMenu = menu;
        helper.assertTrue(owed(campfire) == 0, "a dish put in owes " + owed(campfire));
        inventory.setItem(3, new ItemStack(Items.GLASS_BOTTLE, 2));
        PotScoop.onScoop(PotScoop.Payload.into(Items.GLASS_BOTTLE), player);
        helper.assertTrue(inventory.countItem(antidote) == 1 && inventory.countItem(Items.GLASS_BOTTLE) == 2 && menu.getCarried().isEmpty()
                && campfire.getItem(0).getCount() == 1, "the paid serving left " + inventory.countItem(Items.GLASS_BOTTLE) + " bottles");
        inventory.clearContent();
        for (int i = 0; i < inventory.items.size(); i++) {
            inventory.setItem(i, new ItemStack(Items.STICK, 64));
        }
        inventory.setItem(3, new ItemStack(Items.GLASS_BOTTLE, 2));
        PotScoop.onScoop(PotScoop.Payload.into(Items.GLASS_BOTTLE), player);
        helper.assertTrue(menu.getCarried().isEmpty() && inventory.countItem(Items.GLASS_BOTTLE) == 2 && campfire.getItem(0).isEmpty(),
                "with no room the cook has " + menu.getCarried() + " and " + inventory.countItem(Items.GLASS_BOTTLE) + " bottles");
        helper.assertTrue(lying(player, antidote) == 1, "at the feet lie " + lying(player, antidote));
        player.setGameMode(GameType.CREATIVE);
        campfire.setItem(CampfireBlockEntity.RESULT_SLOT, new ItemStack(antidote, 2));
        PotScoop.onScoop(PotScoop.Payload.paid(), player);
        helper.assertTrue(lying(player, antidote) == 2 && menu.getCarried().isEmpty(), "in creative at the feet lie " + lying(player, antidote));
        PotScoop.onScoop(new PotScoop.Payload(false), player);
        helper.assertTrue(menu.getCarried().is(antidote) && campfire.getItem(0).isEmpty(), "by the mouse it is on the cursor, " + menu.getCarried());
        player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0)).forEach(ItemEntity::discard);
        leave(player, menu);
        helper.succeed();
    }

    private static int lying(Player player, Item item) {
        return player.level().getEntitiesOfClass(ItemEntity.class, player.getBoundingBox().inflate(3.0)).stream()
                .filter(lying -> lying.getItem().is(item)).mapToInt(lying -> lying.getItem().getCount()).sum();
    }

    /** The tea is served in the vessel that was dipped, whatever else the cook has selected. */
    @GameTest(template = "empty", timeoutTicks = 300)
    public static void teaIsServedInTheVesselThatWasDipped(GameTestHelper helper) {
        BlockPos at = new BlockPos(1, 1, 1);
        CampfireBlockEntity campfire = potOnCampfire(helper, at);
        campfire.setItem(1, new ItemStack(Items.WATER_BUCKET));
        helper.runAfterDelay(cookingTicks(), () -> {
            Item tea = item("cobblemon:sinister_tea");
            Item cup = item("cobblemon:masterpiece_teacup");
            helper.assertTrue(campfire.getItem(0).is(tea) && owed(campfire) == 3, "the pot made " + campfire.getItem(0));
            ServerPlayer player = cook(helper, at);
            Inventory inventory = player.getInventory();
            inventory.selected = 0;
            inventory.setItem(0, new ItemStack(cup));
            inventory.setItem(10, new ItemStack(Items.BOWL));
            AbstractContainerMenu menu = campfire.createMenu(1, inventory, player);
            player.containerMenu = menu;
            PotScoop.onScoop(PotScoop.Payload.into(Items.BOWL), player);
            helper.assertTrue(inventory.countItem(cup) == 1 && inventory.countItem(Items.BOWL) == 0 && servedIn(inventory, tea, Items.BOWL) == 1,
                    "a dipped bowl left " + inventory.countItem(cup) + " cups and " + inventory.countItem(Items.BOWL) + " bowls");
            PotScoop.onScoop(PotScoop.Payload.into(cup), player);
            helper.assertTrue(inventory.countItem(cup) == 0 && servedIn(inventory, tea, cup) == 1 && campfire.getItem(0).getCount() == 1
                    && owed(campfire) == 1, "a dipped cup left " + campfire.getItem(0) + " in the pot");
            leave(player, menu);
            helper.succeed();
        });
    }

    private static int servedIn(Inventory inventory, Item dish, Item vessel) {
        int count = 0;
        for (ItemStack stack : inventory.items) {
            if (stack.is(dish) && PotVessels.servedIn(stack) == vessel) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private static int cookingTicks() {
        return CampfireBlockEntity.COOKING_TOTAL_TIME / CampfireBlockEntity.COOKING_PROGRESS_PER_TICK + 10;
    }

    private static int owed(CampfireBlockEntity campfire) {
        return ((OwedVessels) (Object) campfire).handson_cobblemon$owed();
    }

    private static Item item(String id) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.parse(id));
    }

    /** A survival player standing by the pot with an empty inventory. */
    private static ServerPlayer cook(GameTestHelper helper, BlockPos at) {
        ServerPlayer player = net.neoforged.neoforge.common.util.FakePlayerFactory.getMinecraft(helper.getLevel());
        player.getInventory().clearContent();
        var pos = helper.absolutePos(at);
        player.setPos(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 2.5);
        return player;
    }

    private static void leave(ServerPlayer player, AbstractContainerMenu menu) {
        menu.setCarried(ItemStack.EMPTY);
        player.getInventory().clearContent();
        player.containerMenu = player.inventoryMenu;
    }

    /** A Cobblemon campfire with a red pot and the lid on, as a cook leaves it to cook. */
    private static CampfireBlockEntity potOnCampfire(GameTestHelper helper, BlockPos at) {
        var block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire"));
        helper.setBlock(at, block.defaultBlockState().setValue(CampfireBlock.Companion.getLID(), true));
        CampfireBlockEntity campfire = helper.getBlockEntity(at);
        campfire.setPotItem(new ItemStack(BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("cobblemon", "campfire_pot_red"))));
        return campfire;
    }
}
