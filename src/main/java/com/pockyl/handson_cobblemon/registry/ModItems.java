package com.pockyl.handson_cobblemon.registry;

import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import com.pockyl.handson_cobblemon.HandsonCobblemon;

public final class ModItems {
    public static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(HandsonCobblemon.MOD_ID);

    private ModItems() {
    }

    public static void register(IEventBus modBus) {
        ITEMS.register(modBus);
    }
}
