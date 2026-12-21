package com.pockyl.handson_cobblemon.mixin.station;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.pockyl.handson_cobblemon.station.OwedVessels;
import com.pockyl.handson_cobblemon.station.PotVessels;

/**
 * The count of dishes owing their vessel is saved and sent with Cobblemon's campfire ({@link OwedVessels}): its own save and
 * load call these first.
 */
@Mixin(BlockEntity.class)
public abstract class BlockEntityVesselsMixin {
    @Inject(method = "saveAdditional", at = @At("HEAD"))
    private void handson_cobblemon$saveOwed(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if ((Object) this instanceof OwedVessels owed) {
            tag.putInt(PotVessels.OWED_KEY, owed.handson_cobblemon$owedKept());
            Item vessel = owed.handson_cobblemon$owedVessel();
            if (vessel != null) {
                tag.putString(PotVessels.VESSEL_KEY, BuiltInRegistries.ITEM.getKey(vessel).toString());
            }
        }
    }

    @Inject(method = "loadAdditional", at = @At("HEAD"))
    private void handson_cobblemon$loadOwed(CompoundTag tag, HolderLookup.Provider registries, CallbackInfo ci) {
        if ((Object) this instanceof OwedVessels owed) {
            ResourceLocation id = ResourceLocation.tryParse(tag.getString(PotVessels.VESSEL_KEY));
            Item vessel = id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
            owed.handson_cobblemon$loadOwed(tag.getInt(PotVessels.OWED_KEY), vessel);
        }
    }
}
