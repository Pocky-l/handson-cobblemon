package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotVessels;

import java.util.List;

/**
 * Cobblemon's campfire keeps count of the dishes in its result slot that were cooked without their vessel
 * ({@link PotVessels}): a hopper pulls only paid ones, whoever takes one through the result slot pays a vessel for each serving.
 * Its cooking itself is Cobblemon's: {@code CampfireTickMixin} only shows its lookup the vessels in free cells. Saved and sent
 * with the block entity's data ({@code BlockEntityVesselsMixin}).
 */
@Mixin(CampfireBlockEntity.class)
public abstract class CampfireVesselsMixin implements OwedVessels {
    @Unique
    private int handson_cobblemon$owed;
    @Unique
    private Item handson_cobblemon$owedVessel;
    /** The vessels this tick's grid is cooked with, and how many dishes lay in the result slot as the tick began. */
    @Unique
    private PotVessels.Served handson_cobblemon$served;
    @Unique
    private int handson_cobblemon$resultBefore;
    /** The grid the vessels were last looked up for: the lookup runs again only when the grid changes. */
    @Unique
    private ItemStack[] handson_cobblemon$lastGrid;
    @Unique
    private PotVessels.Served handson_cobblemon$lastServed;
    @Unique
    private Object handson_cobblemon$lastRecipes;

    @Unique
    private CampfireBlockEntity handson_cobblemon$self() {
        return (CampfireBlockEntity) (Object) this;
    }

