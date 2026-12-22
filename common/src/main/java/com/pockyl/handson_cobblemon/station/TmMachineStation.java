package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import net.minecraft.resources.ResourceLocation;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.station.MenuBinding;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.List;

/**
 * Cobblemon's TM Machine worked by hand: the glass lid lifts and shows Cobblemon's own TM Machine screen on its inside (choosing
 * the move, searching, starting the burn), the blank disc lies on the reader, the move's ingredients in the tray before it,
 * and the finished TM slides out of the front. A Diegesis menu station: every click is one Cobblemon's screen would send.
 */
public final class TmMachineStation {
    public static final ResourceLocation ID = HandsOnCobblemon.id("tm_machine");
    static final String RESULT = "result";
    static final String BLANK = "blank";
    static final String INGREDIENT = "ingredient";
    /** Cobblemon's menu, by name; Cobblemon 1.8 registers it in the minecraft namespace (as the cooking pot's). */
    private static final ResourceLocation MENU = ResourceLocation.fromNamespaceAndPath("cobblemon", "tm_machine_menu");
    private static final ResourceLocation MENU_AS_REGISTERED = ResourceLocation.withDefaultNamespace("tm_machine_menu");
    /** Cobblemon's TM Machine menu: the player's inventory 0 to 35, then the result, the blank disc and three ingredients. */
    static final int MENU_RESULT = 36;
    static final int MENU_BLANK = 37;
    static final int MENU_INGREDIENT = 38;
    static final int INGREDIENTS = 3;

    private TmMachineStation() {
    }

    static void register() {
        Diegesis.station(ID)
                .blocks(() -> List.of(CobblemonBlocks.TM_MACHINE))
                // The machine has a front: the finished disc comes out of it, and the lid's hinge is at its back.
                .orientation(StationType.Orientation.BLOCK)
                .reach(4.5)
                // Opening lifts the lid with its sound and opens a menu: by hand (VR) only a touch does it.
                .opensByTouch()
                // The scene draws Cobblemon's machine itself, its lid lifted and its discs moving.
                .hidesBlock()
                .schema(StationSchema.builder()
                        .output(RESULT)
                        .slots(BLANK, 1)
                        .slots(INGREDIENT, INGREDIENTS)
                        .build())
                .menu(MenuBinding.named(MENU, MENU_AS_REGISTERED)
                        .output(RESULT, MENU_RESULT)
                        .slots(BLANK, MENU_BLANK, 1)
                        .slots(INGREDIENT, MENU_INGREDIENT, INGREDIENTS)
                        .build())
                // Sneaking lifts or shuts the lid in the world, Cobblemon's own use.
                .openWhen((player, pos, state) -> !player.isShiftKeyDown())
                .register();
        DiegesisClient.registerBehavior(ID, view -> new TmMachineBehavior());
    }
}
