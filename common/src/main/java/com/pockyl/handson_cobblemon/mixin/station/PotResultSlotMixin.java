package com.pockyl.handson_cobblemon.mixin.station;

import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotVessels;

import java.util.Optional;

/**
 * Cobblemon's result slot of the campfire pot (slot 0 of the campfire, on the server the campfire itself is the container): a
 * dish owing its vessel comes out only with a vessel for each serving, which it then takes ({@link PotVessels}). A click, a
 * double-click gathering, the drop key all take through {@code tryRemove}, which takes no more than the player has vessels for;
 * Cobblemon's shift-click is served the same way ({@code PotQuickMoveMixin}); a number key's swap takes the whole stack and gives
 * back what it cannot pay ({@link OwedVessels#handson_cobblemon$pay}). Every way ends in {@code onTake}, which pays; Cobblemon's own
 * {@code onTake} calls this one last.
 */
@Mixin(Slot.class)
public abstract class PotResultSlotMixin {
    @Shadow
    @Final
    public Container container;

    /** While the clamped take runs (it calls {@code tryRemove} again). */
    @Unique
    private boolean handson_cobblemon$taking;

    @Shadow
    public abstract int getContainerSlot();

    @Shadow
    public abstract Optional<ItemStack> tryRemove(int count, int decrement, Player player);

    @Inject(method = "mayPickup", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$needsVessel(Player player, CallbackInfoReturnable<Boolean> cir) {
        if (getContainerSlot() == 0 && container instanceof OwedVessels owed && owed.handson_cobblemon$owed() > 0
                && owed.handson_cobblemon$takeable(player, player.containerMenu.getCarried()) <= 0) {
            cir.setReturnValue(false);
        }
    }

    /** Takes no more owing dishes than the player has vessels for; served in the vessel they are taken with. */
    @Inject(method = "tryRemove", at = @At("HEAD"), cancellable = true)
    private void handson_cobblemon$takePaid(int count, int decrement, Player player, CallbackInfoReturnable<Optional<ItemStack>> cir) {
        if (handson_cobblemon$taking || getContainerSlot() != 0 || !(container instanceof OwedVessels owed)
                || owed.handson_cobblemon$owed() <= 0) {
            return;
        }
        ItemStack carried = player.containerMenu.getCarried();
        int takeable = owed.handson_cobblemon$takeable(player, carried);
        Item servedIn = owed.handson_cobblemon$servingIn(player, carried);
        handson_cobblemon$taking = true;
        try {
            Optional<ItemStack> taken = tryRemove(Math.min(count, takeable), decrement, player);
            if (servedIn != null) {
                taken.ifPresent(stack -> PotVessels.serve(player.level(), stack, servedIn));
            }
            cir.setReturnValue(taken);
        } finally {
            handson_cobblemon$taking = false;
        }
    }

    @Inject(method = "onTake", at = @At("HEAD"))
    private void handson_cobblemon$payVessel(Player player, ItemStack stack, CallbackInfo ci) {
        if (getContainerSlot() == 0 && container instanceof OwedVessels owed) {
            owed.handson_cobblemon$pay(player, player.containerMenu.getCarried(), stack);
        }
    }
}
