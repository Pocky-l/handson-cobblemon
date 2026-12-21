package com.pockyl.handson_cobblemon.mixin.station;

import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotVessels;

/**
 * Cobblemon's shift-click on the campfire pot's result slot moves the whole stack; a dish owing its vessel moves only as many
 * servings as the player has vessels of one kind for, each served in that vessel ({@link PotVessels}), into the same slots
 * Cobblemon would fill. Vanilla repeats a shift-click while the slot still holds the dish, so the next kind of vessel serves the
 * rest. Paid dishes (and the client's own prediction) go Cobblemon's way.
 */
@Mixin(CookingPotMenu.class)
public abstract class PotQuickMoveMixin {
    @Inject(method = "quickMoveStack", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$servingByServing(Player player, int index, CallbackInfoReturnable<ItemStack> cir) {
        AbstractContainerMenu menu = (AbstractContainerMenu) (Object) this;
        if (index != CampfireBlockEntity.RESULT_SLOT || index >= menu.slots.size()) {
            return;
        }
        Slot slot = menu.slots.get(index);
        if (slot.hasItem() && slot.container instanceof OwedVessels owed && owed.handson_cobblemon$owed() > 0) {
            cir.setReturnValue(handson_cobblemon$serve(menu, slot, owed, player));
        }
    }

    @Unique
    private static ItemStack handson_cobblemon$serve(AbstractContainerMenu menu, Slot slot, OwedVessels owed, Player player) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < menu.slots.size(); i++) {
            if (menu.slots.get(i).container instanceof Inventory) {
                first = first < 0 ? i : first;
                last = i;
            }
        }
        ItemStack carried = menu.getCarried();
        int count = Math.min(slot.getItem().getCount(), owed.handson_cobblemon$takeable(player, carried));
        if (first < 0 || count <= 0) {
            return ItemStack.EMPTY;
        }
        Item servedIn = owed.handson_cobblemon$servingIn(player, carried);
        ItemStack moving = slot.getItem().copyWithCount(count);
        if (servedIn != null) {
            PotVessels.serve(player.level(), moving, servedIn);
        }
        ItemStack taken = moving.copy();
        ((MenuMoveInvoker) menu).handson_cobblemon$moveItemStackTo(moving, first, last + 1, false);
        int moved = count - moving.getCount();
        if (moved <= 0) {
            return ItemStack.EMPTY;
        }
        slot.remove(moved);
        slot.setChanged();
        taken.setCount(moved);
        slot.onTake(player, taken);
        return taken;
    }
}
