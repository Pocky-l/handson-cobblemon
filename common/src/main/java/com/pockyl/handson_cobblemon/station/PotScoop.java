package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.block.campfirepot.CookingPotMenu;
import com.cobblemon.mod.common.block.entity.CampfireBlockEntity;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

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

    /** One serving ({@code all}: every one there are vessels for) out of the pot whose menu the player has open. */
    public record Payload(boolean all) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(HandsOnCobblemon.id("station_pot_scoop"));
        public static final StreamCodec<FriendlyByteBuf, Payload> CODEC = StreamCodec.composite(
                ByteBufCodecs.BOOL, Payload::all,
                Payload::new);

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
        int served = 0;
        while (served < MOST && slot.hasItem() && slot.mayPickup(player)) {
            ItemStack serving = slot.safeTake(1, Integer.MAX_VALUE, player);
            if (serving.isEmpty()) {
                break;
            }
            served++;
            if (!player.getInventory().add(serving) && !serving.isEmpty()) {
                if (menu.getCarried().isEmpty()) {
                    menu.setCarried(serving);
                } else {
                    player.drop(serving, false);
                }
            }
            if (!payload.all()) {
                break;
            }
        }
        if (served > 0) {
            menu.broadcastChanges();
        }
    }
}