    @Override
    public int handson_cobblemon$owed() {
        ItemStack result = handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT);
        return result.isEmpty() ? 0 : Math.min(handson_cobblemon$owed, result.getCount());
    }

    @Override
    public int handson_cobblemon$owedKept() {
        return handson_cobblemon$owed;
    }

    @Override
    public Item handson_cobblemon$owedVessel() {
        return handson_cobblemon$owed > 0 ? handson_cobblemon$owedVessel : null;
    }

    @Override
    public void handson_cobblemon$loadOwed(int owed, Item vessel) {
        handson_cobblemon$owed = vessel == null ? 0 : Math.max(0, owed);
        handson_cobblemon$owedVessel = vessel;
    }

    @Override
    public PotVessels.Served handson_cobblemon$servedFor(Level level, List<ItemStack> grid) {
        CampfireBlockEntity self = handson_cobblemon$self();
        ItemStack result = self.getItem(CampfireBlockEntity.RESULT_SLOT);
        if (result.isEmpty()) {
            handson_cobblemon$owed = 0;
            handson_cobblemon$owedVessel = null;
        }
        handson_cobblemon$resultBefore = result.getCount();
        Object recipes = level.getRecipeManager();
        if (!handson_cobblemon$sameGrid(grid) || handson_cobblemon$lastRecipes != recipes) {
            handson_cobblemon$lastGrid = grid.stream().map(ItemStack::copy).toArray(ItemStack[]::new);
            handson_cobblemon$lastRecipes = recipes;
            handson_cobblemon$lastServed = PotVessels.servedFor(level, grid);
        }
        handson_cobblemon$served = handson_cobblemon$lastServed;
        return handson_cobblemon$served;
    }

    @Unique
    private boolean handson_cobblemon$sameGrid(List<ItemStack> grid) {
        ItemStack[] last = handson_cobblemon$lastGrid;
        if (last == null || last.length != grid.size()) {
            return false;
        }
        for (int i = 0; i < last.length; i++) {
            if (!ItemStack.matches(last[i], grid.get(i))) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void handson_cobblemon$cooked() {
        if (handson_cobblemon$served != null) {
            int added = handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT).getCount() - handson_cobblemon$resultBefore;
            if (added > 0) {
                // One vessel a serving: a bottle's four X items owe four bottles, a pot of tea three cups.
                handson_cobblemon$owed += added;
                handson_cobblemon$owedVessel = handson_cobblemon$served.vessel();
            }
        }
    }

    @Override
    public List<Item> handson_cobblemon$vessels() {
        ItemStack result = handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT);
        Level level = ((BlockEntity) (Object) this).getLevel();
        if (handson_cobblemon$owed() <= 0 || level == null) {
            return List.of();
        }
        List<Item> vessels = PotVessels.vesselsOf(level, result);
        if (vessels.isEmpty() && handson_cobblemon$owedVessel != null) {
            // The recipes changed under a waiting dish (a reload): it is still paid with what it was cooked for.
            return List.of(handson_cobblemon$owedVessel);
        }
        return vessels;
    }

    @Override
    public int handson_cobblemon$takeable(Player player, ItemStack carried) {
        ItemStack result = handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT);
        int owed = handson_cobblemon$owed();
        if (owed <= 0) {
            return result.getCount();
        }
        int paid = result.getCount() - owed;
        Item vessel = handson_cobblemon$chosen(player, carried);
        Level level = ((BlockEntity) (Object) this).getLevel();
        if (paid > 0 && level != null && vessel != null && PotVessels.changes(level, result, vessel)) {
            // The paid ones come out first, as they were cooked: they are not made into another vessel's dish.
            return paid;
        }
        return paid + Math.min(owed, PotVessels.countOf(player, carried, vessel));
    }

    @Override
    public Item handson_cobblemon$servingIn(Player player, ItemStack carried) {
        ItemStack result = handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT);
        Level level = ((BlockEntity) (Object) this).getLevel();
        if (level == null || result.isEmpty() || handson_cobblemon$owed() < result.getCount()) {
            return null;
        }
        Item vessel = handson_cobblemon$chosen(player, carried);
        return vessel != null && PotVessels.changes(level, result, vessel) ? vessel : null;
    }

    /** The vessel an owing serving is taken with now, as {@link PotVessels#vesselSlot} finds it; null without one. */
    @Unique
    private Item handson_cobblemon$chosen(Player player, ItemStack carried) {
        int slot = PotVessels.vesselSlot(player, carried, handson_cobblemon$vessels());
        return PotVessels.vesselAt(player, carried, slot);
    }

    @Override
    public void handson_cobblemon$pay(Player player, ItemStack carried, ItemStack taken) {
        CampfireBlockEntity self = handson_cobblemon$self();
        ItemStack result = self.getItem(CampfireBlockEntity.RESULT_SLOT);
        int owedTaken = handson_cobblemon$owed - Math.min(handson_cobblemon$owed, result.getCount());
        if (owedTaken <= 0) {
            return;
        }
        Level level = self.getLevel();
        List<Item> vessels = level == null ? List.of() : PotVessels.vesselsOf(level, taken);
        if (vessels.isEmpty() && handson_cobblemon$owedVessel != null) {
            vessels = List.of(handson_cobblemon$owedVessel);
        }
        Item vessel = PotVessels.vesselAt(player, carried, PotVessels.vesselSlot(player, carried, vessels));
        int payable = Math.min(owedTaken, PotVessels.countOf(player, carried, vessel));
        int unpaid = owedTaken - payable;
        int gone = owedTaken;
        if (unpaid > 0 && taken.getCount() >= unpaid) {
            // Taken whole with fewer vessels than servings (a number key's swap): the rest goes back, still owing.
            ItemStack back = taken.copyWithCount(unpaid);
            taken.shrink(unpaid);
            if (result.isEmpty()) {
                self.setItem(CampfireBlockEntity.RESULT_SLOT, back);
            } else {
                result.grow(unpaid);
            }
            gone = payable;
        }
        if (level != null && vessel != null && taken.getCount() <= gone && PotVessels.changes(level, taken, vessel)) {
            PotVessels.serve(level, taken, vessel);
        }
        handson_cobblemon$owed = Math.max(0, handson_cobblemon$owed - gone);
        PotVessels.pay(player, carried, vessel, payable);
        self.setChanged();
    }

    @Override
    public void handson_cobblemon$spill() {
        int owed = handson_cobblemon$owed();
        if (owed > 0) {
            handson_cobblemon$self().getItem(CampfireBlockEntity.RESULT_SLOT).shrink(owed);
        }
        handson_cobblemon$owed = 0;
    }

    /** Cooking finished (Cobblemon has just put the dish into the result slot and takes one from every cell next). */
    @Inject(method = "consumeCraftingIngredients", at = @At("HEAD"), remap = false)
    private void handson_cobblemon$onCooked(CallbackInfo ci) {
        handson_cobblemon$cooked();
    }

    /**
     * A hopper cannot pay a vessel: it pulls only dishes that came paid (cooked with their vessel laid in), and none while an
     * owing one lies with them. The check is for the whole slot, and a pipe of Fabric's transfer API takes as many as it
     * wants after it, so paid dishes lying with owing ones wait for the cook.
     */
    @Inject(method = "canTakeItemThroughFace", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$keepOwed(int index, ItemStack stack, Direction direction, CallbackInfoReturnable<Boolean> cir) {
        if (index == CampfireBlockEntity.RESULT_SLOT && handson_cobblemon$owed() > 0) {
            cir.setReturnValue(false);
        }
    }
}
