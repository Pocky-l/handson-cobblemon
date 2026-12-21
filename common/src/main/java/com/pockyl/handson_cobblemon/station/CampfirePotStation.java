package com.pockyl.handson_cobblemon.station;

import com.cobblemon.mod.common.CobblemonBlocks;
import net.minecraft.resources.ResourceLocation;

import com.pockyl.diegesis.api.Diegesis;
import com.pockyl.diegesis.api.client.DiegesisClient;
import com.pockyl.diegesis.api.client.LiquidLook;
import com.pockyl.diegesis.api.client.ParticleStyle;
import com.pockyl.diegesis.api.state.StationSchema;
import com.pockyl.diegesis.api.state.TankSpec;
import com.pockyl.diegesis.api.station.MenuBinding;
import com.pockyl.diegesis.api.station.StationType;
import com.pockyl.handson_cobblemon.HandsOnCobblemon;

import java.util.List;

/**
 * Cobblemon's campfire pot worked by hand, as Hands-On Delight's cooking pot: its cooking menu (grid, seasonings, result, the
 * lid that is the "Cook" button) as a Diegesis menu station, with a recipe book beside it. Every click is one Cobblemon's own
 * screen would send, so it works on any server.
 */
public final class CampfirePotStation {
    public static final ResourceLocation ID = HandsOnCobblemon.id("campfire_pot");
    static final String RESULT = "result";
    static final String GRID = "grid";
    static final String SEASONING = "seasoning";
    static final String BROTH = "broth";
    /**
     * The broth the scene shows, coloured as Cobblemon colours the pot's broth, on the library's liquid sheet as Delight's broth.
     * Not Cobblemon's broth sheet: only its middle 10 px are broth, the rest is clear, and laid over the whole surface those
     * clear borders cut the broth at a slant.
     */
    static final ResourceLocation BROTH_LIQUID = HandsOnCobblemon.id("broth");
    /** Sugar and the like shaken out over the broth, as at Hands-On Delight's and Let's Do's pots. */
    static final ResourceLocation GRAIN = HandsOnCobblemon.id("grain");
    /**
     * Cobblemon's cooking menu, by name: its menu types are made when Cobblemon registers them, after this runs. Cobblemon
     * 1.8 registers it without its namespace, as {@code minecraft:cooking_pot_menu}; the right name is there for when it does.
     */
    private static final ResourceLocation MENU = ResourceLocation.fromNamespaceAndPath("cobblemon", "cooking_pot_menu");
    private static final ResourceLocation MENU_AS_REGISTERED = ResourceLocation.withDefaultNamespace("cooking_pot_menu");
    /** Cobblemon's cooking menu: the result, the 3 x 3 grid, then the three seasonings. */
    private static final int MENU_RESULT = 0;
    private static final int MENU_GRID = 1;
    private static final int MENU_SEASONING = 10;

    private CampfirePotStation() {
    }

    static void register() {
        DiegesisClient.registerLiquid(BROTH_LIQUID, LiquidLook.of(0xF0FDF9CF).thick(0.35F));
        DiegesisClient.registerParticle(GRAIN, ParticleStyle.builder(ResourceLocation.fromNamespaceAndPath("minecraft", "generic_0"))
                .color(0xFFFFFFFF).size(0.28F, 0.42F).life(0.35F, 0.6F).gravity(55.0F).drag(0.2F).pop().build());
        Diegesis.station(ID)
                .blocks(() -> List.of(CobblemonBlocks.CAMPFIRE, CobblemonBlocks.SOUL_CAMPFIRE))
                // From whichever of the four sides the cook stands, as the family's pots: Cobblemon's pot and campfire are square,
                // so a free angle would show them askew. The scene turns the pot, its lid and what floats back to the campfire's
                // facing (PotBehavior.turnFrame): nothing of it turns on opening.
                .orientation(StationType.Orientation.PLAYER)
                .reach(4.5)
                .schema(StationSchema.builder()
                        .output(RESULT)
                        .slots(GRID, 9)
                        .slots(SEASONING, 3)
                        // Shown only: the broth rises with the first ingredient and goes with the last, as Cobblemon's does.
                        .tank(BROTH, TankSpec.of(1000).filledWith(BROTH_LIQUID, 1000))
                        .build())
                .menu(MenuBinding.named(MENU, MENU_AS_REGISTERED)
                        .output(RESULT, MENU_RESULT)
                        .slots(GRID, MENU_GRID, 9)
                        .slots(SEASONING, MENU_SEASONING, 3)
                        .build())
                // Sneaking takes the pot off (Cobblemon's own use); a campfire with no pot takes one.
                .openWhen((player, pos, state) -> !player.isShiftKeyDown() && CampfirePots.hasPot(player.level(), pos))
                .register();
        DiegesisClient.registerBehavior(ID, view -> new PotBehavior());
        DiegesisClient.addBook(ID, PotBook::new);
    }
}
