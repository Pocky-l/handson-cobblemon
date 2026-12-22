package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import java.util.List;
import java.util.Optional;

/**
 * The cook scoops a serving out of the campfire pot at the station, as at Delight's pot: one per click, or with shift as many as
 * there are vessels for. The server takes it through Cobblemon's own result slot (its sound, its flags; the vessel paid by
 * {@code mixin/station/PotResultSlotMixin}) and puts it into the inventory, into the hand when the inventory is full.
 */
public final class PotScoop {
    /** At most this many servings a scoop with shift. */
    private static final int MOST = 64;

    private PotScoop() {
    }

    /**
     * One serving ({@code all}: every one there are vessels for) out of the pot whose menu the player has open. {@code dipped}: the
     * vessel a tracked hand dipped (VR), which alone pays for its serving; empty for the one the pot finds.
     */
    public record Payload(boolean all, Optional<ResourceLocation> dipped) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(HandsOnCobblemon.id("station_pot_scoop"));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Payload::all,
                ByteBufCodecs.optional(ResourceLocation.STREAM_CODEC), Payload::dipped,
                Payload::new);

        public Payload(boolean all) {
            this(all, Optional.empty());
        }

        /** One serving into the dipped vessel. */
        public static Payload into(Item vessel) {
            return new Payload(false, Optional.of(BuiltInRegistries.ITEM.getKey(vessel)));
        }

        @Override
        public Type<Payload> type() {
            return TYPE;
        }
    }

    public static void onScoop(Payload payload, ServerPlayer player) {
        if (!(player.containerMenu instanceof CookingPotMenu menu) || player.isSpectator() || !menu.stillValid(player)) {
            return;
        }
        Slot slot = menu.getSlot(CampfireBlockEntity.RESULT_SLOT);
        if (payload.dipped().isPresent()) {
            dipped(menu, slot, player, BuiltInRegistries.ITEM.get(payload.dipped().get()));
            return;
        }
        int served = 0;
        while (served < MOST && slot.hasItem() && slot.mayPickup(player)) {
            ItemStack serving = slot.safeTake(1, Integer.MAX_VALUE, player);
            if (serving.isEmpty()) {
                break;
            }
            served++;
            give(menu, player, serving);
            if (!payload.all()) {
                break;
            }
        }
        if (served > 0) {
            menu.broadcastChanges();
        }
    }

    /**
     * One serving into the vessel a hand dipped. One of it is put on the cursor, which pays before the inventory does, so the serving
     * is paid with that vessel or with none; not spent (nothing left to scoop, a dish that came paid), it goes back.
     */
    private static void dipped(CookingPotMenu menu, Slot slot, ServerPlayer player, Item vessel) {
        Inventory inventory = player.getInventory();
        if (!menu.getCarried().isEmpty() || !slot.hasItem()
                || !PotVessels.vesselsOf(player.level(), slot.getItem()).contains(vessel)) {
            return;
        }
        int from = PotVessels.vesselSlot(player, ItemStack.EMPTY, List.of(vessel));
        if (from == PotVessels.NONE) {
            return;
        }
        menu.setCarried(inventory.removeItem(from, 1));
        ItemStack serving = ItemStack.EMPTY;
        try {
            if (slot.mayPickup(player)) {
                serving = slot.safeTake(1, Integer.MAX_VALUE, player);
            }
        } finally {
            ItemStack left = menu.getCarried();
            menu.setCarried(ItemStack.EMPTY);
            if (!left.isEmpty()) {
                ItemStack there = inventory.getItem(from);
                if (there.isEmpty()) {
                    inventory.setItem(from, left);
                } else {
                    there.grow(left.getCount());
                }
                inventory.setChanged();
            }
        }
        if (!serving.isEmpty()) {
            give(menu, player, serving);
            menu.broadcastChanges();
        }
    }

    private static void give(CookingPotMenu menu, ServerPlayer player, ItemStack serving) {
        if (!player.getInventory().add(serving) && !serving.isEmpty()) {
            if (menu.getCarried().isEmpty()) {
                menu.setCarried(serving);
            } else {
                player.drop(serving, false);
            }
        }
    }
}
