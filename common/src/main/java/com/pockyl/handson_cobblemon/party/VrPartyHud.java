package com.pockyl.handson_cobblemon.party;

import com.cobblemon.mod.common.client.CobblemonClient;
import com.cobblemon.mod.common.client.gui.PartyOverlay;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;

import com.pockyl.handson_cobblemon.HandsOnCobblemon;

/**
 * Cobblemon's party panel in VR: whether the game drew it a moment ago, where the VR mod shows it in the world, and what our hand
 * adds to its picture. Works from the panel as it is really drawn, so a hidden panel, a battle or another HUD place need no rule
 * of their own.
 */
public final class VrPartyHud {
    /** The panel counts as shown for this long after it was drawn, milliseconds: the HUD is not drawn anew every frame. */
    private static final long SHOWN = 250L;
    private static final int TOUCHED = 0x50FFFFFF;
    private static final int TOUCHED_EDGE = 0xFFFFFFFF;
    private static final int REFUSED = 0x60E04040;
    private static final int REFUSED_EDGE = 0xFFE04040;
    /** Over the place of a ball that is in the hand or in the air. */
    private static final int TAKEN = 0x90101018;

    /** Finds the panel of a HUD this big, in pixels, in the world. */
    @FunctionalInterface
    interface Source {
        PartyPanel panel(int width, int height, int slots);
    }

    /** Null when nothing hangs a HUD in the world: without Vivecraft, or with one that is not understood. */
    static Source source = findVivecraft();

    private static long drawnAt;
    private static int width;
    private static int height;

    private VrPartyHud() {
    }

    private static Source findVivecraft() {
        try {
            Class.forName("org.vivecraft.client_vr.gameplay.screenhandlers.GuiHandler", false, VrPartyHud.class.getClassLoader());
            return VivecraftHud::panel;
        } catch (ClassNotFoundException | LinkageError e) {
            return null;
        }
    }

    /** Cobblemon drew its HUD: the panel is there when Cobblemon says so, and gets our marks. */
    public static void onDrawn(GuiGraphics graphics) {
        if (source == null || CobblemonClient.INSTANCE.getBattle() != null || !PartyOverlay.Companion.canRender()) {
            return;
        }
        drawnAt = Util.getMillis();
        width = graphics.guiWidth();
        height = graphics.guiHeight();
        int slots = slots();
        for (int slot = 0; slot < slots; slot++) {
            int top = PartyPanel.top(slot, height, slots);
            if (VrParty.isAway(slot)) {
                graphics.fill(0, top, PartyPanel.SLOT_WIDTH, top + PartyPanel.SLOT_HEIGHT, TAKEN);
            }
            if (slot == VrParty.refusedSlot()) {
                mark(graphics, top, REFUSED, REFUSED_EDGE);
            } else if (slot == VrParty.touchedSlot()) {
                mark(graphics, top, TOUCHED, TOUCHED_EDGE);
            }
        }
    }

    private static void mark(GuiGraphics graphics, int top, int fill, int edge) {
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 200.0F);
        graphics.fill(0, top, PartyPanel.SLOT_WIDTH, top + PartyPanel.SLOT_HEIGHT, fill);
        graphics.renderOutline(0, top, PartyPanel.SLOT_WIDTH, PartyPanel.SLOT_HEIGHT, edge);
        graphics.pose().popPose();
    }

    private static int slots() {
        return CobblemonClient.INSTANCE.getStorage().getParty().getSlots().size();
    }

    /** The panel in the world now, or null. */
    static PartyPanel panel() {
        if (source == null || Util.getMillis() - drawnAt > SHOWN || slots() == 0) {
            return null;
        }
        try {
            return source.panel(width, height, slots());
        } catch (LinkageError | RuntimeException e) {
            source = null;
            HandsOnCobblemon.LOGGER.warn("Vivecraft's HUD could not be found in the world, no ball is taken off it: {}", e.toString());
            return null;
        }
    }
}
