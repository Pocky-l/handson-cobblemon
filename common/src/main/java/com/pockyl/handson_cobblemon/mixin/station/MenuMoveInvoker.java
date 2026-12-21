package com.pockyl.handson_cobblemon.mixin.station;

import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Vanilla's way a menu moves a stack into a range of its slots, for the pot's serving by shift-click ({@code PotQuickMoveMixin}). */
@Mixin(AbstractContainerMenu.class)
public interface MenuMoveInvoker {
    @Invoker("moveItemStackTo")
    boolean handson_cobblemon$moveItemStackTo(ItemStack stack, int start, int end, boolean reverse);
}
